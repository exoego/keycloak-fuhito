package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RestoreIdFormsIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    // The reader of a body checks each ID as in a write, and the unit tests have each form. The pages of a list would
    // end at the ID a__b.
    @Test
    void anIdInAnotherFormThanTheExtensionMakesFailsTheRestoreAndNothingIsWritten() throws Exception {
        TestRealm target = RestoreKeysIT.targetRealm("restore-id-forms");
        try {
            ObjectNode bad = RestoreKeysIT.baseDocument();
            ((ObjectNode) bad.at("/hierarchies/0")).put("id", "a__b");
            assertBadId(target.api, bad, "hierarchies[0].id", "a__b");
            ObjectNode upper = RestoreKeysIT.baseDocument();
            ObjectNode link = (ObjectNode) upper.at("/orgUnits/1/parents/0");
            String parent = link.get("parentId").asText().toUpperCase(Locale.ROOT);
            link.put("parentId", parent);
            assertBadId(target.api, upper, "orgUnits[1].parents[0].parentId", parent);

            // The restore wrote nothing, so the document restores. The ID of another system keeps any form.
            ObjectNode document = RestoreKeysIT.baseDocument();
            ((ObjectNode) document.at("/externalIds/0")).put("externalId", "a__b");
            HttpResponse<String> restored = target.api.postJson("/restore", JSON.writeValueAsString(document));
            assertEquals(200, restored.statusCode(), restored.body());
            assertEquals(List.of("a__b"),
                    Api.jsonBody(target.api.sendGet("/export/external-ids")).findValuesAsText("externalId"));
        } finally {
            target.removeRealm();
        }
    }

    private static void assertBadId(Api api, ObjectNode document, String field, String value) throws Exception {
        HttpResponse<String> response = api.postJson("/restore", JSON.writeValueAsString(document));
        assertEquals(400, response.statusCode(), response.body());
        JsonNode error = Api.jsonBody(response);
        assertEquals("invalid.id", error.get("error").asText(), response.body());
        assertEquals(JSON.valueToTree(Map.of("field", field, "value", value)), error.get("params"), response.body());
    }
}
