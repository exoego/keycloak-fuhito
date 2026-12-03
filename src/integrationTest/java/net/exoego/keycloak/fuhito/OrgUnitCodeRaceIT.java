package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waitingFor;
import static org.junit.jupiter.api.Assertions.assertEquals;

class OrgUnitCodeRaceIT {

    @Test
    void twoOrgUnitsWithOneCodeAtOnceStoreOne() throws Exception {
        Api api = TestRealm.create("code-race").api;
        String unit = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, \"code\": \"ward\", "
                + "\"validFrom\": \"2026-04-01\"}";

        CompletableFuture<HttpResponse<String>> first;
        CompletableFuture<HttpResponse<String>> second;
        try (Connection holder = KeycloakEnvironment.connection()) {
            holder.setAutoCommit(false);
            // The table can be read but not written. So each create finds the code free before the other stores it.
            try (Statement lock = holder.createStatement()) {
                lock.execute("lock table fuhito_org_unit_version in share mode");
            }
            first = waitingFor(holder, () -> api.post("/org-units", unit));
            second = waitingFor(holder, () -> api.post("/org-units", unit));
            holder.commit();
        }

        List<Integer> statuses = List.of(first.get().statusCode(), second.get().statusCode());
        assertEquals(List.of(201, 409), statuses.stream().sorted().toList(),
                first.get().body() + " " + second.get().body());
        JsonNode refused = Api.json(first.get().statusCode() == 409 ? first.get() : second.get());
        assertEquals("org_unit.code_taken", refused.get("error").asText());
        assertEquals("ward", refused.get("params").get("code").asText());
    }
}
