package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrganizationInClaimIT {

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static String createUnit(Api api, String name, String parentId) throws Exception {
        return createdId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \""
                + name + "\"}}, \"validFrom\": \"2020-04-01\""
                + (parentId == null ? "" : ", \"parentId\": \"" + parentId + "\"") + "}"));
    }

    private static String linkOrganization(TestRealm realm, String alias, String unit) throws Exception {
        String id = realm.createOrganization(alias);
        HttpResponse<String> linked = realm.api.putWithVersion("/org-units/" + unit + "/organization",
                "{\"organizationId\": \"" + id + "\"}");
        assertTrue(linked.statusCode() < 300, linked.body());
        return id;
    }

    // The alias in the entry of each org unit.
    private static Map<String, String> aliasesInToken(ExampleTokens tokens, String user) throws Exception {
        Map<String, String> aliases = new HashMap<>();
        for (JsonNode entry : tokens.accessToken(user).get("assignments")) {
            aliases.put(entry.get("orgUnitName").asText(), entry.path("organization").asText("none"));
        }
        return aliases;
    }

    @Test
    void eachEntryHasTheOrganizationOfTheNearestUnitThatLinksOne() throws Exception {
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        TestRealm realm = TestRealm.withEmployer("organization-in-claim");
        Api api = realm.api;
        String name = realm.name;
        var settings = admin.realm(name).toRepresentation();
        settings.setOrganizationsEnabled(true);
        admin.realm(name).update(settings);
        ExampleTokens tokens = ExampleTokens.ofMapper(name, "fuhito-assignments-mapper",
                Map.of(ExampleTokens.FIELDS, "orgUnitId##orgUnitName##organization"));
        String hospital = createUnit(api, "X病院", null);
        String nursing = createUnit(api, "看護部", hospital);
        String clinic = createUnit(api, "分院", hospital);
        String union = createUnit(api, "労働組合", null);
        linkOrganization(realm, "x-hospital", hospital);
        String ofClinic = linkOrganization(realm, "x-clinic", clinic);
        String user = realm.createUser("nurse");
        String periodOfService = createdId(api.postJson("/periods-of-service", "{\"userId\": \"" + user
                + "\", \"validFrom\": \"2020-04-01\"}"));
        for (String unit : List.of(hospital, nursing, clinic, union)) {
            createdId(api.postJson("/assignments", "{\"periodOfServiceId\": \"" + periodOfService
                    + "\", \"orgUnitId\": \"" + unit + "\", \"validFrom\": \"2020-04-01\"}"));
        }

        assertEquals(
                Map.of("X病院", "x-hospital", "看護部", "x-hospital", "分院", "x-clinic", "労働組合", "none"),
                aliasesInToken(tokens, user));

        // The link goes away with the organization. The unit above still links one.
        admin.realm(name).organizations().get(ofClinic).delete().close();
        assertEquals("x-hospital", aliasesInToken(tokens, user).get("分院"));

        settings.setOrganizationsEnabled(false);
        admin.realm(name).update(settings);
        assertEquals("none", aliasesInToken(tokens, user).get("X病院"));
    }
}
