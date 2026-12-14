package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;

/**
 * Operations on the assignments of one realm.
 */
public class AssignmentService {

    private final AssignmentStore store;
    private final ExternalIdStore externalIdStore;
    private final ExternalIdWrites externalIds;
    private final PeriodOfServiceStore periodsOfService;
    private final OrgUnitStore orgUnits;
    private final RefItemStore refItems;
    private final ReportingLineStore reportingLines;
    private final Today today;
    private final AttributeRules attributeRules;
    private final Guards guards;

    /**
     * Creates the service where today is the date in UTC.
     *
     * @param store the storage of assignments of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param periodsOfService the storage of periods of service of the realm
     * @param orgUnits the storage of org units of the realm
     * @param refItems the storage of reference items of the realm
     * @param reportingLines the storage of reporting lines of the realm
     */
    public AssignmentService(AssignmentStore store, ExternalIdStore externalIds, PeriodOfServiceStore periodsOfService,
            OrgUnitStore orgUnits, RefItemStore refItems, ReportingLineStore reportingLines) {
        this(store, externalIds, periodsOfService, orgUnits, refItems, reportingLines, Today.ofClock(Clock.systemUTC()),
                AttributeRules.NONE);
    }

    /**
     * Creates the service with a check of free attributes.
     *
     * @param store the storage of assignments of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param periodsOfService the storage of periods of service of the realm
     * @param orgUnits the storage of org units of the realm
     * @param refItems the storage of reference items of the realm
     * @param reportingLines the storage of reporting lines of the realm
     * @param today what today is for each org unit. The values that apply to an assignment are read on it.
     * @param attributeRules the check of free attributes against the definitions of the realm
     */
    public AssignmentService(AssignmentStore store, ExternalIdStore externalIds, PeriodOfServiceStore periodsOfService,
            OrgUnitStore orgUnits, RefItemStore refItems, ReportingLineStore reportingLines, Today today,
            AttributeRules attributeRules) {
        this(store, externalIds, periodsOfService, orgUnits, refItems, reportingLines, today, attributeRules,
                Guards.NONE);
    }

    private AssignmentService(AssignmentStore store, ExternalIdStore externalIds, PeriodOfServiceStore periodsOfService,
            OrgUnitStore orgUnits, RefItemStore refItems, ReportingLineStore reportingLines, Today today,
            AttributeRules attributeRules, Guards guards) {
        this.today = today;
        this.attributeRules = attributeRules;
        this.reportingLines = reportingLines;
        this.store = store;
        this.externalIdStore = externalIds;
        this.guards = guards;
        this.externalIds = new ExternalIdWrites(externalIds, ExternalId.ResourceKind.ASSIGNMENT, guards);
        this.periodsOfService = periodsOfService;
        this.orgUnits = orgUnits;
        this.refItems = refItems;
    }

    /**
     * Returns the same operations with the checks of a caller.
     *
     * @param checks the checks of a write
     * @return the operations
     */
    public AssignmentService withGuards(Guards checks) {
        return new AssignmentService(store, externalIdStore, periodsOfService, orgUnits, refItems, reportingLines,
                today, attributeRules, checks);
    }

    /**
     * Returns the check of free attributes of these operations, so that an import checks the names of a row with it.
     *
     * @return the check
     */
    AttributeRules attributeRules() {
        return attributeRules;
    }

    /**
     * Returns the same operations that read the definitions of attributes once for each kind of resource. They
     * suit a list of writes that changes no definition.
     *
     * @return the operations
     */
    AssignmentService rememberingReads() {
        return new AssignmentService(store, externalIdStore, periodsOfService, orgUnits, refItems, reportingLines,
                today, attributeRules.rememberingReads(), guards);
    }

    /**
     * An assignment after a write, the writes of the other records that the write changed, and the other assignments
     * whose read it changed.
     *
     * @param view the assignment after the write
     * @param others the writes of the other records. An earlier end ends or removes reporting lines of the
     *        assignment. A switch of the primary flag changes other assignments of the period of service.
     * @param propagated the other assignments of the person whose {@code endedOnStart} the write changed. Their
     *        versions are counted up already.
     */
    public record Written(AssignmentView view, List<Write> others, List<PropagatedChange> propagated) {
    }

