package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;

// The Keycloak of the tests takes a body of 40 MiB. A body that is not JSON gets 400 when the server reads it.
class BodySizeIT {

    private static final int MAX = 10 * 1024 * 1024;
    private static final String JSON = "application/json";
    private static final String CSV = "text/csv; charset=UTF-8";
    private static final String CSV_IMPORT = "/imports/csv/people?effectiveDate=2026-04-01";

    private static byte[] notJson(int size) {
        return "x".repeat(size).getBytes(StandardCharsets.UTF_8);
    }

    private static void assertTooLarge(HttpResponse<String> response) throws Exception {
        assertEquals(413, response.statusCode(), response.body());
        JsonNode error = Api.jsonBody(response);
        assertEquals("request.too_large", error.get("error").asText());
        assertEquals(Integer.toString(MAX), error.get("params").get("max").asText());
    }

    @Test
    void aBodyOfMoreThan10MebibytesIsRefusedBeforeItIsRead() throws Exception {
        Api api = TestRealm.newRealm("body-size").api;

        for (String path : List.of("/imports", "/reorganizations", "/periods-of-service/transfers", "/people",
                CSV_IMPORT)) {
            assertTooLarge(api.postBytes(path, path.equals(CSV_IMPORT) ? CSV : JSON, notJson(MAX + 1)));
            assertEquals(400, api.postBytes(path, path.equals(CSV_IMPORT) ? CSV : JSON, notJson(MAX)).statusCode(),
                    path);
        }
    }

    @Test
    void aBodyWithNoLengthIsRefusedWhereItPassesTheLimit() throws Exception {
        Api api = TestRealm.newRealm("body-size-chunked").api;
        String row = "{\"externalId\": \"p\", \"names\": {\"en\": {\"name\": \"" + "x".repeat(1000)
                + "\"}}}";
        String rows = "{\"effectiveDate\": \"2026-04-01\", \"people\": [" + (row + ",").repeat(MAX / row.length() + 1)
                + row + "]}";

        // The limit is inside a row, and before the first token.
        assertTooLarge(api.postChunked("/imports", JSON, rows.getBytes(StandardCharsets.UTF_8)));
        assertTooLarge(api.postChunked("/imports", JSON, (" ".repeat(MAX) + "{}").getBytes(StandardCharsets.UTF_8)));
        assertTooLarge(api.postChunked(CSV_IMPORT, CSV, notJson(MAX + 1)));
        assertEquals(400, api.postChunked(CSV_IMPORT, CSV, notJson(MAX)).statusCode());
        assertEquals(201, api.postChunked("/change-orders", JSON,
                "{\"number\": \"1\", \"title\": \"t\", \"effectiveDate\": \"2026-04-01\"}"
                        .getBytes(StandardCharsets.UTF_8)).statusCode());
    }

    @Test
    void aRestoreTakesWhatKeycloakTakes() throws Exception {
        Api api = TestRealm.newRealm("body-size-restore").api;
        byte[] restore = ("{\"format\": \"fuhito.export.v1\"" + " ".repeat(MAX) + "}").getBytes(StandardCharsets.UTF_8);

        assertEquals(200, api.postBytes("/restore", JSON, restore).statusCode());
        assertEquals(200, api.postChunked("/restore?replace=true", JSON, restore).statusCode());
    }

    @Test
    void aCallerWithoutTheRoleGets403ForABodyOfAnySize() throws Exception {
        TestRealm realm = TestRealm.newRealm("body-size-role");
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        Api reader = PermissionsIT.administratorApi(admin, realm.name, "realm-management", "reader",
                "fuhito-view-people");

        assertEquals(403, reader.postBytes("/imports", JSON, notJson(MAX + 1)).statusCode());
    }
}
