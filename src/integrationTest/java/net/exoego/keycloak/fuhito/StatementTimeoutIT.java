package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.util.concurrent.TimeUnit;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import org.junit.jupiter.api.Test;
import org.keycloak.representations.idm.RealmRepresentation;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Each request of the API gets a time limit for its statements. The limit never makes the one of the database longer.
 */
class StatementTimeoutIT {

    private static final String DATABASE = "fuhito_statement_timeout";

    private static final String OPTION = "KC_SPI_ADMIN_REALM_RESTAPI_EXTENSION__FUHITO__STATEMENT_TIMEOUT";

    // A delete that waits for a row that another connection holds, and never gets it.
    private static HttpResponse<String> waitingDelete(Api api, String unit) throws Exception {
        try (Connection holder = KeycloakEnvironment.connection(DATABASE)) {
            holder.setAutoCommit(false);
            KeycloakEnvironment.update(holder, "update fuhito_org_unit set version = version where id = ?", unit);
            HttpResponse<String> response = KeycloakEnvironment
                    .inBackground(() -> api.delete("/org-units/" + unit + "?version=1"))
                    .get(60, TimeUnit.SECONDS);
            holder.rollback();
            return response;
        }
    }

    private static void assertTimedOut(HttpResponse<String> response) throws Exception {
        assertEquals(503, response.statusCode(), response.body());
        assertEquals("request.timed_out", Api.json(response).get("error").asText());
    }

    private static Api api(KeycloakContainer keycloak) {
        return new Api(keycloak.getAuthServerUrl(), "limits",
                keycloak.getKeycloakAdminClient().tokenManager().getAccessTokenString());
    }

    @Test
    void aStatementOfARequestStopsAtTheShorterOfTheTwoLimits() throws Exception {
        KeycloakEnvironment.sql("create database " + DATABASE);
        String unit;
        // The database has no limit, so the one of the option holds.
        try (KeycloakContainer keycloak = KeycloakEnvironment.keycloakOn(DATABASE).withEnv(OPTION, "2")) {
            keycloak.start();
            var realm = new RealmRepresentation();
            realm.setRealm("limits");
            realm.setEnabled(true);
            TestRealm.withTimeZone(realm);
            TestRealm.createRealm(keycloak.getKeycloakAdminClient(), realm);
            Api api = api(keycloak);
            unit = Api.json(api.post("/org-units", """
                    {"primaryLanguage": "ja", "names": {"ja": {"name": "病院"}}, "validFrom": "2020-04-01"}"""))
                    .get("id").asText();

            assertTimedOut(waitingDelete(api, unit));
            Coverage.save(keycloak);
        }

        // The database has a shorter limit than the default of the option, so the one of the database holds.
        KeycloakEnvironment.sql("alter database " + DATABASE + " set statement_timeout = '2s'");
        try (KeycloakContainer keycloak = KeycloakEnvironment.keycloakOn(DATABASE)) {
            keycloak.start();
            Api api = api(keycloak);

            assertTimedOut(waitingDelete(api, unit));
            assertEquals(204, api.delete("/org-units/" + unit + "?version=1").statusCode());
            Coverage.save(keycloak);
        }
    }
}
