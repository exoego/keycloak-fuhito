package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentKindCode;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.JobTitleCode;
import net.exoego.keycloak.fuhito.domain.OccupationCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.EmploymentTerms;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.MemberCursor;
import net.exoego.keycloak.fuhito.domain.MemberFilter;
import net.exoego.keycloak.fuhito.domain.NumberText;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.UserDirectory;

/**
 * Reads that answer who works where on a date.
 */
public class MembershipService {


    // The dates of two units are never further apart. A time zone is at most 18 hours from UTC, and a day can start
    // almost 24 hours late.
    private static final int DAYS_APART = 3;

    private final AssignmentStore assignments;
    private final PeriodOfServiceStore periodsOfService;
    private final OrgUnitStore orgUnits;
    private final RefItemStore refItems;
    private final UserDirectory users;
    private final Today today;

    /**
     * Creates the service.
     *
     * @param assignments the storage of assignments of the realm
     * @param periodsOfService the storage of periods of service of the realm
     * @param orgUnits the storage of org units of the realm
     * @param refItems the storage of reference items of the realm
     * @param users the users of the realm
     * @param clock the clock that decides what "today" is
     */
    public MembershipService(AssignmentStore assignments, PeriodOfServiceStore periodsOfService, OrgUnitStore orgUnits,
            RefItemStore refItems, UserDirectory users, Clock clock) {
        this(assignments, periodsOfService, orgUnits, refItems, users, Today.ofClock(clock));
    }

    /**
     * Creates the service for a realm where an org unit can have its own time settings.
     *
     * @param assignments the storage of assignments of the realm
     * @param periodsOfService the storage of periods of service of the realm
     * @param orgUnits the storage of org units of the realm
     * @param refItems the storage of reference items of the realm
     * @param users the users of the realm
     * @param today what today is for the realm and for each org unit
     */
    public MembershipService(AssignmentStore assignments, PeriodOfServiceStore periodsOfService, OrgUnitStore orgUnits,
            RefItemStore refItems, UserDirectory users, Today today) {
        this.assignments = assignments;
        this.periodsOfService = periodsOfService;
        this.orgUnits = orgUnits;
        this.refItems = refItems;
        this.users = users;
        this.today = today;
    }

    /**
     * Lists the assignments to an org unit that hold on a date.
     * With descendants, the units come in tree order.
     * Inside one unit, members follow the display order, then the start of the assignment.
     *
     * @param orgUnitId the ID of the org unit
     * @param query the date, the filters, and the page
     * @return the members on the date
     * @throws FuhitoException when the unit does not exist on the date or a filter is bad
     */
    public List<Member> listMembers(OrgUnitId orgUnitId, MemberQuery query) {
        MemberFilter filter = toFilter(orgUnitId, query);
        LocalDate date = filter.date();
        HierarchyId hierarchy = filter.hierarchyId();
        Cursor.requireAlone(query.after(), query.first());
        Page page = Page.ofRequest(query.first(), query.max());
        MemberCursor after = parseCursor(query.after());
        requireInTree(filter, after);
        List<Assignment> rows = assignments.membersOn(filter, after, page.first(), page.max());

        return toMembers(rows, date, unitsOn(hierarchy, rows, date)::get, null);
    }

    // With descendants, the next page starts after the place of the unit of the cursor in the tree.
    private void requireInTree(MemberFilter filter, MemberCursor after) {
        if (after == null || !filter.includeDescendants()) {
            return;
        }
        OrgUnitId id = after.orgUnitId();
        if (!orgUnits.treeStore().ancestorsOn(filter.hierarchyId(), List.of(id), filter.date())
                .getOrDefault(id, Set.of()).contains(filter.orgUnitId())) {
            throw FuhitoException.invalidValue("invalid.cursor_unit",
                    Map.of("field", "after", "id", id, "date", filter.date().toString()));
        }
    }

    /**
     * Counts the members that {@link #listMembers} lists on all pages together.
     *
     * @param orgUnitId the ID of the org unit
     * @param query the date and the filters. The paging values do not count.
     * @return the number of members
     * @throws FuhitoException when the unit does not exist on the date or a filter is bad
     */
    public long countMembers(OrgUnitId orgUnitId, MemberQuery query) {
        return assignments.countMembersOn(toFilter(orgUnitId, query));
    }

