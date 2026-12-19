package net.exoego.keycloak.fuhito.store;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * The users of one realm.
 */
public interface UserDirectory {

    /**
     * Tells whether the realm has a user with the ID.
     *
     * @param userId the ID of the user
     * @return true when the user exists
     */
    boolean userExists(UserId userId);

    /**
     * Tells whether the ID is of a user of the realm, or of a removed user that the extension still has data
     * about. Reads use this, so that the history of a removed user stays readable.
     *
     * @param userId the ID of the user
     * @return true when the user exists or left data behind
     */
    default boolean isKnown(UserId userId) {
        return userExists(userId);
    }

    /**
     * Finds the ID of the user with a username.
     *
     * @param username the username
     * @return the ID, or empty when the realm has no such user
     */
    default Optional<UserId> findIdByUsername(String username) {
        return Optional.empty();
    }

    /**
     * Finds the username of a user.
     *
     * @param userId the ID of the user
     * @return the username, or empty when the realm has no such user
     */
    default Optional<String> usernameOf(UserId userId) {
        return Optional.empty();
    }

    /**
     * Returns the name of a user as Keycloak has it, for a person record that has no name of its own.
     *
     * @param userId the ID of the user
     * @return the name, or empty when the user does not exist or has no name
     */
    default Optional<String> displayName(UserId userId) {
        return Optional.empty();
    }

    /**
     * Finds the username of each of some users, with one read for the users of the tables of Keycloak.
     *
     * @param userIds the IDs of the users
     * @return the username by the ID of the user. A user that the realm does not have is left out.
     */
    default Map<UserId, String> usernamesOf(Collection<UserId> userIds) {
        Map<UserId, String> found = new HashMap<>();
        userIds.forEach(id -> usernameOf(id).ifPresent(name -> found.put(id, name)));
        return found;
    }

    /**
     * Returns the name of each of some users as Keycloak has it, with one read for the users of the tables of
     * Keycloak.
     *
     * @param userIds the IDs of the users
     * @return the name by the ID of the user. A user that does not exist or has no name is left out.
     */
    default Map<UserId, String> displayNames(Collection<UserId> userIds) {
        Map<UserId, String> found = new HashMap<>();
        userIds.forEach(id -> displayName(id).ifPresent(name -> found.put(id, name)));
        return found;
    }

    /**
     * Empties the first and the last name of a user.
     *
     * @param userId the ID of the user
     * @return false when the realm has no such user
     * @throws net.exoego.keycloak.fuhito.domain.FuhitoException when the user cannot be changed
     */
    default boolean clearName(UserId userId) {
        return false;
    }
}
