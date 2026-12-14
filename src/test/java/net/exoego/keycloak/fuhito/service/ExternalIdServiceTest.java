package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ExternalId.Kind;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExternalIdServiceTest {

    private final MemoryExternalIdStore store = new MemoryExternalIdStore();
    private final ExternalIdService service = new ExternalIdService(store, SourceAccess.ANY);

    @BeforeEach
    void createUnits() {
        store.resource(Kind.ORG_UNIT, "ward", "hr");
        store.insertNew(new ExternalId("row-w", Kind.ORG_UNIT, "ward", "hr", "W-1", 1));
        store.resource(Kind.ORG_UNIT, "clinic", null);
    }

    private static String code(Runnable call) {
        return assertThrows(FuhitoException.class, call::run).errorCode();
    }

    private static List<String> summary(List<ExternalIdService.View> views) {
        return views.stream().map(v -> v.source() + "=" + v.externalId() + (v.own() ? " own" : "")).toList();
    }

    @Test
    void aResourceGetsTheIdsOfMoreSystemsAndIsFoundByEach() {
        ExternalIdService.Put payroll = service.put("ORG_UNIT", "ward", "payroll", "P-9");
        service.put("ORG_UNIT", "ward", "budget", "B-3");

        assertTrue(payroll.created());
        assertFalse(payroll.view().own());
        assertEquals(List.of("hr=W-1 own", "budget=B-3", "payroll=P-9"), summary(service.list("ORG_UNIT", "ward")));
        assertEquals("ward", service.find("ORG_UNIT", "payroll", "P-9").resourceId());
        assertTrue(service.find("ORG_UNIT", "hr", "W-1").own());
        assertEquals(List.of(), summary(service.list("ORG_UNIT", "clinic")));

        // A second put for the same system replaces the ID, also the one of the system that made the resource.
        ExternalIdService.Put replaced = service.put("ORG_UNIT", "ward", "payroll", "P-10");
        assertFalse(replaced.created());
        assertEquals(payroll.view().rowId(), replaced.view().rowId());
        assertEquals("external_id.unknown", code(() -> service.find("ORG_UNIT", "payroll", "P-9")));
        ExternalIdService.Put own = service.put("ORG_UNIT", "ward", "hr", "W-2");
        assertFalse(own.created());
        assertTrue(own.view().own());
        assertFalse(service.put("ORG_UNIT", "ward", "hr", "W-2").created());
        assertEquals("payroll", service.remove("ORG_UNIT", "ward", "payroll").source());
        assertEquals(List.of("hr=W-2 own", "budget=B-3"), summary(service.list("ORG_UNIT", "ward")));
    }

    @Test
    void theIdOfTheSystemThatMadeAResourceCanGoAndTheResourceKeepsTheSystem() {
        service.remove("ORG_UNIT", "ward", "hr");

        assertEquals(List.of(), summary(service.list("ORG_UNIT", "ward")));
        assertEquals("external_id.unknown", code(() -> service.find("ORG_UNIT", "hr", "W-1")));
        assertEquals(Optional.of(new ExternalId.Origin("hr")), store.originOf(Kind.ORG_UNIT, "ward"));
        // Another resource may take the ID now.
        assertEquals("clinic", service.put("ORG_UNIT", "clinic", "hr", "W-1").view().resourceId());
        // The ID of the system that made the resource is new again.
        assertTrue(service.put("ORG_UNIT", "ward", "hr", "W-2").created());
    }

    @Test
    void oneIdNamesOneResource() {
        service.put("ORG_UNIT", "ward", "payroll", "P-9");

        assertEquals("external_id.taken", code(() -> service.put("ORG_UNIT", "clinic", "payroll", "P-9")));
        assertEquals("external_id.taken", code(() -> service.put("ORG_UNIT", "clinic", "hr", "W-1")));
        assertEquals("external_id.resource_unknown", code(() -> service.put("ORG_UNIT", "nope", "payroll",
                "P-1")));
        assertEquals("external_id.resource_unknown", code(() -> service.put("PERSON", "ward", "payroll", "P-1")));
        assertEquals("invalid.code", code(() -> service.put("ORG_UNIT", "clinic", "pay roll", "P-1")));
        assertEquals("invalid.required", code(() -> service.put("ORG_UNIT", "clinic", null, "P-1")));
        assertEquals("external_id.bad_value", code(() -> service.put("ORG_UNIT", "clinic", "payroll", " ")));
        assertEquals("invalid.choice", code(() -> service.list("ROOM", "ward")));
        assertEquals("external_id.not_found", code(() -> service.remove("ORG_UNIT", "clinic", "payroll")));
        // The same ID in another kind of resource is another ID.
        store.resource(Kind.PERSON, "nurse", null);
        assertEquals("nurse", service.put("PERSON", "nurse", "payroll", "P-9").view().resourceId());
    }

    @Test
    void anIdHasNoSpacesAroundIt() {
        for (String padded : List.of(" P-1", "P-1 ", "P-1　", "P-1\n")) {
            FuhitoException e = assertThrows(FuhitoException.class,
                    () -> service.put("ORG_UNIT", "ward", "payroll", padded));
            assertEquals("invalid.surrounding_space", e.errorCode());
            assertEquals(Map.of("field", "externalId"), e.messageParams());
        }
        assertEquals(List.of("hr=W-1 own"), summary(service.list("ORG_UNIT", "ward")));
        assertEquals("P 1", service.put("ORG_UNIT", "ward", "payroll", "P 1").view().externalId());
    }

    @Test
    void anIdFitsItsColumnByCharacters() {
        String fits = "😀".repeat(255);
        assertEquals(fits, service.put("ORG_UNIT", "ward", "payroll", fits).view().externalId());
        assertEquals("external_id.bad_value", code(() -> service.put("ORG_UNIT", "ward", "payroll", "😀".repeat(256))));
    }

    @Test
    void readsTheIdsOfManyResourcesAtOnce() {
        service.put("ORG_UNIT", "ward", "payroll", "P-9");
        service.put("ORG_UNIT", "clinic", "payroll", "P-8");

        ExternalIdLists lists = service.lists(Kind.ORG_UNIT, List.of("ward", "clinic", "nope"));

        assertEquals(1, store.batchReads);
        assertEquals(List.of("hr W-1", "payroll P-9"), lists.of("ward", "hr").stream()
                .map(id -> id.source() + " " + id.externalId()).toList());
        assertEquals("P-8", lists.externalIdOf("clinic", "payroll"));
        assertNull(lists.externalIdOf("clinic", null));
        assertEquals(List.of(), lists.of("nope", null));
        assertEquals(List.of(), ExternalIdLists.NONE.of("ward", "hr"));
        assertEquals(Optional.of("ward"), service.resourceOf(Kind.ORG_UNIT, "payroll", "P-9"));
        assertEquals(Optional.of("P-9"), service.externalIdOf(Kind.ORG_UNIT, "ward", "payroll"));
        assertEquals(Optional.empty(), service.externalIdOf(Kind.ORG_UNIT, "ward", "budget"));
    }

    @Test
    void aCreateStoresItsIdAfterTheCheckAndOnlyThen() {
        store.resource(Kind.HIERARCHY, "taken", null);
        service.put("HIERARCHY", "taken", "hr", "H-1");
        List<String> created = new ArrayList<>();

        assertEquals("external_id.taken", code(() -> service.create(Kind.HIERARCHY, "hr", "H-1", () -> {
            created.add("project");
            return "project";
        }, id -> id)));
        assertEquals("invalid.required", code(() -> service.create(Kind.HIERARCHY, null, "H-2", () -> "x", id -> id)));
        assertEquals(List.of(), created);

        String project = service.create(Kind.HIERARCHY, "hr", "H-2", () -> {
            store.resource(Kind.HIERARCHY, "project", null);
            return "project";
        }, id -> id);
        // A kind that keeps no source has no ID of its own system.
        assertEquals(List.of("hr=H-2"), summary(service.list("HIERARCHY", project)));
        assertEquals("site", service.create(Kind.REF_KIND, null, null, () -> "site", id -> id));
        assertEquals(List.of(), store.ofResource(Kind.REF_KIND, "site"));
    }

    @Test
    void aReaderOfTheStructureReadsTheIdsOfTheStructure() {
        assertEquals(List.of(Kind.ORG_UNIT, Kind.REF_ITEM, Kind.REF_KIND, Kind.HIERARCHY, Kind.ATTRIBUTE_DEFINITION),
                Arrays.stream(Kind.values()).filter(kind -> ExternalIdService.isStructure(kind.name())).toList());
        assertEquals("invalid.choice", code(() -> ExternalIdService.isStructure("ROOM")));
    }

    @Test
    void aWriteAsksForTheSystemWhoseIdItGivesChangesOrRemoves() {
        List<String> asked = new ArrayList<>();
        ExternalIdService checking = new ExternalIdService(store, asked::add);

        checking.put("ORG_UNIT", "ward", "payroll", "P-9");
        checking.put("ORG_UNIT", "ward", "hr", "W-2");
        checking.remove("ORG_UNIT", "ward", "payroll");
        checking.create(Kind.UNIT_ROLE, "sheet", "R-1", () -> "role", id -> id);
        checking.write(Kind.UNIT_ROLE, "role", "sheet", "R-2", () -> "role");
        assertEquals(Optional.of("ward"), checking.resourceForWrite(Kind.ORG_UNIT, "hr", "W-2"));
        checking.requireSource("budget");

        assertEquals(List.of("payroll", "hr", "payroll", "sheet", "sheet", "hr", "budget"), asked);
    }

    @Test
    void aWriteThatGivesWhatIsStoredAsksForNoSystem() {
        List<String> asked = new ArrayList<>();
        ExternalIdService checking = new ExternalIdService(store, asked::add);
        store.insertNew(new ExternalId("row-r", Kind.UNIT_ROLE, "role", "sheet", "R-1", 1));

        assertFalse(checking.put("ORG_UNIT", "ward", "hr", "W-1").created());
        checking.write(Kind.UNIT_ROLE, "role", "sheet", "R-1", () -> "role");
        checking.write(Kind.UNIT_ROLE, "role", null, null, () -> "role");
        checking.create(Kind.UNIT_ROLE, null, null, () -> "other", id -> id);
        assertEquals(Optional.of("ward"), checking.resourceOf(Kind.ORG_UNIT, "hr", "W-1"));
        assertEquals("ward", checking.find("ORG_UNIT", "hr", "W-1").resourceId());
        assertEquals("external_id.not_found", code(() -> checking.remove("ORG_UNIT", "ward", "payroll")));

        assertEquals(List.of(), asked);
    }

    @Test
    void aWriteForASystemThatTheCallerMayNotWriteForStoresNothing() {
        ExternalIdService checking = new ExternalIdService(store, source -> {
            throw new IllegalStateException(source);
        });

        assertEquals("payroll", assertThrows(IllegalStateException.class,
                () -> checking.put("ORG_UNIT", "ward", "payroll", "P-9")).getMessage());
        // The caller learns that it may not write before it learns that the ID names another resource.
        assertEquals("hr", assertThrows(IllegalStateException.class,
                () -> checking.put("ORG_UNIT", "clinic", "hr", "W-1")).getMessage());
        assertEquals("hr", assertThrows(IllegalStateException.class,
                () -> checking.remove("ORG_UNIT", "ward", "hr")).getMessage());
        List<String> created = new ArrayList<>();
        assertEquals("sheet", assertThrows(IllegalStateException.class,
                () -> checking.create(Kind.UNIT_ROLE, "sheet", "R-1", () -> {
                    created.add("role");
                    return "role";
                }, id -> id)).getMessage());

        assertEquals(List.of(), created);
        assertEquals(List.of("hr=W-1 own"), summary(service.list("ORG_UNIT", "ward")));
        assertEquals(List.of(), summary(service.list("ORG_UNIT", "clinic")));
    }

    @Test
    void aRecordOfAMaskedPersonTakesNoIdAndKeepsNoneThatItIsCreatedWith() {
        store.resource(Kind.PERIOD_OF_SERVICE, "old", null);
        store.resource(Kind.PERIOD_OF_SERVICE, "current", null);
        store.resource(Kind.PERSON, "left", null);
        ExternalIdService guarding = new ExternalIdService(store, new MaskedOnly("left")
                .with(Kind.PERIOD_OF_SERVICE, "old", "left").with(Kind.PERIOD_OF_SERVICE, "new", "left").guards());

        assertEquals("left externalId", MaskedOnly.refused(() -> guarding.put("PERIOD_OF_SERVICE", "old", "hr",
                "E-1")));
        assertEquals("left externalId", MaskedOnly.refused(() -> guarding.put("PERSON", "left", "hr", "P-1")));
        assertEquals("left externalId", MaskedOnly.refused(() -> guarding.create(Kind.PERIOD_OF_SERVICE, "hr", "E-2",
                () -> "new", id -> id)));

        // A record that is created with no ID passes, and so does a record of another person.
        assertEquals("new", guarding.create(Kind.PERIOD_OF_SERVICE, null, null, () -> "new", id -> id));
        assertTrue(guarding.put("PERIOD_OF_SERVICE", "current", "hr", "E-3").created());
        assertEquals(List.of(), store.ofResource(Kind.PERIOD_OF_SERVICE, "old"));
        assertEquals(List.of(), store.ofResource(Kind.PERSON, "left"));
    }

    @Test
    void onlyAPersonIsRefusedAnIdThatAMaskOrAnEraseRemoved() {
        store.resource(Kind.PERSON, "back", null);
        ExternalIdService guarding = new ExternalIdService(store,
                new Guards(SourceAccess.ANY, MaskedPeople.NONE, (source, externalId) -> externalId.equals("P-1"),
                        ErasedUsers.NONE));

        assertEquals("external_id.removed", code(() -> guarding.put("PERSON", "back", "hr", "P-1")));

        assertTrue(guarding.put("ORG_UNIT", "clinic", "hr", "P-1").created());
        assertTrue(guarding.put("PERSON", "back", "hr", "P-2").created());
        assertEquals(List.of("hr=P-2"), summary(guarding.list("PERSON", "back")));
    }
}