    /**
     * Adds an assignment of a period of service to an org unit.
     * One period of service can have any number of assignments at the same time, in units under different roots too.
     * With no end date, the assignment lasts as long as the period of service.
     *
     * @param request the values of the request. The assignment keeps the source as the system that made it.
     * @return the new assignment, and the other assignments of the period of service that gave the primary flag to it
     * @throws FuhitoException when a value is bad, the period of service or the org unit does not cover the period, or
     *         the external ID belongs to another assignment
     */
    public Written addAssignment(AssignmentValues request) {
        NewAssignments adds = new NewAssignments(externalIds);
        String id = adds.addAssignment(request);
        adds.insertNew();
        return new Written(getAssignment(id), writesOfSwitched(adds.switched), adds.endings.changedOthers());
    }

    /**
     * Starts new assignments of one list of writes.
     *
     * @param ids finds the assignment that an ID of a system names
     * @return the new assignments
     */
    NewAssignments newAssignments(ExternalIdWrites.Lookup ids) {
        return new NewAssignments(new ExternalIdWrites(externalIdStore, ExternalId.ResourceKind.ASSIGNMENT, ids,
                guards));
    }

    /**
     * The new assignments of one list of writes. Each one is checked against the stored assignments and the new
     * ones before it. All of them are stored together.
     */
    final class NewAssignments {

        private final ExternalIdWrites ids;
        private final Map<String, Optional<PeriodOfService>> periodsOfServiceById = new HashMap<>();
        private final Map<String, Optional<ValidPeriod>> lives = new HashMap<>();
        private final Map<String, List<Assignment>> ofPeriodOfService = new HashMap<>();
        private final Map<String, Assignment> added = new LinkedHashMap<>();
        private final List<ExternalId> rows = new ArrayList<>();
        private final List<String> inserted = new ArrayList<>();
        private final Set<String> switched = new LinkedHashSet<>();
        private final EndedOnStartChanges endings = new EndedOnStartChanges(store);

        private NewAssignments(ExternalIdWrites ids) {
            this.ids = ids;
        }

        /**
         * Reads some periods of service with the rows of their assignments, and the lives of some org units, with one
         * read for each.
         *
         * @param periodOfServiceIds the IDs of the periods of service
         * @param orgUnitIds the IDs of the org units
         */
        void readAhead(Collection<String> periodOfServiceIds, Collection<String> orgUnitIds) {
            List<String> unread = periodOfServiceIds.stream().distinct().filter(id -> !ofPeriodOfService.containsKey(
                    id))
                    .toList();
            if (!unread.isEmpty()) {
                unread.forEach(id -> {
                    periodsOfServiceById.put(id, Optional.empty());
                    ofPeriodOfService.put(id, new ArrayList<>());
                });
                periodsOfService.findAll(unread).forEach(e -> periodsOfServiceById.put(e.id(), Optional.of(e)));
                store.rowsOfPeriodsOfService(unread).forEach(row -> ofPeriodOfService.get(row.periodOfServiceId()).add(
                        row));
            }
            List<String> units = orgUnitIds.stream().distinct().filter(id -> !lives.containsKey(id)).toList();
            units.forEach(id -> lives.put(id, Optional.empty()));
            if (!units.isEmpty()) {
                orgUnits.livesOf(units).forEach((id, life) -> lives.put(id, Optional.of(life)));
            }
        }

        /**
         * Finds a period of service.
         *
         * @param id the ID of the period of service
         * @return the period of service, or empty when the realm has none with the ID
         */
        Optional<PeriodOfService> periodOfService(String id) {
            return periodsOfServiceById.computeIfAbsent(id, periodsOfService::findById);
        }

        /**
         * Lets the next new assignment of a period of service read its stored rows again, after a write of them.
         *
         * @param periodOfServiceId the ID of the period of service
         */
        void forgetStoredRows(String periodOfServiceId) {
            ofPeriodOfService.remove(periodOfServiceId);
        }

