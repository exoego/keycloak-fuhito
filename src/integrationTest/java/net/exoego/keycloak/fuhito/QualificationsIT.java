package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class QualificationsIT {

    private static TestRealm realm;
    private static TestRealm otherRealm;
    private static Api api;
    private static String physician;
    private static String licenseKindId;

    @BeforeAll
    static void createRealms() throws Exception {
        realm = TestRealm.newRealm("qualifications");
        otherRealm = TestRealm.newRealm("qualifications");
        api = realm.api;
        physician = realm.createUser("physician");
        licenseKindId = realm.refItem("QUALIFICATION", "physician-license", "医師免許");
        realm.refItem("QUALIFICATION", "narcotics-license", "麻薬施用者免許");
    }

    private static JsonNode createdBody(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static String errorOf(int status, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        return Api.jsonBody(response).get("error").asText();
    }

    @Test
    void addsReadsReplacesAndDeletesAQualification() throws Exception {
        String user = realm.createUser("holder");
        realm.defineAttribute("QUALIFICATION", "発行", "STRING");
        JsonNode license = createdBody(api.postJson("/qualifications", "{\"userId\": \"" + user
                + "\", \"kind\": \"narcotics-license\", \"number\": \"第12345号\", \"validFrom\": \"2024-01-01\", "
                + "\"validTo\": \"2026-01-01\", \"attributes\": {\"発行\": \"東京都\"}}"));
        String id = license.get("id").asText();

        assertEquals(user, license.get("userId").asText());
        assertEquals("narcotics-license", license.get("kind").asText());
        assertEquals("第12345号", license.get("number").asText());
        assertEquals("2026-01-01", license.get("validTo").asText());
        assertEquals("東京都", license.get("attributes").get("発行").asText());
        assertEquals(license, Api.jsonBody(api.sendGet("/qualifications/" + id)));

        // The license is renewed for two more years.
        HttpResponse<String> response = api.putWithVersion("/qualifications/" + id,
                "{\"kind\": \"narcotics-license\", \"number\": \"第12345号\", \"validFrom\": \"2024-01-01\", \"validTo\": \"2028-01-01\"}");
        assertEquals(200, response.statusCode(), response.body());
        assertEquals("2028-01-01", Api.jsonBody(response).get("validTo").asText());
        assertEquals(0, Api.jsonBody(response).get("attributes").size());

        assertEquals(204, api.deleteWithVersion("/qualifications/" + id).statusCode());
        assertEquals("qualification.not_found", errorOf(404, api.sendGet("/qualifications/" + id)));
        assertEquals(List.of("CREATE", "UPDATE", "DELETE"),
                Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_QUALIFICATION&resourceId=" + id)).findValuesAsText("operation"));
    }

    @Test
    void listsTheQualificationsOfAUserOnADate() throws Exception {
        String start = "{\"userId\": \"" + physician + "\", \"kind\": \"";
        createdBody(api.postJson("/qualifications", start + "physician-license\", \"number\": \"123456\", \"validFrom\": \"2010-05-01\"}"));
        createdBody(api.postJson("/qualifications", start + "narcotics-license\", \"validFrom\": \"2020-01-01\", \"validTo\": \"2022-01-01\"}"));
        createdBody(api.postJson("/qualifications", start + "narcotics-license\", \"validFrom\": \"2022-01-01\", \"validTo\": \"2024-01-01\"}"));

        assertEquals(List.of("physician-license", "narcotics-license"),
                Api.jsonBody(api.sendGet("/users/" + physician + "/qualifications?asOf=2021-06-01"))
                        .findValuesAsText("kind"));
        assertEquals(List.of("physician-license"),
                Api.jsonBody(api.sendGet("/users/" + physician + "/qualifications?asOf=2024-01-01"))
                        .findValuesAsText("kind"));
        assertEquals(List.of("physician-license"),
                Api.jsonBody(api.sendGet("/users/" + physician + "/qualifications")).findValuesAsText("kind"));
        assertEquals(3, Api.jsonBody(api.sendGet("/users/" + physician + "/qualifications?all=true")).size());
        assertEquals("ref_item.in_use", errorOf(409, api.deleteWithVersion("/ref-items/" + licenseKindId)));
    }

    @Test
    void aReadOfEveryQualificationOnADateFails() throws Exception {
        String user = realm.createUser("every-date");
        String person = createdBody(api.postJson("/qualifications", "{\"userId\": \"" + user
                + "\", \"kind\": \"physician-license\", \"validFrom\": \"2010-05-01\", \"validTo\": \"2020-05-01\"}"))
                .get("personId").asText();
        List<String> expected = new ArrayList<>();
        List<String> got = new ArrayList<>();
        for (String path : List.of("/users/" + user + "/qualifications", "/people/" + person + "/qualifications")) {
            expected.add(path + " 400 invalid.not_together asOf all");
            got.add(path + " " + outcomeOf(api.sendGet(path + "?all=true&asOf=2021-06-01")));
            expected.add(path + " 400 invalid.date asOf ");
            got.add(path + " " + outcomeOf(api.sendGet(path + "?all=true&asOf=2021-02-30")));
        }
        assertEquals(expected, got);
        String path = "/users/" + user + "/qualifications?all=true&asOf=2021-06-01";
        assertEquals("asOf and all do not go together. Give one of them.",
                Api.jsonBody(api.sendGet(path)).get("message").asText());
        assertEquals("asOf と all は同時に指定できません。どちらか一方にしてください。",
                Api.jsonBody(api.withAcceptLanguage("ja").sendGet(path)).get("message").asText());
        assertEquals(1, Api.jsonBody(api.sendGet("/people/" + person + "/qualifications?all=true")).size());
        assertEquals(0,
                Api.jsonBody(api.sendGet("/people/" + person + "/qualifications?all=false&asOf=2021-06-01")).size());
    }

    // The status, the code, and the fields of the error, so that one assertion shows every case.
    private static String outcomeOf(HttpResponse<String> response) throws Exception {
        JsonNode body = Api.jsonBody(response);
        return response.statusCode() + " " + body.path("error").asText() + " "
                + body.path("params").path("field").asText() + " " + body.path("params").path("otherField").asText();
    }

    @Test
    void rejectsBadRequests() throws Exception {
        String id = createdBody(api.postJson("/qualifications", "{\"userId\": \"" + physician
                + "\", \"kind\": \"physician-license\", \"validFrom\": \"2010-05-01\"}")).get("id").asText();

        assertEquals("person.user_unknown", errorOf(400, api.postJson("/qualifications",
                "{\"userId\": \"nobody\", \"kind\": \"physician-license\", \"validFrom\": \"2010-05-01\"}")));
        assertEquals("ref_item.unknown", errorOf(400, api.postJson("/qualifications",
                "{\"userId\": \"" + physician + "\", \"kind\": \"nope\", \"validFrom\": \"2010-05-01\"}")));
        assertEquals("invalid.code", errorOf(400, api.postJson("/qualifications",
                "{\"userId\": \"" + physician + "\", \"kind\": \"no pe\", \"validFrom\": \"2010-05-01\"}")));
        assertEquals("invalid.code", errorOf(400, api.sendGet("/qualifications?kind=a%20b")));
        assertEquals("invalid.required", errorOf(400, api.postJson("/qualifications",
                "{\"userId\": \"" + physician + "\", \"kind\": \"physician-license\"}")));
        assertEquals("invalid.period", errorOf(400, api.putWithVersion("/qualifications/" + id,
                "{\"kind\": \"physician-license\", \"validFrom\": \"2010-05-01\", \"validTo\": \"2010-01-01\"}")));
        assertEquals("qualification.not_found", errorOf(404, otherRealm.api.sendGet("/qualifications/" + id)));
        assertEquals("qualification.not_found", errorOf(404, otherRealm.api.deleteWithVersion("/qualifications/" + id)));
        assertEquals("user.not_found", errorOf(404, otherRealm.api.sendGet("/users/" + physician + "/qualifications")));
    }

    @Test
    void anEmptyNumberOrOtherTextFails() throws Exception {
        String user = "\"userId\": \"" + realm.createUser("empty-texts") + "\", ";
        String start = "{" + user + "\"kind\": \"physician-license\", \"validFrom\": \"2010-05-01\"";
        for (String field : List.of("number", "validTo", "userId", "externalId")) {
            for (String empty : List.of("", "  ")) {
                HttpResponse<String> response = api.postJson("/qualifications",
                        (field.equals("userId") ? start.replace(user, "") : start) + ", \"" + field + "\": \""
                                + empty + "\"}");
                assertEquals("invalid.blank", errorOf(400, response), field);
                assertEquals(field, Api.jsonBody(response).get("params").get("field").asText());
            }
        }
        String id = createdBody(api.postJson("/qualifications", start + ", \"number\": \"第7号\"}")).get("id").asText();
        HttpResponse<String> replaced = api.putWithVersion("/qualifications/" + id,
                "{\"kind\": \"physician-license\", \"number\": \"\", \"validFrom\": \"2010-05-01\"}");
        assertEquals("invalid.blank", errorOf(400, replaced));
        assertEquals("number", Api.jsonBody(replaced).get("params").get("field").asText());
        assertEquals("第7号", Api.jsonBody(api.sendGet("/qualifications/" + id)).get("number").asText());
    }

    @Test
    void removingAUserKeepsTheirQualificationsAndErasingRemovesThem() throws Exception {
        TestRealm scratch = TestRealm.newRealm("qualifications-removal");
        scratch.refItem("QUALIFICATION", "license", "免許");
        String removed = scratch.createUser("removed");
        String kept = scratch.createUser("kept");
        String removedId = createdBody(scratch.api.postJson("/qualifications", "{\"userId\": \"" + removed
                + "\", \"kind\": \"license\", \"number\": \"第1号\", \"validFrom\": \"2010-05-01\"}")).get("id").asText();
        String keptId = createdBody(scratch.api.postJson("/qualifications", "{\"userId\": \"" + kept
                + "\", \"kind\": \"license\", \"validFrom\": \"2010-05-01\"}")).get("id").asText();
        String log = "/change-log?resourceType=FUHITO_QUALIFICATION&resourceId=";

        scratch.removeUser(removed);

        assertEquals("第1号", Api.jsonBody(scratch.api.sendGet("/qualifications/" + removedId)).get("number").asText());
        assertEquals(1, Api.jsonBody(scratch.api.sendGet("/users/" + removed + "/qualifications?all=true")).size());
        assertEquals(1, Api.jsonBody(scratch.api.sendGet(log + removedId)).size());

        assertEquals(204, scratch.api.sendDelete("/users/" + removed + "/data").statusCode());

        assertEquals(404, scratch.api.sendGet("/qualifications/" + removedId).statusCode());
        // The entry holds only IDs, so it stays.
        assertEquals(List.of("CREATE"),
                Api.jsonBody(scratch.api.sendGet(log + removedId)).findValuesAsText("operation"));
        assertEquals(200, scratch.api.sendGet("/qualifications/" + keptId).statusCode());
        assertFalse(Api.jsonBody(scratch.api.sendGet(log + keptId)).isEmpty());
    }
}
