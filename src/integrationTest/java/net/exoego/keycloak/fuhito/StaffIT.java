package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A small clinic with one org unit.
 */
class StaffIT {

    private static TestRealm realm;
    private static Api api;
    private static String clinic;

    @BeforeAll
    static void createTheClinic() throws Exception {
        realm = TestRealm.withEmployer("staff");
        api = realm.api;
        clinic = Api.jsonBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"ホゲホゲ診療所\"}}, \"validFrom\": \"2026-04-01\"}"))
                .get("id").asText();
        realm.refItem("OCCUPATION", "nurse", "看護師");
        realm.refItem("EMPLOYMENT_TYPE", "part-time", "非常勤");
        realm.refItem("LEAVE_REASON", "parental", "育児休業");
    }

    @Test
    void addsAPersonWithOnlyAUserAUnitAndADate() throws Exception {
        String user = realm.createUser("receptionist");

        HttpResponse<String> response = api.postJson("/staff",
                "{\"userId\": \"" + user + "\", \"orgUnitId\": \"" + clinic
                + "\", \"validFrom\": \"2026-04-01\"}");

        assertEquals(201, response.statusCode(), response.body());
        JsonNode periodOfService = Api.jsonBody(response).get("periodOfService");
        JsonNode assignment = Api.jsonBody(response).get("assignment");
        assertEquals(user, periodOfService.get("userId").asText());
        assertEquals("ACTIVE", periodOfService.get("terms").get(0).get("status").asText());
        assertEquals(periodOfService.get("id").asText(), assignment.get("periodOfServiceId").asText());
        assertEquals(clinic, assignment.get("orgUnitId").asText());
        assertTrue(assignment.get("periods").get(0).get("primary").asBoolean());
        assertFalse(assignment.has("validTo"));
        assertFalse(Api.jsonBody(response).has("userId"));
        assertEquals(periodOfService,
                Api.jsonBody(api.sendGet("/periods-of-service/" + periodOfService.get("id").asText())));
        assertEquals(assignment, Api.jsonBody(api.sendGet("/assignments/" + assignment.get("id").asText())));
    }

    @Test
    void promotesAPersonInOneWrite() throws Exception {
        realm.refItem("GRADE", "g1", "1級");
        realm.refItem("GRADE", "g2", "2級");
        realm.refItem("JOB_TITLE", "chief", "主任");
        String user = realm.createUser("promoted-nurse");
        JsonNode staff = Api.jsonBody(api.postJson("/staff", "{\"userId\": \"" + user + "\", \"orgUnitId\": \"" + clinic
                + "\", \"validFrom\": \"2026-04-01\", \"employmentType\": \"part-time\", \"workPercent\": 50, "
                + "\"grade\": \"g1\", \"occupation\": \"nurse\"}"));
        String periodOfServiceId = staff.get("periodOfService").get("id").asText();
        String assignmentId = staff.get("assignment").get("id").asText();

        HttpResponse<String> response = api.postWithVersion("/periods-of-service/" + periodOfServiceId + "/promotion",
                "{\"validFrom\": \"2026-10-01\", \"grade\": \"g2\", \"jobTitle\": \"chief\", \"head\": true}");

        assertEquals(200, response.statusCode(), response.body());
        JsonNode terms = Api.jsonBody(response).get("periodOfService").get("terms");
        assertEquals(2, terms.size());
        assertEquals("g2", terms.get(1).get("grade").asText());
        assertEquals("2026-10-01", terms.get(1).get("validFrom").asText());
        // What the request did not name stays.
        assertEquals("part-time", terms.get(1).get("employmentType").asText());
        assertEquals(50, terms.get(1).get("workPercent").asInt());
        JsonNode periods = Api.jsonBody(response).get("assignment").get("periods");
        assertEquals(assignmentId, Api.jsonBody(response).get("assignment").get("id").asText());
        assertEquals("chief", periods.get(1).get("jobTitle").asText());
        assertEquals("nurse", periods.get(1).get("occupation").asText());
        assertTrue(periods.get(1).get("head").asBoolean());
        assertTrue(periods.get(1).get("primary").asBoolean());
        assertFalse(periods.get(0).has("jobTitle"));
        assertEquals(Api.jsonBody(response).get("periodOfService"), Api.jsonBody(api.sendGet("/periods-of-service/"
                + periodOfServiceId)));
        assertEquals("fuhito/periods-of-service/" + periodOfServiceId + "/promotion", Api.jsonBody(api.sendGet(
                "/change-log?resourceType=FUHITO_PERIOD_OF_SERVICE&resourceId=" + periodOfServiceId)).get(1).get(
                "resourcePath")
                .asText());

        // A bad job title undoes the good grade of the same request.
        HttpResponse<String> bad = api.postWithVersion("/periods-of-service/" + periodOfServiceId + "/promotion",
                "{\"validFrom\": \"2027-04-01\", \"grade\": \"g1\", \"jobTitle\": \"nope\"}");
        assertEquals(400, bad.statusCode(), bad.body());
        assertEquals("ref_item.unknown", Api.jsonBody(bad).get("error").asText());
        assertEquals(2, Api.jsonBody(api.sendGet("/periods-of-service/" + periodOfServiceId)).get("terms").size());
        HttpResponse<String> empty = api.postWithVersion("/periods-of-service/" + periodOfServiceId + "/promotion",
                "{\"validFrom\": \"2027-04-01\"}");
        assertEquals(400, empty.statusCode(), empty.body());
        assertEquals("period_of_service.promotion_empty", Api.jsonBody(empty).get("error").asText());
    }

    @Test
    void aLeaveAndAReturnChangeOnlyTheStatus() throws Exception {
        String user = realm.createUser("nurse-on-leave");
        String periodOfServiceId = Api.jsonBody(api.postJson("/staff",
                "{\"userId\": \"" + user + "\", \"orgUnitId\": \""
                + clinic
                + "\", \"validFrom\": \"2026-04-01\", \"employmentType\": \"part-time\", \"workPercent\": 50}"))
                .get("periodOfService").get("id").asText();

        HttpResponse<String> leave = api.postWithVersion("/periods-of-service/" + periodOfServiceId + "/leave",
                "{\"validFrom\": \"2026-10-01\", \"validTo\": \"2027-04-01\", \"reason\": \"parental\"}");

        assertEquals(200, leave.statusCode(), leave.body());
        JsonNode terms = Api.jsonBody(leave).get("terms");
        assertEquals(java.util.List.of("ACTIVE", "ON_LEAVE", "ACTIVE"), terms.findValuesAsText("status"));
        assertEquals(java.util.List.of("parental"), terms.findValuesAsText("leaveReason"));
        assertEquals("parental", terms.get(1).get("leaveReason").asText());
        assertEquals(java.util.List.of("2026-04-01", "2026-10-01", "2027-04-01"), terms.findValuesAsText("validFrom"));
        assertEquals(java.util.List.of("part-time", "part-time", "part-time"), terms.findValuesAsText("employmentType"));
        assertEquals(50, terms.get(1).get("workPercent").asInt());

        // The person comes back early.
        HttpResponse<String> back = api.postWithVersion("/periods-of-service/" + periodOfServiceId + "/return",
                "{\"validFrom\": \"2027-01-01\"}");
        assertEquals(200, back.statusCode(), back.body());
        assertEquals(java.util.List.of("ACTIVE", "ON_LEAVE", "ACTIVE", "ACTIVE"),
                Api.jsonBody(back).get("terms").findValuesAsText("status"));
        assertEquals(Api.jsonBody(back), Api.jsonBody(api.sendGet("/periods-of-service/" + periodOfServiceId)));
        assertEquals(java.util.List.of("fuhito/periods-of-service/" + periodOfServiceId, "fuhito/periods-of-service/"
                + periodOfServiceId
                + "/leave", "fuhito/periods-of-service/" + periodOfServiceId + "/return"), Api.jsonBody(api.sendGet(
                "/change-log?resourceType=FUHITO_PERIOD_OF_SERVICE&resourceId=" + periodOfServiceId))
                .findValuesAsText("resourcePath"));

        HttpResponse<String> notOnLeave = api.postWithVersion("/periods-of-service/" + periodOfServiceId + "/return",
                "{\"validFrom\": \"2027-02-01\"}");
        assertEquals(409, notOnLeave.statusCode(), notOnLeave.body());
        assertEquals("period_of_service.not_on_leave", Api.jsonBody(notOnLeave).get("error").asText());
        HttpResponse<String> stored = api.postWithVersion("/periods-of-service/" + periodOfServiceId + "/leave",
                "{\"validFrom\": \"2026-05-01\"}");
        assertEquals(409, stored.statusCode(), stored.body());
        assertEquals("period_of_service.terms_change_stored", Api.jsonBody(stored).get("error").asText());
    }

    @Test
    void addsAPartTimeNurseForOneYear() throws Exception {
        String user = realm.createUser("part-time-nurse");

        JsonNode staff = Api.jsonBody(api.postJson("/staff", "{\"userId\": \"" + user + "\", \"orgUnitId\": \"" + clinic
                + "\", \"validFrom\": \"2026-04-01\", \"validTo\": \"2027-04-01\", \"staffNumber\": \"N-001\", "
                + "\"employmentType\": \"part-time\", \"workPercent\": 50, \"occupation\": \"nurse\", "
                + "\"head\": true, \"primary\": false}"));

        assertEquals("2027-04-01", staff.get("periodOfService").get("validTo").asText());
        assertEquals("N-001", staff.get("periodOfService").get("staffNumber").asText());
        assertEquals("part-time", staff.get("periodOfService").get("terms").get(0).get("employmentType").asText());
        assertEquals("50", staff.get("periodOfService").get("terms").get(0).get("workPercent").asText());
        assertEquals("2027-04-01", staff.get("assignment").get("validTo").asText());
        JsonNode details = staff.get("assignment").get("periods").get(0);
        assertEquals("nurse", details.get("occupation").asText());
        assertTrue(details.get("head").asBoolean());
        assertFalse(details.get("primary").asBoolean());
    }

    @Test
    void aFailedAssignmentWritesNoPeriodOfService() throws Exception {
        String user = realm.createUser("nobody");
        String count = "select count(*) from fuhito_period_of_service e join fuhito_person p on p.id = e.person_id"
                + " where p.user_id = '" + user + "'";
        String start = "{\"userId\": \"" + user + "\", \"validFrom\": \"2026-04-01\"";

        assertEquals(400, api.postJson("/staff", start + ", \"orgUnitId\": \"no-such-unit\"}").statusCode());
        assertEquals(400, api.postJson("/staff", start + ", \"orgUnitId\": \"" + clinic + "\", \"occupation\": \"nope\"}").statusCode());
        assertEquals(400, api.postJson("/staff", start + "}").statusCode());
        // The clinic starts on 2026-04-01, so an earlier assignment is rejected after the period of service was
        // started.
        assertEquals(409, api.postJson("/staff", "{\"userId\": \"" + user + "\", \"orgUnitId\": \"" + clinic
                + "\", \"validFrom\": \"2026-03-01\"}").statusCode());

        assertEquals("0", KeycloakEnvironment.runSql(count));
    }

    @Test
    void theFirstAssignmentNeedNotBeThePrimaryOne() throws Exception {
        String user = realm.createUser("helper");

        HttpResponse<String> response = api.postJson("/staff",
                "{\"userId\": \"" + user + "\", \"orgUnitId\": \"" + clinic
                + "\", \"validFrom\": \"2026-04-01\", \"primary\": false}");

        assertEquals(201, response.statusCode(), response.body());
        assertFalse(Api.jsonBody(response).get("assignment").get("periods").get(0).get("primary").asBoolean());
        HttpResponse<String> said = api.postJson("/staff", "{\"userId\": \"" + realm.createUser("main-helper")
                + "\", \"orgUnitId\": \"" + clinic + "\", \"validFrom\": \"2026-04-01\", \"primary\": true}");
        assertTrue(Api.jsonBody(said).get("assignment").get("periods").get(0).get("primary").asBoolean());
    }
}