    private MemberFilter toFilter(OrgUnitId orgUnitId, MemberQuery query) {
        LocalDate date = query.asOf() == null ? today.ofUnit(orgUnitId) : query.asOf();
        if (orgUnits.findUnit(orgUnitId).isEmpty()) {
            throw FuhitoException.notFound("org_unit.not_found", Map.of("id", orgUnitId));
        }
        HierarchyId hierarchy = HierarchyCodes.idOf(orgUnits, query.hierarchy());
        if (orgUnits.treeStore().placedOn(hierarchy, List.of(orgUnitId), date).isEmpty()) {
            throw FuhitoException.notFound("org_unit.not_valid_on",
                    Map.of("id", orgUnitId, "date", date.toString()));
        }
        RefItemId workLocationId = filterId(RefKind.WORK_LOCATION, query.workLocation());
        RefItemId costCenterId = filterId(RefKind.COST_CENTER, query.costCenter());
        return new MemberFilter(hierarchy, orgUnitId, query.includeDescendants(), date,
                filterId(query.occupation()), filterId(query.jobTitle()),
                Checks.optionalEnum("status", EmploymentStatus.class, query.status(), null),
                query.seconded() == null ? null
                        : new MemberFilter.Seconded(query.seconded(), orgUnits.defaultHierarchyId()),
                workLocationId == null && costCenterId == null ? null
                        : new MemberFilter.Places(workLocationId, costCenterId, orgUnits.defaultHierarchyId()));
    }

    /**
     * Lists the assignments of a user that hold on a date, across all periods of service of the user.
     * The primary assignments come first. Within them and within the others, the assignments of the period of service
     * that started first come first.
     *
     * @param userId the ID of the user
     * @param asOf the date, or null for today
     * @param includePath true to return each org unit with its path from the root
     * @return the assignments of the user on the date
     * @throws FuhitoException when the user does not exist
     */
    public List<Member> assignmentsOf(UserId userId, LocalDate asOf, boolean includePath) {
        requireUser(userId);
        return assignmentsOf(periodsOfService.findByUser(userId), asOf, includePath);
    }

    /**
     * Lists the assignments of a person that hold on a date. The primary assignment comes first.
     *
     * @param personId the ID of the person
     * @param asOf the date, or null for today
     * @param includePath true to return each org unit with its path from the root
     * @return the assignments of the person on the date
     */
    public List<Member> assignmentsOfPerson(PersonId personId, LocalDate asOf, boolean includePath) {
        return assignmentsOf(periodsOfService.findByPerson(personId), asOf, includePath);
    }

    private List<Member> assignmentsOf(List<PeriodOfService> ofOne, LocalDate asked, boolean includePath) {
        // With no date, each assignment is judged on the date of its own org unit.
        Map<LocalDate, List<Assignment>> rowsByDate = new LinkedHashMap<>();
        List<Assignment> all = assignments.rowsOfPeriodsOfService(ofOne.stream().map(PeriodOfService::id).toList(),
                asked == null ? today.ofRealm().minusDays(DAYS_APART) : asked,
                asked == null ? today.ofRealm().plusDays(DAYS_APART) : asked);
        Map<OrgUnitId, LocalDate> unitDates = asked == null
                ? today.ofUnits(all.stream().map(Assignment::orgUnitId).toList()) : Map.of();
        all.forEach(row -> {
            LocalDate date = asked == null ? unitDates.get(row.orgUnitId()) : asked;
            if (row.period().containsDate(date)) {
                rowsByDate.computeIfAbsent(date, d -> new ArrayList<>()).add(row);
            }
        });
        List<Member> members = new ArrayList<>();
        rowsByDate.forEach((date, rows) ->
        {
            // The ways up from all the org units of the date are read together, with the names of their units.
            Map<OrgUnitId, List<OrgUnitState>> paths = OrgUnitPaths.pathsOn(orgUnits, refItems,
                    orgUnits.defaultHierarchyId(), rows.stream().map(Assignment::orgUnitId).distinct().toList(), date);
            members.addAll(toMembers(rows, date, id -> paths.get(id).getLast(), includePath ? paths::get : null));
        });
        // Each period of service can have a primary assignment. The one of the oldest period of service is the first.
        members.sort(Comparator.comparing((Member member) -> !member.assignment().primary())
                .thenComparing(member -> member.periodOfService().period().from())
                .thenComparing(member -> member.periodOfService().id().value())
                .thenComparing(member -> member.assignment().period().from())
                .thenComparing(member -> member.assignment().assignmentId().value()));
        return members;
    }

    /**
     * Returns everything that is stored about a user over time.
     *
     * @param userId the ID of the user
     * @param employmentService the service that builds the view of a period of service
     * @param assignmentService the service that builds the view of an assignment
     * @return the periods of service and the assignments of the user
     * @throws FuhitoException when the user does not exist
     */
    public UserHistory historyOf(UserId userId, EmploymentService employmentService,
            AssignmentService assignmentService) {
        requireUser(userId);
        List<PeriodOfService> ofUser = periodsOfService.findByUser(userId);
        return buildHistory(ofUser.isEmpty() ? null : ofUser.getFirst().personId(), userId, ofUser, employmentService,
                assignmentService);
    }

