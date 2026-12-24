package net.exoego.keycloak.fuhito.jpa;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * Reads users of a realm from the tables of Keycloak with one query, because Keycloak has no read of many users by ID.
 * A user that a provider such as LDAP imported has a row too. The row has the values of the last import or sync, and
 * this read does not ask the provider.
 */
public final class UserRows {

    /**
     * The values of a user that the reads show.
     *
     * @param username the username
     * @param firstName the first name, or null
     * @param lastName the last name, or null
     */
    public record Row(String username, String firstName, String lastName) {
    }

    private UserRows() {
    }

    /**
     * Reads the users with the given IDs.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     * @param userIds the IDs of the users
     * @return the row by the ID of the user. A user with no row is left out. The realm does not have it, or its
     *         provider imports no users.
     */
    public static Map<UserId, Row> readByIds(EntityManager em, RealmId realmId, Collection<UserId> userIds) {
        Map<UserId, Row> rows = new HashMap<>();
        if (userIds.isEmpty()) {
            return rows;
        }
        em.createQuery(QueryText.ofTemplate("""
                        select u.id, u.username, u.firstName, u.lastName from UserEntity u
                        where u.realmId = :realmId and %s""", ManyIds.isOneOf("u.id", "ids")).toQueryString(),
                        Object[].class)
                .setParameter("realmId", realmId.value())
                .setParameter("ids", ManyIds.textsOfKeycloakIds(userIds))
                .getResultList()
                .forEach(row -> rows.put(new UserId((String) row[0]), new Row((String) row[1], (String) row[2],
                        (String) row[3])));
        return rows;
    }
}
