package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.UnitNames.ja;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A hospital with a director, a nursing department with a head nurse, and a ward with two nurses and no head.
 */
class ReportingLineServiceTest {

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T03:00:00Z"), ZoneId.of("Asia/Tokyo"));

    private final MemoryReportingLineStore store = new MemoryReportingLineStore();
    private final MemoryAssignmentStore assignmentStore = new MemoryAssignmentStore();
    private final MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
    private final MemoryOrgUnitStore orgUnitStore = new MemoryOrgUnitStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final Set<String> users = Set.of("director", "head-nurse", "nurse-a", "nurse-b", "project-lead", "idle");
    private final MemoryPersonStore people = MemoryPersonStore.linked(users);
    private final EmploymentService periodsOfService =
            new EmploymentService(periodOfServiceStore, externalIds, assignmentStore, refItems, people, store,
            new MemoryUnitRoleStore(), new AnyEmployer());
    private final AssignmentService assignments =
            new AssignmentService(assignmentStore, externalIds, periodOfServiceStore, orgUnitStore, refItems, store);
    private final OrgUnitService orgUnits = new OrgUnitService(orgUnitStore, externalIds, assignmentStore, refItems, CLOCK);
    private final ReportingLineService service = new ReportingLineService(store, new ReportingLineService.Sources(
            assignmentStore, periodOfServiceStore, orgUnitStore, refItems, users::contains, people), CLOCK);

    private String hospital;
    private String nursing;
    private String ward;
    private String nurseA;
    private String nurseB;
    private String nurseAPeriodOfService;

    @BeforeEach
    void createTheHospital() {
        store.assignments = assignmentStore;
        store.periodsOfService = periodOfServiceStore;
        store.orgUnits = orgUnitStore;
        store.refItems = refItems;
        hospital = unit("Hospital", null);
        nursing = unit("Nursing", hospital);
        ward = unit("Ward", nursing);
        assign(employ("director"), hospital, true);
        assign(employ("head-nurse"), nursing, true);
        nurseAPeriodOfService = employ("nurse-a");
        nurseA = assign(nurseAPeriodOfService, ward, false);
        nurseB = assign(employ("nurse-b"), ward, false);
        employ("project-lead");
    }

    private String unit(String name, String parentId) {
        return orgUnits.create(new NewOrgUnit(null, "ja", ja(name), null, parentId, "2026-04-01", null,
                null, null, null)).unit().id();
    }

    private String employ(String userId) {
        return periodsOfService.start(new NewPeriodOfService(userId, "2026-04-01", null, null, null, null, null, null,
                null, null, null)).periodOfService().id();
    }

    private String assign(String periodOfServiceId, String orgUnitId, boolean head) {
        return assignments.add(new AssignmentValues(periodOfServiceId, orgUnitId, "2026-04-01", null, null, null, null,
                head, null, null, null, null, null, null, null)).view().assignmentId();
    }

    private static List<String> summary(List<Reporting> list) {
        return list.stream()
                .map(r -> r.userId() + " " + r.kind() + (r.derived() ? " derived" : " stored"))
                .sorted()
                .toList();
    }

    private FuhitoException addFailure(String assignmentId, String manager, String kind, String from, String to) {
        return assertThrows(FuhitoException.class, () -> service.add(assignmentId, manager, kind, from, to));
    }

    @Test
    void theHeadOfTheNearestUnitAboveIsTheManager() {
        assertEquals(List.of("head-nurse SOLID derived"), summary(service.managersOf("nurse-a", null)));
        assertEquals(List.of("director SOLID derived"), summary(service.managersOf("head-nurse", null)));
        assertEquals(List.of(), summary(service.managersOf("director", null)));
        assertEquals(List.of(), summary(service.managersOf("idle", null)));
        Reporting derived = service.managersOf("nurse-a", null).getFirst();
        assertNull(derived.lineId());
        assertEquals(nurseA, derived.assignmentId());
        assertEquals(ward, derived.orgUnitId());
    }

    @Test
    void theReportsFollowTheSameRule() {
        assertEquals(List.of("nurse-a SOLID derived", "nurse-b SOLID derived"),
                summary(service.reportsOf("head-nurse", null, Page.of(null, null))));
        assertEquals(List.of("head-nurse SOLID derived"), summary(service.reportsOf("director", null, Page.of(null, null))));
        assertEquals(List.of(), summary(service.reportsOf("nurse-a", null, Page.of(null, null))));
        // The same lists are read by person.
        assertEquals(service.managersOf("nurse-a", null), service.managersOfPerson("nurse-a", null));
        assertEquals(service.reportsOf("head-nurse", null, Page.of(null, null)), service.reportsOfPerson("head-nurse", null, Page.of(null, null)));
        assertEquals(List.of(), summary(service.reportsOf("idle", null, Page.of(null, null))));
    }

