package net.exoego.keycloak.fuhito.keycloak;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.jpa.RoleComposites;
import org.jboss.logging.Logger;
import org.keycloak.Config;
import org.keycloak.models.AdminRoles;
import org.keycloak.models.ClientModel;
import org.keycloak.models.Constants;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.keycloak.models.RoleModel;

/**
 * The roles that give access to the admin REST API of the extension.
 * They sit beside the admin roles of Keycloak, so that Keycloak checks them the same way.
 */
public final class FuhitoRoles {

    /**
     * Reads the org structure.
     */
    public static final String VIEW_STRUCTURE = "fuhito-view-structure";

    /**
     * Reads everything, also the data of people.
     */
    public static final String VIEW_PEOPLE = "fuhito-view-people";

    /**
     * Writes, but restores nothing and erases nothing.
     */
    public static final String MANAGE = "fuhito-manage";

    /**
     * Restores an export. A restore can replace every row of the realm, and it sets what no other write sets.
     */
    public static final String RESTORE = "fuhito-restore";

    /**
     * Erases the data of a person. Nothing brings it back.
     */
    public static final String ERASE = "fuhito-erase";

    // Each role comes after the roles that it contains.
    private static final List<Definition> ROLES = List.of(
            new Definition(VIEW_STRUCTURE, "Read the org structure of fuhito.", List.of()),
            new Definition(VIEW_PEOPLE, "Read the org structure and the data of people in fuhito.",
                    List.of(VIEW_STRUCTURE)),
            new Definition(MANAGE, "Read and write everything in fuhito, but restore and erase nothing.",
                    List.of(VIEW_PEOPLE)),
            new Definition(RESTORE, "Restore an export into fuhito, and read and write everything but an erase.",
                    List.of(MANAGE)),
            new Definition(ERASE, "Erase the data of a person in fuhito for good, and read everything.",
                    List.of(VIEW_PEOPLE)));

    // The admin roles of Keycloak contain these, and so all the roles.
    private static final List<String> OF_ADMINS = List.of(MANAGE, RESTORE, ERASE);

    private static final Logger LOG = Logger.getLogger(FuhitoRoles.class);

    private record Definition(String name, String description, List<String> contains) {
    }

    private FuhitoRoles() {
    }

    /**
     * Adds the roles to the admin clients of a realm, unless they are there.
     * A realm has the client {@code realm-management}, and the master realm has a client for each realm.
     * The administrators of both keep what they could do.
     *
     * @param realm the realm
     */
    public static void addTo(RealmModel realm) {
        ClientModel management = realm.getClientByClientId(Constants.REALM_MANAGEMENT_CLIENT_ID);
        if (management != null) {
            List<RoleModel> ofAdmins = addTo(management);
            RoleModel realmAdmin = management.getRole(AdminRoles.REALM_ADMIN);
            if (realmAdmin != null) {
                addComposites(realmAdmin, ofAdmins);
            }
        }
        ClientModel master = realm.getMasterAdminClient();
        if (master != null) {
            List<RoleModel> ofAdmins = addTo(master);
            RoleModel admin = master.getRealm().getRole(AdminRoles.ADMIN);
            if (admin != null) {
                addComposites(admin, ofAdmins);
            }
        }
    }

    /**
     * Writes a warning to the log for each role that contains a role of the extension, or that one of them contains,
     * when the extension did not set that. A holder of the containing role gets what the contained one gives. An
     * administrator who may change roles can set that at any time.
     *
     * @param session the session
     * @param em the entity manager of the session
     */
    static void warnOfOtherComposites(KeycloakSession session, EntityManager em) {
        RealmModel master = session.realms().getRealmByName(Config.getAdminRealm());
        Map<String, List<String>> contained = ROLES.stream()
                .collect(Collectors.toMap(Definition::name, Definition::contains));
        RoleComposites.findOtherPairs(em, contained, OF_ADMINS, AdminRoles.REALM_ADMIN,
                        master == null ? null : new RealmId(master.getId()), AdminRoles.ADMIN)
                .forEach(pair -> LOG.warnf("In the realm with the ID %s, the role %s contains the role %s. The "
                        + "extension did not set that. Each holder of %s gets what %s gives.", pair.realmId(),
                        pair.parent(), pair.child(), pair.parent(), pair.child()));
    }

    private static List<RoleModel> addTo(ClientModel client) {
        Map<String, RoleModel> roles = new HashMap<>();
        for (Definition definition : ROLES) {
            RoleModel role = ensureRole(client, definition.name(), definition.description());
            addComposites(role, definition.contains().stream().map(roles::get).toList());
            roles.put(definition.name(), role);
        }
        return OF_ADMINS.stream().map(roles::get).toList();
    }

    private static RoleModel ensureRole(ClientModel client, String name, String description) {
        RoleModel role = client.getRole(name);
        if (role == null) {
            role = client.addRole(name);
            role.setDescription(description);
        }
        return role;
    }

    private static void addComposites(RoleModel parent, List<RoleModel> children) {
        Set<String> contained = parent.getCompositesStream().map(RoleModel::getId).collect(Collectors.toSet());
        children.stream().filter(child -> !contained.contains(child.getId())).forEach(parent::addCompositeRole);
    }
}
