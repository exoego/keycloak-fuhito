package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreIds.uuidOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * A field that means something only with another field fails when the other field is missing, and the write
 * writes nothing.
 */
class UnusedFieldsIT {

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static String createUnit(Api api, String name, String parentId) throws Exception {
        String parent = parentId == null ? "" : ", \"parentId\": \"" + parentId + "\"";
        return createdId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \""
                + name + "\"}}, \"validFrom\": \"2026-04-01\"" + parent + "}"));
    }

    // The status, the code, and the values of the error, so that one assertion shows every case.
    private static String outcomeOf(HttpResponse<String> response, String... params) throws Exception {
        JsonNode body = Api.jsonBody(response);
        StringBuilder outcome = new StringBuilder().append(response.statusCode()).append(' ')
                .append(body.path("error").asText());
        for (String param : params) {
            outcome.append(' ').append(body.path("params").path(param).asText());
        }
        return outcome.toString();
    }

    @Test
    void aPromotionWithAnAssignmentAndNoJobTitleOrHeadFailsAndWritesNothing() throws Exception {
        TestRealm realm = TestRealm.withEmployer("unused-promotion");
        Api api = realm.api;
        realm.refItem("GRADE", "g1", "1級");
        realm.refItem("GRADE", "g2", "2級");
        realm.refItem("JOB_TITLE", "chief", "主任");
        String ward = createUnit(api, "病棟", null);
        JsonNode nurse = Api.jsonBody(api.postJson("/staff",
                "{\"userId\": \"" + realm.createUser("nurse") + "\", \"orgUnitId\": \""
                + ward + "\", \"validFrom\": \"2026-04-01\", \"grade\": \"g1\"}"));
        String periodOfService = nurse.get("periodOfService").get("id").asText();
        String own = nurse.get("assignment").get("id").asText();
        String ofOther = Api.jsonBody(api.postJson("/staff",
                "{\"userId\": \"" + realm.createUser("other") + "\", \"orgUnitId\": \""
                + ward + "\", \"validFrom\": \"2026-04-01\"}")).get("assignment").get("id").asText();
        String path = "/periods-of-service/" + periodOfService + "/promotion";
        ObjectNode before = RealmExportIT.exportRealm(api);

        List<String> expected = new ArrayList<>();
        List<String> got = new ArrayList<>();
        for (String assignmentId : List.of(own, ofOther, uuidOf("nope"))) {
            for (String grade : List.of(", \"grade\": \"g2\"", "")) {
                expected.add(assignmentId + grade + " 400 period_of_service.promotion_assignment_unused "
                        + assignmentId);
                got.add(assignmentId + grade + " " + outcomeOf(api.postWithVersion(path, "{\"validFrom\": "
                        + "\"2026-10-01\", \"assignmentId\": \"" + assignmentId + "\"" + grade + "}"), "assignmentId"));
            }
            // With a job title, the assignment must be one of the period of service on the date.
            if (!assignmentId.equals(own)) {
                expected.add(assignmentId + " chief 400 period_of_service.assignment_not_on " + assignmentId);
                got.add(assignmentId + " chief " + outcomeOf(api.postWithVersion(path,
                        "{\"validFrom\": \"2026-10-01\", "
                        + "\"grade\": \"g2\", \"jobTitle\": \"chief\", \"assignmentId\": \"" + assignmentId + "\"}"),
                        "assignmentId"));
            }
        }
        assertEquals(expected, got);
        String body = "{\"validFrom\": \"2026-10-01\", \"grade\": \"g2\", \"assignmentId\": \"" + own + "\"}";
        assertEquals("The assignment \"" + own + "\" in assignmentId needs jobTitle or head in the same promotion.",
                Api.jsonBody(api.postWithVersion(path, body)).get("message").asText());
        assertEquals("assignmentId の所属「" + own + "」は、同じ昇進で jobTitle か head を指定するときだけ指定できます。",
                Api.jsonBody(api.withAcceptLanguage("ja").postWithVersion(path, body)).get("message").asText());
        assertEquals(before, RealmExportIT.exportRealm(api));

        HttpResponse<String> promoted = api.postWithVersion(path, "{\"validFrom\": \"2026-10-01\", \"grade\": \"g2\", "
                + "\"jobTitle\": \"chief\", \"assignmentId\": \"" + own + "\"}");
        assertEquals(200, promoted.statusCode(), promoted.body());
        assertEquals("g2", Api.jsonBody(promoted).get("periodOfService").get("terms").get(1).get("grade").asText());
        assertEquals(own, Api.jsonBody(promoted).get("assignment").get("id").asText());
        assertEquals("chief", Api.jsonBody(promoted).get("assignment").get("periods").get(1).get("jobTitle").asText());
        HttpResponse<String> onlyGrade = api.postWithVersion(path,
                "{\"validFrom\": \"2027-04-01\", \"grade\": \"g1\"}");
        assertEquals(200, onlyGrade.statusCode(), onlyGrade.body());
        assertEquals(3, Api.jsonBody(onlyGrade).get("periodOfService").get("terms").size());
        assertFalse(Api.jsonBody(onlyGrade).has("assignment"));
    }

    @Test
    void aSwitchOfAnAssignmentThatIsNotPrimaryFailsAndWritesNothing() throws Exception {
        TestRealm realm = TestRealm.withEmployer("unused-switch");
        Api api = realm.api;
        String ward = createUnit(api, "病棟", null);
        String clinic = createUnit(api, "外来", null);
        String office = createUnit(api, "事務室", null);
        String periodOfService = createdId(api.postJson("/periods-of-service",
                "{\"userId\": \"" + realm.createUser("nurse")
                + "\", \"validFrom\": \"2026-04-01\"}"));
        String start = "{\"periodOfServiceId\": \"" + periodOfService + "\", \"orgUnitId\": \"";
        String main = createdId(api.postJson("/assignments", start + ward + "\", \"validFrom\": \"2026-04-01\", "
                + "\"primary\": true}"));
        String side = createdId(api.postJson("/assignments", start + clinic + "\", \"validFrom\": \"2026-04-01\"}"));
        ObjectNode before = RealmExportIT.exportRealm(api);

        List<String> expected = new ArrayList<>();
        List<String> got = new ArrayList<>();
        for (String primary : List.of("", ", \"primary\": false")) {
            expected.add("add" + primary + " 400 assignment.switch_primary_unused");
            got.add("add" + primary + " " + outcomeOf(api.postJson("/assignments",
                    start + office + "\", \"validFrom\": "
                    + "\"2027-04-01\", \"switchPrimary\": true" + primary + "}")));
            expected.add("change" + primary + " 400 assignment.switch_primary_unused");
            got.add("change" + primary + " " + outcomeOf(api.putWithVersion("/assignments/" + side + "/details",
                    "{\"validFrom\": \"2027-04-01\", \"switchPrimary\": true" + primary + "}")));
        }
        assertEquals(expected, got);
        String body = start + office + "\", \"validFrom\": \"2027-04-01\", \"switchPrimary\": true}";
        assertEquals("switchPrimary needs primary true. Only a primary assignment takes the flag from other "
                + "assignments.", Api.jsonBody(api.postJson("/assignments", body)).get("message").asText());
        assertEquals("switchPrimary は primary が true のときだけ指定できます。主務の所属だけがほかの所属から主務のフラグを取ります。",
                Api.jsonBody(api.withAcceptLanguage("ja").postJson("/assignments", body)).get("message").asText());
        assertEquals(before, RealmExportIT.exportRealm(api));

        // False needs no primary flag, and true with it takes the flag.
        createdId(api.postJson("/assignments", start + office + "\", \"validFrom\": \"2027-04-01\", "
                + "\"switchPrimary\": false}"));
        HttpResponse<String> switched = api.putWithVersion("/assignments/" + side + "/details",
                "{\"validFrom\": \"2027-04-01\", \"primary\": true, \"switchPrimary\": true}");
        assertEquals(200, switched.statusCode(), switched.body());
        assertEquals(List.of("true", "false"),
                Api.jsonBody(api.sendGet("/assignments/" + main)).get("periods").findValuesAsText("primary"));
    }

    @Test
    void aReorganizationStepWithAFieldThatItsOperationDoesNotReadFailsAndWritesNothing() throws Exception {
        Api api = TestRealm.newRealm("unused-reorganization").api;
        String root = createUnit(api, "病院", null);
        String name = "\"names\": {\"ja\": {\"name\": \"新病棟\"}}";
        Map<String, String> steps = new LinkedHashMap<>();
        steps.put("create id", "{\"op\": \"create\", \"id\": \"%1$s\", \"primaryLanguage\": \"ja\", " + name + "}");
        steps.put("change ref", "{\"op\": \"change\", \"ref\": \"x\", \"id\": \"%1$s\", \"primaryLanguage\": \"ja\", "
                + name + "}");
        steps.put("change parentId", "{\"op\": \"change\", \"id\": \"%1$s\", \"primaryLanguage\": \"ja\", " + name
                + ", \"parentId\": \"%2$s\"}");
        steps.put("move names", "{\"op\": \"move\", \"id\": \"%1$s\", \"parentId\": \"%2$s\", " + name + "}");
        steps.put("move displayOrder", "{\"op\": \"move\", \"id\": \"%1$s\", \"parentId\": \"%2$s\", "
                + "\"displayOrder\": 1}");
        steps.put("move version", "{\"op\": \"move\", \"unitRef\": \"new\", \"version\": 1, \"parentId\": \"%2$s\"}");
        steps.put("end ref", "{\"op\": \"end\", \"ref\": \"gone\", \"id\": \"%1$s\"}");
        steps.put("end successorIds", "{\"op\": \"end\", \"id\": \"%1$s\", \"successorIds\": [\"%2$s\"]}");
        steps.put("succeed code", "{\"op\": \"succeed\", \"id\": \"%1$s\", \"successorIds\": [\"%2$s\"], "
                + "\"code\": \"x\"}");
        // Each case has units of its own, so that a step that ran does not change another case.
        Map<String, String[]> units = new LinkedHashMap<>();
        for (String step : steps.keySet()) {
            units.put(step, new String[] {createUnit(api, step + " A", root), createUnit(api, step + " B", root)});
        }
        ObjectNode before = RealmExportIT.exportRealm(api);

        List<String> expected = new ArrayList<>();
        List<String> got = new ArrayList<>();
        for (Map.Entry<String, String> step : steps.entrySet()) {
            String[] own = units.get(step.getKey());
            String[] opAndField = step.getKey().split(" ", -1);
            HttpResponse<String> response = api.postWithVersion("/reorganizations", "{\"effectiveDate\": "
                    + "\"2027-04-01\", \"steps\": [{\"op\": \"create\", \"ref\": \"new\", \"primaryLanguage\": \"ja\", "
                    + "\"names\": {\"ja\": {\"name\": \"新設\"}}, \"parentId\": \"" + root + "\"}, "
                    + step.getValue().formatted(own[0], own[1]) + "]}");
            expected.add(step.getKey() + " 400 reorganization.field_unused " + opAndField[1] + " " + opAndField[0]
                    + " 1");
            got.add(step.getKey() + " " + outcomeOf(response, "field", "op", "step"));
        }
        assertEquals(expected, got);
        String body = "{\"effectiveDate\": \"2027-04-01\", \"steps\": [" + steps.get("end successorIds")
                .formatted((Object[]) units.get("end successorIds")) + "]}";
        assertEquals("This end step does not use successorIds. Leave it out.",
                Api.jsonBody(api.postWithVersion("/reorganizations", body)).get("message").asText());
        assertEquals("この end ステップは successorIds を使いません。指定しないでください。",
                Api.jsonBody(api.withAcceptLanguage("ja").postWithVersion("/reorganizations", body)).get("message")
                        .asText());
        assertEquals(before, RealmExportIT.exportRealm(api));

        HttpResponse<String> done = api.postWithVersion("/reorganizations", "{\"effectiveDate\": \"2027-04-01\", "
                + "\"steps\": [{\"op\": \"succeed\", \"id\": \"" + units.get("end successorIds")[0]
                + "\", \"successorIds\": [\"" + units.get("end successorIds")[1] + "\"]}]}");
        assertEquals(200, done.statusCode(), done.body());
    }
}
