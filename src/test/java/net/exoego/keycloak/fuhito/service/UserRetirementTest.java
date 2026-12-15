package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;

class UserRetirementTest {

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
            new EmploymentService(periodOfServiceStore, externalIds, assignmentStore, refItems, people, lines,
            unitRoles, new AnyEmployer());
    private final AssignmentService assignments =
            new AssignmentService(assignmentStore, externalIds, periodOfServiceStore, orgUnitStore, refItems, lines);
    private final ReportingLineService lineService = new ReportingLineService(lines,
            new ReportingLineService.Sources(assignmentStore, periodOfServiceStore, orgUnitStore, refItems, id -> true,
                    people),
            CLOCK);
    private final UserRetirement retirement =
            new UserRetirement(periodOfServiceStore, periodsOfService, assignmentStore, assignments, lines, people,
            unitRoles,
                    externalIds, CLOCK);

    private String unit;

    @BeforeEach
    void createAUnit() {
        unit = new OrgUnitService(orgUnitStore, externalIds, assignmentStore, refItems,
                CLOCK).createOrgUnit(new NewOrgUnit(null, "ja", jaNames("Unit"), null, null, "2010-04-01", null, null,
                        null, null)).unit().id();
    }

    private String employUser(String userId, String from, String to) {
        return employUser(userId, from, to, null);
    }

    private String employUser(String userId, String from, String to, String employerId) {
        return periodsOfService.startPeriodOfService(new NewPeriodOfService(userId, from, to, null, null, null, null,
                null, null, null, null, null, employerId)).periodOfService().id();
    }

    private String assignFrom(String periodOfServiceId, String from) {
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
        return periodOfServiceStore.findByUser(userId).stream()
                .map(e -> e.period().from() + " " + e.period().to()).toList();
    }

    private List<String> rowsOf(String periodOfServiceId) {
        return assignmentStore.rowsOfPeriodOfService(periodOfServiceId).stream()
                .map(r -> r.period().from() + " " + r.period().to()).toList();
    }

    private List<String> allLines() {
        return lines.lines.stream()
                .map(l -> l.managerUserId() + " " + l.period().from() + " " + l.period().to()).sorted().toList();
    }

    @Test
    void endsWhatIsOpenTodayAndKeepsThePast() {
        String past = employUser("alice", "2015-04-01", "2020-04-01");
        String pastAssignment = assignFrom(past, "2015-04-01");
        String open = employUser("alice", "2022-04-01", null);
        String openAssignment = assignFrom(open, "2022-04-01");
        periodsOfService.changeTerms(open, new TermsChange("2024-04-01", null, null, "ON_LEAVE", null, null));
        String openLine = lineService.addReportingLine(openAssignment, "boss", null, "2022-04-01", null).id();
        lineService.addReportingLine(pastAssignment, "boss", null, "2015-04-01", null);
        String other = employUser("bob", "2022-04-01", null);
        assignFrom(other, "2022-04-01");

        List<Write> written = retirement.retireUser("alice");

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
        String fixed = employUser("alice", "2026-04-01", "2027-04-01");
        String fixedAssignment = assignFrom(fixed, "2026-04-01");
        String startsToday = employUser("alice", "2026-06-15", null, "company-b");
        String todayAssignment = assignFrom(startsToday, "2026-06-15");
        lineService.addReportingLine(todayAssignment, "boss", null, "2026-06-15", null);
        String future = employUser("alice", "2027-04-01", null);
        assignFrom(future, "2027-04-01");

        List<Write> written = retirement.retireUser("alice");

        // Every write is for the change log, the removals too. The later period of service goes first.
        assertEquals(List.of("DELETE FUHITO_ASSIGNMENT", "DELETE FUHITO_PERIOD_OF_SERVICE " + future,
                "DELETE FUHITO_REPORTING_LINE", "DELETE FUHITO_ASSIGNMENT " + todayAssignment,
                "DELETE FUHITO_PERIOD_OF_SERVICE " + startsToday, "UPDATE FUHITO_PERIOD_OF_SERVICE " + fixed,
                "UPDATE FUHITO_ASSIGNMENT " + fixedAssignment),
                describeWrites(written).stream().map(w -> w.startsWith("DELETE FUHITO_ASSIGNMENT ")
                        && !w.endsWith(todayAssignment) ? "DELETE FUHITO_ASSIGNMENT" : w)
                        .map(w -> w.startsWith("DELETE FUHITO_REPORTING_LINE") ? "DELETE FUHITO_REPORTING_LINE" : w)
                        .toList());
        assertEquals(List.of("2026-04-01 2026-06-15"), periodsOfServiceOf("alice"));
        assertEquals(1, assignmentStore.rows.size());
        assertEquals(1, periodOfServiceStore.terms.size());
        assertEquals(List.of(), allLines());
    }

