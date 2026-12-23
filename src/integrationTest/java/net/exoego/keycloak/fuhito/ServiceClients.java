package net.exoego.keycloak.fuhito;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import jakarta.ws.rs.core.Response;
import org.keycloak.OAuth2Constants;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.KeycloakBuilder;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.ClientScopeRepresentation;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Clients of one test class whose service accounts call the API.
 */
final class ServiceClients implements AutoCloseable {

    private static final String MASTER = "master";
    private static final String SECRET = "secret-of-the-client";

    private final List<Keycloak> logins = new ArrayList<>();
    private final List<String> masterClients = new ArrayList<>();

    /**
     * Creates a client whose service account holds some roles of an admin client, and logs it in.
     *
     * @param target the realm that the client calls the API for
     * @param realmOfClient the realm of the client
     * @param clientId the client ID
     * @param adminClient the client that has the roles
     * @param roles the names of the roles
     * @return the API with the tokens of the client
     */
    Api createClient(String target, String realmOfClient, String clientId, String adminClient, String... roles) {
        var ofRealm = KEYCLOAK.getKeycloakAdminClient().realm(realmOfClient);
        var client = new ClientRepresentation();
        client.setClientId(clientId);
        client.setSecret(SECRET);
        client.setPublicClient(false);
        client.setServiceAccountsEnabled(true);
        client.setStandardFlowEnabled(false);
        String id;
        try (Response response = ofRealm.clients().create(client)) {
            assertEquals(201, response.getStatus());
            id = CreatedResponseUtil.getCreatedId(response);
        }
        if (realmOfClient.equals(MASTER)) {
            masterClients.add(id);
        }
        adminApiScope(realmOfClient).ifPresent(scope -> ofRealm.clients().get(id).addDefaultClientScope(scope));
        String account = ofRealm.clients().get(id).getServiceAccountUser().getId();
        String owner = ofRealm.clients().findByClientId(adminClient).getFirst().getId();
        ofRealm.users().get(account).roles().clientLevel(owner)
                .add(Arrays.stream(roles)
                        .map(role -> ofRealm.clients().get(owner).roles().get(role).toRepresentation())
                        .toList());
        return Api.withTokensOf(target, loginAsClient(realmOfClient, clientId));
    }

    // Keycloak 26.8.2 takes only a token with this scope at its admin API, and a new client does not have it.
    // Keycloak 26.8.0 has no such scope.
    static Optional<String> adminApiScope(String realmOfClient) {
        return KEYCLOAK.getKeycloakAdminClient().realm(realmOfClient).clientScopes().findAll().stream()
                .filter(scope -> scope.getName().equals("kc-admin-api"))
                .map(ClientScopeRepresentation::getId)
                .findFirst();
    }

    Keycloak loginAsClient(String realmOfClient, String clientId) {
        Keycloak login = KeycloakBuilder.builder()
                .serverUrl(KEYCLOAK.getAuthServerUrl())
                .realm(realmOfClient)
                .clientId(clientId)
                .clientSecret(SECRET)
                .grantType(OAuth2Constants.CLIENT_CREDENTIALS)
                .build();
        logins.add(login);
        return login;
    }

    @Override
    public void close() {
        logins.forEach(Keycloak::close);
        Keycloak keycloak = KEYCLOAK.getKeycloakAdminClient();
        masterClients.forEach(id -> keycloak.realm(MASTER).clients().get(id).remove());
    }
}
