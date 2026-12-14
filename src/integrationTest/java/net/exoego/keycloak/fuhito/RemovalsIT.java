package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RemovalsIT {

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static JsonNode errorOf(int status, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    @Test
    void aResourceMadeByMistakeGoesWhenNothingRefersToIt() throws Exception {
        TestRealm realm = TestRealm.withEmployer("removals");
        Api api = realm.api;
        String parent = createdId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病院\"}}, \"validFrom\": \"2026-04-01\"}"));
        String unit = createdId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"誤り\"}}, \"parentId\": \"" + parent
                + "\", \"validFrom\": \"2026-04-01\", \"externalId\": \"X\", \"source\": \"hr\"}"));
        String periodOfService = createdId(api.postJson("/periods-of-service",
                "{\"userId\": \"" + realm.createUser("nurse")
                + "\", \"validFrom\": \"2026-04-01\"}"));
        String assignment = createdId(api.postJson("/assignments", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \"" + unit + "\", \"validFrom\": \"2026-04-01\"}"));

        JsonNode used = errorOf(409, api.deleteWithVersion("/org-units/" + unit));
        assertEquals("org_unit.in_use", used.get("error").asText());
        assertEquals("assignments", used.get("params").get("uses").asText());
        assertEquals("org_unit.in_use", errorOf(409, api.deleteWithVersion("/org-units/" + parent)).get("error").asText());
        assertEquals("period_of_service.in_use", errorOf(409, api.deleteWithVersion("/periods-of-service/"
                + periodOfService)).get("error").asText());

        assertEquals(204, api.deleteWithVersion("/assignments/" + assignment).statusCode());
        assertEquals(204, api.deleteWithVersion("/periods-of-service/" + periodOfService).statusCode());
        assertEquals(204, api.deleteWithVersion("/org-units/" + unit).statusCode());
        assertEquals(404, api.sendGet("/assignments/" + assignment).statusCode());
        assertEquals(0, KeycloakEnvironment.versionRows(assignment));
        assertEquals(404, api.sendGet("/periods-of-service/" + periodOfService).statusCode());
        assertEquals(404, api.sendGet("/org-units/" + unit).statusCode());
        assertEquals(List.of(), Api.jsonBody(api.sendGet("/org-units/" + parent + "/children?asOf=2026-05-01"))
                .findValuesAsText("id"));
        assertEquals("org_unit.not_found", errorOf(404, api.deleteWithVersion("/org-units/" + unit)).get("error").asText());
        // The parent can go now, and the change log keeps the create and the delete.
        assertEquals(204, api.deleteWithVersion("/org-units/" + parent).statusCode());
        assertEquals(List.of("CREATE", "DELETE"), Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_ORG_UNIT&resourceId="
                + unit)).findValuesAsText("operation"));
    }
}
