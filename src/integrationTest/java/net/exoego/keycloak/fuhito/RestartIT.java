package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.queryRows;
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

    private static String assignment;

    private static String parent;

    private static String child;

    @BeforeAll
    static void startKeycloakAgainOnTheDatabaseOfItsFirstStart() throws Exception {
        KeycloakEnvironment.runSql("create database " + DATABASE);
        // The database has no limit, so the one of the option holds.
        try (KeycloakContainer first = KeycloakEnvironment.keycloakOn(DATABASE).withEnv(OPTION, "2")) {
            first.start();
            letTheOptionStopADelete(first);
            letRolesContainRolesOfTheExtension(first);
            writeAnAssignmentWithTwoRows(first);
            nameTheDefaultHierarchyInOtherRows(first);
            warningsOfTheFirstStart = warningsOf(first);
            Coverage.saveCoverage(first);
        }
        try (Connection connection = KeycloakEnvironment.openConnection(DATABASE);
                Statement statement = connection.createStatement()) {
            moveTheVersionBackToTheRowsOfTheAssignment(statement);
            moveEachDefaultHierarchyBackToTheIdOfItsRealm(statement);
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

    private static void writeAnAssignmentWithTwoRows(KeycloakContainer first) throws Exception {
        Api api = apiOfNewRealm(first, enabledRealm("versions"));
        TestRealm.legalEntity(api, "法人");
        String unit = Api.jsonBody(api.postJson("/org-units", """
                {"primaryLanguage": "ja", "names": {"ja": {"name": "病院"}}, "validFrom": "2020-04-01"}"""))
                .get("id").asText();
        String person = Api.jsonBody(api.postJson("/people", """
                {"primaryLanguage": "ja", "names": {"ja": {"name": "山田"}}}""")).get("id").asText();
        assignment = Api.jsonBody(api.postJson("/staff", """
                {"personId": "%s", "orgUnitId": "%s", "validFrom": "2020-04-01"}""".formatted(person, unit)))
                .get("assignment").get("id").asText();
        assertEquals(200, api.putJson("/assignments/" + assignment + "/details", """
                {"version": 1, "validFrom": "2024-04-01", "primary": true, "displayOrder": 3}""")
                .statusCode());
    }

    private static void nameTheDefaultHierarchyInOtherRows(KeycloakContainer first) throws Exception {
        RealmRepresentation realm = enabledRealm("hierarchies");
        // An administrator chose this ID. With it, the path of the hierarchy was the path of the count.
        realm.setId("count");
        Api api = apiOfNewRealm(first, realm);
        String hierarchy = Api.jsonBody(api.sendGet("/hierarchies")).get(0).get("id").asText();
        parent = Api.jsonBody(api.postJson("/org-units", """
                {"primaryLanguage": "ja", "names": {"ja": {"name": "病院"}}, "validFrom": "2020-04-01"}"""))
                .get("id").asText();
        child = Api.jsonBody(api.postJson("/org-units", """
                {"primaryLanguage": "ja", "names": {"ja": {"name": "病棟"}}, "parentId": "%s",
                 "validFrom": "2020-04-01"}""".formatted(parent))).get("id").asText();
        assertEquals(200, api.putWithVersion("/hierarchies/" + hierarchy, """
                {"name": "本務"}""").statusCode());
        assertEquals(200, api.putWithVersion("/external-ids", """
                {"resourceType": "HIERARCHY", "resourceId": "%s", "source": "hr", "externalId": "H-1"}"""
                .formatted(hierarchy)).statusCode());
    }

    // The schema before the change set. The two rows of the only assignment have version 7.
    private static void moveTheVersionBackToTheRowsOfTheAssignment(Statement statement) throws Exception {
        statement.execute("alter table fuhito_assignment drop constraint fk_fuhito_assignment_version");
        statement.execute("alter table fuhito_assignment add column version bigint default 1 not null");
        statement.execute("drop table fuhito_assignment_version");
        statement.execute("delete from databasechangelog_fuhito where id = '0.1.0-assignment-version'");
        statement.execute("update fuhito_assignment set version = 7");
        assertEquals(List.of("7", "7"), queryRows(statement, "select version from fuhito_assignment"));
    }

    // The rows before the change set. This database has only default hierarchies.
    private static void moveEachDefaultHierarchyBackToTheIdOfItsRealm(Statement statement) throws Exception {
        statement.execute("delete from databasechangelog_fuhito where id = '0.1.0-default-hierarchy-id'");
        statement.execute("""
                with hierarchies as (update fuhito_hierarchy set id = realm_id),
                external_ids as (update fuhito_external_id set resource_id = realm_id
                    where resource_kind = 'HIERARCHY'),
                entries as (update fuhito_change_log
                    set resource_id = realm_id, resource_path = 'fuhito/hierarchies/' || realm_id
                    where resource_type = 'FUHITO_HIERARCHY')
                update fuhito_org_unit_link set hierarchy_id = realm_id""");
        assertEquals(List.of("count 本務"),
                queryRows(statement, "select id, name from fuhito_hierarchy where realm_id = 'count'"));
        assertEquals(List.of("count"), queryRows(statement, "select distinct hierarchy_id from fuhito_org_unit_link"));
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

    // Keycloak runs the change set when it starts on a database whose rows of assignments have the version. The API
    // then takes the version that the rows had.
    @Test
    void theVersionOfAnAssignmentMovesFromItsRowsToARowOfItsOwn() throws Exception {
        Api api = apiOf(RESTARTED, "versions");
        String path = "/assignments/" + assignment;
        String details = """
                {"version": %d, "validFrom": "2025-04-01", "primary": true, "displayOrder": 4}""";

        assertEquals(7, api.readVersion(path));
        assertEquals(409, api.putJson(path + "/details", details.formatted(6)).statusCode());
        assertEquals(200, api.putJson(path + "/details", details.formatted(7)).statusCode());
        assertEquals(8, api.readVersion(path));
        try (Connection connection = KeycloakEnvironment.openConnection(DATABASE);
                Statement statement = connection.createStatement()) {
            assertEquals(List.of(assignment + " 8"),
                    queryRows(statement, "select id, version from fuhito_assignment_version"));
            assertEquals(List.of("0"), queryRows(statement, """
                    select count(*) from information_schema.columns
                    where table_name = 'fuhito_assignment' and column_name = 'version'"""));
        }
    }

    // Keycloak runs the change set when it starts on a database whose default hierarchies have the IDs of their
    // realms. Every row that names such a hierarchy follows it to its new ID.
    @Test
    void theDefaultHierarchyMovesFromTheIdOfItsRealmToAnIdOfItsOwn() throws Exception {
        Api api = apiOf(RESTARTED, "hierarchies");

        String id = Api.jsonBody(api.sendGet("/hierarchies")).get(0).get("id").asText();

        assertEquals(id, UUID.fromString(id).toString());
        assertEquals("本務", Api.jsonBody(api.sendGet("/hierarchies/" + id)).get("name").asText());
        assertEquals(parent, Api.jsonBody(api.sendGet("/org-units/" + child)).get("parentId").asText());
        assertEquals(id,
                Api.jsonBody(api.sendGet("/external-ids/lookup?resourceType=HIERARCHY&source=hr&externalId=H-1"))
                .get("resourceId").asText());
        assertEquals(List.of("fuhito/hierarchies/" + id),
                Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_HIERARCHY&resourceId=" + id))
                        .findValuesAsText("resourcePath").stream().distinct().toList());
        try (Connection connection = KeycloakEnvironment.openConnection(DATABASE);
                Statement statement = connection.createStatement()) {
            // Each realm still has its one default hierarchy, also the realm of Keycloak itself.
            assertEquals(List.of("true 0"), queryRows(statement, """
                    select count(*) = (select count(*) from realm), count(*) filter (where id = realm_id)
                    from fuhito_hierarchy"""));
            assertEquals(List.of("0"), queryRows(statement, """
                    select count(*) from fuhito_org_unit_link l
                    where not exists (select 1 from fuhito_hierarchy h where h.id = l.hierarchy_id)"""));
        }
    }
}
