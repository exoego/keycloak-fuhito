package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * A nurse of a ward until April 2030, whose reporting line and whose role over the ward ended too early by mistake.
 * The end of each moves later and goes away, and the line and the role keep their IDs.
 */
class MovedEndsIT {

    private static Api api;
    private static String ward;
    private static String periodOfService;
    private static String assignment;
    private static String head;
    private static String lead;

    @BeforeAll
    static void employTheNurse() throws Exception {
        TestRealm realm = TestRealm.withEmployer("moved-ends");
        api = realm.api;
        realm.refItem("UNIT_ROLE", "safety", "安全管理者");
        ward = createdBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": "
                + "\"1病棟\"}}, \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        head = realm.createUser("head");
        lead = realm.createUser("lead");
        JsonNode staff = createdBody(api.postJson("/staff", "{\"userId\": \"" + realm.createUser("nurse")
                + "\", \"orgUnitId\": \"" + ward + "\", \"validFrom\": \"2025-04-01\"}"));
        periodOfService = staff.get("periodOfService").get("id").asText();
        assignment = staff.get("assignment").get("id").asText();
        okBody(api.putWithVersion("/periods-of-service/" + periodOfService + "/end", "{\"validTo\": \"2030-04-01\"}"));
    }

    private static JsonNode createdBody(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static JsonNode okBody(HttpResponse<String> response) throws Exception {
        assertEquals(200, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static String errorOf(int status, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        return Api.jsonBody(response).get("error").asText();
    }

    private static JsonNode createLine(String manager, String kind, String from, String to) throws Exception {
        return createdBody(api.postJson("/reporting-lines", "{\"assignmentId\": \"" + assignment
                + "\", \"managerUserId\": \"" + manager + "\", \"kind\": \"" + kind + "\", \"validFrom\": \"" + from
                + "\"" + (to == null ? "" : ", \"validTo\": \"" + to + "\"") + "}"));
    }

    private static JsonNode createRole(String from, String to) throws Exception {
        return createdBody(api.postJson("/unit-roles", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \"" + ward + "\", \"role\": \"safety\", \"validFrom\": \"" + from + "\""
                + (to == null ? "" : ", \"validTo\": \"" + to + "\"") + "}"));
    }

    private static HttpResponse<String> endOn(String path, String date) throws Exception {
        return api.putWithVersion(path + "/end", "{\"validTo\": \"" + date + "\"}");
    }

    // The type, the operation, and the path of the entries of the change log about a resource, oldest first.
    private static List<String> entriesOf(String id) throws Exception {
        List<String> entries = new ArrayList<>();
        okBody(api.sendGet("/change-log?resourceId=" + id)).forEach(entry -> entries.add(
                entry.get("resourceType").asText() + " " + entry.get("operation").asText() + " "
                + entry.get("resourcePath").asText().replace(id, "{id}")));
        return entries;
    }

    @Test
    void theEndOfAReportingLineMovesLaterAndGoesAway() throws Exception {
        JsonNode line = createLine(head, "SOLID", "2025-04-01", "2026-04-01");
        String id = line.get("id").asText();
        String path = "/reporting-lines/" + id;

        JsonNode later = okBody(endOn(path, "2027-04-01"));
        assertEquals("2027-04-01 2", later.get("validTo").asText() + " " + later.get("version").asLong());
        assertEquals("invalid.period", errorOf(400, endOn(path, "2025-04-01")));
        assertEquals("reporting_line.outside_assignment", errorOf(409, endOn(path, "2030-04-02")));
        // With no end of its own, the line lasts as long as its assignment.
        JsonNode open = okBody(api.deleteWithVersion(path + "/end"));
        assertEquals("2030-04-01 3 " + id, open.get("validTo").asText() + " " + open.get("version").asLong() + " "
                + open.get("id").asText());
        assertEquals(open, okBody(api.sendGet(path)));

        okBody(endOn(path, "2027-04-01"));
        String next = createLine(lead, "SOLID", "2027-07-01", null).get("id").asText();
        assertEquals("reporting_line.solid_exists", errorOf(409, endOn(path, "2027-07-02")));
        HttpResponse<String> shared = api.deleteWithVersion(path + "/end");
        assertEquals("reporting_line.solid_exists", errorOf(409, shared));
        assertEquals(next, Api.jsonBody(shared).get("params").get("lineId").asText());
        assertEquals("2027-07-01", okBody(endOn(path, "2027-07-01")).get("validTo").asText());
        // A dotted line can share its dates with a solid line.
        String dotted = createLine(lead, "DOTTED", "2025-04-01", "2026-04-01").get("id").asText();
        assertEquals("2030-04-01", okBody(api.deleteWithVersion("/reporting-lines/" + dotted + "/end"))
                .get("validTo").asText());

        assertEquals("version.required", errorOf(400, api.sendDelete(path + "/end")));
        assertEquals("version.conflict", errorOf(409, api.sendDelete(path + "/end?version=1")));
        assertEquals("reporting_line.not_found", errorOf(404, api.sendDelete("/reporting-lines/none/end?version=1")));
        assertEquals(List.of("FUHITO_REPORTING_LINE CREATE fuhito/reporting-lines/{id}",
                "FUHITO_REPORTING_LINE UPDATE fuhito/reporting-lines/{id}/end",
                "FUHITO_REPORTING_LINE UPDATE fuhito/reporting-lines/{id}/end",
                "FUHITO_REPORTING_LINE UPDATE fuhito/reporting-lines/{id}/end",
                "FUHITO_REPORTING_LINE UPDATE fuhito/reporting-lines/{id}/end"), entriesOf(id));
    }

    @Test
    void theEndOfARoleOverAnOrgUnitMovesLaterAndGoesAway() throws Exception {
        JsonNode role = createRole("2025-04-01", "2026-04-01");
        String id = role.get("id").asText();
        String path = "/unit-roles/" + id;

        JsonNode later = okBody(endOn(path, "2027-04-01"));
        assertEquals("2027-04-01 2", later.get("validTo").asText() + " " + later.get("version").asLong());
        assertEquals("invalid.period", errorOf(400, endOn(path, "2025-04-01")));
        assertEquals("unit_role.outside_period_of_service", errorOf(409, endOn(path, "2030-04-02")));
        // With no end of its own, the role lasts as long as its period of service.
        JsonNode open = okBody(api.deleteWithVersion(path + "/end"));
        assertEquals("2030-04-01 3 " + id, open.get("validTo").asText() + " " + open.get("version").asLong() + " "
                + open.get("id").asText());
        assertEquals(open, okBody(api.sendGet(path)));

        okBody(endOn(path, "2027-04-01"));
        String next = createRole("2027-07-01", null).get("id").asText();
        assertEquals("unit_role.overlap", errorOf(409, endOn(path, "2027-07-02")));
        HttpResponse<String> shared = api.deleteWithVersion(path + "/end");
        assertEquals("unit_role.overlap", errorOf(409, shared));
        assertEquals(next, Api.jsonBody(shared).get("params").get("id").asText());
        assertEquals("2027-07-01", okBody(endOn(path, "2027-07-01")).get("validTo").asText());

        assertEquals("version.required", errorOf(400, api.sendDelete(path + "/end")));
        assertEquals("version.conflict", errorOf(409, api.sendDelete(path + "/end?version=1")));
        assertEquals("unit_role.not_found", errorOf(404, api.sendDelete("/unit-roles/none/end?version=1")));
        assertEquals(List.of("FUHITO_UNIT_ROLE CREATE fuhito/unit-roles/{id}",
                "FUHITO_UNIT_ROLE UPDATE fuhito/unit-roles/{id}/end",
                "FUHITO_UNIT_ROLE UPDATE fuhito/unit-roles/{id}/end",
                "FUHITO_UNIT_ROLE UPDATE fuhito/unit-roles/{id}/end",
                "FUHITO_UNIT_ROLE UPDATE fuhito/unit-roles/{id}/end"), entriesOf(id));
    }

    @Test
    void aRoleCannotLastLongerThanItsOrgUnit() throws Exception {
        TestRealm realm = TestRealm.withEmployer("moved-ends-unit");
        realm.refItem("UNIT_ROLE", "safety", "安全管理者");
        String team = createdBody(realm.api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": "
                + "{\"ja\": {\"name\": \"班\"}}, \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        String service = createdBody(realm.api.postJson("/periods-of-service", "{\"userId\": \""
                + realm.createUser("nurse") + "\", \"validFrom\": \"2025-04-01\"}")).get("id").asText();
        String path = "/unit-roles/" + createdBody(realm.api.postJson("/unit-roles", "{\"periodOfServiceId\": \""
                + service + "\", \"orgUnitId\": \"" + team + "\", \"role\": \"safety\", \"validFrom\": \"2025-04-01\", "
                + "\"validTo\": \"2026-04-01\"}")).get("id").asText();
        okBody(realm.api.putWithVersion("/org-units/" + team + "/end", "{\"validTo\": \"2028-04-01\"}"));

        assertEquals("unit_role.org_unit_not_valid", errorOf(409, realm.api.putWithVersion(path + "/end",
                "{\"validTo\": \"2028-04-02\"}")));
        assertEquals("unit_role.org_unit_not_valid", errorOf(409, realm.api.deleteWithVersion(path + "/end")));
        JsonNode last = okBody(realm.api.putWithVersion(path + "/end", "{\"validTo\": \"2028-04-01\"}"));
        assertEquals("2028-04-01", last.get("validTo").asText());
        assertFalse(okBody(realm.api.sendGet(path)).get("validTo").isNull());
    }
}