        /**
         * Checks a new assignment as {@link AssignmentService#addAssignment(AssignmentValues)} does, and keeps it for
         * {@link #insertNew}.
         *
         * @param request the values of the request
         * @return the ID of the new assignment
         */
        String addAssignment(AssignmentValues request) {
            Checks.requiredValue("body", request);
            String periodOfServiceId = Checks.requiredValue("periodOfServiceId", request.periodOfServiceId());
            String orgUnitId = Checks.requiredValue("orgUnitId", request.orgUnitId());
            LocalDate from = Checks.requiredDate("validFrom", request.validFrom());
            LocalDate to = Checks.optionalDate("validTo", request.validTo());
            PeriodOfService periodOfService = periodOfService(periodOfServiceId).orElseThrow(() -> FuhitoException
                    .invalidValue("assignment.period_of_service_unknown",
                            Map.of("periodOfServiceId", periodOfServiceId)));
            ValidPeriod period = Checks.validPeriod(from, to == null ? periodOfService.period().to() : to);
            requireInsidePeriodOfService(periodOfServiceId, periodOfService.period(), period);
            requireOrgUnitCovers(orgUnitId, period, lives.computeIfAbsent(orgUnitId, AssignmentService.this::lifeOf));
            ExternalId.Pair externalId = ids.checkPair(null, request.source(), request.externalId());

            String assignmentId = newId();
            Assignment row = buildRow(newId(), assignmentId, periodOfServiceId, orgUnitId, period, request, null,
                    Checks.optionalCode("source", request.source()));
            guards.masked().requireNone(periodOfService.personId(), "attributes", row.attributes());
            guards.masked().requireNone(periodOfService.personId(), "externalId", externalId);
            List<String> holders = claimPrimary(row, request, rowsOf(periodOfServiceId), endings);
            if (!holders.isEmpty()) {
                switched.addAll(holders);
                forgetStoredRows(periodOfServiceId);
            }
            rowsOf(periodOfServiceId).add(row);
            added.put(assignmentId, row);
            endings.noteNew(List.of(row));
            ids.forNew(assignmentId, externalId).ifPresent(rows::add);
            return assignmentId;
        }

        private List<Assignment> rowsOf(String periodOfServiceId) {
            return ofPeriodOfService.computeIfAbsent(periodOfServiceId,
                    id -> new ArrayList<>(store.rowsOfPeriodOfService(id)));
        }

        /**
         * Stores the new assignments that are not stored yet, with their IDs of other systems.
         */
        void insertNew() {
            store.insertAll(List.copyOf(added.values()));
            externalIdStore.insertAll(List.copyOf(rows));
            inserted.addAll(added.keySet());
            added.clear();
            rows.clear();
        }

        /**
         * Reads the new assignments that {@link #insertNew} stored, with one read for each kind of record.
         *
         * @return the assignments, by ID
         */
        Map<String, AssignmentView> readViews() {
            return findAll(inserted);
        }

        /**
         * Finds the other assignments whose {@code endedOnStart} the new assignments that {@link #insertNew} stored
         * changed, and counts up their versions.
         *
         * @return the propagated changes by the ID of the new assignment that caused them
         */
        Map<String, List<PropagatedChange>> changedBy() {
            return endings.changedBy();
        }
    }

    /**
     * Replaces the details of an assignment from a date. The assignment keeps its ID.
     * The change lasts until the next change that is already stored, or until the assignment ends.
     * A change on the first date of stored details corrects those details.
     * The period of service and the org unit do not change. To move a person, end the assignment and add another.
     *
     * @param id the ID of the assignment
     * @param request the new details and their first date
     * @return the assignment with all its details, and the other assignments of the period of service that gave the
     *         primary flag to it
     * @throws FuhitoException when the assignment does not exist on the date or a value is bad
     */
    public Written changeDetails(String id, AssignmentValues request) {
        Checks.requiredValue("body", request);
        LocalDate from = Checks.requiredDate("validFrom", request.validFrom());
        List<Assignment> rows = requireRows(id);
        Assignment current = rows.stream()
                .filter(r -> r.period().containsDate(from))
                .findFirst()
                .orElseThrow(() -> FuhitoException.notFound("assignment.not_valid_on",
                        Map.of("id", id, "date", from.toString())));
        EndedOnStartChanges endings = new EndedOnStartChanges(store);
        endings.noteRows(rows);

        List<String> holders;
        if (current.period().from().equals(from)) {
            Assignment corrected = buildRow(current.rowId(), id, current.periodOfServiceId(), current.orgUnitId(),
                    current.period(), request, current, current.source());
            guards.masked().requireNone(ExternalId.ResourceKind.ASSIGNMENT, id, "attributes", corrected.attributes());
            holders = claimPrimary(corrected, request, endings);
            store.updateExisting(corrected);
        } else {
            List<ValidPeriod> parts = current.period().splitAt(from);
            // Build the new row first, so that a bad value fails before anything is written.
            Assignment next = buildRow(newId(), id, current.periodOfServiceId(), current.orgUnitId(), parts.get(1),
                    request, current, current.source());
            guards.masked().requireNone(ExternalId.ResourceKind.ASSIGNMENT, id, "attributes", next.attributes());
            holders = claimPrimary(next, request, endings);
            store.updateExisting(current.withPeriod(parts.getFirst()));
            store.insertNew(next);
        }
        return new Written(getAssignment(id), writesOfSwitched(holders), endings.changedOthers());
    }

