package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Nurses whose assignments end on the start of another assignment of the same person. A write of one assignment
 * changes {@code endedOnStart} of the other one, which nobody wrote. The other one gets a new version and a
 * propagated change.
 */
class EndedOnStartChangesIT {

    // The server decides what today is. The container runs in UTC.
    private static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);

    private record Ward(TestRealm realm, Api api, String ward, String clinic, String lab) {

        String periodOfService(String user) throws Exception {
            return createdId(api.postJson("/periods-of-service",
                    "{\"userId\": \"" + user + "\", \"validFrom\": \"2020-04-01\"}"));
        }

        // A person has one period of service at one employer on a date, so a second contract is at another legal
        // entity. After this, a write of a new period of service must name its employer.
        String secondContract(String user) throws Exception {
            String other = realm.legalEntity("第二法人");
            return createdId(api.postJson("/periods-of-service",
                    "{\"userId\": \"" + user + "\", \"employerId\": \"" + other
                    + "\", \"validFrom\": \"2020-04-01\"}"));
        }

        String createAssignment(String periodOfServiceId, String orgUnitId, String from, String to, boolean primary)
                throws Exception {
            return createdId(api.postJson("/assignments",
                    assignmentBody(periodOfServiceId, orgUnitId, from, to, primary)));
        }
    }

    private static Ward newWard(String prefix) throws Exception {
        TestRealm realm = TestRealm.withEmployer(prefix);
        return new Ward(realm, realm.api, createUnit(realm.api, "病棟"), createUnit(realm.api, "外来"),
                createUnit(realm.api, "検査科"));
    }

    private static String createUnit(Api api, String name) throws Exception {
        return createdId(api.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name
                + "\"}}, \"validFrom\": \"2020-04-01\"}"));
    }

    private static String assignmentBody(String periodOfServiceId, String orgUnitId, String from, String to,
            boolean primary) {
        return "{\"periodOfServiceId\": \"" + periodOfServiceId + "\", \"orgUnitId\": \"" + orgUnitId
                + "\", \"validFrom\": \""
                + from + "\"" + (to == null ? "" : ", \"validTo\": \"" + to + "\"") + ", \"primary\": " + primary
                + "}";
    }

    private static JsonNode createdBody(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static String createdId(HttpResponse<String> response) throws Exception {
        return createdBody(response).get("id").asText();
    }

    private static JsonNode okBody(HttpResponse<String> response) throws Exception {
        assertEquals(200, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static List<String> endedOnStartOf(Api api, String assignmentId) throws Exception {
        return okBody(api.sendGet("/assignments/" + assignmentId)).path("endedOnStart")
                .findValuesAsText("assignmentId");
    }

    private static long lastSequence(Api api) throws Exception {
        long last = 0;
        for (JsonNode page = okBody(api.sendGet("/change-log?max=1000")); !page.isEmpty();
                page = okBody(api.sendGet("/change-log?max=1000&after=" + last))) {
            last = page.get(page.size() - 1).get("sequence").asLong();
        }
        return last;
    }

    // The propagated changes after a number, by the assignment, each with the path of the write that caused it.
    private static Map<String, String> propagatedAfter(Api api, long after) throws Exception {
        Map<Long, String> writes = new HashMap<>();
        Map<String, String> propagated = new TreeMap<>();
        for (JsonNode entry : okBody(api.sendGet("/change-log?max=1000&after=" + after))) {
            if (entry.get("kind").asText().equals("WRITE")) {
                writes.put(entry.get("sequence").asLong(), entry.get("resourcePath").asText());
            } else {
                assertEquals(List.of("FUHITO_ASSIGNMENT", "UPDATE", "WRITE"), List.of(
                        entry.get("resourceType").asText(), entry.get("operation").asText(),
                        entry.get("cause").asText()), entry.toString());
                assertFalse(entry.has("actorUserId"), entry.toString());
                propagated.put(entry.get("resourceId").asText(),
                        writes.get(entry.get("causeSequence").asLong()));
            }
        }
        return propagated;
    }

    private static Map<String, String> causedBy(String path, String... assignmentIds) {
        Map<String, String> caused = new TreeMap<>();
        for (String id : assignmentIds) {
            caused.put(id, path);
        }
        return caused;
    }

    // The case of #721. A move of A in September is stored first, and C starts then. A move of A in June adds A2,
    // which now ends on the start of C.
    @Test
    void anEarlierMoveAfterALaterOneGivesTheLaterAssignmentAPropagatedChange() throws Exception {
        Ward ward = newWard("ended-changes-moves");
        Api api = ward.api();
        String periodOfService = ward.periodOfService(ward.realm().createUser("moved"));
        String a = ward.createAssignment(periodOfService, ward.ward(), "2026-04-01", null, true);
        String c = createdBody(api.postWithVersion("/assignments/" + a + "/move", "{\"orgUnitId\": \"" + ward.lab()
                + "\", \"validFrom\": \"2027-09-01\"}")).get("started").get("id").asText();
        assertEquals(List.of(a), endedOnStartOf(api, c));
        long version = api.readVersion("/assignments/" + c);
        long last = lastSequence(api);
        DerivedReads reads = DerivedReads.beforeWrite(api);

        String a2 = createdBody(api.postWithVersion("/assignments/" + a + "/move", "{\"orgUnitId\": \""
                + ward.clinic() + "\", \"validFrom\": \"2027-06-01\"}")).get("started").get("id").asText();

        reads.assertEveryChangeIsLogged();
        assertEquals(List.of(a2), endedOnStartOf(api, c));
        assertEquals(version + 1, api.readVersion("/assignments/" + c));
        // The moved assignment and the new one have entries of writes, and no propagated change.
        assertEquals(causedBy("fuhito/assignments/" + a + "/move", c), propagatedAfter(api, last));
    }

    @Test
    void aClientThatHoldsAnOldReadOfTheNextAssignmentGets409AfterAnEndOfTheOneBefore() throws Exception {
        Ward ward = newWard("ended-changes-conflict");
        Api api = ward.api();
        String periodOfService = ward.periodOfService(ward.realm().createUser("conflict"));
        String a = ward.createAssignment(periodOfService, ward.ward(), "2026-04-01", "2027-04-01", false);
        String c = ward.createAssignment(periodOfService, ward.clinic(), "2027-04-01", null, false);
        long read = api.readVersion("/assignments/" + c);

        okBody(api.putWithVersion("/assignments/" + a + "/end", "{\"validTo\": \"2027-01-01\"}"));

        HttpResponse<String> stale = api.putJson("/assignments/" + c + "/end", "{\"version\": " + read
                + ", \"validTo\": \"2028-04-01\"}");
        assertEquals(409, stale.statusCode(), stale.body());
        assertEquals("version.conflict", Api.jsonBody(stale).get("error").asText());
        assertEquals(List.of(), endedOnStartOf(api, c));
    }

    @Test
    void anEarlierEndAndTheRemovalOfTheEndChangeTheAssignmentsThatStartOnTheOldAndOnTheNewEnd() throws Exception {
        Ward ward = newWard("ended-changes-end");
        Api api = ward.api();
        String periodOfService = ward.periodOfService(ward.realm().createUser("ended"));
        String a = ward.createAssignment(periodOfService, ward.ward(), "2026-04-01", "2027-10-01", false);
        String onOld = ward.createAssignment(periodOfService, ward.clinic(), "2027-10-01", null, false);
        String onNew = ward.createAssignment(periodOfService, ward.lab(), "2027-07-01", null, false);
        String unchanged = ward.createAssignment(periodOfService, ward.lab(), "2027-07-01", null, true);
        long last = lastSequence(api);
        DerivedReads reads = DerivedReads.beforeWrite(api);

        okBody(api.putWithVersion("/assignments/" + a + "/end", "{\"validTo\": \"2027-07-01\"}"));

        reads.assertEveryChangeIsLogged();
        assertEquals(List.of(List.of(), List.of(a), List.of()),
                List.of(endedOnStartOf(api, onOld), endedOnStartOf(api, onNew), endedOnStartOf(api, unchanged)));
        assertEquals(causedBy("fuhito/assignments/" + a + "/end", onOld, onNew), propagatedAfter(api, last));

        last = lastSequence(api);
        reads = DerivedReads.beforeWrite(api);
        okBody(api.deleteWithVersion("/assignments/" + a + "/end"));

        reads.assertEveryChangeIsLogged();
        assertEquals(List.of(), endedOnStartOf(api, onNew));
        assertEquals(causedBy("fuhito/assignments/" + a + "/end", onNew), propagatedAfter(api, last));
    }

    @Test
    void aDeleteChangesTheAssignmentThatStartsOnItsEnd() throws Exception {
        Ward ward = newWard("ended-changes-delete");
        Api api = ward.api();
        String periodOfService = ward.periodOfService(ward.realm().createUser("deleted"));
        String a = ward.createAssignment(periodOfService, ward.ward(), "2026-04-01", "2027-04-01", false);
        String next = ward.createAssignment(periodOfService, ward.clinic(), "2027-04-01", null, false);
        long last = lastSequence(api);
        DerivedReads reads = DerivedReads.beforeWrite(api);

        assertEquals(204, api.deleteWithVersion("/assignments/" + a).statusCode());

        reads.assertEveryChangeIsLogged();
        assertEquals(List.of(), endedOnStartOf(api, next));
        assertEquals(causedBy("fuhito/assignments/" + a, next), propagatedAfter(api, last));
    }

    @Test
    void aSwitchOfThePrimaryFlagAndAChangeOfTheFlagOfTheLastPeriodChangeTheAssignmentThatStartsOnTheEnd()
            throws Exception {
        Ward ward = newWard("ended-changes-primary");
        Api api = ward.api();
        String periodOfService = ward.periodOfService(ward.realm().createUser("switched"));
        String holder = ward.createAssignment(periodOfService, ward.ward(), "2026-04-01", "2027-04-01", true);
        String next = ward.createAssignment(periodOfService, ward.lab(), "2027-04-01", null, true);
        assertEquals(List.of(holder), endedOnStartOf(api, next));
        long last = lastSequence(api);
        DerivedReads reads = DerivedReads.beforeWrite(api);

        String taker = createdId(api.postJson("/assignments", assignmentBody(periodOfService, ward.clinic(),
                "2026-10-01", "2027-04-01", true)
                .replace("}", ", \"switchPrimary\": true}")));

        reads.assertEveryChangeIsLogged();
        assertEquals(List.of(taker), endedOnStartOf(api, next));
        // The holder gave up the flag and has an entry of a write. It gets no propagated change.
        assertEquals(causedBy("fuhito/assignments/" + taker, next), propagatedAfter(api, last));

        String post = ward.createAssignment(periodOfService, ward.ward(), "2028-04-01", "2029-04-01", false);
        String afterPost = ward.createAssignment(ward.periodOfService(ward.realm().createUser("other-contract")),
                ward.lab(), "2029-04-01", null, true);
        String ofPerson = ward.createAssignment(ward.secondContract(okBody(api.sendGet("/assignments/" + next))
                .get("userId")
                .asText()), ward.clinic(), "2029-04-01", null, true);
        last = lastSequence(api);
        reads = DerivedReads.beforeWrite(api);

        okBody(api.putWithVersion("/assignments/" + post + "/details", "{\"validFrom\": \"2028-10-01\", "
                + "\"primary\": true, \"switchPrimary\": true}"));

        reads.assertEveryChangeIsLogged();
        // The next assignment holds the flag until the date, and the post holds it after the date. The assignment of
        // another period of service of the person lists the post. One of another person does not.
        assertEquals(List.of(List.of(post), List.of()),
                List.of(endedOnStartOf(api, ofPerson), endedOnStartOf(api, afterPost)));
        assertEquals(causedBy("fuhito/assignments/" + post + "/details", ofPerson), propagatedAfter(api, last));
    }

    // The person has a second period of service, and its assignments start on the old and on the new end of the first
    // one.
    @Test
    void anEndOfAPeriodOfServiceChangesTheAssignmentsOfAnotherPeriodOfServiceOfThePerson() throws Exception {
        Ward ward = newWard("ended-changes-employment");
        Api api = ward.api();
        String user = ward.realm().createUser("two-contracts");
        String first = ward.periodOfService(user);
        String second = ward.secondContract(user);
        String a = ward.createAssignment(first, ward.ward(), "2020-04-01", "2028-04-01", false);
        String onOld = ward.createAssignment(second, ward.clinic(), "2028-04-01", null, false);
        String onNew = ward.createAssignment(second, ward.lab(), "2027-04-01", null, false);
        long last = lastSequence(api);
        DerivedReads reads = DerivedReads.beforeWrite(api);

        okBody(api.putWithVersion("/periods-of-service/" + first + "/end", "{\"validTo\": \"2027-04-01\"}"));

        reads.assertEveryChangeIsLogged();
        assertEquals(List.of(List.of(), List.of(a)), List.of(endedOnStartOf(api, onOld), endedOnStartOf(api, onNew)));
        assertEquals(causedBy("fuhito/periods-of-service/" + first + "/end", onOld, onNew), propagatedAfter(api, last));

        // The removal of the end of the period of service keeps its assignments as they are.
        last = lastSequence(api);
        reads = DerivedReads.beforeWrite(api);
        okBody(api.deleteWithVersion("/periods-of-service/" + first + "/end"));
        reads.assertEveryChangeIsLogged();
        assertEquals(Map.of(), propagatedAfter(api, last));
    }

    // The old assignment ends on the start of the assignment of a later period of service of the person. Its copy ends
    // there too, and takes its place in the list.
    @Test
    void aTransferAndAMergerGiveTheAssignmentThatStartsOnTheOldEndTheCopy() throws Exception {
        TestRealm realm = TestRealm.newRealm("ended-changes-transfer");
        Api api = realm.api;
        String x = realm.legalEntity("医療法人X会");
        String y = realm.legalEntity("株式会社Yサービス");
        String z = realm.legalEntity("株式会社Zケア");
        String unit = createUnit(api, "病棟");
        String user = realm.createUser("sato");
        String old = createdId(api.postJson("/periods-of-service",
                "{\"userId\": \"" + user + "\", \"validFrom\": \"2020-04-01\", "
                + "\"validTo\": \"2028-04-01\", \"employerId\": \"" + x + "\"}"));
        String later = createdId(api.postJson("/periods-of-service", "{\"userId\": \"" + user
                + "\", \"validFrom\": \"2028-04-01\", " + "\"employerId\": \"" + x + "\"}"));
        String a = createdId(api.postJson("/assignments", assignmentBody(old, unit, "2020-04-01", null, true)));
        String next = createdId(api.postJson("/assignments", assignmentBody(later, unit, "2028-04-01", null, true)));
        assertEquals(List.of(a), endedOnStartOf(api, next));
        long last = lastSequence(api);
        DerivedReads reads = DerivedReads.beforeWrite(api);

        JsonNode transfer = createdBody(api.postWithVersion("/periods-of-service/" + old + "/transfer",
                "{\"employerId\": \"" + y + "\", \"validFrom\": \"2026-04-01\"}"));

        reads.assertEveryChangeIsLogged();
        String copy = transfer.get("assignments").get(0).get("id").asText();
        assertEquals(List.of(copy), endedOnStartOf(api, next));
        assertEquals(causedBy("fuhito/periods-of-service/" + old + "/transfer", next), propagatedAfter(api, last));

        String moved = transfer.get("started").get("id").asText();
        last = lastSequence(api);
        reads = DerivedReads.beforeWrite(api);
        createdBody(api.postJson("/periods-of-service/transfers",
                "{\"fromEmployerId\": \"" + y + "\", \"toEmployerId\": \"" + z
                + "\", \"validFrom\": \"2027-04-01\"}"));

        reads.assertEveryChangeIsLogged();
        List<String> listed = endedOnStartOf(api, next);
        assertEquals(1, listed.size());
        assertFalse(Set.of(a, copy).contains(listed.getFirst()), listed.toString());
        assertEquals(causedBy("fuhito/periods-of-service/" + moved + "/transfer", next), propagatedAfter(api, last));
    }

    @Test
    void anImportAndACsvImportOfAssignmentsGivePropagatedChanges() throws Exception {
        Ward ward = newWard("ended-changes-import");
        Api api = ward.api();
        String periodOfService = ward.periodOfService(ward.realm().createUser("imported"));
        String a = ward.createAssignment(periodOfService, ward.ward(), "2026-04-01", "2027-10-01", false);
        String onOld = ward.createAssignment(periodOfService, ward.clinic(), "2027-10-01", null, false);
        String onNew = ward.createAssignment(periodOfService, ward.lab(), "2027-07-01", null, false);
        String onAdded = ward.createAssignment(periodOfService, ward.lab(), "2028-04-01", null, false);
        long last = lastSequence(api);
        DerivedReads reads = DerivedReads.beforeWrite(api);

        // A third row writes the assignment that starts on the new end of A.
        JsonNode report = okBody(api.postJson("/imports",
                "{\"effectiveDate\": \"2027-08-01\", \"assignments\": [{\"id\": \""
                + a + "\", \"validTo\": \"2027-07-01\"}, {\"externalId\": \"N-1\", \"source\": \"sheet\", "
                + "\"periodOfServiceId\": \"" + periodOfService + "\", \"orgUnitId\": \"" + ward.clinic() + "\", "
                + "\"validFrom\": \"2027-10-01\", \"validTo\": \"2028-04-01\"}, {\"id\": \"" + onNew
                + "\", \"displayOrder\": 3}]}"));

        assertEquals(0, report.get("errors").size(), report.toString());
        reads.assertEveryChangeIsLogged();
        String added = okBody(api.sendGet("/change-log?kind=WRITE&resourceType=FUHITO_ASSIGNMENT&after=" + last))
                .valueStream().filter(entry -> entry.get("operation").asText().equals("CREATE")).findFirst()
                .orElseThrow().get("resourceId").asText();
        assertEquals(List.of(List.of(), List.of(a), List.of(added)),
                List.of(endedOnStartOf(api, onOld), endedOnStartOf(api, onNew), endedOnStartOf(api, onAdded)));
        // The written assignment has the entry of its write only.
        Map<String, String> expected = causedBy("fuhito/assignments/" + a + "/end", onOld);
        expected.put(onAdded, "fuhito/assignments/" + added);
        assertEquals(expected, propagatedAfter(api, last));
        assertEquals(List.of("fuhito/assignments/" + onNew + "/details"), okBody(api.sendGet("/change-log?after=" + last
                + "&resourceId=" + onNew)).findValuesAsText("resourcePath"));

        last = lastSequence(api);
        reads = DerivedReads.beforeWrite(api);
        HttpResponse<String> csv = api.postBytes("/imports/csv/assignments?effectiveDate=2026-04-01",
                "text/csv; charset=UTF-8", ("id,validTo\r\n" + a + ",2027-10-01\r\n").getBytes(StandardCharsets.UTF_8));

        assertEquals(0, okBody(csv).get("errors").size(), csv.body());
        reads.assertEveryChangeIsLogged();
        // The new assignment starts on the old end of A too.
        assertEquals(List.of(List.of(a), List.of(), List.of(a)),
                List.of(endedOnStartOf(api, onOld), endedOnStartOf(api, onNew), endedOnStartOf(api, added)));
        assertEquals(causedBy("fuhito/assignments/" + a + "/end", onOld, onNew, added), propagatedAfter(api, last));
    }

    @Test
    void anImportAndACsvImportOfAnEndOfAPeriodOfServiceGivePropagatedChanges() throws Exception {
        Ward ward = newWard("ended-changes-import-end");
        Api api = ward.api();
        String user = ward.realm().createUser("left");
        String first = ward.periodOfService(user);
        String second = ward.secondContract(user);
        ward.createAssignment(first, ward.ward(), "2020-04-01", "2028-04-01", false);
        String onOld = ward.createAssignment(second, ward.clinic(), "2028-04-01", null, false);
        String onNew = ward.createAssignment(second, ward.lab(), "2027-04-01", null, false);
        long last = lastSequence(api);
        DerivedReads reads = DerivedReads.beforeWrite(api);

        okBody(api.postJson("/imports", "{\"effectiveDate\": \"2026-04-01\", \"periodsOfService\": [{\"id\": \"" + first
                + "\", \"validTo\": \"2027-04-01\"}]}"));

        reads.assertEveryChangeIsLogged();
        assertEquals(causedBy("fuhito/periods-of-service/" + first + "/end", onOld, onNew), propagatedAfter(api, last));

        last = lastSequence(api);
        reads = DerivedReads.beforeWrite(api);
        HttpResponse<String> csv = api.postBytes("/imports/csv/periods-of-service?effectiveDate=2026-04-01",
                "text/csv; charset=UTF-8", ("id,validTo\r\n" + first + ",2026-10-01\r\n")
                        .getBytes(StandardCharsets.UTF_8));

        assertEquals(0, okBody(csv).get("errors").size(), csv.body());
        reads.assertEveryChangeIsLogged();
        assertEquals(causedBy("fuhito/periods-of-service/" + first + "/end", onNew), propagatedAfter(api, last));
    }

    // A person who comes back gets a new period of service whose assignment ends on the start of a later one.
    @Test
    void aNewStaffAssignmentThatEndsOnTheStartOfALaterOneGivesThatOneAPropagatedChange() throws Exception {
        Ward ward = newWard("ended-changes-staff");
        Api api = ward.api();
        String user = ward.realm().createUser("rehired");
        String later = createdId(api.postJson("/periods-of-service", "{\"userId\": \"" + user
                + "\", \"validFrom\": \"2028-04-01\"}"));
        String next = ward.createAssignment(later, ward.clinic(), "2028-04-01", null, true);
        long last = lastSequence(api);
        DerivedReads reads = DerivedReads.beforeWrite(api);

        String added = createdBody(api.postJson("/staff",
                "{\"userId\": \"" + user + "\", \"orgUnitId\": \"" + ward.ward()
                + "\", \"validFrom\": \"2027-04-01\", \"validTo\": \"2028-04-01\"}")).get("assignment").get("id")
                .asText();

        reads.assertEveryChangeIsLogged();
        assertEquals(List.of(added), endedOnStartOf(api, next));
        assertEquals(causedBy("fuhito/assignments/" + added, next), propagatedAfter(api, last));
    }

    // Every assignment of the person that starts today or later goes with the removal. So no list that stays changes.
    @Test
    void theRemovalOfAUserInKeycloakLeavesNoReadThatChangedWithNoEntry() throws Exception {
        Ward ward = newWard("ended-changes-removal");
        Api api = ward.api();
        String user = ward.realm().createUser("removed");
        String periodOfService = ward.periodOfService(user);
        String held = ward.createAssignment(periodOfService, ward.ward(), "2020-04-01", TODAY.plusDays(60).toString(),
                false);
        String next = ward.createAssignment(periodOfService, ward.clinic(), TODAY.plusDays(60).toString(), null, false);
        assertEquals(List.of(held), endedOnStartOf(api, next));
        DerivedReads reads = DerivedReads.beforeWrite(api);

        ward.realm().removeUser(user);

        reads.assertEveryChangeIsLogged();
        assertEquals(404, api.sendGet("/assignments/" + next).statusCode());
        assertEquals(0, api.readCount("/change-log/count?kind=PROPAGATED&resourceType=FUHITO_ASSIGNMENT"));
    }
}
