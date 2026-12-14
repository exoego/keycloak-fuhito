package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * A read of an assignment lists the assignments of the same person, in any period of service, that end on its start
 * with the same primary flag.
 */
class EndedOnStartIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static TestRealm realm;
    private static Api api;
    private static String ward;
    private static String clinic;
    private static String lab;

    @BeforeAll
    static void createTheUnits() throws Exception {
        realm = TestRealm.withEmployer("ended-on-start");
        api = realm.api;
        ward = createUnit(api, "病棟");
        clinic = createUnit(api, "外来");
        lab = createUnit(api, "検査科");
    }

    private static String createUnit(Api api, String name) throws Exception {
        return createdId(api.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name
                + "\"}}, \"validFrom\": \"2020-04-01\"}"));
    }

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static String periodOfService(Api api, String userId, String employerId) throws Exception {
        String employer = employerId == null ? "" : ", \"employerId\": \"" + employerId + "\"";
        return createdId(api.postJson("/periods-of-service",
                "{\"userId\": \"" + userId + "\", \"validFrom\": \"2020-04-01\""
                + employer + "}"));
    }

    private static String createAssignment(Api api, String periodOfServiceId, String orgUnitId, String from, String to,
            boolean primary) throws Exception {
        return createdId(api.postJson("/assignments", assignmentBody(periodOfServiceId, orgUnitId, from, to, primary)));
    }

    private static String assignmentBody(String periodOfServiceId, String orgUnitId, String from, String to,
            boolean primary) {
        return "{\"periodOfServiceId\": \"" + periodOfServiceId + "\", \"orgUnitId\": \"" + orgUnitId
                + "\", \"validFrom\": \""
                + from + "\"" + (to == null ? "" : ", \"validTo\": \"" + to + "\"") + ", \"primary\": " + primary
                + "}";
    }

    // The IDs in endedOnStart, or none when a read leaves it out.
    private static List<String> endedOnStartIn(JsonNode read) {
        assertFalse(read.has("endedOnStart") && read.get("endedOnStart").isEmpty(), read.toString());
        return read.path("endedOnStart").findValuesAsText("assignmentId");
    }

    private static List<String> endedOnStartOf(Api api, String assignmentId) throws Exception {
        HttpResponse<String> read = api.sendGet("/assignments/" + assignmentId);
        assertEquals(200, read.statusCode(), read.body());
        return endedOnStartIn(Api.jsonBody(read));
    }

    private static JsonNode onlyEntryOf(JsonNode list, String assignmentId) {
        List<JsonNode> found = new ArrayList<>();
        for (JsonNode entry : list) {
            String id = entry.has("assignmentId") ? entry.get("assignmentId").asText() : entry.get("id").asText();
            if (id.equals(assignmentId)) {
                found.add(entry);
            }
        }
        assertEquals(1, found.size(), list.toString());
        return found.getFirst();
    }

    private static List<String> sortedIds(String... ids) {
        return List.of(ids).stream().sorted().toList();
    }

    @Test
    void aMoveGivesTheNewAssignmentTheOldOneInEveryRead() throws Exception {
        String user = realm.createUser("moved");
        String periodOfService = periodOfService(api, user, null);
        String old = createAssignment(api, periodOfService, ward, "2020-04-01", null, true);

        HttpResponse<String> move = api.postWithVersion("/assignments/" + old + "/move", "{\"orgUnitId\": \""
                + clinic + "\", \"validFrom\": \"2026-04-01\"}");

        assertEquals(201, move.statusCode(), move.body());
        JsonNode started = Api.jsonBody(move).get("started");
        String next = started.get("id").asText();
        JsonNode entry = started.get("endedOnStart").get(0);
        assertEquals(List.of(old, ward, "true"), List.of(entry.get("assignmentId").asText(),
                entry.get("orgUnitId").asText(), entry.get("primary").asText()));
        assertEquals(List.of(old), endedOnStartOf(api, next));
        // A read leaves out the list when no assignment ends on the start.
        assertFalse(Api.jsonBody(api.sendGet("/assignments/" + old)).has("endedOnStart"));
        assertFalse(Api.jsonBody(move).get("ended").has("endedOnStart"));

        // Every list of assignments has it too.
        String person = Api.jsonBody(api.sendGet("/users/" + user + "/history")).get("personId").asText();
        for (String path : List.of("/assignments?asOf=2026-04-01&orgUnitId=" + clinic,
                "/org-units/" + clinic + "/members?asOf=2026-04-01", "/people/" + person + "/assignments?asOf=2026-04-01",
                "/users/" + user + "/assignments?asOf=2026-04-01")) {
            HttpResponse<String> list = api.sendGet(path);
            assertEquals(200, list.statusCode(), list.body());
            assertEquals(List.of(old), endedOnStartIn(onlyEntryOf(Api.jsonBody(list), next)), path);
        }
        for (String path : List.of("/people/" + person + "/history", "/users/" + user + "/history")) {
            JsonNode assignments = Api.jsonBody(api.sendGet(path)).get("assignments");
            assertEquals(List.of(old), endedOnStartIn(onlyEntryOf(assignments, next)), path);
            assertEquals(List.of(), endedOnStartIn(onlyEntryOf(assignments, old)), path);
        }
        HttpResponse<String> before = api.sendGet("/assignments?asOf=2026-03-31&orgUnitId=" + ward);
        assertEquals(List.of(), endedOnStartIn(onlyEntryOf(Api.jsonBody(before), old)));
    }

    // Assignment A holds until September, and C starts then. A move of A in June adds A2, which ends when C starts.
    @Test
    void aMoveBeforeALaterAssignmentGivesThatOneTheNewAssignment() throws Exception {
        String periodOfService = periodOfService(api, realm.createUser("later-first"), null);
        String a = createAssignment(api, periodOfService, ward, "2026-04-01", "2027-09-01", true);
        String c = createAssignment(api, periodOfService, lab, "2027-09-01", null, true);
        assertEquals(List.of(a), endedOnStartOf(api, c));

        HttpResponse<String> move = api.postWithVersion("/assignments/" + a + "/move", "{\"orgUnitId\": \""
                + clinic + "\", \"validFrom\": \"2027-06-01\"}");

        assertEquals(201, move.statusCode(), move.body());
        String a2 = Api.jsonBody(move).get("started").get("id").asText();
        assertEquals("2027-09-01", Api.jsonBody(move).get("started").get("validTo").asText());
        assertEquals(List.of(a2), endedOnStartOf(api, c));
        assertEquals(List.of(a), endedOnStartOf(api, a2));
        assertEquals(List.of(), endedOnStartOf(api, a));
        // Two primary assignments of one period of service never share a date, also when an end moves later.
        for (String id : List.of(a2, a)) {
            HttpResponse<String> later = api.putWithVersion("/assignments/" + id + "/end",
                    "{\"validTo\": \"2027-12-01\"}");
            assertEquals(409, later.statusCode(), later.body());
            assertEquals("assignment.primary_exists", Api.jsonBody(later).get("error").asText());
            HttpResponse<String> open = api.deleteWithVersion("/assignments/" + id + "/end");
            assertEquals(409, open.statusCode(), open.body());
            assertEquals("assignment.primary_exists", Api.jsonBody(open).get("error").asText());
        }
        assertEquals(List.of(a2), endedOnStartOf(api, c));
    }

    @Test
    void everyAssignmentThatEndsOnTheStartWithTheSameFlagCounts() throws Exception {
        String periodOfService = periodOfService(api, realm.createUser("two-posts"), null);
        String primary = createAssignment(api, periodOfService, ward, "2020-04-01", "2026-04-01", true);
        String lab2020 = createAssignment(api, periodOfService, lab, "2020-04-01", "2026-04-01", false);
        String clinic2020 = createAssignment(api, periodOfService, clinic, "2020-04-01", "2026-04-01", false);

        String nextPrimary = createAssignment(api, periodOfService, clinic, "2026-04-01", null, true);
        String nextPost = createAssignment(api, periodOfService, ward, "2026-04-01", null, false);
        String afterGap = createAssignment(api, periodOfService, lab, "2026-05-01", null, false);

        assertEquals(List.of(primary), endedOnStartOf(api, nextPrimary));
        assertEquals(sortedIds(lab2020, clinic2020), endedOnStartOf(api, nextPost));
        assertEquals(List.of(), endedOnStartOf(api, afterGap));
    }

    @Test
    void anAssignmentOfAnotherPeriodOfServiceOfThePersonCountsAndOneOfAnotherPersonDoesNot() throws Exception {
        // A rehire. A person has one period of service at one employer on a date.
        String user = realm.createUser("rehired");
        String first = createdId(api.postJson("/periods-of-service", "{\"userId\": \"" + user + "\", \"validFrom\": "
                + "\"2020-04-01\", \"validTo\": \"2026-04-01\"}"));
        String second = createdId(api.postJson("/periods-of-service", "{\"userId\": \"" + user + "\", \"validFrom\": "
                + "\"2026-04-01\"}"));
        String other = periodOfService(api, realm.createUser("someone-else"), null);
        String ofFirst = createAssignment(api, first, ward, "2020-04-01", "2026-04-01", false);
        createAssignment(api, other, ward, "2020-04-01", "2026-04-01", false);

        String ofSecond = createAssignment(api, second, clinic, "2026-04-01", null, false);

        assertEquals(List.of(ofFirst), endedOnStartOf(api, ofSecond));
    }

    @Test
    void aTransferAndAMergerGiveTheCopyTheOldAssignment() throws Exception {
        TestRealm group = TestRealm.newRealm("ended-on-start-transfer");
        try {
            Api groupApi = group.api;
            String x = group.legalEntity("医療法人X会");
            String y = group.legalEntity("株式会社Yサービス");
            String z = group.legalEntity("株式会社Zケア");
            String unit = createUnit(groupApi, "病棟");
            String sato = periodOfService(groupApi, group.createUser("sato"), x);
            String ofSato = createAssignment(groupApi, sato, unit, "2020-04-01", null, true);
            String suzukiUser = group.createUser("suzuki");
            String suzuki = periodOfService(groupApi, suzukiUser, x);
            String ofSuzuki = createAssignment(groupApi, suzuki, unit, "2020-04-01", null, true);

            HttpResponse<String> transfer = groupApi.postWithVersion("/periods-of-service/" + sato + "/transfer",
                    "{\"employerId\": \"" + y + "\", \"validFrom\": \"2026-04-01\"}");
            assertEquals(201, transfer.statusCode(), transfer.body());
            JsonNode copy = Api.jsonBody(transfer).get("assignments").get(0);
            assertEquals(List.of(ofSato), endedOnStartIn(copy));
            assertEquals(List.of(ofSato), endedOnStartOf(groupApi, copy.get("id").asText()));

            HttpResponse<String> merger = groupApi.postJson("/periods-of-service/transfers",
                    "{\"fromEmployerId\": \"" + x
                    + "\", \"toEmployerId\": \"" + z + "\", \"validFrom\": \"2027-04-01\"}");
            assertEquals(201, merger.statusCode(), merger.body());
            String started = Api.jsonBody(merger).get("periodsOfService").get(0).get("startedPeriodOfServiceId")
                    .asText();
            List<String> copies = new ArrayList<>();
            for (JsonNode read
                    : Api.jsonBody(groupApi.sendGet("/users/" + suzukiUser + "/history")).get("assignments")) {
                if (read.get("periodOfServiceId").asText().equals(started)) {
                    copies.add(read.get("id").asText());
                    assertEquals(List.of(ofSuzuki), endedOnStartIn(read));
                }
            }
            assertEquals(1, copies.size());
        } finally {
            group.removeRealm();
        }
    }

    // A read of an assignment is the body of a create. Another list fails, and the create writes nothing.
    @Test
    void aReadIsTheBodyOfACreateAndAnotherListFails() throws Exception {
        String user = realm.createUser("read-as-body");
        String periodOfService = periodOfService(api, user, null);
        String old = createAssignment(api, periodOfService, ward, "2020-04-01", "2026-04-01", false);
        String next = createAssignment(api, periodOfService, clinic, "2026-04-01", null, false);
        ObjectNode read = (ObjectNode) Api.jsonBody(api.sendGet("/assignments/" + next));
        assertEquals(204, api.deleteWithVersion("/assignments/" + next).statusCode());

        String again = createdId(api.postJson("/assignments", read.toString()));

        assertEquals(List.of(old), endedOnStartOf(api, again));
        assertEquals(204, api.deleteWithVersion("/assignments/" + again).statusCode());
        int before = Api.jsonBody(api.sendGet("/users/" + user + "/history")).get("assignments").size();
        String ofRead = "[{\"assignmentId\": \"" + old + "\", \"orgUnitId\": \"" + ward + "\", \"primary\": false}]";
        assertEquals(JSON.readTree(ofRead), read.get("endedOnStart"));
        List<String> wrong = List.of(
                "[{\"assignmentId\": \"" + old + "\", \"orgUnitId\": \"" + ward + "\", \"primary\": true}]",
                "[{\"assignmentId\": \"" + old + "\", \"orgUnitId\": \"" + lab + "\", \"primary\": false}]",
                "[{\"assignmentId\": \"" + old + "\", \"orgUnitId\": \"" + ward + "\"}]",
                "[{\"assignmentId\": \"nope\", \"orgUnitId\": \"" + ward + "\", \"primary\": false}]",
                "[{\"assignmentId\": \"" + old + "\", \"orgUnitId\": \"" + ward + "\", \"primary\": false}, "
                        + "{\"assignmentId\": \"" + old + "\", \"orgUnitId\": \"" + ward + "\", \"primary\": false}]");
        for (String list : wrong) {
            ObjectNode body = read.deepCopy();
            body.set("endedOnStart", JSON.readTree(list));
            HttpResponse<String> failed = api.postJson("/assignments", body.toString());
            assertEquals(400, failed.statusCode(), list + " " + failed.body());
            assertEquals(List.of("invalid.value_fixed", "endedOnStart"), List.of(
                    Api.jsonBody(failed).get("error").asText(),
                    Api.jsonBody(failed).get("params").get("field").asText()));
        }
        // A new assignment that starts after a gap has none, so a list fails there too.
        ObjectNode gap = (ObjectNode) JSON.readTree(assignmentBody(periodOfService, clinic, "2026-05-01", null, false));
        gap.set("endedOnStart", JSON.readTree(ofRead));
        HttpResponse<String> afterGap = api.postJson("/assignments", gap.toString());
        assertEquals(400, afterGap.statusCode(), afterGap.body());
        assertEquals("invalid.value_fixed", Api.jsonBody(afterGap).get("error").asText());
        assertEquals(before, Api.jsonBody(api.sendGet("/users/" + user + "/history")).get("assignments").size());
    }

    @Test
    void anImportRowCannotNameTheAssignmentThatItContinues() throws Exception {
        String periodOfService = periodOfService(api, realm.createUser("import-row"), null);
        for (String field : List.of("continuesAssignmentId", "continuesAssignmentExternalId")) {
            HttpResponse<String> imported = api.postJson("/imports", "{\"effectiveDate\": \"2026-04-01\", \"source\": "
                    + "\"sheet\", \"assignments\": [{\"externalId\": \"A\", \"periodOfServiceId\": \"" + periodOfService
                    + "\", \"orgUnitId\": \"" + ward + "\", \"" + field + "\": \"x\"}]}");
            assertEquals(400, imported.statusCode(), imported.body());
            assertEquals("invalid.unknown_key", Api.jsonBody(imported).get("error").asText(), imported.body());
        }
    }
}
