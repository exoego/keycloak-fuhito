package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.PartialImportRepresentation;
import org.keycloak.representations.idm.RealmRepresentation;
import org.keycloak.representations.idm.RoleRepresentation;
import org.keycloak.representations.idm.RolesRepresentation;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * What Keycloak does when it starts again on a database that an earlier start wrote. A start takes most of the time
 * of such a test, so the tests share one database and its two starts.
 */
class RestartIT {

    private static final String DATABASE = "fuhito_restart";

    private static final String OPTION = "KC_SPI_ADMIN_REALM_RESTAPI_EXTENSION__FUHITO__STATEMENT_TIMEOUT";

    private static final KeycloakContainer RESTARTED = KeycloakEnvironment.keycloakOn(DATABASE);

    private static String heldUnit;

    private static HttpResponse<String> stoppedByTheOption;

    private static List<String> warningsOfTheFirstStart;

    private static List<String> inViewPeopleBeforeTheRestart;

    @BeforeAll
    static void startKeycloakAgainOnTheDatabaseOfItsFirstStart() throws Exception {
        KeycloakEnvironment.runSql("create database " + DATABASE);
        // The database has no limit, so the one of the option holds.
        try (KeycloakContainer first = KeycloakEnvironment.keycloakOn(DATABASE).withEnv(OPTION, "2")) {
            first.start();
            letTheOptionStopADelete(first);
            letRolesContainRolesOfTheExtension(first);
            warningsOfTheFirstStart = warningsOf(first);
            Coverage.saveCoverage(first);
        }
        // The database has a shorter limit than the default of the option, so the one of the database holds.
        KeycloakEnvironment.runSql("alter database " + DATABASE + " set statement_timeout = '2s'");
        RESTARTED.start();
    }

    @AfterAll
    static void stopKeycloak() {
        Coverage.saveCoverage(RESTARTED);
        RESTARTED.stop();
    }

    private static void letTheOptionStopADelete(KeycloakContainer first) throws Exception {
        Api api = apiOfNewRealm(first, enabledRealm("limits"));
        heldUnit = Api.jsonBody(api.postJson("/org-units", """
                {"primaryLanguage": "ja", "names": {"ja": {"name": "病院"}}, "validFrom": "2020-04-01"}"""))
                .get("id").asText();
        stoppedByTheOption = waitingDelete(api, heldUnit);
    }

    private static void letRolesContainRolesOfTheExtension(KeycloakContainer first) {
        TestRealm.createRealm(first.getKeycloakAdminClient(), enabledRealm("roles"));
        RealmResource realm = first.getKeycloakAdminClient().realm("roles");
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
        inViewPeopleBeforeTheRestart = compositesOf(realm, management, "fuhito-view-people");
    }

    private static RealmRepresentation enabledRealm(String name) {
        var realm = new RealmRepresentation();
        realm.setRealm(name);
        realm.setEnabled(true);
        return realm;
    }

    private static Api apiOfNewRealm(KeycloakContainer keycloak, RealmRepresentation realm) {
        TestRealm.withTimeZone(realm);
        TestRealm.createRealm(keycloak.getKeycloakAdminClient(), realm);
        return apiOf(keycloak, realm.getRealm());
    }

    private static Api apiOf(KeycloakContainer keycloak, String realm) {
        return new Api(keycloak.getAuthServerUrl(), realm,
                keycloak.getKeycloakAdminClient().tokenManager().getAccessTokenString());
    }

    // A delete that waits for a row that another connection holds, and never gets it.
    private static HttpResponse<String> waitingDelete(Api api, String unit) throws Exception {
        try (Connection holder = KeycloakEnvironment.openConnection(DATABASE)) {
            holder.setAutoCommit(false);
            KeycloakEnvironment.lockOne(holder, "select id from fuhito_org_unit where id = ? for no key update", unit);
            HttpResponse<String> response = KeycloakEnvironment
                    .inBackground(() -> api.sendDelete("/org-units/" + unit + "?version=1"))
                    .get(60, TimeUnit.SECONDS);
            holder.rollback();
            return response;
        }
    }

    private static void assertTimedOut(HttpResponse<String> response) throws Exception {
        assertEquals(503, response.statusCode(), response.body());
        assertEquals("request.timed_out", Api.jsonBody(response).get("error").asText());
    }

    private static List<String> warningsOf(KeycloakContainer keycloak) {
        return keycloak.getLogs().lines()
                .filter(line -> line.contains("The extension did not set that."))
                .map(line -> line.substring(line.indexOf("the role"), line.indexOf(" The extension")))
                .toList();
    }

    private static List<String> compositesOf(RealmResource realm, String management, String role) {
        return realm.clients().get(management).roles().get(role).getRoleComposites().stream()
                .map(RoleRepresentation::getName).sorted().toList();
    }

    // Each request of the API gets a time limit for its statements. The limit never makes the one of the database
    // longer.
    @Test
    void aStatementOfARequestStopsAtTheShorterOfTheTwoLimits() throws Exception {
        assertTimedOut(stoppedByTheOption);
        Api api = apiOf(RESTARTED, "limits");

        assertTimedOut(waitingDelete(api, heldUnit));
        assertEquals(204, api.sendDelete("/org-units/" + heldUnit + "?version=1").statusCode());
    }

    // At its start, the extension warns of each role that contains one of its roles when it did not set that itself.
    @Test
    void theStartWarnsOfARoleThatContainsARoleOfTheExtension() {
        // The roles that the extension made at the start and for a new realm give no warning.
        assertEquals(List.of(), warningsOfTheFirstStart);
        assertEquals(List.of("the role fuhito-view-structure contains the role fuhito-erase.",
                "the role helper contains the role fuhito-erase.",
                "the role helper contains the role fuhito-manage."), warningsOf(RESTARTED));
        // The start adds what the extension sets itself, and takes nothing away.
        RealmResource realm = RESTARTED.getKeycloakAdminClient().realm("roles");
        String management = realm.clients().findByClientId("realm-management").getFirst().getId();
        assertEquals(List.of(), inViewPeopleBeforeTheRestart);
        assertEquals(List.of("fuhito-view-structure"), compositesOf(realm, management, "fuhito-view-people"));
        assertEquals(List.of("fuhito-erase"), compositesOf(realm, management, "fuhito-view-structure"));
    }
}
