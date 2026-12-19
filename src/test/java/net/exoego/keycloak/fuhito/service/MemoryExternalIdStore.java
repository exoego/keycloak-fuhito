package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRowId;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;

final class MemoryExternalIdStore implements ExternalIdStore {

    /** The systems that made the resources, by kind and ID. A resource that is here exists. */
    final Map<ExternalId.ResourceKind, Map<String, ExternalId.Origin>> origins = new HashMap<>();
    /** The stores of records that a test shares with this store, by kind. */
    private final Map<ExternalId.ResourceKind, Function<String, Optional<ExternalId.Origin>>> records = new HashMap<>();
    final List<ExternalId> rows = new ArrayList<>();
    /** The number of reads of the IDs of many resources. */
    int batchReads;
    /** The number of reads of the resource that one ID of a system names. */
    int singleFinds;
    /** The number of reads of the resources that many IDs of a system name. */
    int manyFinds;

    void addResource(ExternalId.ResourceKind kind, String id, String source) {
        origins.computeIfAbsent(kind, k -> new HashMap<>()).put(id, new ExternalId.Origin(source));
    }

    /** The resource that an ID of a system names, as an import finds it. */
    Optional<String> idOf(ExternalId.ResourceKind kind, String source, String externalId) {
        return findByExternalId(kind, source, externalId).map(row -> row.resourceId().value());
    }

    /** Reads the records of a kind from a store of records, by the ID of the record. */
    void setRecords(ExternalId.ResourceKind kind, Function<String, Optional<ExternalId.Origin>> originOf) {
        records.put(kind, originOf);
    }

    @Override
    public Optional<ExternalId.Origin> originOf(ExternalId.ResourceKind kind, ExtensionId resourceId) {
        return Optional.ofNullable(origins.getOrDefault(kind, Map.of()).get(resourceId.value()))
                .or(() -> records.getOrDefault(kind, id -> Optional.empty()).apply(resourceId.value()));
    }

    @Override
    public List<ExternalId> ofResource(ExternalId.ResourceKind kind, ExtensionId resourceId) {
        return rows.stream().filter(r -> r.kind() == kind && r.resourceId().equals(resourceId))
                .sorted(Comparator.comparing(ExternalId::source)).toList();
    }

    @Override
    public List<ExternalId> ofResources(ExternalId.ResourceKind kind, Collection<? extends ExtensionId> resourceIds) {
        batchReads++;
        return rows.stream().filter(r -> r.kind() == kind && resourceIds.contains(r.resourceId())).toList();
    }

    @Override
    public Optional<ExternalId> findByExternalId(ExternalId.ResourceKind kind, String source, String externalId) {
        singleFinds++;
        return rows.stream()
                .filter(r -> r.kind() == kind && r.source().equals(source) && r.externalId().equals(externalId))
                .findFirst();
    }

    @Override
    public List<ExternalId> findAll(ExternalId.ResourceKind kind, String source, Collection<String> externalIds) {
        manyFinds++;
        return rows.stream()
                .filter(r -> r.kind() == kind && r.source().equals(source) && externalIds.contains(r.externalId()))
                .toList();
    }

    @Override
    public List<ExternalId> listPage(String afterId, int max) {
        return rows.stream()
                .filter(row -> afterId == null || row.id().value().compareTo(afterId) > 0)
                .sorted(Comparator.comparing(row -> row.id().value()))
                .limit(max)
                .toList();
    }

    @Override
    public void insertNew(ExternalId externalId) {
        rows.add(externalId);
    }

    @Override
    public void updateExisting(ExternalId externalId) {
        rows.replaceAll(r -> r.id().equals(externalId.id()) ? externalId : r);
    }

    @Override
    public void moveAll(Map<ExternalId.ResourceKind, Map<ExtensionId, ExtensionId>> newResourceIds) {
        rows.replaceAll(r -> {
            ExtensionId moved = newResourceIds.getOrDefault(r.kind(), Map.of()).get(r.resourceId());
            return moved == null ? r
                    : new ExternalId(r.id(), r.kind(), moved, r.source(), r.externalId(), r.version() + 1);
        });
    }

    @Override
    public void deleteById(ExternalIdRowId id) {
        rows.removeIf(r -> r.id().equals(id));
    }
}