    @Test
    void aStoredSolidLineReplacesTheDerivedManagerFromItsDate() {
        ReportingLine line = service.add(nurseA, "director", null, "2026-10-01", null);

        assertEquals(36, line.id().length());
        assertEquals(ReportingLine.Kind.SOLID, line.kind());
        assertEquals(ValidPeriod.startingAt(LocalDate.of(2026, 10, 1)), line.period());
        assertEquals(line, service.get(line.id()));
        assertEquals(List.of("head-nurse SOLID derived"), summary(service.managersOf("nurse-a", "2026-09-30")));
        assertEquals(List.of("director SOLID stored"), summary(service.managersOf("nurse-a", "2026-10-01")));
        assertEquals(List.of("nurse-b SOLID derived"), summary(service.reportsOf("head-nurse", "2026-10-01", Page.of(null, null))));
        assertEquals(List.of("head-nurse SOLID derived", "nurse-a SOLID stored"),
                summary(service.reportsOf("director", "2026-10-01", Page.of(null, null))));
        assertEquals(line.id(), service.managersOf("nurse-a", "2026-10-01").getFirst().lineId());
    }

    @Test
    void aDottedLineAddsAManagerAndKeepsTheDerivedOne() {
        service.add(nurseA, "project-lead", "DOTTED", "2026-04-01", "2027-04-01");
        service.add(nurseA, "director", "DOTTED", "2026-04-01", null);

        assertEquals(List.of("director DOTTED stored", "head-nurse SOLID derived", "project-lead DOTTED stored"),
                summary(service.managersOf("nurse-a", null)));
        assertEquals(List.of("director DOTTED stored", "head-nurse SOLID derived"),
                summary(service.managersOf("nurse-a", "2027-04-01")));
        assertEquals(List.of("nurse-a DOTTED stored"), summary(service.reportsOf("project-lead", null, Page.of(null, null))));
        assertEquals(List.of("nurse-a SOLID derived", "nurse-b SOLID derived"),
                summary(service.reportsOf("head-nurse", null, Page.of(null, null))));
    }

    @Test
    void aUnitWithItsOwnHeadReportsThroughThatHead() {
        String chargePeriodOfService = employ("idle");
        assign(chargePeriodOfService, ward, true);

        assertEquals(List.of("idle SOLID derived"), summary(service.managersOf("nurse-a", null)));
        assertEquals(List.of("head-nurse SOLID derived"), summary(service.managersOf("idle", null)));
        assertEquals(List.of("idle SOLID derived"), summary(service.reportsOf("head-nurse", null, Page.of(null, null))));
        assertEquals(List.of("nurse-a SOLID derived", "nurse-b SOLID derived"),
                summary(service.reportsOf("idle", null, Page.of(null, null))));
    }

    @Test
    void twoHeadsOfOneUnitAreNotEachOthersManagers() {
        assign(employ("idle"), nursing, true);

        assertEquals(List.of("director SOLID derived"), summary(service.managersOf("idle", null)));
        assertEquals(List.of("head-nurse SOLID derived", "idle SOLID derived"),
                summary(service.managersOf("nurse-a", null)));
        assertEquals(List.of("nurse-a SOLID derived", "nurse-b SOLID derived"),
                summary(service.reportsOf("idle", null, Page.of(null, null))));
        assertEquals(List.of("head-nurse SOLID derived", "idle SOLID derived"),
                summary(service.reportsOf("director", null, Page.of(null, null))));
    }

