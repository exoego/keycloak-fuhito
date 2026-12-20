package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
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
 * The new assignments of one list of writes. Each one is checked against the stored assignments and the new
 * ones before it. All of them are stored together.
 */
final class NewAssignments {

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
    private final Map<PeriodOfServiceId, Optional<PeriodOfService>> periodsOfServiceById = new HashMap<>();
    private final Map<OrgUnitId, Optional<ValidPeriod>> lives = new HashMap<>();
    private final Map<PeriodOfServiceId, List<Assignment>> ofPeriodOfService = new HashMap<>();
    private final Map<AssignmentId, Assignment> added = new LinkedHashMap<>();
    private final List<ExternalIdRow> rows = new ArrayList<>();
    private final List<AssignmentId> inserted = new ArrayList<>();

    NewAssignments(AssignmentService service, AssignmentRules rules, ExternalIdWrites<AssignmentId> ids,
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
     * {@link #insertNew}.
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
        ExternalIdRow.Pair externalId = ids.checkPair(null, request.source(), request.externalId());

        AssignmentId assignmentId = ExtensionId.randomId(AssignmentId::new);
        Assignment row = rules.buildRow(ExtensionId.randomId(AssignmentRowId::new), assignmentId, periodOfServiceId,
                orgUnitId, period, request, null, Checks.optionalCode("source", request.source()));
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

    private List<Assignment> rowsOf(PeriodOfServiceId periodOfServiceId) {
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
    Map<AssignmentId, AssignmentView> readViews() {
        return service.findAll(inserted);
    }

    /**
     * Finds the other assignments whose {@code endedOnStart} the new assignments that {@link #insertNew} stored
     * changed, and counts up their versions.
     *
     * @return the propagated changes by the ID of the new assignment that caused them
     */
    Map<AssignmentId, List<PropagatedChange>> changedBy() {
        return endings.changedBy();
    }
}
