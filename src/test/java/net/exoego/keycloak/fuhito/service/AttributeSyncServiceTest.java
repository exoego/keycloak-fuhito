package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.service.SyncReport.Failed;
import net.exoego.keycloak.fuhito.service.SyncReport.Unmatched;
import net.exoego.keycloak.fuhito.store.UserAttributeSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.TestIds.lineId;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static net.exoego.keycloak.fuhito.service.TestIds.sourceSystem;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AttributeSyncServiceTest {

    private static final PersonId ALICE = personId("alice");
    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");

    private Clock clock = Clock.fixed(Instant.parse("2026-06-15T03:00:00Z"), TOKYO);
    private boolean enabled = true;
    private List<String> editable = List.of();
    private final Map<String, UserAttributeSource.Values> attributes = new LinkedHashMap<>();
    // Users that a user storage provider holds. The API of Keycloak finds them, and its tables do not.
    private final Set<String> federated = new HashSet<>();
    private final List<Collection<String>> usersAsked = new ArrayList<>();
    private final UserAttributeSource source = new UserAttributeSource() {
        @Override
        public Set<UserId> usersAmong(Collection<UserId> userIds) {
            usersAsked.add(userIds.stream().map(UserId::value).toList());
            return userIds.stream().filter(id -> attributes.containsKey(id.value())).collect(Collectors.toSet());
        }

        @Override
        public Settings syncSettings() {
            return Settings.ofEachField(enabled, SyncField::settingName, null);
        }

        @Override
        public List<String> editableByUsers(Settings settings) {
            return editable;
        }

        @Override
        public List<Values> usersWithDepartment(Settings settings) {
            return attributes.values().stream().filter(v -> v.department() != null).toList();
        }
    };
    private final MemoryReportingLineStore lineStore = new MemoryReportingLineStore();
    private final MemoryAssignmentStore assignmentStore = new MemoryAssignmentStore();
    private final MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
    private final MemoryOrgUnitStore orgUnitStore = new MemoryOrgUnitStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();

    private OrgUnitId medicine;
    private OrgUnitId surgery;

    @BeforeEach
    void createUnitsAndTitles() {
        OrgUnitService orgUnits = new OrgUnitService(
                new OrgUnitStores(orgUnitStore, externalIds, assignmentStore, refItems), clock);
        OrgUnitId hospital = orgUnits.createOrgUnit(newUnit("hospital", "Hospital", null)).unit().id();
        medicine = orgUnits.createOrgUnit(newUnit("med", "Internal Medicine", hospital)).unit().id();
        surgery = orgUnits.createOrgUnit(newUnit(null, "Surgery", hospital)).unit().id();
        orgUnits.createOrgUnit(newUnit(null, "Office", hospital));
        orgUnits.createOrgUnit(newUnit(null, "Office", medicine));
        refItems.insertItem(new RefItem(itemId("t1"), RefKind.JOB_TITLE, TestIds.anyRefItemCode("director"),
                ItemNames.localizedEnglish("Director"), 0, Map.of(), true));
        refItems.insertItem(new RefItem(itemId("t2"), RefKind.JOB_TITLE, TestIds.anyRefItemCode("staff"),
                ItemNames.localizedEnglish("Staff"), 0, Map.of(), true));
    }

    private static NewOrgUnit newUnit(String code, String name, OrgUnitId parentId) {
        return new NewOrgUnit(TestIds.orgUnitCode(code), TestIds.languageOf("ja"), jaNames(name), null, parentId,
                LocalDate.parse("2020-04-01"), null, null, null, null);
    }

    private void setAttributes(String userId, String department, String title, String manager, String employeeNumber) {
        attributes.put(userId, new UserAttributeSource.Values(userId(userId), department, title, userId(manager),
                employeeNumber));
    }

    private final MemoryPersonStore people = MemoryPersonStore.anyUser();

    private MaskedPeople masked = MaskedPeople.NONE;
    private ErasedUsers erased = ErasedUsers.NONE;

    private Guards newGuards() {
        return new Guards(SourceAccess.ANY, OrgUnitAccess.ANY, masked, RemovedIds.NONE, erased);
    }

    private EmploymentService periodsOfService() {
        return new EmploymentService(
                new EmploymentStores(periodOfServiceStore, externalIds, assignmentStore, refItems, people, lineStore,
                        new MemoryUnitRoleStore()),
                new AnyEmployer()).withGuards(newGuards());
    }

    private AssignmentService assignmentService() {
        return new AssignmentService(
                new AssignmentStores(assignmentStore, externalIds, periodOfServiceStore, orgUnitStore, refItems,
                        lineStore));
    }

    private BusinessDay.Rule rule;

    private SyncReport runSync() {
        return new AttributeSyncService(newSources(), todayRule()).runSync();
    }

    private Today todayRule() {
        return rule == null ? Today.ofClock(clock) : new UnitDays(orgUnitStore, rule, clock);
    }

    private boolean isKnown(UserId userId) {
        return attributes.containsKey(userId.value()) || federated.contains(userId.value());
    }

    private SyncWork.Sources newSources() {
        ReportingLineService lineService = new ReportingLineService(lineStore, new ReportingLineService.Sources(
                assignmentStore, periodOfServiceStore, orgUnitStore, refItems, this::isKnown, people), clock,
                OrgUnitAccess.ANY);
        return new SyncWork.Sources(source, this::isKnown,
                orgUnitStore, refItems, periodOfServiceStore, periodsOfService(), assignmentStore, assignmentService(),
                lineStore,
                lineService,
                new PersonService(people, externalIds, this::isKnown, id -> false).withGuards(newGuards()));
    }

    @Test
    void aRunWorksInPiecesOfUsersAndEachPieceRecordsItsOwnWrites() {
        for (int i = 0; i < 250; i++) {
            setAttributes("user-" + i, "med", null, null, null);
        }
        List<Integer> writesOfPieces = new ArrayList<>();
        SyncWork work = new SyncWork() {
            @Override
            public <T> T inNewTransaction(Function<SyncWork.Parts, T> piece) {
                List<ImportReport.Write> writes = new ArrayList<>();
                T result = piece.apply(new SyncWork.Parts(newSources(), todayRule(), writes::add));
                writesOfPieces.add(writes.size());
                return result;
            }
        };

        SyncReport report = new AttributeSyncService(work).runSync();

        assertEquals(250, report.assignmentsAdded());
        assertEquals(List.of(), report.writes());
        // One piece reads. Then 100, 100, and 50 users each write a person, a period of service, and an assignment.
        assertEquals(List.of(0, 300, 300, 150), writesOfPieces);

        // The users lose their department. The assignments end in pieces too.
        attributes.clear();
        writesOfPieces.clear();
        nextDay();
        assertEquals(250, new AttributeSyncService(work).runSync().assignmentsEnded());
        assertEquals(List.of(0, 100, 100, 50), writesOfPieces);
    }

    private void nextDay() {
        clock = Clock.offset(clock, Duration.ofDays(1));
    }

    // Runs each piece as a database would run a transaction. A piece that fails leaves no write behind.
    private final class Transactions implements SyncWork {

        private int count;
        private int realmGoneAfter = Integer.MAX_VALUE;
        private Predicate<ImportReport.Write> rejected = write -> false;
        private Optional<String> stopped = Optional.empty();

        @Override
        public Optional<String> codeOfStopped(UserId userId, RuntimeException error) {
            return stopped;
        }

        @Override
        public <T> T inNewTransaction(Function<SyncWork.Parts, T> piece) {
            count++;
            if (count > realmGoneAfter) {
                throw FuhitoException.notFound("realm.not_found", Map.of("id", "removed"));
            }
            Map<PeriodOfServiceId,
                    PeriodOfService> periodsOfService = new LinkedHashMap<>(periodOfServiceStore.periodsOfService);
            List<Assignment> rows = List.copyOf(assignmentStore.rows);
            List<ReportingLine> lines = List.copyOf(lineStore.lines);
            try {
                return piece.apply(new SyncWork.Parts(newSources(), todayRule(), write -> {
                    if (rejected.test(write)) {
                        throw new IllegalStateException("The database rejected the write.");
                    }
                }));
            } catch (RuntimeException e) {
                periodOfServiceStore.periodsOfService.clear();
                periodOfServiceStore.periodsOfService.putAll(periodsOfService);
                assignmentStore.rows.clear();
                assignmentStore.rows.addAll(rows);
                lineStore.lines.clear();
                lineStore.lines.addAll(lines);
                throw e;
            }
        }
    }

    @Test
    void aUserThatFailsStopsNoOtherUserOfThePiece() {
        setAttributes("alice", "med", null, null, null);
        setAttributes("bob", "med", null, null, null);
        setAttributes("carol", "med", null, null, null);
        runSync();
        AssignmentId ofBob = assignmentStore
                .rowsOfPeriodOfService(periodOfServiceStore.findByUser(userId("bob")).getFirst().id())
                .getFirst().assignmentId();
        // Someone plans a new title for bob from July. The sync cannot end the assignment before that change.
        assignmentService().changeDetails(ofBob, new AssignmentValues(null, null, LocalDate.parse("2026-07-01"), null,
                TestCodes.jobTitleCode("director"), null,
                null, null, true, false, null, null, null, null, null));
        List<String> bobBefore = assignmentsOf("bob");
        nextDay();
        setAttributes("alice", "Surgery", null, null, null);
        setAttributes("bob", "Surgery", null, null, null);
        setAttributes("carol", "Surgery", null, null, null);
        Transactions work = new Transactions();

        SyncReport report = new AttributeSyncService(work).runSync();

        assertEquals(List.of(new Failed("bob", "assignment.later_changes_exist")), report.failed());
        assertEquals(2, report.assignmentsMoved());
        for (String user : List.of("alice", "carol")) {
            assertEquals(List.of("Internal Medicine 2026-06-15 2026-06-16 - primary",
                    "Surgery 2026-06-16 null - primary"), assignmentsOf(user));
        }
        assertEquals(bobBefore, assignmentsOf("bob"));
        // The plan, the piece that failed, and then each user of that piece alone.
        assertEquals(5, work.count);
    }

    @Test
    void aUserWhosePersonWasErasedIsReportedAndThePieceGoesOn() {
        erased = userId("bob")::equals;
        setAttributes("alice", "med", null, null, null);
        setAttributes("bob", "med", null, null, null);
        setAttributes("carol", "med", null, null, null);
        Transactions work = new Transactions();

        SyncReport report = new AttributeSyncService(work).runSync();

        assertEquals(List.of(new Failed("bob", "person.user_erased")), report.failed());
        assertEquals(2, report.assignmentsAdded());
        assertEquals(List.of(), periodOfServiceStore.findByUser(userId("bob")));
        assertEquals(Optional.empty(), people.findByUser(userId("bob")));
        // The plan, and one piece. No user of the piece runs a second time.
        assertEquals(2, work.count);

        // The user is allowed again.
        erased = ErasedUsers.NONE;
        SyncReport again = new AttributeSyncService(work).runSync();

        assertEquals(List.of(), again.failed());
        assertEquals(1, again.assignmentsAdded());
    }

    @Test
    void aRealmThatIsGoneEndsTheRunAndNoUserRunsAgainOnItsOwn() {
        setAttributes("alice", "med", null, null, null);
        setAttributes("bob", "med", null, null, null);
        Transactions work = new Transactions();
        work.realmGoneAfter = 1;

        FuhitoException e = assertThrows(FuhitoException.class, () -> new AttributeSyncService(work).runSync());

        assertEquals("realm.not_found", e.errorCode());
        // The plan, and the piece that found the realm gone.
        assertEquals(2, work.count);
    }

    @Test
    void anErrorOfTheDatabaseUndoesTheUserAndTheNextRunTriesThemAgain() {
        setAttributes("alice", "med", null, null, null);
        setAttributes("bob", "med", null, null, null);
        setAttributes("carol", "med", null, null, null);
        runSync();
        nextDay();
        attributes.clear();
        Transactions work = new Transactions();
        work.rejected = write -> write instanceof AssignmentWrite ended
                && userId("bob").equals(ended.state().userId());

        SyncReport report = new AttributeSyncService(work).runSync();

        assertEquals(List.of(new Failed("bob", "internal")), report.failed());
        assertEquals(2, report.assignmentsEnded());
        assertEquals(List.of("Internal Medicine 2026-06-15 2026-06-16 - primary"), assignmentsOf("alice"));
        assertEquals(List.of("Internal Medicine 2026-06-15 null - primary"), assignmentsOf("bob"));

        work.rejected = write -> false;
        SyncReport again = new AttributeSyncService(work).runSync();

        assertEquals(List.of(), again.failed());
        assertEquals(1, again.assignmentsEnded());
        assertEquals(List.of("Internal Medicine 2026-06-15 2026-06-16 - primary"), assignmentsOf("bob"));
    }

    @Test
    void aUserWhoseStatementTheDatabaseStoppedGetsTheCodeOfTheWork() {
        setAttributes("alice", "med", null, null, null);
        setAttributes("bob", "med", null, null, null);
        runSync();
        nextDay();
        attributes.clear();
        Transactions work = new Transactions();
        work.rejected = write -> write instanceof AssignmentWrite ended
                && userId("bob").equals(ended.state().userId());
        work.stopped = Optional.of("write.aborted");

        SyncReport report = new AttributeSyncService(work).runSync();

        assertEquals(List.of(new Failed("bob", "write.aborted")), report.failed());
        assertEquals(1, report.assignmentsEnded());
    }

    private List<String> assignmentsOf(String userId) {
        List<String> result = new ArrayList<>();
        periodOfServiceStore.findByUser(userId(userId)).forEach(e -> assignmentStore.rowsOfPeriodOfService(e.id())
                .forEach(row -> result.add(unitName(row) + " " + row.period().from() + " " + row.period().to() + " "
                        + (row.jobTitleId() == null ? "-" : refItems.findById(row.jobTitleId()).orElseThrow().code())
                        + (row.primary() ? " primary" : ""))));
        return result;
    }

    private String unitName(Assignment row) {
        return orgUnitStore.versionsOf(row.orgUnitId()).getFirst().names().primaryValue().name();
    }

    private List<String> managersOf(String userId) {
        List<String> result = new ArrayList<>();
        periodOfServiceStore.findByUser(userId(userId)).forEach(e -> assignmentStore.rowsOfPeriodOfService(e.id())
                .forEach(row -> lineStore.findByAssignment(row.assignmentId()).forEach(line -> {
                    String entry = line.managerUserId() + " " + line.period().from() + " " + line.period().to();
                    if (!result.contains(entry)) {
                        result.add(entry);
                    }
                })));
        return result;
    }

    @Test
    void buildsAPeriodOfServiceAnAssignmentAndAReportingLine() {
        setAttributes("boss", "med", "Director", null, "E-001");
        setAttributes("alice", "Internal Medicine", "staff", "boss", "E-002");

        SyncReport report = runSync();

        assertEquals(2, report.users());
        assertEquals(2, report.periodsOfServiceStarted());
        assertEquals(2, report.assignmentsAdded());
        assertEquals(1, report.reportingLinesChanged());
        assertEquals(List.of(), report.unmatched());
        assertEquals(List.of("Internal Medicine 2026-06-15 null director primary"), assignmentsOf("boss"));
        assertEquals(List.of("Internal Medicine 2026-06-15 null staff primary"), assignmentsOf("alice"));
        assertEquals(List.of("boss 2026-06-15 null"), managersOf("alice"));
        var periodOfService = periodOfServiceStore.findByUser(userId("alice")).getFirst();
        assertEquals(TestIds.staffNumber("E-002"), periodOfService.staffNumber());
        assertEquals(sourceSystem("scim"), periodOfService.source());
        assertEquals(List.of(),
                externalIds.ofResource(periodOfService.id()));
        assertEquals(List.of("FUHITO_PERSON", "FUHITO_PERIOD_OF_SERVICE", "FUHITO_ASSIGNMENT", "FUHITO_PERSON",
                        "FUHITO_PERIOD_OF_SERVICE", "FUHITO_ASSIGNMENT", "FUHITO_REPORTING_LINE"),
                report.writes().stream().map(write -> write.resourceType().name()).toList());
    }

    @Test
    void aPersonWithNoUserKeepsTheirAssignmentAndStopsNoOne() {
        setAttributes("boss", "med", "director", null, null);
        setAttributes("alice", "med", null, "boss", null);
        runSync();
        var periodOfService = periodOfServiceStore.findByUser(userId("alice")).getFirst();
        // The person of alice lost the link to the Keycloak user.
        periodOfServiceStore.periodsOfService.put(periodOfService.id(), new PeriodOfService(periodOfService.id(),
                periodOfService.employmentId(), periodOfService.personId(), null, periodOfService.employer(),
                periodOfService.period(), periodOfService.staffNumber(), periodOfService.endReasonId(),
                periodOfService.source(), periodOfService.continuesPeriodOfServiceId(), 1));

        SyncReport again = runSync();

        assertEquals(2, again.users());
        assertEquals(1, assignmentStore.rowsOfPeriodOfService(periodOfService.id()).size());
    }

    @Test
    void aUserWhosePeriodOfServiceEndedGetsANewOneWhenTheyComeBack() {
        setAttributes("alice", "med", null, null, "E-002");
        runSync();
        PeriodOfService first = periodOfServiceStore.findByUser(userId("alice")).getFirst();
        // Alice leaves on June 16 and comes back on June 17.
        nextDay();
        periodsOfService().endPeriodOfService(first.id(), LocalDate.parse("2026-06-16"), null);
        nextDay();

        SyncReport back = runSync();

        assertEquals(1, back.periodsOfServiceStarted());
        assertEquals(1, back.assignmentsAdded());
        List<PeriodOfService> both = periodOfServiceStore.findByUser(userId("alice"));
        assertEquals(List.of(new ValidPeriod(LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 16)),
                ValidPeriod.startingAt(LocalDate.of(2026, 6, 17))), both.stream().map(PeriodOfService::period).toList(
                ));
        PeriodOfService second = both.getLast();
        assertEquals(TestIds.staffNumber("E-002"), second.staffNumber());
        assertEquals(sourceSystem("scim"), second.source());
        assertNull(second.continuesPeriodOfServiceId());
        assertEquals(List.of("Internal Medicine 2026-06-15 2026-06-16 - primary",
                "Internal Medicine 2026-06-17 null - primary"), assignmentsOf("alice"));
    }

    @Test
    void aUserWhosePersonLostTheLinkGetsANewPersonWhenTheyComeBack() {
        setAttributes("alice", "med", null, null, null);
        runSync();
        PeriodOfService first = periodOfServiceStore.findByUser(userId("alice")).getFirst();
        // The person of alice loses the link to the Keycloak user.
        Person person = people.findById(first.personId()).orElseThrow();
        people.updateExisting(new Person(person.id(), null, person.names(), person.attributes(), person.source(), 1));
        periodOfServiceStore.periodsOfService.put(first.id(), new PeriodOfService(first.id(), first.employmentId(),
                first.personId(), null, first.employer(), first.period(), first.staffNumber(), first.endReasonId(),
                first.source(), first.continuesPeriodOfServiceId(), 1));
        nextDay();

        SyncReport back = runSync();

        assertEquals(1, back.periodsOfServiceStarted());
        PeriodOfService second = periodOfServiceStore.findByUser(userId("alice")).getFirst();
        assertNotEquals(first.personId(), second.personId());
        assertEquals(List.of("Internal Medicine 2026-06-16 null - primary"), assignmentsOf("alice"));
        // The old person keeps what the sync gave them.
        assertEquals(List.of(new ValidPeriod(LocalDate.of(2026, 6, 15), null)),
                assignmentStore.rowsOfPeriodOfService(first.id()).stream().map(Assignment::period).toList());
    }

    @Test
    void aSecondRunWithNoChangeDoesNothing() {
        setAttributes("boss", "med", "director", null, null);
        setAttributes("alice", "med", null, "boss", null);
        runSync();

        SyncReport again = runSync();

        assertEquals(new SyncReport(2, 0, 0, 0, 0, 0, 0, List.of(), List.of(), List.of()), again);
    }

    @Test
    void followsANewDepartmentANewTitleAndANewManagerOnALaterDay() {
        setAttributes("boss", "med", null, null, null);
        setAttributes("chief", "Surgery", null, null, null);
        setAttributes("alice", "med", "staff", "boss", null);
        runSync();
        nextDay();
        setAttributes("alice", "Surgery", "staff", "chief", null);
        setAttributes("boss", "med", "director", null, null);

        SyncReport report = runSync();

        assertEquals(1, report.assignmentsMoved());
        assertEquals(1, report.assignmentsChanged());
        assertEquals(1, report.reportingLinesChanged());
        assertEquals(0, report.periodsOfServiceStarted());
        assertEquals(List.of("Internal Medicine 2026-06-15 2026-06-16 staff primary",
                "Surgery 2026-06-16 null staff primary"), assignmentsOf("alice"));
        assertEquals(List.of("Internal Medicine 2026-06-15 2026-06-16 - primary",
                "Internal Medicine 2026-06-16 null director primary"), assignmentsOf("boss"));
        // The line to the old manager ended with the old assignment.
        assertEquals(List.of("boss 2026-06-15 2026-06-16", "chief 2026-06-16 null"), managersOf("alice"));
    }

    @Test
    void aNewTitleKeepsTheWorkLocationAndTheCostCenterOfTheAssignment() {
        refItems.insertItem(new RefItem(itemId("home"), RefKind.WORK_LOCATION, TestIds.anyRefItemCode("home"),
                ItemNames.localizedEnglish("Home"), 0, Map.of(), true));
        refItems.insertItem(new RefItem(itemId("cc"), RefKind.COST_CENTER, TestIds.anyRefItemCode("cc"),
                ItemNames.localizedEnglish("CC"), 0, Map.of(), true));
        setAttributes("boss", "med", null, null, null);
        runSync();
        Assignment row = assignmentStore.rowsOfPeriodOfService(
                periodOfServiceStore.findByUser(userId("boss")).getFirst().id()).getFirst();
        assignmentService().changeDetails(row.assignmentId(), new AssignmentValues(null, null,
                row.period().from(), null, null, null, null, TestCodes.workLocationCode("home"),
                TestCodes.costCenterCode("cc"), row.head(), row.primary(), false,
                null, null, null, null, null));
        nextDay();
        setAttributes("boss", "med", "director", null, null);

        runSync();

        Assignment last = assignmentStore.rowsOf(row.assignmentId()).getLast();
        assertEquals(itemId("t1"), last.jobTitleId());
        assertEquals(itemId("home"), last.workLocationId());
        assertEquals(itemId("cc"), last.costCenterId());
    }

    @Test
    void aChangeOnTheSameDayLeavesNoTrace() {
        setAttributes("boss", "med", null, null, null);
        setAttributes("chief", "Surgery", null, null, null);
        setAttributes("alice", "med", null, "boss", null);
        runSync();
        setAttributes("alice", "Surgery", null, "chief", null);

        SyncReport moved = runSync();

        assertEquals(List.of("Surgery 2026-06-15 null - primary"), assignmentsOf("alice"));
        assertEquals(List.of("chief 2026-06-15 null"), managersOf("alice"));
        // Every write is in the change log, the removals too.
        assertEquals(List.of("DELETE FUHITO_REPORTING_LINE", "DELETE FUHITO_ASSIGNMENT", "CREATE FUHITO_ASSIGNMENT",
                "CREATE FUHITO_REPORTING_LINE"), moved.writes().stream()
                .map(w -> (w.isRemoval() ? "DELETE" : w.isCreation() ? "CREATE" : "UPDATE") + " " + w.resourceType())
                .toList());

        setAttributes("alice", "Surgery", null, "boss", null);
        runSync();
        assertEquals(List.of("boss 2026-06-15 null"), managersOf("alice"));
        setAttributes("alice", "Surgery", null, null, null);
        assertEquals(1, runSync().reportingLinesChanged());
        assertEquals(List.of(), managersOf("alice"));
    }

    @Test
    void aRemovedDepartmentEndsTheAssignmentAndARemovedManagerEndsTheLine() {
        setAttributes("boss", "med", null, null, null);
        setAttributes("alice", "med", null, "boss", null);
        setAttributes("bob", "med", null, "boss", null);
        runSync();
        nextDay();
        setAttributes("alice", null, null, "boss", null);
        setAttributes("bob", "med", null, null, null);

        SyncReport report = runSync();

        assertEquals(1, report.assignmentsEnded());
        assertEquals(1, report.reportingLinesChanged());
        assertEquals(List.of("Internal Medicine 2026-06-15 2026-06-16 - primary"), assignmentsOf("alice"));
        assertEquals(List.of("boss 2026-06-15 2026-06-16"), managersOf("alice"));
        assertEquals(List.of("boss 2026-06-15 2026-06-16"), managersOf("bob"));
        assertEquals(List.of("Internal Medicine 2026-06-15 null - primary"), assignmentsOf("bob"));
        // The line of alice that the end of her assignment ended gets a write too.
        assertEquals(List.of("FUHITO_ASSIGNMENT /end", "FUHITO_REPORTING_LINE /end", "FUHITO_REPORTING_LINE /end"),
                report.writes().stream()
                        .map(write -> write.resourceType() + " "
                                + write.resourcePath().substring(write.resourcePath().lastIndexOf('/')))
                        .sorted()
                        .toList());
    }

    @Test
    void asksForTheManagersOfAPieceAtOnceAndFindsOneThatOnlyTheApiKnows() {
        federated.add("ldap-boss");
        setAttributes("boss", "med", null, null, null);
        setAttributes("alice", "med", null, "boss", null);
        setAttributes("bob", "med", null, "ldap-boss", null);

        SyncReport report = runSync();

        assertEquals(List.of(), report.unmatched());
        assertEquals(2, report.reportingLinesChanged());
        assertEquals(List.of("ldap-boss 2026-06-15 null"), managersOf("bob"));
        assertEquals(1, usersAsked.size());
        assertEquals(Set.of("boss", "ldap-boss"), Set.copyOf(usersAsked.getFirst()));
    }

    @Test
    void reportsWhatMatchesNothingAndSkipsOnlyThatPart() {
        setAttributes("alice", "Radiology", null, null, null);
        setAttributes("bob", "Office", null, null, null);
        setAttributes("carol", "med", "Wizard", "nobody", null);
        setAttributes("dave", "med", null, "dave", null);

        SyncReport report = runSync();

        assertEquals(List.of(
                new Unmatched("alice", "department", "Radiology", "unknown"),
                new Unmatched("bob", "department", "Office", "ambiguous"),
                new Unmatched("carol", "title", "Wizard", "unknown"),
                new Unmatched("carol", "manager", "nobody", "unknown"),
                new Unmatched("dave", "manager", "dave", "unknown")), report.unmatched());
        assertEquals(List.of(), assignmentsOf("alice"));
        assertEquals(List.of(), assignmentsOf("bob"));
        assertEquals(List.of("Internal Medicine 2026-06-15 null - primary"), assignmentsOf("carol"));
        assertEquals(List.of(), managersOf("carol"));
        assertEquals(2, report.assignmentsAdded());
    }

    @Test
    void anOrgUnitThatClosesLaterEndsTheAssignmentOnTheSameDate() {
        OrgUnitService orgUnits = new OrgUnitService(
                new OrgUnitStores(orgUnitStore, externalIds, assignmentStore, refItems), clock);
        OrgUnitId clinic = orgUnits.createOrgUnit(newUnit("clinic", "Clinic", null)).unit().id();
        orgUnits.endOrgUnit(clinic, LocalDate.parse("2026-07-01"));
        setAttributes("alice", "clinic", null, "bob", null);
        setAttributes("bob", "med", null, null, null);
        setAttributes("carol", "clinic", null, null, null);
        setAttributes("dave", "clinic", null, null, null);
        periodsOfService().startPeriodOfService(new NewPeriodOfService(personId("carol"), LocalDate.parse("2020-04-01"),
                LocalDate.parse("2026-06-20"), null, null,
                null, null, null, null, null, null));
        periodsOfService().startPeriodOfService(new NewPeriodOfService(personId("dave"), LocalDate.parse("2020-04-01"),
                LocalDate.parse("2027-04-01"), null, null,
                null, null, null, null, null, null));
        runSync();
        nextDay();
        setAttributes("bob", "clinic", null, null, null);

        SyncReport moved = runSync();

        assertEquals(List.of(), moved.failed());
        assertEquals(1, moved.assignmentsMoved());
        assertEquals(List.of("Clinic 2026-06-15 2026-07-01 - primary"), assignmentsOf("alice"));
        assertEquals(List.of("bob 2026-06-15 2026-07-01"), managersOf("alice"));
        assertEquals(List.of("Internal Medicine 2026-06-15 2026-06-16 - primary",
                "Clinic 2026-06-16 2026-07-01 - primary"), assignmentsOf("bob"));
        // A period of service that ends first ends the assignment.
        assertEquals(List.of("Clinic 2026-06-15 2026-06-20 - primary"), assignmentsOf("carol"));
        assertEquals(List.of("Clinic 2026-06-15 2026-07-01 - primary"), assignmentsOf("dave"));

        // The unit closed, and the department still names it. That name matches nothing now.
        clock = Clock.offset(clock, Duration.ofDays(15));
        SyncReport closed = runSync();

        assertEquals(new SyncReport(4, 0, 0, 0, 0, 0, 0, Stream.of("alice", "bob", "carol", "dave")
                .map(user -> new Unmatched(user, "department", "clinic", "unknown"))
                .toList(), List.of(), List.of()), closed);
        assertEquals(List.of("Clinic 2026-06-15 2026-07-01 - primary"), assignmentsOf("alice"));

        // The unit goes on after all. The assignments keep their end, and the run adds new ones.
        orgUnits.removeEnd(clinic);
        SyncReport reopened = runSync();

        assertEquals(4, reopened.assignmentsAdded());
        assertEquals(List.of("Clinic 2026-06-15 2026-07-01 - primary", "Clinic 2026-07-01 null - primary"),
                assignmentsOf("alice"));
    }

    @Test
    void usesAPeriodOfServiceThatExistsAndLeavesOtherAssignmentsAlone() {
        setAttributes("alice", "med", null, null, null);
        PeriodOfServiceId periodOfService = periodsOfService().startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"),
                null, TestIds.staffNumber("OLD-1"), null, null, null, null, null, null, null)).periodOfService().id();
        assignmentService().addAssignment(new AssignmentValues(periodOfService, surgery, LocalDate.parse("2020-04-01"),
                null, null, null,
                null, null, true, null, null, null, null, null, null));

        SyncReport report = runSync();

        assertEquals(0, report.periodsOfServiceStarted());
        assertEquals(1, report.assignmentsAdded());
        // The assignment made by hand stays primary, so the one of the sync is not.
        assertEquals(List.of("Surgery 2020-04-01 null - primary", "Internal Medicine 2026-06-15 null -"),
                assignmentsOf("alice"));

        nextDay();
        setAttributes("alice", null, null, null, null);
        runSync();
        assertEquals(List.of("Surgery 2020-04-01 null - primary", "Internal Medicine 2026-06-15 2026-06-16 -"),
                assignmentsOf("alice"));
    }

    @Test
    void aMaskedUserStartsWithNoStaffNumberAndStaysMasked() {
        masked = new MaskedOnly(people.findById(ALICE).orElseThrow().id());
        setAttributes("alice", "med", null, null, "E-1");

        SyncReport report = runSync();

        assertEquals(List.of(), report.failed());
        assertEquals(1, report.periodsOfServiceStarted());
        assertNull(periodOfServiceStore.findByUser(userId("alice")).getFirst().staffNumber());
    }

    @Test
    void aStaffNumberThatCannotBeUsedDoesNotStopTheUser() {
        setAttributes("alice", "med", null, null, "E-1");
        setAttributes("bob", "med", null, null, "E-1");
        setAttributes("carol", "med", null, null, "not a code");

        SyncReport report = runSync();

        assertEquals(3, report.periodsOfServiceStarted());
        assertEquals(TestIds.staffNumber("E-1"),
                periodOfServiceStore.findByUser(userId("alice")).getFirst().staffNumber());
        assertEquals(null, periodOfServiceStore.findByUser(userId("bob")).getFirst().staffNumber());
        assertEquals(null, periodOfServiceStore.findByUser(userId("carol")).getFirst().staffNumber());
    }

    @Test
    void doesNothingWhenAUserCanChangeAnAttribute() {
        editable = List.of("department", "title");
        setAttributes("alice", "med", null, null, null);

        FuhitoException e = assertThrows(FuhitoException.class, this::runSync);

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("sync.attribute_editable_by_user", e.errorCode());
        assertEquals(Map.of("attributes", "department, title"), e.messageParams());
        assertTrue(periodOfServiceStore.periodsOfService.isEmpty());
    }

    @Test
    void doesNothingUnlessTheRealmTurnedItOn() {
        enabled = false;
        setAttributes("alice", "med", null, null, null);

        FuhitoException e = assertThrows(FuhitoException.class, this::runSync);

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("sync.disabled", e.errorCode());
        assertTrue(periodOfServiceStore.periodsOfService.isEmpty());
        assertEquals(LocalDate.of(2026, 6, 15), LocalDate.now(clock));
    }

    // 23:00 on June 14 in New York, where the realm is. Surgery is in Tokyo, where it is already June 15.
    private void putSurgeryOnTheNextDate() {
        rule = BusinessDay.realmRule("America/New_York", null);
        new OrgUnitService(
                new OrgUnitStores(orgUnitStore, externalIds, assignmentStore, refItems), clock).setTime(surgery,
                BusinessDay.unitZoneOf("Asia/Tokyo"), null);
    }

    @Test
    void aChangeTakesEffectOnTheDateOfTheMatchedOrgUnit() {
        putSurgeryOnTheNextDate();
        setAttributes("boss", "med", null, null, null);
        setAttributes("alice", "Surgery", "staff", "boss", null);

        SyncReport report = runSync();

        assertEquals(2, report.assignmentsAdded());
        assertEquals(List.of("Internal Medicine 2026-06-14 null - primary"), assignmentsOf("boss"));
        assertEquals(List.of("Surgery 2026-06-15 null staff primary"), assignmentsOf("alice"));
        assertEquals(List.of("boss 2026-06-15 null"), managersOf("alice"));
        assertEquals(LocalDate.of(2026, 6, 15),
                periodOfServiceStore.findByUser(userId("alice")).getFirst().period().from());
        assertEquals(new SyncReport(2, 0, 0, 0, 0, 0, 0, List.of(), List.of(), List.of()), runSync());
    }

    @Test
    void aUnitThatDoesNotExistOnItsOwnDateMatchesNothing() {
        putSurgeryOnTheNextDate();
        OrgUnitService orgUnits = new OrgUnitService(
                new OrgUnitStores(orgUnitStore, externalIds, assignmentStore, refItems), clock);
        orgUnits.endOrgUnit(surgery, LocalDate.parse("2026-06-15"));
        setAttributes("alice", "Surgery", null, null, null);
        setAttributes("carol", "med", null, null, null);

        // Surgery still exists on the date of the realm, but not on its own date.
        SyncReport closed = runSync();

        assertEquals(List.of(), closed.failed());
        assertEquals(List.of(new Unmatched("alice", "department", "Surgery", "unknown")), closed.unmatched());
        assertEquals(List.of(), assignmentsOf("alice"));
        assertEquals(List.of("Internal Medicine 2026-06-14 null - primary"), assignmentsOf("carol"));

        // 1:00 on June 15 in New York. The lab opens that day in Los Angeles, where it is still June 14.
        clock = Clock.offset(clock, Duration.ofHours(2));
        OrgUnitId lab = orgUnits.createOrgUnit(new NewOrgUnit(TestIds.orgUnitCode("lab"), TestIds.languageOf("ja"),
                jaNames("Lab"), null, null, LocalDate.parse("2026-06-15"), null, null, null, null)).unit().id();
        orgUnits.setTime(lab, BusinessDay.unitZoneOf("America/Los_Angeles"), null);
        attributes.remove("alice");
        setAttributes("bob", "lab", null, null, null);

        SyncReport opened = runSync();

        assertEquals(List.of(), opened.failed());
        assertEquals(List.of(new Unmatched("bob", "department", "lab", "unknown")), opened.unmatched());
        assertEquals(List.of(), assignmentsOf("bob"));
    }

    @Test
    void aMoveBetweenUnitsOnDifferentDatesKeepsOnePeriodOfServiceAndOneAssignment() {
        putSurgeryOnTheNextDate();
        setAttributes("alice", "Surgery", null, null, null);
        setAttributes("bob", "med", null, null, null);
        runSync();

        // Alice goes to a unit where it is still the day before her period of service starts.
        setAttributes("alice", "med", "staff", null, null);
        setAttributes("bob", "Surgery", null, null, null);
        SyncReport moved = runSync();

        assertEquals(2, moved.assignmentsMoved());
        assertEquals(0, moved.periodsOfServiceStarted());
        assertEquals(1, periodOfServiceStore.findByUser(userId("alice")).size());
        assertEquals(List.of("Internal Medicine 2026-06-15 null staff primary"), assignmentsOf("alice"));
        assertEquals(List.of("Internal Medicine 2026-06-14 2026-06-15 - primary", "Surgery 2026-06-15 null - primary"),
                assignmentsOf("bob"));
        assertEquals(new SyncReport(2, 0, 0, 0, 0, 0, 0, List.of(), List.of(), List.of()), runSync());

        setAttributes("alice", "med", "director", null, null);
        assertEquals(1, runSync().assignmentsChanged());
        assertEquals(List.of("Internal Medicine 2026-06-15 null director primary"), assignmentsOf("alice"));

        attributes.remove("alice");
        attributes.remove("bob");
        assertEquals(2, runSync().assignmentsEnded());
        assertEquals(List.of(), assignmentsOf("alice"));
        assertEquals(List.of("Internal Medicine 2026-06-14 2026-06-15 - primary"), assignmentsOf("bob"));
    }

    @Test
    void aMoveToAUnitThatClosesBeforeThePeriodOfServiceStartsMatchesNothing() {
        putSurgeryOnTheNextDate();
        OrgUnitService orgUnits = new OrgUnitService(
                new OrgUnitStores(orgUnitStore, externalIds, assignmentStore, refItems), clock);
        OrgUnitId clinic = orgUnits.createOrgUnit(newUnit("clinic", "Clinic", null)).unit().id();
        orgUnits.endOrgUnit(clinic, LocalDate.parse("2026-06-15"));
        setAttributes("alice", "Surgery", null, null, null);
        runSync();

        // The clinic is on June 14, its last day. Alice's period of service starts on June 15.
        setAttributes("alice", "clinic", null, null, null);
        SyncReport moved = runSync();

        assertEquals(List.of(), moved.failed());
        assertEquals(List.of(new Unmatched("alice", "department", "clinic", "unknown")), moved.unmatched());
        assertEquals(List.of("Surgery 2026-06-15 null - primary"), assignmentsOf("alice"));
    }

    @Test
    void aTitleWithANameThatTwoJobTitlesShareMatchesTheFirst() {
        refItems.insertItem(new RefItem(itemId("t3"), RefKind.JOB_TITLE, TestIds.anyRefItemCode("staff-2"),
                ItemNames.localizedEnglish("Staff"), 0, Map.of(), true));
        setAttributes("alice", "med", "Staff", null, null);

        runSync();

        assertEquals(List.of("Internal Medicine 2026-06-15 null staff primary"), assignmentsOf("alice"));
    }

    @Test
    void aDeactivatedTitleStaysOnTheAssignmentsThatHaveItAndGoesToNoNewOne() {
        setAttributes("alice", "med", "staff", null, null);
        setAttributes("bob", "med", "Staff", null, null);
        setAttributes("carol", "med", "staff", null, null);
        runSync();
        refItems.updateExisting(
                new RefItem(itemId("t2"), RefKind.JOB_TITLE, TestIds.anyRefItemCode("staff"),
                ItemNames.localizedEnglish("Staff"), 0, Map.of(), false));
        nextDay();
        setAttributes("carol", "Surgery", "staff", null, null);
        setAttributes("dave", "med", "Staff", null, null);

        SyncReport report = runSync();

        assertEquals(0, report.assignmentsChanged());
        assertEquals(List.of(new Unmatched("carol", "title", "staff", "unknown"),
                new Unmatched("dave", "title", "Staff", "unknown")), report.unmatched());
        assertEquals(List.of("Internal Medicine 2026-06-15 null staff primary"), assignmentsOf("alice"));
        assertEquals(List.of("Internal Medicine 2026-06-15 null staff primary"), assignmentsOf("bob"));
        assertEquals(List.of("Internal Medicine 2026-06-15 2026-06-16 staff primary",
                "Surgery 2026-06-16 null - primary"), assignmentsOf("carol"));
        assertEquals(List.of("Internal Medicine 2026-06-16 null - primary"), assignmentsOf("dave"));

        // A user who drops the title loses it, as with an active one.
        nextDay();
        setAttributes("alice", "med", null, null, null);
        assertEquals(1, runSync().assignmentsChanged());
        assertEquals(List.of("Internal Medicine 2026-06-15 2026-06-17 staff primary",
                "Internal Medicine 2026-06-17 null - primary"), assignmentsOf("alice"));
    }

    @Test
    void anAssignmentThatEndedForItsUnitIsNotFoundAgainFromTheDateOfTheRealm() {
        putSurgeryOnTheNextDate();
        clock = Clock.offset(clock, Duration.ofDays(-2));
        setAttributes("alice", "Surgery", "staff", null, null);
        runSync();
        nextDay();
        nextDay();

        // Surgery is on June 15, so the assignment ends there. The realm is still on June 14.
        attributes.remove("alice");
        assertEquals(1, runSync().assignmentsEnded());
        assertEquals(List.of("Surgery 2026-06-13 2026-06-15 staff primary"), assignmentsOf("alice"));
        assertEquals(new SyncReport(0, 0, 0, 0, 0, 0, 0, List.of(), List.of(), List.of()), runSync());
    }

    @Test
    void anAssignmentWithANewTitleFromTodayIsReadOnTheDateOfItsUnit() {
        putSurgeryOnTheNextDate();
        clock = Clock.offset(clock, Duration.ofDays(-2));
        setAttributes("alice", "Surgery", "staff", null, null);
        runSync();
        nextDay();
        nextDay();

        // The old title still holds on the date of the realm. The new one holds on the date of Surgery.
        setAttributes("alice", "Surgery", "director", null, null);
        assertEquals(1, runSync().assignmentsChanged());
        assertEquals(List.of("Surgery 2026-06-13 2026-06-15 staff primary",
                "Surgery 2026-06-15 null director primary"), assignmentsOf("alice"));
        assertEquals(new SyncReport(1, 0, 0, 0, 0, 0, 0, List.of(), List.of(), List.of()), runSync());
    }

    @Test
    void aChangeThatIsPlannedForLaterIsNotTakenForTheStateOfToday() {
        putSurgeryOnTheNextDate();
        setAttributes("boss", "med", "staff", null, null);
        runSync();
        AssignmentId assignment = assignmentStore.rowsBySourceOn(sourceSystem("scim"),
                LocalDate.of(2026, 6, 14)).getFirst()
                .assignmentId();
        // Someone plans a new title from the next day. That day already started for Surgery, not for this unit.
        assignmentService().changeDetails(assignment, new AssignmentValues(null, null, LocalDate.parse("2026-06-15"),
                null, TestCodes.jobTitleCode("director"),
                null, null, null, true, false, null, null, null, null, null));

        assertEquals(new SyncReport(1, 0, 0, 0, 0, 0, 0, List.of(), List.of(), List.of()), runSync());
    }

    @Test
    void theAssignmentFollowsTheUserToAnotherPeriodOfService() {
        setAttributes("alice", "med", null, null, null);
        runSync();
        nextDay();
        // An older period of service that was entered later. It is the first one of the user now.
        periodsOfService().startPeriodOfService(new NewPeriodOfService(ALICE, LocalDate.parse("2020-04-01"), null,
                TestIds.staffNumber("OLD-1"), null, null,
                null, null, null, null, null));

        SyncReport report = runSync();

        assertEquals(1, report.assignmentsMoved());
        assertEquals(0, report.periodsOfServiceStarted());
        assertEquals(List.of("Internal Medicine 2026-06-16 null - primary",
                "Internal Medicine 2026-06-15 2026-06-16 - primary"), assignmentsOf("alice"));
    }

    @Test
    void aPrimaryAssignmentThatEndedDoesNotKeepTheFlag() {
        setAttributes("alice", "med", null, null, null);
        PeriodOfServiceId periodOfService = periodsOfService().startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"),
                null, null, null, null, null, null, null, null, null)).periodOfService().id();
        assignmentService().addAssignment(new AssignmentValues(periodOfService, surgery, LocalDate.parse("2020-04-01"),
                LocalDate.parse("2026-01-01"),
                null, null, null, null, true, null, null, null, null, null, null));

        runSync();

        assertEquals(List.of("Surgery 2020-04-01 2026-01-01 - primary",
                "Internal Medicine 2026-06-15 null - primary"), assignmentsOf("alice"));
    }

    @Test
    void aDottedLineAndAnEndedLineAreLeftAlone() {
        setAttributes("boss", "med", null, null, null);
        setAttributes("alice", "med", null, "boss", null);
        runSync();
        AssignmentId assignment = assignmentStore.rowsBySourceOn(sourceSystem("scim"),
                LocalDate.of(2026, 6, 15)).stream()
                .filter(row -> unitName(row).equals("Internal Medicine"))
                .map(Assignment::assignmentId)
                .filter(id -> !lineStore.findByAssignment(id).isEmpty())
                .findFirst().orElseThrow();
        lineStore.insertNew(new ReportingLine(lineId("dotted"), assignment, personId("boss"), userId("boss"),
                ReportingLine.LineKind.DOTTED, ValidPeriod.startingAt(LocalDate.of(2026, 6, 15)), 1));
        nextDay();
        setAttributes("alice", "med", null, null, null);
        assertEquals(1, runSync().reportingLinesChanged());
        nextDay();

        // The solid line ended the day before, and the dotted one is not from the sync.
        assertEquals(0, runSync().reportingLinesChanged());
        assertEquals(List.of("boss 2026-06-15 2026-06-16", "boss 2026-06-15 null"), managersOf("alice"));
    }

    @Test
    void anAssignmentByHandThatIsNotPrimaryLeavesTheFlagToTheSync() {
        setAttributes("alice", "med", null, null, null);
        PeriodOfServiceId periodOfService = periodsOfService().startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"),
                null, null, null, null, null, null, null, null, null)).periodOfService().id();
        assignmentService().addAssignment(new AssignmentValues(periodOfService, surgery, LocalDate.parse("2020-04-01"),
                null, null, null,
                null, null, false, null, null, null, null, null, null));

        runSync();

        assertEquals(List.of("Surgery 2020-04-01 null -", "Internal Medicine 2026-06-15 null - primary"),
                assignmentsOf("alice"));
    }
}
