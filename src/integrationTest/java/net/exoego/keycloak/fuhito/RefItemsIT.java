package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.RealmRepresentation;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefItemsIT {

    private static Api api;
    private static Api otherRealmApi;

    @BeforeAll
    static void createRealms() {
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        String token = admin.tokenManager().getAccessTokenString();
        api = new Api(createRealm(admin), token);
        otherRealmApi = new Api(createRealm(admin), token);
    }

    private static String createRealm(Keycloak admin) {
        var realm = new RealmRepresentation();
        realm.setRealm("ref-items-" + UUID.randomUUID());
        realm.setEnabled(true);
        TestRealm.withTimeZone(realm);
        TestRealm.createRealm(admin, realm);
        return realm.getRealm();
    }

    private static JsonNode createdBody(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static List<String> codesOf(HttpResponse<String> response) throws Exception {
        assertEquals(200, response.statusCode(), response.body());
        return Api.jsonBody(response).findValuesAsText("code");
    }

    @Test
    void createsAndReadsAnItemWithJapaneseText() throws Exception {
        createdBody(api.postJson("/attribute-definitions", "{\"target\": \"REF_ITEM\", \"name\": \"hasBeds\", "
                + "\"type\": \"BOOLEAN\"}"));
        createdBody(api.postJson("/attribute-definitions", "{\"target\": \"REF_ITEM\", \"name\": \"note\", \"type\": \"STRING\"}"));
        JsonNode item = createdBody(api.postJson("/ref-items", """
                {"kind": "UNIT_TYPE", "code": "ward", "primaryLanguage": "JA",
                 "names": {"JA": {"name": "病棟"}, "en-us": {"name": "Ward"}},
                 "displayOrder": 2, "attributes": {"hasBeds": true, "note": "夜勤あり"}}
                """));

        assertEquals(36, item.get("id").asText().length());
        assertEquals("UNIT_TYPE", item.get("kind").asText());
        assertEquals("病棟", item.get("name").asText());
        assertEquals("JA", item.get("primaryLanguage").asText());
        assertEquals("Ward", item.get("names").get("en-us").get("name").asText());
        assertEquals("病棟", item.get("names").get("JA").get("name").asText());
        assertTrue(item.get("active").asBoolean());

        JsonNode read = Api.jsonBody(api.sendGet("/ref-items/" + item.get("id").asText()));
        assertEquals(item, read);
        String id = item.get("id").asText();
        assertEquals("Ward",
                Api.jsonBody(api.withAcceptLanguage("en-US").sendGet("/ref-items/" + id)).get("name").asText());
        assertTrue(Api.namesOf(Api.jsonBody(api.withAcceptLanguage("en-US,ja;q=0.5")
                .sendGet("/ref-items?kind=UNIT_TYPE")))
                .contains("Ward"));
        assertEquals("病棟", Api.jsonBody(api.withAcceptLanguage("fr").sendGet("/ref-items/" + id)).get("name").asText());
        assertEquals("夜勤あり", read.get("attributes").get("note").asText());
        assertTrue(read.get("attributes").get("hasBeds").asBoolean());
    }

    @Test
    void listsByDisplayOrderThenCode() throws Exception {
        createdBody(api.postJson("/ref-items", "{\"kind\": \"UNIT_TYPE\", \"code\": \"list-b\", \"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"B\"}}, \"displayOrder\": 91}"));
        createdBody(api.postJson("/ref-items", "{\"kind\": \"UNIT_TYPE\", \"code\": \"list-a\", \"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"A\"}}, \"displayOrder\": 91}"));
        createdBody(api.postJson("/ref-items", "{\"kind\": \"UNIT_TYPE\", \"code\": \"list-z\", \"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"Z\"}}, \"displayOrder\": 90}"));

        List<String> codes = codesOf(api.sendGet("/ref-items?kind=UNIT_TYPE"));

        assertEquals(List.of("list-z", "list-a", "list-b"), codes.stream().filter(c -> c.startsWith("list-")).toList());
        assertEquals(codes.subList(1, 2), codesOf(api.sendGet("/ref-items?kind=UNIT_TYPE&first=1&max=1")));
    }

    @Test
    void everyKindHasItsOwnCodes() throws Exception {
        for (String kind : List.of("UNIT_TYPE", "JOB_TITLE", "OCCUPATION", "EMPLOYMENT_TYPE", "GRADE", "END_REASON",
                "ASSIGNMENT_KIND", "QUALIFICATION")) {
            JsonNode item = createdBody(api.postJson("/ref-items",
                    "{\"kind\": \"" + kind + "\", \"code\": \"same-code\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + kind + "\"}}}"));
            assertEquals(kind, item.get("kind").asText());
            assertEquals(List.of(kind), Api.namesOf(Api.jsonBody(api.sendGet("/ref-items?kind=" + kind))).stream()
                    .filter(kind::equals).toList());
        }
        assertEquals(List.of("OCCUPATION"),
                Api.jsonBody(api.sendGet("/ref-items?kind=OCCUPATION")).findValuesAsText("kind").stream().distinct()
                        .toList());
    }

    @Test
    void rejectsACodeThatIsTaken() throws Exception {
        String body = "{\"kind\": \"UNIT_TYPE\", \"code\": \"taken\", \"primaryLanguage\": \"en\", "
                + "\"names\": {\"en\": {\"name\": \"Taken\"}}}";
        createdBody(api.postJson("/ref-items", body));

        HttpResponse<String> response = api.postJson("/ref-items", body);

        assertEquals(409, response.statusCode());
        JsonNode error = Api.jsonBody(response);
        assertEquals("ref_item.code_taken", error.get("error").asText());
        assertEquals("taken", error.get("params").get("code").asText());
        assertEquals("The code \"taken\" is already used for the kind UNIT_TYPE.", error.get("message").asText());
    }

    @Test
    void rejectsBadValues() throws Exception {
        assertEquals("invalid.code", errorOf(400, api.postJson("/ref-items",
                "{\"kind\": \"UNIT_TYPE\", \"code\": \"bad code\", \"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"x\"}}}")));
        assertEquals("invalid.blank", errorOf(400, api.postJson("/ref-items",
                "{\"kind\": \"UNIT_TYPE\", \"code\": \"blank-name\", \"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \" \"}}}")));
        HttpResponse<String> emptyCode = api.postJson("/ref-items",
                "{\"kind\": \"UNIT_TYPE\", \"code\": \"\", \"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"x\"}}}");
        assertEquals("invalid.blank", errorOf(400, emptyCode));
        assertEquals("code", Api.jsonBody(emptyCode).get("params").get("field").asText());
        assertEquals("invalid.kind", errorOf(400, api.postJson("/ref-items",
                "{\"kind\": \"NOPE\", \"code\": \"x\", \"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"x\"}}}")));
        assertEquals("invalid.language_tag", errorOf(400, api.postJson("/ref-items",
                "{\"kind\": \"UNIT_TYPE\", \"code\": \"bad-tag\", \"primaryLanguage\": \"en\", "
                        + "\"names\": {\"en\": {\"name\": \"x\"}, \"ja_JP\": {\"name\": \"x\"}}}")));
        assertEquals("invalid.primary_language", errorOf(400, api.postJson("/ref-items",
                "{\"kind\": \"UNIT_TYPE\", \"code\": \"no-primary\", \"primaryLanguage\": \"ja\", "
                        + "\"names\": {\"en\": {\"name\": \"x\"}}}")));
        HttpResponse<String> noName = api.postJson("/ref-items", "{\"kind\": \"UNIT_TYPE\", \"code\": \"no-name\", "
                + "\"primaryLanguage\": \"en\", \"names\": {\"en\": {}}}");
        assertEquals("invalid.required", errorOf(400, noName));
        assertTrue(Api.jsonBody(noName).get("message").asText().contains("names.en.name"), noName.body());
        assertEquals("invalid.required", errorOf(400, api.sendGet("/ref-items")));
        assertEquals("invalid.kind", errorOf(400, api.sendGet("/ref-items?kind=NOPE")));
        assertEquals("invalid.required", errorOf(400, api.sendGet("/ref-items/count")));
        assertEquals("invalid.kind", errorOf(400, api.sendGet("/ref-items/count?kind=NOPE")));
    }

    @Test
    void theMessageFollowsTheLanguageOfTheRequest() throws Exception {
        String path = "/ref-items/no-such-id";
        String english = "The reference item \"no-such-id\" does not exist.";
        String japanese = "参照データ「no-such-id」は存在しません。";

        assertEquals(english, messageOf(api.sendGet(path)));
        assertEquals(japanese, messageOf(api.withAcceptLanguage("ja").sendGet(path)));
        assertEquals(japanese, messageOf(api.withAcceptLanguage("ja-JP,ja;q=0.9,en;q=0.8").sendGet(path)));
        assertEquals(english, messageOf(api.withAcceptLanguage("en-US,ja;q=0.5").sendGet(path)));
        assertEquals(english, messageOf(api.withAcceptLanguage("fr").sendGet(path)));
        assertEquals(english, messageOf(api.withAcceptLanguage("*").sendGet(path)));
    }

    private static String messageOf(HttpResponse<String> response) throws Exception {
        JsonNode error = Api.jsonBody(response);
        assertEquals("ref_item.not_found", error.get("error").asText());
        return error.get("message").asText();
    }

    @Test
    void aFailedRequestWritesNothing() throws Exception {
        assertEquals(400, api.postJson("/ref-items",
                "{\"kind\": \"UNIT_TYPE\", \"code\": \"rolled-back\", \"primaryLanguage\": \"en\", "
                        + "\"names\": {\"en\": {\"name\": \"x\"}, \"??\": {\"name\": \"x\"}}}").statusCode());

        assertFalse(codesOf(api.sendGet("/ref-items?kind=UNIT_TYPE&includeInactive=true")).contains("rolled-back"));
    }

    @Test
    void updatesAndDeactivatesAnItem() throws Exception {
        String id = createdBody(api.postJson("/ref-items",
                "{\"kind\": \"UNIT_TYPE\", \"code\": \"to-update\", \"primaryLanguage\": \"en\", "
                        + "\"names\": {\"en\": {\"name\": \"Old\"}, \"ja\": {\"name\": \"旧\"}}}")).get("id").asText();

        HttpResponse<String> response = api.putWithVersion("/ref-items/" + id,
                "{\"kind\": \"UNIT_TYPE\", \"code\": \"to-update\", \"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"New\"}}, \"displayOrder\": 5, \"active\": false}");

        assertEquals(200, response.statusCode(), response.body());
        JsonNode changed = Api.jsonBody(response);
        assertEquals("to-update", changed.get("code").asText());
        assertEquals("UNIT_TYPE", changed.get("kind").asText());
        assertEquals("New", changed.get("name").asText());
        assertEquals(1, changed.get("names").size());
        assertEquals(5, changed.get("displayOrder").asInt());
        assertFalse(changed.get("active").asBoolean());
        assertEquals(changed, Api.jsonBody(api.sendGet("/ref-items/" + id)));

        assertFalse(codesOf(api.sendGet("/ref-items?kind=UNIT_TYPE")).contains("to-update"));
        assertTrue(codesOf(api.sendGet("/ref-items?kind=UNIT_TYPE&includeInactive=true")).contains("to-update"));
        long active = api.readCount("/ref-items/count?kind=UNIT_TYPE");
        assertEquals(codesOf(api.sendGet("/ref-items?kind=UNIT_TYPE")).size(), active);
        assertEquals(codesOf(api.sendGet("/ref-items?kind=UNIT_TYPE&includeInactive=true")).size(),
                api.readCount("/ref-items/count?kind=UNIT_TYPE&includeInactive=true"));
        assertTrue(api.readCount("/ref-items/count?kind=UNIT_TYPE&includeInactive=true") > active);
    }

    @Test
    void aRenameFromADateKeepsTheOldNameForEarlierDates() throws Exception {
        String id = createdBody(api.postJson("/ref-items", """
                {"kind": "JOB_TITLE", "code": "dated-chief", "primaryLanguage": "ja",
                 "names": {"ja": {"name": "主任"}, "en": {"name": "Chief"}}}
                """)).get("id").asText();

        HttpResponse<String> response = api.putWithVersion("/ref-items/" + id,
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"主任補佐\"}, "
                        + "\"en\": {\"name\": \"Senior Chief\"}}, \"validFrom\": \"2027-04-01\"}");

        assertEquals(200, response.statusCode(), response.body());
        JsonNode renamed = Api.jsonBody(response);
        assertEquals("主任補佐", renamed.get("name").asText());
        assertEquals("2027-04-01", renamed.get("validFrom").asText());
        assertFalse(renamed.has("validTo"));
        assertEquals(2, renamed.get("version").asLong());
        JsonNode before = Api.jsonBody(api.sendGet("/ref-items/" + id + "?asOf=2027-03-31"));
        assertEquals("主任", before.get("name").asText());
        assertEquals("Chief", before.get("names").get("en").get("name").asText());
        assertEquals("Chief",
                Api.jsonBody(api.withAcceptLanguage("en").sendGet("/ref-items/" + id + "?asOf=2027-03-31"))
                .get("name").asText());
        assertFalse(before.has("validFrom"));
        assertEquals("2027-04-01", before.get("validTo").asText());
        assertEquals(renamed, Api.jsonBody(api.sendGet("/ref-items/" + id + "?asOf=2027-04-01")));
        assertEquals("主任", Api.jsonBody(api.sendGet("/ref-items/" + id)).get("name").asText());
        assertEquals("主任", nameOfCode(api.sendGet("/ref-items?kind=JOB_TITLE&asOf=2027-03-31"), "dated-chief"));
        assertEquals("主任補佐", nameOfCode(api.sendGet("/ref-items?kind=JOB_TITLE&asOf=2027-04-01"), "dated-chief"));

        // A rename on the first date of the new names corrects them, and a write without a date renames today.
        assertEquals(200, api.putWithVersion("/ref-items/" + id,
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"係長\"}}, \"validFrom\": \"2027-04-01\"}").statusCode());
        assertEquals(200, api.putWithVersion("/ref-items/" + id,
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"主任A\"}, "
                        + "\"en\": {\"name\": \"Chief\"}}}").statusCode());

        HttpResponse<String> history = api.sendGet("/ref-items/" + id + "/history");
        assertEquals(200, history.statusCode(), history.body());
        assertEquals(Api.jsonBody(api.sendGet("/ref-items/" + id)).get("version"),
                Api.jsonBody(history).get("version"));
        assertEquals("dated-chief", Api.jsonBody(history).get("code").asText());
        JsonNode versions = Api.jsonBody(history).get("versions");
        assertEquals(List.of("主任A", "係長"), List.of(versions.get(0).get("name").asText(),
                versions.get(1).get("name").asText()));
        assertFalse(versions.get(0).has("validFrom"));
        assertEquals("2027-04-01", versions.get(0).get("validTo").asText());
        assertEquals("ja", versions.get(0).get("primaryLanguage").asText());
        assertEquals("Chief", versions.get(0).get("names").get("en").get("name").asText());
        assertEquals("Chief", Api.jsonBody(api.withAcceptLanguage("en").sendGet("/ref-items/" + id + "/history"))
                .get("versions").get(0).get("name").asText());
        assertEquals("2027-04-01", versions.get(1).get("validFrom").asText());
        assertFalse(versions.get(1).has("validTo"));
        assertEquals(4, Api.jsonBody(history).get("version").asLong());

        JsonNode log = Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_REF_ITEM&resourceId=" + id));
        assertEquals(List.of("CREATE", "UPDATE", "UPDATE", "UPDATE"), log.findValuesAsText("operation"));

        assertEquals("ref_item.not_found", errorOf(404, api.sendGet("/ref-items/nope/history")));
        assertEquals("invalid.date", errorOf(400, api.sendGet("/ref-items/" + id + "?asOf=soon")));
        assertEquals("invalid.date", errorOf(400, api.putWithVersion("/ref-items/" + id,
                "{\"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"x\"}}, \"validFrom\": \"soon\"}")));
    }

    @Test
    void createsAnItemWithNamesFromADate() throws Exception {
        JsonNode item = createdBody(api.postJson("/ref-items",
                "{\"kind\": \"JOB_TITLE\", \"code\": \"dated-new\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"部長\"}}, \"validFrom\": \"2026-04-01\"}"));

        assertEquals("2026-04-01", item.get("validFrom").asText());
        assertEquals(1, item.get("version").asLong());
        // The item has no dates of its own, so a date before its first names gets them.
        assertEquals("部長", Api.jsonBody(api.sendGet("/ref-items/" + item.get("id").asText() + "?asOf=2000-01-01"))
                .get("name").asText());
        JsonNode versions = Api.jsonBody(api.sendGet("/ref-items/" + item.get("id").asText() + "/history"))
                .get("versions");
        assertEquals(1, versions.size());
        assertEquals("2026-04-01", versions.get(0).get("validFrom").asText());
    }

    @Test
    void createsAnInactiveItem() throws Exception {
        JsonNode item = createdBody(api.postJson("/ref-items",
                "{\"kind\": \"UNIT_TYPE\", \"code\": \"created-inactive\", \"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"x\"}}, \"active\": false}"));

        assertFalse(item.get("active").asBoolean());
        assertFalse(Api.jsonBody(api.sendGet("/ref-items/" + item.get("id").asText())).get("active").asBoolean());
        assertFalse(codesOf(api.sendGet("/ref-items?kind=UNIT_TYPE")).contains("created-inactive"));
    }

    private static String nameOfCode(HttpResponse<String> list, String code) throws Exception {
        assertEquals(200, list.statusCode(), list.body());
        for (JsonNode item : Api.jsonBody(list)) {
            if (item.get("code").asText().equals(code)) {
                return item.get("name").asText();
            }
        }
        return null;
    }

    @Test
    void deletesAnItem() throws Exception {
        String id = createdBody(api.postJson("/ref-items",
                "{\"kind\": \"UNIT_TYPE\", \"code\": \"to-delete\", \"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"x\"}}}")).get("id").asText();

        assertEquals(204, api.deleteWithVersion("/ref-items/" + id).statusCode());

        assertEquals("ref_item.not_found", errorOf(404, api.sendGet("/ref-items/" + id)));
        assertEquals("ref_item.not_found", errorOf(404, api.deleteWithVersion("/ref-items/" + id)));
        assertEquals("ref_item.not_found", errorOf(404, api.putWithVersion("/ref-items/" + id, "{\"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"x\"}}}")));
    }

    // The realm has no legal entity, and a period of service by an agency does not need one.
    @Test
    void anExternalEmployerOfAPeriodOfServiceIsInUse() throws Exception {
        String agency = createdBody(api.postJson("/ref-items",
                "{\"kind\": \"EXTERNAL_EMPLOYER\", \"code\": \"staffing\", "
                + "\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Yスタッフ\"}}}")).get("id").asText();
        String person = createdBody(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"派遣 太郎\"}}}")).get("id").asText();
        String periodOfService = createdBody(api.postJson("/periods-of-service", "{\"personId\": \"" + person + "\", "
                + "\"externalEmployer\": \"staffing\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();

        assertEquals("ref_item.in_use", errorOf(409, api.deleteWithVersion("/ref-items/" + agency)));
        // The item can stop taking new periods of service, and the stored one keeps it.
        assertEquals(200, api.putWithVersion("/ref-items/" + agency, "{\"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"Yスタッフ\"}}, \"active\": false}").statusCode());
        assertEquals("staffing",
                Api.jsonBody(api.sendGet("/periods-of-service/" + periodOfService)).get("externalEmployer")
                .asText());

        assertEquals(204, api.deleteWithVersion("/periods-of-service/" + periodOfService).statusCode());
        assertEquals(204, api.deleteWithVersion("/ref-items/" + agency).statusCode());
    }

    @Test
    void oneRealmDoesNotSeeTheItemsOfAnother() throws Exception {
        String body = "{\"kind\": \"UNIT_TYPE\", \"code\": \"per-realm\", \"primaryLanguage\": \"en\", "
                + "\"names\": {\"en\": {\"name\": \"x\"}}}";
        String id = createdBody(api.postJson("/ref-items", body)).get("id").asText();

        assertFalse(codesOf(otherRealmApi.sendGet("/ref-items?kind=UNIT_TYPE")).contains("per-realm"));
        assertEquals(404, otherRealmApi.sendGet("/ref-items/" + id).statusCode());
        assertEquals(404, otherRealmApi.putWithVersion("/ref-items/" + id, "{\"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"stolen\"}}}").statusCode());
        assertEquals(404, otherRealmApi.deleteWithVersion("/ref-items/" + id).statusCode());
        createdBody(otherRealmApi.postJson("/ref-items", body));
        assertEquals("x", Api.jsonBody(api.sendGet("/ref-items/" + id)).get("name").asText());
    }

    @Test
    void aKindInAnotherFormFailsBeforeTheRealmIsAsked() throws Exception {
        HttpResponse<String> badKind = api.sendGet("/ref-items?kind=a%20b");
        assertEquals("invalid.code", errorOf(400, badKind));
        assertEquals("kind", Api.jsonBody(badKind).get("params").get("field").asText());
        assertEquals("ref_kind.not_found", errorOf(404, api.sendDelete("/ref-kinds/a%20b?version=1")));
    }

    private static String errorOf(int status, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        return Api.jsonBody(response).get("error").asText();
    }
}
