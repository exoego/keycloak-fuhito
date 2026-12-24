package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ReportingLine.LineKind;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.externalId;
import static net.exoego.keycloak.fuhito.service.TestIds.externalIdRowId;
import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static net.exoego.keycloak.fuhito.service.TestIds.sourceSystem;
import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static net.exoego.keycloak.fuhito.service.TestIds.unitRoleId;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;

class UserRetirementTest {

    private static final PersonId BOSS = personId("boss");
    // Today is 2026-06-15 in Tokyo.
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T03:00:00Z"), ZoneId.of("Asia/Tokyo"));

    private final MemoryReportingLineStore lines = new MemoryReportingLineStore();
    private final MemoryAssignmentStore assignmentStore = new MemoryAssignmentStore();
    private final MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
    private final MemoryOrgUnitStore orgUnitStore = new MemoryOrgUnitStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final MemoryPersonStore people = MemoryPersonStore.anyUser();
    private final MemoryUnitRoleStore unitRoles = new MemoryUnitRoleStore();
    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private final EmploymentService periodsOfService =
            new EmploymentService(
                    new EmploymentStores(periodOfServiceStore, externalIds, assignmentStore, refItems, people, lines,
                            unitRoles),
                    new AnyEmployer());
    private final AssignmentService assignments =
            new AssignmentService(
                    new AssignmentStores(assignmentStore, externalIds, periodOfServiceStore, orgUnitStore, refItems,
                            lines));
    private final ReportingLineService lineService = new ReportingLineService(lines,
            new ReportingLineService.Sources(assignmentStore, periodOfServiceStore, orgUnitStore, refItems, id -> true,
                    people),
            CLOCK, OrgUnitAccess.ANY);
    private final UserRetirement retirement =
            new UserRetirement(
                    new RetirementStores(periodOfServiceStore, assignmentStore, lines, people, unitRoles, externalIds),
                    periodsOfService, assignments, CLOCK);

    private OrgUnitId unit;