    /**
     * Returns every period of service and every assignment of a person, with all their periods.
     *
     * @param person the person
     * @param employmentService the reads of periods of service
     * @param assignmentService the reads of assignments
     * @return the history of the person
     */
    public UserHistory historyOfPerson(Person person, EmploymentService employmentService,
            AssignmentService assignmentService) {
        return buildHistory(person.id(), person.userId(), periodsOfService.findByPerson(person.id()), employmentService,
                assignmentService);
    }

    private UserHistory buildHistory(PersonId personId, UserId userId, List<PeriodOfService> ofUser,
            EmploymentService employmentService, AssignmentService assignmentService) {
        // The views are read together, so each read of them is one statement for all.
        List<PeriodOfServiceId> periodOfServiceIds = ofUser.stream().map(PeriodOfService::id).toList();
        Map<PeriodOfServiceId, PeriodOfServiceView> periodOfServiceViews = employmentService.getAll(periodOfServiceIds);
        List<AssignmentView> assignmentViews = assignmentService.getAll(
                assignments.rowsOfPeriodsOfService(periodOfServiceIds).stream()
                        .map(Assignment::assignmentId)
                        .distinct()
                        .toList()).stream()
                .sorted(Comparator.comparing((AssignmentView view) -> view.period().from())
                        .thenComparing(view -> view.assignmentId().value()))
                .toList();
        return new UserHistory(personId, userId, periodOfServiceIds.stream().map(periodOfServiceViews::get).toList(),
                assignmentViews);
    }

    /**
     * Finds the assignments that end on the start of the assignment of each member, with one read for all of them,
     * as {@link AssignmentView#endedOnStart()} has them.
     *
     * @param members the members
     * @return the last row of each assignment that ends on the start of the assignment of a member, by the ID of
     *         that assignment. An assignment with none is left out.
     */
    public Map<AssignmentId, List<Assignment>> endedOnStart(List<Member> members) {
        return assignments.endedOnStart(members.stream().map(member -> member.assignment().assignmentId())
                .distinct().toList());
    }