    @Test
    void theEndOfAnOpenPeriodOfServiceGivesAWriteOfEachRecordThatItEndsOrRemoves() {
        String open = employUser("alice", "2022-04-01", null);
        String assignment = assignFrom(open, "2022-04-01");
        String later = assignFrom(open, "2026-07-01");
        String line = lineService.addReportingLine(assignment, "boss", null, "2022-04-01", null).id();
        String laterLine = lineService.addReportingLine(later, "boss", null, "2026-07-01", null).id();
        unitRoles.insertNew(new UnitRole("role-1", open, null, "alice", unit, "hr-contact", false,
                ValidPeriod.startingAt(LocalDate.parse("2022-04-01")), 1));
        unitRoles.insertNew(new UnitRole("role-2", open, null, "alice", unit, "hr-contact", false,
                ValidPeriod.startingAt(LocalDate.parse("2026-07-01")), 1));

        List<Write> written = retirement.retireUser("alice");

        // A removed record comes before the records that it refers to.
        assertEquals(List.of("UPDATE FUHITO_PERIOD_OF_SERVICE " + open, "DELETE FUHITO_UNIT_ROLE role-2",
                "UPDATE FUHITO_UNIT_ROLE role-1", "DELETE FUHITO_REPORTING_LINE " + laterLine,
                "UPDATE FUHITO_REPORTING_LINE " + line, "DELETE FUHITO_ASSIGNMENT " + later,
                "UPDATE FUHITO_ASSIGNMENT " + assignment), describeWrites(written));
        assertEquals(List.of("fuhito/periods-of-service/" + open + "/end", "fuhito/unit-roles/role-2",
                "fuhito/unit-roles/role-1/end", "fuhito/reporting-lines/" + laterLine,
                "fuhito/reporting-lines/" + line + "/end", "fuhito/assignments/" + later,
                "fuhito/assignments/" + assignment + "/end"), written.stream().map(Write::resourcePath).toList());
        assertEquals(List.of("2026-06-15"), unitRoles.findByPeriodOfService(open).stream()
                .map(role -> role.period().to().toString()).toList());
        assertEquals(List.of("2022-04-01 2026-06-15"), rowsOf(open));
    }

    @Test
    void aPeriodOfServiceThatNeverHeldGoesWithItsRolesItsIdsAndWhatContinuesIt() {
        String joins = employUser("alice", "2026-07-01", null);
        String assignment = assignFrom(joins, "2026-07-01");
        unitRoles.insertNew(new UnitRole("role-1", joins, null, "alice", unit, "hr-contact", false,
                ValidPeriod.startingAt(LocalDate.parse("2026-07-01")), 1));
        externalIds.insertNew(new ExternalId("x-1", ExternalId.ResourceKind.PERIOD_OF_SERVICE, joins, "payroll", "P-1",
                1));
        externalIds.insertNew(new ExternalId("x-2", ExternalId.ResourceKind.ASSIGNMENT, assignment, "payroll", "A-1",
                1));
        String next = periodsOfService.transferService().transferPeriodOfService(joins,
                new TransferRequest("other", "2026-10-01", null, null))
                .started().periodOfService().id();

        List<Write> written = retirement.retireUser("alice");

        assertEquals(List.of(), periodsOfServiceOf("alice"));
        assertEquals(List.of(), unitRoles.findByPeriodOfService(joins));
        assertEquals(List.of(), unitRoles.findByPeriodOfService(next));
        assertEquals(List.of(), externalIds.rows);
        assertEquals(0, assignmentStore.rows.size());
        // The entries of the period of service and of the assignment stand for their IDs.
        List<String> known = List.of(next, joins, assignment, "role-1");
        assertEquals(List.of("DELETE FUHITO_UNIT_ROLE", "DELETE FUHITO_ASSIGNMENT", "DELETE FUHITO_PERIOD_OF_SERVICE "
                + next, "DELETE FUHITO_UNIT_ROLE role-1", "DELETE FUHITO_ASSIGNMENT " + assignment,
                "DELETE FUHITO_PERIOD_OF_SERVICE " + joins), describeWrites(written).stream()
                .map(w -> known.contains(w.substring(w.lastIndexOf(' ') + 1)) ? w : w.substring(0, w.lastIndexOf(' ')))
                .toList());
    }

    @Test
    void aReasonThatWasStoredWithALaterEndStays() {
        refItems.insertItem(new RefItem("resignation", RefKind.END_REASON, "resignation",
                ItemNames.localizedEnglish("Resignation"), 0, Map.of(), true));
        String periodOfService = employUser("alice", "2020-04-01", null);
        periodsOfService.endPeriodOfService(periodOfService, "2026-12-01", "resignation");

        retirement.retireUser("alice");

        PeriodOfServiceView ended = periodsOfService.getPeriodOfService(periodOfService);
        assertEquals("2026-06-15", ended.periodOfService().period().to().toString());
        assertEquals("resignation", ended.endReason());
    }

    @Test
    void theLinesToARemovedManagerEndToday() {
        String periodOfService = employUser("alice", "2022-04-01", null);
        String assignment = assignFrom(periodOfService, "2022-04-01");
        lineService.addReportingLine(assignment, "boss", "SOLID", "2022-04-01", null);
        lineService.addReportingLine(assignment, "boss", "DOTTED", "2023-04-01", "2024-04-01");
        ReportingLine future = lineService.addReportingLine(assignment, "boss", "DOTTED", "2027-04-01", null);
        lineService.addReportingLine(assignment, "other", "DOTTED", "2022-04-01", null);

        assertEquals(List.of("UPDATE FUHITO_REPORTING_LINE", "DELETE FUHITO_REPORTING_LINE " + future.id()),
                describeWrites(retirement.retireUser("boss")).stream()
                        .map(w -> w.startsWith("UPDATE FUHITO_REPORTING_LINE") ? "UPDATE FUHITO_REPORTING_LINE" : w)
                        .toList());

        assertEquals(List.of("boss 2022-04-01 2026-06-15", "boss 2023-04-01 2024-04-01", "other 2022-04-01 null"),
                allLines());
        assertEquals(List.of(), lines.findByManager("boss").stream().filter(l -> l.id().equals(future.id())).toList());
        assertEquals(List.of("2022-04-01 null"), periodsOfServiceOf("alice"));
    }

    @Test
    void aUserWithNoDataChangesNothing() {
        employUser("alice", "2022-04-01", null);

        assertEquals(List.of(), retirement.retireUser("nobody"));
        assertEquals(List.of("2022-04-01 null"), periodsOfServiceOf("alice"));
    }
}
