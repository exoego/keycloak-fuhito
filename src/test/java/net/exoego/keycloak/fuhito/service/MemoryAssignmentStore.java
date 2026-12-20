package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.MemberCursor;
import net.exoego.keycloak.fuhito.domain.MemberFilter;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UnitDefaults;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.AssignmentStore;

final class MemoryAssignmentStore implements AssignmentStore {

    final List<Assignment> rows = new ArrayList<>();

    /** The IDs of the assignments in each call of {@link #countUp}. */
    final List<List<AssignmentId>> countedUp = new ArrayList<>();

    /** The stores that a list of members or of users reads besides the rows. A test that reads those sets them. */
    MemoryOrgUnitStore orgUnits;
    MemoryPeriodOfServiceStore periodsOfService;

    @Override
    public long countMembersOn(MemberFilter filter) {
        return membersOn(filter, null, 0, Integer.MAX_VALUE).size();
    }

    @Override
    public List<Assignment> membersOn(MemberFilter filter, MemberCursor after, int first, int max) {
        List<OrgUnitId> unitIds = filter.includeDescendants()
                ? orgUnits.treeOn(filter.hierarchyId(), filter.orgUnitId(), null, filter.date(), 0,
                        Integer.MAX_VALUE)
                        .stream().map(placed -> placed.unit().id()).toList()
                : List.of(filter.orgUnitId());
        Comparator<Assignment> order = Comparator
                .comparingInt((Assignment row) -> unitIds.indexOf(row.orgUnitId()))
                .thenComparingInt(Assignment::displayOrder)
                .thenComparing(row -> row.period().from())
                .thenComparing(row -> row.assignmentId().value());
        return rowsOn(unitIds, filter.date()).stream()
                .filter(row -> filter.occupationId() == null || filter.occupationId().equals(row.occupationId()))
                .filter(row -> filter.jobTitleId() == null || filter.jobTitleId().equals(row.jobTitleId()))
                .filter(row -> filter.status() == null
                        || periodsOfService.termsOn(List.of(row.periodOfServiceId()), filter.date()).stream()
                                .anyMatch(terms -> terms.status() == filter.status()))
                .filter(row -> filter.seconded() == null || filter.seconded().wanted() == isSeconded(row, filter))
                .filter(row -> filter.places() == null || isPlaced(row, filter))
                .sorted(order)
                .filter(row -> after == null || order.compare(row, new Assignment(null, after.assignmentId(), null,
                        after.orgUnitId(), ValidPeriod.startingAt(after.validFrom()), null, null, null, null, null,
                        false, false, null, after.displayOrder(), Map.of(), null, 1)) > 0)
                .skip(first)
                .limit(max)
                .toList();
    }

    private boolean isSeconded(Assignment row, MemberFilter filter) {
        return periodsOfService.findAll(List.of(row.periodOfServiceId())).getFirst().secondedTo(
                orgUnits.legalEntitiesOn(List.of(row.orgUnitId()), filter.date()).get(row.orgUnitId()));
    }

    private boolean isPlaced(Assignment row, MemberFilter filter) {
        UnitDefaults unit = orgUnits.defaultsOn(List.of(row.orgUnitId()), filter.date())
                .getOrDefault(row.orgUnitId(), UnitDefaults.NONE);
        RefItemId workLocationId = row.workLocationId() == null ? unit.workLocationId() : row.workLocationId();
        RefItemId costCenterId = row.costCenterId() == null ? unit.costCenterId() : row.costCenterId();
        MemberFilter.Places wanted = filter.places();
        return (wanted.workLocationId() == null || wanted.workLocationId().equals(workLocationId))
                && (wanted.costCenterId() == null || wanted.costCenterId().equals(costCenterId));
    }

    @Override
    public List<Assignment> rowsOf(AssignmentId assignmentId) {
        return rows.stream()
                .filter(r -> r.assignmentId().equals(assignmentId))
                .sorted(Comparator.comparing(r -> r.period().from()))
                .toList();
    }

    @Override
    public List<Assignment> rowsOf(Collection<AssignmentId> assignmentIds) {
        return rows.stream()
                .filter(r -> assignmentIds.contains(r.assignmentId()))
                .sorted(Comparator.comparing((Assignment r) -> r.assignmentId().value())
                        .thenComparing(r -> r.period().from()))
                .toList();
    }

    @Override
    public List<Assignment> rowsOfPeriodOfService(PeriodOfServiceId periodOfServiceId) {
        return rows.stream()
                .filter(r -> r.periodOfServiceId().equals(periodOfServiceId))
                .sorted(Comparator.comparing(r -> r.period().from()))
                .toList();
    }

