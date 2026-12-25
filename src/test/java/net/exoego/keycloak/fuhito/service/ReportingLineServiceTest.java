package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ReportingLine.LineKind;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.assignmentId;
import static net.exoego.keycloak.fuhito.service.TestIds.hierarchyId;
import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A hospital with a director, a nursing department with a head nurse, and a ward with two nurses and no head.
 */
class ReportingLineServiceTest {

    private static final PersonId DIRECTOR = personId("director");
    private static final PersonId PROJECT_LEAD = personId("project-lead");
    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T03:00:00Z"), ZoneId.of("Asia/Tokyo"));

    private final MemoryReportingLineStore store = new MemoryReportingLineStore();
    private final MemoryAssignmentStore assignmentStore = new MemoryAssignmentStore();
    private final MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
    private final MemoryOrgUnitStore orgUnitStore = new MemoryOrgUnitStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final Set<String> users = Set.of("director", "head-nurse", "nurse-a", "nurse-b", "project-lead", "idle");
    private final MemoryPersonStore people = MemoryPersonStore.linkedTo(users);
    private final EmploymentService periodsOfService =
            new EmploymentService(
                    new EmploymentStores(periodOfServiceStore, externalIds, assignmentStore, refItems, people, store,
                            new MemoryUnitRoleStore()),
                    new AnyEmployer());
    private final AssignmentService assignments =
            new AssignmentService(
                    new AssignmentStores(assignmentStore, externalIds, periodOfServiceStore, orgUnitStore, refItems,
                            store));
    private final OrgUnitService orgUnits = new OrgUnitService(
            new OrgUnitStores(orgUnitStore, externalIds, assignmentStore, refItems), CLOCK);
    private final ReportingLineService service = new ReportingLineService(store, new ReportingLineService.Sources(
            assignmentStore, periodOfServiceStore, orgUnitStore, refItems, id -> users.contains(id.value()), people),
            CLOCK, OrgUnitAccess.ANY);

    private OrgUnitId hospital;
    private OrgUnitId nursing;
    private OrgUnitId ward;
    private AssignmentId nurseA;
    private AssignmentId nurseB;
    private PeriodOfServiceId nurseAPeriodOfService;

    @BeforeEach
    void createTheHospital() {
        store.assignments = assignmentStore;
        store.periodsOfService = periodOfServiceStore;
        store.orgUnits = orgUnitStore;
        store.refItems = refItems;
        hospital = createUnit("Hospital", null);
        nursing = createUnit("Nursing", hospital);
        ward = createUnit("Ward", nursing);
        assignToUnit(employUser("director"), hospital, true);
        assignToUnit(employUser("head-nurse"), nursing, true);
        nurseAPeriodOfService = employUser("nurse-a");
        nurseA = assignToUnit(nurseAPeriodOfService, ward, false);
        nurseB = assignToUnit(employUser("nurse-b"), ward, false);
        employUser("project-lead");
    }

