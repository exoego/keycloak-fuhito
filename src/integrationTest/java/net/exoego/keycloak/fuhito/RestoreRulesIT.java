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
     * A change of a document at a JSON pointer, as {@link RestoreKeysIT#change} makes it.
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

        Map<String, String> params() {
            Map<String, String> params = new HashMap<>(Map.of("list", list, "id", RestoreIds.uuid(id), "field",
                    field));
            if (rule != null) {
                params.put("rule", rule);
            }
            return params;
        }
    }

    static Change at(String at, String row) {
        return new Change(at, row);
    }

    static Case breaks(String list, String id, String field, String rule, Change... changes) {
        return new Case(list, id, field, rule, List.of(changes));
    }

    static String item(String id, String kind, String marks) {
        return "{\"id\": \"" + id + "\", \"kind\": \"" + kind + "\", \"code\": \"" + id + "\", " + marks
                + "\"attributes\": {}, \"versions\": [{\"id\": \"n-" + id + "\", " + NAMES + "}]}";
    }

    // Each case fails before anything is written. So the document restores into the realm at the end.
    static void assertEachBreaks(String prefix, List<Case> cases) throws Exception {
        TestRealm target = RestoreKeysIT.target(prefix);
        try {
            assertAll(cases.stream().map(rule -> (Executable) () -> {
                ObjectNode document = RestoreKeysIT.document();
                for (Change change : rule.changes()) {
                    RestoreKeysIT.change(document, change.at(), change.row());
                }
                HttpResponse<String> response = target.api.post("/restore", JSON.writeValueAsString(document));
                assertEquals(400, response.statusCode(), rule + " " + response.body());
                JsonNode error = Api.json(response);
                assertEquals("restore.bad_value", error.get("error").asText(), response.body());
                assertEquals(JSON.valueToTree(rule.params()), error.get("params"), response.body());
            }));
            HttpResponse<String> restored = target.api.post("/restore",
                    JSON.writeValueAsString(RestoreKeysIT.document()));
            assertEquals(200, restored.statusCode(), restored.body());
        } finally {
            target.remove();
        }
    }

    // The unit tests have a case for each rule. This one shows what the endpoint answers.
    @Test
    void aRowThatBreaksARuleOfAWriteFailsTheRestoreAndNothingIsWritten() throws Exception {
        assertEachBreaks("restore-rule", List.of(
                breaks("assignments", "r-1", "validTo", "assignment.org_unit_not_valid",
                        at("/assignments/0/periods/0", "{\"orgUnitId\": \"u-3\"}"))));
    }

    private static void ok(HttpResponse<String> response) {
        assertTrue(response.statusCode() < 300, response.statusCode() + " " + response.body());
    }

    private static String id(HttpResponse<String> response) throws Exception {
        ok(response);
        return Api.json(response).get("id").asText();
    }

    private static String unit(Api api, String name, String parentId, String unitType) throws Exception {
        return id(api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name
                + "\"}}, \"parentId\": \"" + parentId + "\", \"validFrom\": \"2020-04-01\""
                + (unitType == null ? "" : ", \"unitType\": \"" + unitType + "\"") + "}"));
    }

    @Test
    void anExportWithMovesTransfersAMergerAndLateralUnitsRestoresAsItWas() throws Exception {
        TestRealm source = TestRealm.create("restore-rules-export");
        Api api = source.api;
        String first = source.legalEntity("第一法人");
        String second = source.legalEntity("第二法人");
        String nurse = source.user("nurse");
        String doctor = source.user("doctor");
        source.refItem("END_REASON", "transfer", "転籍");
        source.refItem("LEAVE_REASON", "parental", "育児休業");
        source.refItem("UNIT_ROLE", "chair", "委員長");
        ok(api.post("/ref-items", "{\"kind\": \"UNIT_TYPE\", \"code\": \"committee\", \"lateral\": true, " + NAMES
                + "}"));
        String ward = unit(api, "病棟", first, null);
        String clinic = unit(api, "外来", first, null);
        String old = unit(api, "旧病棟", first, null);
        String committee = unit(api, "委員会", first, "committee");
        unit(api, "部会", committee, "committee");
        ok(api.postWithVersion("/reorganizations", "{\"effectiveDate\": \"2023-04-01\", \"steps\": [{\"op\": "
                + "\"succeed\", \"id\": \"" + old + "\", \"successorIds\": [\"" + ward + "\"]}]}"));
        JsonNode hired = Api.json(api.post("/staff", "{\"userId\": \"" + nurse + "\", \"orgUnitId\": \"" + ward
                + "\", \"employerId\": \"" + first + "\", \"validFrom\": \"2020-04-01\", "
                + "\"contractEndDate\": \"2030-03-31\"}"));
        String periodOfService = hired.get("periodOfService").get("id").asText();
        String assignment = hired.get("assignment").get("id").asText();
        JsonNode boss = Api.json(api.post("/staff", "{\"userId\": \"" + doctor + "\", \"orgUnitId\": \"" + clinic
                + "\", \"employerId\": \"" + first + "\", \"validFrom\": \"2020-04-01\"}"));
        ok(api.post("/reporting-lines", "{\"assignmentId\": \"" + assignment + "\", \"managerUserId\": \"" + doctor
                + "\", \"validFrom\": \"2020-04-01\"}"));
        ok(api.post("/unit-roles", "{\"periodOfServiceId\": \"" + boss.get("periodOfService").get("id").asText()
                + "\", \"orgUnitId\": \"" + committee + "\", \"role\": \"chair\", \"validFrom\": \"2020-04-01\"}"));
        ok(api.postWithVersion("/periods-of-service/" + periodOfService + "/leave", "{\"validFrom\": \"2021-04-01\", "
                + "\"validTo\": \"2021-10-01\", \"reason\": \"parental\"}"));
        ok(api.postWithVersion("/assignments/" + assignment + "/move", "{\"orgUnitId\": \"" + clinic
                + "\", \"validFrom\": \"2022-04-01\"}"));
        ok(api.postWithVersion("/periods-of-service/" + periodOfService + "/transfer", "{\"employerId\": \"" + second
                + "\", \"validFrom\": \"2024-04-01\", \"endReason\": \"transfer\"}"));
        ObjectNode before = RealmExportIT.export(api);
        assertTrue(before.get("periodsOfService").findValuesAsText("continuesPeriodOfServiceId").contains(
                periodOfService), before.toString());
        // A read works out the assignments that end on the start of each one, so the export has no link.
        assertEquals(List.of(), before.get("assignments").findValuesAsText("continuesAssignmentId"));

        TestRealm target = TestRealm.create("restore-rules-target");
        target.user("nurse");
        target.user("doctor");
        source.remove();
        try {
            ok(target.api.post("/restore", JSON.writeValueAsString(before)));
            assertEquals(before, RealmExportIT.export(target.api));
        } finally {
            target.remove();
        }
    }
}
