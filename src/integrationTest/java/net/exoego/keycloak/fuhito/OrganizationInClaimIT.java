package net.exoego.keycloak.fuhito;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.ProtocolMapperRepresentation;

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

    private static String createClient(Keycloak admin, String realm) {
        var mapper = new ProtocolMapperRepresentation();
        mapper.setName("org assignments");
        mapper.setProtocol("openid-connect");
        mapper.setProtocolMapper("fuhito-assignments-mapper");
        mapper.setConfig(Map.of("access.token.claim", "true"));
        var client = new ClientRepresentation();
        client.setClientId("app");
        client.setPublicClient(true);
        client.setProtocolMappers(List.of(mapper));
        try (Response response = admin.realm(realm).clients().create(client)) {
            return CreatedResponseUtil.getCreatedId(response);
        }
    }

    // The alias in the entry of each org unit, in an example token that Keycloak makes for the user.
    private static Map<String, String> aliasesInToken(Keycloak admin, String realm, String client, String user)
            throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(
                        KEYCLOAK.getAuthServerUrl() + "/admin/realms/" + realm + "/clients/" + client
                                + "/evaluate-scopes/generate-example-access-token?scope=openid&userId=" + user))
                .header("Authorization", "Bearer " + admin.tokenManager().getAccessTokenString())
                .build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response.body());
        Map<String, String> aliases = new HashMap<>();
        for (JsonNode entry : Api.jsonBody(response).get("assignments")) {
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
        String client = createClient(admin, name);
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
                aliasesInToken(admin, name, client, user));

        // The link goes away with the organization. The unit above still links one.
        admin.realm(name).organizations().get(ofClinic).delete().close();
        assertEquals("x-hospital", aliasesInToken(admin, name, client, user).get("分院"));

        settings.setOrganizationsEnabled(false);
        admin.realm(name).update(settings);
        assertEquals("none", aliasesInToken(admin, name, client, user).get("X病院"));
    }
}
