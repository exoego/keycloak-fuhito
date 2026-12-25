package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTerms;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTermsId;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;
import net.exoego.keycloak.fuhito.store.UnitRoleStore;

/**
 * Writes the end of periods of service. An end also ends the terms, the assignments, the roles over org units, and
 * the reporting lines of a period of service on its date, and removes the ones that would start on that date or
 * later.
 */
final class PeriodOfServiceEnds {

    private final PeriodOfServiceStore store;
    private final AssignmentStore assignments;
    private final RefItemStore refItems;
    private final Employers employers;
    private final ReportingLineStore reportingLines;
    private final UnitRoleStore unitRoles;

    PeriodOfServiceEnds(PeriodOfServiceStore store, AssignmentStore assignments, RefItemStore refItems,
            Employers employers, ReportingLineStore reportingLines, UnitRoleStore unitRoles) {
        this.store = store;
        this.assignments = assignments;
        this.refItems = refItems;
        this.employers = employers;
        this.reportingLines = reportingLines;
        this.unitRoles = unitRoles;
    }

    Map<PeriodOfServiceId, CutRecords> setEnd(List<PeriodOfService> periodsOfService, LocalDate to,
            Function<PeriodOfService, RefItemId> endReasonId) {
        checkEnd(periodsOfService, to);
        List<Assignment> rows = to == null ? List.of()
                : assignments.rowsOfPeriodsOfService(periodsOfService.stream().map(PeriodOfService::id).toList());
        EndedOnStartChanges endings = new EndedOnStartChanges(assignments);
        Map<PeriodOfServiceId, CutRecords> cuts = writeEnd(periodsOfService, to, endReasonId, rows, endings);
        return withPropagated(cuts, endings.changedBy(), periodOfServiceOf(rows));
    }

    static Map<AssignmentId, PeriodOfServiceId> periodOfServiceOf(List<Assignment> rows) {
        Map<AssignmentId, PeriodOfServiceId> periodOfServiceOf = new HashMap<>();
        rows.forEach(row -> periodOfServiceOf.put(row.assignmentId(), row.periodOfServiceId()));
        return periodOfServiceOf;
    }

    // The records of each end get the propagated changes that the assignments of its period of service caused.
    static Map<PeriodOfServiceId, CutRecords> withPropagated(Map<PeriodOfServiceId, CutRecords> cuts,
            Map<AssignmentId, List<PropagatedChange>> changed, Map<AssignmentId, PeriodOfServiceId> periodOfServiceOf) {
        if (changed.isEmpty()) {
            return cuts;
        }
        Map<PeriodOfServiceId, List<PropagatedChange>> byPeriodOfService = new HashMap<>();
        changed.forEach((assignmentId, propagated) -> byPeriodOfService.computeIfAbsent(periodOfServiceOf.get(
                assignmentId), any -> new ArrayList<>()).addAll(propagated));
        Map<PeriodOfServiceId, CutRecords> all = new HashMap<>();
        cuts.forEach((id, cut) -> all.put(id, new CutRecords(cut.assignmentIds(), cut.others(),
                List.copyOf(byPeriodOfService.getOrDefault(id, List.of())))));
        return all;
    }

    // Every check of an end comes before its first write.
    void checkEnd(List<PeriodOfService> periodsOfService, LocalDate to) {
        // Only the end of the period counts, and it is the same for every period of service.
        Set<Employer> checked = new HashSet<>();
        for (PeriodOfService periodOfService : periodsOfService) {
            if (checked.add(periodOfService.employer())) {
                employers.requireCovers(periodOfService.employer(), periodOfService.period().endingAt(to));
            }
        }
    }

