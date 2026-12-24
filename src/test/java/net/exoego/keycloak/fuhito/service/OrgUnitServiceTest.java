package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersionId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.UnitCategories;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.assignmentId;
import static net.exoego.keycloak.fuhito.service.TestIds.assignmentRowId;
import static net.exoego.keycloak.fuhito.service.TestIds.employmentId;
import static net.exoego.keycloak.fuhito.service.TestIds.externalId;
import static net.exoego.keycloak.fuhito.service.TestIds.hierarchyId;
import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.TestIds.orgUnitVersionId;
import static net.exoego.keycloak.fuhito.service.TestIds.periodOfServiceId;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static net.exoego.keycloak.fuhito.service.TestIds.sourceSystem;
import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrgUnitServiceTest {

    private static final UnitCategories LEGAL_ENTITIES = UnitCategories.keepOnly(UnitCategory.LEGAL_ENTITY);
    private static final UnitCategories LATERALS = UnitCategories.keepOnly(UnitCategory.LATERAL_UNIT);

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    // 2026-06-15 in Tokyo. It is still 2026-06-14 in UTC.
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-06-14T16:00:00Z"), ZoneId.of("Asia/Tokyo"));

    private final MemoryOrgUnitStore store = new MemoryOrgUnitStore();
    private final MemoryAssignmentStore assignments = new MemoryAssignmentStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final OrgUnitService service = new OrgUnitService(
            new OrgUnitStores(store, externalIds, assignments, refItems), CLOCK);
    private final OrgUnitReadService reads = service.readService();

    private static NewOrgUnit namedUnit(String name, OrgUnitId parentId, LocalDate validFrom) {
        return NewOrgUnit.startingOn(validFrom, TestIds.languageOf("ja"), jaNames(name)).withParentId(parentId);
    }

    private FuhitoException failureOf(NewOrgUnit request) {
        return assertThrows(FuhitoException.class, () -> service.createOrgUnit(request));
    }

    private static OrgUnitQuery searchFor(String q, String code, String unitType, LocalDate asOf) {
        return new OrgUnitQuery(q, TestIds.orgUnitCode(code), TestCodes.unitTypeCode(unitType), null, false,
                null, asOf);
    }

    private static OrgUnitQuery rootsSearch(LocalDate asOf, String hierarchy, UnitCategories categories) {
        return new OrgUnitQuery(null, null, null, categories, true, TestIds.hierarchyCode(hierarchy), asOf);
    }

    private static OrgUnitQuery legalEntities(LocalDate asOf) {
        return new OrgUnitQuery(null, null, null, LEGAL_ENTITIES, false, null, asOf);
    }

    private RefItem unitType(String code, boolean active) {
        RefItem item = RefItem
                .ofKind(itemId("type-" + code), RefKind.UNIT_TYPE, TestIds.anyRefItemCode(code),
                        ItemNames.localizedEnglish(code))
                .withActive(active);
        refItems.insertItem(item);
        return item;
    }

    private OrgUnitId unitOfType(String name, String unitType, OrgUnitId parentId) {
        return service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames(name))
                .withUnitType(TestCodes.unitTypeCode(unitType)).withParentId(parentId)).unit().id();
    }

    @Test
    void readsTheVersionOfAUnit() {
        OrgUnitId hospital = service.createOrgUnit(namedUnit("X病院", null, LocalDate.parse("2026-04-01"))).unit().id();

        assertEquals(reads.historyOf(hospital).unit().version(), reads.versionOf(hospital));
        assertEquals("org_unit.not_found",
                assertThrows(FuhitoException.class, () -> reads.versionOf(unitId("nope"))).errorCode());
    }

    @Test
    void searchesUnitsAtAnyDepthByNameCodeAndType() {
        RefItem ward = unitType("ward", true);
        OrgUnitId hospital = service.createOrgUnit(namedUnit("X病院", null, LocalDate.parse("2026-04-01"))).unit().id();
        service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"),
                        Map.of(TestIds.languageOf("ja"), new OrgUnitName("1病棟", null, "いちびょうとう"),
                                TestIds.languageOf("en"), new OrgUnitName("Ward One", "W1", "ward one")))
                .withCode(TestIds.orgUnitCode("W1")).withUnitType(TestCodes.unitTypeCode("ward"))
                .withParentId(hospital));
        service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"),
                        Map.of(TestIds.languageOf("ja"), new OrgUnitName("2病棟", "二病", null)))
                .withCode(TestIds.orgUnitCode("W2")).withUnitType(TestCodes.unitTypeCode("ward"))
                .withParentId(hospital));
        Page all = Page.ofRequest(null, null);

        assertEquals(List.of("1病棟", "2病棟"),
                namesOf(reads.listOrgUnits(searchFor("病棟", null, null, null), all, null)));
        assertEquals(List.of("1病棟"), namesOf(reads.listOrgUnits(searchFor("ward ONE", null, null, null), all, null)));
        assertEquals(List.of("1病棟"), namesOf(reads.listOrgUnits(searchFor("いち", null, null, null), all, null)));
        assertEquals(List.of("2病棟"), namesOf(reads.listOrgUnits(searchFor("二病", null, null, null), all, null)));
        assertEquals(List.of("2病棟"), namesOf(reads.listOrgUnits(searchFor(null, "W2", null, null), all, null)));
        assertEquals(2, reads.countOrgUnits(searchFor(null, null, "ward", null)));
        assertEquals(3, reads.countOrgUnits(searchFor(" ", null, null, null)));
        // A unit with a phonetic name comes before the units with none.
        assertEquals(List.of("1病棟"),
                namesOf(reads.listOrgUnits(searchFor(null, null, null, null), Page.ofRequest(0, 1), null)));
        assertEquals(0, reads.countOrgUnits(searchFor("病棟", null, null, LocalDate.parse("2026-03-31"))));
        assertEquals(ward.id(), store.versionsOf(reads.listOrgUnits(searchFor(null, "W1", null, null), all, null)
                .getFirst()
                .unit().id()).getFirst().unitTypeId());
        assertEquals("org_unit.unit_type_unknown", assertThrows(FuhitoException.class,
                () -> reads.listOrgUnits(searchFor(null, null, "room", null), all, null)).errorCode());
    }

    @Test
    void aLateralUnitMaySitAnywhereButNoLineUnitIsBelowIt() {
        store.refItems = refItems;
        refItems.insertItem(MarkedItems.lateralType(itemId("type-committee"), "committee", "committee"));
        unitType("department", true);
        OrgUnitId hospital = unitOfType("Hospital", null, null);
        OrgUnitId committee = unitOfType("Safety", "committee", hospital);
        OrgUnitId sub = unitOfType("Drugs", "committee", committee);
        OrgUnitId union = unitOfType("Union", "committee", null);
        Page all = Page.ofRequest(null, null);

        assertEquals(UnitCategory.LATERAL_UNIT, reads.getOrgUnit(committee, null).unitCategory());
        assertEquals(UnitCategory.ORDINARY_UNIT, reads.getOrgUnit(hospital, null).unitCategory());
        assertEquals(List.of("Hospital", "Union"),
                namesOf(reads.listOrgUnits(rootsSearch(null, null, null), all, null)));
        assertEquals(List.of("Hospital"),
                namesOf(reads.listOrgUnits(rootsSearch(null, null, UnitCategories.allExcept(UnitCategory.LATERAL_UNIT)),
                all,
                null)));
        assertEquals(List.of("Union"), namesOf(reads.listOrgUnits(rootsSearch(null, null, LATERALS), all, null)));
        assertEquals(List.of("Safety", "Drugs"), namesOf(reads.listSubtree(hospital, null, null, LATERALS, all)));
        assertEquals(List.of("Hospital"),
                namesOf(reads.listSubtree(hospital, null, null, UnitCategories.allExcept(UnitCategory.LATERAL_UNIT),
                all)));
        assertEquals(List.of(),
                namesOf(reads.listChildren(hospital, null, null, UnitCategories.allExcept(UnitCategory.LATERAL_UNIT),
                all)));

        // A line unit is never below a lateral unit, whichever write would put it there.
        assertEquals("org_unit.line_below_lateral", failureOf(namedUnit("Ward", committee,
                LocalDate.parse("2026-05-01"))).errorCode());
        OrgUnitId ward = unitOfType("Ward", "department", hospital);
        assertEquals("org_unit.line_below_lateral",
                assertThrows(FuhitoException.class, () -> service.moveOrgUnit(ward, committee,
                LocalDate.parse("2026-07-01")))
                        .errorCode());
        assertEquals("org_unit.line_below_lateral", assertThrows(FuhitoException.class,
                () -> service.changeDetails(hospital,
                OrgUnitChange.startingOn(LocalDate.parse("2026-08-01"), TestIds.languageOf("ja"), jaNames("Hospital"))
                        .withUnitType(TestCodes.unitTypeCode("committee")))).errorCode());
        assertEquals("org_unit.line_below_lateral", assertThrows(FuhitoException.class,
                () -> service.changeDetails(sub,
                OrgUnitChange.startingOn(LocalDate.parse("2026-08-01"), TestIds.languageOf("ja"), jaNames("Drugs"))
                        .withUnitType(TestCodes.unitTypeCode("department")))).errorCode());
        assertEquals(List.of("Hospital", "Union"),
                namesOf(reads.listOrgUnits(rootsSearch(LocalDate.parse("2026-09-01"), null, null), all, null)));

        // A lateral unit can go below a line unit or another lateral.
        service.moveOrgUnit(union, hospital, LocalDate.parse("2026-09-01"));
        assertEquals(List.of("Hospital"),
                namesOf(reads.listOrgUnits(rootsSearch(LocalDate.parse("2026-09-01"), null, null), all, null)));

        // A unit that was a lateral unit before a date can take a line unit below it from that date.
        OrgUnitId board = unitOfType("Board", "committee", null);
        service.changeDetails(board,
                OrgUnitChange.startingOn(LocalDate.parse("2026-10-01"), TestIds.languageOf("ja"), jaNames("Board")));
        service.createOrgUnit(namedUnit("Office", board, LocalDate.parse("2026-10-01")));
    }

    private void rollupTypes() {
        store.refItems = refItems;
        refItems.insertItem(MarkedItems.rollupType(itemId("type-region"), "region", "region"));
        unitType("branch", true);
    }

    private static OrgUnitQuery rollupsSearch(UnitCategories categories, boolean roots) {
        return new OrgUnitQuery(null, null, null, categories, roots, null, null);
    }

    @Test
    void aRollupUnitGathersUnitsInAnotherHierarchyAndIsNotInTheDefaultOne() {
        rollupTypes();
        store.hierarchyCodes.put(hierarchyId("region-id"), TestIds.hierarchyCode("region"));
        OrgUnitId company = unitOfType("Company", null, null);
        OrgUnitId tokyo = unitOfType("Tokyo", "branch", company);
        OrgUnitId kanto = unitOfType("Kanto", "region", null);
        service.moveOrgUnit(tokyo, kanto, LocalDate.parse("2026-04-01"), TestIds.hierarchyCode("region"));
        Page all = Page.ofRequest(null, null);

        OrgUnitState read = reads.getOrgUnit(kanto, null);
        assertEquals(UnitCategory.ROLLUP_UNIT, read.unitCategory());
        assertNull(read.parentId());
        assertEquals(UnitCategory.ORDINARY_UNIT, reads.getOrgUnit(tokyo, null).unitCategory());
        // The reads of the default tree leave it out. The list of every unit has it.
        assertEquals(List.of("Company"), namesOf(reads.listOrgUnits(rootsSearch(null, null, null), all, null)));
        assertEquals(1, reads.countOrgUnits(rootsSearch(null, null, null)));
        assertEquals(List.of(),
                namesOf(reads.listOrgUnits(rollupsSearch(UnitCategories.keepOnly(UnitCategory.ROLLUP_UNIT), true), all,
                null)));
        assertEquals(List.of("Company"),
                namesOf(reads.listOrgUnits(rollupsSearch(UnitCategories.allExcept(UnitCategory.ROLLUP_UNIT), true), all,
                null)));
        assertEquals(List.of("Company", "Kanto", "Tokyo"),
                namesOf(reads.listOrgUnits(rollupsSearch(null, false), all, null)));
        assertEquals(List.of("Kanto"),
                namesOf(reads.listOrgUnits(rollupsSearch(UnitCategories.keepOnly(UnitCategory.ROLLUP_UNIT), false), all,
                null)));
        assertEquals(2, reads.countOrgUnits(rollupsSearch(UnitCategories.allExcept(UnitCategory.ROLLUP_UNIT), false)));
        assertEquals(List.of(), reads.listSubtree(kanto, null, null, null, all));
        assertEquals(0, reads.countSubtree(kanto, null, null, null));
        assertEquals(0,
                reads.countSubtree(kanto, null, TestIds.hierarchyCode("default"),
                UnitCategories.allExcept(UnitCategory.LATERAL_UNIT)));
        assertEquals(List.of(), reads.pathOf(kanto, null, null));
        assertEquals(List.of(), reads.pathOf(kanto, null, TestIds.hierarchyCode("default")));
        assertEquals(List.of(), reads.listChildren(kanto, null, null, null, all));
        assertEquals(List.of("Company", "Tokyo"), namesOf(reads.listSubtree(company, null, null, null, all)));
        assertEquals(List.of("Company", "Tokyo"), namesOf(reads.pathOf(tokyo, null, null)));
        // In the other hierarchy, it is a root with its children.
        assertEquals(List.of("Kanto"), namesOf(reads.listOrgUnits(rootsSearch(null, "region", null), all, null)));
        assertEquals(List.of("Kanto", "Tokyo"),
                namesOf(reads.listSubtree(kanto, null, TestIds.hierarchyCode("region"), null, all)));
        assertEquals(2, reads.countSubtree(kanto, null, TestIds.hierarchyCode("region"), null));
        assertEquals(List.of("Kanto", "Tokyo"), namesOf(reads.pathOf(tokyo, null, TestIds.hierarchyCode("region"))));
        assertEquals(List.of("Kanto"), namesOf(reads.pathOf(kanto, null, TestIds.hierarchyCode("region"))));
    }

    @Test
    void aRollupUnitHasNoParentAndNoChildInTheDefaultHierarchy() {
        rollupTypes();
        OrgUnitId company = unitOfType("Company", null, null);
        OrgUnitId tokyo = unitOfType("Tokyo", "branch", company);
        OrgUnitId kanto = unitOfType("Kanto", "region", null);

        FuhitoException below = failureOf(NewOrgUnit
                .startingOn(LocalDate.parse("2026-05-01"), TestIds.languageOf("ja"), jaNames("Kansai"))
                .withUnitType(TestCodes.unitTypeCode("region")).withParentId(company));
        assertEquals("org_unit.rollup_has_parent", below.errorCode());
        assertEquals(company.value(), below.messageParams().get("parentId"));
        assertEquals("2026-05-01", below.messageParams().get("date"));
        FuhitoException above = failureOf(namedUnit("Yokohama", kanto, LocalDate.parse("2026-05-01")));
        assertEquals("org_unit.rollup_has_child", above.errorCode());
        assertEquals(kanto.value(), above.messageParams().get("parentId"));
        assertEquals(Map.of("id", kanto.value(), "parentId", company.value(), "date", "2026-07-01"),
                assertThrows(FuhitoException.class, () -> service.moveOrgUnit(kanto, company,
                LocalDate.parse("2026-07-01")))
                        .messageParams());
        assertEquals("org_unit.rollup_has_child",
                assertThrows(FuhitoException.class, () -> service.moveOrgUnit(tokyo, kanto,
                LocalDate.parse("2026-07-01"))).errorCode());
        // Taking away a parent that it does not have changes nothing.
        assertNull(service.moveOrgUnit(kanto, null, LocalDate.parse("2026-07-01")).state().parentId());

        // A unit cannot get a rollup type from a date on which it has a parent or a child.
        assertEquals(Map.of("id", tokyo.value(), "parentId", company.value(), "date", "2026-08-01"), assertThrows(
                FuhitoException.class, () -> service.changeDetails(tokyo,
                OrgUnitChange.startingOn(LocalDate.parse("2026-08-01"), TestIds.languageOf("ja"), jaNames("Tokyo"))
                        .withUnitType(TestCodes.unitTypeCode("region")))).messageParams());
        FuhitoException parent = assertThrows(FuhitoException.class, () -> service.changeDetails(company,
                OrgUnitChange.startingOn(LocalDate.parse("2026-08-01"), TestIds.languageOf("ja"), jaNames("Company"))
                        .withUnitType(TestCodes.unitTypeCode("region"))));
        assertEquals("org_unit.rollup_has_child", parent.errorCode());
        assertEquals(Map.of("id", tokyo.value(), "parentId", company.value(), "date", "2026-08-01"),
                parent.messageParams());
        // A child that comes later in the period of the new type fails too, from its date.
        OrgUnitId later = unitOfType("Later", "branch", null);
        OrgUnitId child = unitOfType("Child", "branch", null);
        service.moveOrgUnit(child, later, LocalDate.parse("2026-10-01"));
        FuhitoException fromLater = assertThrows(FuhitoException.class, () -> service.changeDetails(later,
                OrgUnitChange.startingOn(LocalDate.parse("2026-08-01"), TestIds.languageOf("ja"), jaNames("Later"))
                        .withUnitType(TestCodes.unitTypeCode("region"))));
        assertEquals("org_unit.rollup_has_child", fromLater.errorCode());
        assertEquals("2026-10-01", fromLater.messageParams().get("date"));
        service.moveOrgUnit(child, null, LocalDate.parse("2026-10-01"));
        assertEquals(UnitCategory.ROLLUP_UNIT, service.changeDetails(later,
                OrgUnitChange.startingOn(LocalDate.parse("2026-08-01"), TestIds.languageOf("ja"), jaNames("Later"))
                        .withUnitType(TestCodes.unitTypeCode("region"))).state().unitCategory());
    }

    @Test
    void aUnitThatLeavesARollupTypeIsARootOfTheDefaultHierarchyFromThatDate() {
        rollupTypes();
        OrgUnitId company = unitOfType("Company", null, null);
        OrgUnitId kanto = unitOfType("Kanto", "region", null);
        Page all = Page.ofRequest(null, null);

        OrgUnitState left = service.changeDetails(kanto,
                OrgUnitChange.startingOn(LocalDate.parse("2026-10-01"), TestIds.languageOf("ja"), jaNames("Kanto"))
                        .withUnitType(TestCodes.unitTypeCode("branch"))).state();

        assertEquals(UnitCategory.ORDINARY_UNIT, left.unitCategory());
        assertEquals(List.of("Company"),
                namesOf(reads.listOrgUnits(rootsSearch(LocalDate.parse("2026-09-30"), null, null), all, null)));
        assertEquals(List.of("Company", "Kanto"),
                namesOf(reads.listOrgUnits(rootsSearch(LocalDate.parse("2026-10-01"), null, null), all, null)));
        assertEquals(List.of("Kanto"), namesOf(reads.pathOf(kanto, LocalDate.parse("2026-10-01"), null)));
        // From that date it can get a parent, but not before.
        assertEquals("org_unit.rollup_has_parent",
                assertThrows(FuhitoException.class, () -> service.moveOrgUnit(kanto, company,
                LocalDate.parse("2026-09-01")))
                        .errorCode());
        assertEquals(company, service.moveOrgUnit(kanto, company, LocalDate.parse("2026-10-01")).state().parentId());
        assertEquals(List.of("Company", "Kanto"), namesOf(reads.listSubtree(company, LocalDate.parse("2026-10-01"),
                null, null, all)));
    }

    @Test
    void aLaterEndDoesNotPutAUnitBelowARollupUnit() {
        rollupTypes();
        OrgUnitId area = unitOfType("Area", "branch", null);
        OrgUnitId shop = unitOfType("Shop", "branch", area);
        service.endOrgUnit(shop, LocalDate.parse("2026-10-01"));
        service.changeDetails(area,
                OrgUnitChange.startingOn(LocalDate.parse("2026-10-01"), TestIds.languageOf("ja"), jaNames("Area"))
                        .withUnitType(TestCodes.unitTypeCode("region")));

        assertEquals("org_unit.rollup_has_child",
                assertThrows(FuhitoException.class, () -> service.removeEnd(shop)).errorCode());
        assertEquals("org_unit.rollup_has_child",
                assertThrows(FuhitoException.class, () -> service.endOrgUnit(shop,
                LocalDate.parse("2026-11-01"))).errorCode());
    }

    @Test
    void aRollupUnitTakesNoWorkLocationOrCostCenterFromAbove() {
        rollupTypes();
        store.hierarchyCodes.put(hierarchyId("region-id"), TestIds.hierarchyCode("region"));
        createPlace(RefKind.WORK_LOCATION, "tokyo", true);
        createPlace(RefKind.WORK_LOCATION, "japan", true);
        createPlace(RefKind.COST_CENTER, "cc-hq", true);
        OrgUnitId company = createPlaced("Company", null, "tokyo", "cc-hq");
        OrgUnitId japan = service.createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames("Japan"),
                TestCodes.unitTypeCode("region"), TestCodes.workLocationCode("japan"), null, null,
                LocalDate.parse("2026-04-01"), null, null, null, null)).unit().id();
        OrgUnitId kanto = unitOfType("Kanto", "region", null);
        OrgUnitId branch = unitOfType("Tokyo", "branch", company);
        service.moveOrgUnit(kanto, japan, LocalDate.parse("2026-04-01"), TestIds.hierarchyCode("region"));
        service.moveOrgUnit(branch, kanto, LocalDate.parse("2026-04-01"), TestIds.hierarchyCode("region"));
        Page all = Page.ofRequest(null, null);

        assertEquals("japan null japan null", placesOf(reads.getOrgUnit(japan, null)));
        assertEquals("null null null null", placesOf(reads.getOrgUnit(kanto, null, TestIds.hierarchyCode("region"))));
        // A unit that it gathers keeps the values that the default hierarchy gives.
        assertEquals(List.of("japan null japan null", "null null null null", "null null tokyo cc-hq"),
                reads.listSubtree(japan, null, TestIds.hierarchyCode("region"), null,
                all).stream().map(OrgUnitServiceTest::placesOf)
                        .toList());
    }

    @Test
    void createsARootWithOnlyANameAndADate() {
        OrgUnitState state = service.createOrgUnit(namedUnit("Clinic", null, LocalDate.parse("2026-04-01")));

        assertEquals(36, state.unit().id().value().length());
        assertNull(state.version().code());
        assertNull(state.unit().keycloakOrganizationId());
        assertNull(state.parentId());
        assertNull(state.unitType());
        OrgUnitVersion version = state.version();
        assertEquals(state.unit().id(), version.orgUnitId());
        assertEquals(ValidPeriod.startingAt(LocalDate.of(2026, 4, 1)), version.period());
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new OrgUnitName("Clinic", null, null)),
                version.names());
        assertNull(version.unitTypeId());
        assertEquals(0, version.displayOrder());
        assertEquals(Map.of(), version.attributes());
        assertTrue(store.links.isEmpty());
    }

    @Test
    void createsAChildWithEveryValue() {
        RefItem department = unitType("department", true);
        OrgUnitId parentId = service.createOrgUnit(namedUnit("Hospital", null,
                LocalDate.parse("2026-04-01"))).unit().id();

        OrgUnitState state = service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"),
                        Map.of(TestIds.languageOf("ja"), new OrgUnitName("内科", "内", "ないか"), TestIds.languageOf("en-US"),
                                new OrgUnitName("Internal Medicine", "IM", null)))
                .withCode(TestIds.orgUnitCode("naika")).withUnitType(TestCodes.unitTypeCode("department"))
                .withParentId(parentId).withDisplayOrder(3).withAttributes(Map.of("floor", 2))
                .withExternalId(externalId("D-001")).withSource(sourceSystem("hr-system")));

        assertEquals(TestIds.orgUnitCode("naika"), state.version().code());
        assertEquals(Optional.of(state.unit().id().value()),
                externalIds.idOf(ExternalIdRow.ResourceKind.ORG_UNIT, "hr-system", "D-001"));
        assertEquals(sourceSystem("hr-system"), state.unit().source());
        assertEquals(TestCodes.unitTypeCode("department"), state.unitType());
        assertEquals(parentId, state.parentId());
        OrgUnitVersion version = state.version();
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new OrgUnitName("内科",
                "内", "ないか"), TestIds.languageOf("en-US"), new OrgUnitName("Internal Medicine", "IM", null))),
                version.names());
        assertEquals(department.id(), version.unitTypeId());
        assertEquals(3, version.displayOrder());
        assertEquals(Map.of("floor", 2), version.attributes());

        OrgUnitLink link = store.links.getFirst();
        assertEquals(36, link.id().value().length());
        assertEquals(MemoryHierarchyStore.DEFAULT_ID, link.hierarchyId());
        assertEquals(state.unit().id(), link.childId());
        assertEquals(parentId, link.parentId());
        assertEquals(version.period(), link.period());
    }

    @Test
    void aChildMayStartAfterItsParent() {
        OrgUnitId parentId = service.createOrgUnit(namedUnit("Hospital", null,
                LocalDate.parse("2026-04-01"))).unit().id();

        assertEquals(parentId, service.createOrgUnit(namedUnit("Ward", parentId,
                LocalDate.parse("2027-01-01"))).parentId());
    }

    @Test
    void rejectsBadValues() {
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.createOrgUnit(null)).errorCode());
        assertEquals("invalid.required", failureOf(namedUnit("x", null, null)).errorCode());
        assertEquals("invalid.name", failureOf(namedUnit(" ", null, LocalDate.parse("2026-04-01"))).errorCode());
        assertTrue(store.units.isEmpty());
    }

    @Test
    void aCodeChangesOnADateAndIsFreeForAnotherUnitFromThere() {
        OrgUnitId old = service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Old"))
                .withCode(TestIds.orgUnitCode("A100"))).unit().id();
        service.changeDetails(old,
                OrgUnitChange.startingOn(LocalDate.parse("2027-04-01"), TestIds.languageOf("ja"), jaNames("Old"))
                        .withCode(TestIds.orgUnitCode("B100")));

        OrgUnitId next = service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2027-04-01"), TestIds.languageOf("ja"), jaNames("Next"))
                .withCode(TestIds.orgUnitCode("A100"))).unit().id();
        assertEquals("org_unit.code_taken",
                failureOf(NewOrgUnit
                        .startingOn(LocalDate.parse("2027-03-01"), TestIds.languageOf("ja"), jaNames("Early"))
                        .withCode(TestIds.orgUnitCode("A100"))).errorCode());
        assertEquals("org_unit.code_taken", assertThrows(FuhitoException.class, () -> service.changeDetails(old,
                OrgUnitChange.startingOn(LocalDate.parse("2028-04-01"), TestIds.languageOf("ja"), jaNames("Old"))
                        .withCode(TestIds.orgUnitCode("A100")))).errorCode());
        assertEquals(old,
                store.findUnitByCode(TestIds.orgUnitCode("A100"), LocalDate.of(2027, 3, 31)).orElseThrow().id());
        assertEquals(next,
                store.findUnitByCode(TestIds.orgUnitCode("A100"), LocalDate.of(2027, 4, 1)).orElseThrow().id());
        assertEquals(TestIds.orgUnitCode("B100"),
                reads.getOrgUnit(old, LocalDate.parse("2027-04-01")).version().code());
    }

    @Test
    void aLongerPeriodKeepsTheCodeFree() {
        OrgUnitId old = service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Sales"))
                .withCode(TestIds.orgUnitCode("SALES"))).unit().id();
        service.endOrgUnit(old, LocalDate.parse("2027-04-01"));
        service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2027-04-01"), TestIds.languageOf("ja"), jaNames("New sales"))
                .withCode(TestIds.orgUnitCode("SALES")));

        assertEquals("org_unit.code_taken", endFailure(old, LocalDate.parse("2027-05-01")).errorCode());
        assertEquals("org_unit.code_taken",
                assertThrows(FuhitoException.class, () -> service.removeEnd(old)).errorCode());
        assertEquals("2027-04-01", reads.getOrgUnit(old,
                LocalDate.parse("2027-03-31")).version().period().to().toString());
    }

    @Test
    void rejectsAnExternalIdThatIsTakenOrBad() {
        service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Ward"))
                .withExternalId(externalId("H-1")).withSource(sourceSystem("hr")));

        assertEquals("external_id.taken",
                failureOf(NewOrgUnit
                        .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Other"))
                        .withExternalId(externalId("H-1")).withSource(sourceSystem("hr"))).errorCode());
        // The same ID of another system is free.
        service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Other"))
                .withExternalId(externalId("H-1")).withSource(sourceSystem("payroll")));
    }

    @Test
    void rejectsACodeThatIsTaken() {
        NewOrgUnit request = NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("x"))
                .withCode(TestIds.orgUnitCode("hq"));
        service.createOrgUnit(request);

        FuhitoException e = failureOf(request);

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("org_unit.code_taken", e.errorCode());
        assertEquals(Map.of("code", "hq"), e.messageParams());
    }

    @Test
    void rejectsAnUnknownOrInactiveUnitType() {
        unitType("retired", false);

        for (String unitType : new String[] {"nope", "retired"}) {
            FuhitoException e = failureOf(NewOrgUnit
                    .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("x"))
                    .withUnitType(TestCodes.unitTypeCode(unitType)));
            assertEquals(FuhitoException.Reason.INVALID, e.failureReason());
            assertEquals("org_unit.unit_type_unknown", e.errorCode());
            assertEquals(Map.of("unitType", unitType), e.messageParams());
        }
    }

    @Test
    void rejectsAnUnknownParent() {
        FuhitoException e = failureOf(namedUnit("x", unitId("no-such-parent"), LocalDate.parse("2026-04-01")));

        assertEquals(FuhitoException.Reason.INVALID, e.failureReason());
        assertEquals("org_unit.parent_unknown", e.errorCode());
    }

    @Test
    void rejectsAParentThatStartsLater() {
        OrgUnitId parentId = service.createOrgUnit(namedUnit("Hospital", null,
                LocalDate.parse("2026-04-01"))).unit().id();

        FuhitoException e = failureOf(namedUnit("Ward", parentId, LocalDate.parse("2026-03-31")));

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("org_unit.parent_not_valid", e.errorCode());
        assertEquals(Map.of("parentId", parentId.value(), "validFrom", "2026-03-31"), e.messageParams());
    }

    @Test
    void rejectsAParentThatEnds() {
        store.versions.add(new OrgUnitVersion(orgUnitVersionId("v1"), unitId("closing"),
                new ValidPeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 4, 1)), null,
                Localized.ofLanguage(TestIds.languageOf("ja"), new OrgUnitName("Closing", null, null)), null, null,
                null,
                0, Map.of()));

        assertEquals("org_unit.parent_not_valid", failureOf(namedUnit("Ward", unitId("closing"),
                LocalDate.parse("2026-04-01"))).errorCode());
    }

    private static OrgUnitChange renameChange(LocalDate validFrom, String name) {
        return OrgUnitChange.startingOn(validFrom, TestIds.languageOf("ja"), jaNames(name));
    }

    @Test
    void aChangeSplitsTheDetailsAtItsDate() {
        OrgUnitId id = service.createOrgUnit(namedUnit("Old", null, LocalDate.parse("2026-04-01"))).unit().id();

        OrgUnitState changed = service.changeDetails(id, renameChange(LocalDate.parse("2026-10-01"), "New")).state();

        assertEquals(id, changed.unit().id());
        assertEquals("New", changed.version().names().primaryValue().name());
        assertEquals(ValidPeriod.startingAt(LocalDate.of(2026, 10, 1)), changed.version().period());
        assertEquals("Old", reads.getOrgUnit(id,
                LocalDate.parse("2026-09-30")).version().names().primaryValue().name());
        assertEquals(new ValidPeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 10, 1)),
                reads.getOrgUnit(id, LocalDate.parse("2026-09-30")).version().period());
        assertEquals("New", reads.getOrgUnit(id,
                LocalDate.parse("2026-10-01")).version().names().primaryValue().name());
    }

    @Test
    void aChangeInsideOlderDetailsKeepsTheLaterOnes() {
        OrgUnitId id = service.createOrgUnit(namedUnit("A", null, LocalDate.parse("2026-04-01"))).unit().id();
        service.changeDetails(id, renameChange(LocalDate.parse("2027-04-01"), "C"));

        OrgUnitState changed = service.changeDetails(id, renameChange(LocalDate.parse("2026-10-01"), "B")).state();

        assertEquals(new ValidPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2027, 4, 1)), changed.version().period());
        assertEquals("A", reads.getOrgUnit(id, LocalDate.parse("2026-09-30")).version().names().primaryValue().name());
        assertEquals("B", reads.getOrgUnit(id, LocalDate.parse("2027-03-31")).version().names().primaryValue().name());
        assertEquals("C", reads.getOrgUnit(id, LocalDate.parse("2027-04-01")).version().names().primaryValue().name());
        assertEquals(3, store.versionsOf(id).size());
    }

    @Test
    void aChangeOnTheFirstDateOfDetailsCorrectsThem() {
        OrgUnitId id = service.createOrgUnit(namedUnit("Typo", null, LocalDate.parse("2026-04-01"))).unit().id();
        OrgUnitVersionId versionId = store.versionsOf(id).getFirst().id();

        OrgUnitState changed = service.changeDetails(id, renameChange(LocalDate.parse("2026-04-01"), "Fixed")).state();

        assertEquals(versionId, changed.version().id());
        assertEquals("Fixed", changed.version().names().primaryValue().name());
        assertEquals(1, store.versionsOf(id).size());
    }

    @Test
    void aChangeReplacesAllDetails() {
        unitType("ward", true);
        RefItem clinic = unitType("clinic", true);
        OrgUnitId parentId = service.createOrgUnit(namedUnit("Hospital", null,
                LocalDate.parse("2026-04-01"))).unit().id();
        OrgUnitId id = service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("en"),
                        Map.of(TestIds.languageOf("en"), new OrgUnitName("Ward", "W", null), TestIds.languageOf("ja"),
                                new OrgUnitName("病棟", "病", "びょうとう")))
                .withCode(TestIds.orgUnitCode("w1")).withUnitType(TestCodes.unitTypeCode("ward")).withParentId(parentId)
                .withDisplayOrder(9).withAttributes(Map.of("beds", 30)).withExternalId(externalId("X-1"))
                .withSource(sourceSystem("hr"))).unit().id();

        OrgUnitState changed = service.changeDetails(id,
                OrgUnitChange
                        .startingOn(LocalDate.parse("2026-10-01"), TestIds.languageOf("ja"),
                                Map.of(TestIds.languageOf("en"), new OrgUnitName("Clinic", "C", null),
                                        TestIds.languageOf("ja"), new OrgUnitName("診療所", "診", "しんりょうじょ")))
                        .withCode(TestIds.orgUnitCode("c1")).withUnitType(TestCodes.unitTypeCode("clinic"))
                        .withDisplayOrder(2).withAttributes(Map.of("rooms", 3))).state();

        OrgUnitVersion v = changed.version();
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("en"),
                new OrgUnitName("Clinic", "C", null), TestIds.languageOf("ja"), new OrgUnitName("診療所", "診",
                "しんりょうじょ"))), v.names());
        assertEquals("Ward", reads.getOrgUnit(id,
                LocalDate.parse("2026-09-30")).version().names().primaryValue().name());
        assertEquals(clinic.id(), v.unitTypeId());
        assertEquals(TestCodes.unitTypeCode("clinic"), changed.unitType());
        assertEquals(2, v.displayOrder());
        assertEquals(Map.of("rooms", 3), v.attributes());
        assertEquals(TestIds.orgUnitCode("c1"), v.code());
        assertEquals(TestIds.orgUnitCode("w1"), reads.getOrgUnit(id, LocalDate.parse("2026-09-30")).version().code());
        // Not details, so they stay.
        assertEquals(Optional.of(id.value()), externalIds.idOf(ExternalIdRow.ResourceKind.ORG_UNIT, "hr", "X-1"));
        assertEquals(sourceSystem("hr"), changed.unit().source());
        assertEquals(parentId, changed.parentId());

        OrgUnitState cleared = service.changeDetails(id, renameChange(LocalDate.parse("2027-04-01"), "Bare")).state();
        assertNull(cleared.version().names().primaryValue().shortName());
        assertNull(cleared.version().names().primaryValue().phoneticName());
        assertNull(cleared.unitType());
        assertEquals(Map.of(), cleared.version().attributes());
        assertEquals(0, cleared.version().displayOrder());
    }

    @Test
    void aChangeMayKeepADeactivatedUnitTypeButNotTakeANewOne() {
        RefItem ward = unitType("ward", true);
        unitType("retired", false);
        OrgUnitId id = service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Ward"))
                .withUnitType(TestCodes.unitTypeCode("ward"))).unit().id();
        refItems.updateExisting(
                RefItem
                        .ofKind(ward.id(), RefKind.UNIT_TYPE, TestIds.anyRefItemCode("ward"),
                                ItemNames.localizedEnglish("ward"))
                        .withActive(false));

        assertEquals(TestCodes.unitTypeCode("ward"),
                service.changeDetails(id,
                OrgUnitChange.startingOn(LocalDate.parse("2026-10-01"), TestIds.languageOf("ja"), jaNames("Ward 2"))
                        .withUnitType(TestCodes.unitTypeCode("ward"))).state().unitType());
        for (String unitType : new String[] {"retired", "nope"}) {
            assertEquals("org_unit.unit_type_unknown", assertThrows(FuhitoException.class,
                    () -> service.changeDetails(id,
                    OrgUnitChange.startingOn(LocalDate.parse("2027-04-01"), TestIds.languageOf("ja"), jaNames("x"))
                            .withUnitType(TestCodes.unitTypeCode(unitType)))).errorCode());
        }
    }

    @Test
    void rejectsABadChange() {
        OrgUnitId id = service.createOrgUnit(namedUnit("A", null, LocalDate.parse("2026-04-01"))).unit().id();

        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.changeDetails(id, null)).errorCode());
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.changeDetails(id, renameChange(null, "x")))
                        .errorCode());
        assertEquals("invalid.name",
                assertThrows(FuhitoException.class,
                        () -> service.changeDetails(id, renameChange(LocalDate.parse("2026-10-01"), " "))).errorCode());
        assertEquals("org_unit.not_valid_on",
                assertThrows(FuhitoException.class,
                        () -> service.changeDetails(id, renameChange(LocalDate.parse("2026-03-31"), "x"))).errorCode());
        assertEquals("org_unit.not_found",
                assertThrows(FuhitoException.class,
                        () -> service.changeDetails(unitId("nope"), renameChange(LocalDate.parse("2026-10-01"),
                        "x"))).errorCode());
        assertEquals(1, store.versionsOf(id).size());
        assertEquals("A", reads.getOrgUnit(id, LocalDate.parse("2026-10-01")).version().names().primaryValue().name());
    }

    private OrgUnitId createRoot(String name) {
        return service.createOrgUnit(namedUnit(name, null, LocalDate.parse("2026-04-01"))).unit().id();
    }

    private OrgUnitId createChild(String name, OrgUnitId parentId) {
        return service.createOrgUnit(namedUnit(name, parentId, LocalDate.parse("2026-04-01"))).unit().id();
    }

    private FuhitoException moveFailure(OrgUnitId id, OrgUnitId parentId, LocalDate validFrom) {
        return assertThrows(FuhitoException.class, () -> service.moveOrgUnit(id, parentId, validFrom));
    }

    @Test
    void movesAUnitFromADate() {
        OrgUnitId a = createRoot("A");
        OrgUnitId b = createRoot("B");
        OrgUnitId unit = createChild("Unit", a);

        OrgUnitState moved = service.moveOrgUnit(unit, b, LocalDate.parse("2026-10-01")).state();

        assertEquals(b, moved.parentId());
        assertEquals(a, reads.getOrgUnit(unit, LocalDate.parse("2026-09-30")).parentId());
        assertEquals(b, reads.getOrgUnit(unit, LocalDate.parse("2030-01-01")).parentId());
        assertEquals(2, store.links.size());
    }

    @Test
    void makesAUnitARootAndPutsARootUnderAParent() {
        OrgUnitId a = createRoot("A");
        OrgUnitId unit = createChild("Unit", a);

        assertNull(service.moveOrgUnit(unit, null, LocalDate.parse("2026-10-01")).state().parentId());
        assertEquals(a, reads.getOrgUnit(unit, LocalDate.parse("2026-09-30")).parentId());
        assertEquals(1, store.links.size());

        assertNull(service.moveOrgUnit(unit, null, LocalDate.parse("2026-11-01")).state().parentId());
        assertEquals(1, store.links.size());

        assertEquals(a, service.moveOrgUnit(unit, a, LocalDate.parse("2027-04-01")).state().parentId());
        assertNull(reads.getOrgUnit(unit, LocalDate.parse("2027-03-31")).parentId());
    }

    @Test
    void anEarlierMoveKeepsALaterOne() {
        OrgUnitId a = createRoot("A");
        OrgUnitId b = createRoot("B");
        OrgUnitId c = createRoot("C");
        OrgUnitId unit = createChild("Unit", a);
        service.moveOrgUnit(unit, c, LocalDate.parse("2027-04-01"));

        service.moveOrgUnit(unit, b, LocalDate.parse("2026-10-01"));

        assertEquals(a, reads.getOrgUnit(unit, LocalDate.parse("2026-09-30")).parentId());
        assertEquals(b, reads.getOrgUnit(unit, LocalDate.parse("2027-03-31")).parentId());
        assertEquals(c, reads.getOrgUnit(unit, LocalDate.parse("2027-04-01")).parentId());
    }

    @Test
    void aMoveOfARootLastsUntilTheNextStoredMove() {
        OrgUnitId a = createRoot("A");
        OrgUnitId b = createRoot("B");
        OrgUnitId unit = createRoot("Unit");
        service.moveOrgUnit(unit, b, LocalDate.parse("2027-04-01"));

        service.moveOrgUnit(unit, a, LocalDate.parse("2026-10-01"));

        assertNull(reads.getOrgUnit(unit, LocalDate.parse("2026-09-30")).parentId());
        assertEquals(a, reads.getOrgUnit(unit, LocalDate.parse("2027-03-31")).parentId());
        assertEquals(b, reads.getOrgUnit(unit, LocalDate.parse("2027-04-01")).parentId());
    }

    @Test
    void aMoveOnTheFirstDateOfALinkCorrectsIt() {
        OrgUnitId a = createRoot("A");
        OrgUnitId b = createRoot("B");
        OrgUnitId unit = createChild("Unit", a);

        assertEquals(b, service.moveOrgUnit(unit, b, LocalDate.parse("2026-04-01")).state().parentId());
        assertEquals(1, store.links.size());

        assertNull(service.moveOrgUnit(unit, null, LocalDate.parse("2026-04-01")).state().parentId());
        assertTrue(store.links.isEmpty());
    }

    @Test
    void listsWhatAReadHasOnTheDatesOfTheDetailsThatAChangeReplaces() {
        createPlace(RefKind.WORK_LOCATION, "tokyo", true);
        createPlace(RefKind.WORK_LOCATION, "osaka", true);
        createPlace(RefKind.WORK_LOCATION, "nagoya", true);
        createPlace(RefKind.COST_CENTER, "cc-a", true);
        OrgUnitId a = createPlaced("A", null, "tokyo", "cc-a");
        OrgUnitId b = createPlaced("B", null, "nagoya", null);
        OrgUnitId unit = createChild("Unit", a);
        // The unit above changes its work location inside the details of the unit, and the unit moves later.
        service.changeDetails(a,
                new OrgUnitChange(LocalDate.parse("2026-07-01"), null, TestIds.languageOf("ja"), jaNames("A"), null,
                TestCodes.workLocationCode("osaka"), TestCodes.costCenterCode("cc-a"), null, null));
        service.moveOrgUnit(unit, b, LocalDate.parse("2026-10-01"));
        service.changeDetails(unit, renameChange(LocalDate.parse("2027-04-01"), "Later"));
        // The parents of another hierarchy do not change the places, which come from the default hierarchy.
        store.hierarchyCodes.put(hierarchyId("matrix-id"), TestIds.hierarchyCode("matrix"));
        OrgUnitId m = createRoot("M");
        service.moveOrgUnit(unit, m, LocalDate.parse("2026-04-01"), TestIds.hierarchyCode("matrix"));

        assertEquals(new OrgUnitReadService.ReplacedDetails(Set.of(a, b), Set.of("tokyo", "osaka", "nagoya"),
                Set.of("cc-a")), reads.replacedDetails(unit, LocalDate.parse("2026-04-01"), null));
        assertEquals(new OrgUnitReadService.ReplacedDetails(Set.of(a, b), Set.of("osaka", "nagoya"), Set.of("cc-a")),
                reads.replacedDetails(unit, LocalDate.parse("2026-08-01"), TestIds.hierarchyCode("default")));
        assertEquals(new OrgUnitReadService.ReplacedDetails(Set.of(b), Set.of("nagoya"), Set.of()),
                reads.replacedDetails(unit, LocalDate.parse("2027-04-01"), null));
        assertEquals(new OrgUnitReadService.ReplacedDetails(Set.of(), Set.of("tokyo"), Set.of("cc-a")),
                reads.replacedDetails(a, LocalDate.parse("2026-04-01"), null));
        assertEquals(new OrgUnitReadService.ReplacedDetails(Set.of(m), Set.of("tokyo", "osaka", "nagoya"),
                Set.of("cc-a")),
                reads.replacedDetails(unit, LocalDate.parse("2026-04-01"), TestIds.hierarchyCode("matrix")));
        assertEquals(new OrgUnitReadService.ReplacedDetails(Set.of(), Set.of("tokyo"), Set.of("cc-a")),
                reads.replacedDetails(a, LocalDate.parse("2026-04-01"), TestIds.hierarchyCode("matrix")));
        assertEquals("hierarchy.unknown", assertThrows(FuhitoException.class,
                () -> reads.replacedDetails(unit, LocalDate.parse("2026-04-01"),
                TestIds.hierarchyCode("nope"))).errorCode());
        assertEquals("org_unit.not_valid_on",
                assertThrows(FuhitoException.class,
                        () -> reads.replacedDetails(unit, LocalDate.parse("2026-03-31"), null)).errorCode());
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> reads.replacedDetails(unit, null, null)).errorCode());
    }

    @Test
    void rejectsAMoveBelowItself() {
        OrgUnitId a = createRoot("A");
        OrgUnitId b = createChild("B", a);
        OrgUnitId c = createChild("C", b);

        for (OrgUnitId target : List.of(a, b, c)) {
            FuhitoException e = moveFailure(a, target, LocalDate.parse("2026-10-01"));
            assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
            assertEquals("org_unit.cycle", e.errorCode());
            assertEquals(Map.of("id", a.value()), e.messageParams());
        }
        assertNull(reads.getOrgUnit(a, LocalDate.parse("2026-10-01")).parentId());
    }

    @Test
    void aCycleCountsOnlyOnTheDatesOfTheMove() {
        OrgUnitId a = createRoot("A");
        OrgUnitId b = createChild("B", a);
        service.moveOrgUnit(b, null, LocalDate.parse("2027-04-01"));

        // B is below A until 2027-04-01, so A can go below B only from that date.
        assertEquals("org_unit.cycle", moveFailure(a, b, LocalDate.parse("2026-10-01")).errorCode());
        assertEquals(b, service.moveOrgUnit(a, b, LocalDate.parse("2027-04-01")).state().parentId());
        // And now B cannot go back below A.
        assertEquals("org_unit.cycle", moveFailure(b, a, LocalDate.parse("2028-04-01")).errorCode());
    }

    @Test
    void rejectsABadMove() {
        OrgUnitId a = createRoot("A");
        OrgUnitId unit = createChild("Unit", a);
        OrgUnitId later = service.createOrgUnit(namedUnit("Later", null, LocalDate.parse("2027-04-01"))).unit().id();

        assertEquals("invalid.required", moveFailure(unit, a, null).errorCode());
        assertEquals("org_unit.not_found", moveFailure(unitId("nope"), a, LocalDate.parse("2026-10-01")).errorCode());
        assertEquals("org_unit.not_valid_on", moveFailure(unit, a, LocalDate.parse("2026-03-31")).errorCode());
        assertEquals("org_unit.parent_unknown",
                moveFailure(unit, unitId("nope"), LocalDate.parse("2026-10-01")).errorCode());
        assertEquals("org_unit.parent_not_valid", moveFailure(unit, later, LocalDate.parse("2026-10-01")).errorCode());
        assertEquals(a, reads.getOrgUnit(unit, LocalDate.parse("2030-01-01")).parentId());
        assertEquals(1, store.links.size());
    }

    @Test
    void aNewParentLastsAsLongAsTheUnit() {
        OrgUnitId a = createRoot("A");
        store.insertUnit(new OrgUnit(unitId("ending"), null, null));
        store.versions.add(new OrgUnitVersion(orgUnitVersionId("v1"), unitId("ending"),
                new ValidPeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 4, 1)), null,
                Localized.ofLanguage(TestIds.languageOf("ja"), new OrgUnitName("Ending", null, null)), null, null, null,
                0, Map.of()));

        service.moveOrgUnit(unitId("ending"), a, LocalDate.parse("2026-10-01"));

        assertEquals(new ValidPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2027, 4, 1)), store.links.getFirst().period());
    }

    private FuhitoException endFailure(OrgUnitId id, LocalDate validTo) {
        return assertThrows(FuhitoException.class, () -> service.endOrgUnit(id, validTo));
    }

    @Test
    void endsAUnitAndItsParentLink() {
        OrgUnitId a = createRoot("A");
        OrgUnitId unit = createChild("Unit", a);

        OrgUnitState last = service.endOrgUnit(unit, LocalDate.parse("2027-04-01"));

        assertEquals(new ValidPeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 4, 1)), last.version().period());
        assertEquals(a, last.parentId());
        assertEquals(last, reads.getOrgUnit(unit, LocalDate.parse("2027-03-31")));
        assertEquals("org_unit.not_valid_on",
                assertThrows(FuhitoException.class, () -> reads.getOrgUnit(unit,
                LocalDate.parse("2027-04-01"))).errorCode());
        assertEquals(LocalDate.of(2027, 4, 1), store.links.getFirst().period().to());
    }

    @Test
    void endsARootAndKeepsEarlierDetails() {
        OrgUnitId unit = createRoot("Old name");
        service.changeDetails(unit, renameChange(LocalDate.parse("2026-10-01"), "New name"));

        service.endOrgUnit(unit, LocalDate.parse("2027-04-01"));

        assertEquals("Old name", reads.getOrgUnit(unit,
                LocalDate.parse("2026-09-30")).version().names().primaryValue().name());
        assertEquals("New name", reads.getOrgUnit(unit,
                LocalDate.parse("2027-03-31")).version().names().primaryValue().name());
    }

    @Test
    void keepsAParentLinkThatEndedEarlier() {
        OrgUnitId a = createRoot("A");
        OrgUnitId unit = createChild("Unit", a);
        service.moveOrgUnit(unit, null, LocalDate.parse("2026-10-01"));

        service.endOrgUnit(unit, LocalDate.parse("2027-04-01"));

        assertEquals(LocalDate.of(2026, 10, 1), store.links.getFirst().period().to());
    }

    @Test
    void doesNotEndAUnitWithChildren() {
        OrgUnitId a = createRoot("A");
        createChild("B", a);
        OrgUnitId moving = createChild("C", a);
        service.moveOrgUnit(moving, null, LocalDate.parse("2027-04-01"));

        FuhitoException e = endFailure(a, LocalDate.parse("2027-01-01"));
        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("org_unit.has_children", e.errorCode());
        assertEquals(Map.of("id", a.value(), "validTo", "2027-01-01", "count", "2"), e.messageParams());
        // C leaves on 2027-04-01, so only B is in the way on that date.
        assertEquals("1", endFailure(a, LocalDate.parse("2027-04-01")).messageParams().get("count"));
    }

    @Test
    void endsAParentOnTheDateItsLastChildLeaves() {
        OrgUnitId a = createRoot("A");
        OrgUnitId b = createChild("B", a);
        service.endOrgUnit(b, LocalDate.parse("2027-04-01"));

        assertEquals("org_unit.has_children", endFailure(a, LocalDate.parse("2027-03-31")).errorCode());
        assertEquals(LocalDate.of(2027, 4, 1), service.endOrgUnit(a,
                LocalDate.parse("2027-04-01")).version().period().to());
    }

    @Test
    void doesNotEndAUnitBeforeLaterChanges() {
        OrgUnitId a = createRoot("A");
        OrgUnitId unit = createChild("Unit", a);
        service.changeDetails(unit, renameChange(LocalDate.parse("2027-04-01"), "Renamed"));
        service.moveOrgUnit(unit, null, LocalDate.parse("2028-04-01"));

        assertEquals("org_unit.later_changes_exist", endFailure(unit, LocalDate.parse("2027-01-01")).errorCode());
        assertEquals("org_unit.later_changes_exist", endFailure(unit, LocalDate.parse("2027-04-01")).errorCode());
        assertEquals("org_unit.later_changes_exist", endFailure(unit, LocalDate.parse("2028-01-01")).errorCode());
        service.moveOrgUnit(unit, a, LocalDate.parse("2028-04-01"));
        assertEquals("org_unit.later_changes_exist", endFailure(unit, LocalDate.parse("2028-04-01")).errorCode());

        service.endOrgUnit(unit, LocalDate.parse("2029-04-01"));
        assertEquals("org_unit.later_changes_exist", endFailure(unit, LocalDate.parse("2028-04-01")).errorCode());
    }

    @Test
    void theEndOfAUnitMovesAndGoesAwayWithItsParent() {
        OrgUnitId a = createRoot("A");
        OrgUnitId unit = createChild("Unit", a);
        service.endOrgUnit(unit, LocalDate.parse("2029-04-01"));
        service.endOrgUnit(a, LocalDate.parse("2030-04-01"));

        // The same end changes nothing. An earlier one cuts the parent link too.
        assertEquals("2029-04-01", service.endOrgUnit(unit,
                LocalDate.parse("2029-04-01")).version().period().to().toString());
        service.endOrgUnit(unit, LocalDate.parse("2028-04-01"));
        assertEquals(List.of("2028-04-01"), store.parentLinks(unit).stream()
                .map(link -> link.period().to().toString()).toList());

        // A later one lengthens the link, as far as the parent exists.
        assertEquals("org_unit.parent_not_valid", endFailure(unit, LocalDate.parse("2031-04-01")).errorCode());
        service.endOrgUnit(unit, LocalDate.parse("2030-04-01"));
        assertEquals(List.of("2030-04-01"), store.parentLinks(unit).stream()
                .map(link -> link.period().to().toString()).toList());
        assertEquals("org_unit.parent_not_valid", assertThrows(FuhitoException.class,
                () -> service.removeEnd(unit)).errorCode());
        service.removeEnd(a);
        assertNull(service.removeEnd(unit).version().period().to());
        assertTrue(store.parentLinks(unit).getFirst().period().isOpenEnded());
        assertNull(service.removeEnd(unit).version().period().to());

        // A unit that others follow keeps its end.
        OrgUnitId next = createRoot("Next");
        service.succeedOrgUnit(unit, LocalDate.parse("2031-04-01"), List.of(next));
        assertEquals("org_unit.has_successors", endFailure(unit, LocalDate.parse("2032-04-01")).errorCode());
        assertEquals("org_unit.has_successors", assertThrows(FuhitoException.class,
                () -> service.removeEnd(unit)).errorCode());
        assertEquals("org_unit.already_ended", assertThrows(FuhitoException.class,
                () -> service.succeedOrgUnit(unit, LocalDate.parse("2032-04-01"), List.of(next))).errorCode());
        // The unit that follows must exist on the date of the succession.
        assertEquals("org_unit.follows_others", endFailure(next, LocalDate.parse("2031-04-01")).errorCode());
        assertEquals("org_unit.follows_others", endFailure(next, LocalDate.parse("2030-06-01")).errorCode());
        assertEquals("2031-04-02", service.endOrgUnit(next,
                LocalDate.parse("2031-04-02")).version().period().to().toString());
    }

    private void assignToUnit(AssignmentId assignmentId, OrgUnitId orgUnitId, String from, String to) {
        assignments.insertNew(new Assignment(assignmentRowId(assignmentId + "-" + from), assignmentId,
                periodOfServiceId("employment"), orgUnitId,
                new ValidPeriod(LocalDate.parse(from), to == null ? null : LocalDate.parse(to)), null, null, null, null,
                null, false, false, null, 0, Map.of(), null, 1));
    }

    @Test
    void doesNotEndAUnitWithAssignmentsOnOrAfterTheDate() {
        OrgUnitId unit = createRoot("Unit");
        OrgUnitId other = createRoot("Other");
        assignToUnit(assignmentId("open"), unit, "2026-04-01", null);
        assignToUnit(assignmentId("changed"), unit, "2026-04-01", "2026-10-01");
        assignToUnit(assignmentId("changed"), unit, "2026-10-01", "2027-10-01");
        assignToUnit(assignmentId("ended"), unit, "2026-04-01", "2027-04-01");
        assignToUnit(assignmentId("elsewhere"), other, "2026-04-01", null);

        FuhitoException e = endFailure(unit, LocalDate.parse("2027-04-01"));

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("org_unit.has_assignments", e.errorCode());
        assertEquals(Map.of("id", unit.value(), "validTo", "2027-04-01", "count", "2"), e.messageParams());
        assertEquals("3", endFailure(unit, LocalDate.parse("2027-01-01")).messageParams().get("count"));

        assignments.rows.removeIf(row -> row.assignmentId().equals(assignmentId("open")));
        assertEquals("1", endFailure(unit, LocalDate.parse("2027-04-01")).messageParams().get("count"));
        assertEquals(LocalDate.of(2027, 10, 1), service.endOrgUnit(unit,
                LocalDate.parse("2027-10-01")).version().period().to());
    }

    @Test
    void rejectsABadEnd() {
        OrgUnitId unit = createRoot("Unit");

        assertEquals("invalid.required", endFailure(unit, null).errorCode());
        assertEquals("org_unit.not_found", endFailure(unitId("nope"), LocalDate.parse("2027-04-01")).errorCode());
        assertEquals("org_unit.not_valid_on", endFailure(unit, LocalDate.parse("2026-04-01")).errorCode());
        assertEquals("org_unit.not_valid_on", endFailure(unit, LocalDate.parse("2026-01-01")).errorCode());
        assertEquals(LocalDate.of(2026, 4, 2), service.endOrgUnit(unit,
                LocalDate.parse("2026-04-02")).version().period().to());
    }

    @Test
    void anEndedUnitCannotBeAParentAfterItsEnd() {
        OrgUnitId a = createRoot("A");
        OrgUnitId unit = createRoot("Unit");
        service.endOrgUnit(a, LocalDate.parse("2027-04-01"));

        assertEquals("org_unit.parent_not_valid", failureOf(namedUnit("Child", a,
                LocalDate.parse("2026-10-01"))).errorCode());
        assertEquals("org_unit.parent_not_valid", moveFailure(unit, a, LocalDate.parse("2026-10-01")).errorCode());
    }

    private OrgUnitId createUnit(String name, OrgUnitId parentId, Integer displayOrder, String phoneticName) {
        return service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"),
                        Map.of(TestIds.languageOf("ja"), new OrgUnitName(name, null, phoneticName)))
                .withParentId(parentId).withDisplayOrder(displayOrder)).unit().id();
    }

    private static List<String> namesOf(List<OrgUnitState> states) {
        return states.stream().map(s -> s.version().names().primaryValue().name()).toList();
    }

    @Test
    void listsTheTreeWithParentsBeforeChildren() {
        OrgUnitId x = createUnit("X Hospital", null, 1, null);
        OrgUnitId y = createUnit("Y Hospital", null, 2, null);
        OrgUnitId nursing = createUnit("Nursing", x, 2, null);
        createUnit("Medicine", x, 1, null);
        createUnit("Ward 2", nursing, 0, null);
        createUnit("Ward 1", nursing, 0, null);
        createUnit("Admin", y, 0, null);

        assertEquals(List.of("X Hospital", "Medicine", "Nursing", "Ward 1", "Ward 2", "Y Hospital", "Admin"),
                namesOf(Trees.allUnits(service, LocalDate.parse("2026-04-01"), null)));
        assertEquals(List.of("X Hospital", "Y Hospital"),
                namesOf(reads.listOrgUnits(rootsSearch(LocalDate.parse("2026-04-01"), null, null), Page.ofRequest(null,
                null), null)));
        assertEquals(List.of("Medicine", "Nursing"),
                namesOf(reads.listChildren(x, LocalDate.parse("2026-04-01"), null, null, Page.ofRequest(null, null))));
        assertEquals(List.of("Admin"),
                namesOf(reads.listChildren(y, LocalDate.parse("2026-04-01"), null, null, Page.ofRequest(null, null))));
        assertEquals(List.of("Nursing", "Ward 1", "Ward 2"),
                namesOf(reads.listSubtree(nursing, LocalDate.parse("2026-04-01"), null, null, Page.ofRequest(null,
                null))));
        assertEquals(nursing,
                reads.listSubtree(nursing, LocalDate.parse("2026-04-01"), null, null, Page.ofRequest(null,
                null)).get(1).parentId());
        assertEquals(List.of("Nursing", "Ward 1"),
                namesOf(reads.listSubtree(x, LocalDate.parse("2026-04-01"), null, null, Page.ofRequest(2, 2))));
        assertEquals(List.of("Y Hospital"),
                namesOf(reads.listOrgUnits(rootsSearch(LocalDate.parse("2026-04-01"), null, null), Page.ofRequest(1,
                5), null)));
        assertEquals(List.of("Nursing"),
                namesOf(reads.listChildren(x, LocalDate.parse("2026-04-01"), null, null, Page.ofRequest(1, 1))));
        assertEquals(List.of("Ward 2"),
                namesOf(reads.listSubtree(nursing, LocalDate.parse("2026-04-01"), null, null, Page.ofRequest(2, 1))));
    }

    @Test
    void siblingsFollowDisplayOrderThenPhoneticNameThenName() {
        OrgUnitId root = createRoot("Root");
        createUnit("外科", root, 1, "げか");
        createUnit("内科", root, 1, "ないか");
        createUnit("眼科", root, 1, "がんか");
        createUnit("Zebra", root, 1, null);
        createUnit("Alpha", root, 1, null);
        createUnit("総務", root, 0, "そうむ");

        assertEquals(List.of("総務", "眼科", "外科", "内科", "Alpha", "Zebra"),
                namesOf(reads.listChildren(root, LocalDate.parse("2026-04-01"), null, null, Page.ofRequest(null,
                null))));
    }

    @Test
    void listsEveryUnitOfTheDateAndGoesOnAfterACursor() {
        OrgUnitId root = createRoot("Root");
        createUnit("外科", root, 1, "げか");
        createUnit("内科", root, 1, "ないか");
        createUnit("眼科", root, 1, "がんか");
        createUnit("Zebra", root, 1, null);
        createUnit("Alpha", root, 1, null);
        createUnit("総務", root, 0, "そうむ");
        OrgUnitId later = service.createOrgUnit(namedUnit("Later", root, LocalDate.parse("2026-05-01"))).unit().id();
        OrgUnitQuery on = OrgUnitQuery.allOn(LocalDate.parse("2026-04-01"));

        List<OrgUnitState> every = reads.listOrgUnits(on, Page.ofRequest(null, null), null);
        assertEquals(List.of("総務", "Root", "眼科", "外科", "内科", "Alpha", "Zebra"), namesOf(every));
        assertEquals(root, every.get(2).parentId());
        assertEquals(7, reads.countOrgUnits(on));

        // Pages of two that each go on after the last unit of the page before.
        List<OrgUnitState> paged = new ArrayList<>();
        String after = null;
        List<OrgUnitState> page;
        do {
            page = reads.listOrgUnits(on, Page.ofRequest(null, 2), after);
            paged.addAll(page);
            after = page.isEmpty() ? null : Cursor.encodeValues(Cursor.ORG_UNITS, page.getLast().unit().id().value());
        } while (page.size() == 2);
        assertEquals(namesOf(every), namesOf(paged));

        assertEquals("invalid.cursor", assertThrows(FuhitoException.class,
                () -> reads.listOrgUnits(on, Page.ofRequest(null, 2), Cursor.encodeValues(Cursor.PEOPLE, root.value())))
                        .errorCode());
        FuhitoException gone = assertThrows(FuhitoException.class,
                () -> reads.listOrgUnits(on, Page.ofRequest(null, 2),
                        Cursor.encodeValues(Cursor.ORG_UNITS, later.value())));
        assertEquals("invalid.cursor_unit", gone.errorCode());
        assertEquals(Map.of("field", "after", "id", later.value(), "date", "2026-04-01"), gone.messageParams());
        FuhitoException badForm = assertThrows(FuhitoException.class,
                () -> reads.listOrgUnits(on, Page.ofRequest(null, 2), Cursor.encodeValues(Cursor.ORG_UNITS, "u")));
        assertEquals(Map.of("field", "after", "id", "u", "date", "2026-04-01"), badForm.messageParams());
    }

    @Test
    void theFiltersOfTheListGoTogether() {
        store.refItems = refItems;
        refItems.insertItem(MarkedItems.legalEntityType(itemId("type-company"), "company", "Company"));
        store.legalEntityTypes.add(itemId("type-company"));
        refItems.insertItem(MarkedItems.lateralType(itemId("type-committee"), "committee", "committee"));
        OrgUnitId company = unitOfType("Company", "company", null);
        unitOfType("Sales", null, company);
        unitOfType("Safety", "committee", company);
        unitOfType("Union", "committee", null);
        unitOfType("Branch", "company", company);
        Page all = Page.ofRequest(null, null);

        assertEquals(List.of("Branch", "Company", "Safety", "Sales", "Union"),
                namesOf(reads.listOrgUnits(OrgUnitQuery.allOn(null), all, null)));
        assertEquals(List.of("Branch", "Company"), namesOf(reads.listOrgUnits(legalEntities(null), all, null)));
        assertEquals(List.of("Safety", "Sales", "Union"), namesOf(reads.listOrgUnits(
                new OrgUnitQuery(null, null, null, UnitCategories.allExcept(UnitCategory.LEGAL_ENTITY), false, null,
                null), all, null)));
        assertEquals(List.of("Union"), namesOf(reads.listOrgUnits(
                new OrgUnitQuery(null, null, null, UnitCategories.allExcept(UnitCategory.LEGAL_ENTITY), true, null,
                null), all, null)));
        assertEquals(List.of("Company"), namesOf(reads.listOrgUnits(
                new OrgUnitQuery(null, null, null, LEGAL_ENTITIES, true, null, null), all, null)));
        assertEquals(List.of("Safety"), namesOf(reads.listOrgUnits(
                new OrgUnitQuery("a", null, TestCodes.unitTypeCode("committee"), LATERALS, false, null, null),
                all,
                null)));
        assertEquals(1,
                reads.countOrgUnits(new OrgUnitQuery(null, null, null,
                UnitCategories.allExcept(UnitCategory.LATERAL_UNIT),
                true, null, null)));
    }

    @Test
    void readsThePathFromTheRoot() {
        OrgUnitId a = createRoot("A");
        OrgUnitId b = createChild("B", a);
        OrgUnitId c = createChild("C", b);

        assertEquals(List.of("A", "B", "C"), namesOf(reads.pathOf(c, LocalDate.parse("2026-04-01"))));
        assertEquals(List.of("A"), namesOf(reads.pathOf(a, LocalDate.parse("2026-04-01"))));
    }

    @Test
    void theTreeDependsOnTheDate() {
        OrgUnitId a = createRoot("A");
        OrgUnitId b = createRoot("B");
        OrgUnitId moving = createChild("Moving", a);
        OrgUnitId ending = createChild("Ending", a);
        service.moveOrgUnit(moving, b, LocalDate.parse("2027-04-01"));
        service.changeDetails(moving, renameChange(LocalDate.parse("2027-04-01"), "Moved"));
        service.endOrgUnit(ending, LocalDate.parse("2027-04-01"));
        service.createOrgUnit(namedUnit("New", b, LocalDate.parse("2027-04-01")));

        assertEquals(List.of("A", "Ending", "Moving", "B"), namesOf(Trees.allUnits(service,
                LocalDate.parse("2027-03-31"), null)));
        assertEquals(List.of("A", "B", "Moved", "New"), namesOf(Trees.allUnits(service, LocalDate.parse("2027-04-01"),
                null)));
        assertEquals(List.of(), namesOf(Trees.allUnits(service, LocalDate.parse("2026-03-31"), null)));
        assertEquals(List.of("B", "Moved"), namesOf(reads.pathOf(moving, LocalDate.parse("2027-04-01"))));
        assertEquals(4, Trees.allUnits(service, null, null).size());
    }

    @Test
    void treeReadsRejectAUnitThatIsNotThere() {
        OrgUnitId a = createRoot("A");

        assertEquals("org_unit.not_found",
                assertThrows(FuhitoException.class,
                        () -> reads.listChildren(unitId("nope"), LocalDate.parse("2026-04-01"),
                null, null,
                        Page.ofRequest(null, null))).errorCode());
        assertEquals("org_unit.not_found",
                assertThrows(FuhitoException.class,
                        () -> reads.listSubtree(unitId("nope"), LocalDate.parse("2026-04-01"),
                null, null,
                        Page.ofRequest(null, null))).errorCode());
        assertEquals("org_unit.not_found",
                assertThrows(FuhitoException.class, () -> reads.pathOf(unitId("nope"),
                LocalDate.parse("2026-04-01"))).errorCode());
        assertEquals("org_unit.not_valid_on",
                assertThrows(FuhitoException.class, () -> reads.listChildren(a, LocalDate.parse("2026-03-31"), null,
                null,
                        Page.ofRequest(null, null))).errorCode());
        assertEquals("org_unit.not_valid_on",
                assertThrows(FuhitoException.class, () -> reads.listSubtree(a, LocalDate.parse("2026-03-31"), null,
                null,
                        Page.ofRequest(null, null))).errorCode());
        FuhitoException e = assertThrows(FuhitoException.class, () -> reads.pathOf(a, LocalDate.parse("2026-03-31")));
        assertEquals("org_unit.not_valid_on", e.errorCode());
        assertEquals(Map.of("id", a.value(), "date", "2026-03-31"), e.messageParams());
    }

    @Test
    void aSecondHierarchyHasItsOwnParentsCyclesAndEnds() {
        store.hierarchyCodes.put(hierarchyId("matrix-id"), TestIds.hierarchyCode("matrix"));
        OrgUnitId a = createRoot("A");
        OrgUnitId b = createRoot("B");
        OrgUnitId ward = service.createOrgUnit(namedUnit("Ward", a, LocalDate.parse("2026-04-01"))).unit().id();

        // B is the parent of the ward in the matrix, and A stays its parent in the default hierarchy.
        assertEquals(TestIds.hierarchyCode("matrix"), service.moveOrgUnit(ward, b, LocalDate.parse("2026-04-01"),
                TestIds.hierarchyCode("matrix")).state().hierarchy());
        assertEquals(a, reads.getOrgUnit(ward, LocalDate.parse("2026-04-01")).parentId());
        assertEquals(List.of(MemoryHierarchyStore.DEFAULT_ID, hierarchyId("matrix-id")),
                store.links.stream().map(OrgUnitLink::hierarchyId).toList());

        // A cycle is judged inside one hierarchy. B under the ward is a cycle only in the matrix.
        assertEquals("org_unit.cycle", assertThrows(FuhitoException.class,
                () -> service.moveOrgUnit(b, ward, LocalDate.parse("2026-04-01"),
                TestIds.hierarchyCode("matrix"))).errorCode());
        assertEquals(ward, service.moveOrgUnit(b, ward, LocalDate.parse("2026-04-01")).state().parentId());
        service.moveOrgUnit(b, null, LocalDate.parse("2026-04-01"));

        OrgUnitHistory history = reads.historyOf(ward);
        assertEquals(List.of("default " + a, "matrix " + b), history.parents().stream()
                .map(link -> history.hierarchyCodes().get(link.hierarchyId()) + " " + link.parentId()).toList());

        // A child in any hierarchy keeps its parent from ending. The end of a unit ends its links everywhere.
        assertEquals("org_unit.has_children", assertThrows(FuhitoException.class,
                () -> service.endOrgUnit(b, LocalDate.parse("2027-04-01"))).errorCode());
        service.endOrgUnit(ward, LocalDate.parse("2027-04-01"));
        assertEquals(List.of(LocalDate.of(2027, 4, 1), LocalDate.of(2027, 4, 1)),
                store.links.stream().map(link -> link.period().to()).toList());

        assertEquals(b,
                service.moveOrgUnit(ward, b, LocalDate.parse("2026-10-01"),
                TestIds.hierarchyCode("matrix")).state().parentId());
        assertEquals(TestIds.hierarchyCode("default"),
                service.moveOrgUnit(ward, null, LocalDate.parse("2026-10-01")).state().hierarchy());
        FuhitoException unknown = assertThrows(FuhitoException.class,
                () -> service.moveOrgUnit(ward, b, LocalDate.parse("2026-04-01"), TestIds.hierarchyCode("nope")));
        assertEquals(FuhitoException.Reason.INVALID, unknown.failureReason());
        assertEquals("hierarchy.unknown", unknown.errorCode());
    }

    @Test
    void aChangeOfDetailsGivesTheParentInTheHierarchyOfTheRequest() {
        store.hierarchyCodes.put(hierarchyId("matrix-id"), TestIds.hierarchyCode("matrix"));
        OrgUnitId a = createRoot("A");
        OrgUnitId b = createRoot("B");
        OrgUnitId ward = service.createOrgUnit(namedUnit("Ward", a, LocalDate.parse("2026-04-01"))).unit().id();
        service.moveOrgUnit(ward, b, LocalDate.parse("2026-04-01"), TestIds.hierarchyCode("matrix"));

        OrgUnitState changed = service.changeDetails(ward, renameChange(LocalDate.parse("2026-10-01"), "New"),
                TestIds.hierarchyCode("matrix"), null, null)
                .state();
        assertEquals(TestIds.hierarchyCode("matrix"), changed.hierarchy());
        assertEquals(b, changed.parentId());
        OrgUnitState inDefault = service.changeDetails(ward, renameChange(LocalDate.parse("2026-10-01"), "Newer"),
                null, null, null)
                .state();
        assertEquals(TestIds.hierarchyCode("default"), inDefault.hierarchy());
        assertEquals(a, inDefault.parentId());
        // An unknown hierarchy fails before anything is written.
        assertEquals("hierarchy.unknown", assertThrows(FuhitoException.class,
                () -> service.changeDetails(ward, renameChange(LocalDate.parse("2027-04-01"), "Later"),
                TestIds.hierarchyCode("nope"), null,
                null))
                        .errorCode());
        assertEquals(2, store.versionsOf(ward).size());
    }

    private static Set<String> hierarchiesOf(List<OrgUnitState> states) {
        return states.stream().map(state -> state.hierarchy().value()).collect(Collectors.toSet());
    }

    @Test
    void readsTheTreeOfASecondHierarchy() {
        store.hierarchyCodes.put(hierarchyId("matrix-id"), TestIds.hierarchyCode("matrix"));
        OrgUnitId line = createRoot("Line");
        OrgUnitId project = createRoot("Project");
        createRoot("Alone");
        OrgUnitId team = service.createOrgUnit(namedUnit("Team", line, LocalDate.parse("2026-04-01"))).unit().id();
        OrgUnitId squad = service.createOrgUnit(namedUnit("Squad", team, LocalDate.parse("2026-04-01"))).unit().id();
        service.moveOrgUnit(team, project, LocalDate.parse("2026-04-01"), TestIds.hierarchyCode("matrix"));
        Page all = Page.ofRequest(null, null);
        LocalDate on = LocalDate.parse("2026-04-01");

        // Only the units with a parent or a child in the matrix are in it.
        assertEquals(List.of("Project", "Team"), namesOf(Trees.allUnits(service, on, "matrix")));
        assertEquals(List.of("Project"), namesOf(reads.listOrgUnits(rootsSearch(on, "matrix", null), all, null)));
        assertEquals(List.of("Alone", "Line", "Team", "Squad", "Project"), namesOf(Trees.allUnits(service, on, null)));
        assertEquals(List.of("Alone", "Line", "Team", "Squad", "Project"),
                namesOf(Trees.allUnits(service, on, "default")));

        assertEquals(List.of("Team"),
                namesOf(reads.listChildren(project, on, TestIds.hierarchyCode("matrix"), null, all)));
        assertEquals(List.of(), namesOf(reads.listChildren(project, on, null, null, all)));
        assertEquals(List.of("Project", "Team"),
                namesOf(reads.listSubtree(project, on, TestIds.hierarchyCode("matrix"), null, all)));
        assertEquals(List.of("Team"),
                namesOf(reads.listSubtree(team, on, TestIds.hierarchyCode("matrix"), null, Page.ofRequest(0, 5))));
        assertEquals(List.of("Project", "Team"), namesOf(reads.pathOf(team, on, TestIds.hierarchyCode("matrix"))));
        assertEquals(List.of("Line", "Team"), namesOf(reads.pathOf(team, on)));
        assertEquals(project, reads.getOrgUnit(team, on, TestIds.hierarchyCode("matrix")).parentId());
        assertEquals(line, reads.getOrgUnit(team, on).parentId());
        assertNull(reads.getOrgUnit(squad, on, TestIds.hierarchyCode("matrix")).parentId());
        // Each read names the hierarchy of its parents. A history has no parent in its details.
        assertEquals(TestIds.hierarchyCode("matrix"),
                reads.getOrgUnit(squad, on, TestIds.hierarchyCode("matrix")).hierarchy());
        assertEquals(TestIds.hierarchyCode("default"), reads.getOrgUnit(team, on).hierarchy());
        assertEquals(TestIds.hierarchyCode("default"),
                reads.getOrgUnit(team, on, TestIds.hierarchyCode("default")).hierarchy());
        assertEquals(Set.of("matrix"),
                hierarchiesOf(reads.listChildren(project, on, TestIds.hierarchyCode("matrix"), null, all)));
        assertEquals(Set.of("matrix"),
                hierarchiesOf(reads.listSubtree(project, on, TestIds.hierarchyCode("matrix"), null, all)));
        assertEquals(Set.of("matrix"), hierarchiesOf(reads.pathOf(team, on, TestIds.hierarchyCode("matrix"))));
        assertEquals(Set.of("default"), hierarchiesOf(reads.pathOf(team, on)));
        assertEquals(Set.of("matrix"), hierarchiesOf(reads.listOrgUnits(rootsSearch(on, "matrix", null), all, null)));
        assertEquals(Set.of("default"), hierarchiesOf(reads.listOrgUnits(rootsSearch(on, null, null), all, null)));
        assertNull(reads.historyOf(team).versions().getFirst().hierarchy());

        assertEquals("hierarchy.unknown",
                assertThrows(FuhitoException.class, () -> Trees.allUnits(service, on, "nope")).errorCode());
        assertEquals("hierarchy.unknown",
                assertThrows(FuhitoException.class,
                () -> reads.pathOf(team, on, TestIds.hierarchyCode("nope"))).errorCode());
    }

    @Test
    void anOrgUnitIsALegalEntityWhenItsUnitTypeSaysSo() {
        refItems.insertItem(MarkedItems.legalEntityType(itemId("type-company"), "company", "Company"));
        store.legalEntityTypes.add(itemId("type-company"));
        unitType("department", true);
        OrgUnitId holding = service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Holding"))
                .withUnitType(TestCodes.unitTypeCode("company")).withDisplayOrder(2)).unit().id();
        OrgUnitId subsidiary = service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Subsidiary"))
                .withUnitType(TestCodes.unitTypeCode("company")).withParentId(holding).withDisplayOrder(1)).unit().id();
        OrgUnitId sales = service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Sales"))
                .withUnitType(TestCodes.unitTypeCode("department")).withParentId(holding)).unit().id();
        createRoot("Untyped");

        assertEquals(UnitCategory.LEGAL_ENTITY,
                reads.getOrgUnit(holding, LocalDate.parse("2026-04-01")).unitCategory());
        assertEquals(UnitCategory.ORDINARY_UNIT, reads.getOrgUnit(sales, LocalDate.parse("2026-04-01")).unitCategory());
        // Untyped, then Holding with Sales and Subsidiary below it.
        assertEquals(List.of(UnitCategory.ORDINARY_UNIT, UnitCategory.LEGAL_ENTITY, UnitCategory.ORDINARY_UNIT,
                UnitCategory.LEGAL_ENTITY), Trees.allUnits(service, LocalDate.parse("2026-04-01"), null)
                .stream().map(OrgUnitState::unitCategory).toList());
        assertEquals(List.of(UnitCategory.LEGAL_ENTITY),
                reads.historyOf(holding).versions().stream().map(OrgUnitState::unitCategory).toList());

        List<OrgUnitState> entities = reads.listOrgUnits(legalEntities(LocalDate.parse("2026-04-01")),
                Page.ofRequest(null, null),
                null);
        assertEquals(List.of("Subsidiary", "Holding"), namesOf(entities));
        assertEquals(holding, entities.getFirst().parentId());
        assertEquals(List.of("Holding"),
                namesOf(reads.listOrgUnits(legalEntities(LocalDate.parse("2026-04-01")), Page.ofRequest(1, 1), null)));
        assertEquals(List.of(), reads.listOrgUnits(legalEntities(LocalDate.parse("2026-03-31")), Page.ofRequest(null,
                null), null));

        // The type of a unit is dated, so a unit becomes a legal entity on a date.
        service.changeDetails(sales, OrgUnitChange
                .startingOn(LocalDate.parse("2027-04-01"), TestIds.languageOf("ja"), jaNames("Sales Inc."))
                .withUnitType(TestCodes.unitTypeCode("company")));
        assertEquals(UnitCategory.ORDINARY_UNIT, reads.getOrgUnit(sales, LocalDate.parse("2027-03-31")).unitCategory());
        assertEquals(UnitCategory.LEGAL_ENTITY, reads.getOrgUnit(sales, LocalDate.parse("2027-04-01")).unitCategory());
        assertEquals(subsidiary,
                reads.listOrgUnits(legalEntities(LocalDate.parse("2027-04-01")), Page.ofRequest(null, null),
                null).get(1).unit().id());
        assertEquals(3, reads.listOrgUnits(legalEntities(LocalDate.parse("2027-04-01")), Page.ofRequest(null, null),
                null).size());
    }

    @Test
    void anEmployerStaysALegalEntityAndDoesNotEndWhilePeriodsOfServiceNameIt() {
        refItems.insertItem(MarkedItems.legalEntityType(itemId("type-company"), "company", "Company"));
        unitType("department", true);
        MemoryPeriodOfServiceStore periodsOfService = new MemoryPeriodOfServiceStore();
        store.periodsOfService = periodsOfService;
        OrgUnitId company = service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2020-04-01"), TestIds.languageOf("ja"), jaNames("Company"))
                .withUnitType(TestCodes.unitTypeCode("company"))).unit().id();
        periodsOfService.insertNew(new PeriodOfService(periodOfServiceId("e1"), employmentId("e1"), personId("alice"),
                null, Employer.legalEntity(company),
                new ValidPeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2028, 4, 1)), null, null, null, null, 1));
        OrgUnitChange toDepartment = OrgUnitChange
                .startingOn(LocalDate.parse("2026-01-01"), TestIds.languageOf("ja"), jaNames("Company"))
                .withUnitType(TestCodes.unitTypeCode("department"));

        // The period of service starts after the change, so the company would not be a legal entity on its first date.
        FuhitoException changed = assertThrows(FuhitoException.class, () -> service.changeDetails(company, toDepartment));
        assertEquals(FuhitoException.Reason.CONFLICT, changed.failureReason());
        assertEquals("org_unit.is_employer", changed.errorCode());
        assertEquals("1", changed.messageParams().get("count"));
        assertEquals("org_unit.is_employer", assertThrows(FuhitoException.class, () -> service.changeDetails(company,
                OrgUnitChange
                        .startingOn(LocalDate.parse("2026-01-01"), TestIds.languageOf("ja"),
                                jaNames("Company")))).errorCode());
        // A change that keeps the type of a legal entity works, and so does a change after the first date.
        service.changeDetails(company, OrgUnitChange
                .startingOn(LocalDate.parse("2026-01-01"), TestIds.languageOf("ja"), jaNames("Company Inc."))
                .withUnitType(TestCodes.unitTypeCode("company")));
        service.changeDetails(company,
                OrgUnitChange.startingOn(LocalDate.parse("2027-01-01"), TestIds.languageOf("ja"), jaNames("Company"))
                        .withUnitType(TestCodes.unitTypeCode("department")));

        FuhitoException ended = assertThrows(FuhitoException.class, () -> service.endOrgUnit(company,
                LocalDate.parse("2028-03-31")));
        assertEquals(FuhitoException.Reason.CONFLICT, ended.failureReason());
        assertEquals("org_unit.has_periods_of_service", ended.errorCode());
        assertEquals("1", ended.messageParams().get("count"));
        // The company can end on the day after the last day of the period of service.
        assertEquals("Company", service.endOrgUnit(company,
                LocalDate.parse("2028-04-01")).version().names().primaryValue().name());
    }

    @Test
    void readsTheHistoryOfAUnit() {
        unitType("ward", true);
        OrgUnitId a = createRoot("A");
        OrgUnitId b = createRoot("B");
        OrgUnitId id = service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Ward"))
                .withCode(TestIds.orgUnitCode("w")).withUnitType(TestCodes.unitTypeCode("ward")).withParentId(a)
                .withExternalId(externalId("X-1")).withSource(sourceSystem("hr"))).unit().id();
        service.changeDetails(id, renameChange(LocalDate.parse("2026-10-01"), "Ward 2"));
        service.moveOrgUnit(id, null, LocalDate.parse("2027-04-01"));
        service.moveOrgUnit(id, b, LocalDate.parse("2028-04-01"));

        OrgUnitHistory history = reads.historyOf(id);

        assertEquals(Arrays.asList("w", null),
                history.versions().stream().map(v -> OrgUnitCode.textOf(v.version().code())).toList());
        assertEquals(List.of("Ward", "Ward 2"), namesOf(history.versions()));
        assertEquals(TestCodes.unitTypeCode("ward"), history.versions().getFirst().unitType());
        assertNull(history.versions().get(1).unitType());
        assertNull(history.versions().getFirst().parentId());
        assertEquals(LocalDate.of(2026, 10, 1), history.versions().getFirst().version().period().to());
        assertEquals(List.of(a, b), history.parents().stream().map(OrgUnitLink::parentId).toList());
        assertEquals(new ValidPeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 4, 1)), history.parents().getFirst().period());
        assertEquals("org_unit.not_found",
                assertThrows(FuhitoException.class, () -> reads.historyOf(unitId("nope"))).errorCode());
    }

    @Test
    void readsAUnitAsOfADate() {
        unitType("ward", true);
        OrgUnitId parentId = service.createOrgUnit(namedUnit("Hospital", null,
                LocalDate.parse("2026-04-01"))).unit().id();
        OrgUnitState created = service.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-05-01"), TestIds.languageOf("ja"), jaNames("Ward"))
                .withUnitType(TestCodes.unitTypeCode("ward")).withParentId(parentId));

        assertEquals(created, reads.getOrgUnit(created.unit().id(), LocalDate.parse("2026-05-01")));
        assertEquals(created, reads.getOrgUnit(created.unit().id(), LocalDate.parse("2030-01-01")));
    }

    @Test
    void todayFollowsTheClock() {
        OrgUnitId startsToday = service.createOrgUnit(namedUnit("A", null, LocalDate.parse("2026-06-15"))).unit().id();
        OrgUnitId startsTomorrow = service.createOrgUnit(namedUnit("B", null,
                LocalDate.parse("2026-06-16"))).unit().id();

        assertEquals("A", reads.getOrgUnit(startsToday, null).version().names().primaryValue().name());
        FuhitoException e = assertThrows(FuhitoException.class, () -> reads.getOrgUnit(startsTomorrow, null));
        assertEquals("org_unit.not_valid_on", e.errorCode());
        assertEquals(Map.of("id", startsTomorrow.value(), "date", "2026-06-15"), e.messageParams());
    }

    @Test
    void doesNotReadAUnitBeforeItStartsOrAnUnknownUnit() {
        OrgUnitId id = service.createOrgUnit(namedUnit("A", null, LocalDate.parse("2026-04-01"))).unit().id();

        FuhitoException early = assertThrows(FuhitoException.class, () -> reads.getOrgUnit(id,
                LocalDate.parse("2026-03-31")));
        assertEquals(FuhitoException.Reason.NOT_FOUND, early.failureReason());
        assertEquals("org_unit.not_valid_on", early.errorCode());

        FuhitoException unknown = assertThrows(FuhitoException.class, () -> reads.getOrgUnit(unitId("nope"),
                LocalDate.parse("2026-04-01")));
        assertEquals(FuhitoException.Reason.NOT_FOUND, unknown.failureReason());
        assertEquals("org_unit.not_found", unknown.errorCode());
    }

    @Test
    void readsAUnitWhoseUnitTypeWasRemoved() {
        store.insertUnit(new OrgUnit(unitId("u1"), null, null));
        store.versions.add(new OrgUnitVersion(orgUnitVersionId("v1"), unitId("u1"),
                ValidPeriod.startingAt(LocalDate.of(2026, 4, 1)), null,
                Localized.ofLanguage(TestIds.languageOf("ja"), new OrgUnitName("U", null, null)), itemId("gone"), null,
                null, 0, Map.of()));

        assertNull(reads.getOrgUnit(unitId("u1"), LocalDate.parse("2026-04-01")).unitType());
    }

    private void createPlace(RefKind kind, String code, boolean active) {
        refItems.insertItem(RefItem
                .ofKind(itemId(kind + "-" + code), kind, TestIds.anyRefItemCode(code), ItemNames.localizedEnglish(code))
                .withActive(active));
    }

    private OrgUnitId createPlaced(String name, OrgUnitId parentId, String workLocation, String costCenter) {
        return service.createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames(name), null,
                TestCodes.workLocationCode(workLocation), TestCodes.costCenterCode(costCenter), parentId,
                LocalDate.parse("2026-04-01"), null, null, null, null)).unit().id();
    }

    private static String placesOf(OrgUnitState state) {
        LocationAndCost places = state.places();
        return places.workLocation() + " " + places.costCenter() + " " + places.effectiveWorkLocation() + " "
                + places.effectiveCostCenter();
    }

    @Test
    void aUnitTakesEachOfItsWorkLocationAndCostCenterFromTheNearestUnitAboveThatHasOne() {
        createPlace(RefKind.WORK_LOCATION, "tokyo", true);
        createPlace(RefKind.COST_CENTER, "cc-hq", true);
        createPlace(RefKind.COST_CENTER, "cc-sales", true);
        OrgUnitId company = createPlaced("Company", null, "tokyo", "cc-hq");
        OrgUnitId sales = createPlaced("Sales", company, null, "cc-sales");
        OrgUnitId team = createPlaced("Team", sales, null, null);
        OrgUnitId other = createPlaced("Other", null, null, null);
        Page all = Page.ofRequest(null, null);

        assertEquals("tokyo cc-hq tokyo cc-hq", placesOf(reads.getOrgUnit(company, null)));
        assertEquals("null cc-sales tokyo cc-sales", placesOf(reads.getOrgUnit(sales, null)));
        assertEquals("null null tokyo cc-sales", placesOf(reads.getOrgUnit(team, null)));
        assertEquals("null null null null", placesOf(reads.getOrgUnit(other, null)));
        assertEquals(List.of("tokyo cc-hq tokyo cc-hq", "null cc-sales tokyo cc-sales", "null null tokyo cc-sales"),
                reads.listSubtree(company, null, null, null, all).stream().map(OrgUnitServiceTest::placesOf)
                        .toList());
        assertEquals(List.of("tokyo cc-hq tokyo cc-hq", "null cc-sales tokyo cc-sales", "null null tokyo cc-sales"),
                reads.pathOf(team, null, null).stream().map(OrgUnitServiceTest::placesOf).toList());
        assertEquals(List.of(), reads.listChildren(team, null, null, null, all));
        assertEquals(itemId("WORK_LOCATION-tokyo"), store.versionsOf(company).getFirst().workLocationId());
    }

    @Test
    void aChangeOfTheDetailsOfAUnitAboveChangesWhatAppliesFromItsDate() {
        createPlace(RefKind.WORK_LOCATION, "tokyo", true);
        createPlace(RefKind.WORK_LOCATION, "osaka", true);
        OrgUnitId company = createPlaced("Company", null, "tokyo", null);
        OrgUnitId team = createPlaced("Team", company, null, null);

        service.changeDetails(company,
                new OrgUnitChange(LocalDate.parse("2027-04-01"), null, TestIds.languageOf("ja"), jaNames("Company"),
                null,
                TestCodes.workLocationCode("osaka"), null, null, null));
        OrgUnitId moved = createPlaced("Moved", null, null, null);
        service.moveOrgUnit(team, moved, LocalDate.parse("2027-10-01"));

        assertEquals("null null tokyo null", placesOf(reads.getOrgUnit(team, LocalDate.parse("2027-03-31"))));
        assertEquals("null null osaka null", placesOf(reads.getOrgUnit(team, LocalDate.parse("2027-04-01"))));
        assertEquals("null null null null", placesOf(reads.getOrgUnit(team, LocalDate.parse("2027-10-01"))));
        // A history has the values of each version, and not the ones that apply.
        assertEquals(List.of("tokyo null null null", "osaka null null null"),
                reads.historyOf(company).versions().stream().map(OrgUnitServiceTest::placesOf).toList());
    }

    @Test
    void aUnitNamesOnlyActiveItemsOfTheRightKindButKeepsOneThatWasDeactivated() {
        createPlace(RefKind.WORK_LOCATION, "tokyo", true);
        createPlace(RefKind.WORK_LOCATION, "closed", true);
        createPlace(RefKind.COST_CENTER, "cc-old", false);
        createPlace(RefKind.JOB_TITLE, "chief", true);
        OrgUnitId unit = createPlaced("Unit", null, "closed", null);
        refItems.insertItem(RefItem
                .ofKind(itemId("WORK_LOCATION-closed"), RefKind.WORK_LOCATION, TestIds.anyRefItemCode("closed"),
                        ItemNames.localizedEnglish("closed"))
                .withActive(false));

        FuhitoException wrongKind = failureOf(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames("A"), null,
                TestCodes.workLocationCode("chief"), null, null, LocalDate.parse("2026-04-01"), null, null, null,
                null));
        assertEquals("ref_item.unknown", wrongKind.errorCode());
        assertEquals(Map.of("kind", "WORK_LOCATION", "code", "chief"), wrongKind.messageParams());
        assertEquals(Map.of("kind", "COST_CENTER", "code", "cc-old"),
                failureOf(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames("A"), null, null,
                TestCodes.costCenterCode("cc-old"), null, LocalDate.parse("2026-04-01"), null, null, null,
                null)).messageParams());
        assertEquals("closed null closed null", placesOf(service.changeDetails(unit,
                new OrgUnitChange(LocalDate.parse("2026-05-01"),
                null, TestIds.languageOf("ja"), jaNames("Unit"), null, TestCodes.workLocationCode("closed"), null, null,
                null)).state()));
        assertEquals("ref_item.unknown", assertThrows(FuhitoException.class, () -> service.changeDetails(createPlaced(
                "B", null, "tokyo", null),
                new OrgUnitChange(LocalDate.parse("2026-05-01"), null, TestIds.languageOf("ja"), jaNames("B"),
                null,
                TestCodes.workLocationCode("closed"), null, null, null))).errorCode());
    }

    @Test
    void aWriteAsksForTheSystemThatItUses() {
        List<String> asked = new ArrayList<>();
        OrgUnitService checking = service.withGuards(Guards.NONE.withCaller(source -> asked.add(source.value()),
                OrgUnitAccess.ANY));

        OrgUnitId id = checking.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Ward"))
                .withExternalId(externalId("U-1")).withSource(sourceSystem("hr"))).unit().id();
        checking.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Clinic"))
                .withSource(sourceSystem("sheet")));
        checking.createOrgUnit(namedUnit("Lab", null, LocalDate.parse("2026-04-01")));
        OrgUnitChange change = OrgUnitChange
                .startingOn(LocalDate.parse("2026-05-01"), TestIds.languageOf("ja"), jaNames("Ward 2"));
        // The stored system and the stored ID use no system.
        checking.changeDetails(id, change, null, sourceSystem("hr"), externalId("U-1"));
        checking.changeDetails(id, change, null, sourceSystem("hr"), null);
        checking.changeDetails(id, change, null, sourceSystem("payroll"), externalId("X-9"));
        checking.rememberingReads().createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Shop"))
                .withExternalId(externalId("U-2")).withSource(sourceSystem("budget")));
        checking.alsoWriting(List.of()).changeDetails(id, change, null, sourceSystem("ledger"), externalId("L-1"));
        checking.newOrgUnits((source, value) -> Optional.empty()).createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Desk"))
                .withExternalId(externalId("U-3")).withSource(sourceSystem("s")));

        assertEquals(List.of("hr", "sheet", "payroll", "budget", "ledger", "s"), asked);
    }
}
