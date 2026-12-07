package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.util.concurrent.CompletableFuture;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.update;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waiterOf;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waitingFor;
import static org.junit.jupiter.api.Assertions.assertEquals;

class OrgUnitCodeRaceIT {

    @Test
    void twoOrgUnitsWithOneCodeAtOnceStoreOne() throws Exception {
        TestRealm realm = TestRealm.create("code-race");
        Api api = realm.api;
        String unit = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, \"code\": \"ward\", "
                + "\"validFrom\": \"2026-04-01\"}";
        // The first write of a realm makes the counter of its change log.
        assertEquals(201, api.post("/org-units", unit.replace("ward", "other")).statusCode());

        CompletableFuture<HttpResponse<String>> first;
        CompletableFuture<HttpResponse<String>> second;
        try (Connection holder = KeycloakEnvironment.connection()) {
            holder.setAutoCommit(false);
            // A create stores the unit before it counts up. So the second one finds the code free, and then waits for
            // the first one. Two creates that store at once can also end in a deadlock, with write.aborted.
            update(holder, "update fuhito_change_log_counter set last_sequence = last_sequence where realm_id = ?",
                    realm.id());
            first = waitingFor(holder, () -> api.post("/org-units", unit));
            second = waitingFor(waiterOf(holder), () -> api.post("/org-units", unit));
            holder.commit();
        }

        assertEquals(201, first.get().statusCode(), first.get().body());
        assertEquals(409, second.get().statusCode(), second.get().body());
        JsonNode refused = Api.json(second.get());
        assertEquals("org_unit.code_taken", refused.get("error").asText());
        assertEquals("ward", refused.get("params").get("code").asText());
    }
}
