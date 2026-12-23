package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.ExternalIdRowId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;

/**
 * Stores the ID that a write gives for a resource of one kind, in the system that the write names.
 *
 * @param <T> the type of the ID of a resource of the kind
 */
final class ExternalIdWrites<T extends ResourceId<T>> {

    /**
     * Finds the resource that an ID of a system names.
     *
     * @param <T> the type of the ID of the resource
     */
    @FunctionalInterface
    interface Lookup<T extends ResourceId<T>> {

        /**
         * Finds the resource.
         *
         * @param source the name of the system
         * @param externalId the ID in that system
         * @return the ID of the resource, or empty when none has the ID
         */
        Optional<T> resourceOf(SourceSystem source, ExternalId externalId);
    }

    private final ExternalIdStore store;
    private final IdKind<T> kind;
    private final Lookup<T> lookup;
    private final Guards guards;

    ExternalIdWrites(ExternalIdStore store, IdKind<T> kind, Guards guards) {
        this(store, kind, (source, externalId) -> store.findByExternalId(kind.resourceKind(), source, externalId)
                .map(row -> kind.idOf(row.resourceId().value())), guards);
    }

    /**
     * Creates the writes with a lookup that knows the IDs already, such as the one of a list of an import.
     *
     * @param store the storage of the IDs of the realm
     * @param kind the kind of resource
     * @param lookup finds the resource that an ID names
     * @param guards the checks of the caller and of the person of the resource
     */
    ExternalIdWrites(ExternalIdStore store, IdKind<T> kind, Lookup<T> lookup, Guards guards) {
        this.store = store;
        this.kind = kind;
        this.lookup = lookup;
        this.guards = guards;
    }

    /**
     * Checks the system and the ID that a write gives, before anything is written. The caller must be allowed to
     * write for the system, unless the write gives a stored resource the ID that it has, or no ID. A stored
     * record of a masked person takes no other ID than it has. No person takes an ID that a mask or an erase
     * removed, until it is allowed again.
     *
     * @param resourceId the ID of the resource, or null for a new one
     * @param source the name of the system, or null
     * @param externalId the ID in that system, or null when the write gives none
     * @return the ID to store, or null when the write gives none
     * @throws FuhitoException when a value is bad, the ID has no system, the ID names another resource, the
     *         resource is a record of a masked person, or a mask or an erase removed the ID
     */
    ExternalIdRow.Pair checkPair(T resourceId, SourceSystem source, ExternalId externalId) {
        SourceSystem system = source;
        ExternalId value = externalId;
        if (value == null) {
            if (resourceId == null && system != null) {
                guards.sources().requireAllowed(system);
            }
            return null;
        }
        Checks.requiredValue("source", system);
        Optional<T> taken = lookup.resourceOf(system, value);
        if (resourceId == null || !taken.equals(Optional.of(resourceId))) {
            guards.sources().requireAllowed(system);
            if (resourceId != null) {
                guards.masked().requireNone(resourceId, "externalId", value);
            }
            if (kind == IdKind.PERSON) {
                guards.removed().requireNone(system, value);
            }
        }
        if (taken.isPresent() && !taken.get().equals(resourceId)) {
            throw FuhitoException.dataConflict("external_id.taken", Map.of("source", system, "externalId", value));
        }
        return new ExternalIdRow.Pair(system, value);
    }

    /**
     * Makes the row of a checked ID for a new resource, which has no IDs yet.
     *
     * @param resourceId the ID of the new resource
     * @param pair the checked ID, or null for none
     * @return the row to store, or empty when there is none
     */
    Optional<ExternalIdRow> forNew(T resourceId, ExternalIdRow.Pair pair) {
        return Optional.ofNullable(pair).map(checked -> new ExternalIdRow(ExtensionId.randomId(ExternalIdRowId::new),
                resourceId, checked.source(), checked.externalId(), 1L));
    }

    /**
     * A row that a write stored.
     *
     * @param row the stored row
     * @param created true when the resource had no ID of the system before
     */
    record Stored(ExternalIdRow row, boolean created) {
    }

    /**
     * Stores a checked ID for a resource, in place of the one that it has of the same system.
     *
     * @param resourceId the ID of the resource
     * @param pair the checked ID, or null for none
     * @return the stored row, or null when there is none to store
     */
    Stored storePair(T resourceId, ExternalIdRow.Pair pair) {
        if (pair == null) {
            return null;
        }
        Optional<ExternalIdRow> current = store.ofResource(resourceId).stream()
                .filter(row -> row.source().equals(pair.source()))
                .findFirst();
        ExternalIdRow row = new ExternalIdRow(current.map(ExternalIdRow::id)
                .orElseGet(() -> ExtensionId.randomId(ExternalIdRowId::new)), resourceId, pair.source(),
                pair.externalId(),
                current.map(ExternalIdRow::version).orElse(1L));
        if (!current.equals(Optional.of(row))) {
            guards.units().requireResource(resourceId);
        }
        if (current.isEmpty()) {
            store.insertNew(row);
            return new Stored(row, true);
        }
        if (!current.get().equals(row)) {
            store.updateExisting(row);
            return new Stored(store.ofResource(resourceId).stream()
                    .filter(stored -> stored.id().equals(row.id()))
                    .findFirst()
                    .orElseThrow(), false);
        }
        return new Stored(row, false);
    }
}
