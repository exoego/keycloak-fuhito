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

class RestoreMissingValuesIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void aMissingRowOrValueFailsTheRestoreAndNothingIsWritten() throws Exception {
        TestRealm target = TestRealm.newRealm("restore-missing");
        ObjectNode noAttributes = withPerson();
        withNamesOfOnePeriod(((ArrayNode) noAttributes.get("people")).addObject().put("id", uuidOf("p-2")));
        ObjectNode noTitle = withPerson();
        noTitle.putArray("changeOrders").addObject().put("id", uuidOf("o-1")).put("effectiveDate", "2026-04-01")
                .put("createdAt", "2026-03-01T00:00:00Z");
        ObjectNode nullRow = withPerson();
        ((ArrayNode) nullRow.get("people")).addNull();
        ObjectNode nullVersion = withPerson();
        ObjectNode unit = nullVersion.putArray("orgUnits").addObject().put("id", uuidOf("u-1"));
        unit.putArray("versions").addNull();
        unit.putArray("parents");
        unit.putArray("successors");

        assertBadValue(target.api, noAttributes, Map.of("list", "people", "id", uuidOf("p-2"), "field", "attributes"));
        assertBadValue(target.api, noTitle, Map.of("list", "change-orders", "id", uuidOf("o-1"), "field", "title"));
        assertBadValue(target.api, nullRow, Map.of("list", "people"));
        assertBadValue(target.api, nullVersion, Map.of("list", "org-unit-versions"));
        // An export gives each list of the rows of a unit, also when it is empty.
        assertBadValue(target.api, withUnit("successors"), Map.of("list", "org-units", "id", uuidOf("u-1"), "field",
                "parents"));
        assertBadValue(target.api, withUnit("parents"), Map.of("list", "org-units", "id", uuidOf("u-1"), "field",
                "successors"));

        // Not even the good person of each document was written.
        assertEquals(0, Api.jsonBody(target.api.sendGet("/export/people")).size());
        assertEquals(0, Api.jsonBody(target.api.sendGet("/export/change-orders")).size());
        assertEquals(0, Api.jsonBody(target.api.sendGet("/export/org-units")).size());
    }

    static ObjectNode withPerson() {
        ObjectNode document = JSON.createObjectNode().put("format", "fuhito.export.v1");
        withNamesOfOnePeriod(document.putArray("people").addObject().put("id", uuidOf("p-1"))).putObject("attributes");
        return document;
    }

    private static ObjectNode withUnit(String list) {
        ObjectNode document = withPerson();
        ObjectNode unit = document.putArray("orgUnits").addObject().put("id", uuidOf("u-1"));
        withNames(unit.putArray("versions").addObject().put("id", uuidOf("v-1")).put("validFrom", "2020-04-01"))
                .putObject("attributes");
        unit.putArray(list);
        return document;
    }

    static void assertBadValue(Api api, ObjectNode document, Map<String, String> params) throws Exception {
        HttpResponse<String> response = api.postJson("/restore", JSON.writeValueAsString(document));
        assertEquals(400, response.statusCode(), response.body());
        JsonNode error = Api.jsonBody(response);
        assertEquals("restore.bad_value", error.get("error").asText(), response.body());
        assertEquals(JSON.valueToTree(params), error.get("params"));
    }
}
