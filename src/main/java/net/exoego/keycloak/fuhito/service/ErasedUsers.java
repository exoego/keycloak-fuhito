package net.exoego.keycloak.fuhito.service;

import java.util.Map;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * Tells which Keycloak users had the data of their person erased. Keycloak often still has such a user. So a write
 * that links a person to the user fails, until the user is allowed again.
 */
public interface ErasedUsers {

    /**
     * Knows no erased user.
     */
    ErasedUsers NONE = userId -> false;

    /**
     * Tells whether an erase removed the person of the user.
     *
     * @param userId the ID of the Keycloak user
     * @return true when the person was erased and the user is not allowed again
     */
    boolean isErased(UserId userId);

    /**
     * Fails when an erase removed the person of the user.
     *
     * @param userId the ID of the Keycloak user
     * @throws FuhitoException when the person was erased and the user is not allowed again
     */
    default void requireNone(UserId userId) {
        if (isErased(userId)) {
            throw FuhitoException.dataConflict("person.user_erased", Map.of("userId", userId));
        }
    }
}
