package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreMissingValuesIT.assertBadValue;
import static org.junit.jupiter.api.Assertions.assertEquals;

class RestoreIdFormsIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    // The unit tests have a case for each field and each form. The pages of a list would end at the ID a__b.
    @Test
    void anIdInAnotherFormThanTheExtensionMakesFailsTheRestoreAndNothingIsWritten() throws Exception {
        TestRealm target = RestoreKeysIT.targetRealm("restore-id-forms");
        try {
            ObjectNode bad = RestoreKeysIT.baseDocument();
            ((ObjectNode) bad.at("/hierarchies/0")).put("id", "a__b");
            assertBadValue(target.api, bad, Map.of("list", "hierarchies", "id", "a__b", "field", "id"));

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
}
