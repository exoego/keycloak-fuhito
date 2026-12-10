package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.UserMaskIT.created;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnmaskIT {

    private static void notMasked(String id, HttpResponse<String> response) throws Exception {
        assertEquals(404, response.statusCode(), response.body());
        assertEquals("person.not_masked", Api.json(response).get("error").asText(), response.body());
        assertEquals(id, Api.json(response).get("params").get("id").asText(), response.body());
    }

    @Test
    void aPersonTakesEveryWriteAgainAfterTheMaskIsTakenAway() throws Exception {
        TestRealm realm = UserMaskIT.realm();
        Api api = realm.api;
        String unit = created(api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": "
                + "\"1病棟\"}}, \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        String left = realm.user("left");
        List<String> ids = UserMaskIT.hire(realm, left, unit, "N-001");
        String person = Api.json(api.post("/users/" + left + "/mask", "")).get("personId").asText();
        long masked = Api.json(api.get("/people/" + person)).get("version").asLong();
        String back = "{\"userId\": \"" + left + "\", \"validFrom\": \"2030-04-01\", \"staffNumber\": \"N-001\"}";
        assertEquals(409, api.post("/periods-of-service", back).statusCode());
        // A write with an old version of the person leaves the mask.
        assertEquals(409, api.delete("/people/" + person + "/mask?version=" + (masked - 1)).statusCode());
        assertEquals(400, api.delete("/people/" + person + "/mask").statusCode());

        assertEquals(204, api.deleteWithVersion("/people/" + person + "/mask").statusCode());

        JsonNode history = Api.json(api.get("/people/" + person + "/history"));
        assertFalse(history.has("maskedAt"));
        assertEquals(masked + 1, Api.json(api.get("/people/" + person)).get("version").asLong());
        // What the mask cleared stays cleared.
        assertFalse(history.get("periodsOfService").get(0).has("staffNumber"));
        assertEquals(List.of(), Api.externalIds(history.get("periodsOfService").get(0)));
        assertEquals(0, Api.json(api.get("/people/" + person)).get("names").size());
        // The person takes every write again.
        created(api.post("/periods-of-service", back));
        ObjectNode named = (ObjectNode) Api.json(api.get("/people/" + person));
        named.put("primaryLanguage", "ja").putObject("names").putObject("ja").put("name", "山田 太郎");
        assertEquals(200, api.put("/people/" + person, named.toString()).statusCode());
        assertEquals(200, api.putWithVersion("/external-ids",
                "{\"resourceType\": \"PERIOD_OF_SERVICE\", \"resourceId\": \""
                + ids.get(0) + "\", \"source\": \"hr\", \"externalId\": \"HR-N-001\"}").statusCode());

        // The log has one entry for the mask and one for its end. A read of the person tells which holds now.
        JsonNode log = Api.json(api.get("/change-log?resourceType=FUHITO_PERSON_DATA&resourceId=" + person));
        assertEquals(List.of("UPDATE", "UPDATE"), log.findValuesAsText("operation"));
        assertEquals(List.of("fuhito/people/" + person + "/mask", "fuhito/people/" + person + "/mask"),
                log.findValuesAsText("resourcePath"));
        notMasked(person, api.deleteWithVersion("/people/" + person + "/mask"));
        assertEquals(404, api.delete("/people/no-such-person/mask?version=1").statusCode());
    }

    @Test
    void theMaskOfTheUserOfAPersonIsTakenAwayByTheUser() throws Exception {
        TestRealm realm = TestRealm.create("unmask-user");
        Api api = realm.api;
        String gone = realm.user("gone");
        String never = realm.user("never");
        String person = Api.json(api.post("/users/" + gone + "/mask", "")).get("personId").asText();
        assertTrue(Api.json(api.get("/users/" + gone + "/history")).has("maskedAt"));

        assertEquals(204, api.delete("/users/" + gone + "/mask").statusCode());

        assertFalse(Api.json(api.get("/users/" + gone + "/history")).has("maskedAt"));
        notMasked(person, api.delete("/users/" + gone + "/mask"));
        // A user with no person has no mask, and neither has a user that the realm does not have.
        notMasked(never, api.delete("/users/" + never + "/mask"));
        assertEquals(404, api.delete("/users/no-such-user/mask").statusCode());
    }
}
