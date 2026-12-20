package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow.ResourceKind;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.idNamed;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.uuidOf;
import static net.exoego.keycloak.fuhito.service.TestIds.externalIdRowId;
import static net.exoego.keycloak.fuhito.service.TestIds.sourceSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExternalIdServiceTest {

    private static final OrgUnitId WARD = idNamed("ward", OrgUnitId::new);
    private static final OrgUnitId CLINIC = idNamed("clinic", OrgUnitId::new);

    private final MemoryExternalIdStore store = new MemoryExternalIdStore();
    private final ExternalIdService service = new ExternalIdService(store, SourceAccess.ANY);

    @BeforeEach
    void createUnits() {
        store.addResource(ResourceKind.ORG_UNIT, uuidOf("ward"), "hr");
        store.insertNew(new ExternalIdRow(externalIdRowId("row-w"), ResourceKind.ORG_UNIT, WARD, sourceSystem("hr"),
                "W-1", 1));
        store.addResource(ResourceKind.ORG_UNIT, uuidOf("clinic"), null);
    }

    private static ResourceId resourceNamed(String name) {
        return new ResourceId(uuidOf(name));
    }

    private static String errorCodeOf(Runnable call) {
        return assertThrows(FuhitoException.class, call::run).errorCode();
    }

    private static List<String> summaryOf(List<ExternalIdService.View> views) {
        return views.stream().map(v -> v.source() + "=" + v.externalId() + (v.own() ? " own" : "")).toList();
    }

    @Test
    void aResourceGetsTheIdsOfMoreSystemsAndIsFoundByEach() {
        ExternalIdService.Put payroll = service.putExternalId("ORG_UNIT", resourceNamed("ward"),
                sourceSystem("payroll"), "P-9");
        service.putExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("budget"), "B-3");

        assertTrue(payroll.created());
        assertFalse(payroll.view().own());
        assertEquals(List.of("hr=W-1 own", "budget=B-3", "payroll=P-9"),
                summaryOf(service.listOfResource("ORG_UNIT", resourceNamed("ward"))));
        assertEquals(WARD, service.lookUpExternalId("ORG_UNIT", sourceSystem("payroll"), "P-9").resourceId());
        assertTrue(service.lookUpExternalId("ORG_UNIT", sourceSystem("hr"), "W-1").own());
        assertEquals(List.of(), summaryOf(service.listOfResource("ORG_UNIT", resourceNamed("clinic"))));

        // A second put for the same system replaces the ID, also the one of the system that made the resource.
        ExternalIdService.Put replaced = service.putExternalId("ORG_UNIT", resourceNamed("ward"),
                sourceSystem("payroll"), "P-10");
        assertFalse(replaced.created());
        assertEquals(payroll.view().rowId(), replaced.view().rowId());
        assertEquals("external_id.unknown",
                errorCodeOf(() -> service.lookUpExternalId("ORG_UNIT", sourceSystem("payroll"), "P-9")));
        ExternalIdService.Put own = service.putExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("hr"), "W-2");
        assertFalse(own.created());
        assertTrue(own.view().own());
        assertFalse(service.putExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("hr"), "W-2").created());
        assertEquals(sourceSystem("payroll"),
                service.removeExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("payroll")).source());
        assertEquals(List.of("hr=W-2 own", "budget=B-3"),
                summaryOf(service.listOfResource("ORG_UNIT", resourceNamed("ward"))));
    }

    @Test
    void theIdOfTheSystemThatMadeAResourceCanGoAndTheResourceKeepsTheSystem() {
        service.removeExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("hr"));

        assertEquals(List.of(), summaryOf(service.listOfResource("ORG_UNIT", resourceNamed("ward"))));
        assertEquals("external_id.unknown",
                errorCodeOf(() -> service.lookUpExternalId("ORG_UNIT", sourceSystem("hr"), "W-1")));
        assertEquals(Optional.of(new ExternalIdRow.Origin(sourceSystem("hr"))),
                store.originOf(ResourceKind.ORG_UNIT, WARD));
        // Another resource may take the ID now.
        assertEquals(CLINIC,
                service.putExternalId("ORG_UNIT", resourceNamed("clinic"), sourceSystem("hr"),
                "W-1").view().resourceId());
        // The ID of the system that made the resource is new again.
        assertTrue(service.putExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("hr"), "W-2").created());
    }

    @Test
    void oneIdNamesOneResource() {
        service.putExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("payroll"), "P-9");

        assertEquals("external_id.taken",
                errorCodeOf(() -> service.putExternalId("ORG_UNIT", resourceNamed("clinic"), sourceSystem("payroll"),
                "P-9")));
        assertEquals("external_id.taken",
                errorCodeOf(() -> service.putExternalId("ORG_UNIT", resourceNamed("clinic"), sourceSystem("hr"),
                "W-1")));
        assertEquals("external_id.resource_unknown",
                errorCodeOf(() -> service.putExternalId("ORG_UNIT", resourceNamed("nope"), sourceSystem("payroll"),
                "P-1")));
        assertEquals("external_id.resource_unknown",
                errorCodeOf(() -> service.putExternalId("PERSON", resourceNamed("ward"), sourceSystem("payroll"),
                "P-1")));
        assertEquals("invalid.required",
                errorCodeOf(() -> service.putExternalId("ORG_UNIT", resourceNamed("clinic"), null, "P-1")));
        assertEquals("external_id.bad_value",
                errorCodeOf(() -> service.putExternalId("ORG_UNIT", resourceNamed("clinic"), sourceSystem("payroll"),
                " ")));
        assertEquals("invalid.choice", errorCodeOf(() -> service.listOfResource("ROOM", resourceNamed("ward"))));
        assertEquals("external_id.not_found",
                errorCodeOf(() -> service.removeExternalId("ORG_UNIT", resourceNamed("clinic"),
                sourceSystem("payroll"))));
        // The same ID in another kind of resource is another ID.
        store.addResource(ResourceKind.PERSON, uuidOf("nurse"), null);
        assertEquals(idNamed("nurse", PersonId::new),
                service.putExternalId("PERSON", resourceNamed("nurse"), sourceSystem("payroll"),
                "P-9").view().resourceId());
    }

    @Test
    void anIdHasNoSpacesAroundIt() {
        for (String padded : List.of(" P-1", "P-1 ", "P-1　", "P-1\n")) {
            FuhitoException e = assertThrows(FuhitoException.class,
                    () -> service.putExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("payroll"), padded));
            assertEquals("invalid.surrounding_space", e.errorCode());
            assertEquals(Map.of("field", "externalId"), e.messageParams());
        }
        assertEquals(List.of("hr=W-1 own"), summaryOf(service.listOfResource("ORG_UNIT", resourceNamed("ward"))));
        assertEquals("P 1",
                service.putExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("payroll"),
                "P 1").view().externalId());
    }

    @Test
    void anIdFitsItsColumnByCharacters() {
        String fits = "😀".repeat(255);
        assertEquals(fits,
                service.putExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("payroll"),
                fits).view().externalId());
        assertEquals("external_id.bad_value",
                errorCodeOf(() -> service.putExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("payroll"),
                        "😀".repeat(256))));
    }

    @Test
    void readsTheIdsOfManyResourcesAtOnce() {
        service.putExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("payroll"), "P-9");
        service.putExternalId("ORG_UNIT", resourceNamed("clinic"), sourceSystem("payroll"), "P-8");

        ExternalIdLists lists = service.readLists(ResourceKind.ORG_UNIT,
                List.of(WARD, CLINIC, idNamed("nope", OrgUnitId::new)));

        assertEquals(1, store.batchReads);
        assertEquals(List.of("hr W-1", "payroll P-9"), lists.ofResource(WARD, sourceSystem("hr")).stream()
                .map(id -> id.source() + " " + id.externalId()).toList());
        assertEquals("P-8", lists.externalIdOf(CLINIC, sourceSystem("payroll")));
        assertNull(lists.externalIdOf(CLINIC, null));
        assertEquals(List.of(), lists.ofResource(idNamed("nope", OrgUnitId::new), null));
        assertEquals(List.of(), ExternalIdLists.NONE.ofResource(WARD, sourceSystem("hr")));
        assertEquals(Optional.of(WARD), service.resourceOf(IdKind.ORG_UNIT, sourceSystem("payroll"), "P-9"));
        assertEquals(Optional.of("P-9"), service.externalIdOf(ResourceKind.ORG_UNIT, WARD, sourceSystem("payroll")));
        assertEquals(Optional.empty(), service.externalIdOf(ResourceKind.ORG_UNIT, WARD, sourceSystem("budget")));
    }

    @Test
    void aCreateStoresItsIdAfterTheCheckAndOnlyThen() {
        store.addResource(ResourceKind.HIERARCHY, uuidOf("taken"), null);
        service.putExternalId("HIERARCHY", resourceNamed("taken"), sourceSystem("hr"), "H-1");
        List<String> created = new ArrayList<>();

        assertEquals("external_id.taken", errorCodeOf(() -> service.createWithId(IdKind.HIERARCHY, sourceSystem("hr"),
                "H-1", () -> {
            created.add("project");
            return idNamed("project", HierarchyId::new);
        }, id -> id)));
        assertEquals("invalid.required",
                errorCodeOf(() -> service.createWithId(IdKind.HIERARCHY, null, "H-2",
                        () -> idNamed("x", HierarchyId::new), id -> id)));
        assertEquals(List.of(), created);

        HierarchyId project = service.createWithId(IdKind.HIERARCHY, sourceSystem("hr"), "H-2", () -> {
            store.addResource(ResourceKind.HIERARCHY, uuidOf("project"), null);
            return idNamed("project", HierarchyId::new);
        }, id -> id);
        // A kind that keeps no source has no ID of its own system.
        assertEquals(List.of("hr=H-2"), summaryOf(service.listOfResource(ResourceKind.HIERARCHY, project)));
        RefKindId site = idNamed("site", RefKindId::new);
        assertEquals(site, service.createWithId(IdKind.REF_KIND, null, null, () -> site, id -> id));
        assertEquals(List.of(), store.ofResource(ResourceKind.REF_KIND, site));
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
        ExternalIdService checking = new ExternalIdService(store, source -> asked.add(source.value()));

        checking.putExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("payroll"), "P-9");
        checking.putExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("hr"), "W-2");
        checking.removeExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("payroll"));
        checking.createWithId(IdKind.UNIT_ROLE, sourceSystem("sheet"), "R-1", () -> idNamed("role", UnitRoleId::new),
                id -> id);
        checking.writeWithId(IdKind.UNIT_ROLE, idNamed("role", UnitRoleId::new), sourceSystem("sheet"), "R-2",
                () -> "role");
        assertEquals(Optional.of(WARD), checking.resourceForWrite(IdKind.ORG_UNIT, sourceSystem("hr"), "W-2"));
        checking.requireSource(sourceSystem("budget"));

        assertEquals(List.of("payroll", "hr", "payroll", "sheet", "sheet", "hr", "budget"), asked);
    }

    @Test
    void aWriteThatGivesWhatIsStoredAsksForNoSystem() {
        List<String> asked = new ArrayList<>();
        ExternalIdService checking = new ExternalIdService(store, source -> asked.add(source.value()));
        store.insertNew(new ExternalIdRow(externalIdRowId("row-r"), ResourceKind.UNIT_ROLE,
                idNamed("role", UnitRoleId::new), sourceSystem("sheet"), "R-1", 1));

        assertFalse(checking.putExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("hr"), "W-1").created());
        checking.writeWithId(IdKind.UNIT_ROLE, idNamed("role", UnitRoleId::new), sourceSystem("sheet"), "R-1",
                () -> "role");
        checking.writeWithId(IdKind.UNIT_ROLE, idNamed("role", UnitRoleId::new), null, null, () -> "role");
        checking.createWithId(IdKind.UNIT_ROLE, null, null, () -> idNamed("other", UnitRoleId::new), id -> id);
        assertEquals(Optional.of(WARD), checking.resourceOf(IdKind.ORG_UNIT, sourceSystem("hr"), "W-1"));
        assertEquals(WARD, checking.lookUpExternalId("ORG_UNIT", sourceSystem("hr"), "W-1").resourceId());
        assertEquals("external_id.not_found",
                errorCodeOf(() -> checking.removeExternalId("ORG_UNIT", resourceNamed("ward"),
                sourceSystem("payroll"))));

        assertEquals(List.of(), asked);
    }

    @Test
    void aWriteForASystemThatTheCallerMayNotWriteForStoresNothing() {
        ExternalIdService checking = new ExternalIdService(store, source -> {
            throw new IllegalStateException(source.value());
        });

        assertEquals("payroll", assertThrows(IllegalStateException.class,
                () -> checking.putExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("payroll"),
                "P-9")).getMessage());
        // The caller learns that it may not write before it learns that the ID names another resource.
        assertEquals("hr", assertThrows(IllegalStateException.class,
                () -> checking.putExternalId("ORG_UNIT", resourceNamed("clinic"), sourceSystem("hr"),
                "W-1")).getMessage());
        assertEquals("hr", assertThrows(IllegalStateException.class,
                () -> checking.removeExternalId("ORG_UNIT", resourceNamed("ward"), sourceSystem("hr"))).getMessage());
        List<String> created = new ArrayList<>();
        assertEquals("sheet", assertThrows(IllegalStateException.class,
                () -> checking.createWithId(IdKind.UNIT_ROLE, sourceSystem("sheet"), "R-1", () -> {
                    created.add("role");
                    return idNamed("role", UnitRoleId::new);
                }, id -> id)).getMessage());

        assertEquals(List.of(), created);
        assertEquals(List.of("hr=W-1 own"), summaryOf(service.listOfResource("ORG_UNIT", resourceNamed("ward"))));
        assertEquals(List.of(), summaryOf(service.listOfResource("ORG_UNIT", resourceNamed("clinic"))));
    }

    @Test
    void aRecordOfAMaskedPersonTakesNoIdAndKeepsNoneThatItIsCreatedWith() {
        store.addResource(ResourceKind.PERIOD_OF_SERVICE, uuidOf("old"), null);
        store.addResource(ResourceKind.PERIOD_OF_SERVICE, uuidOf("current"), null);
        store.addResource(ResourceKind.PERSON, uuidOf("left"), null);
        ExternalIdService guarding = new ExternalIdService(store, new MaskedOnly("left")
                .withRecord(ResourceKind.PERIOD_OF_SERVICE, uuidOf("old"), "left")
                        .withRecord(ResourceKind.PERIOD_OF_SERVICE, uuidOf("new"), "left")
                        .toGuards());

        assertEquals("left externalId",
                MaskedOnly.refusedField(
                        () -> guarding.putExternalId("PERIOD_OF_SERVICE", resourceNamed("old"), sourceSystem("hr"),
                        "E-1")));
        assertEquals("left externalId",
                MaskedOnly.refusedField(() -> guarding.putExternalId("PERSON", resourceNamed("left"),
                sourceSystem("hr"), "P-1")));
        assertEquals("left externalId",
                MaskedOnly.refusedField(() -> guarding.createWithId(IdKind.PERIOD_OF_SERVICE, sourceSystem("hr"), "E-2",
                        () -> idNamed("new", PeriodOfServiceId::new), id -> id)));

        // A record that is created with no ID passes, and so does a record of another person.
        PeriodOfServiceId fresh = idNamed("new", PeriodOfServiceId::new);
        assertEquals(fresh, guarding.createWithId(IdKind.PERIOD_OF_SERVICE, null, null, () -> fresh, id -> id));
        assertTrue(guarding.putExternalId("PERIOD_OF_SERVICE", resourceNamed("current"), sourceSystem("hr"),
                "E-3").created());
        assertEquals(List.of(),
                store.ofResource(ResourceKind.PERIOD_OF_SERVICE, idNamed("old", PeriodOfServiceId::new)));
        assertEquals(List.of(), store.ofResource(ResourceKind.PERSON, idNamed("left", PersonId::new)));
    }

    @Test
    void onlyAPersonIsRefusedAnIdThatAMaskOrAnEraseRemoved() {
        store.addResource(ResourceKind.PERSON, uuidOf("back"), null);
        ExternalIdService guarding = new ExternalIdService(store,
                new Guards(SourceAccess.ANY, MaskedPeople.NONE, (source, externalId) -> externalId.equals("P-1"),
                        ErasedUsers.NONE));

        assertEquals("external_id.removed",
                errorCodeOf(() -> guarding.putExternalId("PERSON", resourceNamed("back"), sourceSystem("hr"), "P-1")));

        assertTrue(guarding.putExternalId("ORG_UNIT", resourceNamed("clinic"), sourceSystem("hr"), "P-1").created());
        assertTrue(guarding.putExternalId("PERSON", resourceNamed("back"), sourceSystem("hr"), "P-2").created());
        assertEquals(List.of("hr=P-2"), summaryOf(guarding.listOfResource("PERSON", resourceNamed("back"))));
    }

    @Test
    void aLookUpTakesOnlyTheFormThatAWriteTakes() {
        assertEquals("external_id.bad_value",
                errorCodeOf(() -> service.lookUpExternalId("ORG_UNIT", sourceSystem("hr"), "x".repeat(256))));
        assertEquals("invalid.surrounding_space",
                errorCodeOf(() -> service.lookUpExternalId("ORG_UNIT", sourceSystem("hr"), " W-1")));
        assertEquals(List.of("hr=W-1 own"), summaryOf(service.listOfResource("ORG_UNIT", resourceNamed("ward"))));
    }
}
