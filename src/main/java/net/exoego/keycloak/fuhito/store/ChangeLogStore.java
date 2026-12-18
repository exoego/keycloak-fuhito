package net.exoego.keycloak.fuhito.store;

import java.time.Instant;
import java.util.List;

import net.exoego.keycloak.fuhito.domain.ChangeLogEntry;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.ResourceType;

/**
 * Storage of the change log of one realm.
 */
public interface ChangeLogStore {

    /**
     * The numbers that a read of the log can go on after.
     *
     * @param lastSequence the sequence number of the last entry, or 0 when the log has none
     * @param expiredSequence the largest sequence number of a propagated change that is removed, or 0 when none is
     */
    record Bounds(long lastSequence, long expiredSequence) {
    }

    /**
     * Adds an entry. The store gives it the next sequence number of the realm.
     *
     * @param entry the entry. Its sequence number is ignored.
     */
    default void appendEntry(ChangeLogEntry entry) {
        appendAll(List.of(entry));
    }

    /**
     * Adds entries in their order. The store gives them the next sequence numbers of the realm.
     *
     * @param entries the entries. Their sequence numbers are ignored.
     * @return the entries with their sequence numbers, in the same order
     */
    List<ChangeLogEntry> appendAll(List<ChangeLogEntry> entries);

    /**
     * Lists the entries of the realm, oldest first.
     *
     * @param after the sequence number that the entries come after, or 0 for all
     * @param resourceType the type of the resource, or null for every type
     * @param resourceId the ID of the resource, or null for every resource
     * @param kind the kind of the entries, or null for both kinds
     * @param first the number of entries to skip
     * @param max the largest number of entries to return
     * @return the entries
     */
    List<ChangeLogEntry> listPage(long after, ResourceType resourceType, String resourceId,
            ChangeLogEntry.EntryKind kind, int first, int max);

    /**
     * Counts the entries of the realm.
     *
     * @param resourceType the type of the resource, or null for every type
     * @param resourceId the ID of the resource, or null for every resource
     * @param kind the kind of the entries, or null for both kinds
     * @return the number of entries
     */
    long countMatching(ResourceType resourceType, String resourceId, ChangeLogEntry.EntryKind kind);

    /**
     * Reads the numbers that a read of the log can go on after.
     *
     * @return the numbers as they are now
     */
    Bounds sequenceBounds();

    /**
     * Locks the realm against its removal until the end of the transaction. It waits only for a removal of the realm
     * that runs. The removal takes the realm before the entries. So a caller that removes entries takes this lock
     * first, or the two can meet the entries in opposite orders and deadlock.
     *
     * @return false when the realm has nothing to lock, as a realm that has written nothing yet or one that is removed
     */
    boolean lockRealmAgainstRemoval();

    /**
     * Removes the propagated changes that were recorded before a time, and keeps the largest number that it removed.
     * It removes no entry of a write. The caller takes {@link #lockRealmAgainstRemoval()} first.
     *
     * @param before the time
     * @return the number of removed entries
     */
    long removePropagated(Instant before);

    /**
     * Lists the entries of one change order, oldest first.
     *
     * @param changeOrderId the ID of the change order
     * @param first the number of entries to skip
     * @param max the largest number of entries to return
     * @return the entries
     */
    List<ChangeLogEntry> listByChangeOrder(ChangeOrderId changeOrderId, int first, int max);

    /**
     * Counts the entries of one change order.
     *
     * @param changeOrderId the ID of the change order
     * @return the number of entries
     */
    long countByChangeOrder(ChangeOrderId changeOrderId);

    /**
     * Tells whether any entry belongs to a change order.
     *
     * @param changeOrderId the ID of the change order
     * @return true when the change order has entries
     */
    boolean existsForChangeOrder(ChangeOrderId changeOrderId);
}
