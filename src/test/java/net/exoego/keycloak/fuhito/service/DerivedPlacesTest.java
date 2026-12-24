package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.assignmentId;
import static net.exoego.keycloak.fuhito.service.TestIds.assignmentRowId;
import static net.exoego.keycloak.fuhito.service.TestIds.hierarchyId;
import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.TestIds.periodOfServiceId;
import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DerivedPlacesTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC);

    private final MemoryOrgUnitStore store = new MemoryOrgUnitStore();
    private final MemoryAssignmentStore assignments = new MemoryAssignmentStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final MemoryPlaceStore places = new MemoryPlaceStore(store, assignments);
    private final OrgUnitService service = new OrgUnitService(
            new OrgUnitStores(store, new MemoryExternalIdStore(), assignments, refItems),
            Today.ofClock(CLOCK), AttributeRules.NONE, places);
    private final OrgUnitReadService orgUnitReads = service.readService();

    // A hospital in Tokyo with a ward and a clinic in Osaka. A nurse is in the ward, and a doctor in the clinic.
    private final OrgUnitId hospital;
    private final OrgUnitId ward;
    private final OrgUnitId clinic;

    DerivedPlacesTest() {
        for (String code : List.of("tokyo", "osaka", "kyoto")) {
            refItems.insertItem(RefItem
                    .ofKind(itemId("WORK_LOCATION-" + code), RefKind.WORK_LOCATION, TestIds.anyRefItemCode(code),
                            ItemNames.localizedEnglish(code)));
        }
        hospital = createUnit("Hospital", null, "tokyo");
        ward = createUnit("Ward", hospital, null);
        clinic = createUnit("Clinic", hospital, "osaka");
        assignToUnit("nurse", ward, null);
        assignToUnit("remote", ward, itemId("WORK_LOCATION-kyoto"));
        assignToUnit("doctor", clinic, null);
    }

    private OrgUnitId createUnit(String name, OrgUnitId parentId, String workLocation) {
        return service.createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames(name), null,
                TestCodes.workLocationCode(workLocation), null, parentId, LocalDate.parse("2026-04-01"), null, null,
                null, null)).unit().id();
    }

    private void assignToUnit(String id, OrgUnitId orgUnitId, RefItemId workLocationId) {
        assignments.rows.add(new Assignment(assignmentRowId(id + "-row"), assignmentId(id),
                periodOfServiceId(id + "-employment"), orgUnitId, ValidPeriod.startingAt(LocalDate.parse("2026-04-01")),
                null, null, null, workLocationId, null, false, true, null, 0, Map.of(), null, 1));
    }

    private static OrgUnitChange detailsWith(String name, String workLocation, LocalDate validFrom) {
        return new OrgUnitChange(validFrom, null, TestIds.languageOf("ja"), jaNames(name), null,
                TestCodes.workLocationCode(workLocation), null, null, null);
    }

    @Test
    void aNewWorkLocationCountsUpTheUnitsBelowAndTheAssignmentsThatTakeIt() {
        long version = store.units.get(ward).version();

        List<PropagatedChange> propagated = service.changeDetails(hospital, detailsWith("Hospital", "kyoto",
                LocalDate.parse("2026-05-01"))).propagated();

        assertEquals(List.of(new PropagatedChange(DerivedValue.ORG_UNIT_EFFECTIVE_WORK_LOCATION, ward.value()),
                new PropagatedChange(DerivedValue.ASSIGNMENT_EFFECTIVE_WORK_LOCATION, assignmentId("nurse").value())),
                propagated);
        assertEquals(List.of(ward), places.countedUnits);
        assertEquals(List.of(assignmentId("nurse")), places.countedAssignments);
        assertEquals(version + 1, store.units.get(ward).version());
    }

    @Test
    void aUnitWithBothValuesOfItsOwnReadsNothingAboveIt() {
        refItems.insertItem(RefItem
                .ofKind(itemId("COST_CENTER-cc"), RefKind.COST_CENTER, TestIds.anyRefItemCode("cc"),
                        ItemNames.localizedEnglish("cc")));
        OrgUnitId full = service.createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames("Full"), null,
                TestCodes.workLocationCode("tokyo"), TestCodes.costCenterCode("cc"), hospital,
                LocalDate.parse("2026-04-01"), null, null, null, null)).unit().id();
        assignToUnit("full", full, null);
        int reads = store.defaultsReads;

        List<PropagatedChange> propagated = service.changeDetails(full,
                new OrgUnitChange(LocalDate.parse("2026-05-01"), null, TestIds.languageOf("ja"),
                jaNames("Full"), null, TestCodes.workLocationCode("osaka"), TestCodes.costCenterCode("cc"), null,
                null)).propagated();

        assertEquals(List.of(new PropagatedChange(DerivedValue.ASSIGNMENT_EFFECTIVE_WORK_LOCATION,
                assignmentId("full").value())), propagated);
        // The read of the unit in the answer is the only one.
        assertEquals(reads + 1, store.defaultsReads);
    }

    @Test
    void aChangeThatKeepsTheWorkLocationAndTheCostCenterReadsNothingBelow() {
        store.hierarchyCodes.put(hierarchyId("project-id"), TestIds.hierarchyCode("project"));
        assertEquals(List.of(), service.changeDetails(hospital, detailsWith("General hospital", "tokyo",
                LocalDate.parse("2026-05-01")))
                .propagated());
        assertEquals(List.of(), service.moveOrgUnit(clinic, null, LocalDate.parse("2026-05-01"),
                TestIds.hierarchyCode("project")).propagated());
        assertEquals(List.of(), places.countedUnits);
    }

    @Test
    void aMoveChangesTheMovedUnitAndTheReadsBelowIt() {
        OrgUnitId annex = createUnit("Annex", clinic, null);
        assignToUnit("clerk", annex, null);

        List<PropagatedChange> propagated = service.moveOrgUnit(annex, ward,
                LocalDate.parse("2026-05-01")).propagated();

        assertEquals(List.of(new PropagatedChange(DerivedValue.ASSIGNMENT_EFFECTIVE_WORK_LOCATION,
                assignmentId("clerk").value())), propagated);
    }

    @Test
    void aWriteGivesTheUnitsThatTheRequestWritesItselfNoPropagatedChange() {
        List<PropagatedChange> propagated = service.alsoWriting(Set.of(ward))
                .changeDetails(hospital, detailsWith("Hospital", "kyoto", LocalDate.parse("2026-04-01"))).propagated();

        assertEquals(List.of(new PropagatedChange(DerivedValue.ASSIGNMENT_EFFECTIVE_WORK_LOCATION,
                assignmentId("nurse").value())), propagated);
    }

    @Test
    void aReorganizationGivesTheStepThatChangedAReadItsPropagatedChange() {
        List<ReorganizationService.Result> results = new ReorganizationService(service).applySteps(
                LocalDate.parse("2026-05-01"),
                List.of(new ReorganizationStep("change", null, hospital, null,
                        orgUnitReads.versionOf(hospital), null, null, null, "ja",
                        LanguageTags.keysAsText(jaNames("Hospital")), null, "kyoto",
                        null, null, null, null, null)),
                ids -> { });

        assertEquals(List.of(new PropagatedChange(DerivedValue.ORG_UNIT_EFFECTIVE_WORK_LOCATION, ward.value()),
                new PropagatedChange(DerivedValue.ASSIGNMENT_EFFECTIVE_WORK_LOCATION, assignmentId("nurse").value())),
                results.getFirst().propagated());
        assertTrue(ReorganizationService.changesOtherReads(List.of(new ReorganizationStep("move", null, ward,
                null, 1L, null, null, null, null, null, null, null, null, null, null, null, null))));
        assertFalse(ReorganizationService.changesOtherReads(List.of(new ReorganizationStep("end", null, ward,
                null, 1L, null, null, null, null, null, null, null, null, null, null, null, null))));
        assertFalse(ReorganizationService.changesOtherReads(null));
    }

    @Test
    void aChangeOfDetailsCanChangeOtherReadsWhenItGivesAnotherWorkLocationOrCostCenter() {
        assertFalse(orgUnitReads.changesPlaces(hospital, LocalDate.parse("2026-05-01"), "tokyo", null));
        assertTrue(orgUnitReads.changesPlaces(hospital, LocalDate.parse("2026-05-01"), "kyoto", null));
        assertTrue(orgUnitReads.changesPlaces(hospital, LocalDate.parse("2026-05-01"), "tokyo", "cc"));
        assertTrue(orgUnitReads.changesPlaces(hospital, LocalDate.parse("2020-01-01"), "tokyo", null));
    }

    @Test
    void anAssignmentInAnotherTimeZoneReadsTheDateOfItsUnit() {
        // It is still June 30 for the ward when July 1 starts in the realm.
        LocalDate july = LocalDate.parse("2026-07-01");
        Today twoDays = new Today() {
            @Override
            public LocalDate ofRealm() {
                return july;
            }

            @Override
            public LocalDate ofUnit(OrgUnitId orgUnitId) {
                return orgUnitId.equals(ward) ? july.minusDays(1) : july;
            }

            @Override
            public Set<LocalDate> datesEverywhere() {
                return Set.of(july, july.minusDays(1));
            }
        };
        OrgUnitService zoned = new OrgUnitService(
                new OrgUnitStores(store, new MemoryExternalIdStore(), assignments, refItems),
                twoDays, AttributeRules.NONE, places);

        List<PropagatedChange> propagated = zoned.changeDetails(hospital, detailsWith("Hospital", "kyoto",
                LocalDate.parse("2026-07-01"))).propagated();

        assertEquals(List.of(new PropagatedChange(DerivedValue.ORG_UNIT_EFFECTIVE_WORK_LOCATION, ward.value())),
                propagated);
    }
}
