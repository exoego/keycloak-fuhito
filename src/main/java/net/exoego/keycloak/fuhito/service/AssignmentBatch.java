package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;

import static net.exoego.keycloak.fuhito.service.AssignmentRules.requireInsidePeriodOfService;
import static net.exoego.keycloak.fuhito.service.AssignmentRules.requireOrgUnitCovers;

/**
 * The new assignments and the new details of assignments of one list of writes. Each one is checked against the stored
 * assignments and the ones before it. All of them are stored together.
 */
final class AssignmentBatch {

    final Set<AssignmentId> switched = new LinkedHashSet<>();
    final EndedOnStartChanges endings;

    private final AssignmentService service;
    private final AssignmentRules rules;
    private final ExternalIdWrites<AssignmentId> ids;
    private final AssignmentStore store;
    private final ExternalIdStore externalIdStore;
    private final PeriodOfServiceStore periodsOfService;
    private final OrgUnitStore orgUnits;
    private final Guards guards;
    private final OrgUnitAccess units;
    private final Map<PeriodOfServiceId, Optional<PeriodOfService>> periodsOfServiceById = new HashMap<>();
    private final Map<OrgUnitId, Optional<ValidPeriod>> lives = new HashMap<>();
    private final Map<PeriodOfServiceId, List<Assignment>> ofPeriodOfService = new HashMap<>();
    private final Map<AssignmentId, Assignment> added = new LinkedHashMap<>();
    private final List<ExternalIdRow> rows = new ArrayList<>();
    private final List<AssignmentId> inserted = new ArrayList<>();
    // The new details that are not stored yet.
    private final List<Assignment> updates = new ArrayList<>();
    private final List<Assignment> splits = new ArrayList<>();
    private final Set<AssignmentId> changed = new LinkedHashSet<>();
    private final Set<PeriodOfServiceId> changedPeriods = new HashSet<>();
    private final Map<AssignmentId, AssignmentView> changedViews = new HashMap<>();

    AssignmentBatch(AssignmentService service, AssignmentRules rules, ExternalIdWrites<AssignmentId> ids,
            AssignmentStore store, ExternalIdStore externalIdStore, PeriodOfServiceStore periodsOfService,
            OrgUnitStore orgUnits, Guards guards) {
        this.service = service;
        this.rules = rules;
        this.ids = ids;
        this.store = store;
        this.externalIdStore = externalIdStore;
        this.periodsOfService = periodsOfService;
        this.orgUnits = orgUnits;
        this.guards = guards;
        this.units = guards.units().rememberingReads();
        this.endings = new EndedOnStartChanges(store);
    }

