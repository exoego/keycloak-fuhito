package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.logLength;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.readUntil;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.updateOne;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waiterOf;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waitingFor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Two writes at the same moment can both pass a check, and the second one then breaks a rule of the database. The log
 * of Keycloak names the rule and no value of the row.
 */
class BrokenRuleIT {

    // The first write stores its rows and waits to count up the change log, so the second one does not see them.
    private static HttpResponse<String> secondWhileFirstWaits(TestRealm realm, int status,
            Callable<HttpResponse<String>> first, Callable<HttpResponse<String>> second) throws Exception {
        CompletableFuture<HttpResponse<String>> one;
        CompletableFuture<HttpResponse<String>> two;
        try (Connection holder = KeycloakEnvironment.openConnection()) {
            holder.setAutoCommit(false);
            updateOne(holder, "update fuhito_change_log_counter set last_sequence = last_sequence where realm_id = ?",
                    realm.realmId());
            one = waitingFor(holder, first);
            two = waitingFor(waiterOf(holder), second);
            holder.commit();
        }
        assertEquals(status, one.get().statusCode(), one.get().body());
        return two.get();
    }

    private static void assertAborted(HttpResponse<String> response) throws Exception {
        assertEquals(409, response.statusCode(), response.body());
        JsonNode body = Api.jsonBody(response);
        assertEquals("write.aborted", body.get("error").asText(), response.body());
        assertTrue(body.path("params").isEmpty(), response.body());
    }

    // The container hands the log over a little later.
    private static void assertLogged(int since, String path, String cause, String secret) throws Exception {
        String end = " POST " + path + " failed with 409 write.aborted. PostgreSQL stopped a statement with " + cause
                + ".";
        List<String> lines = readUntil(
                () -> KEYCLOAK.getLogs().substring(since).lines().filter(line -> line.endsWith(end)).toList(),
                found -> !found.isEmpty());
        String log = KEYCLOAK.getLogs().substring(since);
        assertEquals(1, lines.size(), log);
        assertTrue(lines.getFirst().contains(" WARN "), lines.getFirst());
        assertFalse(log.contains(secret), log);
    }

    @Test
    void twoPeopleWithOneExternalIdAtOnceStoreOne() throws Exception {
        TestRealm realm = TestRealm.withEmployer("broken-unique");
        Api api = realm.api;
        String person = "{\"source\": \"hr\", \"externalId\": \"SECRET-1\", \"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"SECRET-NAME\"}}}";
        int log = logLength();

        HttpResponse<String> response = secondWhileFirstWaits(realm, 201, () -> api.postJson("/people", person),
                () -> api.postJson("/people", person));

        assertAborted(response);
        assertLogged(log, "/admin/realms/" + realm.name + "/fuhito/people", "23505: duplicate key value violates "
                + "unique constraint \"uk_fuhito_external_id_value\"", "SECRET");
        // The same request now gets the error of the check.
        HttpResponse<String> again = api.postJson("/people", person);
        assertEquals(409, again.statusCode(), again.body());
        assertEquals("external_id.taken", Api.jsonBody(again).get("error").asText());
    }

    @Test
    void aWriteThatUsesAnItemThatAnotherWriteRemovesStoresNothing() throws Exception {
        TestRealm realm = TestRealm.withEmployer("broken-foreign");
        Api api = realm.api;
        String kind = realm.refItem("QUALIFICATION", "license", "免許");
        String person = Api.jsonBody(api.postJson("/people",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": "
                + "\"山田\"}}}")).get("id").asText();
        String qualification = "{\"personId\": \"" + person + "\", \"kind\": \"license\", "
                + "\"number\": \"SECRET-2\", \"validFrom\": \"2020-04-01\"}";
        int log = logLength();

        HttpResponse<String> response = secondWhileFirstWaits(realm, 204,
                () -> api.deleteWithVersion("/ref-items/" + kind),
                () -> api.postJson("/qualifications", qualification));

        assertAborted(response);
        assertLogged(log, "/admin/realms/" + realm.name + "/fuhito/qualifications", "23503: insert or update on table "
                + "\"fuhito_qualification\" violates foreign key constraint \"fk_fuhito_qualification_kind\"",
                "SECRET");
        assertEquals("0", ImportIT.countRows(realm, "fuhito_qualification"));
        HttpResponse<String> again = api.postJson("/qualifications", qualification);
        assertEquals(400, again.statusCode(), again.body());
        assertEquals("ref_item.unknown", Api.jsonBody(again).get("error").asText());
    }
}
