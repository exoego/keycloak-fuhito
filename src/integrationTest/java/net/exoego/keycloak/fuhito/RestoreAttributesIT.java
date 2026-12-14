package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreRulesIT.assertEachBreaks;
import static net.exoego.keycloak.fuhito.RestoreRulesIT.breakingRule;
import static net.exoego.keycloak.fuhito.RestoreRulesIT.changeAt;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RestoreAttributesIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    // The unit tests have a case for each rule of the attributes. This one shows what the endpoint answers. The
    // document defines the attribute note of a person, of the type STRING.
    @Test
    void attributesThatBreakARuleOfAWriteFailTheRestoreAndNothingIsWritten() throws Exception {
        assertEachBreaks("restore-attribute-rules", List.of(
                breakingRule("people", "p-1", "attributes.note", "attribute.bad_value",
                        changeAt("/people/0", "{\"attributes\": {\"note\": 1}}"))));
    }

    private static void assertOk(HttpResponse<String> response) {
        assertTrue(response.statusCode() < 300, response.statusCode() + " " + response.body());
    }

    @Test
    void anExportOfARealmThatMeetsItsDefinitionsRestoresAsItWas() throws Exception {
        TestRealm source = TestRealm.newRealm("restore-attributes-export");
        Api api = source.api;
        source.refItem("GRADE", "g1", "一級");
        assertOk(api.postJson("/attribute-definitions", "{\"target\": \"ORG_UNIT\", \"name\": \"beds\", "
                + "\"type\": \"NUMBER\", \"required\": true}"));
        assertOk(api.postJson("/attribute-definitions",
                "{\"target\": \"PERSON\", \"name\": \"grade\", \"type\": \"REF_ITEM\", "
                + "\"refKind\": \"GRADE\"}"));
        assertOk(api.postJson("/attribute-definitions",
                "{\"target\": \"PERSON\", \"name\": \"tags\", \"type\": \"STRING\", "
                + "\"multiple\": true, \"required\": true}"));
        String unit = Api.jsonBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"病棟\"}}, \"validFrom\": \"2020-04-01\", \"attributes\": {\"beds\": 10}}"))
                .get("id").asText();
        assertOk(api.putWithVersion("/org-units/" + unit, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"病棟\"}}, \"validFrom\": \"2024-04-01\", \"attributes\": {\"beds\": 12.5}}"));
        assertOk(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田\"}}, "
                + "\"attributes\": {\"grade\": \"g1\", \"tags\": [\"a\", \"b\"]}}"));
        ObjectNode before = RealmExportIT.exportRealm(api);
        assertEquals(2, before.at("/orgUnits/0/versions").size(), before.toString());

        TestRealm target = TestRealm.newRealm("restore-attributes-target");
        source.removeRealm();
        try {
            assertOk(target.api.postJson("/restore", JSON.writeValueAsString(before)));
            assertEquals(before, RealmExportIT.exportRealm(target.api));
        } finally {
            target.removeRealm();
        }
    }
}