    @BeforeEach
    void createAUnit() {
        unit = new OrgUnitService(
                new OrgUnitStores(orgUnitStore, externalIds, assignmentStore, refItems), CLOCK)
                .createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames("Unit"), null, null,
                LocalDate.parse("2010-04-01"), null, null,
                        null, null)).unit().id();
    }

    private PeriodOfServiceId employUser(String userId, LocalDate from, LocalDate to) {
        return employUser(userId, from, to, null);
    }

    private PeriodOfServiceId employUser(String userId, LocalDate from, LocalDate to, OrgUnitId employerId) {
        return periodsOfService.startPeriodOfService(new NewPeriodOfService(personId(userId), from, to, null, null,
                null, null, null, null, null, null, null, employerId)).periodOfService().id();
    }

    private AssignmentId assignFrom(PeriodOfServiceId periodOfServiceId, LocalDate from) {
        return assignments.addAssignment(new AssignmentValues(periodOfServiceId, unit, from, null, null, null, null,
                null, null, null, null, null, null, null, null)).view().assignmentId();
    }

    private static List<String> describeWrites(List<Write> written) {
        return written.stream()
                .map(w -> (w.isRemoval() ? "DELETE " : w.isCreation() ? "CREATE " : "UPDATE ") + w.resourceType() + " "
                        + w.resourceId())
                .toList();
    }

    private List<String> periodsOfServiceOf(String userId) {
        return periodOfServiceStore.findByUser(userId(userId)).stream()
                .map(e -> e.period().from() + " " + e.period().to()).toList();
    }

    private List<String> rowsOf(PeriodOfServiceId periodOfServiceId) {
        return assignmentStore.rowsOfPeriodOfService(periodOfServiceId).stream()
                .map(r -> r.period().from() + " " + r.period().to()).toList();
    }

    private List<String> allLines() {
        return lines.lines.stream()
                .map(l -> l.managerUserId() + " " + l.period().from() + " " + l.period().to()).sorted().toList();
    }

    @Test
    void endsWhatIsOpenTodayAndKeepsThePast() {
        PeriodOfServiceId past = employUser("alice", LocalDate.parse("2015-04-01"), LocalDate.parse("2020-04-01"));
        AssignmentId pastAssignment = assignFrom(past, LocalDate.parse("2015-04-01"));
        PeriodOfServiceId open = employUser("alice", LocalDate.parse("2022-04-01"), null);
        AssignmentId openAssignment = assignFrom(open, LocalDate.parse("2022-04-01"));
        periodsOfService.changeTerms(open,
                new TermsChange(LocalDate.parse("2024-04-01"), null, null, EmploymentStatus.ON_LEAVE, null, null));
        ReportingLineId openLine = lineService.addReportingLine(openAssignment, BOSS, LineKind.SOLID,
                LocalDate.parse("2022-04-01"), null).id();
        lineService.addReportingLine(pastAssignment, BOSS, LineKind.SOLID, LocalDate.parse("2015-04-01"), null);
        PeriodOfServiceId other = employUser("bob", LocalDate.parse("2022-04-01"), null);
        assignFrom(other, LocalDate.parse("2022-04-01"));

        List<Write> written = retirement.retireUser(userId("alice"));

        // The end of the period of service ends the assignment and its line too.
        assertEquals(List.of("UPDATE FUHITO_PERIOD_OF_SERVICE " + open, "UPDATE FUHITO_REPORTING_LINE " + openLine,
                "UPDATE FUHITO_ASSIGNMENT " + openAssignment), describeWrites(written));
        assertEquals(List.of("2015-04-01 2020-04-01", "2022-04-01 2026-06-15"), periodsOfServiceOf("alice"));
        assertEquals(List.of("2015-04-01 2020-04-01"), rowsOf(past));
        assertEquals(List.of("2022-04-01 2026-06-15"), rowsOf(open));
        assertEquals(2, periodOfServiceStore.termsOf(open).size());
        assertEquals("2026-06-15", periodOfServiceStore.termsOf(open).get(1).period().to().toString());
        assertEquals(List.of("boss 2015-04-01 2020-04-01", "boss 2022-04-01 2026-06-15"), allLines());
        assertEquals(List.of("2022-04-01 null"), periodsOfServiceOf("bob"));
        assertEquals(List.of("2022-04-01 null"), rowsOf(other));
    }

    @Test
    void aPeriodOfServiceThatEndsLaterEndsTodayAndOneThatNeverHeldIsRemoved() {
        PeriodOfServiceId fixed = employUser("alice", LocalDate.parse("2026-04-01"), LocalDate.parse("2027-04-01"));
        AssignmentId fixedAssignment = assignFrom(fixed, LocalDate.parse("2026-04-01"));
        PeriodOfServiceId startsToday = employUser("alice", LocalDate.parse("2026-06-15"), null, unitId("company-b"));
        AssignmentId todayAssignment = assignFrom(startsToday, LocalDate.parse("2026-06-15"));
        lineService.addReportingLine(todayAssignment, BOSS, LineKind.SOLID, LocalDate.parse("2026-06-15"), null);
        PeriodOfServiceId future = employUser("alice", LocalDate.parse("2027-04-01"), null);
        assignFrom(future, LocalDate.parse("2027-04-01"));

        List<Write> written = retirement.retireUser(userId("alice"));

        // Every write is for the change log, the removals too. The later period of service goes first.
        assertEquals(List.of("DELETE FUHITO_ASSIGNMENT", "DELETE FUHITO_PERIOD_OF_SERVICE " + future,
                "DELETE FUHITO_REPORTING_LINE", "DELETE FUHITO_ASSIGNMENT " + todayAssignment,
                "DELETE FUHITO_PERIOD_OF_SERVICE " + startsToday, "UPDATE FUHITO_PERIOD_OF_SERVICE " + fixed,
                "UPDATE FUHITO_ASSIGNMENT " + fixedAssignment),
                describeWrites(written).stream().map(w -> w.startsWith("DELETE FUHITO_ASSIGNMENT ")
                        && !w.endsWith(todayAssignment.value()) ? "DELETE FUHITO_ASSIGNMENT" : w)
                        .map(w -> w.startsWith("DELETE FUHITO_REPORTING_LINE") ? "DELETE FUHITO_REPORTING_LINE" : w)
                        .toList());
        assertEquals(List.of("2026-04-01 2026-06-15"), periodsOfServiceOf("alice"));
        assertEquals(1, assignmentStore.rows.size());
        assertEquals(1, periodOfServiceStore.terms.size());
        assertEquals(List.of(), allLines());
    }

    @Test
    void theEndOfAnOpenPeriodOfServiceGivesAWriteOfEachRecordThatItEndsOrRemoves() {
        PeriodOfServiceId open = employUser("alice", LocalDate.parse("2022-04-01"), null);
        AssignmentId assignment = assignFrom(open, LocalDate.parse("2022-04-01"));
        AssignmentId later = assignFrom(open, LocalDate.parse("2026-07-01"));
        ReportingLineId line = lineService.addReportingLine(assignment, BOSS, LineKind.SOLID,
                LocalDate.parse("2022-04-01"), null).id();
        ReportingLineId laterLine = lineService.addReportingLine(later, BOSS, LineKind.SOLID,
                LocalDate.parse("2026-07-01"), null).id();
        unitRoles.insertNew(new UnitRole(unitRoleId("role-1"), open, null, userId("alice"), unit, itemId("hr-contact"),
                false, ValidPeriod.startingAt(LocalDate.parse("2022-04-01")), 1));
        unitRoles.insertNew(new UnitRole(unitRoleId("role-2"), open, null, userId("alice"), unit, itemId("hr-contact"),
                false, ValidPeriod.startingAt(LocalDate.parse("2026-07-01")), 1));

        List<Write> written = retirement.retireUser(userId("alice"));

        // A removed record comes before the records that it refers to.
        assertEquals(List.of("UPDATE FUHITO_PERIOD_OF_SERVICE " + open,
                "DELETE FUHITO_UNIT_ROLE " + unitRoleId("role-2"), "UPDATE FUHITO_UNIT_ROLE " + unitRoleId("role-1"),
                "DELETE FUHITO_REPORTING_LINE " + laterLine, "UPDATE FUHITO_REPORTING_LINE " + line,
                "DELETE FUHITO_ASSIGNMENT " + later, "UPDATE FUHITO_ASSIGNMENT " + assignment),
                describeWrites(written));
        assertEquals(List.of("fuhito/periods-of-service/" + open + "/end", "fuhito/unit-roles/" + unitRoleId("role-2"),
                "fuhito/unit-roles/" + unitRoleId("role-1") + "/end", "fuhito/reporting-lines/" + laterLine,
                "fuhito/reporting-lines/" + line + "/end", "fuhito/assignments/" + later,
                "fuhito/assignments/" + assignment + "/end"), written.stream().map(Write::resourcePath).toList());
        assertEquals(List.of("2026-06-15"), unitRoles.findByPeriodOfService(open).stream()
                .map(role -> role.period().to().toString()).toList());
        assertEquals(List.of("2022-04-01 2026-06-15"), rowsOf(open));
    }

    @Test
    void aPeriodOfServiceThatNeverHeldGoesWithItsRolesItsIdsAndWhatContinuesIt() {
        PeriodOfServiceId joins = employUser("alice", LocalDate.parse("2026-07-01"), null);
        AssignmentId assignment = assignFrom(joins, LocalDate.parse("2026-07-01"));
        unitRoles.insertNew(new UnitRole(unitRoleId("role-1"), joins, null, userId("alice"), unit, itemId("hr-contact"),
                false, ValidPeriod.startingAt(LocalDate.parse("2026-07-01")), 1));
        externalIds.insertNew(new ExternalIdRow(externalIdRowId("x-1"),
                joins, sourceSystem("payroll"), externalId("P-1"), 1));
        externalIds.insertNew(new ExternalIdRow(externalIdRowId("x-2"),
                assignment, sourceSystem("payroll"), externalId("A-1"), 1));
        PeriodOfServiceId next = periodsOfService.transferService().transferPeriodOfService(joins,
                new TransferRequest(unitId("other"), LocalDate.parse("2026-10-01"), null, null))
                .started().periodOfService().id();

        List<Write> written = retirement.retireUser(userId("alice"));

        assertEquals(List.of(), periodsOfServiceOf("alice"));
        assertEquals(List.of(), unitRoles.findByPeriodOfService(joins));
        assertEquals(List.of(), unitRoles.findByPeriodOfService(next));
        assertEquals(List.of(), externalIds.rows);
        assertEquals(0, assignmentStore.rows.size());
        // The entries of the period of service and of the assignment stand for their IDs.
        List<String> known = List.of(next.value(), joins.value(), assignment.value(), unitRoleId("role-1").value());
        assertEquals(List.of("DELETE FUHITO_UNIT_ROLE", "DELETE FUHITO_ASSIGNMENT", "DELETE FUHITO_PERIOD_OF_SERVICE "
                + next, "DELETE FUHITO_UNIT_ROLE " + unitRoleId("role-1"), "DELETE FUHITO_ASSIGNMENT " + assignment,
                "DELETE FUHITO_PERIOD_OF_SERVICE " + joins), describeWrites(written).stream()
                .map(w -> known.contains(w.substring(w.lastIndexOf(' ') + 1)) ? w : w.substring(0, w.lastIndexOf(' ')))
                .toList());
    }

    @Test
    void aReasonThatWasStoredWithALaterEndStays() {
        refItems.insertItem(new RefItem(itemId("resignation"), RefKind.END_REASON,
                TestIds.anyRefItemCode("resignation"), ItemNames.localizedEnglish("Resignation"), 0, Map.of(), true));
        PeriodOfServiceId periodOfService = employUser("alice", LocalDate.parse("2020-04-01"), null);
        periodsOfService.endPeriodOfService(periodOfService, LocalDate.parse("2026-12-01"),
                TestCodes.endReasonCode("resignation"));

        retirement.retireUser(userId("alice"));

        PeriodOfServiceView ended = periodsOfService.getPeriodOfService(periodOfService);
        assertEquals("2026-06-15", ended.periodOfService().period().to().toString());
        assertEquals(TestCodes.endReasonCode("resignation"), ended.endReason());
    }

    @Test
    void theLinesToARemovedManagerEndToday() {
        PeriodOfServiceId periodOfService = employUser("alice", LocalDate.parse("2022-04-01"), null);
        AssignmentId assignment = assignFrom(periodOfService, LocalDate.parse("2022-04-01"));
        lineService.addReportingLine(assignment, BOSS, LineKind.SOLID, LocalDate.parse("2022-04-01"), null);
        lineService.addReportingLine(assignment, BOSS, LineKind.DOTTED, LocalDate.parse("2023-04-01"),
                LocalDate.parse("2024-04-01"));
        ReportingLine future = lineService.addReportingLine(assignment, BOSS, LineKind.DOTTED,
                LocalDate.parse("2027-04-01"), null);
        lineService.addReportingLine(assignment, personId("other"), LineKind.DOTTED, LocalDate.parse("2022-04-01"),
                null);

        assertEquals(List.of("UPDATE FUHITO_REPORTING_LINE", "DELETE FUHITO_REPORTING_LINE " + future.id()),
                describeWrites(retirement.retireUser(userId("boss"))).stream()
                        .map(w -> w.startsWith("UPDATE FUHITO_REPORTING_LINE") ? "UPDATE FUHITO_REPORTING_LINE" : w)
                        .toList());

        assertEquals(List.of("boss 2022-04-01 2026-06-15", "boss 2023-04-01 2024-04-01", "other 2022-04-01 null"),
                allLines());
        assertEquals(List.of(), lines.findByManager(BOSS).stream().filter(l -> l.id().equals(future.id())).toList());
        assertEquals(List.of("2022-04-01 null"), periodsOfServiceOf("alice"));
    }

    @Test
    void aUserWithNoDataChangesNothing() {
        employUser("alice", LocalDate.parse("2022-04-01"), null);

        assertEquals(List.of(), retirement.retireUser(userId("nobody")));
        assertEquals(List.of("2022-04-01 null"), periodsOfServiceOf("alice"));
    }
}
