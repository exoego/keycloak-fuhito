package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnitRolesInClaimIT {

    private static final String MAPPER = "fuhito-unit-roles-mapper";
    private static final ObjectMapper JSON = new ObjectMapper();

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static String createUnit(Api api, String name) throws Exception {
        return createdId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \""
                + name + "\"}}, \"validFrom\": \"2020-04-01\"}"));
    }

    private static void giveRole(Api api, String periodOfService, String unit, String more) throws Exception {
        createdId(api.postJson("/unit-roles", "{\"periodOfServiceId\": \"" + periodOfService + "\", \"orgUnitId\": \""
                + unit + "\", " + more + "}"));
    }

    @Test
    void theTokenHasTheRolesThatHoldToday() throws Exception {
        TestRealm realm = TestRealm.withEmployer("unit-roles-in-claim");
        Api api = realm.api;
        realm.refItem("UNIT_ROLE", "hr-contact", "人事担当");
        realm.refItem("UNIT_ROLE", "approver", "承認者");
        String nursing = createUnit(api, "看護部");
        String ward = createUnit(api, "東病棟");
        String user = realm.createUser("contact");
        String periodOfService = createdId(api.postJson("/periods-of-service", "{\"userId\": \"" + user
                + "\", \"validFrom\": \"2020-04-01\"}"));
        giveRole(api, periodOfService, nursing,
                "\"role\": \"hr-contact\", \"includesDescendants\": true, \"validFrom\": \"2021-04-01\"");
        giveRole(api, periodOfService, ward, "\"role\": \"approver\", \"validFrom\": \"2022-04-01\"");
        giveRole(api, periodOfService, ward,
                "\"role\": \"hr-contact\", \"validFrom\": \"2020-04-01\", \"validTo\": \"2021-04-01\"");
        ExampleTokens tokens = ExampleTokens.ofMapper(realm.name, MAPPER, Map.of());

        JsonNode token = tokens.accessToken(user);

        assertEquals(JSON.readTree("""
                [{"role": "hr-contact", "orgUnitId": "%s", "orgUnitName": "看護部", "includesDescendants": true},
                 {"role": "approver", "orgUnitId": "%s", "orgUnitName": "東病棟", "includesDescendants": false}]"""
                .formatted(nursing, ward)), token.get("unitRoles"));
        assertFalse(token.has("assignments"));
        // A user with no person, and so with no role, gets an empty list.
        assertEquals(JSON.createArrayNode(), tokens.accessToken(realm.createUser("nobody")).get("unitRoles"));

        int bytes = JSON.writeValueAsBytes(token.get("unitRoles")).length;
        ExampleTokens limited = ExampleTokens.ofMapper(realm.name, MAPPER,
                Map.of("claim.name", "over", "fuhito.max.bytes", String.valueOf(bytes - 1)));
        assertFalse(limited.accessToken(user).has("over"));
        assertEquals(token.get("unitRoles"), limited.userInfo(user).get("over"));
    }

    // The admin console reads this to offer the mapper and to show its help.
    @Test
    void theServerInfoDescribesTheMapper() {
        var mapper = KEYCLOAK.getKeycloakAdminClient().serverInfo().getInfo().getProtocolMapperTypes()
                .get("openid-connect").stream()
                .filter(type -> type.getId().equals(MAPPER))
                .findFirst()
                .orElseThrow();

        assertEquals("Org unit roles", mapper.getName());
        assertEquals("Token mapper", mapper.getCategory());
        assertTrue(mapper.getHelpText().contains("roles that the user holds over org units"), mapper.getHelpText());
        assertEquals(List.of("4096"), mapper.getProperties().stream()
                .filter(property -> property.getName().equals("fuhito.max.bytes"))
                .map(property -> property.getDefaultValue())
                .toList());
    }
}
