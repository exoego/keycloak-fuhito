package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.ImportIT.countRows;
import static net.exoego.keycloak.fuhito.ImportIT.okBody;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * An external ID finds only the same text. So two IDs that look the same would name two people.
 */
class HiddenCharacterIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    // One kana as one character, and as a kana with a mark.
    private static final String NFC = "ブ-1";
    private static final String NFD = "ブ-1";

    private static ObjectNode personRow(String externalId, String name) {
        ObjectNode person = JSON.createObjectNode().put("source", "hr").put("externalId", externalId)
                .put("primaryLanguage", "ja");
        person.putObject("names").putObject("ja").put("name", name);
        return person;
    }

    private static String documentOf(ObjectNode person) {
        ObjectNode document = JSON.createObjectNode().put("effectiveDate", "2026-04-01");
        document.putArray("people").add(person);
        return document.toString();
    }

    private static String describeError(JsonNode error) {
        return error.get("error").asText() + " " + error.get("params").get("field").asText() + " "
                + error.get("params").path("codePoint").asText();
    }

    private static String failureOf(HttpResponse<String> response) throws Exception {
        assertEquals(400, response.statusCode(), response.body());
        return describeError(Api.jsonBody(response)).strip();
    }

    private static String rowFailure(HttpResponse<String> response) throws Exception {
        assertEquals(400, response.statusCode(), response.body());
        JsonNode errors = Api.jsonBody(response).get("errors");
        assertEquals(1, errors.size(), response.body());
        return describeError(errors.get(0)).strip();
    }

    @Test
    void aFileInAnotherFormMakesNoSecondPerson() throws Exception {
        TestRealm realm = TestRealm.newRealm("hidden-character-import");
        Api api = realm.api;
        okBody(api.postJson("/imports", documentOf(personRow(NFC, "山田"))));

        assertEquals("invalid.not_nfc externalId",
                rowFailure(api.postJson("/imports", documentOf(personRow(NFD, "山田")))));
        assertEquals("invalid.hidden_character externalId U+200B",
                rowFailure(api.postJson("/imports", documentOf(personRow("ブ​-1", "山田")))));
        assertEquals("invalid.not_nfc externalId", rowFailure(api.postBytes(
                "/imports/csv/people?effectiveDate=2026-04-01&source=hr", "text/csv; charset=UTF-8",
                ("externalId,primaryLanguage,name\r\n" + NFD + ",ja,山田\r\n").getBytes(StandardCharsets.UTF_8))));

        assertEquals("1", countRows(realm, "fuhito_person"));
        assertEquals(1, okBody(api.postJson("/imports", documentOf(personRow(NFC, "山田"))))
                .at("/counts/people/unchanged").asInt());
    }

    @Test
    void aRestWriteTakesNoHiddenCharacterInANameOrAKey() throws Exception {
        TestRealm realm = TestRealm.newRealm("hidden-character-rest");
        Api api = realm.api;

        assertEquals("invalid.not_nfc externalId", failureOf(api.postJson("/people", personRow(NFD, "山田").toString())));
        assertEquals("invalid.hidden_character externalId U+200D",
                failureOf(api.postJson("/people", personRow("P‍1", "山田").toString())));
        assertEquals("invalid.hidden_character names.ja.name U+000A",
                failureOf(api.postJson("/people", personRow("P-1", "山田\n太郎").toString())));
        assertEquals("invalid.hidden_character names.ja.name U+202E", failureOf(api.postJson("/people",
                personRow("P-1", "山田" + Character.toString(0x202E) + "太郎").toString())));
        assertEquals("invalid.hidden_character name U+200B", failureOf(api.postJson("/attribute-definitions",
                "{\"target\": \"PERSON\", \"name\": \"no​te\", \"type\": \"STRING\"}")));
        assertEquals("0", countRows(realm, "fuhito_person"));

        // A joiner, and an old form of a kanji that is not in NFC.
        for (String name : new String[] {"a‌b", "神田"}) {
            HttpResponse<String> created = api.postJson("/people",
                    personRow("P-" + name.codePointAt(0), name).toString());
            assertEquals(201, created.statusCode(), created.body());
            assertEquals(name, Api.jsonBody(created).at("/names/ja/name").asText());
        }
    }
}
