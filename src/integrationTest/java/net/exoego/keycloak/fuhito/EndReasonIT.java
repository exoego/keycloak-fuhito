package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.ImportIT.idOf;
import static net.exoego.keycloak.fuhito.ImportIT.okBody;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * An end reason comes only with the end of a period of service, in an import and in REST.
 */
class EndReasonIT {

    private static final String START = """
            {"effectiveDate": "2026-04-01", "source": "sheet",
             "refItems": [{"externalId": "END_REASON.resignation", "kind": "END_REASON", "code": "resignation",
               "primaryLanguage": "ja", "names": {"ja": {"name": "退職"}}}],
             "periodsOfService": [
               {"externalId": "E-open", "username": "open"},
               {"externalId": "E-ended", "username": "ended", "validTo": "2027-04-01", "endReason": "resignation"}
             ]}
            """;

    private static TestRealm startedRealm(String prefix) throws Exception {
        TestRealm realm = TestRealm.withEmployer(prefix);
        for (String user : List.of("open", "ended", "new", "next")) {
            realm.createUser(user);
        }
        okBody(realm.api.postJson("/imports", START));
        return realm;
    }

    private static HttpResponse<String> postCsv(Api api, String file) throws Exception {
        return api.postBytes("/imports/csv/periods-of-service?effectiveDate=2026-04-01&source=sheet",
                "text/csv; charset=UTF-8", file.getBytes(StandardCharsets.UTF_8));
    }

    private static List<String> rowErrors(HttpResponse<String> response) throws Exception {
        assertEquals(400, response.statusCode(), response.body());
        List<String> errors = new ArrayList<>();
        for (JsonNode error : Api.jsonBody(response).get("errors")) {
            errors.add(error.get("row").asInt() + " " + error.get("error").asText() + " "
                    + error.path("params").path("endReason").asText());
        }
        return errors;
    }

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static JsonNode periodOfService(Api api, String externalId) throws Exception {
        return okBody(api.sendGet("/periods-of-service/" + idOf(api, "PERIOD_OF_SERVICE", externalId)));
    }

    @Test
    void aJsonRowWithAnEndReasonAndNoEndFailsAndWritesNothing() throws Exception {
        Api api = startedRealm("end-reason-json").api;
        ObjectNode before = RealmExportIT.exportRealm(api);

        HttpResponse<String> response = api.withAcceptLanguage("ja").postJson("/imports", """
                {"effectiveDate": "2026-04-01", "source": "sheet", "periodsOfService": [
                  {"externalId": "E-new", "username": "new", "endReason": "resignation"},
                  {"externalId": "E-next", "username": "next", "validTo": null, "endReason": "resignation"},
                  {"externalId": "E-ended", "validTo": null, "endReason": "resignation"},
                  {"externalId": "E-open", "endReason": "resignation"}
                ]}
                """);

        String code = "period_of_service.end_reason_without_end resignation";
        assertEquals(List.of("0 " + code, "1 " + code, "2 " + code, "3 " + code), rowErrors(response));
        assertEquals("終了理由「resignation」は validTo に終了日があるときだけ指定できます。",
                Api.jsonBody(response).get("errors").get(0).get("message").asText());
        assertEquals(before, RealmExportIT.exportRealm(api));
    }

    @Test
    void aCsvRowWithAnEndReasonAndNoEndFailsAndWritesNothing() throws Exception {
        Api api = startedRealm("end-reason-csv").api;
        ObjectNode before = RealmExportIT.exportRealm(api);

        HttpResponse<String> response = postCsv(api, """
                externalId,username,validTo,endReason
                E-new,new,,resignation
                E-next,next,#CLEAR,resignation
                E-ended,,#CLEAR,resignation
                E-open,,,resignation
                """);

        String code = "period_of_service.end_reason_without_end resignation";
        assertEquals(List.of("0 " + code, "1 " + code, "2 " + code, "3 " + code), rowErrors(response));
        assertEquals("The end reason \"resignation\" needs an end date in validTo.",
                Api.jsonBody(response).get("errors").get(0).get("message").asText());
        assertEquals(before, RealmExportIT.exportRealm(api));
    }

