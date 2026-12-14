package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.updateOne;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waitingFor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConditionalWritesIT {

    private static JsonNode okBody(HttpResponse<String> response) throws Exception {
        assertTrue(response.statusCode() < 300, response.statusCode() + " " + response.body());
        return response.body().isEmpty() ? null : Api.jsonBody(response);
    }

    private static JsonNode errorOf(int status, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static long versionAt(Api api, String path) throws Exception {
        return okBody(api.sendGet(path)).get("version").asLong();
    }

    @Test
    void aWriteNeedsTheVersionThatTheCallerRead() throws Exception {
        TestRealm realm = TestRealm.withEmployer("versions-required");
        Api api = realm.api;
        String id = okBody(api.postJson("/periods-of-service", "{\"userId\": \"" + realm.createUser("nurse")
                + "\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();
        String terms = "/periods-of-service/" + id + "/terms";
        assertEquals(1, versionAt(api, "/periods-of-service/" + id));

        // A write with no version fails, and writes nothing.
        JsonNode none = errorOf(400, api.putJson(terms, "{\"validFrom\": \"2026-10-01\", \"workPercent\": 50}"));
        assertEquals("version.required", none.get("error").asText());
        assertEquals("The write needs the version of the resource that the caller read. Read the resource, and "
                + "send its version with the write.", none.get("message").asText());
        assertEquals(1, versionAt(api, "/periods-of-service/" + id));

        // The version that the caller read lets the write go on, and the write counts it up.
        JsonNode changed = okBody(api.putJson(terms,
                "{\"version\": 1, \"validFrom\": \"2026-10-01\", \"workPercent\": 50}"));
        assertEquals(2, changed.get("version").asLong());
        assertEquals(2, changed.get("terms").size());

        // A second write with the same version fails, and the error has the version of now.
        JsonNode old = errorOf(409, api.putJson(terms, "{\"version\": 1, \"validFrom\": \"2026-10-01\", \"workPercent\": 80}"));
        assertEquals("version.conflict", old.get("error").asText());
        assertEquals("{\"version\":\"2\"}", old.get("params").toString());
        assertEquals("読み込んだ後にリソースが変わりました。読み直して、いまのバージョンで書き込み直してください。",
                Api.jsonBody(api.withAcceptLanguage("ja")
                        .putJson(terms, "{\"version\": 1, \"validFrom\": \"2026-10-01\"}"))
                        .get("message").asText());
        assertEquals("50",
                okBody(api.sendGet("/periods-of-service/" + id)).get("terms").get(1).get("workPercent").asText());
        assertEquals(2, versionAt(api, "/periods-of-service/" + id));
        // A newer version than the one stored is not the one stored either.
        assertEquals("version.conflict",
                errorOf(409, api.putJson(terms, "{\"version\": 3, \"validFrom\": \"2026-10-01\"}"))
                .get("error").asText());

        // A missing body and an unknown resource fail as before.
        assertEquals("invalid.required", errorOf(400, api.putJson(terms, "")).get("error").asText());
        assertEquals("period_of_service.not_found", errorOf(404, api.putJson("/periods-of-service/nope/terms",
                "{\"validFrom\": \"2026-10-01\"}")).get("error").asText());

        // A DELETE names the version in the query.
        assertEquals(200,
                api.putJson("/periods-of-service/" + id + "/end", "{\"version\": 2, \"validTo\": \"2027-04-01\"}")
                .statusCode());
        String end = "/periods-of-service/" + id + "/end";
        assertEquals("version.required", errorOf(400, api.sendDelete(end)).get("error").asText());
        // A version that is no number fails as such, and not as a write with no version.
        assertEquals("invalid.type", errorOf(400, api.sendDelete(end + "?version=x")).get("error").asText());
        assertEquals("version.conflict", errorOf(409, api.sendDelete(end + "?version=2")).get("error").asText());
        assertEquals(4, okBody(api.sendDelete(end + "?version=3")).get("version").asLong());
        String other = okBody(api.postJson("/periods-of-service", "{\"userId\": \"" + realm.createUser("clerk")
                + "\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();
        assertEquals("version.required",
                errorOf(400, api.sendDelete("/periods-of-service/" + other)).get("error").asText());
        assertEquals("version.conflict", errorOf(409, api.sendDelete("/periods-of-service/" + other + "?version=2"))
                .get("error").asText());
        assertEquals(200, api.sendGet("/periods-of-service/" + other).statusCode());
        assertEquals(204, api.sendDelete("/periods-of-service/" + other + "?version=1").statusCode());
        assertEquals(404, api.sendGet("/periods-of-service/" + other).statusCode());

        // A mask and an erase of a person are writes of the person too. A mask has only the version in its body.
        String person = okBody(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Ann\"}}}")).get("id").asText();
        assertEquals(2, okBody(api.putJson("/people/" + person, "{\"version\": 1, \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Anne\"}}}")).get("version")
                .asLong());
        assertEquals("invalid.required", errorOf(400, api.postJson("/people/" + person + "/mask", "")).get("error")
                .asText());
        assertEquals("version.required", errorOf(400, api.postJson("/people/" + person + "/mask", "{}")).get("error")
                .asText());
        assertEquals("version.conflict", errorOf(409, api.postJson("/people/" + person + "/mask", "{\"version\": 1}"))
                .get("error").asText());
        assertEquals("version.required", errorOf(400, api.sendDelete("/people/" + person + "/data")).get("error")
                .asText());
        assertEquals("version.conflict", errorOf(409, api.sendDelete("/people/" + person + "/data?version=1"))
                .get("error").asText());
        assertEquals("Anne", okBody(api.sendGet("/people/" + person)).get("name").asText());
        JsonNode masked = okBody(api.postJson("/people/" + person + "/mask", "{\"version\": 2}"));
        assertEquals(3, masked.get("version").asLong());
        assertEquals(204, api.sendDelete("/people/" + person + "/data?version=3").statusCode());

        // An announcement of a change order has only the version in its body.
        String order = okBody(api.postJson("/change-orders", "{\"title\": \"内示\", \"effectiveDate\": \"2026-04-01\"}"))
                .get("id").asText();
        assertEquals("version.required", errorOf(400, api.postJson("/change-orders/" + order + "/announce", "{}"))
                .get("error").asText());
        assertFalse(okBody(api.sendGet("/change-orders/" + order)).has("announcedAt"));
        assertEquals(2, okBody(api.postJson("/change-orders/" + order + "/announce", "{\"version\": 1}")).get("version")
                .asLong());
    }

    @Test
    void anOperationThatChangesSeveralResourcesTakesTheVersionOfItsPath() throws Exception {
        TestRealm realm = TestRealm.withEmployer("versions-transfer");
        Api api = realm.api;
        String unit = okBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, \"validFrom\": \"2026-04-01\"}")).get("id")
                .asText();
        JsonNode staff = okBody(api.postJson("/staff",
                "{\"userId\": \"" + realm.createUser("nurse") + "\", \"orgUnitId\": \""
                + unit + "\", \"validFrom\": \"2026-04-01\"}"));
        String second = realm.legalEntity("第二法人");
        String periodOfService = staff.get("periodOfService").get("id").asText();
        String assignment = staff.get("assignment").get("id").asText();
        // The assignment changes on its own, so its version is not the one of the period of service.
        okBody(api.putJson("/assignments/" + assignment + "/details", "{\"version\": 1, \"validFrom\": \"2026-10-01\", "
                + "\"displayOrder\": 2}"));
        okBody(api.putJson("/assignments/" + assignment + "/details", "{\"version\": 2, \"validFrom\": \"2026-12-01\", "
                + "\"displayOrder\": 3}"));
        String transfer = "/periods-of-service/" + periodOfService + "/transfer";
        String body = "\"employerId\": \"" + second + "\", \"validFrom\": \"2027-04-01\"}";

        assertEquals("version.required", errorOf(400, api.postJson(transfer, "{" + body)).get("error").asText());
        assertEquals("version.conflict", errorOf(409, api.postJson(transfer, "{\"version\": 3, " + body)).get("error")
                .asText());
        // The version of the period of service is enough, though the transfer also ends the assignment.
        JsonNode moved = okBody(api.postJson(transfer, "{\"version\": 1, " + body));
        assertEquals(2, moved.get("ended").get("version").asLong());
        assertEquals(4, versionAt(api, "/assignments/" + assignment));
        assertEquals(1, moved.get("assignments").size());
        // The same request again has an old version now.
        JsonNode again = errorOf(409, api.postJson(transfer, "{\"version\": 1, " + body));
        assertEquals("2", again.get("params").get("version").asText());
    }

    @Test
    void aStoredIdOfAnotherSystemNeedsItsVersionAndANewOneNone() throws Exception {
        TestRealm realm = TestRealm.withEmployer("versions-external-ids");
        Api api = realm.api;
        String person = okBody(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Ann\"}}}")).get("id").asText();
        String payroll = "{\"resourceType\": \"PERSON\", \"resourceId\": \"" + person
                + "\", \"source\": \"payroll\", \"externalId\": \"%s\"%s}";

        assertEquals(1, okBody(api.putJson("/external-ids", payroll.formatted("X-1", ""))).get("version").asLong());
        assertEquals("version.required", errorOf(400, api.putJson("/external-ids", payroll.formatted("X-2", "")))
                .get("error").asText());
        assertEquals("version.conflict", errorOf(409, api.putJson("/external-ids",
                payroll.formatted("X-2", ", \"version\": 2"))).get("error").asText());
        assertEquals(2,
                okBody(api.putJson("/external-ids", payroll.formatted("X-2", ", \"version\": 1"))).get("version")
                .asLong());
        String delete = "/external-ids?resourceType=PERSON&resourceId=" + person + "&source=payroll";
        assertEquals("version.required", errorOf(400, api.sendDelete(delete)).get("error").asText());
        assertEquals("version.conflict", errorOf(409, api.sendDelete(delete + "&version=1")).get("error").asText());
        assertEquals(204, api.sendDelete(delete + "&version=2").statusCode());
        assertEquals("external_id.not_found",
                errorOf(404, api.sendDelete(delete + "&version=2")).get("error").asText());
    }

    @Test
    void aSecondWriteWithTheSameVersionWaitsAndFails() throws Exception {
        TestRealm realm = TestRealm.withEmployer("versions-race");
        Api api = realm.api;
        String unit = okBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2026-04-01\"}")).get("id")
                .asText();

        CompletableFuture<HttpResponse<String>> second;
        try (Connection first = KeycloakEnvironment.openConnection()) {
            // The first write holds the row of the unit, and counts up its version.
            first.setAutoCommit(false);
            updateOne(first, "update fuhito_org_unit set version = version + 1 where id = ?", unit);
            second = waitingFor(first, () -> api.putJson("/org-units/" + unit,
                    "{\"version\": 1, \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"第1病棟\"}}, \"validFrom\": \"2026-04-01\"}"));
            first.commit();
        }

        JsonNode result = errorOf(409, second.get());
        assertEquals("version.conflict", result.get("error").asText());
        assertEquals("2", result.get("params").get("version").asText());
        assertEquals("1病棟", okBody(api.sendGet("/org-units/" + unit)).get("name").asText());

        // An assignment has a row for each period, and the write locks all of them.
        String assignment = okBody(api.postJson("/staff",
                "{\"userId\": \"" + realm.createUser("nurse") + "\", \"orgUnitId\": \""
                + unit + "\", \"validFrom\": \"2026-04-01\"}")).get("assignment").get("id").asText();
        assertEquals(200, api.putJson("/assignments/" + assignment + "/end", "{\"version\": 1, \"validTo\": \"2027-04-01\"}")
                .statusCode());
    }

    @Test
    void aRowThatAnotherWriteChangedAfterTheCheckFailsWithAConflict() throws Exception {
        TestRealm realm = TestRealm.withEmployer("versions-row-race");
        Api api = realm.api;
        String person = okBody(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Ann\"}}}")).get("id").asText();
        String payroll = "{\"resourceType\": \"PERSON\", \"resourceId\": \"" + person
                + "\", \"source\": \"payroll\", \"externalId\": \"%s\"%s}";
        okBody(api.putJson("/external-ids", payroll.formatted("X-1", "")));
        String row = KeycloakEnvironment.runSql(
                "select id from fuhito_external_id where resource_id = '" + person + "'");

        CompletableFuture<HttpResponse<String>> second;
        try (Connection first = KeycloakEnvironment.openConnection()) {
            // The write reads the row before the other one commits, and finds the version that it names.
            first.setAutoCommit(false);
            updateOne(first, "update fuhito_external_id set version = version + 1 where id = ?", row);
            second = waitingFor(first,
                    () -> api.putJson("/external-ids", payroll.formatted("X-2", ", \"version\": 1")));
            first.commit();
        }

        JsonNode result = errorOf(409, second.get());
        assertEquals("version.conflict", result.get("error").asText());
        assertFalse(result.path("params").has("version"), result.toString());
        assertEquals(List.of("payroll=X-1"), Api.externalIds(okBody(api.sendGet("/people/" + person))));
    }

    @Test
    void theImportAndTheSyncNeedNoVersion() throws Exception {
        TestRealm realm = TestRealm.withEmployer("versions-import");
        Api api = realm.api;
        String unit = okBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病院\"}}, \"validFrom\": \"2026-04-01\", "
                + "\"source\": \"sheet\", \"externalId\": \"H\"}")).get("id").asText();

        okBody(api.postJson("/imports", """
                {"effectiveDate": "2027-04-01", "source": "sheet", "orgUnits": [
                  {"externalId": "H", "primaryLanguage": "ja", "names": {"ja": {"name": "総合病院"}}}
                ]}"""));
        assertEquals(2, versionAt(api, "/org-units/" + unit + "/history"));
        HttpResponse<String> csv = api.postBytes("/imports/csv/org-units?effectiveDate=2028-04-01",
                "text/csv; charset=UTF-8", ("ID,名称\r\n" + unit + ",大学病院\r\n").getBytes(StandardCharsets.UTF_8));
        assertEquals(200, csv.statusCode(), csv.body());
        assertEquals(3, versionAt(api, "/org-units/" + unit + "/history"));
        assertEquals("大学病院", okBody(api.sendGet("/org-units/" + unit + "?asOf=2028-04-01")).get("name").asText());
    }

    @Test
    void aRetryOfAWriteThatWentThroughFails() throws Exception {
        TestRealm realm = TestRealm.withEmployer("retries");
        Api api = realm.api;
        String body = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2026-04-01\", \"source\": \"hr\", "
                + "\"externalId\": \"W-1\"}";
        String unit = okBody(api.postJson("/org-units", body)).get("id").asText();

        assertEquals("external_id.taken", errorOf(409, api.postJson("/org-units", body)).get("error").asText());
        assertEquals(unit, okBody(api.sendGet("/external-ids/lookup?resourceType=ORG_UNIT&source=hr&externalId=W-1"))
                .get("resourceId").asText());
        assertEquals(1, Api.jsonBody(api.sendGet("/org-units?q=1%E7%97%85%E6%A3%9F&asOf=2026-05-01")).size());

        String periodOfService = okBody(api.postJson("/periods-of-service",
                "{\"userId\": \"" + realm.createUser("nurse")
                + "\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();
        String leave = "{\"version\": 1, \"validFrom\": \"2026-10-01\"}";
        okBody(api.postJson("/periods-of-service/" + periodOfService + "/leave", leave));

        assertEquals("version.conflict", errorOf(409, api.postJson("/periods-of-service/" + periodOfService + "/leave",
                leave))
                .get("error").asText());
        assertEquals(2, Api.jsonBody(api.sendGet("/periods-of-service/" + periodOfService)).get("terms").size());
    }
}
