package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.resource.UsersResource;
import org.keycloak.representations.idm.UserRepresentation;
import org.keycloak.representations.userprofile.config.UPConfig;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Keycloak often still has the user of a person that was erased. No write must make a person for that user again.
class ErasedUsersIT {

    private static final String NAMES = "\"primaryLanguage\": \"ja\", "
            + "\"names\": {\"ja\": {\"name\": \"山田 太郎\"}}";

    // A user with a department, as an identity provider would set it over SCIM.
    private static String createStaffUser(TestRealm realm, String username) {
        UsersResource users = KEYCLOAK.getKeycloakAdminClient().realm(realm.name).users();
        // Without this, the user profile of Keycloak drops attributes that it does not know.
        UPConfig profile = users.userProfile().getConfiguration();
        profile.setUnmanagedAttributePolicy(UPConfig.UnmanagedAttributePolicy.ADMIN_EDIT);
        users.userProfile().update(profile);
        var user = new UserRepresentation();
        user.setUsername(username);
        user.setEnabled(true);
        user.singleAttribute("department", "ward");
        try (Response response = users.create(user)) {
            assertEquals(201, response.getStatus());
            return CreatedResponseUtil.getCreatedId(response);
        }
    }

    private static JsonNode runSync(Api api, String query) throws Exception {
        HttpResponse<String> response = api.postJson("/attribute-sync/run" + query, "");
        assertEquals(200, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static JsonNode errorParamsOf(int status, String code, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        assertEquals(code, Api.jsonBody(response).get("error").asText(), response.body());
        return Api.jsonBody(response).get("params");
    }

    private static String countHashes(TestRealm realm) throws Exception {
        return KeycloakEnvironment.runSql(
                "select count(*) from fuhito_removed_id where realm_id = '" + realm.realmId() + "'");
    }

    @Test
    void noWriteMakesAPersonForAUserWhosePersonWasErased() throws Exception {
        TestRealm realm = TestRealm.withEmployer("erased-users", Map.of("fuhito.sync.enabled", "true"));
        Api api = realm.api;
        HttpResponse<String> ward = api.postJson("/org-units", "{\"code\": \"ward\", \"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"病棟\"}}, \"validFrom\": \"2020-04-01\"}");
        assertEquals(201, ward.statusCode(), ward.body());
        String unit = Api.jsonBody(ward).get("id").asText();
        realm.refItem("QUALIFICATION", "license", "免許");
        String leaver = createStaffUser(realm, "leaver");
        String stays = createStaffUser(realm, "stays");
        assertEquals(2, runSync(api, "").get("periodsOfServiceStarted").asInt());
        String assignment = Api.jsonBody(api.sendGet("/users/" + stays + "/assignments")).get(0).get("assignmentId")
                .asText();
        HttpResponse<String> visitor = api.postJson("/people", "{" + NAMES + "}");
        assertEquals(201, visitor.statusCode(), visitor.body());

        // A mask keeps the person of the user, so it remembers no user.
        assertEquals(200, api.postJson("/users/" + realm.createUser("former") + "/mask", "").statusCode());
        assertEquals("0", countHashes(realm));
        assertEquals(204, api.sendDelete("/users/" + leaver + "/data").statusCode());
        assertEquals("1", countHashes(realm));

        // The user still has its department. The sync reports the user and goes on, as a dry run and for real.
        for (String query : List.of("?dryRun=true", "")) {
            JsonNode report = runSync(api, query);
            assertEquals(List.of(leaver), report.get("failed").findValuesAsText("userId"), report.toString());
            assertEquals(List.of("person.user_erased"), report.get("failed").findValuesAsText("error"));
            assertEquals(0, report.get("periodsOfServiceStarted").asInt());
            assertEquals(2, report.get("users").asInt());
        }
        assertEquals("DONE", Api.jsonBody(api.sendGet("/attribute-sync/last-run")).get("state").asText());

        // Every write that would make a person for the user, or link one to it, gets the same answer.
        String user = "\"userId\": \"" + leaver + "\"";
        ObjectNode linked = (ObjectNode) Api.jsonBody(visitor);
        linked.put("userId", leaver);
        List<HttpResponse<String>> refused = List.of(
                api.postJson("/people", "{" + user + "}"),
                api.putJson("/people/" + linked.get("id").asText(), linked.toString()),
                api.postJson("/periods-of-service", "{" + user + ", \"validFrom\": \"2030-04-01\"}"),
                api.postJson("/staff",
                        "{" + user + ", \"orgUnitId\": \"" + unit + "\", \"validFrom\": \"2030-04-01\"}"),
                api.postJson("/qualifications", "{" + user + ", \"kind\": \"license\", \"validFrom\": \"2030-04-01\"}"),
                api.postJson("/reporting-lines", "{\"assignmentId\": \"" + assignment + "\", \"managerUserId\": \""
                        + leaver + "\", \"validFrom\": \"2030-04-01\"}"),
                api.postJson("/users/" + leaver + "/mask", ""));
        for (HttpResponse<String> response : refused) {
            assertEquals(leaver, errorParamsOf(409, "person.user_erased", response).get("userId").asText());
        }
        HttpResponse<String> file = api.postJson("/imports", "{\"effectiveDate\": \"2030-04-01\", \"source\": \"hr\", "
                + "\"people\": [{\"externalId\": \"P-9\", \"username\": \"leaver\"}], "
                + "\"periodsOfService\": [{\"externalId\": \"E-9\", \"username\": \"leaver\"}]}");
        assertEquals(400, file.statusCode(), file.body());
        assertEquals(List.of("person.user_erased", "person.user_erased"),
                Api.jsonBody(file).get("errors").findValuesAsText("error"), file.body());
        assertEquals(0, Api.jsonBody(api.sendGet("/people?userId=" + leaver)).size());

        // The person comes back, so the user is allowed again. The log tells who did it and when, and not the user.
        JsonNode both = errorParamsOf(400, "invalid.not_together",
                api.sendDelete("/removed-ids?source=hr&userId=" + leaver));
        assertEquals("userId source", both.get("field").asText() + " " + both.get("otherField").asText());
        assertEquals(204, api.sendDelete("/removed-ids?userId=" + leaver).statusCode());
        assertEquals(leaver,
                errorParamsOf(404, "person.user_not_erased", api.sendDelete("/removed-ids?userId=" + leaver))
                .get("userId").asText());
        assertEquals("0", countHashes(realm));
        JsonNode log = Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_REMOVED_ID"));
        assertEquals(List.of("DELETE"), log.findValuesAsText("operation"));
        assertTrue(log.get(0).has("actorUserId"), log.toString());
        assertFalse(log.toString().contains(leaver));

        JsonNode back = runSync(api, "");
        assertEquals(0, back.get("failed").size(), back.toString());
        assertEquals(1, back.get("periodsOfServiceStarted").asInt());
        assertEquals(1, Api.jsonBody(api.sendGet("/people?userId=" + leaver)).size());
    }

    @Test
    void aRestoreThatErasesAPersonAgainRemembersItsUser() throws Exception {
        TestRealm realm = TestRealm.newRealm("erased-users-restore");
        Api api = realm.api;
        String user = realm.createUser("leaver");
        HttpResponse<String> person = api.postJson("/people", "{\"userId\": \"" + user + "\", " + NAMES + "}");
        assertEquals(201, person.statusCode(), person.body());
        ObjectNode before = RealmExportIT.exportRealm(api);
        assertEquals(204, api.sendDelete("/users/" + user + "/data").statusCode());
        ObjectNode after = RealmExportIT.exportRealm(api);
        String hash = KeycloakEnvironment.runSql("select hash from fuhito_removed_id where realm_id = '"
                + realm.realmId()
                + "'");
        assertEquals(64, hash.length());
        assertFalse(after.toString().contains(hash));
        assertEquals(204, api.sendDelete("/removed-ids?userId=" + user).statusCode());

        // The export from before the erase has the person. The restore erases it again and remembers the user.
        before.set("erasures", after.get("erasures"));
        HttpResponse<String> restored = api.postJson("/restore?replace=true", before.toString());

        assertEquals(200, restored.statusCode(), restored.body());
        assertEquals(hash, KeycloakEnvironment.runSql("select hash from fuhito_removed_id where realm_id = '"
                + realm.realmId() + "'"));
        errorParamsOf(409, "person.user_erased", api.postJson("/people", "{\"userId\": \"" + user + "\"}"));
    }
}