    @Test
    void anEndKeepsItsReasonAndARowThatRemovesTheEndRemovesTheReason() throws Exception {
        Api api = startedRealm("end-reason-ok").api;

        okBody(api.postJson("/imports", """
                {"effectiveDate": "2026-04-01", "source": "sheet", "periodsOfService": [
                  {"externalId": "E-new", "username": "new", "validTo": "2027-04-01", "endReason": "resignation"},
                  {"externalId": "E-open", "validTo": "2027-04-01", "endReason": "resignation"},
                  {"externalId": "E-ended", "validTo": null}
                ]}
                """));
        okBody(postCsv(api, """
                externalId,username,validTo,endReason
                E-next,next,2027-04-01,resignation
                E-open,,#CLEAR,
                """));

        for (String ended : List.of("E-new", "E-next")) {
            JsonNode periodOfService = periodOfService(api, ended);
            assertEquals("2027-04-01", periodOfService.get("validTo").asText(), periodOfService.toString());
            assertEquals("resignation", periodOfService.get("endReason").asText(), periodOfService.toString());
        }
        for (String open : List.of("E-open", "E-ended")) {
            JsonNode periodOfService = periodOfService(api, open);
            assertFalse(periodOfService.has("validTo"), periodOfService.toString());
            assertFalse(periodOfService.has("endReason"), periodOfService.toString());
        }
    }

    @Test
    void aRestEndNeedsADateAndOnlyTheEndOfAPeriodOfServiceTakesAReason() throws Exception {
        TestRealm realm = startedRealm("end-reason-rest");
        Api api = realm.api;
        String open = idOf(api, "PERIOD_OF_SERVICE", "E-open");
        String unit = createdId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"総務課\"}}, \"validFrom\": \"2026-04-01\"}"));
        String empty = createdId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"庶務課\"}}, \"validFrom\": \"2026-04-01\"}"));
        String assignment = createdId(api.postJson("/assignments", "{\"periodOfServiceId\": \"" + open
                + "\", \"orgUnitId\": \"" + unit + "\", \"validFrom\": \"2026-04-01\"}"));
        String line = createdId(api.postJson("/reporting-lines", "{\"assignmentId\": \"" + assignment
                + "\", \"managerUserId\": \"" + realm.createUser("manager") + "\", \"validFrom\": \"2026-04-01\"}"));
        realm.refItem("UNIT_ROLE", "safety", "安全管理者");
        String role = createdId(api.postJson("/unit-roles",
                "{\"periodOfServiceId\": \"" + open + "\", \"orgUnitId\": \""
                + unit + "\", \"role\": \"safety\", \"validFrom\": \"2026-04-01\"}"));
        ObjectNode before = RealmExportIT.exportRealm(api);

        for (String body : List.of("{\"endReason\": \"resignation\"}",
                "{\"validTo\": null, \"endReason\": \"resignation\"}")) {
            HttpResponse<String> response = api.putWithVersion("/periods-of-service/" + open + "/end", body);
            assertEquals(400, response.statusCode(), response.body());
            assertEquals("invalid.required", Api.jsonBody(response).get("error").asText());
            assertEquals("validTo", Api.jsonBody(response).get("params").get("field").asText());
        }
        for (String path : List.of("/unit-roles/" + role, "/reporting-lines/" + line, "/assignments/" + assignment,
                "/org-units/" + empty)) {
            HttpResponse<String> response = api.putWithVersion(path + "/end",
                    "{\"validTo\": \"2027-04-01\", \"endReason\": \"resignation\"}");
            assertEquals(400, response.statusCode(), path + " " + response.body());
            assertEquals("invalid.unknown_key", Api.jsonBody(response).get("error").asText(), response.body());
            assertEquals("endReason", Api.jsonBody(response).get("params").get("field").asText(), response.body());
        }
        assertEquals(before, RealmExportIT.exportRealm(api));
    }
}