    /**
     * Reads some periods of service with the rows of their assignments, and the lives of some org units, with one
     * read for each.
     *
     * @param periodOfServiceIds the IDs of the periods of service
     * @param orgUnitIds the IDs of the org units
     */
    void readAhead(Collection<PeriodOfServiceId> periodOfServiceIds, Collection<OrgUnitId> orgUnitIds) {
        List<PeriodOfServiceId> unread = periodOfServiceIds.stream().distinct()
                .filter(id -> !ofPeriodOfService.containsKey(id)).toList();
        if (!unread.isEmpty()) {
            unread.forEach(id -> {
                periodsOfServiceById.put(id, Optional.empty());
                ofPeriodOfService.put(id, new ArrayList<>());
            });
            periodsOfService.findAll(unread).forEach(e -> periodsOfServiceById.put(e.id(), Optional.of(e)));
            store.rowsOfPeriodsOfService(unread).forEach(row -> ofPeriodOfService.get(row.periodOfServiceId()).add(
                    row));
        }
        List<OrgUnitId> units = orgUnitIds.stream().distinct().filter(id -> !lives.containsKey(id)).toList();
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
    Optional<PeriodOfService> periodOfService(PeriodOfServiceId id) {
        return periodsOfServiceById.computeIfAbsent(id, periodsOfService::findById);
    }

    /**
     * Lets the next new assignment of a period of service read its stored rows again, after a write of them.
     *
     * @param periodOfServiceId the ID of the period of service
     */
    // sloplint-allow(slop/passthrough-wrapper): the callers would get the whole map, not only this removal
    void forgetStoredRows(PeriodOfServiceId periodOfServiceId) {
        ofPeriodOfService.remove(periodOfServiceId);
    }

    /**
     * Checks a new assignment as {@link AssignmentService#addAssignment(AssignmentValues)} does, and keeps it for
     * {@link #storePending}.
     *
     * @param request the values of the request
     * @return the ID of the new assignment
     */
    AssignmentId addAssignment(AssignmentValues request) {
        Checks.requiredValue("body", request);
        PeriodOfServiceId periodOfServiceId = Checks.requiredValue("periodOfServiceId", request.periodOfServiceId());
        OrgUnitId orgUnitId = Checks.requiredValue("orgUnitId", request.orgUnitId());
        LocalDate from = Checks.requiredValue("validFrom", request.validFrom());
        PeriodOfService periodOfService = periodOfService(periodOfServiceId).orElseThrow(() -> FuhitoException
                .invalidValue("assignment.period_of_service_unknown",
                        Map.of("periodOfServiceId", periodOfServiceId)));
        ValidPeriod period = Checks.validPeriod(from,
                request.validTo() == null ? periodOfService.period().to() : request.validTo());
        requireInsidePeriodOfService(periodOfServiceId, periodOfService.period(), period);
        requireOrgUnitCovers(orgUnitId, period, lives.computeIfAbsent(orgUnitId, rules::lifeOf));
        units.requireUnit(orgUnitId, period);
        ExternalIdRow.Pair externalId = ids.checkPair(null, request.source(), request.externalId());

        AssignmentId assignmentId = ExtensionId.randomId(AssignmentId::new);
        var placement = new AssignmentRules.Placement(ExtensionId.randomId(AssignmentRowId::new), assignmentId,
                periodOfServiceId, orgUnitId, period);
        Assignment row = rules.buildRow(placement, request, null, request.source());
        guards.masked().requireNone(periodOfService.personId(), "attributes", row.attributes());
        guards.masked().requireNone(periodOfService.personId(), "externalId", externalId);
        List<AssignmentId> holders = rules.claimPrimary(row, request, rowsOf(periodOfServiceId), endings);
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

    /**
     * Checks new details of a stored assignment as {@link AssignmentService#changeDetails} does, and keeps them for
     * {@link #storePending}. No other assignment gives the primary flag to it.
     *
     * @param rows every row of the assignment, which no pending write changes
     * @param request the new details and their first date
     */
    void changeDetails(List<Assignment> rows, AssignmentValues request) {
        AssignmentRules.DetailChange change = rules.checkedDetails(rows, request);
        Assignment claimant = change.claimant();
        units.requireUnit(claimant.orgUnitId(), claimant.period());
        PeriodOfServiceId periodOfServiceId = claimant.periodOfServiceId();
        guards.masked().requireNone(claimant.assignmentId(), "attributes", claimant.attributes());
        rules.claimPrimary(claimant, request, rowsOf(periodOfServiceId), endings);
        // The database refuses two primary rows on one date after each statement. So the row that gave up the flag
        // is stored before this one takes it.
        if (claimant.primary() && changedPeriods.contains(periodOfServiceId)) {
            storePending();
        }
        endings.noteRows(rows);
        List<Assignment> ofPeriod = rowsOf(periodOfServiceId);
        Assignment update = change.shortened() == null ? claimant : change.shortened();
        ofPeriod.replaceAll(row -> row.rowId().equals(update.rowId()) ? update : row);
        updates.add(update);
        if (change.shortened() != null) {
            ofPeriod.add(claimant);
            splits.add(claimant);
        }
        changed.add(claimant.assignmentId());
        changedPeriods.add(periodOfServiceId);
    }

    private List<Assignment> rowsOf(PeriodOfServiceId periodOfServiceId) {
        return ofPeriodOfService.computeIfAbsent(periodOfServiceId,
                id -> new ArrayList<>(store.rowsOfPeriodOfService(id)));
    }

    /**
     * Stores the new assignments that are not stored yet, with their IDs of other systems, and the new details.
     */
    void storePending() {
        // A stored row gets shorter before the row that follows it.
        if (!changed.isEmpty()) {
            store.updateAll(List.copyOf(updates));
            store.insertAll(List.copyOf(splits));
            changedViews.putAll(service.findAll(changed));
            updates.clear();
            splits.clear();
            changed.clear();
            changedPeriods.clear();
        }
        store.insertAll(List.copyOf(added.values()));
        externalIdStore.insertAll(List.copyOf(rows));
        inserted.addAll(added.keySet());
        added.clear();
        rows.clear();
    }

    /**
     * Reads the assignments that {@link #storePending} stored, with one read for each kind of record.
     *
     * @return the assignments, by ID
     */
    Map<AssignmentId, AssignmentView> readViews() {
        Map<AssignmentId, AssignmentView> views = new HashMap<>(changedViews);
        views.putAll(service.findAll(inserted));
        return views;
    }

    /**
     * Finds the other assignments whose {@code endedOnStart} the writes that {@link #storePending} stored changed, and
     * counts up their versions.
     *
     * @return the propagated changes by the ID of the assignment that caused them
     */
    Map<AssignmentId, List<PropagatedChange>> changedBy() {
        return endings.changedBy();
    }
}
