package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.UnitNames.ja;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MembershipServiceTest {

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T03:00:00Z"), ZoneId.of("Asia/Tokyo"));

    private final MemoryAssignmentStore assignmentStore = new MemoryAssignmentStore();
    private final MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
    private final MemoryOrgUnitStore orgUnitStore = new MemoryOrgUnitStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final Set<String> knownUsers = Set.of("doctor", "nurse", "clerk", "idle");
    private final EmploymentService periodsOfService =
            new EmploymentService(periodOfServiceStore, externalIds, assignmentStore, refItems, MemoryPersonStore
            .linked(knownUsers), new MemoryReportingLineStore(), new MemoryUnitRoleStore(), new AnyEmployer());
    private final AssignmentService assignments =
            new AssignmentService(assignmentStore, externalIds, periodOfServiceStore, orgUnitStore, refItems,
            new MemoryReportingLineStore());
    private final OrgUnitService orgUnits = new OrgUnitService(orgUnitStore, externalIds, assignmentStore, refItems, CLOCK);
    private final MembershipService service = new MembershipService(assignmentStore, periodOfServiceStore, orgUnitStore,
            refItems, knownUsers::contains, CLOCK);

    private String hospital;
    private String nursing;
    private String ward;
    private String otherHospital;
    private String doctorPeriodOfService;
    private String nursePeriodOfService;
    private String clerkPeriodOfService;

    @BeforeEach
    void createTheHospital() {
        assignmentStore.orgUnits = orgUnitStore;
        assignmentStore.periodsOfService = periodOfServiceStore;
        orgUnitStore.refItems = refItems;
        // The marks are legal entity, acting head, lateral, and rollup.
        unitType("company", true, false, false);
        unitType("branch", false, false, false);
        unitType("union", false, true, false);
        unitType("region", false, false, true);
        for (String[] item : new String[][] {{"OCCUPATION", "physician"}, {"OCCUPATION", "nurse"},
                {"JOB_TITLE", "director"}, {"EMPLOYMENT_TYPE", "part-time"}, {"GRADE", "g2"},
                {"ASSIGNMENT_KIND", "regular"}, {"WORK_LOCATION", "tokyo"}, {"WORK_LOCATION", "osaka"},
                {"WORK_LOCATION", "nagoya"}, {"WORK_LOCATION", "home"}, {"COST_CENTER", "cc-hq"},
                {"COST_CENTER", "cc-sales"}}) {
            refItems.insert(new RefItem(item[0] + "-" + item[1], RefKind.valueOf(item[0]), item[1], ItemNames.of(item[1]),
                    0, Map.of(), true));
        }
        hospital = unit("Hospital", "company", null);
        nursing = unit("Nursing", hospital);
        ward = unit("Ward", nursing);
        otherHospital = unit("Other Hospital", "company", null);
        doctorPeriodOfService = employ("doctor", "D-1", null, null);
        nursePeriodOfService = employ("nurse", "N-1", "part-time", "g2");
        clerkPeriodOfService = employ("clerk", null, null, null);
    }

    private void unitType(String code, boolean legalEntity, boolean lateral, boolean rollup) {
        refItems.insert(new RefItem("UNIT_TYPE-" + code, RefKind.UNIT_TYPE, code, ItemNames.of(code), 0, Map.of(),
                true, legalEntity, false, lateral, rollup));
    }

    private String unit(String name, String parentId) {
        return unit(name, null, parentId);
    }

    private String unit(String name, String unitType, String parentId) {
        return orgUnits.create(new NewOrgUnit(null, "ja", ja(name), unitType, parentId, "2026-04-01", null,
                null, null, null)).unit().id();
    }

    private String employ(String userId, String staffNumber, String employmentType, String grade) {
        return periodsOfService.start(new NewPeriodOfService(userId, "2026-04-01", null, staffNumber, employmentType,
                grade,
                null, employmentType == null ? null : new BigDecimal("50"), null, null, null)).periodOfService().id();
    }

    private String assign(String periodOfServiceId, String orgUnitId, String validFrom, String occupation,
            String jobTitle, boolean primary, Integer displayOrder) {
        return assignments.add(new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, null, jobTitle, occupation,
                "regular", jobTitle != null, primary, null, null, displayOrder, null, null, null)).view().assignmentId();
    }

    @Test
    void aPersonWhoWorksOutsideTheEmployerIsSeconded() {
        // The hospital employs the nurse, and the other hospital employs the doctor. Both work in the ward.
        String ownStaff = periodsOfService.start(new NewPeriodOfService("nurse", "2026-04-01", null, null, null, null,
                null, null, null, null, null, null, hospital)).periodOfService().id();
        String guest = periodsOfService.start(new NewPeriodOfService("doctor", "2026-04-01", null, null, null, null,
                null, null, null, null, null, null, otherHospital)).periodOfService().id();
        assign(ownStaff, ward, "2026-04-01", null, null, true, 1);
        assign(guest, ward, "2026-04-01", null, null, false, 2);
        assign(guest, otherHospital, "2026-04-01", null, null, true, 1);

        List<Member> inWard = service.members(ward, on("2026-04-01"));
        assertEquals(List.of("nurse", "doctor"), userIds(inWard));
        assertEquals(List.of(false, true), inWard.stream().map(Member::seconded).toList());
        assertEquals(List.of(hospital, otherHospital),
                inWard.stream().map(member -> member.periodOfService().employer().legalEntityId()).toList());

        // The list can keep one side only.
        assertEquals(List.of("doctor"), userIds(service.members(ward, seconded(true, false))));
        assertEquals(List.of("nurse"), userIds(service.members(ward, seconded(false, false))));
        assertEquals(List.of("doctor"), userIds(service.members(hospital, seconded(true, true))));
        assertEquals(List.of("nurse"), userIds(service.members(hospital, seconded(false, true))));
        assertEquals(List.of("doctor"), userIds(service.members(otherHospital, seconded(false, true))));
        assertEquals(List.of(), userIds(service.members(otherHospital, seconded(true, true))));

        // The doctor is seconded in the ward, and not in the hospital that employs the doctor.
        List<Member> ofDoctor = service.assignmentsOf("doctor", "2026-04-01", false);
        assertEquals(List.of(otherHospital, ward), ofDoctor.stream().map(m -> m.orgUnit().unit().id()).toList());
        assertEquals(List.of(false, true), ofDoctor.stream().map(Member::seconded).toList());
    }

    private static MemberQuery seconded(boolean wanted, boolean includeDescendants) {
        return seconded(wanted, includeDescendants, null, null);
    }

    private static MemberQuery seconded(boolean wanted, boolean includeDescendants, Integer first, Integer max) {
        return new MemberQuery("2026-04-01", includeDescendants, null, null, null, first, max, null, null, wanted,
                null, null);
    }

    @Test
    void anAssignmentIsASecondmentWhenItsUnitBelongsToAnotherLegalEntity() {
        // A holding company above company A, and company B beside them, below a group that is no legal entity.
        String group = unit("Group", null);
        String holding = unit("Holding", "company", group);
        String companyA = unit("Company A", "company", holding);
        String branchA = unit("A Branch", "branch", companyA);
        String companyB = unit("Company B", "company", group);
        String branchB = unit("B Branch", "branch", companyB);
        String union = unit("Union", "union", null);
        String kanto = unit("Kanto", "region", null);
        String committee = unit("Committee", "union", hospital);
        String ofA = periodsOfService.start(new NewPeriodOfService("idle", "2026-04-01", null, null, null, null, null,
                null, null, null, null, null, companyA)).periodOfService().id();
        String ofH = periodsOfService.start(new NewPeriodOfService("clerk", "2026-04-01", null, null, null, null, null,
                null, null, null, null, null, holding)).periodOfService().id();
        String ofHospital = periodsOfService.start(new NewPeriodOfService("nurse", "2026-04-01", null, null, null, null,
                null, null, null, null, null, null, hospital)).periodOfService().id();
        String guest = periodsOfService.start(new NewPeriodOfService("doctor", "2026-04-01", null, null, null, null,
                null, null, null, null, null, null, otherHospital)).periodOfService().id();
        String inGroup = assign(ofA, group, "2026-04-01", null, null, true, 0);
        String inBranchB = assign(ofA, branchB, "2026-04-01", null, null, false, 0);
        String inBranchA = assign(ofA, branchA, "2026-04-01", null, null, false, 1);
        String holdingInBranchA = assign(ofH, branchA, "2026-04-01", null, null, true, 2);
        assign(ofA, union, "2026-04-01", null, null, false, 0);
        assign(ofA, kanto, "2026-04-01", null, null, false, 0);
        assign(ofHospital, committee, "2026-04-01", null, null, true, 1);
        assign(guest, committee, "2026-04-01", null, null, true, 2);

        // A rollup unit, a lateral root, and a unit above every legal entity belong to none.
        assertEquals(Map.of(group, false, branchB, true, branchA, false, union, false, kanto, false),
                secondedByUnit("idle", "2026-04-01"));
        // Company A is a legal entity below the holding company, so its branch belongs to company A.
        assertEquals(Map.of(branchA, true), secondedByUnit("clerk", "2026-04-01"));
        // A lateral unit below the hospital belongs to the hospital.
        assertEquals(List.of(false, true), service.members(committee, on("2026-04-01")).stream()
                .map(Member::seconded).toList());

        // Both sides of the filter, before the page and the count.
        assertEquals(List.of(inBranchB, holdingInBranchA), assignmentIds(service.members(group,
                seconded(true, true))));
        assertEquals(List.of(inBranchB), assignmentIds(service.members(group, seconded(true, true, null, 1))));
        assertEquals(List.of(holdingInBranchA), assignmentIds(service.members(group, seconded(true, true, 1, 1))));
        assertEquals(2, service.countMembers(group, seconded(true, true, 1, 1)));
        assertEquals(List.of(inGroup, inBranchA), assignmentIds(service.members(group, seconded(false, true))));
        assertEquals(List.of(inBranchA), assignmentIds(service.members(group, seconded(false, true, 1, 1))));
        assertEquals(2, service.countMembers(group, seconded(false, true)));
        assertEquals(List.of(holdingInBranchA), assignmentIds(service.members(branchA, seconded(true, false))));
        assertEquals(List.of(inBranchA), assignmentIds(service.members(branchA, seconded(false, false))));
        assertEquals(List.of(), assignmentIds(service.members(kanto, seconded(true, false))));
        assertEquals(1, service.countMembers(union, seconded(false, false)));
        assertEquals(List.of("doctor"), userIds(service.members(committee, seconded(true, false))));

        // The branch is a company of its own for one year. The unit type of the date decides.
        orgUnits.changeDetails(branchA, new OrgUnitChange("2027-04-01", null, "ja", ja("A Branch"), "company",
                null, null));
        orgUnits.changeDetails(branchA, new OrgUnitChange("2028-04-01", null, "ja", ja("A Branch"), "branch",
                null, null));
        assertEquals(List.of(false, true, false), List.of("2027-03-31", "2027-04-01", "2028-04-01").stream()
                .map(date -> secondedByUnit("idle", date).get(branchA)).toList());
        assertEquals(List.of("clerk"), userIds(service.members(branchA, secondedOn("2027-03-31"))));
        assertEquals(List.of("idle", "clerk"), userIds(service.members(branchA, secondedOn("2027-04-01"))));
        assertEquals(List.of("clerk"), userIds(service.members(branchA, secondedOn("2028-04-01"))));
    }

    private static MemberQuery secondedOn(String asOf) {
        return new MemberQuery(asOf, false, null, null, null, null, null, null, null, true, null, null);
    }

    private Map<String, Boolean> secondedByUnit(String userId, String asOf) {
        return service.assignmentsOf(userId, asOf, false).stream()
                .collect(Collectors.toMap(member -> member.assignment().orgUnitId(), Member::seconded));
    }

    @Test
    void aCursorGoesOnAfterTheRowThatItNames() {
        assign(doctorPeriodOfService, hospital, "2026-04-01", null, null, true, 1);
        assign(nursePeriodOfService, ward, "2026-04-01", null, null, true, 2);
        assign(clerkPeriodOfService, ward, "2026-04-01", null, null, true, 1);
        List<Member> all = service.members(hospital, below("2026-04-01"));
        assertEquals(List.of("doctor", "clerk", "nurse"), userIds(all));

        Assignment first = all.get(0).assignment();
        Assignment second = all.get(1).assignment();
        String afterFirst = Cursor.encode(Cursor.MEMBERS, first.orgUnitId(), Integer.toString(first.displayOrder()),
                first.period().from().toString(), first.assignmentId());
        String afterSecond = Cursor.encode(Cursor.MEMBERS, second.orgUnitId(), Integer.toString(second.displayOrder()),
                second.period().from().toString(), second.assignmentId());

        assertEquals(List.of("clerk", "nurse"), userIds(service.members(hospital,
                new MemberQuery("2026-04-01", true, null, null, null, null, null, null, afterFirst, null, null,
                        null))));
        assertEquals(List.of("nurse"), userIds(service.members(hospital,
                new MemberQuery("2026-04-01", true, null, null, null, null, 5, null, afterSecond, null, null,
                        null))));
        // In one org unit, the cursor uses the display order and what comes after it.
        assertEquals(List.of("nurse"), userIds(service.members(ward,
                new MemberQuery("2026-04-01", false, null, null, null, null, null, null, afterSecond, null, null,
                        null))));

        assertEquals("invalid.cursor_with_first", assertThrows(FuhitoException.class, () -> service.members(hospital,
                new MemberQuery("2026-04-01", true, null, null, null, 1, null, null, afterFirst, null, null, null)))
                .errorCode());
        for (String bad : List.of(Cursor.encode(Cursor.MEMBERS, "one"),
                Cursor.encode(Cursor.MEMBERS, "u", "x", "2026-04-01", "a"),
                // Java would read these as 1.
                Cursor.encode(Cursor.MEMBERS, "u", "+1", "2026-04-01", "a"),
                Cursor.encode(Cursor.MEMBERS, "u", "\uFF11", "2026-04-01", "a"),
                Cursor.encode(Cursor.MEMBERS, "u", "2147483648", "2026-04-01", "a"),
                Cursor.encode(Cursor.MEMBERS, "u", "1", "soon", "a"),
                // The database cannot hold this date.
                Cursor.encode(Cursor.MEMBERS, "u", "1", "-5000-01-01", "a"),
                // A cursor of the list of people does not fit this list.
                Cursor.encode(Cursor.PEOPLE, "p"))) {
            assertEquals("invalid.cursor", assertThrows(FuhitoException.class, () -> service.members(hospital,
                    new MemberQuery("2026-04-01", true, null, null, null, null, null, null, bad, null, null, null)))
                    .errorCode());
        }
        // A unit outside the tree has no place to go on from.
        String outside = Cursor.encode(Cursor.MEMBERS, otherHospital, "1", "2026-04-01", "a");
        FuhitoException gone = assertThrows(FuhitoException.class, () -> service.members(hospital,
                new MemberQuery("2026-04-01", true, null, null, null, null, null, null, outside, null, null, null)));
        assertEquals("invalid.cursor_unit", gone.errorCode());
        assertEquals(Map.of("field", "after", "id", otherHospital, "date", "2026-04-01"), gone.messageParams());
    }

    private static MemberQuery on(String asOf) {
        return new MemberQuery(asOf, false, null, null, null, null, null);
    }

    private static MemberQuery below(String asOf) {
        return new MemberQuery(asOf, true, null, null, null, null, null);
    }

    private static List<String> userIds(List<Member> members) {
        return members.stream().map(m -> m.periodOfService().userId()).toList();
    }

    @Test
    void listsTheMembersOfAUnitOnADate() {
        assign(nursePeriodOfService, ward, "2026-04-01", "nurse", null, true, 2);
        assign(doctorPeriodOfService, ward, "2026-04-01", "physician", "director", false, 1);
        assign(clerkPeriodOfService, ward, "2026-10-01", null, null, true, 0);

        List<Member> spring = service.members(ward, on("2026-04-01"));
        assertEquals(List.of("doctor", "nurse"), userIds(spring));
        assertEquals(List.of("clerk", "doctor", "nurse"), userIds(service.members(ward, on("2026-10-01"))));
        assertEquals(List.of(), userIds(service.members(nursing, on("2026-10-01"))));

        Member doctor = spring.getFirst();
        assertEquals("physician", doctor.occupation());
        assertEquals("director", doctor.jobTitle());
        assertEquals("regular", doctor.kind());
        assertTrue(doctor.assignment().head());
        assertEquals("D-1", doctor.periodOfService().staffNumber());
        assertNull(doctor.employmentType());
        assertNull(doctor.grade());
        assertEquals("Ward", doctor.orgUnit().version().names().primaryValue().name());
        assertNull(doctor.orgUnitPath());
        Member nurse = spring.get(1);
        assertEquals("part-time", nurse.employmentType());
        assertEquals("g2", nurse.grade());
        assertEquals(new BigDecimal("50"), nurse.terms().workPercent());
    }

    @Test
    void listsDescendantsInTreeOrder() {
        assign(clerkPeriodOfService, ward, "2026-04-01", null, null, true, 0);
        assign(nursePeriodOfService, nursing, "2026-04-01", "nurse", null, true, 5);
        assign(doctorPeriodOfService, hospital, "2026-04-01", "physician", "director", true, 9);
        assign(doctorPeriodOfService, otherHospital, "2026-04-01", "physician", null, false, 0);

        assertEquals(List.of("doctor", "nurse", "clerk"), userIds(service.members(hospital, below("2026-04-01"))));
        assertEquals(List.of("nurse", "clerk"), userIds(service.members(nursing, below("2026-04-01"))));
        assertEquals(List.of("doctor"), userIds(service.members(hospital, on("2026-04-01"))));
        assertEquals(List.of("doctor"), userIds(service.members(otherHospital, below("2026-04-01"))));
    }

    @Test
    void filtersByOccupationJobTitleAndStatus() {
        assign(nursePeriodOfService, ward, "2026-04-01", "nurse", null, true, 2);
        assign(doctorPeriodOfService, ward, "2026-04-01", "physician", "director", true, 1);
        assign(clerkPeriodOfService, ward, "2026-04-01", null, null, true, 3);
        periodsOfService.changeTerms(nursePeriodOfService, new TermsChange("2026-10-01", "part-time", "g2", "ON_LEAVE",
                null, null));

        assertEquals(List.of("nurse"), userIds(service.members(ward,
                new MemberQuery("2026-04-01", false, "nurse", null, null, null, null))));
        assertEquals(List.of("doctor"), userIds(service.members(ward,
                new MemberQuery("2026-04-01", false, null, "director", null, null, null))));
        assertEquals(List.of(), userIds(service.members(ward,
                new MemberQuery("2026-04-01", false, "nurse", "director", null, null, null))));
        assertEquals(List.of("doctor", "nurse", "clerk"), userIds(service.members(ward,
                new MemberQuery("2026-04-01", false, null, null, "ACTIVE", null, null))));
        assertEquals(List.of("doctor", "clerk"), userIds(service.members(ward,
                new MemberQuery("2026-10-01", false, null, null, "ACTIVE", null, null))));
        assertEquals(List.of("nurse"), userIds(service.members(ward,
                new MemberQuery("2026-10-01", false, null, null, "ON_LEAVE", null, null))));
        // The member on leave is still listed without a filter.
        assertEquals(3, service.members(ward, on("2026-10-01")).size());
    }

    @Test
    void listsTheAssignmentsOfADateAcrossTheRealm() {
        String director = assign(doctorPeriodOfService, hospital, "2026-04-01", "physician", "director", true, null);
        String nurse = assign(nursePeriodOfService, ward, "2026-04-01", "nurse", null, true, null);
        assign(clerkPeriodOfService, otherHospital, "2026-05-01", null, null, true, null);

        assertEquals(List.of(director), service.search(new MembershipService.Search(null, "director", null, null,
                "2026-04-15"), Page.of(null, null), null).stream().map(member -> member.assignment().assignmentId()).toList());
        assertEquals(List.of(nurse), service.search(new MembershipService.Search(ward, null, null, "regular",
                "2026-04-15"), Page.of(null, null), null).stream().map(member -> member.assignment().assignmentId()).toList());
        assertEquals(2, service.count(new MembershipService.Search(null, null, null, null, "2026-04-15")));
        assertEquals(3, service.count(new MembershipService.Search(null, null, null, null, "2026-05-01")));
        List<String> all = java.util.stream.Stream.of(director, nurse).sorted().toList();
        assertEquals(List.of(all.get(1)), service.search(new MembershipService.Search(null, null, null, null,
                "2026-04-15"), Page.of(null, null), Cursor.encode(Cursor.ASSIGNMENTS, all.get(0))).stream()
                .map(member -> member.assignment().assignmentId()).toList());
        assertEquals("ref_item.unknown", assertThrows(FuhitoException.class, () -> service.count(
                new MembershipService.Search(null, "chief", null, null, null))).errorCode());
    }

    @Test
    void pagesTheMembers() {
        assign(nursePeriodOfService, ward, "2026-04-01", null, null, true, 2);
        assign(doctorPeriodOfService, ward, "2026-04-01", null, null, true, 1);
        assign(clerkPeriodOfService, ward, "2026-04-01", null, null, true, 3);

        assertEquals(List.of("doctor", "nurse"), userIds(service.members(ward,
                new MemberQuery("2026-04-01", false, null, null, null, null, 2))));
        assertEquals(List.of("nurse", "clerk"), userIds(service.members(ward,
                new MemberQuery("2026-04-01", false, null, null, null, 1, null))));
        assertEquals(List.of("clerk"), userIds(service.members(ward,
                new MemberQuery("2026-04-01", false, null, null, null, 2, 5))));
        assertEquals(List.of(), userIds(service.members(ward,
                new MemberQuery("2026-04-01", false, null, null, null, 0, 0))));
        assertEquals(List.of("doctor"), userIds(service.members(ward,
                new MemberQuery("2026-04-01", false, null, null, null, 0, 1))));
        // The count is the same for every page.
        assertEquals(3, service.countMembers(ward, new MemberQuery("2026-04-01", false, null, null, null, 2, 1)));
    }

    @Test
    void rejectsABadMemberQuery() {
        assertEquals("org_unit.not_found",
                assertThrows(FuhitoException.class, () -> service.members("nope", on("2026-04-01"))).errorCode());
        assertEquals("org_unit.not_valid_on",
                assertThrows(FuhitoException.class, () -> service.members(ward, on("2026-03-31"))).errorCode());
        assertEquals("invalid.date",
                assertThrows(FuhitoException.class, () -> service.members(ward, on("x"))).errorCode());
        assertEquals("invalid.choice", assertThrows(FuhitoException.class, () -> service.members(ward,
                new MemberQuery("2026-04-01", false, null, null, "GONE", null, null))).errorCode());
        FuhitoException e = assertThrows(FuhitoException.class, () -> service.members(ward,
                new MemberQuery("2026-04-01", false, "director", null, null, null, null)));
        assertEquals("ref_item.unknown", e.errorCode());
        assertEquals(Map.of("kind", "OCCUPATION", "code", "director"), e.messageParams());
        assertEquals("ref_item.unknown", assertThrows(FuhitoException.class, () -> service.members(ward,
                new MemberQuery("2026-04-01", false, null, "nope", null, null, null))).errorCode());
    }

    @Test
    void withAPrimaryAssignmentInEachPeriodOfServiceTheOldestPeriodOfServiceComesFirst() {
        // The doctor works for the hospital from April, and also for the other hospital from May.
        String second = periodsOfService.start(new NewPeriodOfService("doctor", "2026-05-01", null, null, null, null,
                null, null, null, null, null, null, otherHospital)).periodOfService().id();
        assign(second, otherHospital, "2026-05-01", null, null, true, 0);
        assign(second, hospital, "2026-05-01", null, null, false, 0);
        // The primary assignment of the first period of service starts later than the one of the second.
        assign(doctorPeriodOfService, ward, "2026-06-01", null, null, true, 0);
        assign(doctorPeriodOfService, nursing, "2026-06-01", null, null, false, 0);

        List<Member> july = service.assignmentsOf("doctor", "2026-07-01", false);

        assertEquals(List.of(ward, otherHospital, nursing, hospital),
                july.stream().map(m -> m.assignment().orgUnitId()).toList());
        assertEquals(List.of(true, true, false, false), july.stream().map(m -> m.assignment().primary()).toList());
    }

    @Test
    void listsTheAssignmentsOfAUserWithThePrimaryFirst() {
        assign(doctorPeriodOfService, otherHospital, "2026-04-01", "physician", null, false, 0);
        String primary = assign(doctorPeriodOfService, ward, "2026-05-01", "physician", "director", true, 0);
        assign(doctorPeriodOfService, hospital, "2027-04-01", null, null, false, 0);

        List<Member> today = service.assignmentsOf("doctor", null, true);

        assertEquals(List.of(ward, otherHospital), today.stream().map(m -> m.assignment().orgUnitId()).toList());
        assertEquals(primary, today.getFirst().assignment().assignmentId());
        assertEquals(List.of("Hospital", "Nursing", "Ward"),
                today.getFirst().orgUnitPath().stream().map(s -> s.version().names().primaryValue().name()).toList());
        assertEquals(List.of("Other Hospital"),
                today.get(1).orgUnitPath().stream().map(s -> s.version().names().primaryValue().name()).toList());
        assertNull(service.assignmentsOf("doctor", "2026-06-15", false).getFirst().orgUnitPath());
        assertEquals(1, service.assignmentsOf("doctor", "2026-04-15", false).size());
        assertEquals(3, service.assignmentsOf("doctor", "2027-04-01", false).size());
        assertEquals(List.of(), service.assignmentsOf("idle", null, false));
        FuhitoException e = assertThrows(FuhitoException.class, () -> service.assignmentsOf("nope", null, false));
        assertEquals(FuhitoException.Reason.NOT_FOUND, e.failureReason());
        assertEquals("user.not_found", e.errorCode());
    }

    @Test
    void readsTheHistoryOfAUserAcrossARehire() {
        String first = assign(clerkPeriodOfService, ward, "2026-04-01", null, null, true, 0);
        assignments.changeDetails(first, new AssignmentValues(null, null, "2026-10-01", null, "director", null, null,
                true, true, null, null, null, null, null, null));
        String second = assign(clerkPeriodOfService, hospital, "2026-07-01", null, null, false, 0);
        periodsOfService.end(clerkPeriodOfService, "2027-04-01", null);
        String rehire = periodsOfService.start(new NewPeriodOfService("clerk", "2028-04-01", null, null, null, null,
                null, null, null, null, null)).periodOfService().id();
        String third = assign(rehire, ward, "2028-04-01", null, null, true, 0);

        UserHistory history = service.historyOf("clerk", periodsOfService, assignments);

        assertEquals("clerk", history.userId());
        assertEquals("clerk", history.personId());
        // The same history is read by person.
        Person clerk = new Person("clerk", "clerk", null, Map.of(), null, 1);
        assertEquals(history, service.historyOfPerson(clerk, periodsOfService, assignments));
        assertEquals(service.assignmentsOf("clerk", "2026-06-01", true),
                service.assignmentsOfPerson("clerk", "2026-06-01", true));
        assertEquals(List.of(), service.assignmentsOfPerson("nope", null, false));
        assertEquals(List.of(clerkPeriodOfService, rehire),
                history.periodsOfService().stream().map(v -> v.periodOfService().id()).toList());
        assertEquals(List.of(first, second, third),
                history.assignments().stream().map(AssignmentView::assignmentId).toList());
        assertEquals(2, history.assignments().getFirst().rows().size());
        assertEquals(List.of(), service.historyOf("idle", periodsOfService, assignments).periodsOfService());
        assertEquals("user.not_found", assertThrows(FuhitoException.class,
                () -> service.historyOf("nope", periodsOfService, assignments)).errorCode());
    }

    @Test
    void keepsTheMembersByTheWorkLocationAndTheCostCenterThatApply() {
        // The company moves from Tokyo to Osaka in October. The sales division has its own cost center.
        String company = placedUnit("Company", null, "tokyo", "cc-hq");
        String sales = placedUnit("Sales", company, null, "cc-sales");
        String branch = placedUnit("Branch", sales, "nagoya", null);
        String team = placedUnit("Team", sales, null, null);
        orgUnits.changeDetails(company, new OrgUnitChange("2026-10-01", null, "ja", ja("Company"), null,
                "osaka", "cc-hq", null, null));
        String idlePeriodOfService = employ("idle", null, null, null);
        String atTop = assignAt(doctorPeriodOfService, company, null, null, false, 0);
        String inTeam = assignAt(doctorPeriodOfService, team, null, null, true, 1);
        String atHome = assignAt(nursePeriodOfService, team, "home", null, true, 2);
        String ownTokyo = assignAt(idlePeriodOfService, team, "tokyo", null, true, 3);
        String ownCostCenter = assignAt(clerkPeriodOfService, branch, null, "cc-hq", true, 0);

        // The value of the unit, of a unit above, or of the assignment itself.
        assertEquals(List.of(atTop, inTeam, ownTokyo), placed(company, "2026-04-01", "tokyo", null));
        assertEquals(List.of(ownCostCenter), placed(company, "2026-04-01", "nagoya", null));
        assertEquals(List.of(atHome), placed(company, "2026-04-01", "home", null));
        // The cost center of the assignment wins over the one of the branch.
        assertEquals(List.of(inTeam, atHome, ownTokyo), placed(company, "2026-04-01", null, "cc-sales"));
        assertEquals(List.of(atTop, ownCostCenter), placed(company, "2026-04-01", null, "cc-hq"));
        assertEquals(List.of(inTeam, ownTokyo), placed(company, "2026-04-01", "tokyo", "cc-sales"));
        // The values of the units are dated.
        assertEquals(List.of(ownTokyo), placed(company, "2026-10-01", "tokyo", null));
        assertEquals(List.of(atTop, inTeam), placed(company, "2026-10-01", "osaka", null));
        assertEquals(List.of(inTeam, ownTokyo), assignmentIds(service.members(team,
                places("2026-04-01", false, "tokyo", null, null, null))));

        // The filter applies before the page and the count.
        assertEquals(List.of(inTeam, atHome), assignmentIds(service.members(company,
                places("2026-04-01", true, null, "cc-sales", null, 2))));
        assertEquals(List.of(ownTokyo), assignmentIds(service.members(company,
                places("2026-04-01", true, null, "cc-sales", 2, 2))));
        assertEquals(3, service.countMembers(company, places("2026-04-01", true, null, "cc-sales", 2, 2)));
        assertEquals(1, service.countMembers(company, places("2026-04-01", true, "home", "cc-sales", null, null)));

        // In another hierarchy, the team is below a project. Its values still come from the default hierarchy.
        orgUnitStore.hierarchyCodes.put("matrix-id", "matrix");
        String project = placedUnit("Project", null, "osaka", null);
        String inProject = assignAt(clerkPeriodOfService, project, null, null, false, 0);
        orgUnits.move(team, project, "2026-04-01", "matrix");
        assertEquals(List.of(inTeam, ownTokyo), assignmentIds(service.members(project, new MemberQuery("2026-04-01",
                true, null, null, null, null, null, "matrix", null, null, "tokyo", null))));
        assertEquals(List.of(inProject), assignmentIds(service.members(project, new MemberQuery("2026-04-01", true,
                null, null, null, null, null, "matrix", null, null, "osaka", null))));

        FuhitoException unknown = assertThrows(FuhitoException.class, () -> service.members(company,
                places("2026-04-01", true, "nope", null, null, null)));
        assertEquals("ref_item.unknown", unknown.errorCode());
        assertEquals(Map.of("kind", "WORK_LOCATION", "code", "nope"), unknown.messageParams());
        // A code of another kind is unknown too.
        assertEquals(Map.of("kind", "COST_CENTER", "code", "tokyo"), assertThrows(FuhitoException.class,
                () -> service.countMembers(company,
                        places("2026-04-01", true, null, "tokyo", null, null))).messageParams());
    }

    @Test
    void eachMemberHasItsOwnValuesAndTheOnesThatApply() {
        String company = placedUnit("Company", null, "tokyo", "cc-hq");
        String sales = placedUnit("Sales", company, null, "cc-sales");
        assignAt(doctorPeriodOfService, company, null, null, true, 0);
        assignAt(nursePeriodOfService, sales, "home", null, true, 1);
        assignAt(clerkPeriodOfService, ward, null, null, true, 0);

        int reads = orgUnitStore.defaultsReads;
        List<Member> members = service.members(company, below("2026-04-01"));

        // One read of the units for the whole page.
        assertEquals(1, orgUnitStore.defaultsReads - reads);
        assertEquals(List.of(new LocationAndCost(null, null, "tokyo", "cc-hq"),
                new LocationAndCost("home", null, "home", "cc-sales")), members.stream().map(Member::places).toList());
        assertEquals(new LocationAndCost("home", null, "home", "cc-sales"),
                service.assignmentsOf("nurse", "2026-04-01", true).getFirst().places());
        // A unit with no values above it gives none.
        assertEquals(LocationAndCost.NONE, service.members(ward, on("2026-04-01")).getFirst().places());
    }

    private String placedUnit(String name, String parentId, String workLocation, String costCenter) {
        return orgUnits.create(new NewOrgUnit(null, "ja", ja(name), null, workLocation, costCenter,
                parentId, "2026-04-01", null, null, null, null)).unit().id();
    }

    private String assignAt(String periodOfServiceId, String orgUnitId, String workLocation, String costCenter,
            boolean primary, int displayOrder) {
        return assignments.add(new AssignmentValues(periodOfServiceId, orgUnitId, "2026-04-01", null, null, null,
                "regular", workLocation, costCenter, false, primary, null, null, displayOrder, null, null, null))
                .view().assignmentId();
    }

    private static MemberQuery places(String asOf, boolean includeDescendants, String workLocation, String costCenter,
            Integer first, Integer max) {
        return new MemberQuery(asOf, includeDescendants, null, null, null, first, max, null, null, null, workLocation,
                costCenter);
    }

    private List<String> placed(String orgUnitId, String asOf, String workLocation, String costCenter) {
        return assignmentIds(service.members(orgUnitId, places(asOf, true, workLocation, costCenter, null, null)));
    }

    private static List<String> assignmentIds(List<Member> members) {
        return members.stream().map(member -> member.assignment().assignmentId()).toList();
    }

    @Test
    void readsAMemberWhoseReferenceItemWasRemoved() {
        assign(doctorPeriodOfService, ward, "2026-04-01", "physician", null, true, 0);
        refItems.deleteById("OCCUPATION-physician");

        assertNull(service.members(ward, on("2026-04-01")).getFirst().occupation());
    }

    @Test
    void withNoDateEachAssignmentIsJudgedOnTheDateOfItsOwnUnit() {
        // 01:00 on July 1 in Tokyo. It is still June 30 in New York.
        Clock base = Clock.fixed(Instant.parse("2026-06-30T16:00:00Z"), ZoneId.of("UTC"));
        orgUnits.setTime(otherHospital, "America/New_York", null);
        String endsInJune = assign(doctorPeriodOfService, otherHospital, "2026-04-01", "physician", null, false, 0);
        assignments.end(endsInJune, "2026-07-01");
        String startsInJuly = assign(doctorPeriodOfService, hospital, "2026-07-01", "physician", null, true, 0);
        assign(nursePeriodOfService, otherHospital, "2026-07-01", "nurse", null, false, 0);
        MembershipService zoned = new MembershipService(assignmentStore, periodOfServiceStore, orgUnitStore, refItems,
                knownUsers::contains, new UnitDays(orgUnitStore, BusinessDay.realmRule("Asia/Tokyo", null), base));

        List<Member> today = zoned.assignmentsOf("doctor", null, true);

        // The one in New York holds until its June 30 ends. The one in Tokyo started on its July 1.
        assertEquals(List.of(startsInJuly, endsInJune),
                today.stream().map(m -> m.assignment().assignmentId()).toList());
        assertEquals(List.of("Hospital"), today.getFirst().orgUnitPath().stream().map(s -> s.version().names().primaryValue().name()).toList());
        assertEquals(List.of(startsInJuly),
                zoned.assignmentsOf("doctor", "2026-07-01", false).stream()
                        .map(m -> m.assignment().assignmentId()).toList());
        assertEquals(List.of("doctor"), userIds(zoned.members(otherHospital, on(null))));
        assertEquals(List.of("nurse"), userIds(zoned.members(otherHospital, on("2026-07-01"))));
        assertEquals(List.of("doctor"), userIds(zoned.members(hospital, on(null))));
    }

    @Test
    void withNoDateAnAssignmentHoldsInTheUnitThatIsFarthestBehindTheRealm() {
        // 00:30 on July 1 in the realm. It is still June 28 in the other hospital.
        Clock base = Clock.fixed(Instant.parse("2026-06-30T06:30:00Z"), ZoneId.of("UTC"));
        orgUnits.setTime(otherHospital, "-18:00", "23:59");
        String endsInJune = assign(doctorPeriodOfService, otherHospital, "2026-04-01", "physician", null, false, 0);
        assignments.end(endsInJune, "2026-06-29");
        String ended = assign(nursePeriodOfService, otherHospital, "2026-04-01", "nurse", null, false, 0);
        assignments.end(ended, "2026-06-28");
        MembershipService zoned = new MembershipService(assignmentStore, periodOfServiceStore, orgUnitStore, refItems,
                knownUsers::contains, new UnitDays(orgUnitStore, BusinessDay.realmRule("+18:00", null), base));

        assertEquals(List.of(endsInJune), zoned.assignmentsOf("doctor", null, false).stream()
                .map(m -> m.assignment().assignmentId()).toList());
        assertEquals(List.of(), zoned.assignmentsOf("nurse", null, false));
    }
}
