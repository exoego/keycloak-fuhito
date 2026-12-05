package net.exoego.keycloak.fuhito;

import java.util.List;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.RealmRepresentation;
import org.keycloak.representations.idm.RoleRepresentation;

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

            // The roles that the extension made at the start and for the new realm give no warning.
            assertEquals(List.of(), warnings(keycloak));
            Coverage.save(keycloak);
        }

        try (KeycloakContainer keycloak = KeycloakEnvironment.keycloakOn(DATABASE)) {
            keycloak.start();

            assertEquals(List.of("the role helper contains the role fuhito-erase.",
                    "the role helper contains the role fuhito-manage."), warnings(keycloak));
            Coverage.save(keycloak);
        }
    }
}