    @Test
    void anActingHeadLeadsWhileItHoldsAndAHeadOnLeaveIsNoManager() {
        refItems.insert(new RefItem("acting", RefKind.ASSIGNMENT_KIND, "acting", ItemNames.of("Acting"), 0, Map.of(),
                true, false, true));
        String headNurse = periodOfServiceStore.findByPerson("head-nurse").getFirst().id();
        String acting = assignments.add(new AssignmentValues(employ("idle"), nursing, "2026-04-01", null, null,
                null, "acting", true, null, null, null, null, null, null, null)).view().assignmentId();

        // The acting head leads also while the head nurse is active, for example on a sick leave that is not a
        // status of the period of service.
        assertEquals(List.of("idle SOLID derived"), summary(service.managersOf("nurse-a", null)));
        assertEquals(List.of("director SOLID derived"), summary(service.managersOf("head-nurse", null)));
        assertEquals(List.of(), summary(service.reportsOf("head-nurse", null, Page.of(null, null))));

        periodsOfService.changeTerms(headNurse, new TermsChange("2026-06-01", null, null, "ON_LEAVE", null, null));
        assertEquals(List.of("idle SOLID derived"), summary(service.managersOf("nurse-a", null)));
        assertEquals(List.of("director SOLID derived"), summary(service.managersOf("idle", null)));
        assertEquals(List.of("director SOLID derived"), summary(service.managersOf("head-nurse", null)));
        assertEquals(List.of(), summary(service.reportsOf("head-nurse", null, Page.of(null, null))));
        assertEquals(List.of("nurse-a SOLID derived", "nurse-b SOLID derived"),
                summary(service.reportsOf("idle", null, Page.of(null, null))));
        assertEquals(List.of("head-nurse SOLID derived", "idle SOLID derived"),
                summary(service.reportsOf("director", null, Page.of(null, null))));

        // With nobody there, the members go to the director.
        assignments.end(acting, "2026-06-10");
        assertEquals(List.of("director SOLID derived"), summary(service.managersOf("nurse-a", null)));
        assertEquals(List.of("head-nurse SOLID derived", "nurse-a SOLID derived", "nurse-b SOLID derived"),
                summary(service.reportsOf("director", null, Page.of(null, null))));
    }

    @Test
    void aLateralUnitGivesNoManager() {
        refItems.insert(new RefItem("committee", RefKind.UNIT_TYPE, "committee", ItemNames.of("Committee"), 0, Map.of(),
                true, false, false, true));
        orgUnitStore.refItems = refItems;
        String committee = orgUnits.create(new NewOrgUnit(null, "ja", ja("Safety"), "committee",
                hospital, "2026-04-01", null, null, null, null)).unit().id();
        assign(employ("idle"), committee, true);
        assign(nurseAPeriodOfService, committee, false);

        assertEquals(List.of("head-nurse SOLID derived"), summary(service.managersOf("nurse-a", null)));
        assertEquals(List.of(), summary(service.managersOf("idle", null)));
        assertEquals(List.of(), summary(service.reportsOf("idle", null, Page.of(null, null))));
        assertEquals(List.of("head-nurse SOLID derived"),
                summary(service.reportsOf("director", null, Page.of(null, null))));
    }

    @Test
    void theHeadOfARollupUnitIsTheManagerOfItsMembersAndHasNoManagerAbove() {
        refItems.insert(new RefItem("region", RefKind.UNIT_TYPE, "region", ItemNames.of("Region"), 0, Map.of(),
                true, false, false, false, true));
        orgUnitStore.refItems = refItems;
        orgUnitStore.hierarchyCodes.put("region-id", "region");
        String kanto = orgUnits.create(new NewOrgUnit(null, "ja", ja("Kanto"), "region", null, "2026-04-01", null,
                null, null, null)).unit().id();
        // Managers come from the default hierarchy, so the hospital below it in another hierarchy changes nothing.
        orgUnits.move(hospital, kanto, "2026-04-01", "region");
        assign(employ("idle"), kanto, true);
        assign(nurseAPeriodOfService, kanto, false);

        assertEquals(List.of("head-nurse SOLID derived", "idle SOLID derived"),
                summary(service.managersOf("nurse-a", null)));
        assertEquals(List.of(), summary(service.managersOf("idle", null)));
        assertEquals(List.of(), summary(service.managersOf("director", null)));
        assertEquals(List.of("nurse-a SOLID derived"),
                summary(service.reportsOf("idle", null, Page.of(null, null))));
        assertEquals(1, service.countReportsOf("idle", null));
        assertEquals(List.of("head-nurse SOLID derived"),
                summary(service.reportsOf("director", null, Page.of(null, null))));
    }

    @Test
    void anAssignmentHasOneSolidLineAtATime() {
        ReportingLine first = service.add(nurseA, "director", "SOLID", "2026-04-01", "2027-04-01");

        FuhitoException e = addFailure(nurseA, "project-lead", "SOLID", "2026-10-01", null);

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("reporting_line.solid_exists", e.errorCode());
        assertEquals(Map.of("assignmentId", nurseA, "lineId", first.id()), e.messageParams());
        service.add(nurseA, "project-lead", "SOLID", "2027-04-01", null);
        service.add(nurseB, "project-lead", "SOLID", "2026-10-01", null);
        assertEquals(3, store.lines.size());
    }