    // An assignment that gave up the primary flag for some dates has new details.
    private List<Write> writesOfSwitched(Collection<String> assignmentIds) {
        if (assignmentIds.isEmpty()) {
            return List.of();
        }
        return getAll(List.copyOf(assignmentIds)).stream()
                .<Write>map(view -> new Write.OfAssignment(false, "/details", view))
                .toList();
    }

    /**
     * Sets the end of an assignment. Its history stays readable.
     * The end can move earlier or later. A later end must stay inside the period of service and the life of the org
     * unit. An earlier end also ends the reporting lines of the assignment on the date, and removes the ones that would
     * start on it or later.
     *
     * @param id the ID of the assignment
     * @param validTo the first date on which the assignment no longer holds, as {@code YYYY-MM-DD}
     * @return the assignment with all its details, and the reporting lines that the end ended or removed
     * @throws FuhitoException when the date would cut off a stored change, or the new period is not covered
     */
    public Written endAssignment(String id, String validTo) {
        EndedOnStartChanges endings = new EndedOnStartChanges(store);
        List<Write> lines = endRows(id, validTo, endings);
        return new Written(getAssignment(id), lines, endings.changedOthers());
    }

    // Gives the writes of the reporting lines that the end ended or removed.
    private List<Write> endRows(String id, String validTo, EndedOnStartChanges endings) {
        LocalDate to = Checks.requiredDate("validTo", validTo);
        List<Assignment> rows = requireRows(id);
        if (!to.isAfter(rows.getFirst().period().from())) {
            throw FuhitoException.notFound("assignment.not_valid_on", Map.of("id", id, "date", validTo));
        }
        Assignment last = rows.getLast();
        if (!to.isAfter(last.period().from())) {
            throw FuhitoException.dataConflict("assignment.later_changes_exist", Map.of("id", id, "validTo", validTo));
        }
        endings.noteRows(rows);
        setEnd(last, to, endings);
        return CutRecords.cutLines(reportingLines, List.of(id), to).values().stream()
                .flatMap(List::stream)
                .toList();
    }

    /**
     * What a move wrote.
     *
     * @param ended the assignment to the old org unit, with its end
     * @param started the assignment to the new org unit
     * @param lines the writes of the reporting lines of the old assignment that the end ended or removed
     * @param propagated the other assignments of the person whose {@code endedOnStart} the move changed. Their
     *        versions are counted up already.
     */
    public record Move(AssignmentView ended, AssignmentView started, List<Write> lines,
            List<PropagatedChange> propagated) {
    }

