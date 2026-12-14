package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BinaryOperator;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;
import net.exoego.keycloak.fuhito.service.SyncReport.Failed;
import net.exoego.keycloak.fuhito.service.SyncReport.Unmatched;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;
import net.exoego.keycloak.fuhito.store.UserAttributeSource;
import net.exoego.keycloak.fuhito.store.UserAttributeSource.Settings;
import net.exoego.keycloak.fuhito.store.UserAttributeSource.Values;
import net.exoego.keycloak.fuhito.store.UserDirectory;
import org.jboss.logging.Logger;

/**
 * Builds one assignment and one solid reporting line for each user from user attributes.
 * An identity provider fills the attributes, for example over SCIM.
 * The sync owns the assignments that it made. It marks them with the source "scim" and touches no others.
 */
public class AttributeSyncService {

    /**
     * The source of the periods of service and assignments that the sync makes.
     */
    public static final String SOURCE = "scim";

    /**
     * What the sync reads and writes.
     *
     * @param attributes the user attributes and the settings of the realm
     * @param users the users of the realm
     * @param orgUnits the storage of org units of the realm
     * @param refItems the storage of reference items of the realm
     * @param periodsOfService the storage of periods of service of the realm
     * @param employmentService the operations on periods of service of the realm
     * @param assignments the storage of assignments of the realm
     * @param assignmentService the operations on assignments of the realm
     * @param lines the storage of reporting lines of the realm
     * @param lineService the operations on reporting lines of the realm
     */
    public record Sources(UserAttributeSource attributes, UserDirectory users, OrgUnitStore orgUnits,
            RefItemStore refItems, PeriodOfServiceStore periodsOfService, EmploymentService employmentService,
            AssignmentStore assignments, AssignmentService assignmentService, ReportingLineStore lines,
            ReportingLineService lineService, PersonService personService) {
    }

    /**
     * What one piece of a run works with. Every piece gets its own, bound to its own transaction.
     *
     * @param from what the sync reads and writes
     * @param today what today is for the realm and for each org unit
     * @param record takes each write of the piece, for the event log and the change log
     */
    public record Parts(Sources from, Today today, Consumer<Write> record) {
    }

    /**
     * Runs the pieces of a run.
     * A run for a large realm writes too much for one transaction. Keycloak ends a transaction after some
     * minutes. A run can go again after a failure, so its pieces need not succeed or fail together.
     */
    public interface Work {

        /**
         * Runs one piece in a transaction of its own.
         *
         * @param <T> the type of the result
         * @param piece the piece
         * @return the result of the piece
         */
        <T> T inNewTransaction(Function<Parts, T> piece);

        /**
         * Runs one piece that writes nothing in a transaction of its own.
         *
         * @param <T> the type of the result
         * @param piece the piece
         * @return the result of the piece
         */
        default <T> T readInNewTransaction(Function<Parts, T> piece) {
            return inNewTransaction(piece);
        }

        /**
         * Runs a whole run, unless another run for the realm is going on.
         *
         * @param <T> the type of the result
         * @param run the run
         * @return the result of the run
         * @throws FuhitoException when another run is going on
         */
        default <T> T runAlone(Supplier<T> run) {
            return run.get();
        }

        /**
         * Gives the error code of a user whose statement the database stopped, as a request would get it, and logs
         * the stop.
         *
         * @param userId the ID of the user
         * @param error the error of the user, which has no code of its own
         * @return the code, or empty when the database stopped no statement
         */
        default Optional<String> codeOfStopped(String userId, RuntimeException error) {
            return Optional.empty();
        }
    }

    private record Plan(Matcher matcher, Map<String, Assignment> owned, List<Values> users) {
    }

    private static final class Tally {
        private int periodsOfServiceStarted;
        private int assignmentsAdded;
        private int assignmentsMoved;
        private int assignmentsChanged;
        private int assignmentsEnded;
        private int reportingLinesChanged;
        private final List<Unmatched> unmatched = new ArrayList<>();
        private final List<Failed> failed = new ArrayList<>();

