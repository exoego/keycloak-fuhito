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

    private final String realm;
    private final String client;

    private ExampleTokens(String realm, String client) {
        this.realm = realm;
        this.client = client;
    }

    static ExampleTokens ofMapper(String realm, String mapperId, Map<String, String> settings) {
        var mapper = new ProtocolMapperRepresentation();
        mapper.setName(mapperId);
        mapper.setProtocol("openid-connect");
        mapper.setProtocolMapper(mapperId);
        Map<String, String> config = new HashMap<>(settings);
        config.put("access.token.claim", "true");
        config.put("userinfo.token.claim", "true");
        mapper.setConfig(config);
        var client = new ClientRepresentation();
        client.setPublicClient(true);
        client.setProtocolMappers(List.of(mapper));
        try (Response response = KEYCLOAK.getKeycloakAdminClient().realm(realm).clients().create(client)) {
            return new ExampleTokens(realm, CreatedResponseUtil.getCreatedId(response));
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
