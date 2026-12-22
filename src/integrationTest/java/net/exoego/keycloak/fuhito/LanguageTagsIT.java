package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.DuplicateLanguagesIT.assertFails;
import static net.exoego.keycloak.fuhito.DuplicateLanguagesIT.rowCounts;
import static net.exoego.keycloak.fuhito.ImportIT.okBody;
import static org.junit.jupiter.api.Assertions.assertEquals;

class LanguageTagsIT {

    private static TestRealm realm;
    private static Api api;

    @BeforeAll
    static void createRealm() {
        realm = TestRealm.newRealm("language-tags");
        api = realm.api;
    }

    private static JsonNode createdBody(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    static List<String> keysOf(JsonNode object) {
        List<String> keys = new ArrayList<>();
        object.fieldNames().forEachRemaining(keys::add);
        return keys;
    }

    private static String idOf(Api to, String resourceType, String externalId) throws Exception {
        return okBody(to.sendGet("/external-ids/lookup?resourceType=" + resourceType + "&source=import&externalId="
                + externalId)).get("resourceId").asText();
    }

    @Test
    void aWriteTakesATagOnlyInTheFormThatJavaGivesBack() throws Exception {
        JsonNode unit = createdBody(api.postJson("/org-units", """
                {"primaryLanguage": "ja", "validFrom": "2026-04-01", "names": {"ja": {"name": "総務部"},
                  "en": {"name": "General Affairs"}, "en-US": {"name": "General Affairs (US)"},
                  "he": {"name": "מנהלה"}}}
                """));
        assertEquals("ja", unit.get("primaryLanguage").asText());
        assertEquals(List.of("en", "en-US", "he", "ja"), keysOf(unit.get("names")));
        JsonNode read = okBody(api.sendGet("/org-units/" + unit.get("id").asText() + "?asOf=2026-04-01"));
        assertEquals("ja", read.get("primaryLanguage").asText());
        assertEquals(unit.get("names"), read.get("names"));
        JsonNode person = createdBody(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"鈴木\"}, \"en-US\": {\"name\": \"Suzuki\"}}}"));
        assertEquals(List.of("en-US", "ja"), keysOf(person.get("names")));

        // A tag in another form fails, and nothing is written.
        assertFails(realm, "invalid.language_tag", Map.of("field", "primaryLanguage", "value", "JA"),
                () -> api.postJson("/org-units", "{\"primaryLanguage\": \"JA\", \"names\": {\"ja\": "
                        + "{\"name\": \"人事部\"}}, \"validFrom\": \"2026-04-01\"}"));
        for (String tag : List.of("en-us", "iw", "zh-hant")) {
            assertFails(realm, "invalid.language_tag", Map.of("field", "names", "value", tag),
                    () -> api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                            + "{\"name\": \"人事部\"}, \"" + tag + "\": {\"name\": \"HR\"}}, "
                            + "\"validFrom\": \"2026-04-01\"}"));
        }
        assertFails(realm, "invalid.language_tag", Map.of("field", "names", "value", "en-us"), () -> api.putWithVersion(
                "/people/" + person.get("id").asText(), "{\"primaryLanguage\": \"en-US\", \"names\": "
                        + "{\"en-us\": {\"name\": \"Suzuki\"}}}"));
        // primaryLanguage is a key of names.
        assertFails(realm, "invalid.primary_language", Map.of("value", "ja"), () -> api.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"en\": {\"name\": \"HR\"}}, "
                        + "\"validFrom\": \"2026-04-01\"}"));
    }

    @Test
    void aReaderGetsTheNameOfItsLanguageElseOfItsLanguageAlone() throws Exception {
        String id = createdBody(api.postJson("/org-units", """
                {"primaryLanguage": "ja", "validFrom": "2026-04-01", "names": {"ja": {"name": "経理部"},
                  "en": {"name": "Accounting"}, "en-US": {"name": "Accounting (US)"},
                  "he": {"name": "הנהלת חשבונות"}}}
                """)).get("id").asText();
        Map<String, String> names = new LinkedHashMap<>();
        for (String language : List.of("ja", "EN-US", "en-GB", "he", "iw", "IW-il", "fr")) {
            names.put(language, nameIn(language, id));
        }
        // A reader reads its tag as Java does, so iw reads the names of he.
        assertEquals(List.of("経理部", "Accounting (US)", "Accounting", "הנהלת חשבונות", "הנהלת חשבונות",
                "הנהלת חשבונות", "経理部"), List.copyOf(names.values()), names.toString());

        // The tag with the highest q wins, and the first one on a tie. * names no language, and a tag with q=0 is not
        // acceptable.
        Map<String, String> weighted = new LinkedHashMap<>();
        weighted.put("fr;q=0.5, iw;q=0.9, en;q=0.8", "הנהלת חשבונות");
        weighted.put("*, en-GB;q=0.9, he;q=0.8", "Accounting");
        weighted.put("en-GB;q=0.8, EN-us", "Accounting (US)");
        weighted.put("en;q=0.5, he;Q=0.5", "Accounting");
        weighted.put("*", "経理部");
        weighted.put("ja;q=0, en", "Accounting");
        weighted.put("en;q=0, he;q=0.000", "経理部");
        for (Map.Entry<String, String> header : weighted.entrySet()) {
            assertEquals(header.getValue(), nameIn(header.getKey(), id), header.getKey());
        }
    }

    private static String nameIn(String acceptLanguage, String id) throws Exception {
        return okBody(api.withAcceptLanguage(acceptLanguage).sendGet("/org-units/" + id + "?asOf=2026-04-01"))
                .get("name")
                .asText();
    }

    @Test
    void anImportRowWithATagInAnotherFormFailsAndAGoodOneMergesByLanguage() throws Exception {
        okBody(api.postJson("/imports", """
                {"effectiveDate": "2026-04-01", "orgUnits": [{"externalId": "R", "primaryLanguage": "ja",
                  "names": {"ja": {"name": "放射線科"}, "en": {"name": "Radiology"}}}]}
                """));
        String id = idOf(api, "ORG_UNIT", "R");

        assertImportFails("orgUnits invalid.language_tag JA", """
                {"effectiveDate": "2027-04-01", "orgUnits": [{"externalId": "R", "names": {"JA": {"name": "放射線部"}}}]}
                """);
        assertImportFails("orgUnits invalid.language_tag EN", """
                {"effectiveDate": "2027-04-01", "orgUnits": [{"externalId": "R", "names": {"EN": null}}]}
                """);
        okBody(api.postJson("/imports", """
                {"effectiveDate": "2027-04-01",
                 "orgUnits": [{"externalId": "R", "names": {"ja": {"shortName": "放射線"}}}]}
                """));
        JsonNode changed = okBody(api.sendGet("/org-units/" + id + "?asOf=2027-04-01"));
        assertEquals("ja", changed.get("primaryLanguage").asText());
        assertEquals(List.of("en", "ja"), keysOf(changed.get("names")));
        assertEquals("放射線科", changed.get("names").get("ja").get("name").asText());
        assertEquals("放射線", changed.get("names").get("ja").get("shortName").asText());

        // A key with null removes the stored names of the language.
        okBody(api.postJson("/imports", """
                {"effectiveDate": "2027-04-01", "orgUnits": [{"externalId": "R", "names": {"en": null}}]}
                """));
        assertEquals(List.of("ja"), keysOf(okBody(api.sendGet("/org-units/" + id + "?asOf=2027-04-01")).get("names")));
        assertEquals(List.of("en", "ja"),
                keysOf(okBody(api.sendGet("/org-units/" + id + "?asOf=2026-04-01")).get("names")));
    }

    private static void assertImportFails(String error, String document) throws Exception {
        List<String> before = rowCounts(realm);
        HttpResponse<String> response = api.postJson("/imports", document);
        assertEquals(400, response.statusCode(), response.body());
        JsonNode failed = Api.jsonBody(response).get("errors").get(0);
        assertEquals(error, failed.get("list").asText() + " " + failed.get("error").asText() + " "
                + failed.get("params").path("value").asText(), response.body());
        assertEquals(before, rowCounts(realm));
    }
}
