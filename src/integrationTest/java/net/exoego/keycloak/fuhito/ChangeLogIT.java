package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.LongStream;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A transfer in April 2026 under one personnel order that the director approved.
 */
class ChangeLogIT {

    private static TestRealm realm;
    private static TestRealm otherRealm;
    private static Api api;
    private static String order;
    private static String unit;
    private static String newUnit;
    private static String periodOfService;
    private static String oldAssignment;
    private static String newAssignment;

    @BeforeAll
    static void transferOnePerson() throws Exception {
        realm = TestRealm.withEmployer("change-log");
        otherRealm = TestRealm.newRealm("change-log");
        api = realm.api;
        String director = realm.createUser("director");
        String staff = realm.createUser("staff");
        unit = createdId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"総務課\"}}, \"validFrom\": \"2025-04-01\"}"));
        JsonNode added = Api.jsonBody(api.postJson("/staff", "{\"userId\": \"" + staff + "\", \"orgUnitId\": \"" + unit
                + "\", \"validFrom\": \"2025-04-01\"}"));
        periodOfService = added.get("periodOfService").get("id").asText();
        oldAssignment = added.get("assignment").get("id").asText();

        order = createdId(api.postJson("/change-orders", "{\"number\": \"2026-001\", \"title\": \"2026年4月異動\", "
                + "\"effectiveDate\": \"2026-04-01\", \"approverUserId\": \"" + director + "\"}"));
        String under = "?changeOrder=" + order;
        newUnit = createdId(api.postJson("/org-units" + under, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"人事課\"}}, \"validFrom\": \"2026-04-01\"}"));
        assertEquals(200, api.putWithVersion("/assignments/" + oldAssignment + "/end" + under, "{\"validTo\": \"2026-04-01\"}").statusCode());
        newAssignment = createdId(api.postJson("/assignments" + under, "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \"" + newUnit + "\", \"validFrom\": \"2026-04-01\", \"primary\": true}"));
    }

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static JsonNode okBody(HttpResponse<String> response) throws Exception {
        assertEquals(200, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    @Test
    void listsTheWritesOfAChangeOrderInTheOrderTheyHappened() throws Exception {
        JsonNode changes = okBody(api.sendGet("/change-orders/" + order + "/changes"));

        assertEquals(List.of("FUHITO_ORG_UNIT", "FUHITO_ASSIGNMENT", "FUHITO_ASSIGNMENT"), changes.findValuesAsText("resourceType"));
        assertEquals(List.of(newUnit, oldAssignment, newAssignment), changes.findValuesAsText("resourceId"));
        assertEquals(List.of("CREATE", "UPDATE", "CREATE"), changes.findValuesAsText("operation"));
        assertEquals(List.of(order, order, order), changes.findValuesAsText("changeOrderId"));
        JsonNode created = changes.get(0);
        assertEquals("fuhito/org-units/" + newUnit, created.get("resourcePath").asText());
        assertTrue(created.get("recordedAt").asText().endsWith("Z"));
        assertEquals(36, created.get("actorUserId").asText().length());
        assertEquals("fuhito/assignments/" + oldAssignment + "/end", changes.get(1).get("resourcePath").asText());
        // A reader that needs the state reads the resource again.
        assertEquals("人事課", okBody(api.sendGet("/org-units/" + newUnit + "?asOf=2026-04-01")).get("name").asText());
        assertEquals(1, okBody(api.sendGet("/change-orders/" + order + "/changes?first=1&max=1")).size());
        assertEquals(3, api.readCount("/change-orders/" + order + "/changes/count"));
    }

    @Test
    void listsTheWritesToOneResourceWithAndWithoutAChangeOrder() throws Exception {
        JsonNode entries = okBody(api.sendGet("/change-log?resourceType=FUHITO_ASSIGNMENT&resourceId="
                + oldAssignment));

        assertEquals(List.of("CREATE", "UPDATE"), entries.findValuesAsText("operation"));
        assertFalse(entries.get(0).has("changeOrderId"));
        assertEquals(order, entries.get(1).get("changeOrderId").asText());

        // The order itself is a resource too, and its own writes do not belong to it.
        JsonNode ofOrder = okBody(api.sendGet("/change-log?resourceType=FUHITO_CHANGE_ORDER&resourceId=" + order));
        assertEquals(List.of("CREATE"), ofOrder.findValuesAsText("operation"));
        assertFalse(ofOrder.get(0).has("changeOrderId"));
    }

    @Test
    void anEntryHasNoStateOfTheResource() throws Exception {
        JsonNode entries = okBody(api.sendGet("/change-log?max=1000"));

        Set<String> fields = new TreeSet<>();
        entries.forEach(entry -> entry.fieldNames().forEachRemaining(fields::add));
        assertEquals(Set.of("id", "sequence", "recordedAt", "kind", "actorUserId", "resourceType", "resourceId",
                "operation", "resourcePath", "changeOrderId"), fields);
        assertEquals(Set.of("WRITE"), new TreeSet<>(entries.findValuesAsText("kind")));
        for (String state : List.of("総務課", "人事課", "2026年4月異動")) {
            assertFalse(entries.toString().contains(state), state);
        }
    }

    private static List<Long> sequencesOf(JsonNode entries) {
        List<Long> numbers = new ArrayList<>();
        entries.forEach(entry -> numbers.add(entry.get("sequence").asLong()));
        return numbers;
    }

    @Test
    void followsEveryWriteOfTheRealmAfterASequenceNumber() throws Exception {
        JsonNode firstPage = okBody(api.sendGet("/change-log?max=3"));

        // The first two writes made the legal entity of the realm, with its unit type.
        assertEquals(List.of(1L, 2L, 3L), sequencesOf(firstPage));
        assertEquals(List.of("FUHITO_REF_ITEM", "FUHITO_ORG_UNIT", "FUHITO_ORG_UNIT"),
                firstPage.findValuesAsText("resourceType"));
        assertEquals(unit, firstPage.get(2).get("resourceId").asText());
        assertEquals(List.of(4L, 5L, 6L), sequencesOf(okBody(api.sendGet("/change-log?after=3&max=3"))));
        assertEquals(List.of(5L), sequencesOf(okBody(api.sendGet("/change-log?after=3&first=1&max=1"))));
        // No entry ever had the number, so the reader has a number of another realm, or of a realm that was removed.
        HttpResponse<String> unknown = api.sendGet("/change-log?after=100000");
        assertEquals(400, unknown.statusCode(), unknown.body());
        assertEquals("invalid.out_of_range", Api.jsonBody(unknown).get("error").asText());

        JsonNode orders = okBody(api.sendGet("/change-log?resourceType=FUHITO_CHANGE_ORDER"));
        assertTrue(orders.findValuesAsText("resourceId").contains(order));
        assertEquals(List.of("FUHITO_CHANGE_ORDER"), orders.findValuesAsText("resourceType").stream().distinct().toList());
        JsonNode ofAssignment = okBody(api.sendGet("/change-log?resourceId=" + oldAssignment));
        assertEquals(List.of("CREATE", "UPDATE"), ofAssignment.findValuesAsText("operation"));
        assertEquals(List.of("UPDATE"),
                okBody(api.sendGet("/change-log?after=" + ofAssignment.get(0).get("sequence").asLong() + "&resourceId=" + oldAssignment))
                        .findValuesAsText("operation"));
        assertEquals(2, api.readCount("/change-log/count?resourceId=" + oldAssignment));
        assertEquals(2, api.readCount("/change-log/count?resourceType=FUHITO_ASSIGNMENT&resourceId=" + oldAssignment));
        assertEquals(0, api.readCount("/change-log/count?resourceType=FUHITO_ORG_UNIT&resourceId=" + oldAssignment));
        assertEquals(orders.size(), api.readCount("/change-log/count?resourceType=FUHITO_CHANGE_ORDER"));
    }

    @Test
    void eachTypeKeepsItsOwnEntriesAndNoTypeKeepsThemAll() throws Exception {
        long total = api.readCount("/change-log/count");
        long sum = 0;
        for (String type : List.of("FUHITO_ORG_UNIT", "FUHITO_PERSON", "FUHITO_PERSON_DATA", "FUHITO_PERIOD_OF_SERVICE",
                "FUHITO_ASSIGNMENT", "FUHITO_QUALIFICATION", "FUHITO_REPORTING_LINE", "FUHITO_UNIT_ROLE",
                "FUHITO_CHANGE_ORDER", "FUHITO_REF_ITEM", "FUHITO_REF_KIND", "FUHITO_HIERARCHY",
                "FUHITO_ATTRIBUTE_DEFINITION", "FUHITO_RESTORE")) {
            JsonNode entries = okBody(api.sendGet("/change-log?max=1000&resourceType=" + type));
            Set<String> types = new TreeSet<>(entries.findValuesAsText("resourceType"));
            assertTrue(types.isEmpty() || types.equals(Set.of(type)), type + " " + types);
            assertEquals(entries.size(), api.readCount("/change-log/count?resourceType=" + type), type);
            sum += entries.size();
        }

        assertEquals(total, sum);
        assertEquals(total, okBody(api.sendGet("/change-log?max=1000")).size());
        for (String type : List.of("FUHITO_ORG_UNIT", "FUHITO_PERSON", "FUHITO_PERIOD_OF_SERVICE", "FUHITO_ASSIGNMENT",
                "FUHITO_CHANGE_ORDER", "FUHITO_REF_ITEM")) {
            assertTrue(api.readCount("/change-log/count?resourceType=" + type) > 0, type);
        }
    }

    @Test
    void rejectsATypeThatTheChangeLogDoesNotWrite() throws Exception {
        // A write of an ID of another system is a write of its resource, so the log has no type of its own for it.
        for (String type : List.of("ORG_UNIT", "fuhito_org_unit", "UNKNOWN", "FUHITO_EXTERNAL_ID")) {
            for (String path : List.of("/change-log", "/change-log/count")) {
                HttpResponse<String> response = api.sendGet(path + "?resourceType=" + type);
                assertEquals(400, response.statusCode(), path + " " + response.body());
                JsonNode error = Api.jsonBody(response);
                assertEquals("invalid.choice", error.get("error").asText());
                assertEquals("resourceType", error.get("params").get("field").asText());
                assertEquals(type, error.get("params").get("value").asText());
            }
        }
    }

    @Test
    void eachRealmCountsItsOwnWritesFromOneWithoutGapsUnderParallelWrites() throws Exception {
        TestRealm busy = TestRealm.newRealm("change-log");
        int writes = 24;
        try (var executor = Executors.newFixedThreadPool(8)) {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < writes; i++) {
                String body = "{\"kind\": \"UNIT_TYPE\", \"code\": \"c" + i + "\", \"primaryLanguage\": \"en\", "
                        + "\"names\": {\"en\": {\"name\": \"x\"}}}";
                results.add(executor.submit(() -> busy.api.postJson("/ref-items", body).statusCode()));
            }
            for (Future<Integer> result : results) {
                assertEquals(201, result.get());
            }
        }

        assertEquals(LongStream.rangeClosed(1, writes).boxed().toList(),
                sequencesOf(okBody(busy.api.sendGet("/change-log"))));
    }

    @Test
    void aDeleteIsLogged() throws Exception {
        String item = realm.refItem("UNIT_TYPE", "to-delete", "x");
        assertEquals(204, api.deleteWithVersion("/ref-items/" + item).statusCode());

        JsonNode entries = okBody(api.sendGet("/change-log?resourceType=FUHITO_REF_ITEM&resourceId=" + item));

        assertEquals(List.of("CREATE", "DELETE"), entries.findValuesAsText("operation"));
        assertEquals("fuhito/ref-items/" + item, entries.get(1).get("resourcePath").asText());
    }

    @Test
    void anUnknownChangeOrderRejectsTheWriteAndAFailedWriteLogsNothing() throws Exception {
        HttpResponse<String> unknown = api.postJson("/org-units?changeOrder=" + UUID.randomUUID(), "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"x\"}}, \"validFrom\": \"2026-04-01\"}");
        assertEquals(400, unknown.statusCode(), unknown.body());
        assertEquals("change_order.not_found", Api.jsonBody(unknown).get("error").asText());
        HttpResponse<String> badForm = api.postJson("/org-units?changeOrder=no-such-order", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"x\"}}, \"validFrom\": \"2026-04-01\"}");
        assertEquals(400, badForm.statusCode(), badForm.body());
        assertEquals("invalid.id", Api.jsonBody(badForm).get("error").asText());
        assertEquals("no-such-order", Api.jsonBody(badForm).get("params").get("value").asText());
        assertEquals(400, otherRealm.api.postJson("/org-units?changeOrder=" + order, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"x\"}}, \"validFrom\": \"2026-04-01\"}").statusCode());

        String scratch = createdId(api.postJson("/change-orders",
                "{\"title\": \"失敗する\", \"effectiveDate\": \"2026-04-01\"}"));
        assertEquals(400, api.postJson("/org-units?changeOrder=" + scratch, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \" \"}}, \"validFrom\": \"2026-04-01\"}").statusCode());
        assertEquals(409, api.putWithVersion("/org-units/" + unit + "/end?changeOrder=" + scratch, "{\"validTo\": \"2026-01-01\"}").statusCode());
        assertEquals(0, okBody(api.sendGet("/change-orders/" + scratch + "/changes")).size());
        assertEquals(0, api.readCount("/change-orders/" + scratch + "/changes/count"));
        // A read does not take the parameter.
        HttpResponse<String> read = api.sendGet("/org-units?changeOrder=no-such-order&asOf=2026-04-01");
        assertEquals(400, read.statusCode(), read.body());
        assertEquals("invalid.unknown_parameter", Api.jsonBody(read).get("error").asText());
    }

    @Test
    void aChangeOrderWithWritesCannotBeDeleted() throws Exception {
        HttpResponse<String> response = api.deleteWithVersion("/change-orders/" + order);

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("change_order.in_use", Api.jsonBody(response).get("error").asText());
        assertEquals(200, api.sendGet("/change-orders/" + order).statusCode());
    }

    @Test
    void rejectsBadReads() throws Exception {
        assertEquals(404, api.sendGet("/change-orders/nope/changes").statusCode());
        assertEquals(404, api.sendGet("/change-orders/nope/changes/count").statusCode());
        assertEquals(404, otherRealm.api.sendGet("/change-orders/" + order + "/changes").statusCode());
        assertEquals(0, okBody(otherRealm.api.sendGet("/change-log?resourceType=FUHITO_ORG_UNIT&resourceId=" + newUnit)).size());
        assertEquals(0,
                otherRealm.api.readCount("/change-log/count?resourceType=FUHITO_ORG_UNIT&resourceId=" + newUnit));
    }
}