        void addPiece(Tally piece) {
            periodsOfServiceStarted += piece.periodsOfServiceStarted;
            assignmentsAdded += piece.assignmentsAdded;
            assignmentsMoved += piece.assignmentsMoved;
            assignmentsChanged += piece.assignmentsChanged;
            assignmentsEnded += piece.assignmentsEnded;
            reportingLinesChanged += piece.reportingLinesChanged;
            unmatched.addAll(piece.unmatched);
            failed.addAll(piece.failed);
        }
    }

    private static final Logger LOG = Logger.getLogger(AttributeSyncService.class);

    private static final int USERS_AT_A_TIME = 100;

    // The code of a piece whose realm Keycloak removed. No user can run there any more.
    private static final String REALM_GONE = "realm.not_found";
    private static final String USER_ERASED = "person.user_erased";

    private final Work work;
    // The parts of the piece that runs now.
    private Sources from;
    private Today today;
    private Consumer<Write> record;
    private Tally tally;
    // What the users of the piece that runs now need, read for all of them at once.
    private Map<String, List<PeriodOfService>> periodsOfServiceOfUsers = Map.of();
    private Map<String, List<ReportingLine>> linesOfAssignments = Map.of();
    private Set<String> usersFound = Set.of();

    private final Tally total = new Tally();
    private final List<Write> writes = new ArrayList<>();
    private String employerId;
    // The period in which each org unit exists, read once for each unit that the run looks at.
    private final Map<String, ValidPeriod> unitLives = new HashMap<>();

    /**
     * Creates the service for one run that works in pieces.
     *
     * @param work runs each piece in a transaction of its own
     */
    public AttributeSyncService(Work work) {
        this.work = work;
    }

    /**
     * Creates the service for one run in the transaction of the caller.
     * The report of the run then has the writes. Nothing undoes the writes of a user that fails.
     *
     * @param from what the sync reads and writes
     * @param today what today is for the realm and for each org unit
     */
    public AttributeSyncService(Sources from, Today today) {
        Parts parts = new Parts(from, today, writes::add);
        this.work = new Work() {
            @Override
            public <T> T inNewTransaction(Function<Parts, T> piece) {
                return piece.apply(parts);
            }
        };
    }

    private <T> T runPiece(Supplier<T> body) {
        return work.inNewTransaction(parts -> inPiece(parts, body));
    }

    private <T> T readPiece(Supplier<T> body) {
        return work.readInNewTransaction(parts -> inPiece(parts, body));
    }

    private <T> T inPiece(Parts parts, Supplier<T> body) {
        from = parts.from();
        today = parts.today();
        record = parts.record();
        return body.get();
    }

    /**
     * Makes the assignments and reporting lines of the sync match the user attributes of now.
     * Every change takes effect today. Running it again with no change in between changes nothing.
     * The work is done in pieces. A user that fails is reported, and the run goes on with the other users.
     *
     * @return what the run did
     * @throws FuhitoException when the realm did not turn the sync on, another run is going on, or Keycloak removed
     *         the realm during the run
     */
    public SyncReport runSync() {
        return work.runAlone(this::runAlone);
    }

    private SyncReport runAlone() {
        Plan plan = readPiece(this::makePlan);
        eachUser(plan.users(), Values::userId, some -> {
            readAhead(some, plan.owned());
            for (Values user : some) {
                Optional<String> orgUnitId = plan.matcher().orgUnit(user);
                if (orgUnitId.isPresent()) {
                    try {
                        // Every change for this user takes effect on the date of the matched org unit.
                        syncUser(user, orgUnitId.get(), plan.matcher().jobTitle(user), plan.owned().get(user.userId()),
                                today.ofUnit(orgUnitId.get()));
                    } catch (FuhitoException e) {
                        if (!USER_ERASED.equals(e.errorCode())) {
                            throw e;
                        }
                        // This check fails before the first write for the user. So the piece goes on, and the other
                        // users of it do not run a second time on every run.
                        tally.failed.add(new Failed(user.userId(), e.errorCode()));
                    }
                }
            }
        });
        // A user whose department was removed keeps no assignment from the sync.
        Set<String> withDepartment = plan.users().stream().map(Values::userId).collect(Collectors.toSet());
        List<Map.Entry<String, Assignment>> left = plan.owned().entrySet().stream()
                .filter(entry -> !withDepartment.contains(entry.getKey()))
                .toList();
        eachUser(left, Map.Entry::getKey, some -> some.forEach(entry -> {
            retireAssignment(entry.getValue(), today.ofUnit(entry.getValue().orgUnitId()));
            tally.assignmentsEnded++;
        }));
        return new SyncReport(plan.users().size(), total.periodsOfServiceStarted, total.assignmentsAdded,
                total.assignmentsMoved, total.assignmentsChanged, total.assignmentsEnded, total.reportingLinesChanged,
                List.copyOf(total.unmatched), List.copyOf(total.failed), List.copyOf(writes));
    }

