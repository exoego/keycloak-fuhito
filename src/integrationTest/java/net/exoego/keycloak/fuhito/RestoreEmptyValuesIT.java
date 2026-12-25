package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreIds.uuidOf;
import static net.exoego.keycloak.fuhito.RealmExportIT.withNames;
import static net.exoego.keycloak.fuhito.RealmExportIT.withNamesOfOnePeriod;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RestoreEmptyValuesIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static void assertOk(HttpResponse<String> response) {
        assertTrue(response.statusCode() < 300, response.statusCode() + " " + response.body());
    }

    private static String writtenId(HttpResponse<String> response) throws Exception {
        assertOk(response);
        return Api.jsonBody(response).get("id").asText();
    }

    @Test
    void anEmptyValueInAnyRowFailsTheRestoreAndNothingIsWritten() throws Exception {
        TestRealm target = TestRealm.newRealm("restore-blank");
        ObjectNode emptyText = withPerson();
        withNamesOfOnePeriod(((ArrayNode) emptyText.get("people")).addObject().put("id", uuidOf("p-2")))
                .putObject("attributes").put("note", "");
        ObjectNode spaces = withPerson();
        spaces.putArray("hierarchies").addObject().put("id", uuidOf("h-1")).put("code", "project").put("name", " ");
        ObjectNode emptyList = withPerson();
        ObjectNode unit = emptyList.putArray("orgUnits").addObject().put("id", uuidOf("u-1"));
        withNames(unit.putArray("versions").addObject().put("id", uuidOf("v-1")).put("validFrom", "2020-04-01"))
                .putObject("attributes").putArray("sites");
        unit.putArray("parents");
        unit.putArray("successors");

        assertBlank(target.api, emptyText, "people", uuidOf("p-2"), "attributes.note");
        assertBlank(target.api, spaces, "hierarchies", uuidOf("h-1"), "name");
        assertBlank(target.api, emptyList, "org-unit-versions", uuidOf("v-1"), "attributes.sites");

        // Not even the good person of each document was written.
        assertEquals(0, Api.jsonBody(target.api.sendGet("/export/people")).size());
        assertEquals(0, Api.jsonBody(target.api.sendGet("/export/org-units")).size());
        assertFalse(Api.jsonBody(target.api.sendGet("/export/hierarchies")).findValuesAsText("code")
                .contains("project"));
    }

    private static ObjectNode withPerson() {
        ObjectNode document = JSON.createObjectNode().put("format", "fuhito.export.v1");
        withNamesOfOnePeriod(document.putArray("people").addObject().put("id", uuidOf("p-1"))).putObject("attributes");
        return document;
    }

    private static void assertBlank(Api api, ObjectNode document, String list, String id, String field)
            throws Exception {
        HttpResponse<String> response = api.postJson("/restore", JSON.writeValueAsString(document));
        assertEquals(400, response.statusCode(), response.body());
        JsonNode error = Api.jsonBody(response);
        assertEquals("invalid.blank", error.get("error").asText(), response.body());
        assertEquals(JSON.valueToTree(Map.of("list", list, "id", id, "field", field)), error.get("params"));
    }

    @Test
    void anExportOfCheckedDataRestoresUnchanged() throws Exception {
        TestRealm realm = TestRealm.withEmployer("restore-checked");
        Api api = realm.api;
        assertOk(api.postJson("/attribute-definitions",
                "{\"target\": \"ORG_UNIT\", \"name\": \"wards\", \"type\": \"STRING\", "
                + "\"multiple\": true}"));
        assertOk(api.postJson("/attribute-definitions",
                "{\"target\": \"PERSON\", \"name\": \"note\", \"type\": \"STRING\"}"));
        String hospital = writtenId(api.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": "
                + "\"病院\", \"shortName\": \"病\"}}, \"attributes\": {\"wards\": [\"東\", \"西\"]}, "
                + "\"validFrom\": \"2020-04-01\"}"));
        String person = writtenId(api.postJson("/people", "{\"userId\": \"" + realm.createUser("nurse") + "\", "
                + "\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\", \"phoneticName\": "
                + "\"やまだ はなこ\"}}, \"attributes\": {\"note\": \"夜勤なし\"}}"));
        assertOk(api.postJson("/staff", "{\"personId\": \"" + person + "\", \"orgUnitId\": \"" + hospital
                + "\", \"validFrom\": \"2020-04-01\"}"));
        ObjectNode before = RealmExportIT.exportRealm(api);
        // An empty list of the rows of a row is not an empty value.
        assertTrue(before.get("orgUnits").findValues("parents").stream().anyMatch(JsonNode::isEmpty),
                before.toString());
        assertTrue(before.get("orgUnits").findValues("successors").stream().allMatch(JsonNode::isEmpty));

        assertOk(api.postJson("/restore?replace=true", JSON.writeValueAsString(before)));

        assertEquals(before, RealmExportIT.exportRealm(api));
    }
}
