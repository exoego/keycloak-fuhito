package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.store.UnitRoleStore;

final class MemoryUnitRoleStore implements UnitRoleStore {

    final List<UnitRole> roles = new ArrayList<>();

    /** The tree that the holders of a unit come from. A test of holders sets it. */
    MemoryOrgUnitStore orgUnits;
    MemoryRefItemStore refItems = new MemoryRefItemStore();

    @Override
    public Optional<UnitRole> findById(UnitRoleId id) {
        return roles.stream().filter(r -> r.id().equals(id)).findFirst();
    }

    @Override
    public List<UnitRole> findByPeriodOfService(PeriodOfServiceId periodOfServiceId) {
        return roles.stream().filter(r -> r.periodOfServiceId().equals(periodOfServiceId))
                .sorted(Comparator.comparing((UnitRole r) -> r.period().from()).thenComparing(r -> r.id().value()))
                .toList();
    }

    @Override
    public List<UnitRole> holdersOn(HierarchyId hierarchyId, OrgUnitId orgUnitId, RefItemId roleId, boolean nearest,
            LocalDate date, int first, int max) {
        List<OrgUnitState> path = new OrgUnitTree(orgUnits, refItems, date, hierarchyId).pathOf(orgUnitId);
        List<UnitRole> found = new ArrayList<>();
        for (int depth = 0; depth < path.size(); depth++) {
            OrgUnitId unitId = path.get(path.size() - 1 - depth).unit().id();
            boolean own = depth == 0;
            Set<RefItemId> nearer = found.stream().map(UnitRole::roleId).collect(Collectors.toSet());
            roles.stream()
                    .filter(r -> r.orgUnitId().equals(unitId) && r.period().containsDate(date)
                            && (own || r.includesDescendants()) && (roleId == null || roleId.equals(r.roleId()))
                            && !(nearest && nearer.contains(r.roleId())))
                    .sorted(Comparator.comparing(
                            (UnitRole r) -> refItems.findById(r.roleId()).orElseThrow().code().value())
                            .thenComparing(r -> r.id().value()))
                    .forEach(found::add);
        }
        return found.stream().skip(first).limit(max).toList();
    }

    @Override
    public long countHoldersOn(HierarchyId hierarchyId, OrgUnitId orgUnitId, RefItemId roleId, boolean nearest,
            LocalDate date) {
        return holdersOn(hierarchyId, orgUnitId, roleId, nearest, date, 0, Integer.MAX_VALUE).size();
    }

    @Override
    public long countOfPersonOn(PersonId personId, LocalDate date) {
        return ofPersonOn(personId, date, 0, Integer.MAX_VALUE).size();
    }

    @Override
    public List<UnitRole> ofPersonOn(PersonId personId, LocalDate date, int first, int max) {
        return roles.stream()
                .filter(r -> r.personId().equals(personId) && r.period().containsDate(date))
                .sorted(Comparator.comparing((UnitRole r) -> r.period().from()).thenComparing(r -> r.id().value()))
                .skip(first).limit(max).toList();
    }

    @Override
    public List<UnitRole> searchOn(UnitRoleFilter search, String afterId, int first, int max) {
        return findMatching(search)
                .filter(r -> afterId == null || r.id().value().compareTo(afterId) > 0)
                .sorted(Comparator.comparing(r -> r.id().value()))
                .skip(first)
                .limit(max)
                .toList();
    }

    @Override
    public long countSearchOn(UnitRoleFilter search) {
        return findMatching(search).count();
    }

    private Stream<UnitRole> findMatching(UnitRoleFilter search) {
        return roles.stream().filter(r -> r.period().containsDate(search.date())
                && (search.roleId() == null || search.roleId().equals(r.roleId()))
                && (search.orgUnitId() == null || search.orgUnitId().equals(r.orgUnitId())));
    }

    @Override
    public void insertAll(List<UnitRole> added) {
        roles.addAll(added);
    }

    @Override
    public void updateAll(List<UnitRole> changed) {
        changed.forEach(role -> roles.replaceAll(r -> r.id().equals(role.id()) ? role : r));
    }

    @Override
    public void deleteAll(Collection<UnitRoleId> ids) {
        roles.removeIf(r -> ids.contains(r.id()));
    }
}
