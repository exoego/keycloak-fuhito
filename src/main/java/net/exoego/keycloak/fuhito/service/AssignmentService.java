package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;

import static net.exoego.keycloak.fuhito.service.AssignmentRules.requireInsidePeriodOfService;

/**
 * Operations on the assignments of one realm.
 */
public class AssignmentService {

    private final AssignmentStore store;
    private final ExternalIdStore externalIdStore;
    private final ExternalIdWrites<AssignmentId> externalIds;
    private final PeriodOfServiceStore periodsOfService;
    private final OrgUnitStore orgUnits;
    private final RefItemStore refItems;
    private final ReportingLineStore reportingLines;
    private final Today today;
    private final AttributeRules attributeRules;
    private final Guards guards;
    private final AssignmentRules rules;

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
        this.externalIds = new ExternalIdWrites<>(externalIds, IdKind.ASSIGNMENT, guards);
        this.periodsOfService = periodsOfService;
        this.orgUnits = orgUnits;
        this.refItems = refItems;
        this.rules = new AssignmentRules(store, orgUnits, refItems, attributeRules);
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
        NewAssignments adds = newAssignments(externalIds);
        AssignmentId id = adds.addAssignment(request);
        adds.insertNew();
        return new Written(getAssignment(id), writesOfSwitched(adds.switched), adds.endings.changedOthers());
    }

    /**
     * Starts new assignments of one list of writes.
     *
     * @param ids finds the assignment that an ID of a system names
     * @return the new assignments
     */
    NewAssignments newAssignments(ExternalIdWrites.Lookup<AssignmentId> ids) {
        return newAssignments(new ExternalIdWrites<>(externalIdStore, IdKind.ASSIGNMENT, ids, guards));
    }

    private NewAssignments newAssignments(ExternalIdWrites<AssignmentId> ids) {
        return new NewAssignments(this, rules, ids, store, externalIdStore, periodsOfService, orgUnits, guards);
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
    public Written changeDetails(AssignmentId id, AssignmentValues request) {
        Checks.requiredValue("body", request);
        LocalDate from = Checks.requiredValue("validFrom", request.validFrom());
        List<Assignment> rows = requireRows(id);
        Assignment current = rows.stream()
                .filter(r -> r.period().containsDate(from))
                .findFirst()
                .orElseThrow(() -> FuhitoException.notFound("assignment.not_valid_on",
                        Map.of("id", id, "date", from.toString())));
        EndedOnStartChanges endings = new EndedOnStartChanges(store);
        endings.noteRows(rows);

        List<AssignmentId> holders;
        if (current.period().from().equals(from)) {
            Assignment corrected = rules.buildRow(current.rowId(), id, current.periodOfServiceId(), current.orgUnitId(),
                    current.period(), request, current, current.source());
            guards.masked().requireNone(ExternalIdRow.ResourceKind.ASSIGNMENT, id.value(), "attributes",
                    corrected.attributes());
            holders = rules.claimPrimary(corrected, request, endings);
            store.updateExisting(corrected);
        } else {
            List<ValidPeriod> parts = current.period().splitAt(from);
            // Build the new row first, so that a bad value fails before anything is written.
            Assignment next = rules.buildRow(ExtensionId.randomId(AssignmentRowId::new), id,
                    current.periodOfServiceId(), current.orgUnitId(), parts.get(1), request, current, current.source());
            guards.masked().requireNone(ExternalIdRow.ResourceKind.ASSIGNMENT, id.value(), "attributes",
                    next.attributes());
            holders = rules.claimPrimary(next, request, endings);
            store.updateExisting(current.withPeriod(parts.getFirst()));
            store.insertNew(next);
        }
        return new Written(getAssignment(id), writesOfSwitched(holders), endings.changedOthers());
    }

    // An assignment that gave up the primary flag for some dates has new details.
    private List<Write> writesOfSwitched(Collection<AssignmentId> assignmentIds) {
        if (assignmentIds.isEmpty()) {
            return List.of();
        }
        return getAll(List.copyOf(assignmentIds)).stream()
                .<Write>map(view -> new AssignmentWrite(false, "/details", view))
                .toList();
    }

    /**
     * Sets the end of an assignment. Its history stays readable.
     * The end can move earlier or later. A later end must stay inside the period of service and the life of the org
     * unit. An earlier end also ends the reporting lines of the assignment on the date, and removes the ones that would
     * start on it or later.
     *
     * @param id the ID of the assignment
     * @param validTo the first date on which the assignment no longer holds
     * @return the assignment with all its details, and the reporting lines that the end ended or removed
     * @throws FuhitoException when the date would cut off a stored change, or the new period is not covered
     */
    public Written endAssignment(AssignmentId id, LocalDate validTo) {
        EndedOnStartChanges endings = new EndedOnStartChanges(store);
        List<Write> lines = endRows(id, validTo, endings);
        return new Written(getAssignment(id), lines, endings.changedOthers());
    }

    // Gives the writes of the reporting lines that the end ended or removed.
    private List<Write> endRows(AssignmentId id, LocalDate validTo, EndedOnStartChanges endings) {
        LocalDate to = Checks.requiredValue("validTo", validTo);
        List<Assignment> rows = requireRows(id);
        if (!to.isAfter(rows.getFirst().period().from())) {
            throw FuhitoException.notFound("assignment.not_valid_on", Map.of("id", id, "date", to.toString()));
        }
        Assignment last = rows.getLast();
        if (!to.isAfter(last.period().from())) {
            throw FuhitoException.dataConflict("assignment.later_changes_exist",
                    Map.of("id", id, "validTo", to.toString()));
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
    public Move moveAssignment(AssignmentId id, MoveRequest request) {
        Checks.requiredValue("body", request);
        OrgUnitId orgUnitId = Checks.requiredValue("orgUnitId", request.orgUnitId());
        LocalDate date = Checks.requiredValue("validFrom", request.validFrom());
        List<Assignment> rows = requireRows(id);
        Assignment last = rows.getLast();
        if (!date.isAfter(rows.getFirst().period().from()) || !last.period().endsAfter(date)) {
            throw FuhitoException.notFound("assignment.not_valid_on", Map.of("id", id, "date", date.toString()));
        }
        if (orgUnitId.equals(last.orgUnitId())) {
            throw FuhitoException.invalidValue("assignment.same_org_unit", Map.of("orgUnitId", orgUnitId));
        }
        ValidPeriod period = new ValidPeriod(date, last.period().to());
        rules.requireOrgUnitCovers(orgUnitId, period);
        RefItemId jobTitleId = request.jobTitle() == null ? last.jobTitleId()
                : rules.usableItemId(RefKind.JOB_TITLE, request.jobTitle(), last.jobTitleId());
        Assignment next = new Assignment(ExtensionId.randomId(AssignmentRowId::new),
                ExtensionId.randomId(AssignmentId::new), last.periodOfServiceId(), orgUnitId, period, jobTitleId,
                last.occupationId(), last.kindId(),
                rules.usableItemId(RefKind.WORK_LOCATION, request.workLocation(), null),
                rules.usableItemId(RefKind.COST_CENTER, request.costCenter(), null),
                Boolean.TRUE.equals(request.head()), last.primary(), last.allocationPercent(),
                request.displayOrder() == null ? 0 : request.displayOrder(), last.attributes(), null, 1);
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
    public Written removeEnd(AssignmentId id) {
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
    public EndedOnStartChanges watchAssignment(AssignmentId id) {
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
            rules.requireOrgUnitCovers(last.orgUnitId(), changed.period());
            if (changed.primary()) {
                rules.claimPrimary(changed, new AssignmentValues(null, null, null, null, null, null, null, null, true,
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
    public AssignmentView getAssignment(AssignmentId id) {
        return getAll(List.of(id)).getFirst();
    }

    /**
     * Returns several assignments with their details over time, as {@link #getAssignment} does for each.
     *
     * @param ids the IDs of the assignments
     * @return the assignments, in the order of the IDs
     * @throws FuhitoException when an assignment does not exist
     */
    public List<AssignmentView> getAll(List<AssignmentId> ids) {
        Map<AssignmentId, List<Assignment>> rowsById = store.rowsOf(ids).stream()
                .collect(Collectors.groupingBy(Assignment::assignmentId));
        for (AssignmentId id : ids) {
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
    Map<AssignmentId, AssignmentView> findAll(Collection<AssignmentId> ids) {
        Map<AssignmentId, List<Assignment>> rowsById = store.rowsOf(ids).stream()
                .collect(Collectors.groupingBy(Assignment::assignmentId));
        Map<AssignmentId, AssignmentView> found = new HashMap<>();
        toViews(List.copyOf(rowsById.keySet()), rowsById).forEach(view -> found.put(view.assignmentId(), view));
        return found;
    }

    private List<AssignmentView> toViews(List<AssignmentId> ids, Map<AssignmentId, List<Assignment>> rowsById) {
        Map<OrgUnitId, LocalDate> unitDates = today.ofUnits(ids.stream()
                .map(id -> rowsById.get(id).getFirst().orgUnitId()).toList());
        Map<AssignmentId, LocalDate> dates = new HashMap<>();
        for (AssignmentId id : ids) {
            dates.put(id, unitDates.get(rowsById.get(id).getFirst().orgUnitId()));
        }
        Map<PeriodOfServiceId, UserId> userIds = new HashMap<>();
        periodsOfService.findAll(rowsById.values().stream().map(rows -> rows.getFirst().periodOfServiceId()).toList())
                .forEach(periodOfService -> userIds.put(periodOfService.id(), periodOfService.userId()));
        List<Assignment> all = ids.stream().flatMap(id -> rowsById.get(id).stream()).toList();
        Function<RefItemId, String> code = RefItemLookup.codeLookup(refItems, all.stream()
                .flatMap(row -> Stream.of(row.jobTitleId(), row.occupationId(), row.kindId())));
        List<LocationAndCost> places = UnitPlaces.ofRows(all, row -> dates.get(row.assignmentId()), orgUnits,
                refItems);
        Map<AssignmentId, List<Assignment>> ended = store.endedOnStart(ids);
        List<AssignmentView> views = new ArrayList<>();
        int at = 0;
        for (AssignmentId id : ids) {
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
    public long versionOf(AssignmentId id) {
        return requireRows(id).getFirst().version();
    }

    private static AssignmentView.Row toViewRow(Assignment row, Function<RefItemId, String> code,
            LocationAndCost places) {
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
        List<AssignmentId> ids = store
                .searchOn(new AssignmentStore.AssignmentFilter(null, null, null, null, date), afterId, 0, max)
                .stream()
                .map(Assignment::assignmentId)
                .toList();
        Map<AssignmentId, List<Assignment>> rowsById = store.rowsOf(ids).stream()
                .collect(Collectors.groupingBy(Assignment::assignmentId));
        Map<PeriodOfServiceId, PeriodOfService> periodsOfServiceById = periodsOfService.findAll(rowsById.values()
                        .stream().map(rows -> rows.getFirst().periodOfServiceId()).distinct().toList()).stream()
                .collect(Collectors.toMap(PeriodOfService::id, Function.identity()));
        Function<RefItemId, String> code = RefItemLookup.codeLookup(refItems, rowsById.values().stream()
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

    private List<Assignment> requireRows(AssignmentId id) {
        List<Assignment> rows = store.rowsOf(id);
        if (rows.isEmpty()) {
            throw FuhitoException.notFound("assignment.not_found", Map.of("id", id));
        }
        return rows;
    }
}
