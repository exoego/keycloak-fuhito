package net.exoego.keycloak.fuhito.service;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;

/**
 * What the IDs of other systems in one list of an import name. The list reads the IDs that its rows name with one
 * query for each kind and system, before its first row. A row that creates a resource adds its ID, so that a later
 * row finds it. Nothing else in a list writes IDs of the kinds that it reads.
 */
final class ListIds {

    private record Name(ExternalIdRow.ResourceKind kind, SourceSystem source, ExternalId externalId) {
    }

    private final ExternalIdService externalIds;
    private final Map<IdKind<?>, Map<SourceSystem, Set<ExternalId>>> wanted = new LinkedHashMap<>();
    private final Map<Name, Optional<ExtensionId>> known = new HashMap<>();

    ListIds(ExternalIdService externalIds) {
        this.externalIds = externalIds;
    }

    /**
     * Adds an ID that a row names, for the next {@link #readWanted}.
     *
     * @param kind the kind of resource
     * @param source the name of the system
     * @param externalId the ID in that system, or null for none
     * @return this
     */
    ListIds wantId(IdKind<?> kind, SourceSystem source, ExternalId externalId) {
        if (source != null && externalId != null) {
            wanted.computeIfAbsent(kind, k -> new HashMap<>())
                    .computeIfAbsent(source, s -> new LinkedHashSet<>())
                    .add(externalId);
        }
        return this;
    }

    /**
     * Reads the wanted IDs.
     */
    void readWanted() {
        wanted.forEach((kind, bySource) -> bySource.forEach((source, values) -> {
            Map<ExternalId, ? extends ExtensionId> found = externalIds.resourcesOf(kind, source, values);
            values.forEach(value -> known.put(new Name(kind.resourceKind(), source, value),
                    Optional.ofNullable(found.get(value))));
        }));
    }

    /**
     * Finds the resource that an ID names. An ID that the list did not read is read alone.
     *
     * @param <T> the type of the ID of the resource
     * @param kind the kind of resource
     * @param source the name of the system
     * @param externalId the ID in that system
     * @return the ID of the resource, or empty when none has the ID
     */
    <T extends ResourceId<T>> Optional<T> resourceOf(IdKind<T> kind, SourceSystem source, ExternalId externalId) {
        return known.computeIfAbsent(new Name(kind.resourceKind(), source, externalId),
                name -> externalIds.resourceOf(kind, source, externalId).map(ExtensionId.class::cast))
                .map(id -> kind.idOf(id.value()));
    }

    /**
     * Finds the resource that a row names by an ID of a system, in place of the ID of the resource. The caller
     * must be allowed to write for the system.
     *
     * @param <T> the type of the ID of the resource
     * @param kind the kind of resource
     * @param source the name of the system
     * @param externalId the ID in that system
     * @return the ID of the resource, or empty when none has the ID
     */
    <T extends ResourceId<T>> Optional<T> resourceForWrite(IdKind<T> kind, SourceSystem source, ExternalId externalId) {
        requireSource(source);
        return resourceOf(kind, source, externalId);
    }

    /**
     * Requires that the caller may write for a system, as a row that names a resource by an ID of the system needs.
     *
     * @param source the name of the system
     */
    // sloplint-allow(slop/passthrough-wrapper): the callers could write IDs that this class does not note
    void requireSource(SourceSystem source) {
        externalIds.requireSource(source);
    }

    /**
     * Creates a resource with an ID of a system, and notes the ID. The create finds the ID free as the list read
     * it. A create that fails may have written the ID, so the ID is read again when a later row names it.
     *
     * @param <R> the type of the new resource
     * @param <T> the type of the ID of the new resource
     * @param kind the kind of resource
     * @param source the name of the system
     * @param externalId the ID in that system, or null for none
     * @param create writes the resource
     * @param idOf gives the ID of the new resource
     * @return the new resource
     */
    <R, T extends ResourceId<T>> R createWithId(IdKind<T> kind, SourceSystem source, ExternalId externalId,
            Supplier<R> create, Function<R, T> idOf) {
        Name name = new Name(kind.resourceKind(), source, externalId);
        R created;
        try {
            created = create.get();
        } catch (RuntimeException e) {
            known.remove(name);
            throw e;
        }
        if (source != null && externalId != null) {
            known.put(name, Optional.of(idOf.apply(created)));
        }
        return created;
    }
}
