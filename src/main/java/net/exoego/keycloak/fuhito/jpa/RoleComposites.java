package net.exoego.keycloak.fuhito.jpa;

import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.RealmId;

/**
 * Reads from the tables of Keycloak which roles contain which, for the roles of the extension in every realm at
 * once. Keycloak has no read of the roles that contain a role.
 */
public final class RoleComposites {

    /**
     * A role that contains another one.
     *
     * @param realmId the ID of the realm of the containing role
     * @param parent the name of the containing role
     * @param child the name of the contained role
     */
    public record Pair(RealmId realmId, String parent, String child) {
    }

    private RoleComposites() {
    }

    /**
     * Finds the pairs with a client role of one of the given names that the extension did not set.
     *
     * @param em the entity manager of the transaction
     * @param contained the names of the roles of the extension, each with the names of the roles that it contains
     * @param ofAdmins the names of the roles of the extension that the admin roles of Keycloak contain
     * @param clientAdmin the name of the client role of Keycloak that contains those
     * @param masterRealmId the ID of the master realm, or null when there is none
     * @param masterAdmin the name of the realm role of the master realm that contains those
     * @return the other pairs
     */
    public static List<Pair> findOtherPairs(EntityManager em, Map<String, List<String>> contained,
            List<String> ofAdmins, String clientAdmin, RealmId masterRealmId, String masterAdmin) {
        return em.createQuery("""
                        select p.realmId, p.name, c.name, p.clientRole, p.clientId, c.clientId
                        from CompositeRoleEntity x join x.parentRole p join x.childRole c
                        where (c.clientRole = true and c.name in :names) or (p.clientRole = true and p.name in :names)
                        order by p.realmId, p.name, c.name""", Object[].class)
                .setParameter("names", contained.keySet())
                .getResultList()
                .stream()
                .filter(row -> {
                    String parent = (String) row[1];
                    String child = (String) row[2];
                    boolean sameClient = (boolean) row[3] && row[4].equals(row[5]);
                    boolean set = sameClient && contained.getOrDefault(parent, List.of()).contains(child);
                    boolean fromMaster = !(boolean) row[3] && new RealmId((String) row[0]).equals(masterRealmId)
                            && masterAdmin.equals(parent);
                    boolean fromAdmin = ofAdmins.contains(child)
                            && ((sameClient && clientAdmin.equals(parent)) || fromMaster);
                    return !set && !fromAdmin;
                })
                .map(row -> new Pair(new RealmId((String) row[0]), (String) row[1], (String) row[2]))
                .toList();
    }
}
