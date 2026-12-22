package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RestoreRulesIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    static final String NAMES = "\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"X\"}}";

    /**
     * A change of a document at a JSON pointer, as {@link RestoreKeysIT#changeAt} makes it.
     *
     * @param at the JSON pointer
     * @param row the row or the fields
     */
    record Change(String at, String row) {
    }

    /**
     * Changes of the document of {@link RestoreKeysIT} and the row of the error that they give.
     *
     * @param list the list of the error
     * @param id the name of the ID of the row of the error, as {@link RestoreIds} takes it
     * @param field the field of the error
     * @param rule the error of a write for the rule, or null when a write has none
     * @param changes the changes
     */
    record Case(String list, String id, String field, String rule, List<Change> changes) {

        Map<String, String> errorParams() {
            Map<String, String> params = new HashMap<>(Map.of("list", list, "id", RestoreIds.uuidOf(id), "field",
                    field));
            if (rule != null) {
                params.put("rule", rule);
            }
            return params;
        }
    }

    static Change changeAt(String at, String row) {
        return new Change(at, row);
    }

    static Case breakingRule(String list, String id, String field, String rule, Change... changes) {
        return new Case(list, id, field, rule, List.of(changes));
    }

    // Each case fails before anything is written. So the document restores into the realm at the end.
    static void assertEachBreaks(String prefix, List<Case> cases) throws Exception {
        TestRealm target = RestoreKeysIT.targetRealm(prefix);
        try {
            assertAll(cases.stream().map(rule -> (Executable) () -> {
                ObjectNode document = RestoreKeysIT.baseDocument();
                for (Change change : rule.changes()) {
                    RestoreKeysIT.changeAt(document, change.at(), change.row());
                }
                HttpResponse<String> response = target.api.postJson("/restore", JSON.writeValueAsString(document));
                assertEquals(400, response.statusCode(), rule + " " + response.body());
                JsonNode error = Api.jsonBody(response);
                assertEquals("restore.bad_value", error.get("error").asText(), response.body());
                assertEquals(JSON.valueToTree(rule.errorParams()), error.get("params"), response.body());
            }));
            HttpResponse<String> restored = target.api.postJson("/restore",
                    JSON.writeValueAsString(RestoreKeysIT.baseDocument()));
            assertEquals(200, restored.statusCode(), restored.body());
        } finally {
            target.removeRealm();
        }
    }

    // The unit tests have a case for each rule. This one shows what the endpoint answers.
    @Test
    void aRowThatBreaksARuleOfAWriteFailsTheRestoreAndNothingIsWritten() throws Exception {
        assertEachBreaks("restore-rule", List.of(
                breakingRule("assignments", "r-1", "validTo", "assignment.org_unit_not_valid",
                        changeAt("/assignments/0/periods/0", "{\"orgUnitId\": \"u-3\"}"))));
    }

    private static void assertOk(HttpResponse<String> response) {
        assertTrue(response.statusCode() < 300, response.statusCode() + " " + response.body());
    }

    private static String writtenId(HttpResponse<String> response) throws Exception {
        assertOk(response);
        return Api.jsonBody(response).get("id").asText();
    }

    private static String createUnit(Api api, String name, String parentId, String unitType) throws Exception {
        return writtenId(api.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name
                + "\"}}, \"parentId\": \"" + parentId + "\", \"validFrom\": \"2020-04-01\""
                + (unitType == null ? "" : ", \"unitType\": \"" + unitType + "\"") + "}"));
    }

    @Test
    void anExportWithMovesTransfersAMergerAndLateralUnitsRestoresAsItWas() throws Exception {
        TestRealm source = TestRealm.newRealm("restore-rules-export");
        Api api = source.api;
        String first = source.legalEntity("第一法人");
        String second = source.legalEntity("第二法人");
        String nurse = source.createUser("nurse");
        String doctor = source.createUser("doctor");
        source.refItem("END_REASON", "transfer", "転籍");
        source.refItem("LEAVE_REASON", "parental", "育児休業");
        source.refItem("UNIT_ROLE", "chair", "委員長");
        assertOk(api.postJson("/ref-items",
                "{\"kind\": \"UNIT_TYPE\", \"code\": \"committee\", \"unitCategory\": \"LATERAL_UNIT\", " + NAMES
                + "}"));
        String ward = createUnit(api, "病棟", first, null);
        String clinic = createUnit(api, "外来", first, null);
        String old = createUnit(api, "旧病棟", first, null);
        String committee = createUnit(api, "委員会", first, "committee");
        createUnit(api, "部会", committee, "committee");
        assertOk(api.postWithVersion("/reorganizations", "{\"effectiveDate\": \"2023-04-01\", \"steps\": [{\"op\": "
                + "\"succeed\", \"id\": \"" + old + "\", \"successorIds\": [\"" + ward + "\"]}]}"));
        JsonNode hired = Api.jsonBody(api.postJson("/staff", "{\"userId\": \"" + nurse + "\", \"orgUnitId\": \"" + ward
                + "\", \"employerId\": \"" + first + "\", \"validFrom\": \"2020-04-01\", "
                + "\"contractEndDate\": \"2030-03-31\"}"));
        String periodOfService = hired.get("periodOfService").get("id").asText();
        String assignment = hired.get("assignment").get("id").asText();
        JsonNode boss = Api.jsonBody(api.postJson("/staff",
                "{\"userId\": \"" + doctor + "\", \"orgUnitId\": \"" + clinic
                + "\", \"employerId\": \"" + first + "\", \"validFrom\": \"2020-04-01\"}"));
        assertOk(api.postJson("/reporting-lines",
                "{\"assignmentId\": \"" + assignment + "\", \"managerUserId\": \"" + doctor
                + "\", \"validFrom\": \"2020-04-01\"}"));
        assertOk(api.postJson("/unit-roles",
                "{\"periodOfServiceId\": \"" + boss.get("periodOfService").get("id").asText()
                + "\", \"orgUnitId\": \"" + committee + "\", \"role\": \"chair\", \"validFrom\": \"2020-04-01\"}"));
        assertOk(api.postWithVersion("/periods-of-service/" + periodOfService + "/leave",
                "{\"validFrom\": \"2021-04-01\", "
                + "\"validTo\": \"2021-10-01\", \"reason\": \"parental\"}"));
        assertOk(api.postWithVersion("/assignments/" + assignment + "/move", "{\"orgUnitId\": \"" + clinic
                + "\", \"validFrom\": \"2022-04-01\"}"));
        assertOk(api.postWithVersion("/periods-of-service/" + periodOfService + "/transfer",
                "{\"employerId\": \"" + second
                + "\", \"validFrom\": \"2024-04-01\", \"endReason\": \"transfer\"}"));
        ObjectNode before = RealmExportIT.exportRealm(api);
        assertTrue(before.get("periodsOfService").findValuesAsText("continuesPeriodOfServiceId").contains(
                periodOfService), before.toString());
        // A read works out the assignments that end on the start of each one, so the export has no link.
        assertEquals(List.of(), before.get("assignments").findValuesAsText("continuesAssignmentId"));

        TestRealm target = TestRealm.newRealm("restore-rules-target");
        target.createUser("nurse");
        target.createUser("doctor");
        source.removeRealm();
        try {
            assertOk(target.api.postJson("/restore", JSON.writeValueAsString(before)));
            assertEquals(before, RealmExportIT.exportRealm(target.api));
        } finally {
            target.removeRealm();
        }
    }
}