    /**
     * Moves a person to another org unit on a date, in one write.
     * The assignment ends on the date, and a new assignment of the same period of service to the new org unit starts on
     * the same date. The new one lasts as long as the old one would have. It keeps the occupation, the kind, the
     * primary flag, the allocation, and the attributes.
     * It keeps the job title unless the request gives one. It does not keep the head flag, the display order, the
     * work location, or the cost center, because those belong to the old org unit. The request can give new ones.
     * The reporting lines of the old assignment end with it. The new assignment has none.
     *
     * @param id the ID of the assignment to end
     * @param request the new org unit, the date, and what changes with the move
     * @return the two assignments
     * @throws FuhitoException when the assignment does not hold on the day before and on the date, has a change
     *         that is stored for the date or later, or the new org unit is the old one or does not cover the
     *         period
     */
    public Move moveAssignment(String id, MoveRequest request) {
        Checks.requiredValue("body", request);
        String orgUnitId = Checks.requiredValue("orgUnitId", request.orgUnitId());
        LocalDate date = Checks.requiredDate("validFrom", request.validFrom());
        List<Assignment> rows = requireRows(id);
        Assignment last = rows.getLast();
        if (!date.isAfter(rows.getFirst().period().from()) || !last.period().endsAfter(date)) {
            throw FuhitoException.notFound("assignment.not_valid_on", Map.of("id", id, "date", request.validFrom()));
        }
        if (orgUnitId.equals(last.orgUnitId())) {
            throw FuhitoException.invalidValue("assignment.same_org_unit", Map.of("orgUnitId", orgUnitId));
        }
        ValidPeriod period = new ValidPeriod(date, last.period().to());
        requireOrgUnitCovers(orgUnitId, period);
        String jobTitleId = request.jobTitle() == null ? last.jobTitleId()
                : idOf(RefKind.JOB_TITLE, request.jobTitle(), last.jobTitleId());
        Assignment next = new Assignment(newId(), newId(), last.periodOfServiceId(), orgUnitId, period, jobTitleId,
                last.occupationId(), last.kindId(), idOf(RefKind.WORK_LOCATION, request.workLocation(), null),
                idOf(RefKind.COST_CENTER, request.costCenter(), null), Boolean.TRUE.equals(request.head()),
                last.primary(), last.allocationPercent(), request.displayOrder() == null ? 0 : request.displayOrder(),
                last.attributes(), null, 1);
        EndedOnStartChanges endings = new EndedOnStartChanges(store);
        // The end rejects a change that is stored for the date or later, and ends the reporting lines.
        List<Write> lines = endRows(id, request.validFrom(), endings);
        store.insertNew(next);
        endings.noteNew(List.of(next));
        return new Move(getAssignment(id), getAssignment(next.assignmentId()), lines, endings.changedOthers());
    }

    /**
     * Removes the end of an assignment. The assignment then lasts as long as its period of service.
     *
     * @param id the ID of the assignment
     * @return the assignment with all its details, and the other assignments whose read the write changed
     * @throws FuhitoException when the org unit does not cover the new period
     */
    public Written removeEnd(String id) {
        List<Assignment> rows = requireRows(id);
        EndedOnStartChanges endings = new EndedOnStartChanges(store);
        endings.noteRows(rows);
        Assignment last = rows.getLast();
        LocalDate periodOfServiceEnd = periodsOfService.findById(last.periodOfServiceId()).orElseThrow().period().to();
        setEnd(last, periodOfServiceEnd, endings);
        return new Written(getAssignment(id), List.of(), endings.changedOthers());
    }

    /**
     * Notes the rows of an assignment before a write that this service does not make changes them, such as a
     * removal.
     *
     * @param id the ID of the assignment
     * @return the notes, which find the other assignments whose {@code endedOnStart} the write changed
     */
    public EndedOnStartChanges watchAssignment(String id) {
        EndedOnStartChanges endings = new EndedOnStartChanges(store);
        endings.noteRows(store.rowsOf(id));
        return endings;
    }

    private void setEnd(Assignment last, LocalDate to, EndedOnStartChanges endings) {
        Assignment changed = last.withPeriod(last.period().endingAt(to));
        boolean longer = last.period().to() != null && (to == null || to.isAfter(last.period().to()));
        if (longer) {
            PeriodOfService periodOfService = periodsOfService.findById(last.periodOfServiceId()).orElseThrow();
            requireInsidePeriodOfService(periodOfService.id(), periodOfService.period(), changed.period());
            requireOrgUnitCovers(last.orgUnitId(), changed.period());
            if (changed.primary()) {
                claimPrimary(changed, new AssignmentValues(null, null, null, null, null, null, null, null, true,
                        false, null, null, null, null, null), endings);
            }
        }
        store.updateExisting(changed);
    }

