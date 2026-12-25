package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import jakarta.ws.rs.WebApplicationException;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.deadlocksSince;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.holdingRealm;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.holdingRow;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.logLength;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.runSql;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waiterOf;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waitingFor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealmRemovalIT {

    private static final List<String> TABLES = List.of("fuhito_hierarchy", "fuhito_ref_item", "fuhito_ref_item_name",
            "fuhito_attribute_definition", "fuhito_ref_kind", "fuhito_ref_kind_name", "fuhito_external_id", "fuhito_job_run", "fuhito_org_unit",
            "fuhito_org_unit_version", "fuhito_org_unit_version_name", "fuhito_org_unit_link",
            "fuhito_org_unit_succession", "fuhito_employment", "fuhito_period_of_service",
            "fuhito_period_of_service_terms",
            "fuhito_assignment", "fuhito_assignment_version", "fuhito_change_order", "fuhito_change_log", "fuhito_change_log_counter", "fuhito_qualification",
            "fuhito_reporting_line", "fuhito_unit_role", "fuhito_person_mask", "fuhito_person", "fuhito_person_name", "fuhito_erasure",
            "fuhito_realm_write", "fuhito_removed_id", "fuhito_removed_id_key");

    private static final String UNIT = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"%s\"}}, "
            + "\"validFrom\": \"2026-04-01\"}";

    // A new table must be added to this test and to the cleanup. This test fails until that is done.
    @Test
    void thisTestKnowsEveryTable() throws Exception {
        String tables = KeycloakEnvironment.runSql("select string_agg(table_name, ',' order by table_name)"
                + " from information_schema.columns where table_name like 'fuhito\\_%' and column_name = 'realm_id'");

        assertEquals(TABLES.stream().sorted().toList(), List.of(tables.split(",")));
    }

    @Test
    void removingARealmDeletesItsRowsAndNoOthers() throws Exception {
        TestRealm removed = TestRealm.withEmployer("removal", Map.of("fuhito.sync.enabled", "true"));
        TestRealm kept = TestRealm.withEmployer("removal", Map.of("fuhito.sync.enabled", "true"));
        fillEveryTable(removed);
        fillEveryTable(kept);
        String removedId = removed.realmId();
        String keptId = kept.realmId();
        for (String table : TABLES) {
            assertEquals(countRows(table, keptId), countRows(table, removedId), table);
            assertNotEquals("0", countRows(table, removedId), table);
        }

        removed.removeRealm();

        for (String table : TABLES) {
            assertEquals("0", countRows(table, removedId), table);
            assertNotEquals("0", countRows(table, keptId), table);
        }
    }

    @Test
    void aWriteThatWaitsForTheRemovalOfItsRealmFailsAndLeavesNoRows() throws Exception {
        record Write(String name, Function<Api, Callable<HttpResponse<String>>> call) {
        }
        List<Write> writes = List.of(
                new Write("write", api -> () -> api.postJson("/org-units", UNIT.formatted("A"))),
                new Write("bulk write", api -> () -> api.postJson("/imports", """
                        {"effectiveDate": "2026-04-01", "hierarchies": [{"externalId": "p", "code": "p", "name": "P"}]}""")));
        for (Write write : writes) {
            // A realm from before the row has none, and its first write adds it.
            for (boolean withRow : List.of(true, false)) {
                String name = write.name() + (withRow ? "" : " of a realm without its row");
                TestRealm realm = TestRealm.newRealm("removal-wait");
                String realmId = realm.realmId();
                if (!withRow) {
                    runSql("delete from fuhito_realm_write where realm_id = '" + realmId + "'");
                }
                String hierarchy = runSql("select id from fuhito_hierarchy where realm_id = '" + realmId + "'");
                CompletableFuture<HttpResponse<String>> removal;
                CompletableFuture<HttpResponse<String>> late;
                try (Connection first = holdingRow("fuhito_hierarchy", hierarchy)) {
                    // The removal deleted the row of the realm, and waits for the hierarchy.
                    removal = waitingFor(first, () -> {
                        realm.removeRealm();
                        return null;
                    });
                    late = waitingFor(waiterOf(first), write.call().apply(realm.api));
                    first.commit();
                }

                removal.get();
                HttpResponse<String> response = late.get();
                for (String table : TABLES) {
                    assertEquals("0", countRows(table, realmId), name + " " + table);
                }
                assertEquals(404, response.statusCode(), name + " " + response.body());
                assertEquals("realm.not_found", Api.jsonBody(response).get("error").asText(), name);
            }
        }
    }

    @Test
    void theRemovalWaitsForTheFirstWriteOfARealmWithoutItsRowAndDeletesWhatItWrote() throws Exception {
        TestRealm realm = TestRealm.newRealm("removal-after-write");
        Api api = realm.api;
        String realmId = realm.realmId();
        var created = api.postJson("/org-units", UNIT.formatted("A"));
        assertEquals(201, created.statusCode(), created.body());
        String unit = Api.jsonBody(created).get("id").asText();
        runSql("delete from fuhito_realm_write where realm_id = '" + realmId + "'");

        CompletableFuture<HttpResponse<String>> write;
        CompletableFuture<HttpResponse<String>> removal;
        try (Connection first = holdingRow("fuhito_org_unit", unit)) {
            // The write added the row of the realm, and waits for the unit.
            write = waitingFor(first, () -> api.putWithVersion("/org-units/" + unit, UNIT.formatted("B")));
            removal = waitingFor(waiterOf(first), () -> {
                realm.removeRealm();
                return null;
            });
            first.commit();
        }

        HttpResponse<String> written = write.get();
        assertEquals(200, written.statusCode(), written.body());
        removal.get();
        for (String table : TABLES) {
            assertEquals("0", countRows(table, realmId), table);
        }
    }

    // The mask locks the row of the user before the rows of the extension, as the removal of the realm does. So one
    // waits for the other, in either order, and the removal does not fail.
    @Test
    void aMaskThatEmptiesTheNameAndTheRemovalOfItsRealmWaitForEachOtherInTurn() throws Exception {
        for (boolean maskFirst : List.of(true, false)) {
            String name = maskFirst ? "the mask first" : "the removal first";
            TestRealm realm = TestRealm.newRealm("removal-mask");
            String realmId = realm.realmId();
            String user = realm.createUser("leaver", "Taro", "Sato");
            String person = Api.jsonBody(realm.api.postJson("/people", "{\"userId\": \"" + user + "\"}")).get("id")
                    .asText();
            Callable<HttpResponse<String>> mask = () -> realm.api.postWithVersion("/people/" + person
                    + "/mask?clearKeycloakName=true", "");
            Callable<Integer> removal = () -> {
                try {
                    realm.removeRealm();
                    return 204;
                } catch (WebApplicationException e) {
                    return e.getResponse().getStatus();
                }
            };
            int log = logLength();
            CompletableFuture<HttpResponse<String>> masked;
            CompletableFuture<Integer> removed;
            if (maskFirst) {
                try (Connection first = holdingRow("fuhito_person", person)) {
                    // The mask holds the row of the user, and waits for the person. The removal waits for the user.
                    masked = waitingFor(first, mask);
                    removed = waitingFor(waiterOf(first), removal);
                    first.commit();
                }
            } else {
                try (Connection first = holdingRealm(realmId, false)) {
                    // The removal deleted every user, and waits for another write of the realm. The mask waits for
                    // the user.
                    removed = waitingFor(first, removal);
                    masked = waitingFor(waiterOf(first), mask);
                    first.commit();
                }
            }

            assertEquals(204, removed.get(), name);
            HttpResponse<String> response = masked.get();
            if (maskFirst) {
                assertEquals(200, response.statusCode(), name + " " + response.body());
                assertTrue(Api.jsonBody(response).get("keycloakNameCleared").asBoolean(), name);
            } else {
                assertEquals(404, response.statusCode(), name + " " + response.body());
                assertEquals("realm.not_found", Api.jsonBody(response).get("error").asText(), name);
            }
            assertEquals(0, deadlocksSince(log), name);
            for (String table : TABLES) {
                assertEquals("0", countRows(table, realmId), name + " " + table);
            }
        }
    }

    // Puts at least one row into every table.
    private static void fillEveryTable(TestRealm realm) throws Exception {
        Api api = realm.api;
        realm.refItem("UNIT_TYPE", "hospital", "Hospital");
        var parent = api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"P\"}}, \"unitType\": \"hospital\", \"validFrom\": \"2026-04-01\"}");
        assertEquals(201, parent.statusCode(), parent.body());
        assertEquals(201, api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"C\"}}, \"parentId\": \""
                + Api.jsonBody(parent).get("id").asText() + "\", \"validFrom\": \"2026-04-01\"}").statusCode());
        var old = api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Old\"}}, \"validFrom\": \"2026-04-01\"}");
        assertEquals(201, old.statusCode(), old.body());
        var succession = api.postWithVersion("/reorganizations", "{\"effectiveDate\": \"2027-04-01\", \"steps\": [{\"op\": "
                + "\"succeed\", \"id\": \"" + Api.jsonBody(old).get("id").asText() + "\", \"successorIds\": [\""
                + Api.jsonBody(parent).get("id").asText() + "\"]}]}");
        assertEquals(200, succession.statusCode(), succession.body());
        assertEquals(201, api.postJson("/change-orders",
                "{\"title\": \"Order\", \"effectiveDate\": \"2026-04-01\"}").statusCode());
        assertEquals(201, api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Visitor\"}}}").statusCode());
        // The erase remembers the ID that a system has for the person.
        var erased = api.postJson("/people",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Erased\"}}, "
                + "\"source\": \"hr\", \"externalId\": \"E-1\"}");
        assertEquals(201, erased.statusCode(), erased.body());
        assertEquals(204, api.deleteWithVersion("/people/" + Api.jsonBody(erased).get("id").asText() + "/data").statusCode());
        String staff = realm.createUser("staff");
        realm.refItem("QUALIFICATION", "license", "License");
        assertEquals(201, api.postJson("/qualifications", "{\"userId\": \"" + staff
                + "\", \"kind\": \"license\", \"validFrom\": \"2020-04-01\"}").statusCode());
        String former = realm.createUser("former");
        assertEquals(201, api.postJson("/periods-of-service", "{\"userId\": \"" + former
                + "\", \"validFrom\": \"2020-04-01\", \"validTo\": \"2021-04-01\"}").statusCode());
        assertEquals(200, api.postJson("/users/" + former + "/mask", "").statusCode());
        var periodOfService = api.postJson("/periods-of-service", "{\"userId\": \"" + staff
                + "\", \"validFrom\": \"2026-04-01\"}");
        assertEquals(201, periodOfService.statusCode(), periodOfService.body());
        var assignment = api.postJson("/assignments",
                "{\"periodOfServiceId\": \"" + Api.jsonBody(periodOfService).get("id")
                .asText() + "\", \"orgUnitId\": \"" + Api.jsonBody(parent).get("id").asText()
                + "\", \"validFrom\": \"2026-04-01\"}");
        assertEquals(201, assignment.statusCode(), assignment.body());
        assertEquals(201, api.postJson("/reporting-lines",
                "{\"assignmentId\": \"" + Api.jsonBody(assignment).get("id").asText()
                + "\", \"managerUserId\": \"" + realm.createUser("manager") + "\", \"validFrom\": \"2026-04-01\"}").statusCode());
        assertEquals(201, api.postJson("/attribute-definitions",
                "{\"target\": \"PERSON\", \"name\": \"note\", \"type\": \"STRING\"}").statusCode());
        assertEquals(200, api.putWithVersion("/external-ids", "{\"resourceType\": \"ORG_UNIT\", \"resourceId\": \""
                + Api.jsonBody(parent).get("id").asText() + "\", \"source\": \"payroll\", \"externalId\": \"P-1\"}")
                .statusCode());
        assertEquals(201, api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Guest\"}}}").statusCode());
        assertEquals(201, api.postJson("/ref-kinds", "{\"code\": \"site\", \"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"Site\"}}}").statusCode());
        // The sync records its run.
        var synced = api.postJson("/attribute-sync/run", "");
        assertEquals(200, synced.statusCode(), synced.body());
        realm.refItem("UNIT_ROLE", "approver", "Approver");
        assertEquals(201, api.postJson("/unit-roles",
                "{\"periodOfServiceId\": \"" + Api.jsonBody(periodOfService).get("id")
                .asText() + "\", \"orgUnitId\": \"" + Api.jsonBody(parent).get("id").asText()
                + "\", \"role\": \"approver\", \"validFrom\": \"2026-04-01\"}").statusCode());
    }

    private static String countRows(String table, String realmId) throws Exception {
        return KeycloakEnvironment.runSql("select count(*) from " + table + " where realm_id = '" + realmId + "'");
    }
}
