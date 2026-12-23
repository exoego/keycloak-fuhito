package net.exoego.keycloak.fuhito;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.core.Response;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.ProtocolMapperRepresentation;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A client with one token mapper, and the example tokens that Keycloak makes for a user of it with no login.
 */
final class ExampleTokens {

    /** The setting with the fields of the claim of the assignments. */
    static final String FIELDS = "fuhito.claim.fields";

    /** Every field but the staff number and the status. */
    static final String MOST_FIELDS = "assignmentId##orgUnitId##orgUnitName##orgUnitPath##orgUnitCode##unitType"
            + "##unitCategory##jobTitle##occupation##kind##effectiveWorkLocation##effectiveCostCenter##organization"
            + "##head##primary";

    private final String realm;
    private final String client;

    private ExampleTokens(String realm, String client) {
        this.realm = realm;
        this.client = client;
    }

    static ExampleTokens ofMapper(String realm, String mapperId, Map<String, String> settings) {
        Map<String, String> config = new HashMap<>(settings);
        config.put("access.token.claim", "true");
        config.put("userinfo.token.claim", "true");
        ProtocolMapperRepresentation mapper = mapperOf(mapperId, config);
        var client = new ClientRepresentation();
        client.setPublicClient(true);
        client.setProtocolMappers(List.of(mapper));
        try (Response response = KEYCLOAK.getKeycloakAdminClient().realm(realm).clients().create(client)) {
            return new ExampleTokens(realm, CreatedResponseUtil.getCreatedId(response));
        }
    }

    private static ProtocolMapperRepresentation mapperOf(String mapperId, Map<String, String> config) {
        var mapper = new ProtocolMapperRepresentation();
        mapper.setName(mapperId);
        mapper.setProtocol("openid-connect");
        mapper.setProtocolMapper(mapperId);
        mapper.setConfig(config);
        return mapper;
    }

    /** Adds a mapper to a new client. Returns the error of Keycloak, or an empty text when it takes the mapper. */
    static String errorOfNewMapper(String realm, String mapperId, Map<String, String> settings) throws Exception {
        var clients = KEYCLOAK.getKeycloakAdminClient().realm(realm).clients();
        String id;
        try (Response response = clients.create(new ClientRepresentation())) {
            id = CreatedResponseUtil.getCreatedId(response);
        }
        try (Response response = clients.get(id).getProtocolMappers().createMapper(mapperOf(mapperId, settings))) {
            if (response.getStatus() == 201) {
                return "";
            }
            assertEquals(400, response.getStatus());
            return new ObjectMapper().readTree(response.readEntity(String.class)).get("error_description").asText();
        }
    }

    JsonNode accessToken(String user) throws Exception {
        return readExample("generate-example-access-token", user);
    }

    JsonNode userInfo(String user) throws Exception {
        return readExample("generate-example-userinfo", user);
    }

    private JsonNode readExample(String kind, String user) throws Exception {
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        HttpResponse<String> response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(
                        KEYCLOAK.getAuthServerUrl() + "/admin/realms/" + realm + "/clients/" + client
                                + "/evaluate-scopes/" + kind + "?scope=openid&userId=" + user))
                .header("Authorization", "Bearer " + admin.tokenManager().getAccessTokenString())
                .build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }
}
