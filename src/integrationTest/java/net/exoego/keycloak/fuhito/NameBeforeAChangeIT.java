package net.exoego.keycloak.fuhito;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.resource.UsersResource;
import org.keycloak.representations.idm.RealmRepresentation;
import org.keycloak.representations.idm.UserRepresentation;
import org.testcontainers.images.builder.Transferable;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waitingFor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * With no user cache, the read of the name from before a change needs a second connection. When the changes at the
 * same moment hold every connection of the pool, that read fails.
 */
class NameBeforeAChangeIT {

    private static final String DATABASE = "fuhito_name_before";

    private static final int CONNECTIONS = 3;

    private static List<String> propagatedOf(Api api, String person) throws Exception {
        return Api.jsonBody(api.sendGet("/change-log?kind=PROPAGATED&resourceId=" + person)).valueStream()
                .map(entry -> entry.get("cause").asText())
                .toList();
    }

    private static boolean updateUser(UsersResource users, UserRepresentation user) {
        users.get(user.getId()).update(user);
        return true;
    }

    @Test
    void aNewNameIsInTheChangeLogAlsoWhenTheOldOneCannotBeRead() throws Exception {
        KeycloakEnvironment.runSql("create database " + DATABASE);
        try (KeycloakContainer keycloak = KeycloakEnvironment.keycloakOn(DATABASE)
                .withEnv("KC_SPI_USER_CACHE__DEFAULT__ENABLED", "false")
                .withEnv("KC_DB_POOL_MAX_SIZE", Integer.toString(CONNECTIONS))
                .withCopyToContainer(Transferable.of("quarkus.datasource.jdbc.acquisition-timeout=2S\n"),
                        "/opt/keycloak/conf/quarkus.properties")) {
            keycloak.start();
            var realm = new RealmRepresentation();
            realm.setRealm("names");
            realm.setEnabled(true);
            TestRealm.withTimeZone(realm);
            TestRealm.createRealm(keycloak.getKeycloakAdminClient(), realm);
            String realmId = keycloak.getKeycloakAdminClient().realm("names").toRepresentation().getId();
            UsersResource users = keycloak.getKeycloakAdminClient().realm("names").users();
            Api api = new Api(keycloak.getAuthServerUrl(), "names",
                    keycloak.getKeycloakAdminClient().tokenManager().getAccessTokenString());
            List<UserRepresentation> all = new ArrayList<>();
            List<String> people = new ArrayList<>();
            for (int i = 0; i < CONNECTIONS; i++) {
                var user = new UserRepresentation();
                user.setUsername("user-" + i);
                user.setFirstName("Taro");
                user.setLastName("Yamada");
                try (Response created = users.create(user)) {
                    user.setId(CreatedResponseUtil.getCreatedId(created));
                }
                all.add(user);
                people.add(Api.jsonBody(api.postJson("/people", "{\"userId\": \"" + user.getId() + "\"}")).get("id")
                        .asText());
            }
            // With a free connection, the extension sees that the name is the same.
            all.getFirst().setEmail("taro@example.com");
            updateUser(users, all.getFirst());
            assertEquals(List.of(), propagatedOf(api, people.getFirst()));

            List<CompletableFuture<Boolean>> updates = new ArrayList<>();
            try (Connection bulkWrite = KeycloakEnvironment.openConnection(DATABASE)) {
                bulkWrite.setAutoCommit(false);
                KeycloakEnvironment.lockOne(bulkWrite,
                        "select realm_id from fuhito_realm_write where realm_id = ? for no key update", realmId);
                for (UserRepresentation user : all) {
                    user.setFirstName("Jiro");
                    updates.add(waitingFor(bulkWrite, () -> updateUser(users, user)));
                }
                bulkWrite.rollback();
            }
            for (CompletableFuture<Boolean> update : updates) {
                assertTrue(update.get(60, TimeUnit.SECONDS));
            }

            assertTrue(keycloak.getLogs().contains("could not read the name that the user"), keycloak.getLogs());
            for (String person : people) {
                assertEquals("Jiro Yamada", Api.jsonBody(api.sendGet("/people/" + person)).get("name").asText());
                assertEquals(List.of("KEYCLOAK_USER_NAME_CHANGED"), propagatedOf(api, person));
            }
            Coverage.saveCoverage(keycloak);
        }
    }
}
