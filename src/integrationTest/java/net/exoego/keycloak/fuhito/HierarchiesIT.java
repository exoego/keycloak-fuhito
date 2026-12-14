package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HierarchiesIT {

    private static TestRealm realm;
    private static TestRealm otherRealm;
    private static Api api;

    @BeforeAll
    static void createRealms() {
        realm = TestRealm.newRealm("hierarchies");
        otherRealm = TestRealm.newRealm("hierarchies");
        api = realm.api;
    }

    private static JsonNode createdBody(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static String errorOf(int status, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        return Api.jsonBody(response).get("error").asText();
    }

    @Test
    void aNewRealmHasItsDefaultHierarchyFromItsStart() throws Exception {
        TestRealm fresh = TestRealm.newRealm("hierarchies-fresh");
        String realmId = fresh.realmId();

        // No call of the extension came yet.
        String id;
        try (Connection connection = KeycloakEnvironment.openConnection();
                PreparedStatement stored = connection.prepareStatement(
                        "select id from fuhito_hierarchy where realm_id = ? and code = 'default'")) {
            stored.setString(1, realmId);
            try (ResultSet rows = stored.executeQuery()) {
                assertTrue(rows.next());
                id = rows.getString(1);
            }
        }
        assertEquals(id, UUID.fromString(id).toString());
        assertNotEquals(realmId, id);
        assertEquals(id, Api.jsonBody(fresh.api.sendGet("/hierarchies")).get(0).get("id").asText());
        assertEquals(1, fresh.api.readCount("/hierarchies/count"));
    }

    // Keycloak lets an administrator choose the ID of a realm. The default hierarchy once had that ID. Then "count"
    // was the path of the count, and "a__b" ended the pages of the export, as a cursor joins its parts with "__".
    @ParameterizedTest
    @ValueSource(strings = {"count", "a__b"})
    void theDefaultHierarchyDoesNotHaveTheIdOfItsRealm(String realmId) throws Exception {
        TestRealm chosen = TestRealm.withId("hierarchies-chosen-id", realmId);
        assertEquals(realmId, chosen.realmId());
        createdBody(chosen.api.postJson("/hierarchies", "{\"code\": \"matrix\", \"name\": \"x\"}"));

        String id = Api.jsonBody(chosen.api.sendGet("/hierarchies")).get(0).get("id").asText();

        assertNotEquals(realmId, id);
        assertEquals("default", Api.jsonBody(chosen.api.sendGet("/hierarchies/" + id)).get("code").asText());
        assertEquals(2, chosen.api.readCount("/hierarchies/count"));
        assertEquals(Set.of("default", "matrix"),
                Set.copyOf(ListsIT.followPages(chosen.api, "/export/hierarchies?max=1", "code")));
    }

    @Test
    void createsReadsRenamesAndDeletesAHierarchy() throws Exception {
        JsonNode matrix = createdBody(api.postJson("/hierarchies", "{\"code\": \"matrix\", \"name\": \"マトリクス\"}"));
        String id = matrix.get("id").asText();

        assertEquals("matrix", matrix.get("code").asText());
        assertEquals(matrix, Api.jsonBody(api.sendGet("/hierarchies/" + id)));
        assertEquals(List.of("default", "matrix"), Api.jsonBody(api.sendGet("/hierarchies")).findValuesAsText("code"));
        assertEquals(List.of("matrix"),
                Api.jsonBody(api.sendGet("/hierarchies?first=1&max=1")).findValuesAsText("code"));
        assertEquals(2, api.readCount("/hierarchies/count"));

        JsonNode renamed = Api.jsonBody(api.putWithVersion("/hierarchies/" + id, "{\"name\": \"プロジェクト\"}"));
        assertEquals("プロジェクト", renamed.get("name").asText());
        assertEquals("matrix", renamed.get("code").asText());

        assertEquals(204, api.deleteWithVersion("/hierarchies/" + id).statusCode());
        assertEquals("hierarchy.not_found", errorOf(404, api.sendGet("/hierarchies/" + id)));
        assertEquals(List.of("CREATE", "UPDATE", "DELETE"),
                Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_HIERARCHY&resourceId=" + id)).findValuesAsText("operation"));
    }

    @Test
    void rejectsBadRequests() throws Exception {
        createdBody(api.postJson("/hierarchies", "{\"code\": \"taken\", \"name\": \"x\"}"));

        assertEquals("hierarchy.code_taken", errorOf(409, api.postJson("/hierarchies", "{\"code\": \"taken\", \"name\": \"y\"}")));
        assertEquals("hierarchy.code_taken", errorOf(409, api.postJson("/hierarchies", "{\"code\": \"default\", \"name\": \"y\"}")));
        assertEquals(400, api.postJson("/hierarchies", "{\"code\": \"no name\"}").statusCode());
        assertEquals(400, api.postJson("/hierarchies", "{\"name\": \"no code\"}").statusCode());
        assertEquals(400, api.postJson("/hierarchies", "").statusCode());
        assertEquals(404, api.putWithVersion("/hierarchies/nope", "{\"name\": \"x\"}").statusCode());
        assertEquals(404, api.deleteWithVersion("/hierarchies/nope").statusCode());
    }

    @Test
    void theDefaultHierarchyCannotBeDeletedAndOneRealmDoesNotSeeAnother() throws Exception {
        String defaultId = Api.jsonBody(api.sendGet("/hierarchies")).get(0).get("id").asText();
        String mine = createdBody(api.postJson("/hierarchies", "{\"code\": \"mine\", \"name\": \"x\"}")).get("id")
                .asText();

        assertEquals("hierarchy.default", errorOf(409, api.deleteWithVersion("/hierarchies/" + defaultId)));
        assertEquals(200, api.putWithVersion("/hierarchies/" + defaultId, "{\"name\": \"本務\"}").statusCode());
        assertEquals(404, otherRealm.api.sendGet("/hierarchies/" + mine).statusCode());
        assertEquals(404, otherRealm.api.putWithVersion("/hierarchies/" + mine, "{\"name\": \"x\"}").statusCode());
        assertEquals(404, otherRealm.api.deleteWithVersion("/hierarchies/" + mine).statusCode());
        assertFalse(Api.jsonBody(otherRealm.api.sendGet("/hierarchies")).findValuesAsText("code").contains("mine"));
        // The same code is free in another realm.
        createdBody(otherRealm.api.postJson("/hierarchies", "{\"code\": \"mine\", \"name\": \"x\"}"));
    }
}
