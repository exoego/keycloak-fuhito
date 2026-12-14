package net.exoego.keycloak.fuhito;

import java.io.File;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.RealmRepresentation;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.ContainerLaunchException;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.output.ToStringConsumer;
import org.testcontainers.containers.startupcheck.OneShotStartupCheckStrategy;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A database user that may not create the btree_gist extension.
 */
class RestrictedDatabaseIT {

    @Test
    void keycloakStartsOnlyAfterAnAdministratorCreatesTheExtension() throws Exception {
        try (Network network = Network.newNetwork(); PostgreSQLContainer postgres = postgresOn(network)) {
            // Testcontainers removes a container that fails to start, and its log with it.
            ToStringConsumer log = new ToStringConsumer();
            try (KeycloakContainer keycloak = keycloakOn(network)
                    .withLogConsumer(log)
                    .withStartupCheckStrategy(new OneShotStartupCheckStrategy().withTimeout(Duration.ofMinutes(3)))) {
                assertThrows(ContainerLaunchException.class, keycloak::start);

                assertTrue(log.toUtf8String().contains("permission denied to create extension \"btree_gist\""),
                        log.toUtf8String());
            }

            sqlOn(postgres, "create extension btree_gist");
            try (KeycloakContainer keycloak = keycloakOn(network)
                    // This start also shows that the extension works with no organization feature.
                    .withEnv("KC_FEATURES_DISABLED", "organization")) {
                keycloak.start();

                assertEquals("8", sqlOn(postgres, "select count(*) from pg_constraint where conname like 'ex_fuhito_%'"));
                assertALinkToAnOrganizationIsRefused(keycloak);
                Coverage.saveCoverage(keycloak);
            }
        }
    }

    private static PostgreSQLContainer postgresOn(Network network) throws Exception {
        PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18")
                .withNetwork(network)
                .withNetworkAliases("restricted-postgres")
                .withDatabaseName("keycloak")
                .withUsername("owner")
                .withPassword("owner");
        postgres.start();
        // This user may use the public schema, and may not create extensions in the database.
        sqlOn(postgres, "create role limited login password 'limited'");
        sqlOn(postgres, "grant all on schema public to limited");
        return postgres;
    }

    private static KeycloakContainer keycloakOn(Network network) {
        return Coverage.keycloakContainer()
                .withNetwork(network)
                .withProviderLibsFrom(List.of(new File(System.getProperty("provider.jar"))))
                .withEnv("KC_DB", "postgres")
                .withEnv("KC_DB_URL", "jdbc:postgresql://restricted-postgres:5432/keycloak")
                .withEnv("KC_DB_USERNAME", "limited")
                .withEnv("KC_DB_PASSWORD", "limited");
    }

    private static void assertALinkToAnOrganizationIsRefused(KeycloakContainer keycloak) throws Exception {
        Keycloak admin = keycloak.getKeycloakAdminClient();
        var realm = new RealmRepresentation();
        realm.setRealm("no-organizations");
        realm.setEnabled(true);
        TestRealm.withTimeZone(realm);
        TestRealm.createRealm(admin, realm);
        Api api = new Api(keycloak.getAuthServerUrl(), "no-organizations", admin.tokenManager().getAccessTokenString());
        HttpResponse<String> unit = api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Clinic\"}}, \"validFrom\": \"2020-04-01\"}");
        assertEquals(201, unit.statusCode(), unit.body());

        HttpResponse<String> linked = api.putWithVersion("/org-units/" + Api.jsonBody(unit).get("id").asText() + "/organization",
                "{\"organizationId\": \"any\"}");

        assertEquals(400, linked.statusCode(), linked.body());
        assertEquals("organization.unknown", Api.jsonBody(linked).get("error").asText());
    }

    private static String sqlOn(PostgreSQLContainer postgres, String sql) throws Exception {
        return KeycloakEnvironment.runSqlOn(postgres, sql);
    }
}
