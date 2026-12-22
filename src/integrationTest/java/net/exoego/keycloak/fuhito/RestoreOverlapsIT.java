package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import net.exoego.keycloak.fuhito.RestoreKeysIT.Case;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreIds.uuidOf;
import static net.exoego.keycloak.fuhito.RestoreKeysIT.assertEachFails;
import static net.exoego.keycloak.fuhito.RestoreKeysIT.targetRealm;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class RestoreOverlapsIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String NAMES = "\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"X\"}}";

    // The unit tests have a case for each pair of rows. This one shows what the endpoint answers.
    @Test
    void twoRowsThatMustNotShareADateFailTheRestoreAndNothingIsWritten() throws Exception {
        assertEachFails("restore-overlaps", "restore.overlap", List.of(
                new Case("/orgUnits/0/versions", "{\"id\": \"v-3\", \"validFrom\": \"2021-04-01\", " + NAMES
                        + ", \"attributes\": {}}", "org-unit-versions", "v-3", "validFrom", "v-1")));
    }

    @Test
    void anAssignmentIdOfAnotherRealmIsTaken() throws Exception {
        TestRealm first = targetRealm("restore-assignment");
        TestRealm second = TestRealm.newRealm("restore-assignment-copy");
        try {
            assertEquals(200, first.api.postJson("/restore", JSON.writeValueAsString(RestoreKeysIT.baseDocument()))
                    .statusCode());
            assertTaken(second);
        } finally {
            first.removeRealm();
            second.removeRealm();
        }
    }

    private static void assertTaken(TestRealm second) throws Exception {
        // Every row has another ID, but the assignment has the ID of the one of the first realm.
        ObjectNode copy = RestoreIds.withUuids((ObjectNode) JSON.readTree("""
                {"format": "fuhito.export.v1",
                 "refItems": [{"id": "corp-b", "kind": "UNIT_TYPE", "code": "corp", "unitCategory": "LEGAL_ENTITY",
                   "attributes": {}, "versions": [{"id": "n-b", "primaryLanguage": "ja",
                                                   "names": {"ja": {"name": "法人"}}}]}],
                 "orgUnits": [{"id": "u-b", "parents": [], "successors": [],
                   "versions": [{"id": "v-b", "validFrom": "2020-04-01", "unitTypeId": "corp-b",
                                 "primaryLanguage": "ja", "names": {"ja": {"name": "本社"}}, "attributes": {}}]}],
                 "people": [{"id": "p-b", "attributes": {}}],
                 "periodsOfService": [{"id": "e-b", "employmentId": "m-b", "personId": "p-b", "employerId": "u-b",
                 "validFrom": "2020-04-01",
                                  "terms": [{"id": "t-b", "validFrom": "2020-04-01", "status": "ACTIVE",
                                             "attributes": {}}]}],
                 "assignments": [{"assignmentId": "a-1", "periods": [{"rowId": "r-b", "periodOfServiceId": "e-b",
                                  "orgUnitId": "u-b", "validFrom": "2020-04-01", "attributes": {}}]}]}
                """));

        HttpResponse<String> response = second.api.postJson("/restore", JSON.writeValueAsString(copy));

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("restore.id_taken", Api.jsonBody(response).get("error").asText());
        // The row is one of another realm, so the answer does not name its ID.
        assertEquals(JSON.valueToTree(Map.of("list", "assignments")), Api.jsonBody(response).get("params"));
        assertFalse(response.body().contains(uuidOf("a-1")), response.body());
        assertEquals(0, Api.jsonBody(second.api.sendGet("/export/people")).size());
    }
}
