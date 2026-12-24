package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.assignmentId;
import static net.exoego.keycloak.fuhito.service.TestIds.externalId;
import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.TestIds.lineId;
import static net.exoego.keycloak.fuhito.service.TestIds.periodOfServiceId;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static net.exoego.keycloak.fuhito.service.TestIds.sourceSystem;
import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssignmentServiceTest {

    private static final PersonId BOB = personId("bob");
    private static final PersonId BOSS = personId("boss");
    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private final MemoryAssignmentStore store = new MemoryAssignmentStore();
    private final MemoryPeriodOfServiceStore periodsOfService = new MemoryPeriodOfServiceStore();
    private final MemoryOrgUnitStore orgUnits = new MemoryOrgUnitStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final MemoryReportingLineStore lines = new MemoryReportingLineStore();
    private final AssignmentService service = new AssignmentService(
            new AssignmentStores(store, externalIds, periodsOfService, orgUnits, refItems, lines));
    private final EmploymentService employmentService = new EmploymentService(
            new EmploymentStores(periodsOfService, externalIds, store, refItems, MemoryPersonStore.anyUser(),
                    new MemoryReportingLineStore(), new MemoryUnitRoleStore()),
            new AnyEmployer());
    private final OrgUnitService orgUnitService = new OrgUnitService(
            new OrgUnitStores(orgUnits, externalIds, store, refItems), Clock.systemUTC());

    private PeriodOfServiceId periodOfService;
    private OrgUnitId xHospital;
    private OrgUnitId yHospital;
    private OrgUnitId ward;

    @BeforeEach
    void createAPeriodOfServiceAndUnits() {
        periodOfService = employmentService.startPeriodOfService(new NewPeriodOfService(personId("alice"),
                LocalDate.parse("2026-04-01"), null,
                null, null, null, null, null, null, null, null)).periodOfService().id();
        xHospital = createUnit("X Hospital", null);
        yHospital = createUnit("Y Hospital", null);
        ward = createUnit("Ward", xHospital);
    }

    private OrgUnitId createUnit(String name, OrgUnitId parentId) {
        return orgUnitService.createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames(name), null,
                parentId, LocalDate.parse("2026-04-01"), null, null, null, null)).unit().id();
    }

    private RefItem createItem(RefKind kind, String code, boolean active) {
        RefItem item = new RefItem(itemId(kind + "-" + code), kind, TestIds.anyRefItemCode(code),
                ItemNames.localizedEnglish(code), 0, Map.of(), active);
        refItems.insertItem(item);
        return item;
    }

    private AssignmentValues assignmentTo(OrgUnitId orgUnitId, LocalDate validFrom) {
        return new AssignmentValues(periodOfService, orgUnitId, validFrom, null, null, null, null, null, null, null,
                null, null, null, null, null);
    }

    private static AssignmentValues detailsFrom(LocalDate validFrom, String jobTitle, Boolean head) {
        return new AssignmentValues(null, null, validFrom, null, TestCodes.jobTitleCode(jobTitle), null, null, head,
                null, null, null, null, null, null, null);
    }

    private FuhitoException addFailure(AssignmentValues request) {
        return assertThrows(FuhitoException.class, () -> service.addAssignment(request));
    }

    private static List<String> periodsOf(AssignmentView view) {
        return view.rows().stream()
                .map(r -> r.row().period().from() + " " + r.row().period().to() + " " + r.jobTitle())
                .toList();
    }

    @Test
    void addsAnAssignmentWithOnlyAPeriodOfServiceAUnitAndADate() {
        AssignmentView view = service.addAssignment(assignmentTo(ward, LocalDate.parse("2026-04-01"))).view();

        assertEquals(36, view.assignmentId().value().length());
        assertEquals(userId("alice"), view.userId());
        assertEquals(ValidPeriod.startingAt(LocalDate.of(2026, 4, 1)), view.period());
        assertEquals(1, view.rows().size());
        Assignment row = view.rows().getFirst().row();
        assertEquals(view.assignmentId(), row.assignmentId());
        assertEquals(periodOfService, row.periodOfServiceId());
        assertEquals(ward, row.orgUnitId());
        assertEquals(view.period(), row.period());
        assertNull(row.jobTitleId());
        assertNull(row.occupationId());
        assertNull(row.kindId());
        assertFalse(row.head());
        assertFalse(row.primary());
        assertNull(row.allocationPercent());
        assertEquals(0, row.displayOrder());
        assertEquals(Map.of(), row.attributes());
        assertNull(view.rows().getFirst().jobTitle());
        assertEquals(view, service.getAssignment(view.assignmentId()));
    }

    @Test
    void aMoveEndsOneAssignmentAndStartsTheNextInAnotherOrgUnit() {
        createItem(RefKind.JOB_TITLE, "head-nurse", true);
        createItem(RefKind.JOB_TITLE, "staff", true);
        RefItem occupation = createItem(RefKind.OCCUPATION, "nurse", true);
        AssignmentId old = service.addAssignment(new AssignmentValues(periodOfService, ward,
                LocalDate.parse("2026-04-01"), LocalDate.parse("2030-04-01"), TestCodes.jobTitleCode("head-nurse"),
                TestCodes.occupationCode("nurse"), null, true, true,
                null, new BigDecimal("60"), 3, Map.of("shift", "night"), externalId("A-1"),
                sourceSystem("hr"))).view().assignmentId();
        lines.insertNew(new ReportingLine(lineId("line"), old, BOSS, userId("boss"), ReportingLine.LineKind.SOLID,
                ValidPeriod.startingAt(LocalDate.of(2026, 4, 1)), 1));

        AssignmentService.Move move = service.moveAssignment(old,
                new MoveRequest(yHospital, LocalDate.parse("2027-04-01"), null, null, null));

        assertEquals(old, move.ended().assignmentId());
        assertEquals(LocalDate.of(2027, 4, 1), move.ended().period().to());
        AssignmentView started = move.started();
        Assignment row = started.rows().getFirst().row();
        assertEquals(List.of(old), endedOnStartOf(started));
        assertEquals(periodOfService, row.periodOfServiceId());
        assertEquals(yHospital, row.orgUnitId());
        // The new assignment lasts as long as the old one would have.
        assertEquals(new ValidPeriod(LocalDate.of(2027, 4, 1), LocalDate.of(2030, 4, 1)), row.period());
        // What belongs to the person is kept. What belongs to the old org unit is not.
        assertEquals(TestCodes.jobTitleCode("head-nurse"), started.rows().getFirst().jobTitle());
        assertEquals(occupation.id(), row.occupationId());
        assertTrue(row.primary());
        assertEquals(new BigDecimal("60"), row.allocationPercent());
        assertEquals(Map.of("shift", "night"), row.attributes());
        assertFalse(row.head());
        assertEquals(0, row.displayOrder());
        assertNull(row.source());
        assertEquals(List.of(),
                externalIds.ofResource(started.assignmentId()));
        // The line to the old manager ends with the old assignment.
        assertEquals(LocalDate.of(2027, 4, 1), lines.findById(lineId("line")).orElseThrow().period().to());
        assertEquals(List.of(), lines.findByAssignment(started.assignmentId()));
        assertEquals(List.of("UPDATE fuhito/reporting-lines/" + lineId("line") + "/end"), describeWrites(move.lines()));

        // A second move gives a new job title, and the person leads the new org unit.
        AssignmentService.Move back = service.moveAssignment(started.assignmentId(),
                new MoveRequest(ward, LocalDate.parse("2028-04-01"), TestCodes.jobTitleCode("staff"), true, 7));
        Assignment again = back.started().rows().getFirst().row();
        assertEquals(TestCodes.jobTitleCode("staff"), back.started().rows().getFirst().jobTitle());
        assertTrue(again.head());
        assertEquals(7, again.displayOrder());
        assertEquals(List.of(started.assignmentId()), endedOnStartOf(back.started()));
    }

    @Test
    void aMoveIsRejectedWhenItCannotHappen() {
        AssignmentId old = service.addAssignment(new AssignmentValues(periodOfService, ward,
                LocalDate.parse("2026-04-01"), LocalDate.parse("2030-04-01"), null, null, null, null, null, null, null,
                null, null, null, null)).view().assignmentId();
        OrgUnitId late = orgUnitService.createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames("Late"),
                null, null, LocalDate.parse("2029-04-01"), null, null, null, null)).unit().id();

        assertEquals("assignment.same_org_unit", assertThrows(FuhitoException.class,
                () -> service.moveAssignment(old, new MoveRequest(ward, LocalDate.parse("2027-04-01"), null, null,
                null))).errorCode());
        for (LocalDate date : List.of(LocalDate.parse("2026-04-01"), LocalDate.parse("2025-04-01"),
                LocalDate.parse("2030-04-01"))) {
            assertEquals("assignment.not_valid_on", assertThrows(FuhitoException.class,
                    () -> service.moveAssignment(old, new MoveRequest(yHospital, date, null, null, null))).errorCode(),
                    date.toString());
        }
        assertEquals("assignment.org_unit_not_valid", assertThrows(FuhitoException.class,
                () -> service.moveAssignment(old, new MoveRequest(late, LocalDate.parse("2027-04-01"), null, null,
                null))).errorCode());
        assertEquals("assignment.org_unit_unknown", assertThrows(FuhitoException.class,
                () -> service.moveAssignment(old,
                        new MoveRequest(unitId("nope"), LocalDate.parse("2027-04-01"), null, null,
                null)))
                        .errorCode());
        assertEquals("ref_item.unknown", assertThrows(FuhitoException.class,
                () -> service.moveAssignment(old,
                new MoveRequest(yHospital, LocalDate.parse("2027-04-01"), TestCodes.jobTitleCode("nope"),
                null, null)))
                        .errorCode());
        assertEquals("invalid.required", assertThrows(FuhitoException.class,
                () -> service.moveAssignment(old, new MoveRequest(null, LocalDate.parse("2027-04-01"), null, null,
                null))).errorCode());
        assertEquals("assignment.not_found", assertThrows(FuhitoException.class,
                () -> service.moveAssignment(assignmentId("nope"),
                        new MoveRequest(yHospital, LocalDate.parse("2027-04-01"), null,
                null, null)))
                        .errorCode());
        // A change that is stored for a later date would be cut off.
        service.changeDetails(old, detailsFrom(LocalDate.parse("2028-04-01"), null, true));
        assertEquals("assignment.later_changes_exist", assertThrows(FuhitoException.class,
                () -> service.moveAssignment(old, new MoveRequest(yHospital, LocalDate.parse("2027-04-01"), null, null,
                null)))
                        .errorCode());
        assertEquals(1, store.rows.stream().map(Assignment::assignmentId).distinct().count());
    }

    @Test
    void addsAnAssignmentWithEveryValue() {
        RefItem title = createItem(RefKind.JOB_TITLE, "head-nurse", true);
        RefItem occupation = createItem(RefKind.OCCUPATION, "nurse", true);
        RefItem kind = createItem(RefKind.ASSIGNMENT_KIND, "acting", true);

        AssignmentView view = service.addAssignment(new AssignmentValues(periodOfService, ward,
                LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-04-01"), TestCodes.jobTitleCode("head-nurse"), TestCodes.occupationCode("nurse"),
                TestCodes.assignmentKindCode("acting"), true, true, null, new BigDecimal("60"),
                3,
                Map.of("shift", "night"), externalId("A-1"), sourceSystem("hr"))).view();

        AssignmentView.Row row = view.rows().getFirst();
        assertEquals(new ValidPeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 4, 1)), row.row().period());
        assertEquals(title.id(), row.row().jobTitleId());
        assertEquals(TestCodes.jobTitleCode("head-nurse"), row.jobTitle());
        assertEquals(occupation.id(), row.row().occupationId());
        assertEquals(TestCodes.occupationCode("nurse"), row.occupation());
        assertEquals(kind.id(), row.row().kindId());
        assertEquals(TestCodes.assignmentKindCode("acting"), row.kind());
        assertTrue(row.row().head());
        assertTrue(row.row().primary());
        assertEquals(new BigDecimal("60"), row.row().allocationPercent());
        assertEquals(3, row.row().displayOrder());
        assertEquals(Map.of("shift", "night"), row.row().attributes());
        assertEquals(Optional.of(view.assignmentId().value()),
                externalIds.idOf(ExternalIdRow.ResourceKind.ASSIGNMENT, "hr", "A-1"));
        assertEquals(sourceSystem("hr"), row.row().source());
    }

    @Test
    void onePeriodOfServiceHoldsManyAssignmentsAtOnceAcrossRoots() {
        OrgUnitId committee = createUnit("Committee", yHospital);

        service.addAssignment(assignmentTo(ward, LocalDate.parse("2026-04-01")));
        service.addAssignment(assignmentTo(xHospital, LocalDate.parse("2026-04-01")));
        service.addAssignment(assignmentTo(yHospital, LocalDate.parse("2026-04-01")));
        service.addAssignment(assignmentTo(committee, LocalDate.parse("2026-04-01")));
        service.addAssignment(assignmentTo(ward, LocalDate.parse("2026-04-01")));

        assertEquals(5, store.rowsOfPeriodOfService(periodOfService).size());
        assertEquals(5, store.rowsOfPeriodOfService(periodOfService).stream().map(Assignment::assignmentId).distinct()
                .count());
    }

    @Test
    void anAssignmentLastsAsLongAsAFixedTermPeriodOfService() {
        PeriodOfServiceId fixed = employmentService.startPeriodOfService(new NewPeriodOfService(BOB,
                LocalDate.parse("2026-04-01"), LocalDate.parse("2027-04-01"),
                null, null, null, null, null, null, null, null)).periodOfService().id();

        AssignmentView view = service.addAssignment(new AssignmentValues(fixed, ward, LocalDate.parse("2026-10-01"),
                null, null, null,
                null, null, null, null, null, null, null, null, null)).view();

        assertEquals(new ValidPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2027, 4, 1)), view.period());
        assertEquals(userId("bob"), view.userId());
    }

    @Test
    void rejectsAnAssignmentOutsideItsPeriodOfService() {
        PeriodOfServiceId fixed = employmentService.startPeriodOfService(new NewPeriodOfService(BOB,
                LocalDate.parse("2026-04-01"), LocalDate.parse("2027-04-01"),
                null, null, null, null, null, null, null, null)).periodOfService().id();

        for (LocalDate[] dates : new LocalDate[][] {{LocalDate.parse("2026-03-31"), null},
                {LocalDate.parse("2026-10-01"), LocalDate.parse("2027-04-02")}, {LocalDate.parse("2027-04-01"),
                null}}) {
            FuhitoException e = addFailure(new AssignmentValues(fixed, ward, dates[0], dates[1], null, null, null,
                    null, null, null, null, null, null, null, null));
            assertEquals(dates[0].equals(LocalDate.parse("2027-04-01")) ? "invalid.period"
                    : "assignment.outside_period_of_service", e.errorCode());
        }
        FuhitoException e = addFailure(assignmentTo(ward, LocalDate.parse("2026-03-31")));
        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals(Map.of("periodOfServiceId", periodOfService.value(), "validFrom", "2026-03-31"),
                e.messageParams());
    }

    @Test
    void rejectsAnOrgUnitThatDoesNotCoverThePeriod() {
        OrgUnitId later = orgUnitService.createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames("Later"),
                null, null, LocalDate.parse("2027-04-01"), null, null, null, null)).unit().id();
        OrgUnitId ending = createUnit("Ending", null);
        orgUnitService.endOrgUnit(ending, LocalDate.parse("2027-04-01"));

        assertEquals("assignment.org_unit_not_valid", addFailure(assignmentTo(later,
                LocalDate.parse("2026-10-01"))).errorCode());
        FuhitoException e = addFailure(assignmentTo(ending, LocalDate.parse("2026-10-01")));
        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("assignment.org_unit_not_valid", e.errorCode());
        assertEquals(Map.of("orgUnitId", ending.value(), "validFrom", "2026-10-01"), e.messageParams());
        // An assignment that ends with the unit is fine.
        service.addAssignment(new AssignmentValues(periodOfService, ending, LocalDate.parse("2026-10-01"),
                LocalDate.parse("2027-04-01"), null, null,
                null, null, null, null, null, null, null, null, null));
        assertEquals("assignment.org_unit_unknown", addFailure(assignmentTo(unitId("nope"),
                LocalDate.parse("2026-10-01"))).errorCode());
    }

    @Test
    void rejectsBadValues() {
        createItem(RefKind.JOB_TITLE, "retired", false);
        createItem(RefKind.OCCUPATION, "nurse", true);

        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.addAssignment(null)).errorCode());
        assertEquals("invalid.required", addFailure(new AssignmentValues(null, ward, LocalDate.parse("2026-04-01"),
                null, null, null,
                null, null, null, null, null, null, null, null, null)).errorCode());
        assertEquals("invalid.required", addFailure(assignmentTo(null, LocalDate.parse("2026-04-01"))).errorCode());
        assertEquals("invalid.required", addFailure(assignmentTo(ward, null)).errorCode());
        assertEquals("assignment.period_of_service_unknown",
                addFailure(new AssignmentValues(periodOfServiceId("nope"), ward, LocalDate.parse("2026-04-01"), null,
                null, null, null, null, null, null, null, null, null, null, null)).errorCode());
        for (String[] codes : new String[][] {{"retired", null, null}, {"nurse", null, null}, {null, "nope", null},
                {null, null, "nope"}}) {
            assertEquals("ref_item.unknown", addFailure(new AssignmentValues(periodOfService, ward,
                    LocalDate.parse("2026-04-01"), null,
                    TestCodes.jobTitleCode(codes[0]), TestCodes.occupationCode(codes[1]),
                    TestCodes.assignmentKindCode(codes[2]), null, null, null, null, null, null, null,
                    null)).errorCode());
        }
        assertEquals("invalid.percent", addFailure(new AssignmentValues(periodOfService, ward,
                LocalDate.parse("2026-04-01"), null, null,
                null, null, null, null, null, new BigDecimal("101"), null, null, null, null)).errorCode());
        assertTrue(store.rows.isEmpty());
    }

    @Test
    void aChangeSplitsTheDetailsAndKeepsTheId() {
        createItem(RefKind.JOB_TITLE, "staff", true);
        createItem(RefKind.JOB_TITLE, "chief", true);
        createItem(RefKind.JOB_TITLE, "director", true);
        AssignmentId id = service.addAssignment(new AssignmentValues(periodOfService, ward,
                LocalDate.parse("2026-04-01"), null, TestCodes.jobTitleCode("staff"), null, null, null, null, null,
                null, null, null,
                externalId("A-1"),
                sourceSystem("hr"))).view().assignmentId();
        service.changeDetails(id, detailsFrom(LocalDate.parse("2028-04-01"), "director", true));

        AssignmentView view = service.changeDetails(id, detailsFrom(LocalDate.parse("2027-04-01"), "chief",
                null)).view();

        assertEquals(id, view.assignmentId());
        assertEquals(List.of("2026-04-01 2027-04-01 staff", "2027-04-01 2028-04-01 chief", "2028-04-01 null director"),
                periodsOf(view));
        assertEquals(List.of(false, false, true), view.rows().stream().map(r -> r.row().head()).toList());
        assertTrue(view.rows().stream().allMatch(r -> r.row().orgUnitId().equals(ward)
                && r.row().periodOfServiceId().equals(periodOfService) && sourceSystem("hr").equals(r.row().source())));
        assertEquals(3, view.rows().stream().map(r -> r.row().rowId()).distinct().count());
    }

    @Test
    void aChangeOnTheFirstDateCorrectsAndReplacesAllDetails() {
        createItem(RefKind.JOB_TITLE, "staff", true);
        createItem(RefKind.OCCUPATION, "nurse", true);
        AssignmentId id = service.addAssignment(new AssignmentValues(periodOfService, ward,
                LocalDate.parse("2026-04-01"), null, TestCodes.jobTitleCode("staff"), TestCodes.occupationCode("nurse"),
                null, true, true, null, new BigDecimal("50"), 4,
                Map.of("k", "v"), null, null)).view().assignmentId();
        AssignmentRowId rowId = store.rowsOf(id).getFirst().rowId();

        AssignmentView view = service.changeDetails(id, detailsFrom(LocalDate.parse("2026-04-01"), null, null)).view();

        assertEquals(1, view.rows().size());
        Assignment row = view.rows().getFirst().row();
        assertEquals(rowId, row.rowId());
        assertNull(row.jobTitleId());
        assertNull(row.occupationId());
        assertFalse(row.head());
        assertFalse(row.primary());
        assertNull(row.allocationPercent());
        assertEquals(0, row.displayOrder());
        assertEquals(Map.of(), row.attributes());
    }

    @Test
    void aChangeMayKeepADeactivatedItemButNotTakeANewOne() {
        RefItem old = createItem(RefKind.JOB_TITLE, "old-title", true);
        createItem(RefKind.OCCUPATION, "retired", false);
        AssignmentId id = service.addAssignment(new AssignmentValues(periodOfService, ward,
                LocalDate.parse("2026-04-01"), null, TestCodes.jobTitleCode("old-title"), null, null, null, null, null,
                null, null, null, null,
                null)).view().assignmentId();
        refItems.updateExisting(
                new RefItem(old.id(), RefKind.JOB_TITLE, TestIds.anyRefItemCode("old-title"),
                ItemNames.localizedEnglish("old"), 0, Map.of(), false));

        assertEquals(TestCodes.jobTitleCode("old-title"),
                service.changeDetails(id, detailsFrom(LocalDate.parse("2026-10-01"), "old-title",
                true)).view().rows().get(1)
                .jobTitle());
        assertEquals("ref_item.unknown", assertThrows(FuhitoException.class, () -> service.changeDetails(id,
                new AssignmentValues(null, null, LocalDate.parse("2027-04-01"), null, null,
                TestCodes.occupationCode("retired"), null, null,
                null, null, null, null,
                        null, null, null))).errorCode());
        assertEquals(2, store.rowsOf(id).size());
    }

    @Test
    void rejectsABadChange() {
        AssignmentId id = service.addAssignment(assignmentTo(ward,
                LocalDate.parse("2026-04-01"))).view().assignmentId();

        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.changeDetails(id, null)).errorCode());
        assertEquals("invalid.required", assertThrows(FuhitoException.class,
                () -> service.changeDetails(id, detailsFrom(null, null, null))).errorCode());
        assertEquals("assignment.not_found", assertThrows(FuhitoException.class,
                () -> service.changeDetails(assignmentId("nope"), detailsFrom(LocalDate.parse("2026-10-01"), null,
                null))).errorCode());
        FuhitoException e = assertThrows(FuhitoException.class,
                () -> service.changeDetails(id, detailsFrom(LocalDate.parse("2026-03-31"), null, null)));
        assertEquals(FuhitoException.Reason.NOT_FOUND, e.failureReason());
        assertEquals("assignment.not_valid_on", e.errorCode());
        assertEquals("ref_item.unknown", assertThrows(FuhitoException.class,
                () -> service.changeDetails(id, detailsFrom(LocalDate.parse("2026-10-01"), "nope", null))).errorCode());
        assertEquals(1, store.rowsOf(id).size());
        assertEquals(ValidPeriod.startingAt(LocalDate.of(2026, 4, 1)), store.rowsOf(id).getFirst().period());
    }

    @Test
    void readsTheVersionOfAnAssignment() {
        AssignmentId id = service.addAssignment(assignmentTo(ward,
                LocalDate.parse("2026-04-01"))).view().assignmentId();

        assertEquals(service.getAssignment(id).rows().getFirst().row().version(), service.versionOf(id));
        assertEquals("assignment.not_found",
                assertThrows(FuhitoException.class, () -> service.versionOf(assignmentId("nope"))).errorCode());
    }

    @Test
    void movesTheEndOfAnAssignmentEarlierAndLaterAndRemovesIt() {
        AssignmentId id = service.addAssignment(assignmentTo(ward,
                LocalDate.parse("2026-04-01"))).view().assignmentId();

        assertEquals(LocalDate.of(2027, 4, 1), service.endAssignment(id,
                LocalDate.parse("2027-04-01")).view().period().to());
        assertEquals(LocalDate.of(2026, 10, 1), service.endAssignment(id,
                LocalDate.parse("2026-10-01")).view().period().to());
        assertEquals(LocalDate.of(2028, 4, 1), service.endAssignment(id,
                LocalDate.parse("2028-04-01")).view().period().to());
        assertNull(service.removeEnd(id).view().period().to());
        assertEquals("assignment.not_found",
                assertThrows(FuhitoException.class, () -> service.removeEnd(assignmentId("nope"))).errorCode());
    }

    private static List<AssignmentId> endedOnStartOf(AssignmentView view) {
        return view.endedOnStart().stream().map(Assignment::assignmentId).toList();
    }

    // A write of another record, by its operation and its path.
    private static List<String> describeWrites(List<Write> others) {
        return others.stream().map(write -> (write.isRemoval() ? "DELETE " : "UPDATE ") + write.resourcePath())
                .toList();
    }

    @Test
    void anEarlierEndEndsTheLinesOfTheAssignmentAndRemovesTheOnesThatStartLater() {
        AssignmentId id = service.addAssignment(assignmentTo(ward,
                LocalDate.parse("2026-04-01"))).view().assignmentId();
        lines.insertNew(new ReportingLine(lineId("held"), id, BOSS, userId("boss"), ReportingLine.LineKind.SOLID,
                ValidPeriod.startingAt(LocalDate.of(2026, 4, 1)), 1));
        lines.insertNew(new ReportingLine(lineId("planned"), id, BOSS, userId("boss"), ReportingLine.LineKind.DOTTED,
                ValidPeriod.startingAt(LocalDate.of(2027, 7, 1)), 1));
        lines.insertNew(new ReportingLine(lineId("past"), id, BOSS, userId("boss"), ReportingLine.LineKind.DOTTED,
                new ValidPeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 10, 1)), 1));

        AssignmentService.Written ended = service.endAssignment(id, LocalDate.parse("2027-04-01"));

        assertEquals(List.of("DELETE fuhito/reporting-lines/" + lineId("planned"),
                "UPDATE fuhito/reporting-lines/" + lineId("held") + "/end"), describeWrites(ended.others()));
        assertEquals(Map.of(lineId("held"), LocalDate.parse("2027-04-01"),
                        lineId("past"), LocalDate.parse("2026-10-01")),
                lines.findByAssignment(id).stream()
                        .collect(Collectors.toMap(ReportingLine::id, line -> line.period().to())));
        // A later end changes no line.
        assertEquals(List.of(), service.endAssignment(id, LocalDate.parse("2028-04-01")).others());
    }

    @Test
    void aLaterEndOfAPrimaryAssignmentDoesNotPassTheStartOfTheNextPrimaryOne() {
        AssignmentId old = service.addAssignment(new AssignmentValues(periodOfService, ward,
                LocalDate.parse("2026-04-01"), null, null, null, null, null, true, null, null, null, null, null,
                null)).view().assignmentId();
        AssignmentId next = service.moveAssignment(old,
                new MoveRequest(yHospital, LocalDate.parse("2027-04-01"), null, null, null)).started().assignmentId();

        for (LocalDate date : List.of(LocalDate.parse("2027-04-02"), LocalDate.parse("2028-04-01"))) {
            FuhitoException e = assertThrows(FuhitoException.class, () -> service.endAssignment(old, date));
            assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
            assertEquals("assignment.primary_exists", e.errorCode());
            assertEquals(Map.of("periodOfServiceId", periodOfService.value(), "assignmentId", next.value(), "validFrom",
                    "2026-04-01"), e.messageParams());
        }
        assertEquals("assignment.primary_exists",
                assertThrows(FuhitoException.class, () -> service.removeEnd(old)).errorCode());
        assertEquals(LocalDate.of(2027, 4, 1), store.rowsOf(old).getLast().period().to());
        assertEquals(List.of(old), endedOnStartOf(service.getAssignment(next)));

        // An end before the start of the next one leaves a gap, and the next one then lists none.
        assertEquals(LocalDate.of(2027, 3, 1), service.endAssignment(old,
                LocalDate.parse("2027-03-01")).view().period().to());
        assertEquals(List.of(), endedOnStartOf(service.getAssignment(next)));
        assertEquals(LocalDate.of(2027, 4, 1), service.endAssignment(old,
                LocalDate.parse("2027-04-01")).view().period().to());
        assertEquals(List.of(old), endedOnStartOf(service.getAssignment(next)));
        assertEquals(LocalDate.of(2030, 4, 1), service.endAssignment(next,
                LocalDate.parse("2030-04-01")).view().period().to());
        assertNull(service.removeEnd(next).view().period().to());
    }

    @Test
    void anAssignmentThatIsNotPrimaryMayGoOnAfterAMove() {
        AssignmentId old = service.addAssignment(assignmentTo(ward,
                LocalDate.parse("2026-04-01"))).view().assignmentId();
        AssignmentId next = service.moveAssignment(old,
                new MoveRequest(yHospital, LocalDate.parse("2027-04-01"), null, null, null)).started().assignmentId();
        assertEquals(List.of(old), endedOnStartOf(service.getAssignment(next)));

        // The person may hold two posts, so the old one then no longer ends on the start of the next one.
        assertNull(service.removeEnd(old).view().period().to());
        assertEquals(List.of(), endedOnStartOf(service.getAssignment(next)));
    }

    @Test
    void anAssignmentThatEndedWithItsPeriodOfServiceKeepsThatEndAfterATransfer() {
        AssignmentId old = service.addAssignment(assignmentTo(ward,
                LocalDate.parse("2026-04-01"))).view().assignmentId();
        employmentService.transferService().transferPeriodOfService(periodOfService,
                new TransferRequest(unitId("company-x"), LocalDate.parse("2027-04-01"), null, null));

        assertEquals(LocalDate.of(2027, 4, 1), service.removeEnd(old).view().period().to());
    }

    @Test
    void aLaterEndMustStayInsideThePeriodOfServiceAndTheOrgUnit() {
        PeriodOfServiceId fixed = employmentService.startPeriodOfService(new NewPeriodOfService(BOB,
                LocalDate.parse("2026-04-01"), LocalDate.parse("2027-04-01"),
                null, null, null, null, null, null, null, null)).periodOfService().id();
        OrgUnitId ending = createUnit("Ending", null);
        orgUnitService.endOrgUnit(ending, LocalDate.parse("2027-10-01"));
        AssignmentId inFixed = service.addAssignment(new AssignmentValues(fixed, ward, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2026-10-01"), null, null,
                null, null, null, null, null, null, null, null, null)).view().assignmentId();
        AssignmentId inEnding = service.addAssignment(new AssignmentValues(periodOfService, ending,
                LocalDate.parse("2026-04-01"),
                LocalDate.parse("2026-10-01"), null, null, null, null, null, null, null, null, null, null,
                null)).view().assignmentId();

        assertEquals("assignment.outside_period_of_service",
                assertThrows(FuhitoException.class, () -> service.endAssignment(inFixed,
                LocalDate.parse("2027-04-02"))).errorCode());
        assertEquals(LocalDate.of(2027, 4, 1), service.endAssignment(inFixed,
                LocalDate.parse("2027-04-01")).view().period().to());
        assertEquals(LocalDate.of(2027, 4, 1), service.removeEnd(inFixed).view().period().to());

        assertEquals("assignment.org_unit_not_valid",
                assertThrows(FuhitoException.class, () -> service.endAssignment(inEnding,
                LocalDate.parse("2027-10-02"))).errorCode());
        assertEquals("assignment.org_unit_not_valid",
                assertThrows(FuhitoException.class, () -> service.removeEnd(inEnding)).errorCode());
        assertEquals(LocalDate.of(2027, 10, 1), service.endAssignment(inEnding,
                LocalDate.parse("2027-10-01")).view().period().to());
    }

    @Test
    void aLaterEndOfAPrimaryAssignmentMustNotMeetAnotherPrimary() {
        AssignmentId first = service.addAssignment(primaryAssignment(ward, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-04-01"), null)).view()
                .assignmentId();
        service.addAssignment(primaryAssignment(xHospital, LocalDate.parse("2027-04-01"), null, null));

        assertEquals("assignment.primary_exists",
                assertThrows(FuhitoException.class, () -> service.endAssignment(first,
                LocalDate.parse("2027-10-01"))).errorCode());
        assertEquals(LocalDate.of(2027, 4, 1), store.rowsOf(first).getFirst().period().to());
    }

    @Test
    void rejectsABadEnd() {
        AssignmentId id = service.addAssignment(assignmentTo(ward,
                LocalDate.parse("2026-04-01"))).view().assignmentId();
        service.changeDetails(id, detailsFrom(LocalDate.parse("2027-04-01"), null, true));

        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.endAssignment(id, null)).errorCode());
        assertEquals("assignment.not_found",
                assertThrows(FuhitoException.class, () -> service.endAssignment(assignmentId("nope"),
                LocalDate.parse("2028-04-01"))).errorCode());
        assertEquals("assignment.not_valid_on",
                assertThrows(FuhitoException.class, () -> service.endAssignment(id,
                LocalDate.parse("2026-04-01"))).errorCode());
        assertEquals("assignment.later_changes_exist",
                assertThrows(FuhitoException.class, () -> service.endAssignment(id,
                LocalDate.parse("2026-10-01"))).errorCode());
        assertEquals("assignment.later_changes_exist",
                assertThrows(FuhitoException.class, () -> service.endAssignment(id,
                LocalDate.parse("2027-04-01"))).errorCode());
        assertEquals(LocalDate.of(2027, 4, 2), service.endAssignment(id,
                LocalDate.parse("2027-04-02")).view().period().to());
    }

    private AssignmentValues primaryAssignment(OrgUnitId orgUnitId, LocalDate validFrom, LocalDate validTo,
            Boolean switchPrimary) {
        return new AssignmentValues(periodOfService, orgUnitId, validFrom, validTo, null, null, null, null, true,
                switchPrimary, null, null, null, null, null);
    }

    private List<String> primaryPeriods(AssignmentId assignmentId) {
        return store.rowsOf(assignmentId).stream()
                .map(r -> r.period().from() + " " + r.period().to() + " " + r.primary())
                .toList();
    }

    @Test
    void rejectsASecondPrimaryAssignmentOnTheSameDates() {
        AssignmentId first = service.addAssignment(primaryAssignment(ward, LocalDate.parse("2026-04-01"), null,
                null)).view().assignmentId();

        FuhitoException e = addFailure(primaryAssignment(xHospital, LocalDate.parse("2027-04-01"), null, false));

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("assignment.primary_exists", e.errorCode());
        assertEquals(Map.of("periodOfServiceId", periodOfService.value(), "assignmentId", first.value(), "validFrom",
                "2027-04-01"), e.messageParams());
        assertEquals(1, store.rows.size());
    }

    @Test
    void primaryAssignmentsMayFollowEachOtherAndBelongToOtherPeriodsOfService() {
        service.addAssignment(primaryAssignment(ward, LocalDate.parse("2026-04-01"), LocalDate.parse("2027-04-01"),
                null));
        service.addAssignment(primaryAssignment(xHospital, LocalDate.parse("2027-04-01"), null, null));
        PeriodOfServiceId other = employmentService.startPeriodOfService(new NewPeriodOfService(BOB,
                LocalDate.parse("2026-04-01"), null, null,
                null, null, null, null, null, null, null)).periodOfService().id();

        service.addAssignment(new AssignmentValues(other, ward, LocalDate.parse("2026-04-01"), null, null, null, null,
                null, true, null,
                null, null, null, null, null));
        // An assignment that is not primary never conflicts.
        service.addAssignment(assignmentTo(yHospital, LocalDate.parse("2026-04-01")));

        assertEquals(4, store.rows.size());
    }

    @Test
    void switchingTakesThePrimaryFlagFromTheDate() {
        AssignmentId old = service.addAssignment(primaryAssignment(ward, LocalDate.parse("2026-04-01"), null,
                null)).view().assignmentId();

        AssignmentId now = service.addAssignment(primaryAssignment(xHospital, LocalDate.parse("2027-04-01"), null,
                true)).view()
                .assignmentId();

        assertEquals(List.of("2026-04-01 2027-04-01 true", "2027-04-01 null false"), primaryPeriods(old));
        assertEquals(List.of("2027-04-01 null true"), primaryPeriods(now));
    }

    @Test
    void switchingForABoundedPeriodGivesTheFlagBackAfterIt() {
        AssignmentId old = service.addAssignment(primaryAssignment(ward, LocalDate.parse("2026-04-01"), null,
                null)).view().assignmentId();

        service.addAssignment(primaryAssignment(xHospital, LocalDate.parse("2027-04-01"),
                LocalDate.parse("2028-04-01"), true));

        assertEquals(List.of("2026-04-01 2027-04-01 true", "2027-04-01 2028-04-01 false", "2028-04-01 null true"),
                primaryPeriods(old));
    }

    @Test
    void switchingFromTheFirstDateOfTheHolderChangesItInPlace() {
        AssignmentId old = service.addAssignment(primaryAssignment(ward, LocalDate.parse("2026-04-01"), null,
                null)).view().assignmentId();
        AssignmentRowId rowId = store.rowsOf(old).getFirst().rowId();

        service.addAssignment(primaryAssignment(xHospital, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-04-01"), true));

        assertEquals(List.of("2026-04-01 2027-04-01 false", "2027-04-01 null true"), primaryPeriods(old));
        assertEquals(rowId, store.rowsOf(old).getFirst().rowId());
    }

    @Test
    void switchingTakesTheFlagFromEveryHolderInThePeriod() {
        AssignmentId first = service.addAssignment(primaryAssignment(ward, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-04-01"), null)).view()
                .assignmentId();
        AssignmentId second = service.addAssignment(primaryAssignment(xHospital, LocalDate.parse("2027-04-01"),
                LocalDate.parse("2028-04-01"), null)).view()
                .assignmentId();

        AssignmentService.Written added = service.addAssignment(primaryAssignment(yHospital,
                LocalDate.parse("2026-10-01"), LocalDate.parse("2027-10-01"),
                true));

        assertEquals(List.of("2026-04-01 2026-10-01 true", "2026-10-01 2027-04-01 false"), primaryPeriods(first));
        // Each assignment that gave up the flag has new details.
        assertEquals(List.of("UPDATE fuhito/assignments/" + first + "/details",
                "UPDATE fuhito/assignments/" + second + "/details"), describeWrites(added.others()));
        assertEquals(List.of("2027-04-01 2027-10-01 false", "2027-10-01 2028-04-01 true"), primaryPeriods(second));
    }

    @Test
    void aChangeOfDetailsCanClaimAndKeepThePrimaryFlag() {
        AssignmentId old = service.addAssignment(primaryAssignment(ward, LocalDate.parse("2026-04-01"), null,
                null)).view().assignmentId();
        AssignmentId other = service.addAssignment(assignmentTo(xHospital,
                LocalDate.parse("2026-04-01"))).view().assignmentId();
        AssignmentValues claim = new AssignmentValues(null, null, LocalDate.parse("2027-04-01"), null, null, null,
                null, null, true,
                null, null, null, null, null, null);
        AssignmentValues claimAndSwitch = new AssignmentValues(null, null, LocalDate.parse("2027-04-01"), null, null,
                null, null, null,
                true, true, null, null, null, null, null);

        assertEquals("assignment.primary_exists",
                assertThrows(FuhitoException.class, () -> service.changeDetails(other, claim)).errorCode());
        assertEquals(1, store.rowsOf(other).size());

        assertEquals(List.of("UPDATE fuhito/assignments/" + old + "/details"),
                describeWrites(service.changeDetails(other, claimAndSwitch).others()));
        assertEquals(List.of("2026-04-01 2027-04-01 false", "2027-04-01 null true"), primaryPeriods(other));
        assertEquals(List.of("2026-04-01 2027-04-01 true", "2027-04-01 null false"), primaryPeriods(old));

        // The holder may change its own details and stay primary. A correction on the first date works too.
        assertEquals(List.of(), service.changeDetails(other, new AssignmentValues(null, null,
                LocalDate.parse("2028-04-01"), null,
                null, null, null, true, true, null, null, null, null, null, null)).others());
        service.changeDetails(other, claim);
        assertEquals(List.of("2026-04-01 2027-04-01 false", "2027-04-01 2028-04-01 true", "2028-04-01 null true"),
                primaryPeriods(other));
    }

    @Test
    void aSwitchOfAnAssignmentThatIsNotPrimaryFailsAndWritesNothing() {
        AssignmentId old = service.addAssignment(primaryAssignment(ward, LocalDate.parse("2026-04-01"), null,
                null)).view().assignmentId();
        AssignmentId other = service.addAssignment(assignmentTo(xHospital,
                LocalDate.parse("2026-04-01"))).view().assignmentId();

        for (Boolean flag : new Boolean[] {null, false}) {
            FuhitoException added = addFailure(new AssignmentValues(periodOfService, yHospital,
                    LocalDate.parse("2027-04-01"), null,
                    null, null, null, null, flag, true, null, null, null, null, null));
            assertEquals(FuhitoException.Reason.INVALID, added.failureReason());
            assertEquals("assignment.switch_primary_unused", added.errorCode());
            assertEquals(Map.of(), added.messageParams());
            FuhitoException changed = assertThrows(FuhitoException.class, () -> service.changeDetails(other,
                    new AssignmentValues(null, null, LocalDate.parse("2027-04-01"), null, null, null, null, null, flag,
                    true, null,
                            null, null, null, null)));
            assertEquals("assignment.switch_primary_unused", changed.errorCode());
        }

        assertEquals(2, store.rows.size());
        assertEquals(List.of("2026-04-01 null true"), primaryPeriods(old));
        assertEquals(List.of("2026-04-01 null false"), primaryPeriods(other));
    }

    @Test
    void readsAnAssignmentWhosePeriodOfServiceOrItemIsGone() {
        RefItem title = createItem(RefKind.JOB_TITLE, "staff", true);
        AssignmentId id = service.addAssignment(new AssignmentValues(periodOfService, ward,
                LocalDate.parse("2026-04-01"), null, TestCodes.jobTitleCode("staff"), null, null, null, null, null,
                null, null, null, null,
                null)).view().assignmentId();
        refItems.deleteById(title.id());
        periodsOfService.periodsOfService.clear();

        AssignmentView view = service.getAssignment(id);

        assertNull(view.userId());
        assertNull(view.rows().getFirst().jobTitle());
        assertEquals("assignment.not_found",
                assertThrows(FuhitoException.class, () -> service.getAssignment(assignmentId("nope"))).errorCode());
    }

    // 2027-06-15 in Tokyo.
    private static final Clock JUNE_2027 = Clock.fixed(Instant.parse("2027-06-15T03:00:00Z"), ZoneId.of("Asia/Tokyo"));

    private void placeItems() {
        createItem(RefKind.WORK_LOCATION, "tokyo", true);
        createItem(RefKind.WORK_LOCATION, "osaka", true);
        createItem(RefKind.WORK_LOCATION, "nagoya", true);
        createItem(RefKind.WORK_LOCATION, "home", true);
        createItem(RefKind.COST_CENTER, "cc-hq", true);
        createItem(RefKind.COST_CENTER, "cc-x", true);
    }

    private void giveUnit(OrgUnitId id, String name, LocalDate validFrom, String workLocation, String costCenter) {
        orgUnitService.changeDetails(id,
                new OrgUnitChange(validFrom, null, TestIds.languageOf("ja"), jaNames(name), null,
                TestCodes.workLocationCode(workLocation), TestCodes.costCenterCode(costCenter), null, null));
    }

    private AssignmentValues placedIn(OrgUnitId orgUnitId, String workLocation, String costCenter) {
        return new AssignmentValues(periodOfService, orgUnitId, LocalDate.parse("2026-04-01"), null, null, null, null,
                TestCodes.workLocationCode(workLocation),
                TestCodes.costCenterCode(costCenter), null, null, null, null, null, null, null, null);
    }

    private static List<String> placesOf(AssignmentView view) {
        return view.rows().stream().map(r -> r.places().workLocation() + " " + r.places().costCenter() + " "
                + r.places().effectiveWorkLocation() + " " + r.places().effectiveCostCenter()).toList();
    }

    @Test
    void anAssignmentTakesWhatItsUnitOrAUnitAboveGivesUnlessItHasItsOwn() {
        placeItems();
        giveUnit(xHospital, "X Hospital", LocalDate.parse("2026-04-01"), "tokyo", "cc-hq");
        giveUnit(ward, "Ward", LocalDate.parse("2026-04-01"), null, "cc-x");

        assertEquals(List.of("null null tokyo cc-hq"),
                placesOf(service.addAssignment(placedIn(xHospital, null, null)).view()));
        assertEquals(List.of("null null tokyo cc-x"),
                placesOf(service.addAssignment(placedIn(ward, null, null)).view()));
        AssignmentView home = service.addAssignment(placedIn(ward, "home", null)).view();
        assertEquals(List.of("home null home cc-x"), placesOf(home));
        assertEquals(itemId("WORK_LOCATION-home"), home.rows().getFirst().row().workLocationId());
        assertEquals(List.of("null null null null"),
                placesOf(service.addAssignment(placedIn(yHospital, null, null)).view()));
        // A change of details replaces the values, so one that leaves them out takes the ones of the unit again.
        assertEquals(List.of("null null tokyo cc-x"), placesOf(service.changeDetails(home.assignmentId(),
                detailsFrom(LocalDate.parse("2026-04-01"), null, null)).view()));
        // A read of a page of many assignments gives only the values of the records.
        assertEquals(List.of("null null null null"), placesOf(service.listOn(LocalDate.of(2026, 4, 1), null, 1)
                .getFirst()));
    }

    @Test
    void eachPeriodOfAnAssignmentTakesTheValuesOnItsDateNearestToToday() {
        placeItems();
        AssignmentService inJune = new AssignmentService(
                new AssignmentStores(store, externalIds, periodsOfService, orgUnits, refItems, lines),
                Today.ofClock(JUNE_2027), AttributeRules.NONE);
        giveUnit(xHospital, "X Hospital", LocalDate.parse("2026-04-01"), "tokyo", null);
        giveUnit(xHospital, "X Hospital", LocalDate.parse("2027-04-01"), "osaka", null);
        giveUnit(xHospital, "X Hospital", LocalDate.parse("2028-04-01"), "nagoya", null);
        AssignmentId id = inJune.addAssignment(assignmentTo(ward, LocalDate.parse("2026-04-01"))).view().assignmentId();
        inJune.changeDetails(id, detailsFrom(LocalDate.parse("2027-01-01"), null, true));
        inJune.changeDetails(id, detailsFrom(LocalDate.parse("2028-06-01"), null, false));
        int reads = orgUnits.defaultsReads;

        AssignmentView view = inJune.getAssignment(id);

        assertEquals(List.of("null null tokyo null", "null null osaka null", "null null nagoya null"), placesOf(view));
        // One read for each date.
        assertEquals(3, orgUnits.defaultsReads - reads);
    }

    @Test
    void aMoveDropsTheValuesOfTheOldAssignmentAndCanGiveNewOnes() {
        placeItems();
        giveUnit(yHospital, "Y Hospital", LocalDate.parse("2026-04-01"), "osaka", null);
        AssignmentId id = service.addAssignment(placedIn(ward, "home", "cc-x")).view().assignmentId();

        AssignmentService.Move move = service.moveAssignment(id,
                new MoveRequest(yHospital, LocalDate.parse("2027-04-01"), null, null, null));
        assertEquals(List.of("null null osaka null"), placesOf(move.started()));

        AssignmentId other = service.addAssignment(placedIn(ward, "home", "cc-x")).view().assignmentId();
        AssignmentService.Move kept = service.moveAssignment(other, new MoveRequest(yHospital,
                LocalDate.parse("2027-04-01"), null, null,
                null, TestCodes.workLocationCode("home"), TestCodes.costCenterCode("cc-hq")));
        assertEquals(List.of("home cc-hq home cc-hq"), placesOf(kept.started()));
        assertEquals("ref_item.unknown", assertThrows(FuhitoException.class, () -> service.moveAssignment(kept.started()
                .assignmentId(),
                new MoveRequest(ward, LocalDate.parse("2028-04-01"), null, null, null,
                TestCodes.workLocationCode("cc-hq"),
                null))).errorCode());
    }

    @Test
    void anAssignmentNamesOnlyActiveItemsOfTheRightKind() {
        placeItems();
        createItem(RefKind.COST_CENTER, "closed", false);

        FuhitoException wrongKind = addFailure(placedIn(ward, "cc-hq", null));
        assertEquals("ref_item.unknown", wrongKind.errorCode());
        assertEquals(Map.of("kind", "WORK_LOCATION", "code", "cc-hq"), wrongKind.messageParams());
        assertEquals(Map.of("kind", "COST_CENTER", "code", "closed"), addFailure(placedIn(ward, null, "closed"))
                .messageParams());
    }

    private AssignmentValues datedAssignment(OrgUnitId orgUnitId, LocalDate validFrom, LocalDate validTo) {
        return new AssignmentValues(periodOfService, orgUnitId, validFrom, validTo, null, null, null, null, null, null,
                null, null, null, null, null);
    }

    // The IDs of the assignments whose endedOnStart changed, in the order of the IDs.
    private static List<AssignmentId> propagatedIds(List<PropagatedChange> changes) {
        changes.forEach(change -> assertEquals(DerivedValue.ASSIGNMENT_ENDED_ON_START, change.value()));
        return sortedIds(changes.stream().map(change -> new AssignmentId(change.resourceId()))
                .toArray(AssignmentId[]::new));
    }

    private static List<AssignmentId> sortedIds(AssignmentId... ids) {
        return List.of(ids).stream().sorted(Comparator.comparing(AssignmentId::value)).toList();
    }

    // The case of #721. A holds until September and C starts then. A move of A in June gives C the new assignment.
    @Test
    void aMoveBeforeALaterAssignmentChangesTheListOfThatOneAndCountsUpItsVersion() {
        AssignmentId a = service.addAssignment(primaryAssignment(ward, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-09-01"), null)).view()
                .assignmentId();
        AssignmentId c = service.addAssignment(primaryAssignment(yHospital, LocalDate.parse("2027-09-01"), null,
                null)).view().assignmentId();
        long version = service.versionOf(c);

        AssignmentService.Move move = service.moveAssignment(a,
                new MoveRequest(xHospital, LocalDate.parse("2027-06-01"), null, null, null));

        assertEquals(List.of(c), propagatedIds(move.propagated()));
        assertEquals(List.of(move.started().assignmentId()), endedOnStartOf(service.getAssignment(c)));
        assertEquals(version + 1, service.versionOf(c));
    }

    @Test
    void anEndChangesTheListsOfTheAssignmentsThatStartOnTheOldAndOnTheNewEnd() {
        AssignmentId a = service.addAssignment(datedAssignment(ward, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-10-01"))).view().assignmentId();
        AssignmentId onOld = service.addAssignment(datedAssignment(xHospital, LocalDate.parse("2027-10-01"),
                null)).view().assignmentId();
        AssignmentId onNew = service.addAssignment(datedAssignment(yHospital, LocalDate.parse("2027-07-01"),
                null)).view().assignmentId();

        assertEquals(sortedIds(onOld, onNew), propagatedIds(service.endAssignment(a,
                LocalDate.parse("2027-07-01")).propagated()));
        assertEquals(List.of(a), endedOnStartOf(service.getAssignment(onNew)));
        assertEquals(List.of(), endedOnStartOf(service.getAssignment(onOld)));

        // Without an end, A lasts as long as the period of service and ends on no start.
        assertEquals(List.of(onNew), propagatedIds(service.removeEnd(a).propagated()));
        assertEquals(List.of(), endedOnStartOf(service.getAssignment(onNew)));
    }

    @Test
    void aChangeOfDetailsChangesAnotherListOnlyThroughTheFlagOfTheLastPeriod() {
        createItem(RefKind.JOB_TITLE, "staff", true);
        AssignmentId a = service.addAssignment(datedAssignment(ward, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-04-01"))).view().assignmentId();
        AssignmentId next = service.addAssignment(datedAssignment(xHospital, LocalDate.parse("2027-04-01"),
                null)).view().assignmentId();

        assertEquals(List.of(), service.changeDetails(a, detailsFrom(LocalDate.parse("2026-10-01"), "staff",
                null)).propagated());

        AssignmentService.Written flagged = service.changeDetails(a, new AssignmentValues(null, null,
                LocalDate.parse("2026-10-01"),
                null, null, null, null, null, true, null, null, null, null, null, null));
        assertEquals(List.of(next), propagatedIds(flagged.propagated()));
        assertEquals(List.of(), endedOnStartOf(service.getAssignment(next)));
    }

    @Test
    void aSwitchOfThePrimaryFlagChangesTheListOfTheAssignmentThatStartsOnTheEndOfTheHolder() {
        AssignmentId holder = service.addAssignment(primaryAssignment(ward, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-04-01"), null)).view()
                .assignmentId();
        AssignmentId next = service.addAssignment(primaryAssignment(xHospital, LocalDate.parse("2027-04-01"), null,
                null)).view()
                .assignmentId();
        assertEquals(List.of(holder), endedOnStartOf(service.getAssignment(next)));

        AssignmentService.Written added = service.addAssignment(primaryAssignment(yHospital,
                LocalDate.parse("2026-10-01"), LocalDate.parse("2027-04-01"),
                true));

        // The holder is not primary on its last day any more, and the new assignment ends on the start of the next.
        assertEquals(List.of(next), propagatedIds(added.propagated()));
        assertEquals(List.of(added.view().assignmentId()), endedOnStartOf(service.getAssignment(next)));
    }

    @Test
    void aRemovalChangesTheListOfTheAssignmentThatStartsOnItsEnd() {
        AssignmentId a = service.addAssignment(datedAssignment(ward, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-04-01"))).view().assignmentId();
        AssignmentId next = service.addAssignment(datedAssignment(xHospital, LocalDate.parse("2027-04-01"),
                null)).view().assignmentId();
        EndedOnStartChanges endings = service.watchAssignment(a);

        store.deleteAll(store.rowsOf(a).stream().map(Assignment::rowId).toList());

        assertEquals(List.of(next), propagatedIds(endings.changedOthers()));
    }

    @Test
    void aNewAssignmentChangesTheListOfAnotherPeriodOfServiceOfThePersonAndNotOfAnotherPerson() {
        store.periodsOfService = periodsOfService;
        PeriodOfServiceId second = employmentService.startPeriodOfService(new NewPeriodOfService(personId("alice"),
                LocalDate.parse("2026-04-01"), null, null,
                null, null, null, null, null, null, null, null, unitId("company-b"))).periodOfService().id();
        PeriodOfServiceId ofBob = employmentService.startPeriodOfService(new NewPeriodOfService(BOB,
                LocalDate.parse("2026-04-01"), null, null,
                null, null, null, null, null, null, null)).periodOfService().id();
        AssignmentId next = service.addAssignment(new AssignmentValues(second, xHospital, LocalDate.parse("2027-04-01"),
                null, null, null,
                null, null, null, null, null, null, null, null, null)).view().assignmentId();
        service.addAssignment(new AssignmentValues(ofBob, xHospital, LocalDate.parse("2027-04-01"), null, null, null,
                null, null, null,
                null, null, null, null, null, null));

        AssignmentService.Written added = service.addAssignment(datedAssignment(ward, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-04-01")));

        assertEquals(List.of(next), propagatedIds(added.propagated()));
        // An assignment with no end ends on no start, so its create reads nothing more.
        int countedUp = store.countedUp.size();
        assertEquals(List.of(), service.addAssignment(datedAssignment(yHospital, LocalDate.parse("2026-04-01"),
                null)).propagated());
        assertEquals(countedUp, store.countedUp.size());
    }

    @Test
    void aWriteAsksForTheSystemThatItUses() {
        List<String> asked = new ArrayList<>();
        AssignmentService checking = service.withGuards(Guards.NONE.withCaller(source -> asked.add(source.value()),
                OrgUnitAccess.ANY));

        checking.addAssignment(new AssignmentValues(periodOfService, ward, LocalDate.parse("2026-04-01"), null, null,
                null, null, null,
                null, null, null, null, null, externalId("A-1"), sourceSystem("hr")));
        checking.rememberingReads().addAssignment(new AssignmentValues(periodOfService, xHospital,
                LocalDate.parse("2026-04-01"), null,
                null, null, null, null, null, null, null, null, null, null, sourceSystem("sheet")));
        checking.addAssignment(assignmentTo(yHospital, LocalDate.parse("2026-04-01")));

        assertEquals(List.of("hr", "sheet"), asked);
    }

    @Test
    void aMaskedPersonTakesNoAttributeAndNoIdOfAnAssignment() {
        AssignmentId stored = service.addAssignment(assignmentTo(ward,
                LocalDate.parse("2026-04-01"))).view().assignmentId();
        AssignmentService guarding = service.withGuards(
                new MaskedOnly("alice").withRecord(stored,
                        "alice").toGuards());
        Map<String, Object> desk = Map.of("desk", "3F");

        assertEquals("alice attributes",
                MaskedOnly.refusedField(() -> guarding.addAssignment(new AssignmentValues(periodOfService, xHospital,
                        LocalDate.parse("2026-04-01"), null, null, null, null, null, null, null, null, null, desk,
                        null, null))));
        assertEquals("alice externalId",
                MaskedOnly.refusedField(() -> guarding.addAssignment(new AssignmentValues(periodOfService, xHospital,
                        LocalDate.parse("2026-04-01"), null, null, null, null, null, null, null, null, null, null,
                        externalId("A-1"), sourceSystem("hr")))));
        // A change of the first date of the details, and one of a later date.
        assertEquals("alice attributes", MaskedOnly.refusedField(() -> guarding.changeDetails(stored,
                new AssignmentValues(null, null, LocalDate.parse("2026-04-01"), null, null, null, null, null, null,
                null, null, null,
                        desk, null, null))));
        assertEquals("alice attributes", MaskedOnly.refusedField(() -> guarding.changeDetails(stored,
                new AssignmentValues(null, null, LocalDate.parse("2027-04-01"), null, null, null, null, null, null,
                null, null, null,
                        desk, null, null))));

        // A write that gives none of them passes, and so does a write of an assignment of another person.
        guarding.addAssignment(assignmentTo(xHospital, LocalDate.parse("2026-04-01")));
        guarding.changeDetails(stored, detailsFrom(LocalDate.parse("2027-04-01"), null, true));
        AssignmentId other = service.addAssignment(assignmentTo(yHospital,
                LocalDate.parse("2026-04-01"))).view().assignmentId();
        guarding.changeDetails(other, new AssignmentValues(null, null, LocalDate.parse("2026-04-01"), null, null, null,
                null, null,
                null, null, null, null, desk, null, null));
        assertEquals(desk, store.rowsOf(List.of(other)).getFirst().attributes());
    }
}
