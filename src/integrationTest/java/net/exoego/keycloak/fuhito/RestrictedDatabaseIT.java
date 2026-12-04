package net.exoego.keycloak.fuhito;

import java.io.File;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.RealmRepresentation;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.Network;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * A database user that may not create the btree_gist extension.
 */
class RestrictedDatabaseIT {

    private static final String REALM = "broken-rules";

    private static final String REALM_ID = "broken-rules-id";

    private static final String UNIT = """
            {"primaryLanguage": "ja", "names": {"ja": {"name": "Unit"}}, "code": "%s", "validFrom": "2020-04-01"}""";

    @Test
    void keycloakStartsWithoutTheConstraintsAndAddsThemLater() throws Exception {
        try (Network network = Network.newNetwork(); PostgreSQLContainer postgres = postgres(network)) {
            try (KeycloakContainer keycloak = keycloak(network)) {
                keycloak.start();

                assertEquals("0", psql(postgres, "select count(*) from pg_extension where extname = 'btree_gist'"));
                assertEquals("0", psql(postgres, "select count(*) from pg_constraint where conname like 'ex_fuhito_%'"));
                assertNotEquals("0", psql(postgres, "select count(*) from information_schema.tables"
                        + " where table_name like 'fuhito\\_%'"));
                Coverage.save(keycloak);
            }

            // After an administrator creates the extension, the next start adds the constraints.
            psql(postgres, "create extension btree_gist");
            try (KeycloakContainer keycloak = keycloak(network)
                    // This start also shows that the extension works with no organization feature.
                    .withEnv("KC_FEATURES_DISABLED", "organization")) {
                keycloak.start();

                assertEquals("8", psql(postgres, "select count(*) from pg_constraint where conname like 'ex_fuhito_%'"));
                assertALinkToAnOrganizationIsRefused(keycloak);
                Coverage.save(keycloak);
            }
        }
    }

    @Test
    void rowsThatBreakARuleLetKeycloakStartAndAreInTheLog() throws Exception {
        try (Network network = Network.newNetwork(); PostgreSQLContainer postgres = postgres(network)) {
            String ward;
            String clinic;
            try (KeycloakContainer keycloak = keycloak(network)) {
                keycloak.start();
                Api api = realm(keycloak);
                ward = orgUnit(api, "ward");
                clinic = orgUnit(api, "clinic");
                // Two creates at the same moment store this while the database has no constraint.
                psql(postgres, "update fuhito_org_unit_version set code = 'ward'");
                Coverage.save(keycloak);
            }

            psql(postgres, "create extension btree_gist");
            try (KeycloakContainer keycloak = keycloak(network)) {
                keycloak.start();

                List<String> warnings = keycloak.getLogs().lines()
                        .filter(line -> line.contains("because stored rows break it"))
                        .map(line -> line.substring(line.indexOf("The database does not get")))
                        .toList();
                assertEquals(List.of("The database does not get the rule EX_FUHITO_ORG_UNIT_VERSION_CODE, because "
                        + "stored rows break it. They are of these org units: "
                        + Stream.of(ward, clinic).sorted().map(id -> id + " in the realm with the ID " + REALM_ID)
                                .collect(Collectors.joining(", "))
                        + ". Change them through the API. The next start of Keycloak tries again."), warnings);
                // The names of reference items break no rule, so their constraint is there.
                assertEquals("ex_fuhito_ref_item_name_period",
                        psql(postgres, "select conname from pg_constraint where conname like 'ex_fuhito_%'"));

                Api api = api(keycloak);
                HttpResponse<String> changed = api.putWithVersion("/org-units/" + clinic, UNIT.formatted("clinic"));
                assertEquals(200, changed.statusCode(), changed.body());
                Coverage.save(keycloak);
            }

            try (KeycloakContainer keycloak = keycloak(network)) {
                keycloak.start();

                assertEquals("8", psql(postgres, "select count(*) from pg_constraint where conname like 'ex_fuhito_%'"));
                assertFalse(keycloak.getLogs().contains("because stored rows break it"));
                Coverage.save(keycloak);
            }
        }
    }

    private static PostgreSQLContainer postgres(Network network) throws Exception {
        PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18")
                .withNetwork(network)
                .withNetworkAliases("restricted-postgres")
                .withDatabaseName("keycloak")
                .withUsername("owner")
                .withPassword("owner");
        postgres.start();
        // This user may use the public schema, and may not create extensions in the database.
        psql(postgres, "create role limited login password 'limited'");
        psql(postgres, "grant all on schema public to limited");
        return postgres;
    }

    private static KeycloakContainer keycloak(Network network) {
        return Coverage.keycloak()
                .withNetwork(network)
                .withProviderLibsFrom(List.of(new File(System.getProperty("provider.jar"))))
                .withEnv("KC_DB", "postgres")
                .withEnv("KC_DB_URL", "jdbc:postgresql://restricted-postgres:5432/keycloak")
                .withEnv("KC_DB_USERNAME", "limited")
                .withEnv("KC_DB_PASSWORD", "limited");
    }

    private static Api realm(KeycloakContainer keycloak) {
        var realm = new RealmRepresentation();
        realm.setId(REALM_ID);
        realm.setRealm(REALM);
        realm.setEnabled(true);
        TestRealm.withTimeZone(realm);
        TestRealm.createRealm(keycloak.getKeycloakAdminClient(), realm);
        return api(keycloak);
    }

    private static Api api(KeycloakContainer keycloak) {
        return new Api(keycloak.getAuthServerUrl(), REALM,
                keycloak.getKeycloakAdminClient().tokenManager().getAccessTokenString());
    }

    private static String orgUnit(Api api, String code) throws Exception {
        HttpResponse<String> created = api.post("/org-units", UNIT.formatted(code));
        assertEquals(201, created.statusCode(), created.body());
        return Api.json(created).get("id").asText();
    }

    private static void assertALinkToAnOrganizationIsRefused(KeycloakContainer keycloak) throws Exception {
        Keycloak admin = keycloak.getKeycloakAdminClient();
        var realm = new RealmRepresentation();
        realm.setRealm("no-organizations");
        realm.setEnabled(true);
        TestRealm.withTimeZone(realm);
        TestRealm.createRealm(admin, realm);
        Api api = new Api(keycloak.getAuthServerUrl(), "no-organizations", admin.tokenManager().getAccessTokenString());
        HttpResponse<String> unit = api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Clinic\"}}, \"validFrom\": \"2020-04-01\"}");
        assertEquals(201, unit.statusCode(), unit.body());

        HttpResponse<String> linked = api.putWithVersion("/org-units/" + Api.json(unit).get("id").asText() + "/organization",
                "{\"organizationId\": \"any\"}");

        assertEquals(400, linked.statusCode(), linked.body());
        assertEquals("organization.unknown", Api.json(linked).get("error").asText());
    }

    private static String psql(PostgreSQLContainer postgres, String sql) throws Exception {
        return KeycloakEnvironment.run(postgres, sql);
    }
}
