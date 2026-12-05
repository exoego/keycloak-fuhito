package net.exoego.keycloak.fuhito;

import java.util.List;
import java.util.Map;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.PartialImportRepresentation;
import org.keycloak.representations.idm.RealmRepresentation;
import org.keycloak.representations.idm.RoleRepresentation;
import org.keycloak.representations.idm.RolesRepresentation;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * At its start, the extension warns of each role that contains one of its roles when it did not set that itself.
 */
class RoleCompositesIT {

    private static final String DATABASE = "fuhito_role_composites";

    private static List<String> warnings(KeycloakContainer keycloak) {
        return keycloak.getLogs().lines()
                .filter(line -> line.contains("The extension did not set that."))
                .map(line -> line.substring(line.indexOf("the role"), line.indexOf(" The extension")))
                .toList();
    }

    private static List<String> contained(RealmResource realm, String management, String role) {
        return realm.clients().get(management).roles().get(role).getRoleComposites().stream()
                .map(RoleRepresentation::getName).sorted().toList();
    }

    @Test
    void theStartWarnsOfARoleThatContainsARoleOfTheExtension() throws Exception {
        KeycloakEnvironment.sql("create database " + DATABASE);
        try (KeycloakContainer keycloak = KeycloakEnvironment.keycloakOn(DATABASE)) {
            keycloak.start();
            var created = new RealmRepresentation();
            created.setRealm("roles");
            created.setEnabled(true);
            TestRealm.createRealm(keycloak.getKeycloakAdminClient(), created);
            RealmResource realm = keycloak.getKeycloakAdminClient().realm("roles");
            String management = realm.clients().findByClientId("realm-management").getFirst().getId();
            RoleRepresentation manage = realm.clients().get(management).roles().get("fuhito-manage")
                    .toRepresentation();
            RoleRepresentation erase = realm.clients().get(management).roles().get("fuhito-erase")
                    .toRepresentation();
            RoleRepresentation helper = new RoleRepresentation();
            helper.setName("helper");
            realm.roles().create(helper);

            // An administrator who may change roles makes a role of the realm contain roles of the extension.
            realm.roles().get("helper").addComposites(List.of(manage, erase));

            // A partial import puts a new role in place of a role of the extension. The new one contains another
            // role of the extension, and fuhito-view-people does not contain it.
            var contains = new RoleRepresentation.Composites();
            contains.setClient(Map.of("realm-management", List.of("fuhito-erase")));
            RoleRepresentation replaced = new RoleRepresentation();
            replaced.setName("fuhito-view-structure");
            replaced.setComposite(true);
            replaced.setComposites(contains);
            var roles = new RolesRepresentation();
            roles.setClient(Map.of("realm-management", List.of(replaced)));
            var partial = new PartialImportRepresentation();
            partial.setIfResourceExists("OVERWRITE");
            partial.setRoles(roles);
            try (Response imported = realm.partialImport(partial)) {
                assertEquals(200, imported.getStatus());
            }
            assertEquals(List.of(), contained(realm, management, "fuhito-view-people"));

            // The roles that the extension made at the start and for the new realm give no warning.
            assertEquals(List.of(), warnings(keycloak));
            Coverage.save(keycloak);
        }

        try (KeycloakContainer keycloak = KeycloakEnvironment.keycloakOn(DATABASE)) {
            keycloak.start();

            assertEquals(List.of("the role fuhito-view-structure contains the role fuhito-erase.",
                    "the role helper contains the role fuhito-erase.",
                    "the role helper contains the role fuhito-manage."), warnings(keycloak));
            // The start adds what the extension sets itself, and takes nothing away.
            RealmResource realm = keycloak.getKeycloakAdminClient().realm("roles");
            String management = realm.clients().findByClientId("realm-management").getFirst().getId();
            assertEquals(List.of("fuhito-view-structure"), contained(realm, management, "fuhito-view-people"));
            assertEquals(List.of("fuhito-erase"), contained(realm, management, "fuhito-view-structure"));
            Coverage.save(keycloak);
        }
    }
}
