package net.exoego.keycloak.fuhito.service;

import java.util.Map;

import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.SourceSystem;

/**
 * Tells which IDs of people a mask or an erase removed. A file of another system often still has such a person. So a
 * write that gives a person one of these IDs fails, until the ID is allowed again.
 */
public interface RemovedIds {

    /**
     * Knows no removed ID.
     */
    RemovedIds NONE = (source, externalId) -> false;

    /**
     * Tells whether a mask or an erase removed the ID from a person.
     *
     * @param source the name of the system
     * @param externalId the ID in that system
     * @return true when the ID was removed and is not allowed again
     */
    boolean isRemoved(SourceSystem source, ExternalId externalId);

    /**
     * Fails when a mask or an erase removed the ID from a person.
     *
     * @param source the name of the system
     * @param externalId the ID in that system
     * @throws FuhitoException when the ID was removed and is not allowed again
     */
    default void requireNone(SourceSystem source, ExternalId externalId) {
        if (isRemoved(source, externalId)) {
            throw FuhitoException.dataConflict("external_id.removed",
                    Map.of("source", source, "externalId", externalId));
        }
    }
}