    @Test
    void rejectsBadLines() {
        assertEquals("invalid.required", addFailure(null, "director", null, "2026-04-01", null).errorCode());
        assertEquals("invalid.required", addFailure(nurseA, null, null, "2026-04-01", null).errorCode());
        assertEquals("invalid.required", addFailure(nurseA, "director", null, null, null).errorCode());
        assertEquals("invalid.choice", addFailure(nurseA, "director", "THICK", "2026-04-01", null).errorCode());
        assertEquals("invalid.period", addFailure(nurseA, "director", null, "2026-04-01", "2026-04-01").errorCode());
        assertEquals("reporting_line.assignment_unknown",
                addFailure("nope", "director", null, "2026-04-01", null).errorCode());
        FuhitoException early = addFailure(nurseA, "director", null, "2026-03-31", null);
        assertEquals(FuhitoException.Reason.CONFLICT, early.failureReason());
        assertEquals("reporting_line.outside_assignment", early.errorCode());
        assertEquals("reporting_line.manager_unknown",
                addFailure(nurseA, "nobody", null, "2026-04-01", null).errorCode());
        assertEquals("reporting_line.self", addFailure(nurseA, "nurse-a", null, "2026-04-01", null).errorCode());
        assertTrue(store.lines.isEmpty());
        assertEquals("user.not_found",
                assertThrows(FuhitoException.class, () -> service.managersOf("nobody", null)).errorCode());
        assertEquals("user.not_found",
                assertThrows(FuhitoException.class, () -> service.reportsOf("nobody", null, Page.of(null, null))).errorCode());
        assertEquals("invalid.date",
                assertThrows(FuhitoException.class, () -> service.managersOf("nurse-a", "x")).errorCode());
    }

    @Test
    void endsAndDeletesALine() {
        ReportingLine line = service.add(nurseA, "director", null, "2026-10-01", null);

        assertEquals(LocalDate.of(2027, 4, 1), service.end(line.id(), "2027-04-01").period().to());
        assertEquals(LocalDate.of(2027, 1, 1), service.end(line.id(), "2027-01-01").period().to());
        for (String date : new String[] {"2026-10-01", "2027-01-02"}) {
            assertEquals("invalid.period",
                    assertThrows(FuhitoException.class, () -> service.end(line.id(), date)).errorCode());
        }
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.end(line.id(), null)).errorCode());

        service.delete(line.id());
        FuhitoException e = assertThrows(FuhitoException.class, () -> service.get(line.id()));
        assertEquals(FuhitoException.Reason.NOT_FOUND, e.failureReason());
        assertEquals("reporting_line.not_found", e.errorCode());
        assertEquals("reporting_line.not_found",
                assertThrows(FuhitoException.class, () -> service.delete(line.id())).errorCode());
        assertEquals("reporting_line.not_found",
                assertThrows(FuhitoException.class, () -> service.end(line.id(), "2027-01-01")).errorCode());
    }

    @Test
    void aLineInsideAFixedAssignmentEndsWithIt() {
        assignments.end(nurseA, "2027-04-01");

        ReportingLine line = service.add(nurseA, "director", null, "2026-10-01", null);

        assertEquals(LocalDate.of(2027, 4, 1), line.period().to());
        assertEquals("reporting_line.outside_assignment",
                addFailure(nurseA, "project-lead", "DOTTED", "2026-10-01", "2027-04-02").errorCode());
    }

    @Test
    void endingAnAssignmentOrAPeriodOfServiceEndsItsLines() {
        ReportingLine open = service.add(nurseA, "director", null, "2026-10-01", null);
        ReportingLine future = service.add(nurseA, "project-lead", "DOTTED", "2028-04-01", null);
        ReportingLine past = service.add(nurseA, "project-lead", "DOTTED", "2026-04-01", "2026-10-01");
        ReportingLine other = service.add(nurseB, "director", null, "2026-10-01", null);

        assignments.end(nurseA, "2028-01-01");
        assertEquals(LocalDate.of(2028, 1, 1), service.get(open.id()).period().to());
        assertEquals("reporting_line.not_found",
                assertThrows(FuhitoException.class, () -> service.get(future.id())).errorCode());

        periodsOfService.end(nurseAPeriodOfService, "2027-04-01", null);
        assertEquals(LocalDate.of(2027, 4, 1), service.get(open.id()).period().to());
        assertEquals(LocalDate.of(2026, 10, 1), service.get(past.id()).period().to());
        assertNull(service.get(other.id()).period().to());
        assertEquals(List.of(), summary(service.managersOf("nurse-a", "2027-04-01")));
    }

    @Test
    void aDottedLineDoesNotBlockASolidOneForTheSamePeriod() {
        service.add(nurseA, "project-lead", "DOTTED", "2026-04-01", null);

        ReportingLine solid = service.add(nurseA, "director", "SOLID", "2026-04-01", null);

        assertEquals(ReportingLine.Kind.SOLID, solid.kind());
        assertEquals(2, store.lines.size());
    }
}