    /**
     * Returns an assignment with its details over time.
     * The work location and the cost center that apply to each period are the ones on its date nearest to today.
     *
     * @param id the ID of the assignment
     * @return the assignment
     * @throws FuhitoException when the assignment does not exist
     */
    public AssignmentView getAssignment(String id) {
        return getAll(List.of(id)).getFirst();
    }

    /**
     * Returns several assignments with their details over time, as {@link #getAssignment} does for each.
     *
     * @param ids the IDs of the assignments
     * @return the assignments, in the order of the IDs
     * @throws FuhitoException when an assignment does not exist
     */
    public List<AssignmentView> getAll(List<String> ids) {
        Map<String, List<Assignment>> rowsById = store.rowsOf(ids).stream()
                .collect(Collectors.groupingBy(Assignment::assignmentId));
        for (String id : ids) {
            if (!rowsById.containsKey(id)) {
                throw FuhitoException.notFound("assignment.not_found", Map.of("id", id));
            }
        }
        return toViews(ids, rowsById);
    }

    /**
     * Finds several assignments with their details over time, as {@link #getAssignment} returns each.
     *
     * @param ids the IDs of the assignments
     * @return the assignments that the realm has, by ID
     */
    Map<String, AssignmentView> findAll(Collection<String> ids) {
        Map<String, List<Assignment>> rowsById = store.rowsOf(ids).stream()
                .collect(Collectors.groupingBy(Assignment::assignmentId));
        Map<String, AssignmentView> found = new HashMap<>();
        toViews(List.copyOf(rowsById.keySet()), rowsById).forEach(view -> found.put(view.assignmentId(), view));
        return found;
    }

    private List<AssignmentView> toViews(List<String> ids, Map<String, List<Assignment>> rowsById) {
        Map<String, LocalDate> unitDates = today.ofUnits(ids.stream()
                .map(id -> rowsById.get(id).getFirst().orgUnitId()).toList());
        Map<String, LocalDate> dates = new HashMap<>();
        for (String id : ids) {
            dates.put(id, unitDates.get(rowsById.get(id).getFirst().orgUnitId()));
        }
        Map<String, String> userIds = new HashMap<>();
        periodsOfService.findAll(rowsById.values().stream().map(rows -> rows.getFirst().periodOfServiceId()).toList())
                .forEach(periodOfService -> userIds.put(periodOfService.id(), periodOfService.userId()));
        List<Assignment> all = ids.stream().flatMap(id -> rowsById.get(id).stream()).toList();
        Function<String, String> code = RefItemLookup.codeLookup(refItems, all.stream()
                .flatMap(row -> Stream.of(row.jobTitleId(), row.occupationId(), row.kindId())));
        List<LocationAndCost> places = UnitPlaces.ofRows(all, row -> dates.get(row.assignmentId()), orgUnits,
                refItems);
        Map<String, List<Assignment>> ended = store.endedOnStart(ids);
        List<AssignmentView> views = new ArrayList<>();
        int at = 0;
        for (String id : ids) {
            List<Assignment> rows = rowsById.get(id);
            List<LocationAndCost> ofRows = places.subList(at, at + rows.size());
            at += rows.size();
            views.add(new AssignmentView(id, userIds.get(rows.getFirst().periodOfServiceId()),
                    new ValidPeriod(rows.getFirst().period().from(), rows.getLast().period().to()),
                    IntStream.range(0, rows.size())
                            .mapToObj(i -> toViewRow(rows.get(i), code, ofRows.get(i)))
                            .toList(), ended.getOrDefault(id, List.of())));
        }
        return views;
    }

    /**
     * Returns the version of an assignment.
     *
     * @param id the ID of the assignment
     * @return the number that each write of the assignment counts up
     * @throws FuhitoException when the assignment does not exist
     */
    public long versionOf(String id) {
        return requireRows(id).getFirst().version();
    }

    private static AssignmentView.Row toViewRow(Assignment row, Function<String, String> code, LocationAndCost places) {
        return new AssignmentView.Row(row, code.apply(row.jobTitleId()), code.apply(row.occupationId()),
                code.apply(row.kindId()), places);
    }

