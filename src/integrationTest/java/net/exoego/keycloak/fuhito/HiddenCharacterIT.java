package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.ImportIT.ok;
import static net.exoego.keycloak.fuhito.ImportIT.rows;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * An external ID finds only the same text. So two IDs that look the same would name two people.
 */
class HiddenCharacterIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    // One kana as one character, and as a kana with a mark.
    private static final String NFC = "ブ-1";
    private static final String NFD = "ブ-1";

    private static ObjectNode person(String externalId, String name) {
        ObjectNode person = JSON.createObjectNode().put("source", "hr").put("externalId", externalId)
                .put("primaryLanguage", "ja");
        person.putObject("names").putObject("ja").put("name", name);
        return person;
    }

    private static String document(ObjectNode person) {
        ObjectNode document = JSON.createObjectNode().put("effectiveDate", "2026-04-01");
        document.putArray("people").add(person);
        return document.toString();
    }

    private static String failure(JsonNode error) {
        return error.get("error").asText() + " " + error.get("params").get("field").asText() + " "
                + error.get("params").path("codePoint").asText();
    }

    private static String failure(HttpResponse<String> response) throws Exception {
        assertEquals(400, response.statusCode(), response.body());
        return failure(Api.json(response)).strip();
    }

    private static String rowFailure(HttpResponse<String> response) throws Exception {
        assertEquals(400, response.statusCode(), response.body());
        JsonNode errors = Api.json(response).get("errors");
        assertEquals(1, errors.size(), response.body());
        return failure(errors.get(0)).strip();
    }

    @Test
    void aFileInAnotherFormMakesNoSecondPerson() throws Exception {
        TestRealm realm = TestRealm.create("hidden-character-import");
        Api api = realm.api;
        ok(api.post("/imports", document(person(NFC, "山田"))));

        assertEquals("invalid.not_nfc externalId", rowFailure(api.post("/imports", document(person(NFD, "山田")))));
        assertEquals("invalid.hidden_character externalId U+200B",
                rowFailure(api.post("/imports", document(person("ブ​-1", "山田")))));
        assertEquals("invalid.not_nfc externalId", rowFailure(api.postBytes(
                "/imports/csv/people?effectiveDate=2026-04-01&source=hr", "text/csv; charset=UTF-8",
                ("externalId,primaryLanguage,name\r\n" + NFD + ",ja,山田\r\n").getBytes(StandardCharsets.UTF_8))));

        assertEquals("1", rows(realm, "fuhito_person"));
        assertEquals(1, ok(api.post("/imports", document(person(NFC, "山田")))).at("/counts/people/unchanged").asInt());
    }

    @Test
    void aRestWriteTakesNoHiddenCharacterInANameOrAKey() throws Exception {
        TestRealm realm = TestRealm.create("hidden-character-rest");
        Api api = realm.api;

        assertEquals("invalid.not_nfc externalId", failure(api.post("/people", person(NFD, "山田").toString())));
        assertEquals("invalid.hidden_character externalId U+200D",
                failure(api.post("/people", person("P‍1", "山田").toString())));
        assertEquals("invalid.hidden_character names.ja.name U+000A",
                failure(api.post("/people", person("P-1", "山田\n太郎").toString())));
        assertEquals("invalid.hidden_character names.ja.name U+202E", failure(api.post("/people",
                person("P-1", "山田" + Character.toString(0x202E) + "太郎").toString())));
        assertEquals("invalid.hidden_character name U+200B", failure(api.post("/attribute-definitions",
                "{\"target\": \"PERSON\", \"name\": \"no​te\", \"type\": \"STRING\"}")));
        assertEquals("0", rows(realm, "fuhito_person"));

        // A joiner, and an old form of a kanji that is not in NFC.
        for (String name : new String[] {"a‌b", "神田"}) {
            HttpResponse<String> created = api.post("/people", person("P-" + name.codePointAt(0), name).toString());
            assertEquals(201, created.statusCode(), created.body());
            assertEquals(name, Api.json(created).at("/names/ja/name").asText());
        }
    }
}
