package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.KeycloakBuilder;
import org.keycloak.admin.client.resource.ClientScopeEvaluateResource;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.ClientScopeRepresentation;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.ProtocolMapperRepresentation;
import org.keycloak.representations.idm.UserRepresentation;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Which admin roles of Keycloak read the claim of the token mapper without a role of the extension. The docs say the
 * same.
 */
class TokenClaimReadersIT {

    private static final String MANAGEMENT = "realm-management";
    private static final String PASSWORD = "token-claim-password";

    private static TestRealm realm;
    private static RealmResource ofMaster;
    private static String clerk;
    private static String scope;

    @BeforeAll
    static void createAScopeWithTheMapper() throws Exception {
        realm = TestRealm.withEmployer("claim-readers");
        ofMaster = KEYCLOAK.getKeycloakAdminClient().realm(realm.name);
        clerk = createClerk();
        String unit = createdId(realm.api.postJson("/org-units", "{\"primaryLanguage\": \"en\", \"names\": {\"en\": "
                + "{\"name\": \"Ward\"}}, \"validFrom\": \"2020-04-01\"}"));
        String periodOfService = createdId(realm.api.postJson("/periods-of-service", "{\"userId\": \"" + clerk
                + "\", \"validFrom\": \"2020-04-01\", \"staffNumber\": \"S-77\"}"));
        createdId(realm.api.postJson("/assignments",
                "{\"periodOfServiceId\": \"" + periodOfService + "\", \"orgUnitId\": \""
                + unit + "\", \"primary\": true, \"validFrom\": \"2020-04-01\"}"));

        var mapper = new ProtocolMapperRepresentation();
        mapper.setName("org assignments");
        mapper.setProtocol("openid-connect");
        mapper.setProtocolMapper("fuhito-assignments-mapper");
        mapper.setConfig(Map.of("access.token.claim", "true", "userinfo.token.claim", "true",
                ExampleTokens.FIELDS, "orgUnitId##staffNumber"));
        var withMapper = new ClientScopeRepresentation();
        withMapper.setName("org");
        withMapper.setProtocol("openid-connect");
        withMapper.setProtocolMappers(List.of(mapper));
        try (Response response = ofMaster.clientScopes().create(withMapper)) {
            scope = CreatedResponseUtil.getCreatedId(response);
        }
    }

    @AfterAll
    static void removeRealm() {
        realm.removeRealm();
    }

    private static String createClerk() {
        var credential = new CredentialRepresentation();
        credential.setType(CredentialRepresentation.PASSWORD);
        credential.setValue(PASSWORD);
        credential.setTemporary(false);
        var user = new UserRepresentation();
        user.setUsername("clerk");
        user.setEmail("clerk@example.com");
        user.setEmailVerified(true);
        user.setFirstName("Test");
        user.setLastName("Clerk");
        user.setEnabled(true);
        user.setCredentials(List.of(credential));
        try (Response response = ofMaster.users().create(user)) {
            return CreatedResponseUtil.getCreatedId(response);
        }
    }

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static RealmResource realmAs(String username, String... roles) {
        return PermissionsIT.loginWithRoles(KEYCLOAK.getKeycloakAdminClient(), realm.name, MANAGEMENT, username, roles)
                .realm(realm.name);
    }

    private static String createClient(RealmResource caller, String clientId) {
        var client = new ClientRepresentation();
        client.setClientId(clientId);
        client.setPublicClient(true);
        client.setDirectAccessGrantsEnabled(true);
        try (Response response = caller.clients().create(client)) {
            return CreatedResponseUtil.getCreatedId(response);
        }
    }

    @Test
    void aHolderOfManageClientsAddsTheScopeToAClientAndReadsTheUsersWhoLogIn() throws Exception {
        RealmResource ofClients = realmAs("clients-admin", "manage-clients");
        String client = createClient(ofClients, "own-app");

        ofClients.clients().get(client).addDefaultClientScope(scope);

        try (Keycloak login = KeycloakBuilder.builder().serverUrl(KEYCLOAK.getAuthServerUrl()).realm(realm.name)
                .clientId("own-app").username("clerk").password(PASSWORD).build()) {
            String token = login.tokenManager().getAccessTokenString();
            JsonNode claims = new ObjectMapper().readTree(new String(
                    Base64.getUrlDecoder().decode(token.split("\\.", -1)[1]), StandardCharsets.UTF_8));
            assertEquals(List.of("S-77"), claims.get("assignments").findValuesAsText("staffNumber"));
        }
    }

    @Test
    void aHolderOfViewClientsAndViewUsersReadsAnyUserWithAnExampleToken() {
        String client = createClient(ofMaster, "shared-app");
        ofMaster.clients().get(client).addDefaultClientScope(scope);
        ClientScopeEvaluateResource both = realmAs("both", "view-clients", "view-users")
                .clients().get(client).clientScopesEvaluate();

        Map<?, ?> entry = (Map<?, ?>) ((List<?>) both.generateExampleUserinfo("openid", clerk).get("assignments"))
                .getFirst();

        assertEquals("S-77", entry.get("staffNumber"));
        for (String role : List.of("view-clients", "view-users", "manage-clients")) {
            ClientScopeEvaluateResource one = realmAs("only-" + role, role)
                    .clients().get(client).clientScopesEvaluate();
            assertThrows(ForbiddenException.class, () -> one.generateExampleUserinfo("openid", clerk), role);
        }
    }
}
