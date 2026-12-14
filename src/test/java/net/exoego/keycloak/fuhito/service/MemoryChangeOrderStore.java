package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.store.ChangeOrderStore;

final class MemoryChangeOrderStore implements ChangeOrderStore {

    final Map<String, ChangeOrder> orders = new LinkedHashMap<>();

    @Override
    public Optional<ChangeOrder> findById(String id) {
        return Optional.ofNullable(orders.get(id));
    }

    @Override
    public Optional<ChangeOrder> findByNumber(String number) {
        return orders.values().stream().filter(o -> number.equals(o.number())).findFirst();
    }

    @Override
    public List<ChangeOrder> listPage(LocalDate from, LocalDate to, int first, int max) {
        return orders.values().stream()
                .filter(o -> (from == null || !o.effectiveDate().isBefore(from))
                        && (to == null || o.effectiveDate().isBefore(to)))
                .sorted(Comparator.comparing(ChangeOrder::effectiveDate).reversed())
                .skip(first)
                .limit(max)
                .toList();
    }

    @Override
    public long countMatching(LocalDate from, LocalDate to) {
        return listPage(from, to, 0, Integer.MAX_VALUE).size();
    }

    @Override
    public void insertNew(ChangeOrder order) {
        orders.put(order.id(), order);
    }

    @Override
    public void updateExisting(ChangeOrder order) {
        orders.put(order.id(), order);
    }

    @Override
    public void deleteById(String id) {
        orders.remove(id);
    }
}