    private List<Member> toMembers(List<Assignment> rows, LocalDate date, Function<OrgUnitId, OrgUnitState> unitOf,
            Function<OrgUnitId, List<OrgUnitState>> pathOf) {
        List<PeriodOfServiceId> periodOfServiceIds = rows.stream().map(Assignment::periodOfServiceId).distinct()
                .toList();
        Map<PeriodOfServiceId, PeriodOfService> periodsOfServiceById = periodsOfService.findAll(periodOfServiceIds)
                .stream().collect(Collectors.toMap(PeriodOfService::id, Function.identity()));
        Map<PeriodOfServiceId, EmploymentTerms> termsByPeriodOfService = periodsOfService.termsOn(periodOfServiceIds,
                date).stream()
                .collect(Collectors.toMap(EmploymentTerms::periodOfServiceId, Function.identity()));
        Map<OrgUnitId, OrgUnitId> legalEntities = orgUnits.treeStore().legalEntitiesOn(
                rows.stream().map(Assignment::orgUnitId).distinct().toList(), date);
        CodeLookup codes = RefItemLookup.codeLookupOfKinds(refItems, Stream.of(
                rows.stream().flatMap(row -> Stream.of(row.jobTitleId(), row.occupationId(), row.kindId())),
                periodsOfServiceById.values().stream().map(periodOfService -> periodOfService.employer()
                .externalEmployerId()),
                termsByPeriodOfService.values().stream().flatMap(terms -> Stream.of(terms.employmentTypeId(),
                        terms.gradeId()))).flatMap(Function.identity()));
        // The rows hold on the date, so this is one read of the units for all of them.
        List<LocationAndCost> places = UnitPlaces.ofRows(rows, row -> date, orgUnits, refItems);
        List<Member> members = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Assignment row = rows.get(i);
            EmploymentTerms terms = termsByPeriodOfService.get(row.periodOfServiceId());
            PeriodOfService periodOfService = periodsOfServiceById.get(row.periodOfServiceId());
            boolean seconded = periodOfService.secondedTo(legalEntities.get(row.orgUnitId()));
            members.add(new Member(row, periodOfService,
                    codes.anyCodeOf(periodOfService.employer().externalEmployerId()), terms,
                    codes.codeOf(CodeKind.JOB_TITLE, row.jobTitleId()),
                    codes.codeOf(CodeKind.OCCUPATION, row.occupationId()),
                    codes.codeOf(CodeKind.ASSIGNMENT_KIND, row.kindId()),
                    codes.codeOf(CodeKind.EMPLOYMENT_TYPE, terms.employmentTypeId()),
                    codes.codeOf(CodeKind.GRADE, terms.gradeId()),
                    unitOf.apply(row.orgUnitId()), pathOf == null ? null : pathOf.apply(row.orgUnitId()), seconded,
                    places.get(i)));
        }
        return members;
    }

    // The values come from the last row of a page, in the order that the list uses.
    private static MemberCursor parseCursor(String after) {
        if (after == null) {
            return null;
        }
        List<String> values = Cursor.decodeValues(Cursor.MEMBERS, after);
        if (!ExtensionId.hasForm(values.get(0)) || !ExtensionId.hasForm(values.get(3))) {
            throw badCursor();
        }
        int displayOrder = (int) NumberText.wholeNumber(values.get(1), Integer.MIN_VALUE, Integer.MAX_VALUE)
                .orElseThrow(MembershipService::badCursor);
        try {
            return new MemberCursor(new OrgUnitId(values.get(0)), displayOrder,
                    Checks.inRange(LocalDate.parse(values.get(2))), new AssignmentId(values.get(3)));
        } catch (DateTimeException e) {
            throw badCursor().causedBy(e);
        }
    }

    private static FuhitoException badCursor() {
        return FuhitoException.invalidValue("invalid.cursor",
                Map.of("field", "after", "format", Cursor.MEMBERS.name()));
    }

    // A filter may name an item that is no longer active, because old rows may still use it.
    /**
     * The values of a list of assignments across the realm. They are not checked yet. A value that is null keeps
     * everything.
     *
     * @param orgUnitId the ID of the org unit
     * @param jobTitle the code of the job title
     * @param occupation the code of the occupation
     * @param kind the code of the assignment kind
     * @param asOf the date, or null for today of the realm
     */
    public record AssignmentQuery(OrgUnitId orgUnitId, JobTitleCode jobTitle, OccupationCode occupation,
            AssignmentKindCode kind,
            LocalDate asOf) {
    }

    /**
     * Lists a page of the assignments of a date across the realm, by the ID of the assignment, in the shape of
     * members.
     *
     * @param search what to keep and the date
     * @param page the part of the list to return
     * @param after the cursor after which the page starts, or null
     * @return the members of the page
     * @throws FuhitoException when a value is bad or a code is unknown
     */
    public List<Member> searchAssignments(AssignmentQuery search, Page page, String after) {
        AssignmentStore.AssignmentFilter filter = toFilter(search);
        String afterId = after == null ? null : Cursor.decodeValues(Cursor.ASSIGNMENTS, after).getFirst();
        List<Assignment> rows = assignments.searchOn(filter, afterId, page.first(), page.max());
        HierarchyId hierarchy = orgUnits.defaultHierarchyId();
        return toMembers(rows, filter.date(), unitsOn(hierarchy, rows, filter.date())::get, null);
    }

    /**
     * Counts the assignments of a date across the realm that match a search.
     *
     * @param search what to keep and the date
     * @return the number of assignments
     * @throws FuhitoException when a value is bad or a code is unknown
     */
    public long countAssignments(AssignmentQuery search) {
        return assignments.countSearchOn(toFilter(search));
    }

    private Map<OrgUnitId, OrgUnitState> unitsOn(HierarchyId hierarchy, List<Assignment> rows, LocalDate date) {
        Map<OrgUnitId, OrgUnitState> units = new HashMap<>();
        OrgUnitPaths.toStates(orgUnits.treeStore().placedOn(hierarchy,
                rows.stream().map(Assignment::orgUnitId).distinct().toList(), date), refItems)
                .forEach(state -> units.put(state.unit().id(), state));
        return units;
    }

    private AssignmentStore.AssignmentFilter toFilter(AssignmentQuery search) {
        LocalDate date = search.asOf() == null ? today.ofRealm() : search.asOf();
        return new AssignmentStore.AssignmentFilter(search.orgUnitId(), filterId(search.jobTitle()),
                filterId(search.occupation()), filterId(search.kind()), date);
    }

    private RefItemId filterId(RefItemCode<?> code) {
        return code == null ? null : filterId(code.refKind(), code.value());
    }

    private RefItemId filterId(RefKind kind, String code) {
        if (code == null) {
            return null;
        }
        return refItems.findByCode(kind, code)
                .map(RefItem::id)
                .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                        Map.of("kind", kind.name(), "code", code)));
    }

    private void requireUser(UserId userId) {
        if (!users.isKnown(userId)) {
            throw FuhitoException.notFound("user.not_found", Map.of("userId", userId));
        }
    }
}