    /**
     * Lists a page of the assignments that hold on a date, by ID, each with its details over time.
     * The rows have their own work location and cost center, and not the ones that apply. The assignments that end on
     * the start of each one are not read.
     *
     * @param date the date
     * @param afterId the ID of the assignment after which the page starts, or null for the start
     * @param max the largest number of assignments to return
     * @return the assignments of the page
     */
    public List<AssignmentView> listOn(LocalDate date, String afterId, int max) {
        List<String> ids = store
                .searchOn(new AssignmentStore.AssignmentFilter(null, null, null, null, date), afterId, 0, max)
                .stream()
                .map(Assignment::assignmentId)
                .toList();
        Map<String, List<Assignment>> rowsById = store.rowsOf(ids).stream()
                .collect(Collectors.groupingBy(Assignment::assignmentId));
        Map<String, PeriodOfService> periodsOfServiceById = periodsOfService.findAll(rowsById.values().stream()
                        .map(rows -> rows.getFirst().periodOfServiceId()).distinct().toList()).stream()
                .collect(Collectors.toMap(PeriodOfService::id, Function.identity()));
        Function<String, String> code = RefItemLookup.codeLookup(refItems, rowsById.values().stream()
                .flatMap(List::stream)
                .flatMap(row -> Stream.of(row.jobTitleId(), row.occupationId(), row.kindId(), row.workLocationId(),
                        row.costCenterId())));
        return ids.stream().map(id -> {
            List<Assignment> rows = rowsById.get(id);
            PeriodOfService periodOfService = periodsOfServiceById.get(rows.getFirst().periodOfServiceId());
            return new AssignmentView(id, periodOfService == null ? null : periodOfService.userId(),
                    new ValidPeriod(rows.getFirst().period().from(), rows.getLast().period().to()),
                    rows.stream()
                            .map(r -> toViewRow(r, code, UnitPlaces.ownOfRow(r, code)))
                            .toList(), List.of());
        }).toList();
    }

    // A period of service has at most one primary assignment on any date.
    private List<String> claimPrimary(Assignment claimant, AssignmentValues request, EndedOnStartChanges endings) {
        return claimPrimary(claimant, request, store.rowsOfPeriodOfService(claimant.periodOfServiceId()), endings);
    }

    // Gives the assignments whose rows held the flag and gave it to the claimant. Those rows changed.
    private List<String> claimPrimary(Assignment claimant, AssignmentValues request,
            List<Assignment> ofPeriodOfService, EndedOnStartChanges endings) {
        if (!claimant.primary()) {
            if (Boolean.TRUE.equals(request.switchPrimary())) {
                throw FuhitoException.invalidValue("assignment.switch_primary_unused", Map.of());
            }
            return List.of();
        }
        List<Assignment> holders = ofPeriodOfService.stream()
                .filter(other -> other.primary() && !other.assignmentId().equals(claimant.assignmentId())
                        && other.period().overlapsPeriod(claimant.period()))
                .sorted(Comparator.comparing((Assignment other) -> other.period().from())
                        .thenComparing(Assignment::rowId))
                .toList();
        if (holders.isEmpty()) {
            return List.of();
        }
        if (!Boolean.TRUE.equals(request.switchPrimary())) {
            throw FuhitoException.dataConflict("assignment.primary_exists", Map.of("periodOfServiceId",
                    claimant.periodOfServiceId(), "assignmentId", holders.getFirst().assignmentId(), "validFrom",
                    claimant.period().from().toString()));
        }
        List<String> ids = holders.stream().map(Assignment::assignmentId).distinct().toList();
        endings.noteRows(ofPeriodOfService.stream().filter(row -> ids.contains(row.assignmentId())).toList());
        holders.forEach(holder -> releasePrimary(holder, claimant.period()));
        return ids;
    }

    // Splits the holder so that it stays primary before and after the period, and is not primary inside it.
    private void releasePrimary(Assignment holder, ValidPeriod period) {
        ValidPeriod shared = holder.period().sharedPeriod(period).orElseThrow();
        boolean startsBefore = holder.period().from().isBefore(shared.from());
        boolean endsAfter = shared.to() != null
                && holder.period().endsAfter(shared.to());
        if (startsBefore) {
            store.updateExisting(holder.withPeriod(new ValidPeriod(holder.period().from(), shared.from())));
            store.insertNew(holder.copyForPeriod(newId(), shared, false));
        } else {
            store.updateExisting(holder.copyForPeriod(holder.rowId(), shared, false));
        }
        if (endsAfter) {
            store.insertNew(holder.copyForPeriod(newId(), new ValidPeriod(shared.to(), holder.period().to()), true));
        }
    }