    @Override
    public Map<AssignmentId, List<Assignment>> endedOnStart(Collection<AssignmentId> assignmentIds) {
        Map<AssignmentId, List<Assignment>> found = new HashMap<>();
        for (AssignmentId id : assignmentIds) {
            List<Assignment> own = rowsOf(id);
            if (own.isEmpty()) {
                continue;
            }
            Assignment first = own.getFirst();
            List<Assignment> ended = rows.stream()
                    .map(Assignment::assignmentId)
                    .distinct()
                    .map(other -> rowsOf(other).getLast())
                    .filter(last -> personOf(last).equals(personOf(first))
                            && first.period().from().equals(last.period().to()) && last.primary() == first.primary())
                    .sorted(Comparator.comparing(row -> row.assignmentId().value()))
                    .toList();
            if (!ended.isEmpty()) {
                found.put(id, ended);
            }
        }
        return found;
    }

    @Override
    public Map<PeriodOfServiceId, List<Assignment>> firstRowsOfPeople(
            Collection<PeriodOfServiceId> periodOfServiceIds) {
        Map<PeriodOfServiceId, List<Assignment>> found = new HashMap<>();
        List<Assignment> firsts = rows.stream()
                .map(Assignment::assignmentId)
                .distinct()
                .sorted(Comparator.comparing(AssignmentId::value))
                .map(id -> rowsOf(id).getFirst())
                .toList();
        for (PeriodOfServiceId periodOfServiceId : periodOfServiceIds) {
            String person = personOf(periodOfServiceId);
            List<Assignment> ofPerson = firsts.stream().filter(first -> personOf(first).equals(person)).toList();
            if (!ofPerson.isEmpty()) {
                found.put(periodOfServiceId, ofPerson);
            }
        }
        return found;
    }

    @Override
    public void countUp(Collection<AssignmentId> assignmentIds) {
        countedUp.add(List.copyOf(assignmentIds));
        rows.replaceAll(r -> assignmentIds.contains(r.assignmentId()) ? new Assignment(r.rowId(), r.assignmentId(),
                r.periodOfServiceId(), r.orgUnitId(), r.period(), r.jobTitleId(), r.occupationId(), r.kindId(),
                r.workLocationId(), r.costCenterId(), r.head(), r.primary(), r.allocationPercent(),
                r.displayOrder(), r.attributes(), r.source(), r.version() + 1) : r);
    }

    // A test that sets no store of periods of service has one person for each period of service.
    private String personOf(Assignment row) {
        return personOf(row.periodOfServiceId());
    }

    private String personOf(PeriodOfServiceId periodOfServiceId) {
        return periodsOfService == null ? periodOfServiceId.value()
                : periodsOfService.findById(periodOfServiceId).map(e -> e.personId().value())
                        .orElse(periodOfServiceId.value());
    }

    @Override
    public long assignmentsHoldingFrom(OrgUnitId orgUnitId, LocalDate date) {
        return rows.stream()
                .filter(r -> r.orgUnitId().equals(orgUnitId) && r.period().endsAfter(date))
                .map(Assignment::assignmentId)
                .distinct()
                .count();
    }

    @Override
    public List<Assignment> rowsOn(Collection<OrgUnitId> orgUnitIds, LocalDate date) {
        return rows.stream().filter(r -> orgUnitIds.contains(r.orgUnitId()) && r.period().containsDate(date)).toList();
    }

    @Override
    public List<Assignment> rowsBySourceOn(SourceSystem source, LocalDate date) {
        return rows.stream().filter(r -> source.equals(r.source()) && r.period().containsDate(date)).toList();
    }

    @Override
    public void insertAll(List<Assignment> added) {
        rows.addAll(added);
    }

    @Override
    public void updateAll(List<Assignment> changed) {
        changed.forEach(row -> rows.replaceAll(r -> r.rowId().equals(row.rowId()) ? new Assignment(row.rowId(),
                row.assignmentId(), row.periodOfServiceId(), row.orgUnitId(), row.period(), row.jobTitleId(),
                row.occupationId(), row.kindId(), row.workLocationId(), row.costCenterId(), row.head(),
                row.primary(), row.allocationPercent(), row.displayOrder(), row.attributes(), row.source(),
                r.version()) : r));
    }

    @Override
    public void deleteAll(Collection<AssignmentRowId> rowIds) {
        rows.removeIf(r -> rowIds.contains(r.rowId()));
    }

    @Override
    public List<Assignment> searchOn(AssignmentFilter search, String afterAssignmentId, int first, int max) {
        return rows.stream()
                .filter(row -> row.period().containsDate(search.date()))
                .filter(row -> search.orgUnitId() == null || search.orgUnitId().equals(row.orgUnitId()))
                .filter(row -> search.jobTitleId() == null || search.jobTitleId().equals(row.jobTitleId()))
                .filter(row -> search.occupationId() == null || search.occupationId().equals(row.occupationId()))
                .filter(row -> search.kindId() == null || search.kindId().equals(row.kindId()))
                .filter(row -> afterAssignmentId == null || row.assignmentId().value().compareTo(afterAssignmentId) > 0)
                .sorted(Comparator.comparing(row -> row.assignmentId().value()))
                .skip(first).limit(max).toList();
    }

    @Override
    public long countSearchOn(AssignmentFilter search) {
        return searchOn(search, null, 0, Integer.MAX_VALUE).size();
    }
}