    // The records that the end changed, by the ID of their period of service. Without an end, there are none.
    Map<PeriodOfServiceId, CutRecords> writeEnd(List<PeriodOfService> periodsOfService, LocalDate to,
            Function<PeriodOfService, RefItemId> endReasonId, List<Assignment> rows, EndedOnStartChanges endings) {
        for (PeriodOfService periodOfService : periodsOfService) {
            store.updateExisting(new PeriodOfService(periodOfService.id(), periodOfService.employmentId(),
                    periodOfService.personId(), periodOfService.userId(), periodOfService.employer(),
                    periodOfService.period().endingAt(to), periodOfService.staffNumber(),
                    endReasonId.apply(periodOfService), periodOfService.source(),
                    periodOfService.continuesPeriodOfServiceId(), periodOfService.version()));
        }
        List<PeriodOfServiceId> ids = periodsOfService.stream().map(PeriodOfService::id).toList();
        endTerms(ids, to);
        if (to == null) {
            return Map.of();
        }
        Map<PeriodOfServiceId, List<Write>> others = new HashMap<>();
        ids.forEach(id -> others.put(id, new ArrayList<>()));
        List<UnitRoleId> removedRoles = new ArrayList<>();
        List<UnitRole> endedRoles = new ArrayList<>();
        Set<UnitRoleId> endedRoleIds = new HashSet<>();
        for (UnitRole role : unitRoles.findByPeriodsOfService(ids)) {
            if (!role.period().from().isBefore(to)) {
                removedRoles.add(role.id());
                others.get(role.periodOfServiceId()).add(RemovalWrite.ofUnitRole(role.id()));
            } else if (role.period().endsAfter(to)) {
                endedRoles.add(role.withPeriod(role.period().endingAt(to)));
                endedRoleIds.add(role.id());
            }
        }
        unitRoles.deleteAll(removedRoles);
        unitRoles.updateAll(endedRoles);
        if (!endedRoleIds.isEmpty()) {
            // The read gives the versions that the write counted up.
            List<UnitRole> read = unitRoles.findByPeriodsOfService(ids).stream()
                    .filter(role -> endedRoleIds.contains(role.id()))
                    .toList();
            CodeLookup codes = RefItemLookup.codeLookup(refItems, read.stream().map(UnitRole::roleId));
            read.forEach(role -> others.get(role.periodOfServiceId()).add(new UnitRoleWrite(false, "/end",
                    new UnitRoleService.View(role, codes.codeOf(CodeKind.UNIT_ROLE, role.roleId())))));
        }
        Map<AssignmentId, List<Assignment>> rowsById = rows.stream()
                .collect(Collectors.groupingBy(Assignment::assignmentId, LinkedHashMap::new, Collectors.toList()));
        CutRecords.cutLines(reportingLines, rowsById.keySet(), to).forEach((assignmentId, lines) ->
                others.get(rowsById.get(assignmentId).getFirst().periodOfServiceId()).addAll(lines));
        List<AssignmentRowId> removedRows = new ArrayList<>();
        List<Assignment> endedRows = new ArrayList<>();
        for (Assignment row : rows) {
            if (!row.period().from().isBefore(to)) {
                removedRows.add(row.rowId());
            } else if (row.period().endsAfter(to)) {
                endedRows.add(row.withPeriod(row.period().endingAt(to)));
            }
        }
        endings.noteRows(rows);
        assignments.deleteAll(removedRows);
        assignments.updateAll(endedRows);
        // An assignment that had a row on the date or later changed. With no row before the date, it is gone.
        Map<PeriodOfServiceId, List<AssignmentId>> cutAssignments = new HashMap<>();
        rowsById.forEach((assignmentId, ofAssignment) -> {
            PeriodOfServiceId periodOfServiceId = ofAssignment.getFirst().periodOfServiceId();
            if (ofAssignment.stream().allMatch(row -> !row.period().from().isBefore(to))) {
                others.get(periodOfServiceId).add(RemovalWrite.ofAssignment(assignmentId));
            } else if (ofAssignment.stream().anyMatch(row -> row.period().endsAfter(to))) {
                cutAssignments.computeIfAbsent(periodOfServiceId, any -> new ArrayList<>()).add(assignmentId);
            }
        });
        Map<PeriodOfServiceId, CutRecords> cuts = new HashMap<>();
        ids.forEach(id -> cuts.put(id, new CutRecords(cutAssignments.getOrDefault(id, List.of()), others.get(id),
                List.of())));
        return cuts;
    }

    private void endTerms(List<PeriodOfServiceId> periodOfServiceIds, LocalDate to) {
        Map<PeriodOfServiceId, List<PeriodOfServiceTerms>> terms = store.termsOf(periodOfServiceIds).stream()
                .collect(Collectors.groupingBy(PeriodOfServiceTerms::periodOfServiceId));
        List<PeriodOfServiceTermsId> removed = new ArrayList<>();
        List<PeriodOfServiceTerms> ended = new ArrayList<>();
        for (PeriodOfServiceId id : periodOfServiceIds) {
            List<PeriodOfServiceTerms> of = terms.getOrDefault(id, List.of());
            if (to != null) {
                of.stream().filter(t -> !t.period().from().isBefore(to)).forEach(t -> removed.add(t.id()));
            }
            PeriodOfServiceTerms last = of.stream()
                    .filter(t -> to == null || t.period().from().isBefore(to))
                    .reduce((first, second) -> second)
                    .orElseThrow();
            ended.add(last.withPeriod(last.period().endingAt(to)));
        }
        store.deleteAllTerms(removed);
        store.updateAllTerms(ended);
    }
}
