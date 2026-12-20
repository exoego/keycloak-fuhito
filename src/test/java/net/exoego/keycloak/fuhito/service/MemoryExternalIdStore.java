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
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.ExternalIdRowId;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;

final class MemoryExternalIdStore implements ExternalIdStore {

    /** The systems that made the resources, by kind and ID. A resource that is here exists. */
    final Map<ExternalIdRow.ResourceKind, Map<String, ExternalIdRow.Origin>> origins = new HashMap<>();
    /** The stores of records that a test shares with this store, by kind. */
    private final Map<ExternalIdRow.ResourceKind, Function<String, Optional<ExternalIdRow.Origin>>> records =
            new HashMap<>();
    final List<ExternalIdRow> rows = new ArrayList<>();
    /** The number of reads of the IDs of many resources. */
    int batchReads;
    /** The number of reads of the resource that one ID of a system names. */
    int singleFinds;
    /** The number of reads of the resources that many IDs of a system name. */
    int manyFinds;

    void addResource(ExternalIdRow.ResourceKind kind, String id, String source) {
        origins.computeIfAbsent(kind, k -> new HashMap<>()).put(id,
                new ExternalIdRow.Origin(TestIds.sourceSystem(source)));
    }

    /** The resource that an ID of a system names, as an import finds it. */
    Optional<String> idOf(ExternalIdRow.ResourceKind kind, String source, String externalId) {
        return findByExternalId(kind, TestIds.sourceSystem(source), TestIds.externalId(externalId))
                .map(row -> row.resourceId().value());
    }

    /** Reads the records of a kind from a store of records, by the ID of the record. */
    void setRecords(ExternalIdRow.ResourceKind kind, Function<String, Optional<ExternalIdRow.Origin>> originOf) {
        records.put(kind, originOf);
    }

    @Override
    public Optional<ExternalIdRow.Origin> originOf(ResourceId<?> resourceId) {
        ExternalIdRow.ResourceKind kind = resourceId.resourceKind();
        return Optional.ofNullable(origins.getOrDefault(kind, Map.of()).get(resourceId.value()))
                .or(() -> records.getOrDefault(kind, id -> Optional.empty()).apply(resourceId.value()));
    }

    @Override
    public List<ExternalIdRow> ofResource(ResourceId<?> resourceId) {
        return rows.stream().filter(r -> r.resourceId().equals(resourceId))
                .sorted(Comparator.comparing(row -> row.source().value())).toList();
    }

    @Override
    public List<ExternalIdRow> ofResources(Collection<? extends ResourceId<?>> resourceIds) {
        batchReads++;
        return rows.stream().filter(r -> resourceIds.contains(r.resourceId())).toList();
    }

    @Override
    public Optional<ExternalIdRow> findByExternalId(ExternalIdRow.ResourceKind kind, SourceSystem source,
            ExternalId externalId) {
        singleFinds++;
        return rows.stream()
                .filter(r -> r.resourceKind() == kind && r.source().equals(source) && r.externalId().equals(externalId))
                .findFirst();
    }

    @Override
    public List<ExternalIdRow> findAll(ExternalIdRow.ResourceKind kind, SourceSystem source,
            Collection<ExternalId> externalIds) {
        manyFinds++;
        return rows.stream()
                .filter(r -> r.resourceKind() == kind && r.source().equals(source)
                        && externalIds.contains(r.externalId()))
                .toList();
    }

    @Override
    public List<ExternalIdRow> listPage(String afterId, int max) {
        return rows.stream()
                .filter(row -> afterId == null || row.id().value().compareTo(afterId) > 0)
                .sorted(Comparator.comparing(row -> row.id().value()))
                .limit(max)
                .toList();
    }

    @Override
    public void insertNew(ExternalIdRow externalId) {
        rows.add(externalId);
    }

    @Override
    public void updateExisting(ExternalIdRow externalId) {
        rows.replaceAll(r -> r.id().equals(externalId.id()) ? externalId : r);
    }

    @Override
    public void moveAll(Map<ExternalIdRow.ResourceKind, Map<ExtensionId, ExtensionId>> newResourceIds) {
        rows.replaceAll(r -> {
            ExtensionId moved = newResourceIds.getOrDefault(r.resourceKind(), Map.of()).get(r.resourceId());
            return moved == null ? r : new ExternalIdRow(r.id(),
                    IdKind.ofResourceKind(r.resourceKind()).idOf(moved.value()), r.source(), r.externalId(),
                    r.version() + 1);
        });
    }

    @Override
    public void deleteById(ExternalIdRowId id) {
        rows.removeIf(r -> r.id().equals(id));
    }
}
