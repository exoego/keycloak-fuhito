package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.KeycloakBuilder;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.RealmRepresentation;
import org.keycloak.representations.idm.RoleRepresentation;
import org.keycloak.representations.idm.UserRepresentation;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What a caller may do with each role of the extension.
 */
class PermissionsIT {

    private static final String REALM = "master";
    private static final String PASSWORD = "permissions-it-password";
    private static final String ANN = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Ann\"}}}";
    private static final String NO_ROWS = "{\"format\": \"fuhito.export.v1\"}";

    private static final List<Keycloak> CLIENTS = new ArrayList<>();
    private static Api structureReader;
    private static Api reader;
    private static String unit;

    @BeforeAll
    static void createAdministrators() throws Exception {
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        var master = admin.realm(REALM).toRepresentation();
        TestRealm.withTimeZone(master);
        TestRealm.allowEveryOrgUnit(master);
        admin.realm(REALM).update(master);
        Api all = new Api(REALM, admin.tokenManager().getAccessTokenString());
        var created = all.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Permissions\"}}, \"validFrom\": \"2020-04-01\"}");
        assertEquals(201, created.statusCode(), created.body());
        unit = Api.jsonBody(created).get("id").asText();

        structureReader = administratorApi(admin, REALM, "master-realm", "structure-reader", "fuhito-view-structure");
        reader = administratorApi(admin, REALM, "master-realm", "people-reader", "fuhito-view-people");
    }

    static Api administratorApi(Keycloak admin, String realm, String adminClient, String username,
            String... roles) {
        return new Api(realm, loginWithRoles(admin, realm, adminClient, username, roles).tokenManager()
                .getAccessTokenString());
    }

    /** Creates a user with roles of an admin client and logs it in, for calls to the admin API of Keycloak. */
    static Keycloak loginWithRoles(Keycloak admin, String realm, String adminClient, String username, String... roles) {
        var credential = new CredentialRepresentation();
        credential.setType(CredentialRepresentation.PASSWORD);
        credential.setValue(PASSWORD);
        credential.setTemporary(false);
        var user = new UserRepresentation();
        user.setUsername(username);
        user.setEmail(username + "@example.com");
        user.setEmailVerified(true);
        user.setFirstName("Permissions");
        user.setLastName(String.join(" ", roles));
        user.setEnabled(true);
        user.setCredentials(List.of(credential));
        String userId;
        try (Response response = admin.realm(realm).users().create(user)) {
            assertEquals(201, response.getStatus());
            userId = CreatedResponseUtil.getCreatedId(response);
        }
        String adminClientId = admin.realm(realm).clients().findByClientId(adminClient).get(0).getId();
        var granted = Arrays.stream(roles)
                .map(role -> admin.realm(realm).clients().get(adminClientId).roles().get(role).toRepresentation())
                .toList();
        admin.realm(realm).users().get(userId).roles().clientLevel(adminClientId).add(granted);

        Keycloak client = KeycloakBuilder.builder()
                .serverUrl(KEYCLOAK.getAuthServerUrl())
                .realm(realm)
                .clientId("admin-cli")
                .username(username)
                .password(PASSWORD)
                .build();
        // Closing the client logs out, and that makes its token invalid. So it stays open until the tests end.
        CLIENTS.add(client);
        return client;
    }

    @AfterAll
    static void logOut() {
        CLIENTS.forEach(Keycloak::close);
    }

    private static List<String> structureReads() {
        return List.of("", "/org-units", "/org-units?unitCategory=LEGAL_ENTITY", "/org-units/" + unit,
                "/org-units/" + unit + "/children", "/org-units/" + unit + "/subtree", "/org-units/" + unit + "/path",
                "/org-units/" + unit + "/history", "/hierarchies", "/ref-items?kind=UNIT_TYPE", "/org-units/count",
                "/org-units/" + unit + "/children/count", "/org-units/" + unit + "/subtree/count", "/hierarchies/count",
                "/ref-items/count?kind=UNIT_TYPE");
    }

    // A count needs the same permission as its list.
    private static List<String> peopleReads() {
        return List.of("/org-units/" + unit + "/members", "/org-units/" + unit + "/role-holders", "/unit-roles",
                "/people", "/change-log", "/change-orders", "/effective-changes", "/org-units/" + unit + "/members/count",
                "/org-units/" + unit + "/role-holders/count", "/unit-roles/count", "/people/count", "/change-log/count",
                "/change-orders/count", "/effective-changes/count", "/periods-of-service/count", "/assignments/count",
                "/qualifications/count", "/employments/count");
    }

    @Test
    void aCallerWhoMayViewTheStructureReadsTheStructureOnly() throws Exception {
        for (String path : structureReads()) {
            assertEquals(200, structureReader.sendGet(path).statusCode(), path);
        }
        for (String path : peopleReads()) {
            assertEquals(403, structureReader.sendGet(path).statusCode(), path);
        }
        // The IDs of other systems need the permission to read the resource that has them.
        String lookup = "/external-ids/lookup?source=hr&externalId=none&resourceType=";
        assertEquals(404, structureReader.sendGet(lookup + "HIERARCHY").statusCode());
        assertEquals(403, structureReader.sendGet(lookup + "REPORTING_LINE").statusCode());
        assertEquals(403, structureReader.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"x\"}}, \"validFrom\": \"2020-04-01\"}").statusCode());
    }

    @Test
    void aCallerWhoMayViewPeopleReadsEverythingAndWritesNothing() throws Exception {
        for (String path : structureReads()) {
            assertEquals(200, reader.sendGet(path).statusCode(), path);
        }
        for (String path : peopleReads()) {
            assertEquals(200, reader.sendGet(path).statusCode(), path);
        }
        assertEquals(403, reader.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"x\"}}, \"validFrom\": \"2020-04-01\"}").statusCode());
    }

    @Test
    void theRolesOfKeycloakForUsersGiveNoAccess() throws Exception {
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        for (String role : List.of("query-users", "view-users", "manage-users")) {
            Api caller = administratorApi(admin, REALM, "master-realm", "keycloak-" + role, role);
            assertEquals(403, caller.sendGet("/org-units").statusCode(), role);
            assertEquals(403, caller.sendGet("/people").statusCode(), role);
            assertEquals(403, caller.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"x\"}}, \"validFrom\": \"2020-04-01\"}")
                    .statusCode(), role);
        }
    }

    @Test
    void aRealmHasTheRolesAndItsAdministratorsHoldThem() throws Exception {
        TestRealm realm = TestRealm.newRealm("roles");
        try {
            Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
            String management = admin.realm(realm.name).clients().findByClientId("realm-management").get(0).getId();
            String masterClient = admin.realm(REALM).clients().findByClientId(realm.name + "-realm").get(0).getId();
            for (var roles : List.of(admin.realm(realm.name).clients().get(management).roles(),
                    admin.realm(REALM).clients().get(masterClient).roles())) {
                assertEquals(Set.of("fuhito-view-people"), namesOf(roles.get("fuhito-manage").getRoleComposites()));
                assertEquals(Set.of("fuhito-view-structure"),
                        namesOf(roles.get("fuhito-view-people").getRoleComposites()));
                assertEquals(Set.of("fuhito-manage"), namesOf(roles.get("fuhito-restore").getRoleComposites()));
                assertEquals(Set.of("fuhito-view-people"), namesOf(roles.get("fuhito-erase").getRoleComposites()));
            }
            Set<String> ofAdmins = Set.of("fuhito-manage", "fuhito-restore", "fuhito-erase");
            assertTrue(namesOf(admin.realm(realm.name).clients().get(management).roles().get("realm-admin")
                    .getRoleComposites()).containsAll(ofAdmins));
            // The admin role of master holds the roles of every realm, so the check reads one client only.
            assertTrue(namesOf(admin.realm(REALM).roles().get("admin").getClientRoleComposites(masterClient))
                    .containsAll(ofAdmins));

            // An administrator of the realm itself may do everything.
            Api realmAdmin = administratorApi(admin, realm.name, "realm-management", "realm-admin", "realm-admin");
            assertEquals(200, realmAdmin.sendGet("/people").statusCode());
            HttpResponse<String> created = realmAdmin.postJson("/org-units",
                    "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"x\"}}, \"validFrom\": \"2020-04-01\"}");
            assertEquals(201, created.statusCode(), created.body());
            String person = createPerson(realmAdmin, ANN);
            assertEquals(204, realmAdmin.deleteWithVersion("/people/" + person + "/data").statusCode());
            assertEquals(200, realmAdmin.postJson("/restore?replace=true", NO_ROWS).statusCode());
        } finally {
            realm.removeRealm();
        }
    }

    private static Set<String> namesOf(Set<RoleRepresentation> roles) {
        return roles.stream().map(RoleRepresentation::getName).collect(Collectors.toSet());
    }

    private static String createPerson(Api api, String body) throws Exception {
        HttpResponse<String> created = api.postJson("/people", body);
        assertEquals(201, created.statusCode(), created.body());
        return Api.jsonBody(created).get("id").asText();
    }

    // A restore can replace every row of the realm, and nothing brings erased data back. So the role for the other
    // writes gives neither, and the role for one of the two does not give the other.
    @Test
    void aRestoreAndAnEraseEachNeedARoleOfTheirOwn() throws Exception {
        TestRealm realm = TestRealm.newRealm("restore-erase-roles");
        try {
            Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
            Api writer = administratorApi(admin, realm.name, "realm-management", "writer", "fuhito-manage");
            Api restorer = administratorApi(admin, realm.name, "realm-management", "restorer", "fuhito-restore");
            Api eraser = administratorApi(admin, realm.name, "realm-management", "eraser", "fuhito-erase");
            String user = realm.createUser("taro");
            createPerson(writer, "{\"userId\": \"" + user + "\"}");
            String person = createPerson(writer, ANN);

            for (Api caller : List.of(writer, eraser)) {
                assertEquals(403, caller.postJson("/restore", NO_ROWS).statusCode());
                assertEquals(403, caller.postJson("/restore?replace=true", NO_ROWS).statusCode());
            }
            for (Api caller : List.of(writer, restorer)) {
                assertEquals(403, caller.deleteWithVersion("/people/" + person + "/data").statusCode());
                assertEquals(403, caller.sendDelete("/users/" + user + "/data").statusCode());
            }

            // The role to erase reads the person and its version, and gives no other write.
            assertEquals(200, eraser.sendGet("/people/" + person).statusCode());
            assertEquals(403, eraser.postJson("/people", ANN).statusCode());
            assertEquals(403, eraser.postWithVersion("/people/" + person + "/mask", "").statusCode());
            assertEquals(204, eraser.deleteWithVersion("/people/" + person + "/data").statusCode());
            assertEquals(204, eraser.sendDelete("/users/" + user + "/data").statusCode());
            assertEquals(0, Api.jsonBody(eraser.sendGet("/people")).size());

            // The role to restore gives the other writes too.
            createPerson(restorer, ANN);
            HttpResponse<String> restored = restorer.postJson("/restore?replace=true", NO_ROWS);
            assertEquals(200, restored.statusCode(), restored.body());
            assertEquals(0, Api.jsonBody(restorer.sendGet("/people")).size());
        } finally {
            realm.removeRealm();
        }
    }

    @Test
    void aRealmLimitsHowFarAheadACallerWhoMayViewTheStructureReadsIt() throws Exception {
        TestRealm realm = TestRealm.newRealm("structure-limit", Map.of("fuhito.structure.daysAhead", "30"));
        try {
            Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
            Api limited = administratorApi(admin, realm.name, "realm-management", "limited", "fuhito-view-structure");
            Api everything = administratorApi(admin, realm.name, "realm-management", "everything",
                    "fuhito-view-people");
            LocalDate lastDay = TestRealm.realmToday().plusDays(30);
            String before = createUnit(realm.api, "Before");
            String unit = createUnit(realm.api, "Now");
            String after = createUnit(realm.api, "After");
            succeedUnit(realm.api, lastDay, before, unit);
            succeedUnit(realm.api, lastDay.plusDays(1), unit, after);

            assertEquals(200, limited.sendGet("/org-units/" + unit + "?asOf=" + lastDay).statusCode());
            var tooFar = limited.sendGet("/org-units/" + unit + "?asOf=" + lastDay.plusDays(1));
            assertEquals(403, tooFar.statusCode());
            assertEquals("structure.too_far_ahead", Api.jsonBody(tooFar).get("error").asText());
            assertEquals(403, limited.sendGet("/org-units?asOf=" + lastDay.plusDays(1)).statusCode());
            assertEquals(403, limited.sendGet("/org-units/count?asOf=" + lastDay.plusDays(1)).statusCode());
            assertEquals(403, limited.sendGet("/org-units/" + unit + "/subtree/count?asOf=" + lastDay.plusDays(1))
                    .statusCode());
            assertEquals(403, limited.sendGet("/org-units/" + unit + "/history").statusCode());
            assertEquals(200, everything.sendGet("/org-units/" + after + "?asOf=" + lastDay.plusDays(1)).statusCode());
            assertEquals(200, everything.sendGet("/org-units/" + unit + "/history").statusCode());

            // A rename of a job title after the limit is a later change too.
            String title = realm.refItem("JOB_TITLE", "chief", "主任");
            assertEquals(200, realm.api.putWithVersion("/ref-items/" + title, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"主任補佐\"}}, "
                    + "\"validFrom\": \"" + lastDay.plusDays(1) + "\"}").statusCode());
            assertEquals(403, limited.sendGet("/ref-items/" + title + "?asOf=" + lastDay.plusDays(1)).statusCode());
            assertEquals(403, limited.sendGet("/ref-items?kind=JOB_TITLE&asOf=" + lastDay.plusDays(1)).statusCode());
            assertEquals(403, limited.sendGet("/ref-items/" + title + "/history").statusCode());
            assertFalse(Api.jsonBody(limited.sendGet("/ref-items/" + title)).has("validTo"));
            assertFalse(Api.jsonBody(limited.sendGet("/ref-items?kind=JOB_TITLE")).get(0).has("validTo"));
            assertEquals(lastDay.plusDays(1).toString(),
                    Api.jsonBody(everything.sendGet("/ref-items/" + title)).get("validTo").asText());
            assertEquals(200, everything.sendGet("/ref-items/" + title + "/history").statusCode());

            JsonNode seen = Api.jsonBody(limited.sendGet("/org-units/" + unit + "/succession"));
            assertEquals(List.of(before), seen.get("predecessors").findValuesAsText("orgUnitId"));
            assertEquals(0, seen.get("successors").size());
            JsonNode all = Api.jsonBody(everything.sendGet("/org-units/" + unit + "/succession"));
            assertEquals(List.of(after), all.get("successors").findValuesAsText("orgUnitId"));

            // The end of the unit is a later change.
            var limitedRead = limited.sendGet("/org-units/" + unit + "?asOf=" + lastDay);
            assertFalse(Api.jsonBody(limitedRead).has("validTo"), limitedRead.body());
            var fullRead = everything.sendGet("/org-units/" + unit + "?asOf=" + lastDay);
            assertEquals(lastDay.plusDays(1).toString(), Api.jsonBody(fullRead).get("validTo").asText());
            assertFalse(Api.jsonBody(limited.sendGet("/org-units/" + unit + "/path?asOf=" + lastDay)).get(0)
                    .has("validTo"));

            // A unit that starts after the limit is unknown to the limited caller, also by an ID of another system.
            HttpResponse<String> later = realm.api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Later\"}}, \"validFrom\": \""
                    + lastDay.plusDays(5) + "\", \"externalId\": \"L-1\", \"source\": \"hr\"}");
            assertEquals(201, later.statusCode(), later.body());
            String lookup = "/external-ids/lookup?resourceType=ORG_UNIT&source=hr&externalId=L-1";
            assertEquals(404, limited.sendGet(lookup).statusCode());
            assertEquals(200, everything.sendGet(lookup).statusCode());

            var representation = admin.realm(realm.name).toRepresentation();
            representation.getAttributes().put("fuhito.structure.daysAhead", "soon");
            admin.realm(realm.name).update(representation);
            var invalid = limited.sendGet("/org-units/" + unit);
            assertEquals(409, invalid.statusCode());
            assertEquals("structure.days_ahead_invalid", Api.jsonBody(invalid).get("error").asText());
            assertEquals(200, everything.sendGet("/org-units/" + unit).statusCode());
        } finally {
            realm.removeRealm();
        }
    }

    @Test
    void aLinkToAnOrganizationAsksForThePermissionToManageIt() throws Exception {
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        var representation = new RealmRepresentation();
        representation.setRealm("organization-permission-" + UUID.randomUUID());
        representation.setEnabled(true);
        representation.setOrganizationsEnabled(true);
        TestRealm.withTimeZone(representation);
        TestRealm.createRealm(admin, representation);
        String realm = representation.getRealm();
        try {
            Api all = new Api(realm, admin.tokenManager().getAccessTokenString());
            String organization = OrganizationLinkIT.createOrganization(admin, realm, "permission-org");
            String unit = createUnit(all, "Linked");
            Api userAdmin = administratorApi(admin, realm, "realm-management", "user-admin", "fuhito-manage");
            String link = "/org-units/" + unit + "/organization";
            String body = "{\"organizationId\": \"" + organization + "\"}";

            assertEquals(403, userAdmin.putWithVersion(link, body).statusCode());
            assertEquals(200, all.putWithVersion(link, body).statusCode());
            assertEquals(403, userAdmin.deleteWithVersion(link).statusCode());
            // The other writes need the role of the extension only.
            assertEquals(201, userAdmin.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Other\"}}, \"validFrom\": \"2020-04-01\"}")
                    .statusCode());
            assertEquals(200, all.deleteWithVersion(link).statusCode());
        } finally {
            admin.realm(realm).remove();
        }
    }

    @Test
    void clearingTheNameInKeycloakAsksForThePermissionToManageTheUser() throws Exception {
        TestRealm realm = TestRealm.newRealm("clear-name");
        try {
            Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
            String user = realm.createUser("taro", "Taro", "Yamada");
            Api writer = administratorApi(admin, realm.name, "realm-management", "writer", "fuhito-manage");
            Api userAdmin = administratorApi(admin, realm.name, "realm-management", "user-admin", "fuhito-manage",
                    "manage-users");

            assertEquals(403, writer.postJson("/users/" + user + "/mask?clearKeycloakName=true", "").statusCode());
            assertEquals("Taro", admin.realm(realm.name).users().get(user).toRepresentation().getFirstName());
            HttpResponse<String> masked = writer.postJson("/users/" + user + "/mask", "");
            assertEquals(200, masked.statusCode(), masked.body());
            String person = Api.jsonBody(masked).get("personId").asText();
            assertEquals(403, writer.postWithVersion("/people/" + person + "/mask?clearKeycloakName=true", "").statusCode());

            HttpResponse<String> cleared = userAdmin.postWithVersion("/people/" + person + "/mask?clearKeycloakName=true", "");
            assertEquals(200, cleared.statusCode(), cleared.body());
            assertTrue(Api.jsonBody(cleared).get("keycloakNameCleared").asBoolean());
        } finally {
            realm.removeRealm();
        }
    }

    private static String createUnit(Api api, String name) throws Exception {
        var created = api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name + "\"}}, \"validFrom\": \"2020-04-01\"}");
        assertEquals(201, created.statusCode(), created.body());
        return Api.jsonBody(created).get("id").asText();
    }

    private static void succeedUnit(Api api, LocalDate date, String id, String successorId) throws Exception {
        var done = api.postWithVersion("/reorganizations", "{\"effectiveDate\": \"" + date + "\", \"steps\": [{\"op\": "
                + "\"succeed\", \"id\": \"" + id + "\", \"successorIds\": [\"" + successorId + "\"]}]}");
        assertEquals(200, done.statusCode(), done.body());
    }
}
