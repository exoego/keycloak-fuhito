package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ExternalId.ResourceKind;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.externalIdRowId;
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
        store.addResource(ResourceKind.ORG_UNIT, "ward", "hr");
        store.insertNew(new ExternalId(externalIdRowId("row-w"), ResourceKind.ORG_UNIT, "ward", "hr", "W-1", 1));
        store.addResource(ResourceKind.ORG_UNIT, "clinic", null);
    }

    private static String errorCodeOf(Runnable call) {
        return assertThrows(FuhitoException.class, call::run).errorCode();
    }

    private static List<String> summaryOf(List<ExternalIdService.View> views) {
        return views.stream().map(v -> v.source() + "=" + v.externalId() + (v.own() ? " own" : "")).toList();
    }

    @Test
    void aResourceGetsTheIdsOfMoreSystemsAndIsFoundByEach() {
        ExternalIdService.Put payroll = service.putExternalId("ORG_UNIT", "ward", "payroll", "P-9");
        service.putExternalId("ORG_UNIT", "ward", "budget", "B-3");

        assertTrue(payroll.created());
        assertFalse(payroll.view().own());
        assertEquals(List.of("hr=W-1 own", "budget=B-3", "payroll=P-9"),
                summaryOf(service.listOfResource("ORG_UNIT", "ward")));
        assertEquals("ward", service.lookUpExternalId("ORG_UNIT", "payroll", "P-9").resourceId());
        assertTrue(service.lookUpExternalId("ORG_UNIT", "hr", "W-1").own());
        assertEquals(List.of(), summaryOf(service.listOfResource("ORG_UNIT", "clinic")));

        // A second put for the same system replaces the ID, also the one of the system that made the resource.
        ExternalIdService.Put replaced = service.putExternalId("ORG_UNIT", "ward", "payroll", "P-10");
        assertFalse(replaced.created());
        assertEquals(payroll.view().rowId(), replaced.view().rowId());
        assertEquals("external_id.unknown", errorCodeOf(() -> service.lookUpExternalId("ORG_UNIT", "payroll", "P-9")));
        ExternalIdService.Put own = service.putExternalId("ORG_UNIT", "ward", "hr", "W-2");
        assertFalse(own.created());
        assertTrue(own.view().own());
        assertFalse(service.putExternalId("ORG_UNIT", "ward", "hr", "W-2").created());
        assertEquals("payroll", service.removeExternalId("ORG_UNIT", "ward", "payroll").source());
        assertEquals(List.of("hr=W-2 own", "budget=B-3"), summaryOf(service.listOfResource("ORG_UNIT", "ward")));
    }

    @Test
    void theIdOfTheSystemThatMadeAResourceCanGoAndTheResourceKeepsTheSystem() {
        service.removeExternalId("ORG_UNIT", "ward", "hr");

        assertEquals(List.of(), summaryOf(service.listOfResource("ORG_UNIT", "ward")));
        assertEquals("external_id.unknown", errorCodeOf(() -> service.lookUpExternalId("ORG_UNIT", "hr", "W-1")));
        assertEquals(Optional.of(new ExternalId.Origin("hr")), store.originOf(ResourceKind.ORG_UNIT, "ward"));
        // Another resource may take the ID now.
        assertEquals("clinic", service.putExternalId("ORG_UNIT", "clinic", "hr", "W-1").view().resourceId());
        // The ID of the system that made the resource is new again.
        assertTrue(service.putExternalId("ORG_UNIT", "ward", "hr", "W-2").created());
    }

    @Test
    void oneIdNamesOneResource() {
        service.putExternalId("ORG_UNIT", "ward", "payroll", "P-9");

        assertEquals("external_id.taken",
                errorCodeOf(() -> service.putExternalId("ORG_UNIT", "clinic", "payroll", "P-9")));
        assertEquals("external_id.taken", errorCodeOf(() -> service.putExternalId("ORG_UNIT", "clinic", "hr", "W-1")));
        assertEquals("external_id.resource_unknown", errorCodeOf(() -> service.putExternalId("ORG_UNIT", "nope",
                "payroll", "P-1")));
        assertEquals("external_id.resource_unknown",
                errorCodeOf(() -> service.putExternalId("PERSON", "ward", "payroll", "P-1")));
        assertEquals("invalid.code", errorCodeOf(() -> service.putExternalId("ORG_UNIT", "clinic", "pay roll", "P-1")));
        assertEquals("invalid.required", errorCodeOf(() -> service.putExternalId("ORG_UNIT", "clinic", null, "P-1")));
        assertEquals("external_id.bad_value",
                errorCodeOf(() -> service.putExternalId("ORG_UNIT", "clinic", "payroll", " ")));
        assertEquals("invalid.choice", errorCodeOf(() -> service.listOfResource("ROOM", "ward")));
        assertEquals("external_id.not_found",
                errorCodeOf(() -> service.removeExternalId("ORG_UNIT", "clinic", "payroll")));
        // The same ID in another kind of resource is another ID.
        store.addResource(ResourceKind.PERSON, "nurse", null);
        assertEquals("nurse", service.putExternalId("PERSON", "nurse", "payroll", "P-9").view().resourceId());
    }

    @Test
    void anIdHasNoSpacesAroundIt() {
        for (String padded : List.of(" P-1", "P-1 ", "P-1　", "P-1\n")) {
            FuhitoException e = assertThrows(FuhitoException.class,
                    () -> service.putExternalId("ORG_UNIT", "ward", "payroll", padded));
            assertEquals("invalid.surrounding_space", e.errorCode());
            assertEquals(Map.of("field", "externalId"), e.messageParams());
        }
        assertEquals(List.of("hr=W-1 own"), summaryOf(service.listOfResource("ORG_UNIT", "ward")));
        assertEquals("P 1", service.putExternalId("ORG_UNIT", "ward", "payroll", "P 1").view().externalId());
    }

    @Test
    void anIdFitsItsColumnByCharacters() {
        String fits = "😀".repeat(255);
        assertEquals(fits, service.putExternalId("ORG_UNIT", "ward", "payroll", fits).view().externalId());
        assertEquals("external_id.bad_value",
                errorCodeOf(() -> service.putExternalId("ORG_UNIT", "ward", "payroll", "😀".repeat(256))));
    }

    @Test
    void readsTheIdsOfManyResourcesAtOnce() {
        service.putExternalId("ORG_UNIT", "ward", "payroll", "P-9");
        service.putExternalId("ORG_UNIT", "clinic", "payroll", "P-8");

        ExternalIdLists lists = service.readLists(ResourceKind.ORG_UNIT, List.of("ward", "clinic", "nope"));

        assertEquals(1, store.batchReads);
        assertEquals(List.of("hr W-1", "payroll P-9"), lists.ofResource("ward", "hr").stream()
                .map(id -> id.source() + " " + id.externalId()).toList());
        assertEquals("P-8", lists.externalIdOf("clinic", "payroll"));
        assertNull(lists.externalIdOf("clinic", null));
        assertEquals(List.of(), lists.ofResource("nope", null));
        assertEquals(List.of(), ExternalIdLists.NONE.ofResource("ward", "hr"));
        assertEquals(Optional.of("ward"), service.resourceOf(ResourceKind.ORG_UNIT, "payroll", "P-9"));
        assertEquals(Optional.of("P-9"), service.externalIdOf(ResourceKind.ORG_UNIT, "ward", "payroll"));
        assertEquals(Optional.empty(), service.externalIdOf(ResourceKind.ORG_UNIT, "ward", "budget"));
    }

    @Test
    void aCreateStoresItsIdAfterTheCheckAndOnlyThen() {
        store.addResource(ResourceKind.HIERARCHY, "taken", null);
        service.putExternalId("HIERARCHY", "taken", "hr", "H-1");
        List<String> created = new ArrayList<>();

        assertEquals("external_id.taken", errorCodeOf(() -> service.createWithId(ResourceKind.HIERARCHY, "hr", "H-1",
                () -> {
            created.add("project");
            return "project";
        }, id -> id)));
        assertEquals("invalid.required",
                errorCodeOf(() -> service.createWithId(ResourceKind.HIERARCHY, null, "H-2", () -> "x", id -> id)));
        assertEquals(List.of(), created);

        String project = service.createWithId(ResourceKind.HIERARCHY, "hr", "H-2", () -> {
            store.addResource(ResourceKind.HIERARCHY, "project", null);
            return "project";
        }, id -> id);
        // A kind that keeps no source has no ID of its own system.
        assertEquals(List.of("hr=H-2"), summaryOf(service.listOfResource("HIERARCHY", project)));
        assertEquals("site", service.createWithId(ResourceKind.REF_KIND, null, null, () -> "site", id -> id));
        assertEquals(List.of(), store.ofResource(ResourceKind.REF_KIND, "site"));
    }

    @Test
    void aReaderOfTheStructureReadsTheIdsOfTheStructure() {
        assertEquals(List.of(ResourceKind.ORG_UNIT, ResourceKind.REF_ITEM, ResourceKind.REF_KIND,
                ResourceKind.HIERARCHY, ResourceKind.ATTRIBUTE_DEFINITION),
                Arrays.stream(ResourceKind.values()).filter(kind -> ExternalIdService.isStructure(kind.name()))
                        .toList());
        assertEquals("invalid.choice", errorCodeOf(() -> ExternalIdService.isStructure("ROOM")));
    }

    @Test
    void aWriteAsksForTheSystemWhoseIdItGivesChangesOrRemoves() {
        List<String> asked = new ArrayList<>();
        ExternalIdService checking = new ExternalIdService(store, asked::add);

        checking.putExternalId("ORG_UNIT", "ward", "payroll", "P-9");
        checking.putExternalId("ORG_UNIT", "ward", "hr", "W-2");
        checking.removeExternalId("ORG_UNIT", "ward", "payroll");
        checking.createWithId(ResourceKind.UNIT_ROLE, "sheet", "R-1", () -> "role", id -> id);
        checking.writeWithId(ResourceKind.UNIT_ROLE, "role", "sheet", "R-2", () -> "role");
        assertEquals(Optional.of("ward"), checking.resourceForWrite(ResourceKind.ORG_UNIT, "hr", "W-2"));
        checking.requireSource("budget");

        assertEquals(List.of("payroll", "hr", "payroll", "sheet", "sheet", "hr", "budget"), asked);
    }

    @Test
    void aWriteThatGivesWhatIsStoredAsksForNoSystem() {
        List<String> asked = new ArrayList<>();
        ExternalIdService checking = new ExternalIdService(store, asked::add);
        store.insertNew(new ExternalId(externalIdRowId("row-r"), ResourceKind.UNIT_ROLE, "role", "sheet", "R-1", 1));

        assertFalse(checking.putExternalId("ORG_UNIT", "ward", "hr", "W-1").created());
        checking.writeWithId(ResourceKind.UNIT_ROLE, "role", "sheet", "R-1", () -> "role");
        checking.writeWithId(ResourceKind.UNIT_ROLE, "role", null, null, () -> "role");
        checking.createWithId(ResourceKind.UNIT_ROLE, null, null, () -> "other", id -> id);
        assertEquals(Optional.of("ward"), checking.resourceOf(ResourceKind.ORG_UNIT, "hr", "W-1"));
        assertEquals("ward", checking.lookUpExternalId("ORG_UNIT", "hr", "W-1").resourceId());
        assertEquals("external_id.not_found",
                errorCodeOf(() -> checking.removeExternalId("ORG_UNIT", "ward", "payroll")));

        assertEquals(List.of(), asked);
    }

    @Test
    void aWriteForASystemThatTheCallerMayNotWriteForStoresNothing() {
        ExternalIdService checking = new ExternalIdService(store, source -> {
            throw new IllegalStateException(source);
        });

        assertEquals("payroll", assertThrows(IllegalStateException.class,
                () -> checking.putExternalId("ORG_UNIT", "ward", "payroll", "P-9")).getMessage());
        // The caller learns that it may not write before it learns that the ID names another resource.
        assertEquals("hr", assertThrows(IllegalStateException.class,
                () -> checking.putExternalId("ORG_UNIT", "clinic", "hr", "W-1")).getMessage());
        assertEquals("hr", assertThrows(IllegalStateException.class,
                () -> checking.removeExternalId("ORG_UNIT", "ward", "hr")).getMessage());
        List<String> created = new ArrayList<>();
        assertEquals("sheet", assertThrows(IllegalStateException.class,
                () -> checking.createWithId(ResourceKind.UNIT_ROLE, "sheet", "R-1", () -> {
                    created.add("role");
                    return "role";
                }, id -> id)).getMessage());

        assertEquals(List.of(), created);
        assertEquals(List.of("hr=W-1 own"), summaryOf(service.listOfResource("ORG_UNIT", "ward")));
        assertEquals(List.of(), summaryOf(service.listOfResource("ORG_UNIT", "clinic")));
    }

    @Test
    void aRecordOfAMaskedPersonTakesNoIdAndKeepsNoneThatItIsCreatedWith() {
        store.addResource(ResourceKind.PERIOD_OF_SERVICE, "old", null);
        store.addResource(ResourceKind.PERIOD_OF_SERVICE, "current", null);
        store.addResource(ResourceKind.PERSON, "left", null);
        ExternalIdService guarding = new ExternalIdService(store, new MaskedOnly("left")
                .withRecord(ResourceKind.PERIOD_OF_SERVICE, "old", "left")
                        .withRecord(ResourceKind.PERIOD_OF_SERVICE, "new", "left")
                        .toGuards());

        assertEquals("left externalId", MaskedOnly.refusedField(() -> guarding.putExternalId("PERIOD_OF_SERVICE", "old",
                "hr", "E-1")));
        assertEquals("left externalId",
                MaskedOnly.refusedField(() -> guarding.putExternalId("PERSON", "left", "hr", "P-1")));
        assertEquals("left externalId",
                MaskedOnly.refusedField(() -> guarding.createWithId(ResourceKind.PERIOD_OF_SERVICE, "hr", "E-2",
                        () -> "new", id -> id)));

        // A record that is created with no ID passes, and so does a record of another person.
        assertEquals("new", guarding.createWithId(ResourceKind.PERIOD_OF_SERVICE, null, null, () -> "new", id -> id));
        assertTrue(guarding.putExternalId("PERIOD_OF_SERVICE", "current", "hr", "E-3").created());
        assertEquals(List.of(), store.ofResource(ResourceKind.PERIOD_OF_SERVICE, "old"));
        assertEquals(List.of(), store.ofResource(ResourceKind.PERSON, "left"));
    }

    @Test
    void onlyAPersonIsRefusedAnIdThatAMaskOrAnEraseRemoved() {
        store.addResource(ResourceKind.PERSON, "back", null);
        ExternalIdService guarding = new ExternalIdService(store,
                new Guards(SourceAccess.ANY, MaskedPeople.NONE, (source, externalId) -> externalId.equals("P-1"),
                        ErasedUsers.NONE));

        assertEquals("external_id.removed", errorCodeOf(() -> guarding.putExternalId("PERSON", "back", "hr", "P-1")));

        assertTrue(guarding.putExternalId("ORG_UNIT", "clinic", "hr", "P-1").created());
        assertTrue(guarding.putExternalId("PERSON", "back", "hr", "P-2").created());
        assertEquals(List.of("hr=P-2"), summaryOf(guarding.listOfResource("PERSON", "back")));
    }
}
