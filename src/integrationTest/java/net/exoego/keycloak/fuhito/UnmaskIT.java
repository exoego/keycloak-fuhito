package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.PersonMaskIT.createdBody;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnmaskIT {

    private static void notMasked(String id, HttpResponse<String> response) throws Exception {
        assertEquals(404, response.statusCode(), response.body());
        assertEquals("person.not_masked", Api.jsonBody(response).get("error").asText(), response.body());
        assertEquals(id, Api.jsonBody(response).get("params").get("id").asText(), response.body());
    }

    @Test
    void aPersonTakesEveryWriteAgainAfterTheMaskIsTakenAway() throws Exception {
        TestRealm realm = PersonMaskIT.realmWithRefItems();
        Api api = realm.api;
        String unit = createdBody(api.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": "
                + "\"1病棟\"}}, \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        String left = realm.createUser("left");
        List<String> ids = PersonMaskIT.hireUser(realm, left, unit, "N-001");
        String person = Api.jsonBody(api.postJson("/users/" + left + "/mask", "")).get("personId").asText();
        long masked = Api.jsonBody(api.sendGet("/people/" + person)).get("version").asLong();
        String back = "{\"userId\": \"" + left + "\", \"validFrom\": \"2030-04-01\", \"staffNumber\": \"N-001\"}";
        assertEquals(409, api.postJson("/periods-of-service", back).statusCode());
        // A write with an old version of the person leaves the mask.
        assertEquals(409, api.sendDelete("/people/" + person + "/mask?version=" + (masked - 1)).statusCode());
        assertEquals(400, api.sendDelete("/people/" + person + "/mask").statusCode());

        HttpResponse<String> unmasked = api.deleteWithVersion("/people/" + person + "/mask");
        assertEquals(200, unmasked.statusCode(), unmasked.body());

        // The answer has the version for the write of the name that follows, and no time of a mask.
        JsonNode mask = Api.jsonBody(unmasked);
        assertEquals(person, mask.get("personId").asText());
        assertEquals(left, mask.get("userId").asText());
        assertEquals(masked + 1, mask.get("version").asLong());
        assertFalse(mask.has("maskedAt"));
        assertFalse(mask.get("keycloakNameCleared").asBoolean());
        JsonNode history = Api.jsonBody(api.sendGet("/people/" + person + "/history"));
        assertFalse(history.has("maskedAt"));
        assertEquals(masked + 1, Api.jsonBody(api.sendGet("/people/" + person)).get("version").asLong());
        // What the mask cleared stays cleared.
        assertFalse(history.get("periodsOfService").get(0).has("staffNumber"));
        assertEquals(List.of(), Api.externalIds(history.get("periodsOfService").get(0)));
        assertEquals(0, Api.jsonBody(api.sendGet("/people/" + person)).get("names").size());
        // The person takes every write again.
        createdBody(api.postJson("/periods-of-service", back));
        ObjectNode named = (ObjectNode) Api.jsonBody(api.sendGet("/people/" + person));
        named.put("primaryLanguage", "ja").putObject("names").putObject("ja").put("name", "山田 太郎");
        assertEquals(200, api.putJson("/people/" + person, named.toString()).statusCode());
        assertEquals(200, api.putWithVersion("/external-ids",
                "{\"resourceType\": \"PERIOD_OF_SERVICE\", \"resourceId\": \""
                + ids.get(0) + "\", \"source\": \"hr\", \"externalId\": \"HR-N-001\"}").statusCode());

        // The log has one entry for the mask and one for its end. A read of the person tells which holds now.
        JsonNode log = Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_PERSON_DATA&resourceId=" + person));
        assertEquals(List.of("UPDATE", "UPDATE"), log.findValuesAsText("operation"));
        assertEquals(List.of("fuhito/people/" + person + "/mask", "fuhito/people/" + person + "/mask"),
                log.findValuesAsText("resourcePath"));
        notMasked(person, api.deleteWithVersion("/people/" + person + "/mask"));
        assertEquals(404, api.sendDelete("/people/no-such-person/mask?version=1").statusCode());
    }

    @Test
    void theMaskOfTheUserOfAPersonIsTakenAwayByTheUser() throws Exception {
        TestRealm realm = TestRealm.newRealm("unmask-user");
        Api api = realm.api;
        String gone = realm.createUser("gone");
        String never = realm.createUser("never");
        String person = Api.jsonBody(api.postJson("/users/" + gone + "/mask", "")).get("personId").asText();
        assertTrue(Api.jsonBody(api.sendGet("/users/" + gone + "/history")).has("maskedAt"));

        HttpResponse<String> unmasked = api.sendDelete("/users/" + gone + "/mask");
        assertEquals(200, unmasked.statusCode(), unmasked.body());
        assertEquals(person, Api.jsonBody(unmasked).get("personId").asText());
        assertEquals(Api.jsonBody(api.sendGet("/people/" + person)).get("version").asLong(),
                Api.jsonBody(unmasked).get("version").asLong());
        assertFalse(Api.jsonBody(unmasked).has("maskedAt"));

        assertFalse(Api.jsonBody(api.sendGet("/users/" + gone + "/history")).has("maskedAt"));
        notMasked(person, api.sendDelete("/users/" + gone + "/mask"));
        // A user with no person has no mask, and neither has a user that the realm does not have.
        notMasked(never, api.sendDelete("/users/" + never + "/mask"));
        assertEquals(404, api.sendDelete("/users/no-such-user/mask").statusCode());
    }
}