    // An error of the database can spoil the transaction of the whole piece. So after a failure, each user of the
    // piece runs again in a transaction of its own, and only the users that fail there are left out.
    private <E> void eachUser(List<E> all, Function<E, String> userOf, Consumer<List<E>> body) {
        for (List<E> some : inPieces(all)) {
            try {
                total.addPiece(tallyPiece(some, body));
            } catch (RuntimeException pieceFailed) {
                if (pieceFailed instanceof FuhitoException known && REALM_GONE.equals(known.errorCode())) {
                    throw known;
                }
                retryUserByUser(some, userOf, body);
            }
        }
    }

    private <E> void retryUserByUser(List<E> some, Function<E, String> userOf, Consumer<List<E>> body) {
        for (E one : some) {
            try {
                total.addPiece(tallyPiece(List.of(one), body));
            } catch (RuntimeException e) {
                total.failed.add(failureOf(userOf.apply(one), e));
            }
        }
    }

    // The tally of a piece comes back only when its transaction succeeded.
    private <E> Tally tallyPiece(List<E> some, Consumer<List<E>> body) {
        return runPiece(() -> {
            tally = new Tally();
            body.accept(some);
            return tally;
        });
    }

    private Failed failureOf(String userId, RuntimeException e) {
        if (e instanceof FuhitoException known) {
            return new Failed(userId, known.errorCode());
        }
        Optional<String> stopped = work.codeOfStopped(userId, e);
        if (stopped.isPresent()) {
            return new Failed(userId, stopped.get());
        }
        LOG.errorf(e, "The sync from user attributes failed for the user with the ID %s.", userId);
        return new Failed(userId, "internal");
    }

    private Plan makePlan() {
        Settings settings = from.attributes().syncSettings();
        if (!settings.enabled()) {
            throw FuhitoException.dataConflict("sync.disabled", Map.of());
        }
        // A user who can write a department could move to any org unit.
        List<String> editable = from.attributes().editableByUsers(settings);
        if (!editable.isEmpty()) {
            throw FuhitoException.dataConflict("sync.attribute_editable_by_user",
                    Map.of("attributes", String.join(", ", editable)));
        }
        // With no setting, the rule for a new period of service takes the only legal entity of the realm.
        employerId = settings.employerCode() == null ? null : from.orgUnits()
                .findUnitByCode(settings.employerCode(), today.ofRealm())
                .map(OrgUnit::id)
                .orElseThrow(() -> FuhitoException.dataConflict("sync.employer_unknown",
                        Map.of("code", settings.employerCode())));
        return new Plan(new Matcher(today.ofRealm()), ownedByUser(), from.attributes().usersWithDepartment(settings));
    }