    private OrgUnitId createUnit(String name, OrgUnitId parentId) {
        return orgUnits.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames(name))
                .withParentId(parentId)).unit().id();
    }

    private PeriodOfServiceId employUser(String userId) {
        return periodsOfService.startPeriodOfService(NewPeriodOfService
                .startingOn(personId(userId), LocalDate.parse("2026-04-01"))).periodOfService().id();
    }

    private AssignmentId assignToUnit(PeriodOfServiceId periodOfServiceId, OrgUnitId orgUnitId, boolean head) {
        return assignments.addAssignment(AssignmentValues.startingOn(LocalDate.parse("2026-04-01"))
                .withPeriodOfServiceId(periodOfServiceId).withOrgUnitId(orgUnitId)
                .withHead(head)).view().assignmentId();
    }

    private static List<String> summaryOf(List<Reporting> list) {
        return list.stream()
                .map(r -> r.userId() + " " + r.kind() + (r.derived() ? " derived" : " stored"))
                .sorted()
                .toList();
    }

    private FuhitoException addFailure(AssignmentId assignmentId, String manager, LineKind kind, LocalDate from,
            LocalDate to) {
        return assertThrows(FuhitoException.class,
                () -> service.addReportingLine(assignmentId, personId(manager), kind, from, to));
    }

    @Test
    void theHeadOfTheNearestUnitAboveIsTheManager() {
        assertEquals(List.of("head-nurse SOLID derived"), summaryOf(service.managersOf(userId("nurse-a"), null)));
        assertEquals(List.of("director SOLID derived"), summaryOf(service.managersOf(userId("head-nurse"), null)));
        assertEquals(List.of(), summaryOf(service.managersOf(userId("director"), null)));
        assertEquals(List.of(), summaryOf(service.managersOf(userId("idle"), null)));
        Reporting derived = service.managersOf(userId("nurse-a"), null).getFirst();
        assertNull(derived.lineId());
        assertEquals(nurseA, derived.assignmentId());
        assertEquals(ward, derived.orgUnitId());
    }

    @Test
    void theReportsFollowTheSameRule() {
        assertEquals(List.of("nurse-a SOLID derived", "nurse-b SOLID derived"),
                summaryOf(service.reportsOf(userId("head-nurse"), null, Page.ofRequest(null, null))));
        assertEquals(List.of("head-nurse SOLID derived"),
                summaryOf(service.reportsOf(userId("director"), null, Page.ofRequest(null, null))));
        assertEquals(List.of(), summaryOf(service.reportsOf(userId("nurse-a"), null, Page.ofRequest(null, null))));
        // The same lists are read by person.
        assertEquals(service.managersOf(userId("nurse-a"), null), service.managersOfPerson(personId("nurse-a"), null));
        assertEquals(service.reportsOf(userId("head-nurse"), null, Page.ofRequest(null, null)),
                service.reportsOfPerson(personId("head-nurse"), null, Page.ofRequest(null, null)));
        assertEquals(List.of(), summaryOf(service.reportsOf(userId("idle"), null, Page.ofRequest(null, null))));
    }

    @Test
    void aStoredSolidLineReplacesTheDerivedManagerFromItsDate() {
        ReportingLine line = service.addReportingLine(nurseA, DIRECTOR, LineKind.SOLID, LocalDate.parse("2026-10-01"),
                null);

        assertEquals(36, line.id().value().length());
        assertEquals(ReportingLine.LineKind.SOLID, line.kind());
        assertEquals(ValidPeriod.startingAt(LocalDate.of(2026, 10, 1)), line.period());
        assertEquals(line, service.getReportingLine(line.id()));
        assertEquals(List.of("head-nurse SOLID derived"), summaryOf(service.managersOf(userId("nurse-a"),
                LocalDate.parse("2026-09-30"))));
        assertEquals(List.of("director SOLID stored"), summaryOf(service.managersOf(userId("nurse-a"),
                LocalDate.parse("2026-10-01"))));
        assertEquals(List.of("nurse-b SOLID derived"),
                summaryOf(service.reportsOf(userId("head-nurse"), LocalDate.parse("2026-10-01"),
                        Page.ofRequest(null, null))));
        assertEquals(List.of("head-nurse SOLID derived", "nurse-a SOLID stored"),
                summaryOf(service.reportsOf(userId("director"), LocalDate.parse("2026-10-01"),
                        Page.ofRequest(null, null))));
        assertEquals(line.id(),
                service.managersOf(userId("nurse-a"), LocalDate.parse("2026-10-01")).getFirst().lineId());
    }

    @Test
    void aDottedLineAddsAManagerAndKeepsTheDerivedOne() {
        service.addReportingLine(nurseA, PROJECT_LEAD, LineKind.DOTTED, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-04-01"));
        service.addReportingLine(nurseA, DIRECTOR, LineKind.DOTTED, LocalDate.parse("2026-04-01"), null);

        assertEquals(List.of("director DOTTED stored", "head-nurse SOLID derived", "project-lead DOTTED stored"),
                summaryOf(service.managersOf(userId("nurse-a"), null)));
        assertEquals(List.of("director DOTTED stored", "head-nurse SOLID derived"),
                summaryOf(service.managersOf(userId("nurse-a"), LocalDate.parse("2027-04-01"))));
        assertEquals(List.of("nurse-a DOTTED stored"),
                summaryOf(service.reportsOf(userId("project-lead"), null, Page.ofRequest(null, null))));
        assertEquals(List.of("nurse-a SOLID derived", "nurse-b SOLID derived"),
                summaryOf(service.reportsOf(userId("head-nurse"), null, Page.ofRequest(null, null))));
    }

    @Test
    void aUnitWithItsOwnHeadReportsThroughThatHead() {
        PeriodOfServiceId chargePeriodOfService = employUser("idle");
        assignToUnit(chargePeriodOfService, ward, true);

        assertEquals(List.of("idle SOLID derived"), summaryOf(service.managersOf(userId("nurse-a"), null)));
        assertEquals(List.of("head-nurse SOLID derived"), summaryOf(service.managersOf(userId("idle"), null)));
        assertEquals(List.of("idle SOLID derived"),
                summaryOf(service.reportsOf(userId("head-nurse"), null, Page.ofRequest(null, null))));
        assertEquals(List.of("nurse-a SOLID derived", "nurse-b SOLID derived"),
                summaryOf(service.reportsOf(userId("idle"), null, Page.ofRequest(null, null))));
    }

    @Test
    void twoHeadsOfOneUnitAreNotEachOthersManagers() {
        assignToUnit(employUser("idle"), nursing, true);

        assertEquals(List.of("director SOLID derived"), summaryOf(service.managersOf(userId("idle"), null)));
        assertEquals(List.of("head-nurse SOLID derived", "idle SOLID derived"),
                summaryOf(service.managersOf(userId("nurse-a"), null)));
        assertEquals(List.of("nurse-a SOLID derived", "nurse-b SOLID derived"),
                summaryOf(service.reportsOf(userId("idle"), null, Page.ofRequest(null, null))));
        assertEquals(List.of("head-nurse SOLID derived", "idle SOLID derived"),
                summaryOf(service.reportsOf(userId("director"), null, Page.ofRequest(null, null))));
    }

    @Test
    void anActingHeadLeadsWhileItHoldsAndAHeadOnLeaveIsNoManager() {
        refItems.insertItem(MarkedItems.actingHeadKind(itemId("acting"), "acting", "Acting"));
        PeriodOfServiceId headNurse = periodOfServiceStore.findByPerson(personId("head-nurse")).getFirst().id();
        AssignmentId acting = assignments.addAssignment(AssignmentValues.startingOn(LocalDate.parse("2026-04-01"))
                .withPeriodOfServiceId(employUser("idle")).withOrgUnitId(nursing)
                .withKind(TestCodes.assignmentKindCode("acting")).withHead(true)).view().assignmentId();

        // The acting head leads also while the head nurse is active, for example on a sick leave that is not a
        // status of the period of service.
        assertEquals(List.of("idle SOLID derived"), summaryOf(service.managersOf(userId("nurse-a"), null)));
        assertEquals(List.of("director SOLID derived"), summaryOf(service.managersOf(userId("head-nurse"), null)));
        assertEquals(List.of(), summaryOf(service.reportsOf(userId("head-nurse"), null, Page.ofRequest(null, null))));

        periodsOfService.changeTerms(headNurse,
                TermsChange.startingOn(LocalDate.parse("2026-06-01")).withStatus(EmploymentStatus.ON_LEAVE));
        assertEquals(List.of("idle SOLID derived"), summaryOf(service.managersOf(userId("nurse-a"), null)));
        assertEquals(List.of("director SOLID derived"), summaryOf(service.managersOf(userId("idle"), null)));
        assertEquals(List.of("director SOLID derived"), summaryOf(service.managersOf(userId("head-nurse"), null)));
        assertEquals(List.of(), summaryOf(service.reportsOf(userId("head-nurse"), null, Page.ofRequest(null, null))));
        assertEquals(List.of("nurse-a SOLID derived", "nurse-b SOLID derived"),
                summaryOf(service.reportsOf(userId("idle"), null, Page.ofRequest(null, null))));
        assertEquals(List.of("head-nurse SOLID derived", "idle SOLID derived"),
                summaryOf(service.reportsOf(userId("director"), null, Page.ofRequest(null, null))));

        // With nobody there, the members go to the director.
        assignments.endAssignment(acting, LocalDate.parse("2026-06-10"));
        assertEquals(List.of("director SOLID derived"), summaryOf(service.managersOf(userId("nurse-a"), null)));
        assertEquals(List.of("head-nurse SOLID derived", "nurse-a SOLID derived", "nurse-b SOLID derived"),
                summaryOf(service.reportsOf(userId("director"), null, Page.ofRequest(null, null))));
    }

    @Test
    void aLateralUnitGivesNoManager() {
        refItems.insertItem(MarkedItems.lateralType(itemId("committee"), "committee", "Committee"));
        orgUnitStore.refItems = refItems;
        OrgUnitId committee = orgUnits.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Safety"))
                .withUnitType(TestCodes.unitTypeCode("committee")).withParentId(hospital)).unit().id();
        assignToUnit(employUser("idle"), committee, true);
        assignToUnit(nurseAPeriodOfService, committee, false);

        assertEquals(List.of("head-nurse SOLID derived"), summaryOf(service.managersOf(userId("nurse-a"), null)));
        assertEquals(List.of(), summaryOf(service.managersOf(userId("idle"), null)));
        assertEquals(List.of(), summaryOf(service.reportsOf(userId("idle"), null, Page.ofRequest(null, null))));
        assertEquals(List.of("head-nurse SOLID derived"),
                summaryOf(service.reportsOf(userId("director"), null, Page.ofRequest(null, null))));
    }

    @Test
    void theHeadOfARollupUnitIsTheManagerOfItsMembersAndHasNoManagerAbove() {
        refItems.insertItem(MarkedItems.rollupType(itemId("region"), "region", "Region"));
        orgUnitStore.refItems = refItems;
        orgUnitStore.hierarchyCodes.put(hierarchyId("region-id"), TestIds.hierarchyCode("region"));
        OrgUnitId kanto = orgUnits.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Kanto"))
                .withUnitType(TestCodes.unitTypeCode("region"))).unit().id();
        // Managers come from the default hierarchy, so the hospital below it in another hierarchy changes nothing.
        orgUnits.moveOrgUnit(hospital, kanto, LocalDate.parse("2026-04-01"), TestIds.hierarchyCode("region"));
        assignToUnit(employUser("idle"), kanto, true);
        assignToUnit(nurseAPeriodOfService, kanto, false);

        assertEquals(List.of("head-nurse SOLID derived", "idle SOLID derived"),
                summaryOf(service.managersOf(userId("nurse-a"), null)));
        assertEquals(List.of(), summaryOf(service.managersOf(userId("idle"), null)));
        assertEquals(List.of(), summaryOf(service.managersOf(userId("director"), null)));
        assertEquals(List.of("nurse-a SOLID derived"),
                summaryOf(service.reportsOf(userId("idle"), null, Page.ofRequest(null, null))));
        assertEquals(1, service.countReportsOf(userId("idle"), null));
        assertEquals(List.of("head-nurse SOLID derived"),
                summaryOf(service.reportsOf(userId("director"), null, Page.ofRequest(null, null))));
    }

    @Test
    void anAssignmentHasOneSolidLineAtATime() {
        ReportingLine first = service.addReportingLine(nurseA, DIRECTOR, LineKind.SOLID, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-04-01"));

        FuhitoException e = addFailure(nurseA, "project-lead", LineKind.SOLID, LocalDate.parse("2026-10-01"), null);

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("reporting_line.solid_exists", e.errorCode());
        assertEquals(Map.of("assignmentId", nurseA.value(), "lineId", first.id().value()), e.messageParams());
        service.addReportingLine(nurseA, PROJECT_LEAD, LineKind.SOLID, LocalDate.parse("2027-04-01"), null);
        service.addReportingLine(nurseB, PROJECT_LEAD, LineKind.SOLID, LocalDate.parse("2026-10-01"), null);
        assertEquals(3, store.lines.size());
    }

    @Test
    void rejectsBadLines() {
        assertEquals("invalid.required", addFailure(null, "director", LineKind.SOLID, LocalDate.parse("2026-04-01"),
                null).errorCode());
        assertEquals("invalid.required", addFailure(nurseA, null, LineKind.SOLID, LocalDate.parse("2026-04-01"),
                null).errorCode());
        assertEquals("invalid.required", addFailure(nurseA, "director", LineKind.SOLID, null, null).errorCode());
        assertEquals("invalid.required", addFailure(nurseA, "director", null, LocalDate.parse("2026-04-01"),
                null).errorCode());
        assertEquals("invalid.period", addFailure(nurseA, "director", LineKind.SOLID, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2026-04-01")).errorCode());
        assertEquals("reporting_line.assignment_unknown",
                addFailure(assignmentId("nope"), "director", LineKind.SOLID, LocalDate.parse("2026-04-01"),
                null).errorCode());
        FuhitoException early = addFailure(nurseA, "director", LineKind.SOLID, LocalDate.parse("2026-03-31"), null);
        assertEquals(FuhitoException.Reason.CONFLICT, early.failureReason());
        assertEquals("reporting_line.outside_assignment", early.errorCode());
        assertEquals("reporting_line.manager_unknown",
                addFailure(nurseA, "nobody", LineKind.SOLID, LocalDate.parse("2026-04-01"), null).errorCode());
        assertEquals("reporting_line.self", addFailure(nurseA, "nurse-a", LineKind.SOLID, LocalDate.parse("2026-04-01"),
                null).errorCode());
        assertTrue(store.lines.isEmpty());
        assertEquals("user.not_found",
                assertThrows(FuhitoException.class, () -> service.managersOf(userId("nobody"), null)).errorCode());
        assertEquals("user.not_found",
                assertThrows(FuhitoException.class,
                        () -> service.reportsOf(userId("nobody"), null, Page.ofRequest(null, null))).errorCode());
    }

    @Test
    void endsAndDeletesALine() {
        ReportingLine line = service.addReportingLine(nurseA, DIRECTOR, LineKind.SOLID, LocalDate.parse("2026-10-01"),
                null);

        assertEquals(LocalDate.of(2027, 4, 1), service.endReportingLine(line.id(),
                LocalDate.parse("2027-04-01")).period().to());
        assertEquals(LocalDate.of(2027, 1, 1), service.endReportingLine(line.id(),
                LocalDate.parse("2027-01-01")).period().to());
        assertEquals("invalid.period", assertThrows(FuhitoException.class,
                () -> service.endReportingLine(line.id(), LocalDate.parse("2026-10-01"))).errorCode());
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.endReportingLine(line.id(), null)).errorCode());

        service.deleteReportingLine(line.id());
        FuhitoException e = assertThrows(FuhitoException.class, () -> service.getReportingLine(line.id()));
        assertEquals(FuhitoException.Reason.NOT_FOUND, e.failureReason());
        assertEquals("reporting_line.not_found", e.errorCode());
        assertEquals("reporting_line.not_found",
                assertThrows(FuhitoException.class, () -> service.deleteReportingLine(line.id())).errorCode());
        assertEquals("reporting_line.not_found",
                assertThrows(FuhitoException.class, () -> service.endReportingLine(line.id(),
                LocalDate.parse("2027-01-01")))
                        .errorCode());
    }

    @Test
    void anEndMovesLaterAndGoesAwayUnderTheRulesOfANewLine() {
        assignments.endAssignment(nurseA, LocalDate.parse("2028-04-01"));
        ReportingLine first = service.addReportingLine(nurseA, DIRECTOR, LineKind.SOLID, LocalDate.parse("2026-10-01"),
                LocalDate.parse("2027-01-01"));

        assertEquals(LocalDate.of(2027, 4, 1), service.endReportingLine(first.id(),
                LocalDate.parse("2027-04-01")).period().to());
        assertEquals("reporting_line.outside_assignment", assertThrows(FuhitoException.class,
                () -> service.endReportingLine(first.id(), LocalDate.parse("2028-04-02"))).errorCode());
        // With no end of its own, the line lasts as long as its assignment.
        assertEquals(LocalDate.of(2028, 4, 1), service.removeEnd(first.id()).period().to());

        service.endReportingLine(first.id(), LocalDate.parse("2027-04-01"));
        ReportingLine next = service.addReportingLine(nurseA, PROJECT_LEAD, LineKind.SOLID,
                LocalDate.parse("2027-07-01"), null);
        FuhitoException shared = assertThrows(FuhitoException.class,
                () -> service.endReportingLine(first.id(), LocalDate.parse("2027-07-02")));
        assertEquals("reporting_line.solid_exists", shared.errorCode());
        assertEquals(next.id().value(), shared.messageParams().get("lineId"));
        assertEquals("reporting_line.solid_exists", assertThrows(FuhitoException.class,
                () -> service.removeEnd(first.id())).errorCode());
        assertEquals(LocalDate.of(2027, 7, 1), service.endReportingLine(first.id(),
                LocalDate.parse("2027-07-01")).period().to());
        // A dotted line can share its dates with a solid line.
        ReportingLine dotted = service.addReportingLine(nurseA, PROJECT_LEAD, LineKind.DOTTED,
                LocalDate.parse("2026-10-01"), LocalDate.parse("2027-01-01"));
        assertEquals(LocalDate.of(2028, 4, 1), service.removeEnd(dotted.id()).period().to());
        assertEquals("reporting_line.not_found", assertThrows(FuhitoException.class,
                () -> service.removeEnd(TestIds.lineId("nope"))).errorCode());
    }

    @Test
    void aLineInsideAFixedAssignmentEndsWithIt() {
        assignments.endAssignment(nurseA, LocalDate.parse("2027-04-01"));

        ReportingLine line = service.addReportingLine(nurseA, DIRECTOR, LineKind.SOLID, LocalDate.parse("2026-10-01"),
                null);

        assertEquals(LocalDate.of(2027, 4, 1), line.period().to());
        assertEquals("reporting_line.outside_assignment",
                addFailure(nurseA, "project-lead", LineKind.DOTTED, LocalDate.parse("2026-10-01"),
                LocalDate.parse("2027-04-02")).errorCode());
    }

    @Test
    void endingAnAssignmentOrAPeriodOfServiceEndsItsLines() {
        ReportingLine open = service.addReportingLine(nurseA, DIRECTOR, LineKind.SOLID, LocalDate.parse("2026-10-01"),
                null);
        ReportingLine future = service.addReportingLine(nurseA, PROJECT_LEAD, LineKind.DOTTED,
                LocalDate.parse("2028-04-01"), null);
        ReportingLine past = service.addReportingLine(nurseA, PROJECT_LEAD, LineKind.DOTTED,
                LocalDate.parse("2026-04-01"), LocalDate.parse("2026-10-01"));
        ReportingLine other = service.addReportingLine(nurseB, DIRECTOR, LineKind.SOLID, LocalDate.parse("2026-10-01"),
                null);

        assignments.endAssignment(nurseA, LocalDate.parse("2028-01-01"));
        assertEquals(LocalDate.of(2028, 1, 1), service.getReportingLine(open.id()).period().to());
        assertEquals("reporting_line.not_found",
                assertThrows(FuhitoException.class, () -> service.getReportingLine(future.id())).errorCode());

        periodsOfService.endPeriodOfService(nurseAPeriodOfService, LocalDate.parse("2027-04-01"), null);
        assertEquals(LocalDate.of(2027, 4, 1), service.getReportingLine(open.id()).period().to());
        assertEquals(LocalDate.of(2026, 10, 1), service.getReportingLine(past.id()).period().to());
        assertNull(service.getReportingLine(other.id()).period().to());
        assertEquals(List.of(), summaryOf(service.managersOf(userId("nurse-a"), LocalDate.parse("2027-04-01"))));
    }

    @Test
    void aDottedLineDoesNotBlockASolidOneForTheSamePeriod() {
        service.addReportingLine(nurseA, PROJECT_LEAD, LineKind.DOTTED, LocalDate.parse("2026-04-01"), null);

        ReportingLine solid = service.addReportingLine(nurseA, DIRECTOR, LineKind.SOLID, LocalDate.parse("2026-04-01"),
                null);

        assertEquals(ReportingLine.LineKind.SOLID, solid.kind());
        assertEquals(2, store.lines.size());
    }
}
