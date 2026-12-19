package net.exoego.keycloak.fuhito.jpa;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * Reads users of a realm from the tables of Keycloak with one query, for a page of a list. Keycloak has no read of
 * many users by ID. A user of a user storage provider is left out, so that its provider still gives its values.
 */
public final class LocalUsers {

    /**
     * The values of a user that the lists show.
     *
     * @param username the username
     * @param firstName the first name, or null
     * @param lastName the last name, or null
     */
    public record Row(String username, String firstName, String lastName) {
    }

    private LocalUsers() {
    }

    /**
     * Reads the users with the given IDs.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     * @param userIds the IDs of the users
     * @return the row by the ID of the user. A user of a user storage provider, or one that the realm does not
     *         have, is left out.
     */
    public static Map<UserId, Row> readByIds(EntityManager em, RealmId realmId, Collection<UserId> userIds) {
        Map<UserId, Row> rows = new HashMap<>();
        if (userIds.isEmpty()) {
            return rows;
        }
        em.createQuery("""
                        select u.id, u.username, u.firstName, u.lastName from UserEntity u
                        where u.realmId = :realmId and u.federationLink is null and %s"""
                        .formatted(ManyIds.isOneOf("u.id", "ids")), Object[].class)
                .setParameter("realmId", realmId.value())
                .setParameter("ids", ManyIds.textsOfKeycloakIds(userIds))
                .getResultList()
                .forEach(row -> rows.put(new UserId((String) row[0]), new Row((String) row[1], (String) row[2],
                        (String) row[3])));
        return rows;
    }
}
