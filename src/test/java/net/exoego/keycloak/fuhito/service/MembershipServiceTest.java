package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.assignmentId;
import static net.exoego.keycloak.fuhito.service.TestIds.hierarchyId;
import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MembershipServiceTest {

    private static final PersonId CLERK = personId("clerk");
    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T03:00:00Z"), ZoneId.of("Asia/Tokyo"));

    private final MemoryAssignmentStore assignmentStore = new MemoryAssignmentStore();
    private final MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
    private final MemoryOrgUnitStore orgUnitStore = new MemoryOrgUnitStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final Set<String> knownUsers = Set.of("doctor", "nurse", "clerk", "idle");
    private final EmploymentService periodsOfService =
            new EmploymentService(
                    new EmploymentStores(periodOfServiceStore, externalIds, assignmentStore, refItems,
                            MemoryPersonStore.linkedTo(knownUsers), new MemoryReportingLineStore(),
                            new MemoryUnitRoleStore()),
                    new AnyEmployer());
    private final AssignmentService assignments =
            new AssignmentService(
                    new AssignmentStores(assignmentStore, externalIds, periodOfServiceStore, orgUnitStore, refItems,
                            new MemoryReportingLineStore()));
    private final OrgUnitService orgUnits = new OrgUnitService(
            new OrgUnitStores(orgUnitStore, externalIds, assignmentStore, refItems), CLOCK);
    private final MembershipService service = new MembershipService(assignmentStore, periodOfServiceStore, orgUnitStore,
            refItems, id -> knownUsers.contains(id.value()), CLOCK);

    private OrgUnitId hospital;
    private OrgUnitId nursing;
    private OrgUnitId ward;
    private OrgUnitId otherHospital;
    private PeriodOfServiceId doctorPeriodOfService;
    private PeriodOfServiceId nursePeriodOfService;
    private PeriodOfServiceId clerkPeriodOfService;

    @BeforeEach
    void createTheHospital() {
        assignmentStore.orgUnits = orgUnitStore;
        assignmentStore.periodsOfService = periodOfServiceStore;
        orgUnitStore.refItems = refItems;
        unitType("company", UnitCategory.LEGAL_ENTITY);
        unitType("branch", UnitCategory.ORDINARY_UNIT);
        unitType("union", UnitCategory.LATERAL_UNIT);
        unitType("region", UnitCategory.ROLLUP_UNIT);
        for (String[] item : new String[][] {{"OCCUPATION", "physician"}, {"OCCUPATION", "nurse"},
                {"JOB_TITLE", "director"}, {"EMPLOYMENT_TYPE", "part-time"}, {"GRADE", "g2"},
                {"ASSIGNMENT_KIND", "regular"}, {"ASSIGNMENT_KIND", "acting"}, {"WORK_LOCATION", "tokyo"},
                {"WORK_LOCATION", "osaka"},
                {"WORK_LOCATION", "nagoya"}, {"WORK_LOCATION", "home"}, {"COST_CENTER", "cc-hq"},
                {"COST_CENTER", "cc-sales"}}) {
            refItems.insertItem(RefItem
                    .ofKind(itemId(item[0] + "-" + item[1]), RefKind.valueOf(item[0]), TestIds.anyRefItemCode(item[1]),
                            ItemNames.localizedEnglish(item[1])));
        }
        hospital = createUnit("Hospital", "company", null);
        nursing = createUnit("Nursing", hospital);
        ward = createUnit("Ward", nursing);
        otherHospital = createUnit("Other Hospital", "company", null);
        doctorPeriodOfService = employUser("doctor", "D-1", null, null);
        nursePeriodOfService = employUser("nurse", "N-1", "part-time", "g2");
        clerkPeriodOfService = employUser("clerk", null, null, null);
    }

    private void unitType(String code, UnitCategory category) {
        refItems.insertItem(MarkedItems.typeOf(itemId("UNIT_TYPE-" + code), code, code, category));
    }

    private OrgUnitId createUnit(String name, OrgUnitId parentId) {
        return createUnit(name, null, parentId);
    }

    private OrgUnitId createUnit(String name, String unitType, OrgUnitId parentId) {
        return orgUnits.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames(name))
                .withUnitType(TestCodes.unitTypeCode(unitType)).withParentId(parentId)).unit().id();
    }

    private PeriodOfServiceId employUser(String userId, String staffNumber, String employmentType, String grade) {
        return periodsOfService.startPeriodOfService(NewPeriodOfService
                .startingOn(personId(userId), LocalDate.parse("2026-04-01"))
                .withStaffNumber(TestIds.staffNumber(staffNumber))
                .withEmploymentType(TestCodes.employmentTypeCode(employmentType)).withGrade(TestCodes.gradeCode(grade))
                .withWorkPercent(employmentType == null ? null : new BigDecimal("50"))).periodOfService().id();
    }

    private AssignmentId assignToUnit(PeriodOfServiceId periodOfServiceId, OrgUnitId orgUnitId,
            AssignmentValues values) {
        return assignments.addAssignment(values.withPeriodOfServiceId(periodOfServiceId).withOrgUnitId(orgUnitId))
                .view().assignmentId();
    }

    private static AssignmentValues regularMemberFrom(LocalDate validFrom) {
        return AssignmentValues.startingOn(validFrom).withKind(TestCodes.assignmentKindCode("regular"))
                .withHead(false);
    }

    @Test
    void aPersonWhoWorksOutsideTheEmployerIsSeconded() {
        // The hospital employs the nurse, and the other hospital employs the doctor. Both work in the ward.
        PeriodOfServiceId ownStaff = periodsOfService.startPeriodOfService(NewPeriodOfService
                .startingOn(personId("nurse"), LocalDate.parse("2026-04-01"))
                .withEmployerId(hospital)).periodOfService().id();
        PeriodOfServiceId guest = periodsOfService.startPeriodOfService(NewPeriodOfService
                .startingOn(personId("doctor"), LocalDate.parse("2026-04-01"))
                .withEmployerId(otherHospital)).periodOfService().id();
        AssignmentId ownStaffInWard = assignToUnit(ownStaff, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(true).withDisplayOrder(1));
        AssignmentId guestInWard = assignToUnit(guest, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(false).withDisplayOrder(2));
        AssignmentId guestAtHome = assignToUnit(guest, otherHospital,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(true).withDisplayOrder(1));

        List<Member> inWard = service.listMembers(ward, queryOn(LocalDate.parse("2026-04-01")));
        assertEquals(List.of("nurse", "doctor"), userIds(inWard));
        assertEquals(List.of(false, true), inWard.stream().map(Member::seconded).toList());
        assertEquals(List.of(hospital, otherHospital),
                inWard.stream().map(member -> member.periodOfService().employer().legalEntityId()).toList());

        // The list can keep one side only.
        assertEquals(List.of("doctor"), userIds(service.listMembers(ward, secondedQuery(true, false))));
        assertEquals(List.of("nurse"), userIds(service.listMembers(ward, secondedQuery(false, false))));
        assertEquals(List.of("doctor"), userIds(service.listMembers(hospital, secondedQuery(true, true))));
        assertEquals(List.of("nurse"), userIds(service.listMembers(hospital, secondedQuery(false, true))));
        assertEquals(List.of("doctor"), userIds(service.listMembers(otherHospital, secondedQuery(false, true))));
        assertEquals(List.of(), userIds(service.listMembers(otherHospital, secondedQuery(true, true))));
        // The list across the realm keeps the same sides.
        assertEquals(Set.of(guestInWard), acrossRealm(null, "2026-04-01", MemberCriteria.NONE.withSeconded(true)));
        assertEquals(Set.of(ownStaffInWard, guestAtHome),
                acrossRealm(null, "2026-04-01", MemberCriteria.NONE.withSeconded(false)));
        assertEquals(Set.of(ownStaffInWard), acrossRealm(ward, "2026-04-01", MemberCriteria.NONE.withSeconded(false)));

        // The doctor is seconded in the ward, and not in the hospital that employs the doctor.
        List<Member> ofDoctor = service.assignmentsOf(userId("doctor"), LocalDate.parse("2026-04-01"), false);
        assertEquals(List.of(otherHospital, ward), ofDoctor.stream().map(m -> m.orgUnit().unit().id()).toList());
        assertEquals(List.of(false, true), ofDoctor.stream().map(Member::seconded).toList());
    }

    private static MemberQuery secondedQuery(boolean wanted, boolean includeDescendants) {
        return secondedQuery(wanted, includeDescendants, null, null);
    }

    private static MemberQuery secondedQuery(boolean wanted, boolean includeDescendants, Integer first, Integer max) {
        return MemberQuery.onDate(LocalDate.parse("2026-04-01")).withIncludeDescendants(includeDescendants)
                .withFirst(first).withMax(max).withCriteria(MemberCriteria.NONE.withSeconded(wanted));
    }

    @Test
    void anAssignmentIsASecondmentWhenItsUnitBelongsToAnotherLegalEntity() {
        // A holding company above company A, and company B beside them, below a group that is no legal entity.
        OrgUnitId group = createUnit("Group", null);
        OrgUnitId holding = createUnit("Holding", "company", group);
        OrgUnitId companyA = createUnit("Company A", "company", holding);
        OrgUnitId branchA = createUnit("A Branch", "branch", companyA);
        OrgUnitId companyB = createUnit("Company B", "company", group);
        OrgUnitId branchB = createUnit("B Branch", "branch", companyB);
        OrgUnitId union = createUnit("Union", "union", null);
        OrgUnitId kanto = createUnit("Kanto", "region", null);
        OrgUnitId committee = createUnit("Committee", "union", hospital);
        PeriodOfServiceId ofA = periodsOfService.startPeriodOfService(NewPeriodOfService
                .startingOn(personId("idle"), LocalDate.parse("2026-04-01"))
                .withEmployerId(companyA)).periodOfService().id();
        PeriodOfServiceId ofH = periodsOfService.startPeriodOfService(NewPeriodOfService
                .startingOn(CLERK, LocalDate.parse("2026-04-01")).withEmployerId(holding)).periodOfService().id();
        PeriodOfServiceId ofHospital = periodsOfService.startPeriodOfService(NewPeriodOfService
                .startingOn(personId("nurse"), LocalDate.parse("2026-04-01"))
                .withEmployerId(hospital)).periodOfService().id();
        PeriodOfServiceId guest = periodsOfService.startPeriodOfService(NewPeriodOfService
                .startingOn(personId("doctor"), LocalDate.parse("2026-04-01"))
                .withEmployerId(otherHospital)).periodOfService().id();
        AssignmentId inGroup = assignToUnit(ofA, group,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(true).withDisplayOrder(0));
        AssignmentId inBranchB = assignToUnit(ofA, branchB,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(false).withDisplayOrder(0));
        AssignmentId inBranchA = assignToUnit(ofA, branchA,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(false).withDisplayOrder(1));
        AssignmentId holdingInBranchA = assignToUnit(ofH, branchA,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(true).withDisplayOrder(2));
        assignToUnit(ofA, union,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(false).withDisplayOrder(0));
        assignToUnit(ofA, kanto,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(false).withDisplayOrder(0));
        assignToUnit(ofHospital, committee,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(true).withDisplayOrder(1));
        assignToUnit(guest, committee,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(true).withDisplayOrder(2));

        // A rollup unit, a lateral root, and a unit above every legal entity belong to none.
        assertEquals(Map.of(group, false, branchB, true, branchA, false, union, false, kanto, false),
                secondedByUnit("idle", LocalDate.parse("2026-04-01")));
        // Company A is a legal entity below the holding company, so its branch belongs to company A.
        assertEquals(Map.of(branchA, true), secondedByUnit("clerk", LocalDate.parse("2026-04-01")));
        // A lateral unit below the hospital belongs to the hospital.
        assertEquals(List.of(false, true), service.listMembers(committee,
                queryOn(LocalDate.parse("2026-04-01"))).stream()
                .map(Member::seconded).toList());

        // Both sides of the filter, before the page and the count.
        assertEquals(List.of(inBranchB, holdingInBranchA), assignmentIds(service.listMembers(group,
                secondedQuery(true, true))));
        assertEquals(List.of(inBranchB), assignmentIds(service.listMembers(group, secondedQuery(true, true, null, 1))));
        assertEquals(List.of(holdingInBranchA),
                assignmentIds(service.listMembers(group, secondedQuery(true, true, 1, 1))));
        assertEquals(2, service.countMembers(group, secondedQuery(true, true, 1, 1)));
        assertEquals(List.of(inGroup, inBranchA),
                assignmentIds(service.listMembers(group, secondedQuery(false, true))));
        assertEquals(List.of(inBranchA), assignmentIds(service.listMembers(group, secondedQuery(false, true, 1, 1))));
        assertEquals(2, service.countMembers(group, secondedQuery(false, true)));
        assertEquals(List.of(holdingInBranchA),
                assignmentIds(service.listMembers(branchA, secondedQuery(true, false))));
        assertEquals(List.of(inBranchA), assignmentIds(service.listMembers(branchA, secondedQuery(false, false))));
        assertEquals(List.of(), assignmentIds(service.listMembers(kanto, secondedQuery(true, false))));
        assertEquals(1, service.countMembers(union, secondedQuery(false, false)));
        assertEquals(List.of("doctor"), userIds(service.listMembers(committee, secondedQuery(true, false))));

        // The branch is a company of its own for one year. The unit type of the date decides.
        orgUnits.changeDetails(branchA, OrgUnitChange
                .startingOn(LocalDate.parse("2027-04-01"), TestIds.languageOf("ja"), jaNames("A Branch"))
                .withUnitType(TestCodes.unitTypeCode("company")));
        orgUnits.changeDetails(branchA, OrgUnitChange
                .startingOn(LocalDate.parse("2028-04-01"), TestIds.languageOf("ja"), jaNames("A Branch"))
                .withUnitType(TestCodes.unitTypeCode("branch")));
        assertEquals(List.of(false, true, false), Stream.of("2027-03-31", "2027-04-01", "2028-04-01")
                .map(date -> secondedByUnit("idle", LocalDate.parse(date)).get(branchA)).toList());
        assertEquals(List.of("clerk"), userIds(service.listMembers(branchA,
                secondedOn(LocalDate.parse("2027-03-31")))));
        assertEquals(List.of("idle", "clerk"), userIds(service.listMembers(branchA,
                secondedOn(LocalDate.parse("2027-04-01")))));
        assertEquals(List.of("clerk"), userIds(service.listMembers(branchA,
                secondedOn(LocalDate.parse("2028-04-01")))));
    }

    private static MemberQuery secondedOn(LocalDate asOf) {
        return MemberQuery.onDate(asOf).withCriteria(MemberCriteria.NONE.withSeconded(true));
    }

    private Map<OrgUnitId, Boolean> secondedByUnit(String userId, LocalDate asOf) {
        return service.assignmentsOf(userId(userId), asOf, false).stream()
                .collect(Collectors.toMap(member -> member.assignment().orgUnitId(), Member::seconded));
    }

    @Test
    void aCursorGoesOnAfterTheRowThatItNames() {
        assignToUnit(doctorPeriodOfService, hospital,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(true).withDisplayOrder(1));
        assignToUnit(nursePeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(true).withDisplayOrder(2));
        assignToUnit(clerkPeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(true).withDisplayOrder(1));
        List<Member> all = service.listMembers(hospital, queryBelow(LocalDate.parse("2026-04-01")));
        assertEquals(List.of("doctor", "clerk", "nurse"), userIds(all));

        Assignment first = all.get(0).assignment();
        Assignment second = all.get(1).assignment();
        String afterFirst = Cursor.encodeValues(Cursor.MEMBERS, first.orgUnitId().value(),
                Integer.toString(first.displayOrder()), first.period().from().toString(), first.assignmentId().value());
        String afterSecond = Cursor.encodeValues(Cursor.MEMBERS, second.orgUnitId().value(),
                Integer.toString(second.displayOrder()), second.period().from().toString(),
                        second.assignmentId().value());

        assertEquals(List.of("clerk", "nurse"), userIds(service.listMembers(hospital,
                queryBelow(LocalDate.parse("2026-04-01")).withAfter(afterFirst))));
        assertEquals(List.of("nurse"), userIds(service.listMembers(hospital,
                queryBelow(LocalDate.parse("2026-04-01")).withMax(5).withAfter(afterSecond))));
        // In one org unit, the cursor uses the display order and what comes after it.
        assertEquals(List.of("nurse"), userIds(service.listMembers(ward,
                queryOn(LocalDate.parse("2026-04-01")).withAfter(afterSecond))));

        assertEquals("invalid.cursor_with_first", assertThrows(FuhitoException.class,
                () -> service.listMembers(hospital,
                        queryBelow(LocalDate.parse("2026-04-01")).withFirst(1).withAfter(afterFirst)))
                .errorCode());
        String unit = hospital.value();
        String row = assignmentId("a").value();
        for (String bad : List.of(Cursor.encodeValues(Cursor.MEMBERS, "one"),
                Cursor.encodeValues(Cursor.MEMBERS, "u", "1", "2026-04-01", row),
                Cursor.encodeValues(Cursor.MEMBERS, unit, "1", "2026-04-01", "a"),
                Cursor.encodeValues(Cursor.MEMBERS, unit, "x", "2026-04-01", row),
                // Java would read these as 1.
                Cursor.encodeValues(Cursor.MEMBERS, unit, "+1", "2026-04-01", row),
                Cursor.encodeValues(Cursor.MEMBERS, unit, "\uFF11", "2026-04-01", row),
                Cursor.encodeValues(Cursor.MEMBERS, unit, "2147483648", "2026-04-01", row),
                Cursor.encodeValues(Cursor.MEMBERS, unit, "1", "soon", row),
                // The database cannot hold this date.
                Cursor.encodeValues(Cursor.MEMBERS, unit, "1", "-5000-01-01", row),
                // A cursor of the list of people does not fit this list.
                Cursor.encodeValues(Cursor.PEOPLE, "p"))) {
            assertEquals("invalid.cursor", assertThrows(FuhitoException.class, () -> service.listMembers(hospital,
                    queryBelow(LocalDate.parse("2026-04-01")).withAfter(bad)))
                    .errorCode());
        }
        // A unit outside the tree has no place to go on from.
        String outside = Cursor.encodeValues(Cursor.MEMBERS, otherHospital.value(), "1", "2026-04-01", row);
        FuhitoException gone = assertThrows(FuhitoException.class, () -> service.listMembers(hospital,
                queryBelow(LocalDate.parse("2026-04-01")).withAfter(outside)));
        assertEquals("invalid.cursor_unit", gone.errorCode());
        assertEquals(Map.of("field", "after", "id", otherHospital.value(), "date", "2026-04-01"), gone.messageParams());
    }

    private static MemberQuery queryOn(LocalDate asOf) {
        return MemberQuery.onDate(asOf);
    }

    private static MemberQuery queryBelow(LocalDate asOf) {
        return MemberQuery.onDate(asOf).withIncludeDescendants(true);
    }

    private static MemberQuery keptOn(String asOf, MemberCriteria criteria) {
        return MemberQuery.onDate(LocalDate.parse(asOf)).withCriteria(criteria);
    }

    private static List<String> userIds(List<Member> members) {
        return members.stream().map(m -> m.periodOfService().userId().value()).toList();
    }

    @Test
    void listsTheMembersOfAUnitOnADate() {
        assignToUnit(nursePeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withOccupation(TestCodes.occupationCode("nurse"))
                        .withPrimary(true).withDisplayOrder(2));
        assignToUnit(doctorPeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withOccupation(TestCodes.occupationCode("physician"))
                        .withJobTitle(TestCodes.jobTitleCode("director")).withHead(true).withPrimary(false)
                        .withDisplayOrder(1));
        assignToUnit(clerkPeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-10-01")).withPrimary(true).withDisplayOrder(0));

        List<Member> spring = service.listMembers(ward, queryOn(LocalDate.parse("2026-04-01")));
        assertEquals(List.of("doctor", "nurse"), userIds(spring));
        assertEquals(List.of("clerk", "doctor", "nurse"), userIds(service.listMembers(ward,
                queryOn(LocalDate.parse("2026-10-01")))));
        assertEquals(List.of(), userIds(service.listMembers(nursing, queryOn(LocalDate.parse("2026-10-01")))));

        Member doctor = spring.getFirst();
        assertEquals(TestCodes.occupationCode("physician"), doctor.occupation());
        assertEquals(TestCodes.jobTitleCode("director"), doctor.jobTitle());
        assertEquals(TestCodes.assignmentKindCode("regular"), doctor.kind());
        assertTrue(doctor.assignment().head());
        assertEquals(TestIds.staffNumber("D-1"), doctor.periodOfService().staffNumber());
        assertNull(doctor.employmentType());
        assertNull(doctor.grade());
        assertEquals("Ward", doctor.orgUnit().version().names().primaryValue().name());
        assertNull(doctor.orgUnitPath());
        Member nurse = spring.get(1);
        assertEquals(TestCodes.employmentTypeCode("part-time"), nurse.employmentType());
        assertEquals(TestCodes.gradeCode("g2"), nurse.grade());
        assertEquals(new BigDecimal("50"), nurse.terms().workPercent());
    }

    @Test
    void listsDescendantsInTreeOrder() {
        assignToUnit(clerkPeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(true).withDisplayOrder(0));
        assignToUnit(nursePeriodOfService, nursing,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withOccupation(TestCodes.occupationCode("nurse"))
                        .withPrimary(true).withDisplayOrder(5));
        assignToUnit(doctorPeriodOfService, hospital,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withOccupation(TestCodes.occupationCode("physician"))
                        .withJobTitle(TestCodes.jobTitleCode("director")).withHead(true).withPrimary(true)
                        .withDisplayOrder(9));
        assignToUnit(doctorPeriodOfService, otherHospital,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withOccupation(TestCodes.occupationCode("physician"))
                        .withPrimary(false).withDisplayOrder(0));

        assertEquals(List.of("doctor", "nurse", "clerk"),
                userIds(service.listMembers(hospital, queryBelow(LocalDate.parse("2026-04-01")))));
        assertEquals(List.of("nurse", "clerk"), userIds(service.listMembers(nursing,
                queryBelow(LocalDate.parse("2026-04-01")))));
        assertEquals(List.of("doctor"), userIds(service.listMembers(hospital, queryOn(LocalDate.parse("2026-04-01")))));
        assertEquals(List.of("doctor"), userIds(service.listMembers(otherHospital,
                queryBelow(LocalDate.parse("2026-04-01")))));
    }

    @Test
    void filtersByOccupationJobTitleKindAndStatus() {
        AssignmentId ofNurse = assignToUnit(nursePeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withOccupation(TestCodes.occupationCode("nurse"))
                        .withPrimary(true).withDisplayOrder(2));
        assignToUnit(doctorPeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withOccupation(TestCodes.occupationCode("physician"))
                        .withJobTitle(TestCodes.jobTitleCode("director")).withHead(true).withPrimary(true)
                        .withDisplayOrder(1));
        assignToUnit(clerkPeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withKind(TestCodes.assignmentKindCode("acting"))
                        .withPrimary(true).withDisplayOrder(3));
        periodsOfService.changeTerms(nursePeriodOfService,
                TermsChange.startingOn(LocalDate.parse("2026-10-01"))
                        .withEmploymentType(TestCodes.employmentTypeCode("part-time"))
                        .withGrade(TestCodes.gradeCode("g2")).withStatus(EmploymentStatus.ON_LEAVE));

        assertEquals(List.of("nurse"), userIds(service.listMembers(ward,
                keptOn("2026-04-01", MemberCriteria.NONE.withOccupation(TestCodes.occupationCode("nurse"))))));
        assertEquals(List.of("doctor"), userIds(service.listMembers(ward,
                keptOn("2026-04-01", MemberCriteria.NONE.withJobTitle(TestCodes.jobTitleCode("director"))))));
        assertEquals(List.of(), userIds(service.listMembers(ward,
                keptOn("2026-04-01", MemberCriteria.NONE.withOccupation(TestCodes.occupationCode("nurse"))
                        .withJobTitle(TestCodes.jobTitleCode("director"))))));
        assertEquals(List.of("doctor", "nurse", "clerk"), userIds(service.listMembers(ward,
                keptOn("2026-04-01", MemberCriteria.NONE.withStatus(EmploymentStatus.ACTIVE)))));
        assertEquals(List.of("doctor", "clerk"), userIds(service.listMembers(ward,
                keptOn("2026-10-01", MemberCriteria.NONE.withStatus(EmploymentStatus.ACTIVE)))));
        assertEquals(List.of("nurse"), userIds(service.listMembers(ward,
                keptOn("2026-10-01", MemberCriteria.NONE.withStatus(EmploymentStatus.ON_LEAVE)))));
        assertEquals(Set.of(ofNurse),
                acrossRealm(null, "2026-10-01", MemberCriteria.NONE.withStatus(EmploymentStatus.ON_LEAVE)));
        assertEquals(List.of("clerk"), userIds(service.listMembers(ward,
                keptOn("2026-04-01", MemberCriteria.NONE.withKind(TestCodes.assignmentKindCode("acting"))))));
        assertEquals(List.of("doctor", "nurse"), userIds(service.listMembers(nursing,
                keptOn("2026-04-01", MemberCriteria.NONE.withKind(TestCodes.assignmentKindCode("regular")))
                        .withIncludeDescendants(true))));
        // The member on leave is still listed without a filter.
        assertEquals(3, service.listMembers(ward, queryOn(LocalDate.parse("2026-10-01"))).size());
    }

    @Test
    void listsTheAssignmentsOfADateAcrossTheRealm() {
        AssignmentId director = assignToUnit(doctorPeriodOfService, hospital,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withOccupation(TestCodes.occupationCode("physician"))
                        .withJobTitle(TestCodes.jobTitleCode("director")).withHead(true).withPrimary(true));
        AssignmentId nurse = assignToUnit(nursePeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withOccupation(TestCodes.occupationCode("nurse"))
                        .withPrimary(true));
        assignToUnit(clerkPeriodOfService, otherHospital,
                regularMemberFrom(LocalDate.parse("2026-05-01")).withPrimary(true));

        LocalDate midApril = LocalDate.parse("2026-04-15");
        assertEquals(List.of(director), service.searchAssignments(new MembershipService.AssignmentQuery(null,
                midApril, MemberCriteria.NONE.withJobTitle(TestCodes.jobTitleCode("director"))),
                Page.ofRequest(null, null), null).stream()
                        .map(member -> member.assignment().assignmentId()).toList());
        assertEquals(List.of(nurse), service.searchAssignments(new MembershipService.AssignmentQuery(ward, midApril,
                MemberCriteria.NONE.withKind(TestCodes.assignmentKindCode("regular"))), Page.ofRequest(null, null),
                null).stream()
                        .map(member -> member.assignment().assignmentId()).toList());
        assertEquals(2,
                service.countAssignments(new MembershipService.AssignmentQuery(null, midApril, MemberCriteria.NONE)));
        assertEquals(3, service.countAssignments(new MembershipService.AssignmentQuery(null,
                LocalDate.parse("2026-05-01"), MemberCriteria.NONE)));
        List<AssignmentId> all = java.util.stream.Stream.of(director, nurse)
                .sorted(java.util.Comparator.comparing(AssignmentId::value)).toList();
        assertEquals(List.of(all.get(1)), service.searchAssignments(new MembershipService.AssignmentQuery(null,
                midApril, MemberCriteria.NONE), Page.ofRequest(null, null),
                Cursor.encodeValues(Cursor.ASSIGNMENTS, all.get(0).value())).stream()
                .map(member -> member.assignment().assignmentId()).toList());
        assertEquals("ref_item.unknown", assertThrows(FuhitoException.class, () -> service.countAssignments(
                new MembershipService.AssignmentQuery(null, null,
                        MemberCriteria.NONE.withJobTitle(TestCodes.jobTitleCode("chief"))))).errorCode());
    }

    @Test
    void pagesTheMembers() {
        assignToUnit(nursePeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(true).withDisplayOrder(2));
        assignToUnit(doctorPeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(true).withDisplayOrder(1));
        assignToUnit(clerkPeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(true).withDisplayOrder(3));

        assertEquals(List.of("doctor", "nurse"), userIds(service.listMembers(ward,
                MemberQuery.onDate(LocalDate.parse("2026-04-01")).withMax(2))));
        assertEquals(List.of("nurse", "clerk"), userIds(service.listMembers(ward,
                MemberQuery.onDate(LocalDate.parse("2026-04-01")).withFirst(1))));
        assertEquals(List.of("clerk"), userIds(service.listMembers(ward,
                MemberQuery.onDate(LocalDate.parse("2026-04-01")).withFirst(2).withMax(5))));
        assertEquals(List.of(), userIds(service.listMembers(ward,
                MemberQuery.onDate(LocalDate.parse("2026-04-01")).withFirst(0).withMax(0))));
        assertEquals(List.of("doctor"), userIds(service.listMembers(ward,
                MemberQuery.onDate(LocalDate.parse("2026-04-01")).withFirst(0).withMax(1))));
        // The count is the same for every page.
        assertEquals(3, service.countMembers(ward, MemberQuery.onDate(LocalDate.parse("2026-04-01")).withFirst(2)
                .withMax(1)));
    }

    @Test
    void rejectsABadMemberQuery() {
        assertEquals("org_unit.not_found",
                assertThrows(FuhitoException.class, () -> service.listMembers(unitId("nope"),
                queryOn(LocalDate.parse("2026-04-01"))))
                        .errorCode());
        assertEquals("org_unit.not_valid_on",
                assertThrows(FuhitoException.class, () -> service.listMembers(ward,
                queryOn(LocalDate.parse("2026-03-31"))))
                        .errorCode());
        FuhitoException e = assertThrows(FuhitoException.class, () -> service.listMembers(ward,
                keptOn("2026-04-01", MemberCriteria.NONE.withOccupation(TestCodes.occupationCode("director")))));
        assertEquals("ref_item.unknown", e.errorCode());
        assertEquals(Map.of("kind", "OCCUPATION", "code", "director"), e.messageParams());
        assertEquals("ref_item.unknown", assertThrows(FuhitoException.class, () -> service.listMembers(ward,
                keptOn("2026-04-01", MemberCriteria.NONE.withJobTitle(TestCodes.jobTitleCode("nope")))))
                .errorCode());
    }

    @Test
    void withAPrimaryAssignmentInEachPeriodOfServiceTheOldestPeriodOfServiceComesFirst() {
        // The doctor works for the hospital from April, and also for the other hospital from May.
        PeriodOfServiceId second = periodsOfService.startPeriodOfService(NewPeriodOfService
                .startingOn(personId("doctor"), LocalDate.parse("2026-05-01"))
                .withEmployerId(otherHospital)).periodOfService().id();
        assignToUnit(second, otherHospital,
                regularMemberFrom(LocalDate.parse("2026-05-01")).withPrimary(true).withDisplayOrder(0));
        assignToUnit(second, hospital,
                regularMemberFrom(LocalDate.parse("2026-05-01")).withPrimary(false).withDisplayOrder(0));
        // The primary assignment of the first period of service starts later than the one of the second.
        assignToUnit(doctorPeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-06-01")).withPrimary(true).withDisplayOrder(0));
        assignToUnit(doctorPeriodOfService, nursing,
                regularMemberFrom(LocalDate.parse("2026-06-01")).withPrimary(false).withDisplayOrder(0));

        List<Member> july = service.assignmentsOf(userId("doctor"), LocalDate.parse("2026-07-01"), false);

        assertEquals(List.of(ward, otherHospital, nursing, hospital),
                july.stream().map(m -> m.assignment().orgUnitId()).toList());
        assertEquals(List.of(true, true, false, false), july.stream().map(m -> m.assignment().primary()).toList());
    }

    @Test
    void listsTheAssignmentsOfAUserWithThePrimaryFirst() {
        assignToUnit(doctorPeriodOfService, otherHospital,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withOccupation(TestCodes.occupationCode("physician"))
                        .withPrimary(false).withDisplayOrder(0));
        AssignmentId primary = assignToUnit(doctorPeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-05-01")).withOccupation(TestCodes.occupationCode("physician"))
                        .withJobTitle(TestCodes.jobTitleCode("director")).withHead(true).withPrimary(true)
                        .withDisplayOrder(0));
        assignToUnit(doctorPeriodOfService, hospital,
                regularMemberFrom(LocalDate.parse("2027-04-01")).withPrimary(false).withDisplayOrder(0));

        List<Member> today = service.assignmentsOf(userId("doctor"), null, true);

        assertEquals(List.of(ward, otherHospital), today.stream().map(m -> m.assignment().orgUnitId()).toList());
        assertEquals(primary, today.getFirst().assignment().assignmentId());
        assertEquals(List.of("Hospital", "Nursing", "Ward"),
                today.getFirst().orgUnitPath().stream().map(s -> s.version().names().primaryValue().name()).toList());
        assertEquals(List.of("Other Hospital"),
                today.get(1).orgUnitPath().stream().map(s -> s.version().names().primaryValue().name()).toList());
        assertNull(service.assignmentsOf(userId("doctor"), LocalDate.parse("2026-06-15"), false).getFirst()
                .orgUnitPath());
        assertEquals(1, service.assignmentsOf(userId("doctor"), LocalDate.parse("2026-04-15"), false).size());
        assertEquals(3, service.assignmentsOf(userId("doctor"), LocalDate.parse("2027-04-01"), false).size());
        assertEquals(List.of(), service.assignmentsOf(userId("idle"), null, false));
        FuhitoException e = assertThrows(FuhitoException.class,
                () -> service.assignmentsOf(userId("nope"), null, false));
        assertEquals(FuhitoException.Reason.NOT_FOUND, e.failureReason());
        assertEquals("user.not_found", e.errorCode());
    }

    @Test
    void readsTheHistoryOfAUserAcrossARehire() {
        AssignmentId first = assignToUnit(clerkPeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withPrimary(true).withDisplayOrder(0));
        assignments.changeDetails(first, AssignmentValues.startingOn(LocalDate.parse("2026-10-01"))
                .withJobTitle(TestCodes.jobTitleCode("director")).withHead(true).withPrimary(true));
        AssignmentId second = assignToUnit(clerkPeriodOfService, hospital,
                regularMemberFrom(LocalDate.parse("2026-07-01")).withPrimary(false).withDisplayOrder(0));
        periodsOfService.endPeriodOfService(clerkPeriodOfService, LocalDate.parse("2027-04-01"), null);
        PeriodOfServiceId rehire = periodsOfService.startPeriodOfService(NewPeriodOfService
                .startingOn(CLERK, LocalDate.parse("2028-04-01"))).periodOfService().id();
        AssignmentId third = assignToUnit(rehire, ward,
                regularMemberFrom(LocalDate.parse("2028-04-01")).withPrimary(true).withDisplayOrder(0));

        PersonHistory history = service.historyOf(userId("clerk"), periodsOfService, assignments);

        assertEquals(userId("clerk"), history.userId());
        assertEquals(CLERK, history.personId());
        // The same history is read by person.
        Person clerk = new Person(CLERK, userId("clerk"), null, Map.of(), null, 1);
        assertEquals(history, service.historyOfPerson(clerk, periodsOfService, assignments));
        assertEquals(service.assignmentsOf(userId("clerk"), LocalDate.parse("2026-06-01"), true),
                service.assignmentsOfPerson(CLERK, LocalDate.parse("2026-06-01"), true));
        assertEquals(List.of(), service.assignmentsOfPerson(personId("nope"), null, false));
        assertEquals(List.of(clerkPeriodOfService, rehire),
                history.periodsOfService().stream().map(v -> v.periodOfService().id()).toList());
        assertEquals(List.of(first, second, third),
                history.assignments().stream().map(AssignmentView::assignmentId).toList());
        assertEquals(2, history.assignments().getFirst().rows().size());
        assertEquals(List.of(), service.historyOf(userId("idle"), periodsOfService, assignments).periodsOfService());
        assertEquals("user.not_found", assertThrows(FuhitoException.class,
                () -> service.historyOf(userId("nope"), periodsOfService, assignments)).errorCode());
    }

    @Test
    void keepsTheMembersByTheWorkLocationAndTheCostCenterThatApply() {
        // The company moves from Tokyo to Osaka in October. The sales division has its own cost center.
        OrgUnitId company = placedUnit("Company", null, "tokyo", "cc-hq");
        OrgUnitId sales = placedUnit("Sales", company, null, "cc-sales");
        OrgUnitId branch = placedUnit("Branch", sales, "nagoya", null);
        OrgUnitId team = placedUnit("Team", sales, null, null);
        orgUnits.changeDetails(company, new OrgUnitChange(LocalDate.parse("2026-10-01"), null, TestIds.languageOf("ja"),
                jaNames("Company"), null,
                TestCodes.workLocationCode("osaka"), TestCodes.costCenterCode("cc-hq"), null, null));
        PeriodOfServiceId idlePeriodOfService = employUser("idle", null, null, null);
        AssignmentId atTop = assignAt(doctorPeriodOfService, company, null, null, false, 0);
        AssignmentId inTeam = assignAt(doctorPeriodOfService, team, null, null, true, 1);
        AssignmentId atHome = assignAt(nursePeriodOfService, team, "home", null, true, 2);
        AssignmentId ownTokyo = assignAt(idlePeriodOfService, team, "tokyo", null, true, 3);
        AssignmentId ownCostCenter = assignAt(clerkPeriodOfService, branch, null, "cc-hq", true, 0);

        // The value of the unit, of a unit above, or of the assignment itself.
        assertEquals(List.of(atTop, inTeam, ownTokyo), membersPlaced(company, LocalDate.parse("2026-04-01"), "tokyo",
                null));
        assertEquals(List.of(ownCostCenter), membersPlaced(company, LocalDate.parse("2026-04-01"), "nagoya", null));
        assertEquals(List.of(atHome), membersPlaced(company, LocalDate.parse("2026-04-01"), "home", null));
        // The cost center of the assignment wins over the one of the branch.
        assertEquals(List.of(inTeam, atHome, ownTokyo), membersPlaced(company, LocalDate.parse("2026-04-01"), null,
                "cc-sales"));
        assertEquals(List.of(atTop, ownCostCenter), membersPlaced(company, LocalDate.parse("2026-04-01"), null,
                "cc-hq"));
        assertEquals(List.of(inTeam, ownTokyo), membersPlaced(company, LocalDate.parse("2026-04-01"), "tokyo",
                "cc-sales"));
        // The values of the units are dated.
        assertEquals(List.of(ownTokyo), membersPlaced(company, LocalDate.parse("2026-10-01"), "tokyo", null));
        assertEquals(List.of(atTop, inTeam), membersPlaced(company, LocalDate.parse("2026-10-01"), "osaka", null));
        assertEquals(List.of(inTeam, ownTokyo), assignmentIds(service.listMembers(team,
                placesQuery(LocalDate.parse("2026-04-01"), false, "tokyo", null, null, null))));
        // The list across the realm keeps the same assignments.
        MemberCriteria inTokyo = MemberCriteria.NONE.withWorkLocation(TestCodes.workLocationCode("tokyo"));
        assertEquals(Set.of(atTop, inTeam, ownTokyo), acrossRealm(null, "2026-04-01", inTokyo));
        assertEquals(Set.of(ownTokyo), acrossRealm(null, "2026-10-01", inTokyo));
        assertEquals(Set.of(inTeam, ownTokyo), acrossRealm(team, "2026-04-01", inTokyo));
        assertEquals(Set.of(inTeam, ownTokyo), acrossRealm(null, "2026-04-01",
                inTokyo.withCostCenter(TestCodes.costCenterCode("cc-sales"))));
        assertEquals(Set.of(atTop, ownCostCenter), acrossRealm(null, "2026-04-01",
                MemberCriteria.NONE.withCostCenter(TestCodes.costCenterCode("cc-hq"))));

        // The filter applies before the page and the count.
        assertEquals(List.of(inTeam, atHome), assignmentIds(service.listMembers(company,
                placesQuery(LocalDate.parse("2026-04-01"), true, null, "cc-sales", null, 2))));
        assertEquals(List.of(ownTokyo), assignmentIds(service.listMembers(company,
                placesQuery(LocalDate.parse("2026-04-01"), true, null, "cc-sales", 2, 2))));
        assertEquals(3, service.countMembers(company, placesQuery(LocalDate.parse("2026-04-01"), true, null,
                "cc-sales", 2, 2)));
        assertEquals(1, service.countMembers(company, placesQuery(LocalDate.parse("2026-04-01"), true, "home",
                "cc-sales", null, null)));

        // In another hierarchy, the team is below a project. Its values still come from the default hierarchy.
        orgUnitStore.hierarchyCodes.put(hierarchyId("matrix-id"), TestIds.hierarchyCode("matrix"));
        OrgUnitId project = placedUnit("Project", null, "osaka", null);
        AssignmentId inProject = assignAt(clerkPeriodOfService, project, null, null, false, 0);
        orgUnits.moveOrgUnit(team, project, LocalDate.parse("2026-04-01"), TestIds.hierarchyCode("matrix"));
        assertEquals(List.of(inTeam, ownTokyo), assignmentIds(service.listMembers(project,
                queryBelow(LocalDate.parse("2026-04-01")).withHierarchy(TestIds.hierarchyCode("matrix"))
                        .withCriteria(MemberCriteria.NONE.withWorkLocation(TestCodes.workLocationCode("tokyo"))))));
        assertEquals(List.of(inProject), assignmentIds(service.listMembers(project,
                queryBelow(LocalDate.parse("2026-04-01")).withHierarchy(TestIds.hierarchyCode("matrix"))
                        .withCriteria(MemberCriteria.NONE.withWorkLocation(TestCodes.workLocationCode("osaka"))))));

        FuhitoException unknown = assertThrows(FuhitoException.class, () -> service.listMembers(company,
                placesQuery(LocalDate.parse("2026-04-01"), true, "nope", null, null, null)));
        assertEquals("ref_item.unknown", unknown.errorCode());
        assertEquals(Map.of("kind", "WORK_LOCATION", "code", "nope"), unknown.messageParams());
        // A code of another kind is unknown too.
        assertEquals(Map.of("kind", "COST_CENTER", "code", "tokyo"), assertThrows(FuhitoException.class,
                () -> service.countMembers(company,
                        placesQuery(LocalDate.parse("2026-04-01"), true, null, "tokyo", null, null))).messageParams());
    }

    @Test
    void eachMemberHasItsOwnValuesAndTheOnesThatApply() {
        OrgUnitId company = placedUnit("Company", null, "tokyo", "cc-hq");
        OrgUnitId sales = placedUnit("Sales", company, null, "cc-sales");
        assignAt(doctorPeriodOfService, company, null, null, true, 0);
        assignAt(nursePeriodOfService, sales, "home", null, true, 1);
        assignAt(clerkPeriodOfService, ward, null, null, true, 0);

        int reads = orgUnitStore.defaultsReads;
        List<Member> members = service.listMembers(company, queryBelow(LocalDate.parse("2026-04-01")));

        // One read of the units for the whole page.
        assertEquals(1, orgUnitStore.defaultsReads - reads);
        assertEquals(List.of(new LocationAndCost(null, null, TestCodes.workLocationCode("tokyo"),
                TestCodes.costCenterCode("cc-hq")), new LocationAndCost(TestCodes.workLocationCode("home"), null,
                TestCodes.workLocationCode("home"), TestCodes.costCenterCode("cc-sales"))),
                members.stream().map(Member::places).toList());
        assertEquals(new LocationAndCost(TestCodes.workLocationCode("home"), null, TestCodes.workLocationCode("home"),
                TestCodes.costCenterCode("cc-sales")),
                service.assignmentsOf(userId("nurse"), LocalDate.parse("2026-04-01"), true).getFirst().places());
        // A unit with no values above it gives none.
        assertEquals(LocationAndCost.NONE, service.listMembers(ward,
                queryOn(LocalDate.parse("2026-04-01"))).getFirst().places());
    }

    private OrgUnitId placedUnit(String name, OrgUnitId parentId, String workLocation, String costCenter) {
        return orgUnits.createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames(name), null,
                TestCodes.workLocationCode(workLocation), TestCodes.costCenterCode(costCenter), parentId,
                LocalDate.parse("2026-04-01"), null, null, null, null)).unit().id();
    }

    private AssignmentId assignAt(PeriodOfServiceId periodOfServiceId, OrgUnitId orgUnitId, String workLocation,
            String costCenter, boolean primary, int displayOrder) {
        return assignments.addAssignment(new AssignmentValues(periodOfServiceId, orgUnitId,
                LocalDate.parse("2026-04-01"), null, null,
                null, TestCodes.assignmentKindCode("regular"), TestCodes.workLocationCode(workLocation),
                TestCodes.costCenterCode(costCenter), false, primary, null, null,
                displayOrder, null, null, null))
                .view().assignmentId();
    }

    private static MemberQuery placesQuery(LocalDate asOf, boolean includeDescendants, String workLocation,
            String costCenter, Integer first, Integer max) {
        return MemberQuery.onDate(asOf).withIncludeDescendants(includeDescendants).withFirst(first).withMax(max)
                .withCriteria(MemberCriteria.NONE.withWorkLocation(TestCodes.workLocationCode(workLocation))
                        .withCostCenter(TestCodes.costCenterCode(costCenter)));
    }

    private List<AssignmentId> membersPlaced(OrgUnitId orgUnitId, LocalDate asOf, String workLocation,
            String costCenter) {
        return assignmentIds(service.listMembers(orgUnitId,
                placesQuery(asOf, true, workLocation, costCenter, null, null)));
    }

    private static List<AssignmentId> assignmentIds(List<Member> members) {
        return members.stream().map(member -> member.assignment().assignmentId()).toList();
    }

    // The assignments of the list across the realm. Its count must be the number of them.
    private Set<AssignmentId> acrossRealm(OrgUnitId orgUnitId, String asOf, MemberCriteria criteria) {
        MembershipService.AssignmentQuery search =
                new MembershipService.AssignmentQuery(orgUnitId, LocalDate.parse(asOf), criteria);
        List<AssignmentId> ids = assignmentIds(service.searchAssignments(search, Page.ofRequest(null, null), null));
        assertEquals(ids.size(), service.countAssignments(search));
        return Set.copyOf(ids);
    }

    @Test
    void readsAMemberWhoseReferenceItemWasRemoved() {
        assignToUnit(doctorPeriodOfService, ward,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withOccupation(TestCodes.occupationCode("physician"))
                        .withPrimary(true).withDisplayOrder(0));
        refItems.deleteById(itemId("OCCUPATION-physician"));

        assertNull(service.listMembers(ward, queryOn(LocalDate.parse("2026-04-01"))).getFirst().occupation());
    }

    @Test
    void withNoDateEachAssignmentIsJudgedOnTheDateOfItsOwnUnit() {
        // 01:00 on July 1 in Tokyo. It is still June 30 in New York.
        Clock base = Clock.fixed(Instant.parse("2026-06-30T16:00:00Z"), ZoneId.of("UTC"));
        orgUnits.setTime(otherHospital, BusinessDay.unitZoneOf("America/New_York"), null);
        AssignmentId endsInJune = assignToUnit(doctorPeriodOfService, otherHospital,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withOccupation(TestCodes.occupationCode("physician"))
                        .withPrimary(false).withDisplayOrder(0));
        assignments.endAssignment(endsInJune, LocalDate.parse("2026-07-01"));
        AssignmentId startsInJuly = assignToUnit(doctorPeriodOfService, hospital,
                regularMemberFrom(LocalDate.parse("2026-07-01")).withOccupation(TestCodes.occupationCode("physician"))
                        .withPrimary(true).withDisplayOrder(0));
        assignToUnit(nursePeriodOfService, otherHospital,
                regularMemberFrom(LocalDate.parse("2026-07-01")).withOccupation(TestCodes.occupationCode("nurse"))
                        .withPrimary(false).withDisplayOrder(0));
        MembershipService zoned = new MembershipService(assignmentStore, periodOfServiceStore, orgUnitStore, refItems,
                id -> knownUsers.contains(id.value()),
                new UnitDays(orgUnitStore, BusinessDay.realmRule("Asia/Tokyo", null), base));

        List<Member> today = zoned.assignmentsOf(userId("doctor"), null, true);

        // The one in New York holds until its June 30 ends. The one in Tokyo started on its July 1.
        assertEquals(List.of(startsInJuly, endsInJune),
                today.stream().map(m -> m.assignment().assignmentId()).toList());
        assertEquals(List.of("Hospital"), today.getFirst().orgUnitPath().stream().map(s -> s.version().names().primaryValue().name()).toList());
        assertEquals(List.of(startsInJuly),
                zoned.assignmentsOf(userId("doctor"), LocalDate.parse("2026-07-01"), false).stream()
                        .map(m -> m.assignment().assignmentId()).toList());
        assertEquals(List.of("doctor"), userIds(zoned.listMembers(otherHospital, queryOn(null))));
        assertEquals(List.of("nurse"), userIds(zoned.listMembers(otherHospital,
                queryOn(LocalDate.parse("2026-07-01")))));
        assertEquals(List.of("doctor"), userIds(zoned.listMembers(hospital, queryOn(null))));
    }

    @Test
    void withNoDateAnAssignmentHoldsInTheUnitThatIsFarthestBehindTheRealm() {
        // 00:30 on July 1 in the realm. It is still June 28 in the other hospital.
        Clock base = Clock.fixed(Instant.parse("2026-06-30T06:30:00Z"), ZoneId.of("UTC"));
        orgUnits.setTime(otherHospital, BusinessDay.unitZoneOf("-18:00"), "23:59");
        AssignmentId endsInJune = assignToUnit(doctorPeriodOfService, otherHospital,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withOccupation(TestCodes.occupationCode("physician"))
                        .withPrimary(false).withDisplayOrder(0));
        assignments.endAssignment(endsInJune, LocalDate.parse("2026-06-29"));
        AssignmentId ended = assignToUnit(nursePeriodOfService, otherHospital,
                regularMemberFrom(LocalDate.parse("2026-04-01")).withOccupation(TestCodes.occupationCode("nurse"))
                        .withPrimary(false).withDisplayOrder(0));
        assignments.endAssignment(ended, LocalDate.parse("2026-06-28"));
        MembershipService zoned = new MembershipService(assignmentStore, periodOfServiceStore, orgUnitStore, refItems,
                id -> knownUsers.contains(id.value()),
                new UnitDays(orgUnitStore, BusinessDay.realmRule("+18:00", null), base));

        assertEquals(List.of(endsInJune), zoned.assignmentsOf(userId("doctor"), null, false).stream()
                .map(m -> m.assignment().assignmentId()).toList());
        assertEquals(List.of(), zoned.assignmentsOf(userId("nurse"), null, false));
    }
}
