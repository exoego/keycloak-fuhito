package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreIds.uuidOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PeriodsOfServiceIT {

    private static TestRealm realm;
    private static TestRealm otherRealm;
    private static Api api;
    private static int users;
    private String nurse;
    private String doctor;
    private static String fullTimeId;

    @BeforeAll
    static void createRealms() throws Exception {
        realm = TestRealm.withEmployer("periods-of-service");
        otherRealm = TestRealm.withEmployer("periods-of-service");
        api = realm.api;
        fullTimeId = realm.refItem("EMPLOYMENT_TYPE", "full-time", "常勤");
        realm.refItem("EMPLOYMENT_TYPE", "temporary", "臨時職員");
        realm.refItem("GRADE", "g3", "3等級");
    }

    // A person has one period of service at one employer on a date, so each test has people of its own.
    @BeforeEach
    void createUsers() {
        users++;
        nurse = realm.createUser("nurse-" + users);
        doctor = realm.createUser("doctor-" + users);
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
    void startsAPeriodOfServiceWithOnlyAUserAndADate() throws Exception {
        JsonNode periodOfService = createdBody(api.postJson("/periods-of-service",
                "{\"userId\": \"" + nurse + "\", \"validFrom\": \"2026-04-01\"}"));

        assertEquals(nurse, periodOfService.get("userId").asText());
        assertEquals("2026-04-01", periodOfService.get("validFrom").asText());
        assertFalse(periodOfService.has("validTo"));
        assertFalse(periodOfService.has("staffNumber"));
        assertEquals(1, periodOfService.get("terms").size());
        JsonNode terms = periodOfService.get("terms").get(0);
        assertEquals("ACTIVE", terms.get("status").asText());
        assertEquals("2026-04-01", terms.get("validFrom").asText());
        assertFalse(terms.has("employmentType"));
        assertEquals(periodOfService,
                Api.jsonBody(api.sendGet("/periods-of-service/" + periodOfService.get("id").asText())));
    }

    @Test
    void startsATemporaryPartTimePeriodOfService() throws Exception {
        realm.defineAttribute("PERIOD_OF_SERVICE_TERMS", "note", "STRING");
        JsonNode periodOfService = createdBody(api.postJson("/periods-of-service", "{\"userId\": \"" + doctor + "\", "
                + "\"validFrom\": \"2026-04-01\", \"validTo\": \"2027-04-01\", \"staffNumber\": \"000777\", "
                + "\"employmentType\": \"temporary\", \"grade\": \"g3\", \"workPercent\": 60.5, "
                + "\"attributes\": {\"note\": \"週3日\"}, \"externalId\": \"E-777\", \"source\": \"hr\"}"));

        assertEquals("2027-04-01", periodOfService.get("validTo").asText());
        assertEquals("000777", periodOfService.get("staffNumber").asText());
        assertEquals(List.of("hr=E-777"), Api.externalIds(periodOfService));
        assertEquals("hr", periodOfService.get("source").asText());
        JsonNode terms = periodOfService.get("terms").get(0);
        assertEquals("temporary", terms.get("employmentType").asText());
        assertEquals("g3", terms.get("grade").asText());
        assertEquals(60.5, terms.get("workPercent").asDouble());
        assertEquals("週3日", terms.get("attributes").get("note").asText());
        assertEquals("2027-04-01", terms.get("validTo").asText());

        // The same person may be rehired with the same staff number. Another person may not take it.
        createdBody(api.postJson("/periods-of-service", "{\"userId\": \"" + doctor
                + "\", \"validFrom\": \"2028-04-01\", \"staffNumber\": \"000777\"}"));
        assertEquals("employment.staff_number_taken", errorOf(409, api.postJson("/periods-of-service",
                "{\"userId\": \"" + nurse + "\", \"validFrom\": \"2026-04-01\", \"staffNumber\": \"000777\"}")));
    }

    @Test
    void changesTermsForALeaveAReturnAndANewEmploymentType() throws Exception {
        String id = createdBody(api.postJson("/periods-of-service", "{\"userId\": \"" + nurse
                + "\", \"validFrom\": \"2026-04-01\", \"employmentType\": \"temporary\", \"workPercent\": 50}"))
                .get("id").asText();

        // Parental leave from October, back in April as full-time staff.
        HttpResponse<String> leave = api.putWithVersion("/periods-of-service/" + id + "/terms",
                "{\"validFrom\": \"2026-10-01\", \"employmentType\": \"temporary\", \"status\": \"ON_LEAVE\", "
                + "\"workPercent\": 50}");
        assertEquals(200, leave.statusCode(), leave.body());
        JsonNode periodOfService = Api.jsonBody(api.putWithVersion("/periods-of-service/" + id + "/terms",
                "{\"validFrom\": \"2027-04-01\", \"employmentType\": \"full-time\", \"grade\": \"g3\", "
                + "\"workPercent\": 100}"));

        JsonNode terms = periodOfService.get("terms");
        assertEquals(3, terms.size());
        assertEquals("ACTIVE", terms.get(0).get("status").asText());
        assertEquals("2026-10-01", terms.get(0).get("validTo").asText());
        assertEquals("ON_LEAVE", terms.get(1).get("status").asText());
        assertEquals("temporary", terms.get(1).get("employmentType").asText());
        assertEquals("2027-04-01", terms.get(1).get("validTo").asText());
        assertEquals("ACTIVE", terms.get(2).get("status").asText());
        assertEquals("full-time", terms.get(2).get("employmentType").asText());
        assertEquals("g3", terms.get(2).get("grade").asText());
        assertFalse(terms.get(2).has("validTo"));
        assertFalse(periodOfService.has("validTo"));
        assertEquals(periodOfService, Api.jsonBody(api.sendGet("/periods-of-service/" + id)));

        // A change on the first date of stored terms corrects them.
        JsonNode corrected = Api.jsonBody(api.putWithVersion("/periods-of-service/" + id + "/terms",
                "{\"validFrom\": \"2026-10-01\", \"status\": \"SUSPENDED\"}"));
        assertEquals(3, corrected.get("terms").size());
        assertEquals("SUSPENDED", corrected.get("terms").get(1).get("status").asText());
        assertFalse(corrected.get("terms").get(1).has("employmentType"));
    }

    @Test
    void rejectsABadChangeOfTerms() throws Exception {
        String id = createdBody(api.postJson("/periods-of-service", "{\"userId\": \"" + nurse
                + "\", \"validFrom\": \"2026-04-01\", \"validTo\": \"2027-04-01\"}")).get("id").asText();

        assertEquals("period_of_service.not_valid_on", errorOf(404, api.putWithVersion("/periods-of-service/" + id
                + "/terms", "{\"validFrom\": \"2027-04-01\"}")));
        assertEquals("period_of_service.not_valid_on", errorOf(404, api.putWithVersion("/periods-of-service/" + id
                + "/terms", "{\"validFrom\": \"2026-03-31\"}")));
        assertEquals("invalid.required", errorOf(400, api.putWithVersion("/periods-of-service/" + id + "/terms",
                "{}")));
        assertEquals("invalid.choice", errorOf(400, api.putWithVersion("/periods-of-service/" + id + "/terms",
                "{\"validFrom\": \"2026-10-01\", \"status\": \"x\"}")));
        assertEquals("period_of_service.not_found", errorOf(404, api.putWithVersion("/periods-of-service/nope/terms",
                "{\"validFrom\": \"2026-10-01\"}")));
        assertEquals("period_of_service.not_found", errorOf(404, otherRealm.api.putWithVersion("/periods-of-service/"
                + id + "/terms", "{\"validFrom\": \"2026-10-01\"}")));
        assertEquals(1, Api.jsonBody(api.sendGet("/periods-of-service/" + id)).get("terms").size());
    }

    @Test
    void leavingEndsTheTermsAndTheAssignments() throws Exception {
        realm.refItem("END_REASON", "resignation-" + System.nanoTime(), "退職");
        String reason = "retirement-" + System.nanoTime();
        realm.refItem("END_REASON", reason, "定年");
        String user = realm.createUser("leaver-" + System.nanoTime());
        String id = createdBody(api.postJson("/periods-of-service", "{\"userId\": \"" + user
                + "\", \"validFrom\": \"2026-04-01\"}"))
                .get("id").asText();
        String unit = createdBody(api.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"総務課\"}},"
                        + " \"validFrom\": \"2026-04-01\"}")).get("id").asText();
        String assignment = "{\"periodOfServiceId\": \"" + id + "\", \"orgUnitId\": \"" + unit
                + "\", \"validFrom\": \"";
        String open = createdBody(api.postJson("/assignments", assignment + "2026-04-01\"}")).get("id").asText();
        String future = createdBody(api.postJson("/assignments", assignment + "2028-04-01\"}")).get("id").asText();
        assertEquals(200, api.putWithVersion("/periods-of-service/" + id + "/terms",
                "{\"validFrom\": \"2028-04-01\", \"status\": \"ON_LEAVE\"}").statusCode());

        HttpResponse<String> response = api.putWithVersion("/periods-of-service/" + id + "/end",
                "{\"validTo\": \"2027-04-01\", \"endReason\": \"" + reason + "\"}");

        assertEquals(200, response.statusCode(), response.body());
        JsonNode ended = Api.jsonBody(response);
        assertEquals("2027-04-01", ended.get("validTo").asText());
        assertEquals(reason, ended.get("endReason").asText());
        assertEquals(1, ended.get("terms").size());
        assertEquals("2027-04-01", ended.get("terms").get(0).get("validTo").asText());
        assertEquals("2027-04-01", Api.jsonBody(api.sendGet("/assignments/" + open)).get("validTo").asText());
        assertEquals("assignment.not_found", errorOf(404, api.sendGet("/assignments/" + future)));

        // A rehire is a new period of service of the same user. The old one stays readable.
        String rehire = createdBody(api.postJson("/periods-of-service", "{\"userId\": \"" + user
                + "\", \"validFrom\": \"2029-04-01\"}"))
                .get("id").asText();
        assertEquals(ended, Api.jsonBody(api.sendGet("/periods-of-service/" + id)));
        assertFalse(Api.jsonBody(api.sendGet("/periods-of-service/" + rehire)).has("validTo"));

        // The resignation cannot be taken back while the rehire holds at the same employer.
        HttpResponse<String> overlap = api.deleteWithVersion("/periods-of-service/" + id + "/end");
        assertEquals("period_of_service.overlap", errorOf(409, overlap));
        assertEquals(rehire, Api.jsonBody(overlap).get("params").get("id").asText());
        assertEquals(204, api.deleteWithVersion("/periods-of-service/" + rehire).statusCode());

        // The resignation is taken back.
        JsonNode reopened = Api.jsonBody(api.deleteWithVersion("/periods-of-service/" + id + "/end"));
        assertFalse(reopened.has("validTo"));
        assertFalse(reopened.has("endReason"));
        assertFalse(reopened.get("terms").get(0).has("validTo"));
    }

    @Test
    void extendsAFixedTermPeriodOfServiceAndRejectsABadEnd() throws Exception {
        String user = realm.createUser("contract-" + System.nanoTime());
        String id = createdBody(api.postJson("/periods-of-service", "{\"userId\": \"" + user
                + "\", \"validFrom\": \"2026-04-01\", \"validTo\": \"2027-04-01\", \"employmentType\": \"temporary\"}"))
                .get("id").asText();

        JsonNode extended = Api.jsonBody(api.putWithVersion("/periods-of-service/" + id + "/end",
                "{\"validTo\": \"2028-04-01\"}"));

        assertEquals("2028-04-01", extended.get("validTo").asText());
        assertEquals("2028-04-01", extended.get("terms").get(0).get("validTo").asText());
        assertEquals("temporary", extended.get("terms").get(0).get("employmentType").asText());
        assertEquals("period_of_service.not_valid_on", errorOf(404, api.putWithVersion("/periods-of-service/" + id
                + "/end", "{\"validTo\": \"2026-04-01\"}")));
        assertEquals("ref_item.unknown", errorOf(400, api.putWithVersion("/periods-of-service/" + id + "/end",
                "{\"validTo\": \"2027-04-01\", \"endReason\": \"nope\"}")));
        assertEquals("invalid.required", errorOf(400, api.putWithVersion("/periods-of-service/" + id + "/end", "{}")));
        assertEquals("period_of_service.not_found", errorOf(404, otherRealm.api.putWithVersion("/periods-of-service/"
                + id + "/end", "{\"validTo\": \"2027-04-01\"}")));
        assertEquals("period_of_service.not_found", errorOf(404, otherRealm.api.deleteWithVersion("/periods-of-service/"
                + id + "/end")));
        assertEquals(extended, Api.jsonBody(api.sendGet("/periods-of-service/" + id)));
    }

    @Test
    void aFixedTermContractHasAnEndThatTheListFiltersBy() throws Exception {
        TestRealm contracts = TestRealm.withEmployer("employments-contracts");
        String first = createdBody(contracts.api.postJson("/periods-of-service",
                "{\"userId\": \"" + contracts.createUser("aide")
                + "\", \"validFrom\": \"2025-04-01\", \"contractEndDate\": \"2026-03-31\"}")).get("id").asText();
        String second = createdBody(contracts.api.postJson("/periods-of-service",
                "{\"userId\": \"" + contracts.createUser("clerk")
                + "\", \"validFrom\": \"2025-04-01\", \"contractEndDate\": \"2026-04-30\"}")).get("id").asText();
        createdBody(contracts.api.postJson("/periods-of-service", "{\"userId\": \"" + contracts.createUser("doctor")
                + "\", \"validFrom\": \"2025-04-01\"}"));

        JsonNode renewed = Api.jsonBody(contracts.api.putWithVersion("/periods-of-service/" + first + "/terms",
                "{\"validFrom\": \"2026-04-01\", \"contractEndDate\": \"2027-03-31\"}"));

        assertFalse(renewed.has("validTo"));
        assertEquals(List.of("2026-03-31", "2027-03-31"), renewed.get("terms").findValuesAsText("contractEndDate"));
        assertEquals(List.of(first), Api.jsonBody(contracts.api.sendGet("/periods-of-service?asOf=2026-03-01"
                + "&contractEndFrom=2026-03-01&contractEndTo=2026-04-01")).findValuesAsText("id"));
        assertEquals(List.of(second), Api.jsonBody(contracts.api.sendGet("/periods-of-service?asOf=2026-03-01"
                + "&contractEndFrom=2026-04-01")).findValuesAsText("id"));
        // With no asOf, the terms of today decide. The renewal of the first one holds from 2026.
        assertEquals(List.of(first), Api.jsonBody(contracts.api.sendGet("/periods-of-service?contractEndFrom=2027-01-01"
                + "&contractEndTo=2027-04-01")).findValuesAsText("id"));
        assertEquals(2, contracts.api.readCount("/periods-of-service/count?asOf=2026-03-01&contractEndTo=2027-01-01"));
        assertEquals("period_of_service.contract_end_before_terms", errorOf(400, contracts.api.putWithVersion(
                "/periods-of-service/"
                + second + "/terms", "{\"validFrom\": \"2026-06-01\", \"contractEndDate\": \"2026-05-31\"}")));
        assertEquals("invalid.period", errorOf(400,
                contracts.api.sendGet("/periods-of-service?contractEndFrom=2026-04-01"
                + "&contractEndTo=2026-04-01")));
        assertEquals("invalid.period", errorOf(400, contracts.api.sendGet(
                "/periods-of-service/count?contractEndFrom=2026-04-01" + "&contractEndTo=2026-04-01")));
    }

    @Test
    void rejectsBadRequests() throws Exception {
        String user = "\"userId\": \"" + nurse + "\"";
        assertEquals("person.user_unknown", errorOf(400, api.postJson("/periods-of-service",
                "{\"userId\": \"no-such-user\", \"validFrom\": \"2026-04-01\"}")));
        assertEquals("invalid.required", errorOf(400, api.postJson("/periods-of-service", "{" + user + "}")));
        assertEquals("invalid.period", errorOf(400, api.postJson("/periods-of-service",
                "{" + user + ", \"validFrom\": \"2026-04-01\", \"validTo\": \"2026-03-01\"}")));
        assertEquals("ref_item.unknown", errorOf(400, api.postJson("/periods-of-service",
                "{" + user + ", \"validFrom\": \"2026-04-01\", \"employmentType\": \"g3\"}")));
        assertEquals("invalid.choice", errorOf(400, api.postJson("/periods-of-service",
                "{" + user + ", \"validFrom\": \"2026-04-01\", \"status\": \"GONE\"}")));
        assertEquals("invalid.percent", errorOf(400, api.postJson("/periods-of-service",
                "{" + user + ", \"validFrom\": \"2026-04-01\", \"workPercent\": 0}")));
    }

    @Test
    void aCodeOfReferenceDataInABadFormFailsAsABadCodeAndNotAsAnUnknownOne() throws Exception {
        String user = "{\"userId\": \"" + realm.createUser("bad-codes") + "\", \"validFrom\": \"2026-04-01\", ";
        for (String field : List.of("employmentType", "grade", "leaveReason")) {
            HttpResponse<String> response = api.postJson("/periods-of-service",
                    user + "\"status\": \"ON_LEAVE\", \"" + field + "\": \"a b\"}");
            assertEquals("invalid.code", errorOf(400, response), field);
            assertEquals(field, Api.jsonBody(response).get("params").get("field").asText());
        }
        String path = "/periods-of-service/" + createdBody(api.postJson("/periods-of-service",
                user + "\"staffNumber\": \"E-CODE\"}")).get("id").asText();
        HttpResponse<String> terms = api.putWithVersion(path + "/terms",
                "{\"validFrom\": \"2026-10-01\", \"grade\": \"g 1\"}");
        assertEquals("invalid.code", errorOf(400, terms));
        assertEquals("grade", Api.jsonBody(terms).get("params").get("field").asText());
        HttpResponse<String> leave = api.postWithVersion(path + "/leave",
                "{\"validFrom\": \"2026-10-01\", \"reason\": \"sick leave\"}");
        assertEquals("invalid.code", errorOf(400, leave));
        assertEquals("reason", Api.jsonBody(leave).get("params").get("field").asText());
        HttpResponse<String> end = api.putWithVersion(path + "/end",
                "{\"validTo\": \"2027-04-01\", \"endReason\": \"moved away\"}");
        assertEquals("invalid.code", errorOf(400, end));
        assertEquals("endReason", Api.jsonBody(end).get("params").get("field").asText());
    }

    @Test
    void anEmptyStaffNumberOrOtherTextFails() throws Exception {
        String user = "{\"userId\": \"" + realm.createUser("empty-texts") + "\", \"validFrom\": \"2026-04-01\", ";
        for (String field : List.of("staffNumber", "employmentType", "grade", "contractEndDate", "validTo",
                "externalEmployer")) {
            for (String empty : List.of("", " ")) {
                HttpResponse<String> response = api.postJson("/periods-of-service",
                        user + "\"" + field + "\": \"" + empty
                        + "\"}");
                assertEquals("invalid.blank", errorOf(400, response), field);
                assertEquals(field, Api.jsonBody(response).get("params").get("field").asText());
            }
        }
        String id = createdBody(api.postJson("/periods-of-service", user + "\"staffNumber\": \"E-EMPTY\"}")).get("id")
                .asText();
        String path = "/periods-of-service/" + id;
        HttpResponse<String> terms = api.putWithVersion(path + "/terms",
                "{\"validFrom\": \"2026-10-01\", \"leaveReason\": \"\", \"status\": \"ON_LEAVE\"}");
        assertEquals("invalid.blank", errorOf(400, terms));
        assertEquals("leaveReason", Api.jsonBody(terms).get("params").get("field").asText());
        assertEquals("invalid.blank", errorOf(400, api.putWithVersion(path + "/end",
                "{\"validTo\": \"2027-04-01\", \"endReason\": \" \"}")));
        assertEquals("invalid.blank", errorOf(400, api.postWithVersion(path + "/leave",
                "{\"validFrom\": \"2026-10-01\", \"reason\": \"\"}")));
        assertEquals("invalid.blank", errorOf(400, api.postWithVersion(path + "/transfer",
                "{\"employerId\": \"" + uuidOf("other")
                        + "\", \"validFrom\": \"2026-10-01\", \"staffNumber\": \"\"}")));
        JsonNode kept = Api.jsonBody(api.sendGet(path));
        assertEquals("E-EMPTY", kept.get("staffNumber").asText());
        assertEquals(1, kept.get("terms").size());
        assertFalse(kept.has("validTo"));
    }

    @Test
    void anEmptyListFailsInTheAttributesOfTheTerms() throws Exception {
        realm.textList("PERIOD_OF_SERVICE_TERMS", "shifts");
        String user = "{\"userId\": \"" + realm.createUser("empty-lists") + "\", \"validFrom\": \"2026-04-01\", ";
        HttpResponse<String> start = api.postJson("/periods-of-service", user + "\"attributes\": {\"shifts\": []}}");
        assertEquals("invalid.blank", errorOf(400, start));
        assertEquals("attributes.shifts", Api.jsonBody(start).get("params").get("field").asText());

        String id = createdBody(api.postJson("/periods-of-service",
                user + "\"attributes\": {\"shifts\": [\"night\"]}}"))
                .get("id").asText();
        HttpResponse<String> terms = api.putWithVersion("/periods-of-service/" + id + "/terms",
                "{\"validFrom\": \"2026-10-01\", \"attributes\": {\"shifts\": []}}");
        assertEquals("invalid.blank", errorOf(400, terms));
        assertEquals("attributes.shifts", Api.jsonBody(terms).get("params").get("field").asText());
        JsonNode kept = Api.jsonBody(api.sendGet("/periods-of-service/" + id));
        assertEquals(1, kept.get("terms").size());
        assertEquals("night", kept.get("terms").get(0).get("attributes").get("shifts").get(0).asText());
    }

    @Test
    void oneRealmDoesNotSeeTheUsersOrPeriodsOfServiceOfAnother() throws Exception {
        String id = createdBody(api.postJson("/periods-of-service",
                "{\"userId\": \"" + nurse + "\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();

        assertEquals("period_of_service.not_found", errorOf(404, otherRealm.api.sendGet("/periods-of-service/" + id)));
        assertEquals("person.user_unknown", errorOf(400, otherRealm.api.postJson("/periods-of-service",
                "{\"userId\": \"" + nurse + "\", \"validFrom\": \"2026-04-01\"}")));
    }

    @Test
    void anEmploymentTypeInUseCannotBeDeleted() throws Exception {
        createdBody(api.postJson("/periods-of-service", "{\"userId\": \"" + nurse
                + "\", \"validFrom\": \"2026-04-01\", \"employmentType\": \"full-time\"}"));

        assertEquals("ref_item.in_use", errorOf(409, api.deleteWithVersion("/ref-items/" + fullTimeId)));
    }

    @Test
    void aPeriodOfServiceNamesItsEmployerWhenTheRealmHasSeveralLegalEntities() throws Exception {
        TestRealm group = TestRealm.newRealm("employments-group");
        Api groupApi = group.api;
        String taro = group.createUser("taro");
        String jiro = group.createUser("jiro");
        String start = "\"validFrom\": \"2026-04-01\"";

        // With no legal entity, nobody can be employed.
        assertEquals("period_of_service.no_legal_entity",
                errorOf(400,
                        groupApi.postJson("/periods-of-service", "{\"userId\": \"" + taro + "\", " + start + "}")));

        // With one, the request need not name it.
        String corporation = group.legalEntity("医療法人X会");
        JsonNode first = createdBody(groupApi.postJson("/periods-of-service",
                "{\"userId\": \"" + taro + "\", \"staffNumber\": \"1001\", " + start + "}"));
        assertEquals(corporation, first.get("employerId").asText());
        assertEquals(corporation, Api.jsonBody(groupApi.sendGet("/periods-of-service/" + first.get("id").asText())).get(
                "employerId").asText());

        // With two, it must.
        String company = group.legalEntity("株式会社Yサービス");
        String ward = createdBody(groupApi.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"parentId\": \"" + corporation
                + "\", " + start + "}")).get("id").asText();
        assertEquals("period_of_service.employer_required",
                errorOf(400,
                        groupApi.postJson("/periods-of-service", "{\"userId\": \"" + jiro + "\", " + start + "}")));
        assertEquals("period_of_service.employer_required", errorOf(400, groupApi.postJson("/staff",
                "{\"userId\": \"" + jiro + "\", \"orgUnitId\": \"" + ward + "\", " + start + "}")));
        assertEquals("period_of_service.employer_not_legal_entity", errorOf(400,
                groupApi.postJson("/periods-of-service",
                        "{\"userId\": \"" + jiro + "\", \"employerId\": \"" + ward + "\", " + start + "}")));
        assertEquals("period_of_service.employer_unknown", errorOf(400, groupApi.postJson("/periods-of-service",
                "{\"userId\": \"" + jiro + "\", \"employerId\": \"" + uuidOf("nope") + "\", " + start + "}")));

        // Each legal entity gives its own staff numbers. The ward is where the person works, not who employs.
        JsonNode seconded = createdBody(groupApi.postJson("/staff", "{\"userId\": \"" + jiro + "\", \"employerId\": \""
                + company + "\", \"orgUnitId\": \"" + ward + "\", \"staffNumber\": \"1001\", " + start + "}"));
        assertEquals(company, seconded.get("periodOfService").get("employerId").asText());
        assertEquals("employment.staff_number_taken", errorOf(409, groupApi.postJson("/periods-of-service",
                "{\"userId\": \"" + jiro + "\", \"employerId\": \"" + corporation + "\", \"staffNumber\": \"1001\", "
                        + "\"validFrom\": \"2027-04-01\"}")));
        // Jiro works outside the employer, so the assignment is a secondment. Taro works for the corporation.
        createdBody(groupApi.postJson("/assignments", "{\"periodOfServiceId\": \"" + first.get("id").asText()
                + "\", \"orgUnitId\": \"" + ward + "\", \"primary\": true, \"displayOrder\": 1, " + start + "}"));
        JsonNode members = Api.jsonBody(groupApi.sendGet("/org-units/" + ward + "/members?asOf=2026-04-01"));
        assertEquals(List.of(jiro, taro), members.findValuesAsText("userId"));
        assertEquals(List.of(company, corporation), members.findValuesAsText("employerId"));
        assertTrue(members.get(0).get("seconded").asBoolean());
        assertFalse(members.get(1).get("seconded").asBoolean());
        assertTrue(Api.jsonBody(groupApi.sendGet("/users/" + jiro + "/assignments?asOf=2026-04-01")).get(0)
                .get("seconded")
                .asBoolean());
        // The list can keep one side of the secondment, in one unit and below one.
        assertEquals(List.of(jiro), Api.jsonBody(groupApi.sendGet("/org-units/" + ward
                + "/members?asOf=2026-04-01&seconded=true")).findValuesAsText("userId"));
        assertEquals(List.of(taro), Api.jsonBody(groupApi.sendGet("/org-units/" + ward
                + "/members?asOf=2026-04-01&seconded=false")).findValuesAsText("userId"));
        assertEquals(List.of(jiro), Api.jsonBody(groupApi.sendGet("/org-units/" + corporation
                + "/members?includeDescendants=true&asOf=2026-04-01&seconded=true")).findValuesAsText("userId"));
        assertEquals(List.of(taro), Api.jsonBody(groupApi.sendGet("/org-units/" + corporation
                + "/members?includeDescendants=true&asOf=2026-04-01&seconded=false")).findValuesAsText("userId"));
        // The people below the corporation are both there, the guest among them.
        assertEquals(2, Api.jsonBody(groupApi.sendGet("/org-units/" + corporation
                + "/members?includeDescendants=true&asOf=2026-04-01")).size());

        // An end does not change the employer.
        assertEquals(company, Api.jsonBody(groupApi.putWithVersion("/periods-of-service/"
                + seconded.get("periodOfService")
                .get("id").asText() + "/end", "{\"validTo\": \"2030-04-01\"}")).get("employerId").asText());
    }

    @Test
    void anAgencyOutsideTheRealmCanEmployAPerson() throws Exception {
        TestRealm group = TestRealm.newRealm("employments-agency");
        Api groupApi = group.api;
        String corporation = group.legalEntity("医療法人X会");
        group.refItem("EXTERNAL_EMPLOYER", "staffing", "Yスタッフ");
        group.refItem("EXTERNAL_EMPLOYER", "contracting", "Z請負");
        String closed = group.refItem("EXTERNAL_EMPLOYER", "closed", "閉じた派遣会社");
        assertEquals(200, groupApi.putWithVersion("/ref-items/" + closed, "{\"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"閉じた派遣会社\"}}, \"active\": false}").statusCode());
        String taro = group.createUser("taro");
        String jiro = group.createUser("jiro");
        String hanako = group.createUser("hanako");
        String start = "\"validFrom\": \"2026-04-01\"";

        JsonNode dispatched = createdBody(groupApi.postJson("/periods-of-service", "{\"userId\": \"" + taro
                + "\", \"externalEmployer\": \"staffing\", \"staffNumber\": \"1001\", " + start + "}"));
        String id = dispatched.get("id").asText();
        assertFalse(dispatched.has("employerId"));
        assertEquals("staffing", dispatched.get("externalEmployer").asText());
        assertEquals(dispatched, Api.jsonBody(groupApi.sendGet("/periods-of-service/" + id)));
        assertEquals(List.of("staffing"),
                Api.jsonBody(groupApi.sendGet("/users/" + taro + "/history")).get("periodsOfService")
                .findValuesAsText("externalEmployer"));

        // Each employer gives its own staff numbers, also an agency.
        createdBody(groupApi.postJson("/periods-of-service", "{\"userId\": \"" + jiro
                + "\", \"externalEmployer\": \"contracting\", \"staffNumber\": \"1001\", " + start + "}"));
        JsonNode direct = createdBody(groupApi.postJson("/periods-of-service", "{\"userId\": \"" + jiro
                + "\", \"staffNumber\": \"1001\", " + start + "}"));
        assertEquals(corporation, direct.get("employerId").asText());
        assertFalse(direct.has("externalEmployer"));
        assertEquals("employment.staff_number_taken", errorOf(409, groupApi.postJson("/periods-of-service",
                "{\"userId\": \""
                + hanako + "\", \"externalEmployer\": \"staffing\", \"staffNumber\": \"1001\", " + start + "}")));

        assertEquals("period_of_service.employer_twice", errorOf(400, groupApi.postJson("/periods-of-service",
                "{\"userId\": \""
                + hanako + "\", \"employerId\": \"" + corporation + "\", \"externalEmployer\": \"staffing\", "
                + start + "}")));
        assertEquals("period_of_service.employer_twice", errorOf(400, groupApi.postJson("/staff",
                "{\"userId\": \"" + hanako
                + "\", \"employerId\": \"" + corporation + "\", \"externalEmployer\": \"staffing\", \"orgUnitId\": \""
                + corporation + "\", " + start + "}")));
        assertEquals("period_of_service.external_employer_unknown", errorOf(400,
                groupApi.postJson("/periods-of-service",
                        "{\"userId\": \"" + hanako + "\", \"externalEmployer\": \"nope\", " + start + "}")));
        assertEquals("period_of_service.external_employer_inactive", errorOf(400,
                groupApi.postJson("/periods-of-service",
                        "{\"userId\": \"" + hanako + "\", \"externalEmployer\": \"closed\", " + start + "}")));
        assertEquals(0, Api.jsonBody(groupApi.sendGet("/users/" + hanako + "/history")).get("periodsOfService").size());

        // The list keeps the periods of service of one agency. A code that the realm does not have fails.
        assertEquals(List.of(id), Api.jsonBody(groupApi.sendGet("/periods-of-service?externalEmployer=staffing"))
                .findValuesAsText("id"));
        assertEquals(1, groupApi.readCount("/periods-of-service/count?externalEmployer=staffing&asOf=2026-04-01"));
        assertEquals(0, groupApi.readCount("/periods-of-service/count?externalEmployer=closed"));
        assertEquals(0, groupApi.readCount("/periods-of-service/count?externalEmployer=staffing&employerId="
                + corporation));
        assertEquals("ref_item.unknown", errorOf(400, groupApi.sendGet("/periods-of-service?externalEmployer=nope")));
        assertEquals("invalid.code", errorOf(400, groupApi.sendGet("/periods-of-service?externalEmployer=a%20b")));
        assertEquals("ref_item.unknown",
                errorOf(400, groupApi.sendGet("/periods-of-service/count?externalEmployer=nope")));

        // A transfer cannot move the person of an agency. A merger reads the periods of service of an org unit only.
        String company = group.legalEntity("株式会社Yサービス");
        assertEquals("period_of_service.transfer_external", errorOf(400, groupApi.postWithVersion("/periods-of-service/"
                + id + "/transfer", "{\"employerId\": \"" + company + "\", \"validFrom\": \"2027-04-01\"}")));
        JsonNode merger = createdBody(groupApi.postJson("/periods-of-service/transfers",
                "{\"fromEmployerId\": \"" + corporation
                + "\", \"toEmployerId\": \"" + company + "\", \"validFrom\": \"2027-04-01\"}"));
        assertEquals(List.of(direct.get("id").asText()),
                merger.get("periodsOfService").findValuesAsText("endedPeriodOfServiceId"));
        assertEquals(dispatched, Api.jsonBody(groupApi.sendGet("/periods-of-service/" + id)));

        // A move to direct employment ends one period of service and starts another.
        assertEquals("2027-04-01", Api.jsonBody(groupApi.putWithVersion("/periods-of-service/" + id + "/end",
                "{\"validTo\": \"2027-04-01\"}")).get("validTo").asText());
        assertEquals(company, createdBody(groupApi.postJson("/periods-of-service", "{\"userId\": \"" + taro
                + "\", \"employerId\": \""
                + company + "\", \"validFrom\": \"2027-04-01\"}")).get("employerId").asText());
    }

    @Test
    void anEmployerStaysALegalEntityWhileAPeriodOfServiceNamesIt() throws Exception {
        TestRealm scratch = TestRealm.newRealm("employments-keep-entity");
        Api scratchApi = scratch.api;
        String company = scratch.legalEntity("株式会社Z");
        String type = Api.jsonBody(scratchApi.sendGet("/ref-items?kind=UNIT_TYPE")).get(0).get("id").asText();
        scratch.refItem("UNIT_TYPE", "department", "部");
        String periodOfService = createdBody(scratchApi.postJson("/periods-of-service",
                "{\"userId\": \"" + scratch.createUser("taro")
                + "\", \"validFrom\": \"2026-04-01\", \"validTo\": \"2028-04-01\"}")).get("id").asText();

        assertEquals("ref_item.legal_entity_in_use", errorOf(409, scratchApi.putWithVersion("/ref-items/" + type,
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"法人\"}}}")));
        assertEquals(200, scratchApi.putWithVersion("/ref-items/" + type,
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"会社\"}}, "
                + "\"unitCategory\": \"LEGAL_ENTITY\"}")
                .statusCode());
        assertEquals("org_unit.is_employer", errorOf(409, scratchApi.putWithVersion("/org-units/" + company,
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"株式会社Z\"}}, \"unitType\": "
                + "\"department\", \"validFrom\": \"2026-01-01\"}")));
        assertEquals("org_unit.is_employer", errorOf(409, scratchApi.putWithVersion("/org-units/" + company,
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"株式会社Z\"}}, \"validFrom\": "
                + "\"2026-01-01\"}")));
        assertEquals(200, scratchApi.putWithVersion("/org-units/" + company,
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Z社\"}}, \"unitType\": "
                + "\"legal-entity\", \"validFrom\": \"2026-01-01\"}").statusCode());
        assertEquals("org_unit.has_periods_of_service",
                errorOf(409, scratchApi.putWithVersion("/org-units/" + company + "/end",
                "{\"validTo\": \"2028-03-31\"}")));
        assertEquals(company,
                Api.jsonBody(scratchApi.sendGet("/periods-of-service/" + periodOfService)).get("employerId")
                .asText());

        // The company can end on the day after the last day of the period of service.
        assertEquals(200, scratchApi.putWithVersion("/org-units/" + company + "/end", "{\"validTo\": \"2028-04-01\"}")
                .statusCode());
    }

    @Test
    void aPeriodOfServiceEndsByTheEndOfItsEmployer() throws Exception {
        TestRealm closing = TestRealm.newRealm("employments-closing");
        String company = closing.legalEntity("閉鎖予定の会社");
        assertEquals(200, closing.api.putWithVersion("/org-units/" + company + "/end", "{\"validTo\": \"2030-04-01\"}")
                .statusCode());
        String user = closing.createUser("staff-of-closing");

        assertEquals("period_of_service.employer_ends", errorOf(409, closing.api.postJson("/periods-of-service",
                "{\"userId\": \"" + user + "\", \"validFrom\": \"2026-04-01\"}")));
        String id = createdBody(closing.api.postJson("/periods-of-service", "{\"userId\": \"" + user
                + "\", \"validFrom\": \"2026-04-01\", \"validTo\": \"2030-04-01\"}")).get("id").asText();
        assertEquals("period_of_service.employer_ends", errorOf(409, closing.api.deleteWithVersion(
                "/periods-of-service/" + id + "/end")));
        assertEquals("period_of_service.employer_ends", errorOf(409, closing.api.putWithVersion("/periods-of-service/"
                + id + "/end", "{\"validTo\": \"2031-04-01\"}")));
    }

    @Test
    void aTransferMovesAPersonToAnotherEmployerInOneWrite() throws Exception {
        TestRealm group = TestRealm.newRealm("employments-transfer");
        Api groupApi = group.api;
        String corporation = group.legalEntity("医療法人X会");
        String company = group.legalEntity("株式会社Yサービス");
        group.refItem("END_REASON", "transfer", "転籍");
        group.refItem("UNIT_ROLE", "hr-contact", "人事担当");
        String kitchen = createdBody(groupApi.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"栄養科\"}}, \"parentId\": \"" + corporation
                + "\", \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        String suzuki = group.createUser("suzuki");
        String chief = group.createUser("chief");
        JsonNode hired = createdBody(groupApi.postJson("/staff",
                "{\"userId\": \"" + suzuki + "\", \"employerId\": \"" + company
                + "\", \"orgUnitId\": \"" + kitchen
                + "\", \"staffNumber\": \"Y-1001\", \"validFrom\": \"2020-04-01\"}"));
        String old = hired.get("periodOfService").get("id").asText();
        String oldAssignment = hired.get("assignment").get("id").asText();
        createdBody(groupApi.postJson("/reporting-lines",
                "{\"assignmentId\": \"" + oldAssignment + "\", \"managerUserId\": \""
                + chief + "\", \"validFrom\": \"2020-04-01\"}"));
        createdBody(groupApi.postJson("/unit-roles",
                "{\"periodOfServiceId\": \"" + old + "\", \"orgUnitId\": \"" + kitchen
                + "\", \"role\": \"hr-contact\", \"validFrom\": \"2020-04-01\"}"));
        // A leave that is planned for 2029 must not get lost.
        assertEquals(200, groupApi.putWithVersion("/periods-of-service/" + old + "/terms",
                "{\"validFrom\": \"2029-04-01\", \"status\": \"ON_LEAVE\"}").statusCode());

        String transferPath = "/periods-of-service/" + old + "/transfer";
        assertEquals("period_of_service.same_employer", errorOf(400, groupApi.postWithVersion(transferPath,
                "{\"employerId\": \"" + company + "\", \"validFrom\": \"2027-04-01\"}")));
        assertEquals("period_of_service.employer_not_legal_entity", errorOf(400, groupApi.postWithVersion(transferPath,
                "{\"employerId\": \"" + kitchen + "\", \"validFrom\": \"2027-04-01\"}")));
        assertEquals("period_of_service.not_valid_on", errorOf(404, groupApi.postWithVersion(transferPath,
                "{\"employerId\": \"" + corporation + "\", \"validFrom\": \"2020-04-01\"}")));
        assertEquals(400, groupApi.postWithVersion(transferPath, "{\"validFrom\": \"2027-04-01\"}").statusCode());
        assertEquals(404, groupApi.postWithVersion("/periods-of-service/nope/transfer",
                "{\"employerId\": \"" + corporation + "\", \"validFrom\": \"2027-04-01\"}").statusCode());
        assertEquals(1, Api.jsonBody(groupApi.sendGet("/users/" + suzuki + "/history")).get("periodsOfService").size());

        JsonNode transfer = createdBody(groupApi.postWithVersion(transferPath, "{\"employerId\": \"" + corporation
                + "\", \"validFrom\": \"2027-04-01\", \"staffNumber\": \"X-2040\", \"endReason\": \"transfer\"}"));

        JsonNode ended = transfer.get("ended");
        assertEquals("2027-04-01", ended.get("validTo").asText());
        assertEquals("transfer", ended.get("endReason").asText());
        assertEquals(company, ended.get("employerId").asText());
        JsonNode started = transfer.get("started");
        String next = started.get("id").asText();
        assertEquals(corporation, started.get("employerId").asText());
        assertEquals("X-2040", started.get("staffNumber").asText());
        assertEquals(old, started.get("continuesPeriodOfServiceId").asText());
        assertEquals("2027-04-01", started.get("validFrom").asText());
        assertEquals(List.of("ACTIVE", "ON_LEAVE"), started.get("terms").findValuesAsText("status"));
        assertEquals(List.of("2027-04-01", "2029-04-01"), started.get("terms").findValuesAsText("validFrom"));

        // The person still works in the same place, under the same manager, with no day between.
        JsonNode assignment = transfer.get("assignments").get(0);
        assertEquals(1, transfer.get("assignments").size());
        assertEquals(next, assignment.get("periodOfServiceId").asText());
        assertEquals(kitchen, assignment.get("orgUnitId").asText());
        assertEquals("2027-04-01", assignment.get("validFrom").asText());
        assertEquals(1, transfer.get("reportingLines").size());
        assertEquals(assignment.get("id").asText(), transfer.get("reportingLines").get(0).get("assignmentId").asText());
        // The role goes over too, and the change log has it like every other part.
        JsonNode role = transfer.get("unitRoles").get(0);
        assertEquals(next, role.get("periodOfServiceId").asText());
        assertEquals("hr-contact", role.get("role").asText());
        assertEquals(List.of("CREATE"),
                Api.jsonBody(groupApi.sendGet("/change-log?resourceType=FUHITO_UNIT_ROLE&resourceId="
                + role.get("id").asText())).findValuesAsText("operation"));
        assertEquals(1, Api.jsonBody(groupApi.sendGet("/users/" + suzuki + "/assignments?asOf=2027-03-31")).size());
        assertEquals(1, Api.jsonBody(groupApi.sendGet("/users/" + suzuki + "/assignments?asOf=2027-04-01")).size());
        assertEquals(List.of(chief),
                Api.jsonBody(groupApi.sendGet("/users/" + suzuki + "/managers?asOf=2027-04-01"))
                        .findValuesAsText("userId"));
        JsonNode history = Api.jsonBody(groupApi.sendGet("/users/" + suzuki + "/history"));
        assertEquals(List.of(old, next), history.get("periodsOfService").findValuesAsText("id").subList(0, 2));
        assertEquals(2, history.get("periodsOfService").size());

        // Every part of the transfer is in the change log.
        assertEquals(List.of("CREATE", "UPDATE", "UPDATE"), Api.jsonBody(groupApi.sendGet(
                "/change-log?resourceType=FUHITO_PERIOD_OF_SERVICE&resourceId=" + old)).findValuesAsText("operation"));
        assertEquals(List.of("CREATE"), Api.jsonBody(groupApi.sendGet(
                "/change-log?resourceType=FUHITO_PERIOD_OF_SERVICE&resourceId=" + next)).findValuesAsText("operation"));
        assertEquals(List.of("CREATE"),
                Api.jsonBody(groupApi.sendGet("/change-log?resourceType=FUHITO_ASSIGNMENT&resourceId="
                + assignment.get("id").asText())).findValuesAsText("operation"));
        assertEquals(List.of("CREATE"), Api.jsonBody(groupApi.sendGet(
                "/change-log?resourceType=FUHITO_REPORTING_LINE&resourceId="
                + transfer.get("reportingLines").get(0).get("id").asText())).findValuesAsText("operation"));
    }

    @Test
    void anEndCannotOpenAgainAPeriodOfServiceThatATransferEnded() throws Exception {
        TestRealm group = TestRealm.newRealm("employments-reopen");
        Api groupApi = group.api;
        String corporation = group.legalEntity("医療法人X会");
        String company = group.legalEntity("株式会社Yサービス");
        String user = group.createUser("tanaka");
        String old = createdBody(groupApi.postJson("/periods-of-service",
                "{\"userId\": \"" + user + "\", \"employerId\": \""
                + company + "\", \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        createdBody(groupApi.postWithVersion("/periods-of-service/" + old + "/transfer",
                "{\"employerId\": \"" + corporation
                + "\", \"validFrom\": \"2027-04-01\"}"));
        String end = "/periods-of-service/" + old + "/end";

        HttpResponse<String> later = groupApi.putWithVersion(end, "{\"validTo\": \"2027-10-01\"}");
        assertEquals("period_of_service.continues_holds", errorOf(409, later));
        JsonNode params = Api.jsonBody(later).get("params");
        assertEquals(old, params.get("id").asText());
        assertEquals("2027-04-01", params.get("date").asText());
        assertEquals("period_of_service.continues_holds", errorOf(409, groupApi.deleteWithVersion(end)));
        assertEquals("2027-04-01",
                Api.jsonBody(groupApi.sendGet("/periods-of-service/" + old)).get("validTo").asText());

        // An end before the start of the new period of service leaves a gap, which is fine. So is an end on that start.
        assertEquals("2027-03-01", Api.jsonBody(groupApi.putWithVersion(end, "{\"validTo\": \"2027-03-01\"}"))
                .get("validTo").asText());
        assertEquals("2027-04-01", Api.jsonBody(groupApi.putWithVersion(end, "{\"validTo\": \"2027-04-01\"}"))
                .get("validTo").asText());
    }

    @Test
    void aMergerMovesEveryPersonAndEndsTheOldEmployerInOneWrite() throws Exception {
        TestRealm group = TestRealm.newRealm("employments-merger");
        Api groupApi = group.api;
        String corporation = group.legalEntity("医療法人X会");
        String company = group.legalEntity("株式会社Yサービス");
        String kitchen = createdBody(groupApi.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"栄養科\"}}, \"parentId\": \"" + corporation
                + "\", \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        String sato = group.createUser("sato");
        String suzuki = group.createUser("suzuki");
        String ofSato = createdBody(groupApi.postJson("/staff",
                "{\"userId\": \"" + sato + "\", \"employerId\": \"" + company
                + "\", \"orgUnitId\": \"" + kitchen + "\", \"staffNumber\": \"Y-1\", \"validFrom\": \"2020-04-01\"}"))
                .get("periodOfService").get("id").asText();
        String ofSuzuki = createdBody(groupApi.postJson("/staff", "{\"userId\": \"" + suzuki + "\", \"employerId\": \""
                + company
                + "\", \"orgUnitId\": \"" + kitchen + "\", \"staffNumber\": \"Y-2\", \"validFrom\": \"2021-04-01\"}"))
                .get("periodOfService").get("id").asText();
        String merger = "{\"fromEmployerId\": \"" + company + "\", \"toEmployerId\": \"" + corporation
                + "\", \"validFrom\": \"2028-04-01\", \"keepStaffNumbers\": true, \"endEmployer\": true";

        // The company cannot end while it employs people.
        assertEquals("org_unit.has_periods_of_service",
                errorOf(409, groupApi.putWithVersion("/org-units/" + company + "/end",
                "{\"validTo\": \"2028-04-01\"}")));
        // A bad part rejects the whole merger, and nobody moves.
        assertEquals("period_of_service.not_transferred",
                errorOf(400, groupApi.postJson("/periods-of-service/transfers", merger
                + ", \"staffNumbers\": {\"nope\": \"1\"}}")));
        assertEquals(1, Api.jsonBody(groupApi.sendGet("/users/" + sato + "/history")).get("periodsOfService").size());

        JsonNode result = createdBody(groupApi.postJson("/periods-of-service/transfers",
                merger + ", \"staffNumbers\": {\"" + ofSuzuki + "\": \"X-9\"}}"));

        assertEquals(2, result.get("transferred").asInt());
        assertEquals(List.of(ofSato, ofSuzuki), result.get("periodsOfService").findValuesAsText(
                "endedPeriodOfServiceId"));
        assertEquals("2028-04-01", result.get("endedEmployer").get("validTo").asText());
        JsonNode newOfSato = Api.jsonBody(groupApi.sendGet("/periods-of-service/"
                + result.get("periodsOfService").get(0).get("startedPeriodOfServiceId").asText()));
        assertEquals(corporation, newOfSato.get("employerId").asText());
        assertEquals("Y-1", newOfSato.get("staffNumber").asText());
        assertEquals(ofSato, newOfSato.get("continuesPeriodOfServiceId").asText());
        assertEquals("X-9", Api.jsonBody(groupApi.sendGet("/periods-of-service/"
                + result.get("periodsOfService").get(1).get("startedPeriodOfServiceId").asText())).get("staffNumber")
                .asText());

        // Both still work in the kitchen. From the date, they are no guests there.
        JsonNode before = Api.jsonBody(groupApi.sendGet("/org-units/" + kitchen + "/members?asOf=2028-03-31"));
        JsonNode after = Api.jsonBody(groupApi.sendGet("/org-units/" + kitchen + "/members?asOf=2028-04-01"));
        assertEquals(List.of(company, company), before.findValuesAsText("employerId"));
        assertEquals(List.of(corporation, corporation), after.findValuesAsText("employerId"));
        assertTrue(before.get(0).get("seconded").asBoolean());
        assertFalse(after.get(0).get("seconded").asBoolean());
        assertEquals(List.of("医療法人X会"),
                Api.namesOf(Api.jsonBody(groupApi.sendGet("/org-units?unitCategory=LEGAL_ENTITY&asOf=2028-04-01"))));
        assertEquals(List.of("CREATE", "UPDATE"), Api.jsonBody(groupApi.sendGet(
                "/change-log?resourceType=FUHITO_ORG_UNIT&resourceId=" + company)).findValuesAsText("operation"));
    }

    // The first assignment starts after the date, so that the end removes it, or holds on the date and stays.
    @Test
    void aMergerKeepsTheDatesBetweenTheAssignmentsOfAPeriodOfService() throws Exception {
        for (String start : List.of("2027-06-01", "2027-01-01")) {
            TestRealm group = TestRealm.newRealm("employments-merger-link");
            try {
                Api groupApi = group.api;
                String corporation = group.legalEntity("医療法人X会");
                String company = group.legalEntity("株式会社Yサービス");
                String ward = createdBody(groupApi.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": "
                        + "{\"ja\": {\"name\": \"病棟\"}}, \"validFrom\": \"2020-04-01\"}")).get("id").asText();
                String sato = group.createUser("sato");
                String old = createdBody(groupApi.postJson("/periods-of-service", "{\"userId\": \"" + sato
                        + "\", \"employerId\": \"" + corporation + "\", \"validFrom\": \"2020-04-01\"}")).get("id")
                        .asText();
                createdBody(groupApi.postJson("/assignments",
                        "{\"periodOfServiceId\": \"" + old + "\", \"orgUnitId\": \""
                        + ward + "\", \"validFrom\": \"" + start + "\", \"validTo\": \"2027-09-01\"}"));
                HttpResponse<String> imported = groupApi.postJson("/imports", "{\"effectiveDate\": \"2027-09-01\", "
                        + "\"source\": \"sheet\", \"assignments\": [{\"externalId\": \"B\", \"periodOfServiceId\": \""
                        + old + "\", \"orgUnitId\": \"" + ward + "\", \"validFrom\": \"2027-09-01\"}]}");
                assertEquals(200, imported.statusCode(), imported.body());

                JsonNode merger = createdBody(groupApi.postJson("/periods-of-service/transfers",
                        "{\"fromEmployerId\": \""
                        + corporation + "\", \"toEmployerId\": \"" + company + "\", \"validFrom\": \"2027-04-01\"}"));

                assertEquals(List.of(old), merger.get("periodsOfService").findValuesAsText("endedPeriodOfServiceId"));
                String copy = merger.get("periodsOfService").get(0).get("startedPeriodOfServiceId").asText();
                JsonNode history = Api.jsonBody(groupApi.sendGet("/users/" + sato + "/history"));
                JsonNode first = assignmentOf(history, copy, "2027-09-01", "validTo");
                JsonNode second = assignmentOf(history, copy, "2027-09-01", "validFrom");
                assertEquals(List.of(first.get("id").asText()),
                        second.get("endedOnStart").findValuesAsText("assignmentId"), start);
                ObjectNode export = RealmExportIT.exportRealm(groupApi);
                HttpResponse<String> restored = groupApi.postJson("/restore?replace=true", export.toString());
                assertEquals(200, restored.statusCode(), start + " " + restored.body());
                assertEquals(export, RealmExportIT.exportRealm(groupApi));
            } finally {
                group.removeRealm();
            }
        }
    }

    private static JsonNode assignmentOf(JsonNode history, String periodOfServiceId, String date, String field) {
        List<JsonNode> found = new ArrayList<>();
        history.get("assignments").forEach(assignment -> {
            if (periodOfServiceId.equals(assignment.get("periodOfServiceId").asText())
                    && date.equals(assignment.path(field).asText())) {
                found.add(assignment);
            }
        });
        assertEquals(1, found.size(), history.toString());
        return found.getFirst();
    }
}