    private List<Assignment> requireRows(String id) {
        List<Assignment> rows = store.rowsOf(id);
        if (rows.isEmpty()) {
            throw FuhitoException.notFound("assignment.not_found", Map.of("id", id));
        }
        return rows;
    }

    // The org unit must exist on every date of the assignment.
    private void requireOrgUnitCovers(String orgUnitId, ValidPeriod period) {
        requireOrgUnitCovers(orgUnitId, period, lifeOf(orgUnitId));
    }

    private Optional<ValidPeriod> lifeOf(String orgUnitId) {
        return Optional.ofNullable(orgUnits.livesOf(List.of(orgUnitId)).get(orgUnitId));
    }

    /**
     * Requires that a row of an assignment lies inside its period of service.
     *
     * @param periodOfServiceId the ID of the period of service
     * @param periodOfService the period of the period of service
     * @param period the period of the row
     * @throws FuhitoException when the row is not inside the period of service
     */
    static void requireInsidePeriodOfService(String periodOfServiceId, ValidPeriod periodOfService,
            ValidPeriod period) {
        if (!periodOfService.enclosesPeriod(period)) {
            throw FuhitoException.dataConflict("assignment.outside_period_of_service", Map.of("periodOfServiceId",
                    periodOfServiceId, "validFrom", period.from().toString()));
        }
    }

    /**
     * Requires that the org unit of a row of an assignment exists on every date of the row.
     *
     * @param orgUnitId the ID of the org unit
     * @param period the period of the row
     * @param unitLife the life of the org unit, or empty when the realm has no such unit
     * @throws FuhitoException when the realm has no such unit, or it does not exist on a date of the row
     */
    static void requireOrgUnitCovers(String orgUnitId, ValidPeriod period, Optional<ValidPeriod> unitLife) {
        ValidPeriod life = unitLife.orElseThrow(() -> FuhitoException.invalidValue("assignment.org_unit_unknown",
                Map.of("orgUnitId", orgUnitId)));
        if (!life.enclosesPeriod(period)) {
            throw FuhitoException.dataConflict("assignment.org_unit_not_valid",
                    Map.of("orgUnitId", orgUnitId, "validFrom", period.from().toString()));
        }
    }

    // A row may keep a reference item that was deactivated after the row got it.
    private Assignment buildRow(String rowId, String assignmentId, String periodOfServiceId, String orgUnitId,
            ValidPeriod period, AssignmentValues values, Assignment current, String source) {
        return new Assignment(rowId, assignmentId, periodOfServiceId, orgUnitId, period,
                idOf(RefKind.JOB_TITLE, values.jobTitle(), current == null ? null : current.jobTitleId()),
                idOf(RefKind.OCCUPATION, values.occupation(), current == null ? null : current.occupationId()),
                idOf(RefKind.ASSIGNMENT_KIND, values.kind(), current == null ? null : current.kindId()),
                idOf(RefKind.WORK_LOCATION, values.workLocation(), current == null ? null : current.workLocationId()),
                idOf(RefKind.COST_CENTER, values.costCenter(), current == null ? null : current.costCenterId()),
                Boolean.TRUE.equals(values.head()),
                Boolean.TRUE.equals(values.primary()),
                Checks.optionalPercent("allocationPercent", values.allocationPercent()),
                values.displayOrder() == null ? 0 : values.displayOrder(),
                attributeRules.checkAttributes(AttributeDefinition.Target.ASSIGNMENT, values.attributes()),
                source, current == null ? 1 : current.version());
    }

    private String idOf(RefKind kind, String code, String currentId) {
        if (code == null) {
            return null;
        }
        return refItems.findByCode(kind, code)
                .filter(item -> item.active() || item.id().equals(currentId))
                .map(RefItem::id)
                .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                        Map.of("kind", kind.name(), "code", code)));
    }

    private static String newId() {
        return UUID.randomUUID().toString();
    }
}
