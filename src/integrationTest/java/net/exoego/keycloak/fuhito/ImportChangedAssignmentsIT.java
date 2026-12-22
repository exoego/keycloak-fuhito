package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An import stores the new details of assignments together. The constraints of the database hold after each statement.
 */
class ImportChangedAssignmentsIT {

    private static void importAssignments(Api api, String date, String rows) throws Exception {
        HttpResponse<String> response = api.postJson("/imports", """
                {"effectiveDate": "%s", "source": "sheet", "assignments": [%s]}""".formatted(date, rows));
        assertTrue(Api.jsonBody(response).path("applied").asBoolean(), response.body());
    }

    private static JsonNode assignmentOf(Api api, String externalId) throws Exception {
        String id = Api.jsonBody(api.sendGet("/external-ids/lookup?resourceType=ASSIGNMENT&source=sheet&externalId="
                + externalId)).get("resourceId").asText();
        return Api.jsonBody(api.sendGet("/assignments/" + id));
    }

    // The primary flag of each period of the details.
    private static List<String> primaryPeriods(JsonNode assignment) {
        return assignment.get("periods").valueStream()
                .map(period -> period.get("validFrom").asText() + " " + period.get("primary").asBoolean())
                .toList();
    }

    @Test
    void aFilePassesThePrimaryFlagAndNamesOneAssignmentTwice() throws Exception {
        TestRealm realm = TestRealm.withEmployer("import-changed-assignments");
        Api api = realm.api;
        HttpResponse<String> setup = api.postJson("/imports", """
                {"effectiveDate": "2026-04-01", "source": "sheet",
                 "orgUnits": [{"externalId": "W", "primaryLanguage": "ja", "names": {"ja": {"name": "病棟"}}}],
                 "people": [{"externalId": "P", "primaryLanguage": "ja", "names": {"ja": {"name": "山田"}}}],
                 "periodsOfService": [{"externalId": "E", "personExternalId": "P"}],
                 "assignments": [
                   {"externalId": "A1", "periodOfServiceExternalId": "E", "orgUnitExternalId": "W", "primary": true},
                   {"externalId": "A2", "periodOfServiceExternalId": "E", "orgUnitExternalId": "W"}]}""");
        assertTrue(Api.jsonBody(setup).path("applied").asBoolean(), setup.body());

        importAssignments(api, "2027-04-01", """
                {"externalId": "A2", "primary": true}, {"externalId": "A1", "primary": false}""");

        assertEquals(List.of("2026-04-01 true", "2027-04-01 false"), primaryPeriods(assignmentOf(api, "A1")));
        assertEquals(List.of("2026-04-01 false", "2027-04-01 true"), primaryPeriods(assignmentOf(api, "A2")));
        assertEquals(2, assignmentOf(api, "A2").get("version").asLong());

        // The same date corrects the stored details, so both rows change in place.
        importAssignments(api, "2027-04-01", """
                {"externalId": "A1", "primary": true}, {"externalId": "A2", "primary": false}""");

        assertEquals(List.of("2026-04-01 true", "2027-04-01 true"), primaryPeriods(assignmentOf(api, "A1")));
        assertEquals(List.of("2026-04-01 false", "2027-04-01 false"), primaryPeriods(assignmentOf(api, "A2")));

        String first = assignmentOf(api, "A1").get("id").asText();
        importAssignments(api, "2028-04-01", """
                {"externalId": "A1", "allocationPercent": 30}, {"id": "%s", "displayOrder": 5},
                {"externalId": "A2", "allocationPercent": 40, "validTo": "2029-04-01"}""".formatted(first));

        JsonNode named = assignmentOf(api, "A1");
        JsonNode last = named.get("periods").get(2);
        assertEquals("2028-04-01 30 5", last.get("validFrom").asText() + " " + last.get("allocationPercent").asInt()
                + " " + last.get("displayOrder").asInt());
        assertEquals(3, named.get("periods").size());
        assertEquals(4, named.get("version").asLong());
        JsonNode ended = assignmentOf(api, "A2").get("periods").get(2);
        assertEquals("2028-04-01 2029-04-01 40", ended.get("validFrom").asText() + " " + ended.get("validTo").asText()
                + " " + ended.get("allocationPercent").asInt());
    }
}
