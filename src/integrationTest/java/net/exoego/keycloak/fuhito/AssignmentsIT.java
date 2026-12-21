package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreIds.uuidOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A physician who works in two hospitals of one corporation and sits on a committee.
 */
class AssignmentsIT {

    private static TestRealm realm;
    private static TestRealm otherRealm;
    private static Api api;
    private static String physician;
    private static String periodOfService;
    private static String xMedicine;
    private static String ySurgery;
    private static String committee;
    private static String directorId;

    @BeforeAll
    static void createTheOrganization() throws Exception {
        realm = TestRealm.withEmployer("assignments");
        otherRealm = TestRealm.withEmployer("assignments");
        api = realm.api;
        physician = realm.createUser("physician");
        periodOfService = createdId(api.postJson("/periods-of-service", "{\"userId\": \"" + physician
                + "\", \"validFrom\": \"2026-04-01\"}"));
        String xHospital = createUnit("X病院", null);
        String yHospital = createUnit("Y病院", null);
        xMedicine = createUnit("内科", xHospital);
        ySurgery = createUnit("外科", yHospital);
        committee = createUnit("医療安全委員会", xHospital);
        realm.refItem("JOB_TITLE", "staff", "医員");
        directorId = realm.refItem("JOB_TITLE", "director", "部長");
        realm.refItem("JOB_TITLE", "chair", "委員長");
        realm.refItem("OCCUPATION", "physician", "医師");
        realm.refItem("ASSIGNMENT_KIND", "regular", "通常");
    }

