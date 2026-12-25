package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreIds.uuidOf;
import static net.exoego.keycloak.fuhito.RestoreRulesIT.assertEachBreaks;
import static net.exoego.keycloak.fuhito.RestoreRulesIT.breakingRule;
import static net.exoego.keycloak.fuhito.RestoreRulesIT.changeAt;
import static org.junit.jupiter.api.Assertions.assertEquals;

class RestoreValueFormsIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static String namesBody(String names) {
        return "{\"names\": " + names + "}";
    }

    // The unit tests have a case for each form of a value. This one shows that the clock of the server gives the
    // time of the restore, and what the endpoint answers.
    @Test
    void aTimeInTheFutureFailsTheRestoreAndNothingIsWritten() throws Exception {
        String later = Instant.now().plus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS).toString();
        assertEachBreaks("restore-future-times", List.of(breakingRule("change-orders", "o-1", "createdAt", null,
                changeAt("/changeOrders/0", "{\"createdAt\": \"" + later + "\"}"))));
    }

    // Each tag is in the form that Java gives back, and a restore keeps it.
    @Test
    void aLanguageTagComesBackAsTheDocumentHasIt() throws Exception {
        TestRealm target = RestoreKeysIT.targetRealm("restore-tag-forms");
        try {
            ObjectNode document = RestoreKeysIT.baseDocument();
            RestoreKeysIT.changeAt(document, "/refKinds/0", "{\"primaryLanguage\": \"ja\", \"names\": "
                    + "{\"ja\": {\"name\": \"拠点\"}}}");
            RestoreKeysIT.changeAt(document, "/people/0/versions/0", "{\"primaryLanguage\": \"he\", \"names\": "
                    + "{\"he\": {\"name\": \"ימאדה\"}, \"ja\": {\"name\": \"山田\"}}}");
            RestoreKeysIT.changeAt(document, "/orgUnits/0/versions/0",
                    namesBody("{\"ja\": {\"name\": \"本社\"}, \"en-US\": {\"name\": \"Head office\"}}"));
            HttpResponse<String> restored = target.api.postJson("/restore", JSON.writeValueAsString(document));
            assertEquals(200, restored.statusCode(), restored.body());

            ObjectNode export = RealmExportIT.exportRealm(target.api);
            assertEquals("ja", export.at("/refKinds/0/primaryLanguage").asText());
            assertEquals("拠点", export.at("/refKinds/0/names/ja/name").asText());
            assertEquals("he", export.at("/people/0/versions/0/primaryLanguage").asText());
            assertEquals(List.of("he", "ja"), keysOf(export.at("/people/0/versions/0/names")));
            JsonNode head = null;
            for (JsonNode unit : export.get("orgUnits")) {
                if (unit.get("id").asText().equals(uuidOf("u-1"))) {
                    head = unit;
                }
            }
            assertEquals(List.of("en-US", "ja"), keysOf(head.at("/versions/0/names")));
        } finally {
            target.removeRealm();
        }
    }

    private static List<String> keysOf(JsonNode object) {
        List<String> keys = new ArrayList<>();
        object.fieldNames().forEachRemaining(keys::add);
        return keys;
    }

    @Test
    void aTimeInTheFormOfAnExportComesBackAsItWas() throws Exception {
        TestRealm target = RestoreKeysIT.targetRealm("restore-time-forms");
        try {
            ObjectNode document = RestoreKeysIT.baseDocument();
            RestoreKeysIT.changeAt(document, "/changeOrders/0", "{\"createdAt\": \"2024-03-01T00:00:00.120Z\", "
                    + "\"announcedAt\": \"2024-03-01T00:00:00.123456Z\"}");
            RestoreKeysIT.changeAt(document, "/people/0", "{\"maskedAt\": \"2024-03-01T00:00:00.000100Z\"}");
            HttpResponse<String> restored = target.api.postJson("/restore", JSON.writeValueAsString(document));
            assertEquals(200, restored.statusCode(), restored.body());

            ObjectNode export = RealmExportIT.exportRealm(target.api);
            assertEquals(List.of("2024-03-01T00:00:00.120Z", "2024-03-01T00:00:00.123456Z",
                    "2024-03-01T00:00:00.000100Z", "2024-03-01T00:00:00Z"), List.of(
                    export.at("/changeOrders/0/createdAt").asText(), export.at("/changeOrders/0/announcedAt").asText(),
                    export.at("/people/0/maskedAt").asText(), export.at("/erasures/0/erasedAt").asText()));
        } finally {
            target.removeRealm();
        }
    }
}
