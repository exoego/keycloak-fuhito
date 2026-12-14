package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemPeriod;
import net.exoego.keycloak.fuhito.store.RefItemStore;

final class MemoryRefItemStore implements RefItemStore {
    private final Map<String, RefItem> items = new LinkedHashMap<>();
    private final Map<String, List<RefItemPeriod>> names = new LinkedHashMap<>();
    final Set<String> inUse = new HashSet<>();

    @Override
    public List<RefItem> listByKind(String kind, boolean includeInactive) {
        return items.values().stream()
                .filter(i -> i.kind().equals(kind) && (includeInactive || i.active()))
                .sorted(Comparator.comparingInt(RefItem::displayOrder).thenComparing(RefItem::code))
                .map(i -> i.withNames(namesOf(i.id()).getLast()))
                .toList();
    }

    @Override
    public List<RefItem> listPage(String kind, boolean includeInactive, LocalDate date, int first, int max) {
        return listByKind(kind, includeInactive).stream()
                .skip(first)
                .limit(max)
                .map(i -> i.withNames(RefItemPeriod.shownOn(namesOf(i.id()), date)))
                .toList();
    }

    @Override
    public long countByKind(String kind, boolean includeInactive) {
        return listByKind(kind, includeInactive).size();
    }

    @Override
    public Optional<RefItem> findById(String id) {
        return Optional.ofNullable(items.get(id)).map(i -> i.withNames(namesOf(id).getLast()));
    }

    @Override
    public Optional<RefItem> findById(String id, LocalDate date) {
        return Optional.ofNullable(items.get(id)).map(i -> i.withNames(RefItemPeriod.shownOn(namesOf(id), date)));
    }

    @Override
    public Optional<RefItem> findByCode(String kind, String code) {
        return byCode(kind, code).flatMap(i -> findById(i.id()));
    }

    @Override
    public Optional<RefItem> findByCode(String kind, String code, LocalDate date) {
        return byCode(kind, code).flatMap(i -> findById(i.id(), date));
    }

    private Optional<RefItem> byCode(String kind, String code) {
        return items.values().stream().filter(i -> i.kind().equals(kind) && i.code().equals(code)).findFirst();
    }

    @Override
    public List<RefItemPeriod> namesOf(String id) {
        return names.getOrDefault(id, List.of()).stream()
                .sorted(Comparator.comparing(RefItemPeriod::validFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
    }

    /** The unit types that make an employer a legal entity. A test of employers sets them. */
    final Set<String> typesOfEmployers = new HashSet<>();

    @Override
    public boolean isTypeOfAnEmployer(String id) {
        return typesOfEmployers.contains(id);
    }

    @Override
    public boolean isInUse(String id) {
        return inUse.contains(id);
    }

    /** The stored values of attributes, each as the kind of resource, the name, and the code. */
    final Set<List<String>> attributeValues = new HashSet<>();

    @Override
    public boolean isInAttribute(RefItem item, AttributeDefinition definition) {
        return attributeValues.contains(List.of(definition.target().name(), definition.name(), item.code()));
    }

    /** Stores a new item whose names hold for every date. */
    void insertItem(RefItem item) {
        insertNew(item, List.of(new RefItemPeriod(item.id(), item.id(), null, null, item.names())));
    }

    @Override
    public void insertNew(RefItem item, List<RefItemPeriod> periods) {
        items.put(item.id(), item);
        names.put(item.id(), new ArrayList<>(periods));
    }

    @Override
    public void updateExisting(RefItem item) {
        items.put(item.id(), item);
    }

    @Override
    public void insertNames(RefItemPeriod period) {
        names.get(period.refItemId()).add(period);
    }

    @Override
    public void updateNames(RefItemPeriod period) {
        List<RefItemPeriod> stored = names.get(period.refItemId());
        stored.replaceAll(n -> n.id().equals(period.id()) ? period : n);
    }

    @Override
    public void deleteById(String id) {
        items.remove(id);
        names.remove(id);
    }
}
