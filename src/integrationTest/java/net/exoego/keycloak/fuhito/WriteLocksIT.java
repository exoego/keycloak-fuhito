package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.update;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waiterOf;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waitingFor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WriteLocksIT {

    private static JsonNode ok(HttpResponse<String> response) throws Exception {
        assertTrue(response.statusCode() < 300, response.statusCode() + " " + response.body());
        return response.body().isEmpty() ? null : Api.json(response);
    }

    private static long version(Api api, String path) throws Exception {
        return ok(api.get(path)).get("version").asLong();
    }

    // The update holds the row until the write has waited for it.
    private static HttpResponse<String> afterHolding(String sql, String id, Callable<HttpResponse<String>> write)
            throws Exception {
        CompletableFuture<HttpResponse<String>> later;
        try (Connection first = KeycloakEnvironment.connection()) {
            first.setAutoCommit(false);
            update(first, sql, id);
            later = waitingFor(first, write);
            first.commit();
        }
        return later.get();
    }

    @Test
    void aTransferOfEveryoneReadsThePeriodsOfServiceAfterAnotherWrite() throws Exception {
        TestRealm realm = TestRealm.create("locks-transfers");
        Api api = realm.api;
        String first = realm.legalEntity("法人");
        String unit = ok(api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, \"validFrom\": \"2026-04-01\"}")).get("id")
                .asText();
        JsonNode staff = ok(api.post("/staff", "{\"userId\": \"" + realm.user("nurse") + "\", \"orgUnitId\": \""
                + unit + "\", \"validFrom\": \"2026-04-01\"}"));
        String periodOfService = staff.get("periodOfService").get("id").asText();
        String second = realm.legalEntity("第二法人");

        // Another write holds the period of service and gives it a staff number.
        JsonNode moved = ok(afterHolding(
                "with p as (update fuhito_period_of_service set version = version + 1 where id = ? "
                + "returning employment_id) update fuhito_employment set staff_number = 'N-2' "
                + "where id in (select employment_id from p)", periodOfService,
                () -> api.post("/periods-of-service/transfers", "{\"fromEmployerId\": \"" + first
                        + "\", \"toEmployerId\": \"" + second + "\", \"validFrom\": \"2027-04-01\", "
                        + "\"keepStaffNumbers\": true}")));

        // The transfer read the period of service after that write. So the staff number stays, and the version goes on.
        JsonNode ended = ok(api.get("/periods-of-service/" + periodOfService));
        assertEquals(3, ended.get("version").asLong());
        assertEquals("N-2", ended.get("staffNumber").asText());
        String started = moved.get("periodsOfService").get(0).get("startedPeriodOfServiceId").asText();
        assertEquals("N-2", ok(api.get("/periods-of-service/" + started)).get("staffNumber").asText());
    }

    @Test
    void anEndOfAPeriodOfServiceReadsItsAssignmentsAfterAnotherWrite() throws Exception {
        TestRealm realm = TestRealm.withEmployer("locks-end");
        Api api = realm.api;
        String unit = ok(api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, \"validFrom\": \"2026-04-01\"}")).get("id")
                .asText();
        JsonNode staff = ok(api.post("/staff", "{\"userId\": \"" + realm.user("nurse") + "\", \"orgUnitId\": \""
                + unit + "\", \"validFrom\": \"2026-04-01\"}"));
        String periodOfService = staff.get("periodOfService").get("id").asText();
        String assignment = staff.get("assignment").get("id").asText();

        ok(afterHolding("update fuhito_assignment_version set version = version + 1 where id = ?", assignment,
                () -> api.put("/periods-of-service/" + periodOfService + "/end",
                "{\"version\": 1, \"validTo\": \"2027-04-01\"}")));

        assertEquals(3, version(api, "/assignments/" + assignment));
    }

    @Test
    void aSwitchOfThePrimaryAssignmentReadsTheOtherAssignmentsAfterAnotherWrite() throws Exception {
        TestRealm realm = TestRealm.withEmployer("locks-primary");
        Api api = realm.api;
        String unit = ok(api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, \"validFrom\": \"2026-04-01\"}")).get("id")
                .asText();
        String periodOfService = ok(api.post("/periods-of-service", "{\"userId\": \"" + realm.user("nurse")
                + "\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();
        String assignment = "{\"periodOfServiceId\": \"" + periodOfService + "\", \"orgUnitId\": \"" + unit
                + "\", \"validFrom\": \"2026-04-01\", \"primary\": %s}";
        String primary = ok(api.post("/assignments", assignment.formatted("true"))).get("id").asText();
        String other = ok(api.post("/assignments", assignment.formatted("false"))).get("id").asText();

        ok(afterHolding("update fuhito_assignment_version set version = version + 1 where id = ?", primary,
                () -> api.put("/assignments/" + other + "/details", "{\"version\": 1, \"validFrom\": \"2027-04-01\", "
                        + "\"primary\": true, \"switchPrimary\": true}")));

        assertEquals(3, version(api, "/assignments/" + primary));
    }

    @Test
    void anIdOfAnotherSystemReadsItsResourceAfterAnotherWrite() throws Exception {
        TestRealm realm = TestRealm.withEmployer("locks-external-ids");
        Api api = realm.api;
        String person = ok(api.post("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Ann\"}}}")).get("id").asText();
        String hold = "update fuhito_person set version = version + 1, attributes = '{\"desk\": \"Bob\"}' where id = ?";

        ok(afterHolding(hold, person, () -> api.put("/external-ids", "{\"resourceType\": \"PERSON\", "
                + "\"resourceId\": \"" + person + "\", \"source\": \"payroll\", \"externalId\": \"X-1\"}")));
        assertEquals(204, afterHolding(hold, person, () -> api.delete("/external-ids?resourceType=PERSON&resourceId="
                + person + "&source=payroll&version=1")).statusCode());

        JsonNode read = ok(api.get("/people/" + person));
        assertEquals(5, read.get("version").asLong());
        assertEquals("Bob", read.get("attributes").get("desk").asText());
    }

    @Test
    void aMaskReadsTheRecordsOfThePersonAfterAnotherWrite() throws Exception {
        TestRealm realm = TestRealm.withEmployer("locks-mask");
        Api api = realm.api;
        String person = ok(api.post("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Ann\"}}}")).get("id").asText();
        String periodOfService = ok(api.post("/periods-of-service", "{\"personId\": \"" + person + "\", "
                + "\"validFrom\": \"2020-04-01\", \"validTo\": \"2021-04-01\"}")).get("id").asText();
        String user = realm.user("leaver");
        String userPerson = ok(api.post("/people", "{\"userId\": \"" + user + "\"}")).get("id").asText();
        String hold = "update fuhito_period_of_service set version = version + 1 where id = ?";

        ok(afterHolding(hold, periodOfService, () -> api.post("/people/" + person + "/mask", "{\"version\": 1}")));
        assertEquals(3, version(api, "/periods-of-service/" + periodOfService));
        JsonNode mask = ok(afterHolding("update fuhito_person set version = version + 1 where id = ?", userPerson,
                () -> api.post("/users/" + user + "/mask", "")));
        assertEquals(3, mask.get("version").asLong());
    }

    @Test
    void aRemovalOfAUserReadsItsPeriodsOfServiceAfterAnotherWrite() throws Exception {
        TestRealm realm = TestRealm.withEmployer("locks-user-removal");
        Api api = realm.api;
        String user = realm.user("removed");
        String periodOfService = ok(api.post("/periods-of-service", "{\"userId\": \"" + user + "\", "
                + "\"validFrom\": \"2020-04-01\"}")).get("id").asText();

        afterHolding("update fuhito_period_of_service set version = version + 1 where id = ?", periodOfService, () -> {
            realm.removeUser(user);
            return null;
        });

        // The removal ended the period of service, and counted up the version that the other write left.
        assertEquals(3, version(api, "/periods-of-service/" + periodOfService));
    }

    @Test
    void aReorganizationLocksItsUnitsInTheOrderOfTheirIds() throws Exception {
        TestRealm realm = TestRealm.withEmployer("locks-reorganization");
        Api api = realm.api;
        List<String> units = new ArrayList<>();
        for (String name : List.of("A", "B")) {
            units.add(ok(api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name + "\"}}, \"validFrom\": \"2026-04-01\"}"))
                    .get("id").asText());
        }
        String low = Collections.min(units);
        String high = Collections.max(units);
        String change = "{\"op\": \"change\", \"id\": \"%s\", \"version\": 1, \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"C\"}}}";

        CompletableFuture<HttpResponse<String>> reorganization;
        try (Connection first = KeycloakEnvironment.connection()) {
            first.setAutoCommit(false);
            // Another write holds the unit with the higher ID, and the first step names that unit.
            update(first, "update fuhito_org_unit set version = version where id = ?", high);
            reorganization = waitingFor(first, () -> api.post("/reorganizations", "{\"effectiveDate\": "
                    + "\"2027-04-01\", \"steps\": [" + change.formatted(high) + ", " + change.formatted(low) + "]}"));
            // The reorganization holds the unit with the lower ID already, though its step comes later.
            assertTrue(KeycloakEnvironment.sqlError("select id from fuhito_org_unit where id = '" + low
                    + "' for update nowait").contains("could not obtain lock"));
            first.commit();
        }
        ok(reorganization.get());
    }

    @Test
    void twoMovesAtOnceInAnotherHierarchyStoreNoCycle() throws Exception {
        TestRealm realm = TestRealm.create("locks-cycle");
        Api api = realm.api;
        ok(api.post("/hierarchies", "{\"code\": \"region\", \"name\": \"地域\"}"));
        List<String> units = new ArrayList<>();
        for (String name : List.of("A", "B")) {
            units.add(ok(api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name + "\"}}, \"validFrom\": \"2026-04-01\"}"))
                    .get("id").asText());
        }
        String move = "{\"version\": 1, \"parentId\": \"%s\", \"validFrom\": \"2026-04-01\"}";

        CompletableFuture<HttpResponse<String>> first;
        CompletableFuture<HttpResponse<String>> second;
        try (Connection holder = KeycloakEnvironment.connection()) {
            holder.setAutoCommit(false);
            // A move can read the links but not write one. So each move checks for a cycle before the other writes.
            try (Statement lock = holder.createStatement()) {
                lock.execute("lock table fuhito_org_unit_link in share mode");
            }
            first = waitingFor(holder, () -> api.put("/org-units/" + units.get(0) + "/parent?hierarchy=region",
                    move.formatted(units.get(1))));
            // The second move waits for the first one, which holds the realm alone.
            second = waitingFor(waiterOf(holder), () -> api.put("/org-units/" + units.get(1)
                    + "/parent?hierarchy=region", move.formatted(units.get(0))));
            holder.commit();
        }

        List<Integer> statuses = List.of(first.get().statusCode(), second.get().statusCode());
        assertEquals(List.of(200, 409), statuses.stream().sorted().toList(),
                first.get().body() + " " + second.get().body());
        HttpResponse<String> refused = first.get().statusCode() == 409 ? first.get() : second.get();
        assertEquals("org_unit.cycle", Api.json(refused).get("error").asText());
    }

    // The table can be read but not written. So without a lock, each create checks before the other one stores.
    private static HttpResponse<String> refusedOfTwo(String lockOfTable, Callable<HttpResponse<String>> one,
            Callable<HttpResponse<String>> other) throws Exception {
        CompletableFuture<HttpResponse<String>> first;
        CompletableFuture<HttpResponse<String>> second;
        try (Connection holder = KeycloakEnvironment.connection()) {
            holder.setAutoCommit(false);
            try (Statement lock = holder.createStatement()) {
                lock.execute(lockOfTable);
            }
            first = waitingFor(holder, one);
            second = waitingFor(waiterOf(holder), other);
            holder.commit();
        }
        List<Integer> statuses = List.of(first.get().statusCode(), second.get().statusCode());
        assertEquals(List.of(201, 409), statuses.stream().sorted().toList(),
                first.get().body() + " " + second.get().body());
        return first.get().statusCode() == 409 ? first.get() : second.get();
    }

    @Test
    void twoSolidReportingLinesAtOnceStoreOne() throws Exception {
        TestRealm realm = TestRealm.withEmployer("locks-lines");
        Api api = realm.api;
        String unit = ok(api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, \"validFrom\": \"2026-04-01\"}")).get("id")
                .asText();
        JsonNode staff = ok(api.post("/staff", "{\"userId\": \"" + realm.user("nurse") + "\", \"orgUnitId\": \""
                + unit + "\", \"validFrom\": \"2026-04-01\"}"));
        String assignment = staff.get("assignment").get("id").asText();
        String line = "{\"assignmentId\": \"" + assignment + "\", \"managerUserId\": \"%s\", "
                + "\"validFrom\": \"2026-04-01\"}";
        String one = line.formatted(realm.user("head"));
        String other = line.formatted(realm.user("deputy"));

        HttpResponse<String> refused = refusedOfTwo("lock table fuhito_reporting_line in share mode",
                () -> api.post("/reporting-lines", one), () -> api.post("/reporting-lines", other));

        assertEquals("reporting_line.solid_exists", Api.json(refused).get("error").asText());
        assertEquals(1, ok(api.get("/people/" + staff.get("periodOfService").get("personId").asText()
                + "/managers?asOf=2026-04-01")).size());
    }

    @Test
    void twoEqualRolesOverAnOrgUnitAtOnceStoreOne() throws Exception {
        TestRealm realm = TestRealm.withEmployer("locks-roles");
        Api api = realm.api;
        String unit = ok(api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, \"validFrom\": \"2026-04-01\"}")).get("id")
                .asText();
        String periodOfService = ok(api.post("/staff", "{\"userId\": \"" + realm.user("nurse") + "\", \"orgUnitId\": \""
                + unit + "\", \"validFrom\": \"2026-04-01\"}")).get("periodOfService").get("id").asText();
        realm.refItem("UNIT_ROLE", "approver", "承認者");
        String role = "{\"periodOfServiceId\": \"" + periodOfService + "\", \"orgUnitId\": \"" + unit
                + "\", \"role\": \"approver\", \"validFrom\": \"2026-04-01\"}";

        HttpResponse<String> refused = refusedOfTwo("lock table fuhito_unit_role in share mode",
                () -> api.post("/unit-roles", role), () -> api.post("/unit-roles", role));

        assertEquals("unit_role.overlap", Api.json(refused).get("error").asText());
    }
}
