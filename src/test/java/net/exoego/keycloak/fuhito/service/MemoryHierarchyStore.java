package net.exoego.keycloak.fuhito.service;

import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.store.HierarchyStore;

final class MemoryHierarchyStore implements HierarchyStore {

    // As in a realm, the default hierarchy has a UUID as its ID.
    static final HierarchyId DEFAULT_ID = new HierarchyId("5d1c0b2a-3e4f-4a5b-9c6d-7e8f9a0b1c2d");

    final Map<HierarchyId, Hierarchy> hierarchies = new LinkedHashMap<>();
    final Set<HierarchyId> withLinks = new HashSet<>();

    @Override
    public HierarchyId defaultId() {
        return findByCode(HierarchyCode.DEFAULT).map(Hierarchy::id).orElseGet(() -> {
            insertNew(new Hierarchy(DEFAULT_ID, HierarchyCode.DEFAULT, "Default", 1));
            return DEFAULT_ID;
        });
    }

    @Override
    public List<Hierarchy> listPage(int first, int max) {
        return hierarchies.values().stream().sorted(Comparator.comparing(hierarchy -> hierarchy.code().value()))
                .skip(first).limit(max).toList();
    }

    @Override
    public long countAll() {
        return hierarchies.size();
    }

    @Override
    public Optional<Hierarchy> findById(HierarchyId id) {
        return Optional.ofNullable(hierarchies.get(id));
    }

    @Override
    public Optional<Hierarchy> findByCode(HierarchyCode code) {
        return hierarchies.values().stream().filter(h -> h.code().equals(code)).findFirst();
    }

    @Override
    public void insertNew(Hierarchy hierarchy) {
        hierarchies.put(hierarchy.id(), hierarchy);
    }

    @Override
    public void updateExisting(Hierarchy hierarchy) {
        hierarchies.put(hierarchy.id(), hierarchy);
    }

    @Override
    public void deleteById(HierarchyId id) {
        hierarchies.remove(id);
    }

    @Override
    public boolean hasLinks(HierarchyId id) {
        return withLinks.contains(id);
    }
}
