package net.exoego.keycloak.fuhito.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import net.exoego.keycloak.fuhito.domain.ChangeLogEntry;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.store.ChangeLogStore;

class MemoryChangeLogStore implements ChangeLogStore {

    final List<ChangeLogEntry> entries = new ArrayList<>();
    private long lastSequence;
    private long expiredSequence;

    @Override
    public List<ChangeLogEntry> appendAll(List<ChangeLogEntry> added) {
        List<ChangeLogEntry> stored = added.stream().map(entry -> new ChangeLogEntry(entry.id(), ++lastSequence,
                entry.recordedAt(), entry.kind(), entry.actorUserId(), entry.resourceType(), entry.resourceId(),
                entry.operation(), entry.resourcePath(), entry.changeOrderId(), entry.cause(), entry.causeSequence()))
                .toList();
        entries.addAll(stored);
        return stored;
    }

    @Override
    public List<ChangeLogEntry> listPage(long after, ResourceType resourceType, String resourceId,
            ChangeLogEntry.EntryKind kind, int first, int max) {
        return entries.stream()
                .filter(e -> e.sequence() > after)
                .filter(e -> resourceType == null || e.resourceType().equals(resourceType))
                .filter(e -> resourceId == null || e.resourceId().equals(resourceId))
                .filter(e -> kind == null || e.kind() == kind)
                .skip(first).limit(max).toList();
    }

    @Override
    public long countMatching(ResourceType resourceType, String resourceId, ChangeLogEntry.EntryKind kind) {
        return listPage(0, resourceType, resourceId, kind, 0, Integer.MAX_VALUE).size();
    }

    @Override
    public Bounds sequenceBounds() {
        return new Bounds(lastSequence, expiredSequence);
    }

    @Override
    public boolean lockRealmAgainstRemoval() {
        return true;
    }

    @Override
    public long removePropagated(Instant before) {
        List<ChangeLogEntry> old = entries.stream()
                .filter(e -> e.kind() == ChangeLogEntry.EntryKind.PROPAGATED && e.recordedAt().isBefore(before))
                .toList();
        old.forEach(e -> expiredSequence = Math.max(expiredSequence, e.sequence()));
        entries.removeAll(old);
        return old.size();
    }

    @Override
    public List<ChangeLogEntry> listByChangeOrder(ChangeOrderId changeOrderId, int first, int max) {
        return entries.stream().filter(e -> changeOrderId.equals(e.changeOrderId())).skip(first).limit(max)
                .toList();
    }

    @Override
    public long countByChangeOrder(ChangeOrderId changeOrderId) {
        return listByChangeOrder(changeOrderId, 0, Integer.MAX_VALUE).size();
    }

    @Override
    public boolean existsForChangeOrder(ChangeOrderId changeOrderId) {
        return entries.stream().anyMatch(e -> changeOrderId.equals(e.changeOrderId()));
    }
}
