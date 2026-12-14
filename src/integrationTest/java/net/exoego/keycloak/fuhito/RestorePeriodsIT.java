package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreMissingValuesIT.assertBadValue;
import static org.junit.jupiter.api.Assertions.assertEquals;

class RestorePeriodsIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    // The document of RestoreKeysIT with the lists that it does not have.
    private static ObjectNode fullDocument() throws Exception {
        ObjectNode document = RestoreKeysIT.baseDocument();
        ((ArrayNode) document.get("refItems")).add(JSON.readTree("""
                {"id": "license", "kind": "QUALIFICATION", "code": "license", "attributes": {},
                 "versions": [{"id": "n-2", "primaryLanguage": "ja", "names": {"ja": {"name": "免許"}}}]}
                """));
        ((ArrayNode) document.get("people")).add(JSON.readTree("{\"id\": \"p-2\", \"attributes\": {}}"));
        document.set("reportingLines", JSON.readTree("""
                [{"id": "rl-1", "assignmentId": "a-1", "managerPersonId": "p-2", "kind": "SOLID",
                  "validFrom": "2020-04-01"}]
                """));
        document.set("qualifications", JSON.readTree("""
                [{"id": "q-1", "personId": "p-1", "kindId": "license", "validFrom": "2020-04-01", "attributes": {}}]
                """));
        return RestoreIds.withUuids(document);
    }

    // The unit tests have a case for each list. validTo is the first date after a period, so a period that ends on
    // its start has no date.
    @Test
    void aPeriodThatDoesNotEndAfterItStartsFailsTheRestoreAndNothingIsWritten() throws Exception {
        TestRealm target = RestoreKeysIT.targetRealm("restore-periods");
        try {
            ObjectNode bad = fullDocument();
            ((ObjectNode) bad.at("/reportingLines/0")).put("validFrom", "2020-04-01").put("validTo", "2020-04-01");
            assertBadValue(target.api, bad, Map.of("list", "reporting-lines", "id", RestoreIds.uuidOf("rl-1"),
                    "field", "validTo"));
            // The restore wrote nothing, so the document restores into the realm.
            HttpResponse<String> restored = target.api.postJson("/restore", JSON.writeValueAsString(fullDocument()));
            assertEquals(200, restored.statusCode(), restored.body());
        } finally {
            target.removeRealm();
        }
    }
}
