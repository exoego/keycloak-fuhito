package net.exoego.keycloak.fuhito;

import java.sql.Connection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.UserRepresentation;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.holdingRealm;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.inBackground;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * A change in Keycloak waits only a few seconds for a bulk write that holds the realm, and then fails.
 */
class KeycloakChangeWaitIT {

    private static int statusOf(Response response) {
        try (response) {
            return response.getStatus();
        }
    }

    @Test
    void aChangeInKeycloakFailsWhenABulkWriteHoldsTheRealmForLong() throws Exception {
        TestRealm realm = TestRealm.withEmployer("keycloak-change-wait");
        Api api = realm.api;
        RealmResource keycloak = KEYCLOAK.getKeycloakAdminClient().realm(realm.name);
        String unit = Api.jsonBody(api.postJson("/org-units", """
                {"primaryLanguage": "ja", "names": {"ja": {"name": "課"}}, "validFrom": "2020-04-01"}"""))
                .get("id").asText();
        String removed = realm.createUser("removed");
        // The person of this user has no names, so the read of the person gives the name of the user.
        String renamed = realm.createUser("renamed", "花子", "山田");
        for (String user : List.of(removed, renamed)) {
            assertEquals(201, api.postJson("/staff", "{\"userId\": \"" + user + "\", \"orgUnitId\": \"" + unit
                    + "\", \"validFrom\": \"2025-04-01\"}").statusCode());
        }
        String organization = realm.createOrganization("wait");
        assertEquals(200, api.putWithVersion("/org-units/" + unit + "/organization",
                "{\"organizationId\": \"" + organization + "\"}").statusCode());
        long logBefore = Long.parseLong(KeycloakEnvironment.runSql(
                "select count(*) from fuhito_change_log where realm_id = '" + realm.realmId() + "'"));

        CompletableFuture<Integer> userRemoval;
        CompletableFuture<Integer> organizationRemoval;
        CompletableFuture<Integer> nameChange;
        try (Connection bulkWrite = holdingRealm(realm.realmId(), true)) {
            userRemoval = inBackground(() -> statusOf(keycloak.users().delete(removed)));
            organizationRemoval = inBackground(() -> statusOf(keycloak.organizations().get(organization).delete()));
            nameChange = inBackground(() -> {
                UserRepresentation user = keycloak.users().get(renamed).toRepresentation();
                user.setFirstName("太郎");
                try {
                    keycloak.users().get(renamed).update(user);
                    return 204;
                } catch (WebApplicationException e) {
                    return e.getResponse().getStatus();
                }
            });
            // The bulk write never ends, so each change ends on its own. Keycloak hides the error of a listener,
            // and then fails the update of the user at its commit.
            assertEquals(List.of(503, 503, 400), List.of(userRemoval.get(30, TimeUnit.SECONDS),
                    organizationRemoval.get(30, TimeUnit.SECONDS), nameChange.get(30, TimeUnit.SECONDS)));
            bulkWrite.rollback();
        }

        // Keycloak made none of the changes.
        assertEquals("removed", keycloak.users().get(removed).toRepresentation().getUsername());
        assertEquals(List.of("花子", "山田"), realm.nameOfUser(renamed));
        assertFalse(keycloak.organizations().get(organization).toRepresentation().getId().isEmpty());
        assertEquals(logBefore, Long.parseLong(KeycloakEnvironment.runSql(
                "select count(*) from fuhito_change_log where realm_id = '" + realm.realmId() + "'")));

        // The same changes go through once the bulk write is over.
        assertEquals(204, statusOf(keycloak.users().delete(removed)));
        assertEquals(204, statusOf(keycloak.organizations().get(organization).delete()));
    }
}
