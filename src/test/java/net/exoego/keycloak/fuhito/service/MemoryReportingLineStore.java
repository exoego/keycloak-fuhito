package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.DirectReport;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;

final class MemoryReportingLineStore implements ReportingLineStore {

    final List<ReportingLine> lines = new ArrayList<>();

    @Override
    public Optional<ReportingLine> findById(ReportingLineId id) {
        return lines.stream().filter(l -> l.id().equals(id)).findFirst();
    }

    @Override
    public List<ReportingLine> findByAssignment(AssignmentId assignmentId) {
        return lines.stream().filter(l -> l.assignmentId().equals(assignmentId))
                .sorted(Comparator.comparing(l -> l.period().from())).toList();
    }

    @Override
    public List<ReportingLine> findByManager(PersonId managerPersonId) {
        return lines.stream().filter(l -> l.managerPersonId().equals(managerPersonId))
                .sorted(Comparator.comparing(l -> l.period().from())).toList();
    }

    @Override
    public List<ReportingLine> findByAssignments(Collection<AssignmentId> assignmentIds) {
        return lines.stream().filter(l -> assignmentIds.contains(l.assignmentId()))
                .sorted(Comparator.comparing(l -> l.period().from()))
                .toList();
    }

    @Override
    public List<ReportingLine> listOn(LocalDate date, String afterId, int max) {
        return lines.stream()
                .filter(l -> l.period().containsDate(date)
                        && (afterId == null || l.id().value().compareTo(afterId) > 0))
                .sorted(java.util.Comparator.comparing(l -> l.id().value()))
                .limit(max)
                .toList();
    }

    @Override
    public void insertNew(ReportingLine line) {
        lines.add(line);
    }

    @Override
    public void updateAll(List<ReportingLine> changed) {
        changed.forEach(line -> lines.replaceAll(l -> l.id().equals(line.id()) ? line : l));
    }

    @Override
    public void deleteAll(Collection<ReportingLineId> ids) {
        lines.removeIf(l -> ids.contains(l.id()));
    }

    /** The other stores that the reports of a manager come from. A test of reports sets them. */
    MemoryAssignmentStore assignments;
    MemoryPeriodOfServiceStore periodsOfService;
    MemoryOrgUnitStore orgUnits;
    MemoryRefItemStore refItems = new MemoryRefItemStore();

    private record Found(int depth, DirectReport report) {
    }

    @Override
    public long countReportsOn(HierarchyId hierarchyId, PersonId managerPersonId, LocalDate date) {
        return reportsOn(hierarchyId, managerPersonId, date, 0, Integer.MAX_VALUE).size();
    }

    @Override
    public List<DirectReport> reportsOn(HierarchyId hierarchyId, PersonId managerPersonId, LocalDate date, int first,
            int max) {
        if (assignments == null) {
            return List.of();
        }
        List<Found> found = new ArrayList<>();
        for (ReportingLine line : findByManager(managerPersonId)) {
            if (line.period().containsDate(date)) {
                rowOn(line.assignmentId(), date).ifPresent(row -> found.add(new Found(0, toReport(row, line.kind(),
                        false, line.id()))));
            }
        }
        OrgUnitTree tree = new OrgUnitTree(orgUnits, refItems, date, hierarchyId);
        assignments.rows.stream()
                .filter(row -> row.period().containsDate(date) && managerPersonId.equals(personOf(row))
                        && leadsUnit(row,
                        date) && tree.pathOf(row.orgUnitId()).getLast().unitCategory() != UnitCategory.LATERAL_UNIT)
                .forEach(own -> collectReports(tree, own.orgUnitId(), 0, managerPersonId, date, found));
        return found.stream()
                .sorted(Comparator.comparing((Found f) -> f.report().derived())
                        .thenComparingInt(Found::depth)
                        .thenComparing(f -> f.report().orgUnitId().value())
                        .thenComparing(f -> f.report().assignmentId().value()))
                .map(Found::report)
                .skip(first)
                .limit(max)
                .toList();
    }

    // In the unit of the manager and in units below with no head, the members report to the manager.
    // In a unit below that has a head, only those who look above it do.
    private void collectReports(OrgUnitTree tree, OrgUnitId orgUnitId, int depth, PersonId managerPersonId,
            LocalDate date, List<Found> found) {
        List<Assignment> rows = assignments.rowsOn(List.of(orgUnitId), date).stream()
                .filter(row -> !managerPersonId.equals(personOf(row)))
                .toList();
        if (depth > 0 && rows.stream().anyMatch(row -> leadsUnit(row, date))) {
            rows.stream().filter(Assignment::head).forEach(row -> addDerived(row, depth, date, found));
            return;
        }
        rows.stream().filter(row -> depth > 0 || !row.head())
                .forEach(row -> addDerived(row, depth, date, found));
        tree.childrenOf(orgUnitId).stream().filter(child -> child.unitCategory() != UnitCategory.LATERAL_UNIT)
                .forEach(child -> collectReports(tree, child.unit().id(), depth + 1, managerPersonId, date, found));
    }

    private void addDerived(Assignment row, int depth, LocalDate date, List<Found> found) {
        boolean solid = findByAssignment(row.assignmentId()).stream()
                .anyMatch(line -> line.kind() == ReportingLine.LineKind.SOLID && line.period().containsDate(date));
        if (!solid) {
            found.add(new Found(depth, toReport(row, ReportingLine.LineKind.SOLID, true, null)));
        }
    }

    private DirectReport toReport(Assignment row, ReportingLine.LineKind kind, boolean derived,
            ReportingLineId lineId) {
        PeriodOfService periodOfService = periodsOfService.findById(row.periodOfServiceId()).orElseThrow();
        return new DirectReport(periodOfService.personId(), periodOfService.userId(), kind, derived, lineId,
                row.assignmentId(), row.orgUnitId());
    }

    private boolean isPresent(Assignment row, LocalDate date) {
        return periodsOfService.termsOf(row.periodOfServiceId()).stream()
                .anyMatch(t -> t.period().containsDate(date) && t.status() == EmploymentStatus.ACTIVE);
    }

    private boolean isActing(Assignment row) {
        return row.kindId() != null && refItems.findById(row.kindId()).map(RefItem::actingHead).orElse(false);
    }

    private boolean actingPresent(Assignment row, LocalDate date) {
        return assignments.rowsOn(List.of(row.orgUnitId()), date).stream()
                .anyMatch(other -> other.head() && isPresent(other, date) && isActing(other));
    }

    private boolean leadsUnit(Assignment row, LocalDate date) {
        return row.head() && isPresent(row, date) && (isActing(row) || !actingPresent(row, date));
    }

    private PersonId personOf(Assignment row) {
        return periodsOfService.findById(row.periodOfServiceId()).map(PeriodOfService::personId).orElse(null);
    }

    private Optional<Assignment> rowOn(AssignmentId assignmentId, LocalDate date) {
        return assignments.rowsOf(assignmentId).stream().filter(row -> row.period().containsDate(date)).findFirst();
    }
}