    private static String createUnit(String name, String parentId) throws Exception {
        String parent = parentId == null ? "" : ", \"parentId\": \"" + parentId + "\"";
        return createdId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name + "\"}}" + parent + ", \"validFrom\": \"2026-04-01\"}"));
    }

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static String assignmentBody(String orgUnitId, String more) {
        return "{\"periodOfServiceId\": \"" + periodOfService + "\", \"orgUnitId\": \"" + orgUnitId
                + "\", \"validFrom\": \"2026-04-01\"" + more + "}";
    }

    // The org unit of each entry, and not the ones in endedOnStart.
    private static List<String> orgUnits(JsonNode list) {
        List<String> ids = new ArrayList<>();
        list.forEach(entry -> ids.add(entry.get("orgUnitId").asText()));
        return ids;
    }

    private static String errorOf(int status, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        return Api.jsonBody(response).get("error").asText();
    }

    @Test
    void aPhysicianHoldsThreeAssignmentsAtOnceInTwoHospitals() throws Exception {
        realm.defineAttribute("ASSIGNMENT", "外来", "STRING");
        HttpResponse<String> main = api.postJson("/assignments", assignmentBody(xMedicine, ", \"jobTitle\": \"staff\", "
                + "\"occupation\": \"physician\", \"kind\": \"regular\", \"primary\": true, \"allocationPercent\": 60, "
                + "\"displayOrder\": 2, \"attributes\": {\"外来\": \"月水金\"}, \"externalId\": \"A-1\", \"source\": \"hr\""));
        assertEquals(201, main.statusCode(), main.body());
        JsonNode first = Api.jsonBody(main);
        String second = createdId(api.postJson("/assignments", assignmentBody(ySurgery, ", \"occupation\": \"physician\", \"allocationPercent\": 30")));
        String third = createdId(api.postJson("/assignments", assignmentBody(committee, ", \"jobTitle\": \"chair\", \"head\": true, \"allocationPercent\": 10")));

        assertEquals(periodOfService, first.get("periodOfServiceId").asText());
        assertEquals(physician, first.get("userId").asText());
        assertEquals(xMedicine, first.get("orgUnitId").asText());
        assertEquals("2026-04-01", first.get("validFrom").asText());
        assertFalse(first.has("validTo"));
        assertEquals(List.of("hr=A-1"), Api.externalIds(first));
        assertFalse(first.has("externalId"));
        JsonNode details = first.get("periods").get(0);
        assertEquals("staff", details.get("jobTitle").asText());
        assertEquals("physician", details.get("occupation").asText());
        assertEquals("regular", details.get("kind").asText());
        assertTrue(details.get("primary").asBoolean());
        assertFalse(details.get("head").asBoolean());
        assertEquals("60", details.get("allocationPercent").asText());
        assertEquals(2, details.get("displayOrder").asInt());
        assertEquals("月水金", details.get("attributes").get("外来").asText());
        assertEquals(first, Api.jsonBody(api.sendGet("/assignments/" + first.get("id").asText())));

        JsonNode chair = Api.jsonBody(api.sendGet("/assignments/" + third)).get("periods").get(0);
        assertTrue(chair.get("head").asBoolean());
        assertFalse(chair.get("primary").asBoolean());
        assertEquals(ySurgery, Api.jsonBody(api.sendGet("/assignments/" + second)).get("orgUnitId").asText());
    }

    @Test
    void changesAJobTitleOnADateAndEndsTheAssignment() throws Exception {
        String id = createdId(api.postJson("/assignments", assignmentBody(xMedicine, ", \"jobTitle\": \"staff\"")));

        HttpResponse<String> response = api.putWithVersion("/assignments/" + id + "/details",
                "{\"validFrom\": \"2027-04-01\", \"jobTitle\": \"director\", \"head\": true}");
        assertEquals(200, response.statusCode(), response.body());
        JsonNode changed = Api.jsonBody(response);
        assertEquals(id, changed.get("id").asText());
        assertEquals(List.of("staff", "director"), changed.get("periods").findValuesAsText("jobTitle"));
        assertEquals("2027-04-01", changed.get("periods").get(0).get("validTo").asText());
        assertTrue(changed.get("periods").get(1).get("head").asBoolean());

        JsonNode ended = Api.jsonBody(api.putWithVersion("/assignments/" + id + "/end",
                "{\"validTo\": \"2028-04-01\"}"));
        assertEquals("2028-04-01", ended.get("validTo").asText());
        assertEquals("2028-04-01", ended.get("periods").get(1).get("validTo").asText());
        assertEquals(ended, Api.jsonBody(api.sendGet("/assignments/" + id)));
        // The end can move later, and it can be removed.
        assertEquals("2029-04-01", Api.jsonBody(api.putWithVersion("/assignments/" + id + "/end", "{\"validTo\": \"2029-04-01\"}")).get("validTo").asText());
        HttpResponse<String> reopened = api.deleteWithVersion("/assignments/" + id + "/end");
        assertEquals(200, reopened.statusCode(), reopened.body());
        assertFalse(Api.jsonBody(reopened).has("validTo"));
        assertEquals("assignment.later_changes_exist", errorOf(409, api.putWithVersion("/assignments/" + id + "/end", "{\"validTo\": \"2027-01-01\"}")));
        assertEquals("ref_item.in_use", errorOf(409, api.deleteWithVersion("/ref-items/" + directorId)));
    }

    // A move keeps the primary flag, so the old assignment cannot hold on beside the new one.
    @Test
    void anEndCannotOpenAgainAPrimaryAssignmentThatAMoveEnded() throws Exception {
        String nurse = realm.createUser("nurse-" + System.nanoTime());
        String nursePeriodOfService = createdId(api.postJson("/periods-of-service", "{\"userId\": \"" + nurse
                + "\", \"validFrom\": \"2026-04-01\"}"));
        String old = createdId(api.postJson("/assignments", "{\"periodOfServiceId\": \"" + nursePeriodOfService
                + "\", \"primary\": true, "
                + "\"orgUnitId\": \"" + createUnit("移転前の課", null) + "\", \"validFrom\": \"2026-04-01\"}"));
        HttpResponse<String> move = api.postWithVersion("/assignments/" + old + "/move",
                "{\"orgUnitId\": \"" + createUnit("移転先の課", null) + "\", \"validFrom\": \"2027-04-01\"}");
        assertEquals(201, move.statusCode(), move.body());
        String next = Api.jsonBody(move).get("started").get("id").asText();
        String end = "/assignments/" + old + "/end";

        HttpResponse<String> later = api.putWithVersion(end, "{\"validTo\": \"2027-10-01\"}");
        assertEquals("assignment.primary_exists", errorOf(409, later));
        assertEquals(next, Api.jsonBody(later).get("params").get("assignmentId").asText());
        assertEquals("assignment.primary_exists", errorOf(409, api.deleteWithVersion(end)));
        assertEquals("2027-04-01", Api.jsonBody(api.sendGet("/assignments/" + old)).get("validTo").asText());

        // An end before the start of the new assignment leaves a gap, which is fine. So is an end on that start.
        assertEquals("2027-03-01", Api.jsonBody(api.putWithVersion(end, "{\"validTo\": \"2027-03-01\"}"))
                .get("validTo").asText());
        assertEquals("2027-04-01", Api.jsonBody(api.putWithVersion(end, "{\"validTo\": \"2027-04-01\"}"))
                .get("validTo").asText());
    }

    @Test
    void aPeriodOfServiceHasOnePrimaryAssignmentAtATime() throws Exception {
        String nurse = realm.createUser("nurse-" + System.nanoTime());
        String nursePeriodOfService = createdId(api.postJson("/periods-of-service", "{\"userId\": \"" + nurse
                + "\", \"validFrom\": \"2026-04-01\"}"));
        String start = "{\"periodOfServiceId\": \"" + nursePeriodOfService + "\", \"primary\": true, \"orgUnitId\": \"";
        String old = createdId(api.postJson("/assignments", start + xMedicine + "\", \"validFrom\": \"2026-04-01\"}"));

        HttpResponse<String> rejected = api.postJson("/assignments", start + ySurgery + "\", \"validFrom\": \"2027-04-01\"}");
        assertEquals("assignment.primary_exists", errorOf(409, rejected));
        assertEquals(old, Api.jsonBody(rejected).get("params").get("assignmentId").asText());

        String now = createdId(api.postJson("/assignments", start + ySurgery + "\", \"validFrom\": \"2027-04-01\", \"switchPrimary\": true}"));

        JsonNode oldPeriods = Api.jsonBody(api.sendGet("/assignments/" + old)).get("periods");
        assertEquals(List.of("true", "false"), oldPeriods.findValuesAsText("primary"));
        assertEquals("2027-04-01", oldPeriods.get(1).get("validFrom").asText());
        assertFalse(oldPeriods.get(0).has("switchPrimary"));
        assertEquals(List.of("true"), Api.jsonBody(api.sendGet("/assignments/" + now)).get("periods").findValuesAsText("primary"));

        // The old assignment takes the flag back from 2028 with a change of its details.
        assertEquals("assignment.primary_exists", errorOf(409, api.putWithVersion("/assignments/" + old + "/details",
                "{\"validFrom\": \"2028-04-01\", \"primary\": true}")));
        assertEquals(200, api.putWithVersion("/assignments/" + old + "/details",
                "{\"validFrom\": \"2028-04-01\", \"primary\": true, \"switchPrimary\": true}").statusCode());
        assertEquals(List.of("true", "false", "true"),
                Api.jsonBody(api.sendGet("/assignments/" + old)).get("periods").findValuesAsText("primary"));
        assertEquals(List.of("true", "false"),
                Api.jsonBody(api.sendGet("/assignments/" + now)).get("periods").findValuesAsText("primary"));
    }

    // This row goes around the application, as a bug in it would.
    @Test
    void theDatabaseRejectsTwoPrimaryAssignmentsOnTheSameDates() throws Exception {
        String nurse = realm.createUser("nurse-" + System.nanoTime());
        String nursePeriodOfService = createdId(api.postJson("/periods-of-service", "{\"userId\": \"" + nurse
                + "\", \"validFrom\": \"2026-04-01\"}"));
        createdId(api.postJson("/assignments", "{\"periodOfServiceId\": \"" + nursePeriodOfService
                + "\", \"primary\": true, \"orgUnitId\": \"" + xMedicine + "\", \"validFrom\": \"2026-04-01\"}"));
        for (String id : List.of("sql-assignment-1", "sql-assignment-2")) {
            KeycloakEnvironment.runSql("insert into fuhito_assignment_version (id, realm_id) values ('" + id + "', '"
                    + realm.realmId() + "')");
        }
        String insert = "insert into fuhito_assignment (id, realm_id, assignment_id, period_of_service_id, org_unit_id,"
                + " valid_from, is_primary, attributes) values ('%s', '" + realm.realmId() + "', '%s', '"
                + nursePeriodOfService + "', '" + ySurgery + "', '2027-04-01', %s, '{}')";

        assertTrue(KeycloakEnvironment.sqlError(String.format(insert, "sql-row-1", "sql-assignment-1", "true"))
                .contains("ex_fuhito_assignment_primary"));
        KeycloakEnvironment.runSql(String.format(insert, "sql-row-2", "sql-assignment-2", "false"));
    }

    @Test
    void anOrgUnitWithAssignmentsCannotEndBeforeThem() throws Exception {
        String unit = createUnit("統合予定の課", null);
        String first = createdId(api.postJson("/assignments", assignmentBody(unit, "")));
        createdId(api.postJson("/assignments", assignmentBody(unit, ", \"validTo\": \"2027-04-01\"")));

        HttpResponse<String> rejected = api.putWithVersion("/org-units/" + unit + "/end", "{\"validTo\": \"2027-01-01\"}");
        assertEquals("org_unit.has_assignments", errorOf(409, rejected));
        assertEquals("2", Api.jsonBody(rejected).get("params").get("count").asText());
        assertEquals("1",
                Api.jsonBody(api.putWithVersion("/org-units/" + unit + "/end", "{\"validTo\": \"2027-04-01\"}"))
                .get("params").get("count").asText());

        // Once the last assignment ends on the date, the unit can end on it.
        assertEquals(200, api.putWithVersion("/assignments/" + first + "/end", "{\"validTo\": \"2027-04-01\"}").statusCode());
        assertEquals(200, api.putWithVersion("/org-units/" + unit + "/end", "{\"validTo\": \"2027-04-01\"}").statusCode());
    }

    @Test
    void rejectsBadRequests() throws Exception {
        String id = createdId(api.postJson("/assignments", assignmentBody(xMedicine, "")));
        String closing = createUnit("閉鎖予定", null);
        assertEquals(200, api.putWithVersion("/org-units/" + closing + "/end", "{\"validTo\": \"2027-04-01\"}").statusCode());

        assertEquals("assignment.period_of_service_unknown", errorOf(400, api.postJson("/assignments",
                "{\"periodOfServiceId\": \"" + uuidOf("nope") + "\", \"orgUnitId\": \"" + xMedicine
                + "\", \"validFrom\": \"2026-04-01\"}")));
        assertEquals("assignment.org_unit_unknown",
                errorOf(400, api.postJson("/assignments", assignmentBody(uuidOf("nope"), ""))));
        // An ID in another form than the extension makes names nothing, and the body is not read.
        assertEquals("invalid.id", errorOf(400, api.postJson("/assignments", assignmentBody("nope", ""))));
        assertEquals("assignment.org_unit_not_valid",
                errorOf(409, api.postJson("/assignments", assignmentBody(closing, ""))));
        assertEquals(201,
                api.postJson("/assignments", assignmentBody(closing, ", \"validTo\": \"2027-04-01\"")).statusCode());
        assertEquals("assignment.outside_period_of_service", errorOf(409, api.postJson("/assignments",
                "{\"periodOfServiceId\": \"" + periodOfService + "\", \"orgUnitId\": \"" + xMedicine
                + "\", \"validFrom\": \"2026-03-31\"}")));
        assertEquals("ref_item.unknown", errorOf(400, api.postJson("/assignments", assignmentBody(xMedicine, ", \"jobTitle\": \"physician\""))));
        assertEquals("invalid.percent", errorOf(400, api.postJson("/assignments", assignmentBody(xMedicine, ", \"allocationPercent\": 0"))));
        for (String field : List.of("jobTitle", "occupation", "kind")) {
            HttpResponse<String> malformed = api.postJson("/assignments",
                    assignmentBody(xMedicine, ", \"" + field + "\": \"a b\""));
            assertEquals("invalid.code", errorOf(400, malformed), field);
            assertEquals(field, Api.jsonBody(malformed).get("params").get("field").asText());
        }
        assertEquals("invalid.code", errorOf(400, api.sendGet("/assignments?jobTitle=a%20b")));
        assertEquals("invalid.required", errorOf(400, api.postJson("/assignments", "{\"periodOfServiceId\": \""
                + periodOfService + "\"}")));
        assertEquals("assignment.not_valid_on", errorOf(404, api.putWithVersion("/assignments/" + id + "/details", "{\"validFrom\": \"2026-03-31\"}")));
        assertEquals("assignment.not_found", errorOf(404, otherRealm.api.sendGet("/assignments/" + id)));
        assertEquals("assignment.not_found", errorOf(404, otherRealm.api.putWithVersion("/assignments/" + id + "/end", "{\"validTo\": \"2027-04-01\"}")));
        assertEquals("assignment.period_of_service_unknown", errorOf(400, otherRealm.api.postJson("/assignments",
                assignmentBody(xMedicine, ""))));
    }

    @Test
    void anEmptyTextFailsInEveryWriteOfAnAssignment() throws Exception {
        for (String field : List.of("jobTitle", "occupation", "kind", "workLocation", "costCenter", "validTo")) {
            HttpResponse<String> response = api.postJson("/assignments",
                    assignmentBody(xMedicine, ", \"" + field + "\": \" \""));
            assertEquals("invalid.blank", errorOf(400, response), field);
            assertEquals(field, Api.jsonBody(response).get("params").get("field").asText());
        }
        String id = createdId(api.postJson("/assignments", assignmentBody(createUnit("空のテキスト", null),
                ", \"jobTitle\": \"staff\", \"validTo\": \"2027-01-01\"")));
        String path = "/assignments/" + id;
        HttpResponse<String> details = api.putWithVersion(path + "/details",
                "{\"validFrom\": \"2026-10-01\", \"jobTitle\": \"\"}");
        assertEquals("invalid.blank", errorOf(400, details));
        assertEquals("jobTitle", Api.jsonBody(details).get("params").get("field").asText());
        assertEquals("invalid.blank", errorOf(400, api.postWithVersion(path + "/move",
                "{\"orgUnitId\": \"" + xMedicine + "\", \"validFrom\": \"2026-10-01\", \"costCenter\": \"\"}")));
        assertEquals("invalid.blank", errorOf(400, api.putWithVersion(path + "/end", "{\"validTo\": \"\"}")));
        JsonNode kept = Api.jsonBody(api.sendGet(path));
        assertEquals(1, kept.get("periods").size());
        assertEquals("staff", kept.get("periods").get(0).get("jobTitle").asText());
        assertEquals("2027-01-01", kept.get("validTo").asText());
    }

    @Test
    void anEmptyListFailsInTheAttributesOfAnAssignment() throws Exception {
        realm.textList("ASSIGNMENT", "shifts");
        String ward = createUnit("空のリスト", null);
        HttpResponse<String> add = api.postJson("/assignments",
                assignmentBody(ward, ", \"attributes\": {\"shifts\": []}"));
        assertEquals("invalid.blank", errorOf(400, add));
        assertEquals("attributes.shifts", Api.jsonBody(add).get("params").get("field").asText());

        String path = "/assignments/" + createdId(api.postJson("/assignments", assignmentBody(ward, ", \"attributes\": {\"shifts\": [\"night\"]}")));
        HttpResponse<String> details = api.putWithVersion(path + "/details",
                "{\"validFrom\": \"2026-10-01\", \"attributes\": {\"shifts\": []}}");
        assertEquals("invalid.blank", errorOf(400, details));
        assertEquals("attributes.shifts", Api.jsonBody(details).get("params").get("field").asText());
        JsonNode kept = Api.jsonBody(api.sendGet(path));
        assertEquals(1, kept.get("periods").size());
        assertEquals("night", kept.get("periods").get(0).get("attributes").get("shifts").get(0).asText());
    }

    @Test
    void aMoveTakesAPersonToAnotherOrgUnitInOneWrite() throws Exception {
        TestRealm scratch = TestRealm.withEmployer("assignments-move");
        Api scratchApi = scratch.api;
        scratch.refItem("JOB_TITLE", "staff", "医員");
        scratch.refItem("JOB_TITLE", "director", "部長");
        String medicine = createdId(scratchApi.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"内科\"}}, \"validFrom\": \"2020-04-01\"}"));
        String surgery = createdId(scratchApi.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"外科\"}}, \"validFrom\": \"2020-04-01\"}"));
        String doctor = scratch.createUser("doctor");
        JsonNode hired = Api.jsonBody(scratchApi.postJson("/staff", "{\"userId\": \"" + doctor + "\", \"orgUnitId\": \"" + medicine
                + "\", \"jobTitle\": \"staff\", \"validFrom\": \"2020-04-01\"}"));
        String old = hired.get("assignment").get("id").asText();

        assertEquals("assignment.same_org_unit", errorOf(400, scratchApi.postWithVersion("/assignments/" + old + "/move",
                "{\"orgUnitId\": \"" + medicine + "\", \"validFrom\": \"2027-04-01\"}")));
        assertEquals("assignment.not_valid_on", errorOf(404, scratchApi.postWithVersion("/assignments/" + old + "/move",
                "{\"orgUnitId\": \"" + surgery + "\", \"validFrom\": \"2020-04-01\"}")));

        HttpResponse<String> response = scratchApi.postWithVersion("/assignments/" + old + "/move",
                "{\"orgUnitId\": \"" + surgery + "\", \"validFrom\": \"2027-04-01\", \"jobTitle\": \"director\", \"head\": true}");

        assertEquals(201, response.statusCode(), response.body());
        JsonNode move = Api.jsonBody(response);
        assertEquals("2027-04-01", move.get("ended").get("validTo").asText());
        JsonNode started = move.get("started");
        String next = started.get("id").asText();
        assertEquals(surgery, started.get("orgUnitId").asText());
        JsonNode endedOnStart = started.get("endedOnStart");
        assertEquals(1, endedOnStart.size(), endedOnStart.toString());
        assertEquals(List.of(old, medicine, "true"), List.of(endedOnStart.get(0).get("assignmentId").asText(),
                endedOnStart.get(0).get("orgUnitId").asText(), endedOnStart.get(0).get("primary").asText()));
        assertFalse(move.get("ended").has("endedOnStart"));
        assertEquals(hired.get("periodOfService").get("id").asText(), started.get("periodOfServiceId").asText());
        assertEquals("director", started.get("periods").get(0).get("jobTitle").asText());
        assertTrue(started.get("periods").get(0).get("head").asBoolean());
        assertTrue(started.get("periods").get(0).get("primary").asBoolean());

        // The person is in one place on every date.
        assertEquals(List.of(medicine),
                orgUnits(Api.jsonBody(scratchApi.sendGet("/users/" + doctor + "/assignments?asOf=2027-03-31"))));
        assertEquals(List.of(surgery),
                orgUnits(Api.jsonBody(scratchApi.sendGet("/users/" + doctor + "/assignments?asOf=2027-04-01"))));
        assertEquals(next, Api.jsonBody(scratchApi.sendGet("/assignments/" + next)).get("id").asText());
        assertEquals(List.of("CREATE", "UPDATE"), Api.jsonBody(scratchApi.sendGet(
                "/change-log?resourceType=FUHITO_ASSIGNMENT&resourceId=" + old)).findValuesAsText("operation"));
        assertEquals(List.of("CREATE"), Api.jsonBody(scratchApi.sendGet(
                "/change-log?resourceType=FUHITO_ASSIGNMENT&resourceId=" + next)).findValuesAsText("operation"));
    }
}