    private void readAhead(List<Values> users, Map<String, Assignment> owned) {
        periodsOfServiceOfUsers = from.periodsOfService().findByUsers(users.stream().map(Values::userId).toList())
                .stream()
                .collect(Collectors.groupingBy(PeriodOfService::userId));
        linesOfAssignments = from.lines().findByAssignments(users.stream()
                        .map(user -> owned.get(user.userId()))
                        .filter(Objects::nonNull)
                        .map(Assignment::assignmentId)
                        .toList()).stream()
                .collect(Collectors.groupingBy(ReportingLine::assignmentId));
        usersFound = from.attributes().usersAmong(users.stream()
                .map(Values::managerUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
    }

    private static <E> List<List<E>> inPieces(List<E> all) {
        List<List<E>> pieces = new ArrayList<>();
        for (int start = 0; start < all.size(); start += USERS_AT_A_TIME) {
            pieces.add(all.subList(start, Math.min(start + USERS_AT_A_TIME, all.size())));
        }
        return pieces;
    }

    // An assignment counts when it holds somewhere in the realm today, and did not end on the date of its own
    // org unit. So one that the sync wrote from the date of another unit is found again.
    private Map<String, Assignment> ownedByUser() {
        Map<String, Assignment> byAssignment = new LinkedHashMap<>();
        for (LocalDate date : today.datesEverywhere()) {
            for (Assignment row : from.assignments().rowsBySourceOn(SOURCE, date)) {
                LocalDate unitDate = today.ofUnit(row.orgUnitId());
                if (!row.period().endsAfter(unitDate)) {
                    continue;
                }
                // The row of the date of the unit wins. Without one, the earliest row wins.
                Comparator<Assignment> best = Comparator
                        .comparing((Assignment candidate) -> !candidate.period().containsDate(unitDate))
                        .thenComparing(candidate -> candidate.period().from());
                byAssignment.merge(row.assignmentId(), row, BinaryOperator.minBy(best));
            }
        }
        List<Assignment> rows = List.copyOf(byAssignment.values());
        // A person with no Keycloak user has no attributes to follow, so the sync leaves their rows alone.
        Map<String, String> userByPeriodOfService = from.periodsOfService()
                .usersOfPeriodsOfService(rows.stream().map(Assignment::periodOfServiceId).distinct().toList());
        Map<String, Assignment> result = new HashMap<>();
        rows.stream()
                .filter(row -> userByPeriodOfService.containsKey(row.periodOfServiceId()))
                .forEach(row -> result.put(userByPeriodOfService.get(row.periodOfServiceId()), row));
        return result;
    }

    private void syncUser(Values user, String orgUnitId, RefItem title, Assignment current, LocalDate unitDate) {
        PeriodOfService periodOfService = periodOfServiceOf(user, unitDate);
        String periodOfServiceId = periodOfService.id();
        // A period of service that started on the date of another org unit can start after the date of this one.
        // Nothing can be assigned before the period of service starts.
        LocalDate today = laterOf(unitDate, periodOfService.period().from());
        // The unit may have closed by then.
        if (today.isAfter(unitDate) && !lifeOf(orgUnitId).containsDate(today)) {
            unknownDepartment(user);
            return;
        }
        String assignmentId;
        if (current == null) {
            assignmentId = addAssignment(periodOfService, orgUnitId, titleCode(user, title, null), today);
            tally.assignmentsAdded++;
        } else if (!current.orgUnitId().equals(orgUnitId) || !current.periodOfServiceId().equals(periodOfServiceId)) {
            retireAssignment(current, today);
            assignmentId = addAssignment(periodOfService, orgUnitId, titleCode(user, title, null), today);
            tally.assignmentsMoved++;
        } else {
            assignmentId = current.assignmentId();
            today = laterOf(today, current.period().from());
            String jobTitle = titleCode(user, title, current.jobTitleId());
            if (!Objects.equals(jobTitle, codeOf(current.jobTitleId()))) {
                recordWrite(from.assignmentService().changeDetails(assignmentId, new AssignmentValues(null, null,
                        today.toString(), null, jobTitle, codeOf(current.occupationId()), codeOf(current.kindId()),
                        codeOf(current.workLocationId()), codeOf(current.costCenterId()), current.head(),
                        current.primary(), false, current.allocationPercent(), current.displayOrder(),
                        current.attributes(), null, null)), false, "/details");
                tally.assignmentsChanged++;
            }
        }
        syncManager(user, assignmentId, today);
    }

    // A deactivated title stays on an assignment that has it. Any other assignment gets no title, as when nothing
    // has the title.
    private String titleCode(Values user, RefItem title, String currentId) {
        if (title != null && (title.active() || title.id().equals(currentId))) {
            return title.code();
        }
        if (user.title() != null) {
            tally.unmatched.add(new Unmatched(user.userId(), "title", user.title(), "unknown"));
        }
        return null;
    }

    private void unknownDepartment(Values user) {
        tally.unmatched.add(new Unmatched(user.userId(), "department", user.department(), "unknown"));
    }

    private static LocalDate laterOf(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? b : a;
    }

    private PeriodOfService periodOfServiceOf(Values user, LocalDate today) {
        List<PeriodOfService> all = periodsOfServiceOfUsers.getOrDefault(user.userId(), List.of());
        Optional<PeriodOfService> active = all.stream()
                .filter(periodOfService -> periodOfService.period().containsDate(today))
                .findFirst()
                // One that holds today for another org unit is the same period of service, a few hours early.
                .or(() -> all.stream()
                        .filter(periodOfService -> this.today.datesEverywhere().stream()
                                .anyMatch(periodOfService.period()::containsDate))
                        .findFirst());
        if (active.isPresent()) {
            return active.get();
        }
        String personId = personOf(user.userId());
        PeriodOfServiceView started;
        try {
            started = startPeriodOfService(personId, user.employeeNumber(), today);
        } catch (FuhitoException e) {
            // A staff number with a bad form, or one that another user has, must not stop the user.
            started = startPeriodOfService(personId, null, today);
        }
        tally.periodsOfServiceStarted++;
        record.accept(new Write.OfPeriodOfService(true, "", started));
        return started.periodOfService();
    }

    // The person of a user. It is created when the user has none.
    private String personOf(String userId) {
        PersonService.Resolved person = from.personService().forUser(userId);
        if (person.created() != null) {
            record.accept(new Write.OfPerson(person.created()));
        }
        return person.person().id();
    }

    // The sync finds a period of service by its user, so it needs no external ID. An ID would block a user who comes
    // back, because the old period of service keeps it.
    private PeriodOfServiceView startPeriodOfService(String personId, String staffNumber, LocalDate today) {
        return from.employmentService().startPeriodOfService(new NewPeriodOfService(personId, today.toString(), null,
                staffNumber, null, null, null, null, null, null, null, SOURCE, employerId));
    }

    // The assignment of the sync is the primary one, unless the user has a primary assignment from elsewhere.
    // It ends with its org unit, because the unit must exist on every date of the assignment.
    private String addAssignment(PeriodOfService periodOfService, String orgUnitId, String jobTitle, LocalDate today) {
        boolean hasPrimary = from.assignments().rowsOfPeriodOfService(periodOfService.id()).stream()
                .anyMatch(row -> row.primary() && row.period().overlapsPeriod(ValidPeriod.startingAt(today)));
        LocalDate end = firstEnd(lifeOf(orgUnitId).to(), periodOfService.period().to());
        AssignmentService.Written added = from.assignmentService().addAssignment(new AssignmentValues(
                periodOfService.id(), orgUnitId, today.toString(), Objects.toString(end, null), jobTitle, null, null,
                null, !hasPrimary, false, null, null, null, null, SOURCE));
        recordWrite(added, true, "");
        return added.view().assignmentId();
    }

    // The versions of one org unit have no gaps.
    private ValidPeriod lifeOf(String orgUnitId) {
        return unitLives.computeIfAbsent(orgUnitId, id -> {
            List<OrgUnitVersion> versions = from.orgUnits().versionsOf(id);
            return new ValidPeriod(versions.getFirst().period().from(), versions.getLast().period().to());
        });
    }

    // Null is no end.
    private static LocalDate firstEnd(LocalDate a, LocalDate b) {
        return a == null || (b != null && b.isBefore(a)) ? b : a;
    }

    // An assignment that started today never held, so it is removed. Any other ends today.
    private void retireAssignment(Assignment row, LocalDate today) {
        List<Assignment> rows = from.assignments().rowsOf(row.assignmentId());
        if (!rows.getFirst().period().from().isBefore(today)) {
            from.lines().findByAssignment(row.assignmentId()).forEach(line -> {
                from.lines().deleteById(line.id());
                record.accept(Write.Removed.ofLine(line.id()));
            });
            EndedOnStartChanges endings = from.assignmentService().watchAssignment(row.assignmentId());
            rows.forEach(each -> from.assignments().deleteById(each.rowId()));
            record.accept(Write.Removed.ofAssignment(row.assignmentId(), endings.changedOthers()));
            return;
        }
        AssignmentService.Written ended = from.assignmentService().endAssignment(row.assignmentId(), today.toString());
        recordWrite(ended, false, "/end");
        ended.others().forEach(record);
    }

    private void syncManager(Values user, String assignmentId, LocalDate today) {
        String wanted = user.managerUserId();
        if (wanted != null && (wanted.equals(user.userId()) || !userExists(wanted))) {
            tally.unmatched.add(new Unmatched(user.userId(), "manager", wanted, "unknown"));
            wanted = null;
        }
        // A new assignment has no lines, and the read ahead has none for it.
        Optional<ReportingLine> current = linesOfAssignments.getOrDefault(assignmentId, List.of()).stream()
                .filter(line -> line.kind() == ReportingLine.LineKind.SOLID && line.period().containsDate(today))
                .findFirst();
        if (Objects.equals(wanted, current.map(ReportingLine::managerUserId).orElse(null))) {
            return;
        }
        String managerPersonId = wanted == null ? null : personOf(wanted);
        if (current.isPresent()) {
            String id = current.get().id();
            if (current.get().period().from().equals(today)) {
                from.lineService().deleteReportingLine(id);
                record.accept(Write.Removed.ofLine(id));
            } else {
                record.accept(new Write.OfReportingLine(false, "/end",
                        from.lineService().endReportingLine(id, today.toString())));
            }
        }
        if (wanted != null) {
            record.accept(new Write.OfReportingLine(true, "",
                    from.lineService()
                            .addReportingLine(assignmentId, managerPersonId, "SOLID", today.toString(), null)));
        }
        tally.reportingLinesChanged++;
    }

    // A user of a user storage provider is not in the tables of Keycloak, so the API looks for one that is missing.
    private boolean userExists(String userId) {
        return usersFound.contains(userId) || from.users().userExists(userId);
    }

    private void recordWrite(AssignmentService.Written written, boolean created, String suffix) {
        record.accept(new Write.OfAssignment(created, suffix, written.view(), written.propagated()));
    }

    private String codeOf(String refItemId) {
        return Optional.ofNullable(refItemId).flatMap(from.refItems()::findById).map(RefItem::code).orElse(null);
    }

    /**
     * Matches the text of an identity provider to org units and job titles.
     */
    private final class Matcher {

        private final LocalDate matchedOn;
        private final Map<String, String> unitByCode = new HashMap<>();
        private final Map<String, List<String>> unitsByName = new HashMap<>();
        private final Map<String, RefItem> titles = new HashMap<>();

        Matcher(LocalDate today) {
            matchedOn = today;
            for (OrgUnitStore.CodeAndName unit : from.orgUnits().codesAndNamesOn(today)) {
                if (unit.code() != null) {
                    unitByCode.put(unit.code(), unit.id());
                }
                unitsByName.computeIfAbsent(unit.name(), name -> new ArrayList<>()).add(unit.id());
            }
            // The code wins over the name, and an active title wins over a deactivated one.
            List<RefItem> all = from.refItems().listByKind(RefKind.JOB_TITLE, true, today);
            for (boolean active : List.of(true, false)) {
                List<RefItem> some = all.stream().filter(item -> item.active() == active).toList();
                some.forEach(item -> titles.putIfAbsent(item.code(), item));
                some.forEach(item -> titles.putIfAbsent(item.names().primaryValue().name(), item));
            }
        }

        // The code wins over the name. A name that two units share matches neither.
        Optional<String> orgUnit(Values user) {
            String department = user.department();
            String byCode = unitByCode.get(department);
            if (byCode != null) {
                return onItsDate(user, byCode);
            }
            List<String> byName = unitsByName.getOrDefault(department, List.of());
            if (byName.size() == 1) {
                return onItsDate(user, byName.getFirst());
            }
            tally.unmatched.add(new Unmatched(user.userId(), "department", department,
                    byName.isEmpty() ? "unknown" : "ambiguous"));
            return Optional.empty();
        }

        // For some hours of a day, a unit with its own time zone is on another date than the realm. The unit may
        // not exist yet or any more on its date.
        private Optional<String> onItsDate(Values user, String id) {
            LocalDate date = today.ofUnit(id);
            if (date.equals(matchedOn) || lifeOf(id).containsDate(date)) {
                return Optional.of(id);
            }
            unknownDepartment(user);
            return Optional.empty();
        }

        // A deactivated title matches too, so that an assignment that has it can keep it.
        RefItem jobTitle(Values user) {
            return user.title() == null ? null : titles.get(user.title());
        }
    }
}
