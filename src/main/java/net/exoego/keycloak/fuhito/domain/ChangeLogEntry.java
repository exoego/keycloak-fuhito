package net.exoego.keycloak.fuhito.domain;

import java.time.Instant;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * One entry of the change log. Entries are only added, never changed.
 * The valid period of a row says when a fact is true. An entry says when the system learned it, and from whom.
 *
 * @param id the ID
 * @param sequence the position of the entry in the change log of its realm, counted from 1. The store sets it.
 * @param recordedAt when the write happened
 * @param kind a write, or a propagated change
 * @param actorUserId the ID of the user who did the write, or null when no user did it
 * @param resourceType the type of the changed resource
 * @param resourceId the ID of the changed resource
 * @param operation what the write did to the resource
 * @param resourcePath the path of the request below the realm. For a propagated change, the path of the resource.
 * @param changeOrderId the ID of the change order that the write belongs to, or null
 * @param cause what caused a propagated change, or null for a write
 * @param causeSequence the sequence number of the entry of the write that caused a propagated change, or null
 */
public record ChangeLogEntry(String id, long sequence, Instant recordedAt, EntryKind kind, UserId actorUserId,
        ResourceType resourceType, String resourceId, Change operation, String resourcePath,
        ChangeOrderId changeOrderId, Cause cause, Long causeSequence) {

    /**
     * What a write did to a resource.
     */
    public enum Change {
        /** Something new was stored. */
        CREATE,
        /** Something stored was changed. */
        UPDATE,
        /** Something stored was removed. */
        DELETE
    }

    /**
     * The kind of an entry.
     */
    @Schema(name = "ChangeLogEntryKind")
    public enum EntryKind {
        /** A write to the resource. */
        WRITE,
        /** A change of the read of the resource that a write to other resources made. Nobody wrote the resource. */
        PROPAGATED
    }

    /**
     * What caused a propagated change.
     */
    public enum Cause {
        /** A write to the API, whose entry the propagated change names. */
        WRITE,
        /** The removal of an organization in Keycloak. */
        KEYCLOAK_ORGANIZATION_REMOVED,
        /** A change of the first name or the last name of a user in Keycloak. */
        KEYCLOAK_USER_NAME_CHANGED,
        /** The removal of a user in Keycloak. */
        KEYCLOAK_USER_REMOVED,
        /** A change of the realm attribute that says whether the family name of a user comes first. */
        KEYCLOAK_REALM_NAME_ORDER_CHANGED
    }

    /**
     * Makes the entry of a write.
     *
     * @param id the ID
     * @param recordedAt when the write happened
     * @param actorUserId the ID of the user who did the write, or null when no user did it
     * @param resourceType the type of the written resource
     * @param resourceId the ID of the written resource
     * @param operation what the write did to the resource
     * @param resourcePath the path of the request below the realm
     * @param changeOrderId the ID of the change order that the write belongs to, or null
     * @return the entry, with no sequence number yet
     */
    public static ChangeLogEntry ofWrite(String id, Instant recordedAt, UserId actorUserId, ResourceType resourceType,
            String resourceId, Change operation, String resourcePath, ChangeOrderId changeOrderId) {
        return new ChangeLogEntry(id, 0, recordedAt, EntryKind.WRITE, actorUserId, resourceType, resourceId, operation,
                resourcePath, changeOrderId, null, null);
    }

    /**
     * Makes the entry of a propagated change. It has no user, and its operation is {@code UPDATE}.
     *
     * @param id the ID
     * @param recordedAt when the cause happened
     * @param value the derived value that changed
     * @param resourceId the ID of the resource whose read changed
     * @param cause what changed the value
     * @param causeSequence the sequence number of the entry of the write that caused it, or null when no write of
     *         the API did
     * @param changeOrderId the ID of the change order of that write, or null
     * @return the entry, with no sequence number yet
     */
    public static ChangeLogEntry ofPropagatedChange(String id, Instant recordedAt, DerivedValue value,
            String resourceId, Cause cause, Long causeSequence, ChangeOrderId changeOrderId) {
        return new ChangeLogEntry(id, 0, recordedAt, EntryKind.PROPAGATED, null, value.resourceType(), resourceId,
                Change.UPDATE, value.resourcePath(resourceId), changeOrderId, cause, causeSequence);
    }

    /**
     * Makes the propagated change of a read that this write changed. It has the time and the change order of this
     * entry, and names this entry by its sequence number.
     *
     * @param id the ID of the new entry
     * @param change the read that changed
     * @return the entry, with no sequence number yet
     */
    public ChangeLogEntry causedChange(String id, PropagatedChange change) {
        return ofPropagatedChange(id, recordedAt, change.value(), change.resourceId(), Cause.WRITE, sequence,
                changeOrderId);
    }
}
