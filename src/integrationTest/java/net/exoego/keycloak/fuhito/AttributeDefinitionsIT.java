package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AttributeDefinitionsIT {

    private static JsonNode createdBody(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static String errorOf(int status, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        return Api.jsonBody(response).get("error").asText();
    }

    @Test
    void writesAreCheckedAgainstTheDefinitions() throws Exception {
        TestRealm realm = TestRealm.newRealm("attributes");
        Api api = realm.api;
        JsonNode beds = createdBody(api.postJson("/attribute-definitions",
                "{\"target\": \"ORG_UNIT\", \"name\": \"beds\", "
                + "\"type\": \"NUMBER\", \"required\": true}"));
        assertEquals(List.of("beds"), Api.jsonBody(api.sendGet("/attribute-definitions?target=ORG_UNIT")).findValuesAsText("name"));
        assertEquals(beds, Api.jsonBody(api.sendGet("/attribute-definitions/" + beds.get("id").asText())));
        assertEquals(List.of("fuhito/attribute-definitions/" + beds.get("id").asText()), Api.jsonBody(api.sendGet(
                "/change-log?resourceType=FUHITO_ATTRIBUTE_DEFINITION")).findValuesAsText("resourcePath"));

        assertEquals("attribute.required", errorOf(400, api.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2026-04-01\"}")));
        assertEquals("attribute.bad_value", errorOf(400, api.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2026-04-01\", \"attributes\": {\"beds\": \"many\"}}")));
        JsonNode ward = createdBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2026-04-01\", "
                + "\"externalId\": \"W\", \"source\": \"import\", \"attributes\": {\"beds\": 30}}"));
        assertEquals(30, ward.get("attributes").get("beds").asInt());

        // A CSV column sets the defined attribute.
        HttpResponse<String> csv = api.postBytes("/imports/csv/org-units?effectiveDate=2026-05-01",
                "text/csv; charset=UTF-8", "externalId,name,attributes.beds\nW,1病棟,40\n"
                        .getBytes(StandardCharsets.UTF_8));
        assertEquals(200, csv.statusCode(), csv.body());
        assertEquals(40, Api.jsonBody(api.sendGet("/org-units/" + ward.get("id").asText() + "?asOf=2026-05-01"))
                .get("attributes").get("beds").asInt());
        // The same file again matches what is stored.
        HttpResponse<String> again = api.postBytes("/imports/csv/org-units?effectiveDate=2026-05-01",
                "text/csv; charset=UTF-8", "externalId,name,attributes.beds\nW,1病棟,40\n"
                        .getBytes(StandardCharsets.UTF_8));
        assertEquals(1, Api.jsonBody(again).get("counts").get("orgUnits").get("unchanged").asInt(), again.body());

        assertEquals(200, api.putWithVersion("/attribute-definitions/" + beds.get("id").asText(),
                "{\"type\": \"NUMBER\", \"required\": false}").statusCode());
        assertEquals(201, api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"2病棟\"}}, \"validFrom\": \"2026-04-01\"}").statusCode());
        // Both versions of the ward have a value.
        HttpResponse<String> inUse = api.deleteWithVersion("/attribute-definitions/" + beds.get("id").asText());
        assertEquals("attribute.in_use", errorOf(409, inUse));
        assertEquals("2", Api.jsonBody(inUse).get("params").get("count").asText());
        assertEquals(204, api.deleteWithVersion("/attribute-definitions/" + beds.get("id").asText()
                + "?clearValues=true").statusCode());
    }

    // The values of attributes are free JSON, so the reader of the body keeps their types and the definitions check them.
    @Test
    void aValueOfAnotherJsonTypeFailsItsDefinition() throws Exception {
        TestRealm realm = TestRealm.newRealm("attributes-type");
        Api api = realm.api;
        realm.defineAttribute("ORG_UNIT", "beds", "NUMBER");
        realm.defineAttribute("ORG_UNIT", "night", "BOOLEAN");
        realm.defineAttribute("ORG_UNIT", "note", "STRING");
        String unit = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, "
                + "\"validFrom\": \"2026-04-01\", \"attributes\": %s}";
        String row = "{\"externalId\": \"%s\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"%1$s\"}}, "
                + "\"attributes\": %s}";

        assertEquals("attribute.bad_value",
                errorOf(400, api.postJson("/org-units", unit.formatted("{\"beds\": \"3\"}"))));
        assertEquals("attribute.bad_value", errorOf(400, api.postJson("/org-units",
                unit.formatted("{\"night\": \"true\"}"))));
        assertEquals("attribute.bad_value", errorOf(400, api.postJson("/org-units", unit.formatted("{\"note\": 3}"))));
        HttpResponse<String> imported = api.postJson("/imports", "{\"effectiveDate\": \"2026-04-01\", \"orgUnits\": ["
                + row.formatted("W1", "{\"beds\": \"3\"}") + ", " + row.formatted("W2", "{\"night\": \"true\"}") + ", "
                + row.formatted("W3", "{\"note\": 3}") + "]}");
        assertEquals(400, imported.statusCode(), imported.body());
        assertEquals(List.of("attribute.bad_value", "attribute.bad_value", "attribute.bad_value"),
                Api.jsonBody(imported).get("errors").findValuesAsText("error"));
        assertEquals(0, Api.jsonBody(api.sendGet("/org-units?asOf=2026-04-01")).size());

        JsonNode ward = createdBody(api.postJson("/org-units", unit.formatted("{\"beds\": 3, \"night\": true, \"note\": \"3\"}")));
        JsonNode attributes = ward.get("attributes");
        assertEquals(List.of("3", "true", "\"3\""), List.of(attributes.get("beds").toString(),
                attributes.get("night").toString(), attributes.get("note").toString()));
    }

    @Test
    void attributesMayHave64KbAsJson() throws Exception {
        TestRealm realm = TestRealm.newRealm("attributes-size");
        realm.defineAttribute("PERSON", "note", "STRING");
        HttpResponse<String> large = realm.api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\"}}, \"attributes\": "
                + "{\"note\": \"" + "a".repeat(65_536) + "\"}}");

        assertEquals("attribute.too_large", errorOf(400, large));
        assertEquals(201, realm.api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\"}}, \"attributes\": {\"note\": \""
                + "a".repeat(65_000) + "\"}}").statusCode());
    }

    @Test
    void aWriteWithANameThatHasNoDefinitionFails() throws Exception {
        TestRealm realm = TestRealm.newRealm("attributes-unknown");
        Api api = realm.api;
        createdBody(api.postJson("/attribute-definitions",
                "{\"target\": \"PERSON\", \"name\": \"住所\", \"type\": \"STRING\"}"));

        assertEquals("attribute.unknown", errorOf(400, api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\"}}, "
                + "\"attributes\": {\"電話\": \"03\"}}")));
        assertEquals(201, api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\"}}, \"attributes\": {\"住所\": \"東京都\"}}")
                .statusCode());
    }

    @Test
    void aListAttributeChecksEachElement() throws Exception {
        TestRealm realm = TestRealm.newRealm("attributes-list");
        Api api = realm.api;
        realm.refItem("OCCUPATION", "nurse", "看護師");
        realm.refItem("OCCUPATION", "clerk", "事務");
        JsonNode occupations = createdBody(api.postJson("/attribute-definitions", "{\"target\": \"PERSON\", "
                + "\"name\": \"occupations\", \"type\": \"REF_ITEM\", \"refKind\": \"OCCUPATION\", \"multiple\": true, "
                + "\"required\": true}"));
        assertTrue(occupations.get("multiple").asBoolean());

        assertEquals("attribute.required", errorOf(400, api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\"}}, "
                + "\"attributes\": {\"occupations\": null}}")));
        assertEquals("invalid.blank", errorOf(400, api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\"}}, "
                + "\"attributes\": {\"occupations\": []}}")));
        assertEquals("attribute.bad_value", errorOf(400, api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\"}}, "
                + "\"attributes\": {\"occupations\": \"nurse\"}}")));
        assertEquals("attribute.bad_value", errorOf(400, api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\"}}, "
                + "\"attributes\": {\"occupations\": [\"nurse\", \"driver\"]}}")));
        JsonNode person = createdBody(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\"}}, "
                + "\"attributes\": {\"occupations\": [\"nurse\", \"clerk\"]}}"));
        assertEquals(List.of("nurse", "clerk"), List.of(person.get("attributes").get("occupations").get(0).asText(),
                person.get("attributes").get("occupations").get(1).asText()));

        assertEquals("invalid.value_fixed", errorOf(400, api.putWithVersion("/attribute-definitions/"
                + occupations.get("id").asText(), "{\"type\": \"REF_ITEM\", \"refKind\": \"OCCUPATION\", "
                + "\"multiple\": false}")));
        assertEquals(200, api.putWithVersion("/attribute-definitions/" + occupations.get("id").asText(), "{\"type\": "
                + "\"REF_ITEM\", \"refKind\": \"OCCUPATION\"}").statusCode());
        assertEquals(201, api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 太郎\"}}, "
                + "\"attributes\": {\"occupations\": [\"nurse\"]}}").statusCode());
    }

    @Test
    void anAttributeRejectsAnEmptyText() throws Exception {
        TestRealm realm = TestRealm.newRealm("attributes-empty-item");
        Api api = realm.api;
        createdBody(api.postJson("/attribute-definitions", "{\"target\": \"ORG_UNIT\", \"name\": \"shifts\", "
                + "\"type\": \"STRING\", \"multiple\": true}"));
        realm.defineAttribute("ORG_UNIT", "note", "STRING");
        String unit = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, "
                + "\"validFrom\": \"2026-04-01\", \"attributes\": %s}";

        HttpResponse<String> item = api.postJson("/org-units", unit.formatted("{\"shifts\": [\"night\", \"\"]}"));
        assertEquals("invalid.blank", errorOf(400, item));
        assertEquals("attributes.shifts", Api.jsonBody(item).get("params").get("field").asText());
        HttpResponse<String> imported = api.postJson("/imports", """
                {"effectiveDate": "2026-04-01", "orgUnits": [
                  {"externalId": "W", "primaryLanguage": "ja", "names": {"ja": {"name": "1病棟"}},
                   "attributes": {"shifts": ["night", ""]}}
                ]}
                """);
        assertEquals(400, imported.statusCode(), imported.body());
        assertEquals(List.of("invalid.blank"), Api.jsonBody(imported).get("errors").findValuesAsText("error"));
        for (String note : List.of("\"\"", "\" \"")) {
            HttpResponse<String> single = api.postJson("/org-units", unit.formatted("{\"note\": " + note + "}"));
            assertEquals("invalid.blank", errorOf(400, single));
            assertEquals("attributes.note", Api.jsonBody(single).get("params").get("field").asText());
        }

        JsonNode ward = createdBody(api.postJson("/org-units",
                unit.formatted("{\"shifts\": [\"night\"], \"note\": \"x\"}")));
        String path = "/org-units/" + ward.get("id").asText();
        assertEquals("invalid.blank", errorOf(400, api.putWithVersion(path, unit.formatted("{\"note\": \"\"}"))));
        assertEquals("x", Api.jsonBody(api.sendGet(path)).get("attributes").get("note").asText());
        assertEquals(200, api.putWithVersion(path, unit.formatted("{\"shifts\": [\"night\"]}")).statusCode());
        assertFalse(Api.jsonBody(api.sendGet(path)).path("attributes").has("note"));
    }

    @Test
    void anAttributeRejectsAnEmptyList() throws Exception {
        TestRealm realm = TestRealm.newRealm("attributes-empty-list");
        Api api = realm.api;
        realm.textList("ORG_UNIT", "shifts");
        realm.defineAttribute("ORG_UNIT", "note", "STRING");
        String unit = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, "
                + "\"validFrom\": \"2026-04-01\", \"attributes\": %s}";

        for (String name : List.of("shifts", "note")) {
            HttpResponse<String> empty = api.postJson("/org-units", unit.formatted("{\"" + name + "\": []}"));
            assertEquals("invalid.blank", errorOf(400, empty), name);
            assertEquals("attributes." + name, Api.jsonBody(empty).get("params").get("field").asText());
        }

        JsonNode ward = createdBody(api.postJson("/org-units", unit.formatted("{\"shifts\": [\"night\"]}")));
        String path = "/org-units/" + ward.get("id").asText();
        HttpResponse<String> change = api.putWithVersion(path, unit.formatted("{\"shifts\": []}"));
        assertEquals("invalid.blank", errorOf(400, change));
        assertEquals("attributes.shifts", Api.jsonBody(change).get("params").get("field").asText());
        assertEquals("night", Api.jsonBody(api.sendGet(path)).get("attributes").get("shifts").get(0).asText());
        assertEquals(200, api.putWithVersion(path, unit.formatted("{}")).statusCode());
        assertFalse(Api.jsonBody(api.sendGet(path)).path("attributes").has("shifts"));
    }

    @Test
    void aRealmAddsAKindAndAnAttributePointsToIt() throws Exception {
        TestRealm realm = TestRealm.newRealm("ref-kinds");
        Api api = realm.api;
        JsonNode kind = createdBody(api.postJson("/ref-kinds", "{\"code\": \"work-location\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"勤務地\"}}}"));
        assertEquals(false, kind.get("fixed").asBoolean());
        assertEquals("work-location", Api.jsonBody(api.sendGet("/ref-kinds")).findValuesAsText("code").getLast());
        assertEquals("ref_kind.code_taken", errorOf(409, api.postJson("/ref-kinds",
                "{\"code\": \"GRADE\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"等級\"}}}")));

        createdBody(api.postJson("/ref-items", "{\"kind\": \"work-location\", \"code\": \"tokyo\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"東京\"}}}"));
        HttpResponse<String> csv = api.postBytes("/imports/csv/ref-items?effectiveDate=2026-04-01",
                "text/csv; charset=UTF-8", "externalId,kind,code,primaryLanguage,name\nOSAKA,work-location,osaka,ja,大阪\n".getBytes(StandardCharsets.UTF_8));
        assertEquals(200, csv.statusCode(), csv.body());
        assertEquals(List.of("osaka", "tokyo"), Api.jsonBody(api.sendGet("/ref-items?kind=work-location"))
                .findValuesAsText("code"));
        assertEquals("invalid.kind", errorOf(400, api.sendGet("/ref-items?kind=cost-center")));

        createdBody(api.postJson("/attribute-definitions", "{\"target\": \"PERSON\", \"name\": \"workLocation\", "
                + "\"type\": \"REF_ITEM\", \"refKind\": \"work-location\"}"));
        assertEquals("attribute.bad_value", errorOf(400, api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\"}}, "
                + "\"attributes\": {\"workLocation\": \"nagoya\"}}")));
        assertEquals(201, api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\"}}, \"attributes\": {\"workLocation\": "
                + "\"tokyo\"}}").statusCode());

        assertEquals("ref_kind.in_use", errorOf(409, api.deleteWithVersion("/ref-kinds/work-location")));
    }

    @Test
    void aKindHasANameInEachLanguage() throws Exception {
        TestRealm realm = TestRealm.newRealm("ref-kind-names");
        Api api = realm.api;
        JsonNode kind = createdBody(api.postJson("/ref-kinds", "{\"code\": \"site\", \"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"拠点\"}, \"en-US\": {\"name\": \"Site\"}}}"));
        assertEquals("拠点", kind.get("name").asText());
        assertEquals("ja", kind.get("primaryLanguage").asText());
        assertEquals("拠点", kind.get("names").get("ja").get("name").asText());
        assertEquals("Site", kind.get("names").get("en-US").get("name").asText());
        assertEquals(kind, kindOf(api, "site"));

        assertEquals("Site", kindOf(api.withAcceptLanguage("en-US,ja;q=0.5"), "site").get("name").asText());
        assertEquals("拠点", kindOf(api.withAcceptLanguage("fr"), "site").get("name").asText());
        JsonNode fixed = kindOf(api, "UNIT_TYPE");
        assertFalse(fixed.has("name") || fixed.has("primaryLanguage") || fixed.has("names"), fixed.toString());

        // A write of the same names still counts up the version.
        JsonNode same = Api.jsonBody(api.withAcceptLanguage("en-US").putWithVersion("/ref-kinds/site",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"拠点\"}, \"en-US\": {\"name\": \"Site\"}}}"));
        assertEquals(2, same.get("version").asLong());
        assertEquals("Site", same.get("name").asText());
        JsonNode renamed = Api.jsonBody(api.putWithVersion("/ref-kinds/site",
                "{\"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"Location\"}}}"));
        assertEquals(3, renamed.get("version").asLong());
        assertEquals("Location", kindOf(api.withAcceptLanguage("ja"), "site").get("name").asText());
        assertEquals(1, renamed.get("names").size());

        assertEquals("invalid.primary_language", errorOf(400, api.postJson("/ref-kinds", "{\"code\": \"other\", "
                + "\"primaryLanguage\": \"ja\", \"names\": {\"en\": {\"name\": \"Other\"}}}")));
        assertEquals("invalid.language_tag", errorOf(400, api.postJson("/ref-kinds", "{\"code\": \"other\", "
                + "\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"他\"}, \"ja_JP\": {\"name\": \"他\"}}}")));
        HttpResponse<String> noName = api.postJson("/ref-kinds", "{\"code\": \"other\", \"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {}}}");
        assertEquals("invalid.required", errorOf(400, noName));
        assertTrue(Api.jsonBody(noName).get("message").asText().contains("names.ja.name"), noName.body());
        assertEquals("invalid.required", errorOf(400, api.putWithVersion("/ref-kinds/site", "{\"names\": "
                + "{\"en\": {\"name\": \"Location\"}}}")));
    }

    private static JsonNode kindOf(Api api, String code) throws Exception {
        for (JsonNode kind : Api.jsonBody(api.sendGet("/ref-kinds"))) {
            if (kind.get("code").asText().equals(code)) {
                return kind;
            }
        }
        throw new AssertionError(code + " is not a kind");
    }
}
