package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.UserRepresentation;
import org.keycloak.representations.userprofile.config.UPConfig;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.holdingRealm;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.holdingRow;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.inBackground;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.lockOne;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.updateOne;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waiterOf;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waitingFor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A bulk write, such as an import, and the other writes of its realm wait for each other.
 */
class BulkWriteLocksIT {

    private static final String UNIT = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"%s\"}}, "
            + "\"validFrom\": \"2026-04-01\"}";

    private static JsonNode okBody(HttpResponse<String> response) throws Exception {
        assertTrue(response.statusCode() < 300, response.statusCode() + " " + response.body());
        return Api.jsonBody(response);
    }

    private static String writtenId(HttpResponse<String> response) throws Exception {
        return okBody(response).get("id").asText();
    }

    // The call must not wait for a lock. A call that waits would fail the test only after a long time.
    private static <T> T finishSoon(Callable<T> call) throws Exception {
        return inBackground(call).get(30, TimeUnit.SECONDS);
    }

    private static String renameHierarchy(String hierarchy, String name) {
        return """
                {"effectiveDate": "2026-04-01", "hierarchies": [{"id": "%s", "name": "%s"}]}"""
                .formatted(hierarchy, name);
    }

    @Test
    void aWriteWaitsForAnImportAndThenSeesItsResult() throws Exception {
        TestRealm realm = TestRealm.newRealm("bulk-import-first");
        Api api = realm.api;
        String hierarchy = writtenId(api.postJson("/hierarchies", "{\"code\": \"project\", \"name\": \"P\"}"));
        String person = writtenId(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Ann\"}}}"));

        CompletableFuture<HttpResponse<String>> imported;
        CompletableFuture<HttpResponse<String>> write;
        try (Connection first = holdingRow("fuhito_hierarchy", hierarchy)) {
            // The import waits for the hierarchy before it gets to the person, and holds the realm meanwhile. It
            // already let go of its entities after the item.
            imported = waitingFor(first, () -> api.postJson("/imports", """
                    {"effectiveDate": "2026-04-01",
                     "refItems": [{"externalId": "m1", "kind": "JOB_TITLE", "code": "m1", "primaryLanguage": "ja", "names": {"ja": {"name": "課長"}}}],
                     "hierarchies": [{"id": "%s", "name": "Q"}],
                     "people": [{"id": "%s", "names": {"ja": {"name": "Bob"}}}]}""".formatted(hierarchy, person)));
            write = waitingFor(waiterOf(first), () -> api.putJson("/people/" + person,
                    "{\"version\": 1, \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Amy\"}}}"));
            first.commit();
        }

        okBody(imported.get());
        // The write read the person after the import, so the version that it names is old.
        HttpResponse<String> conflict = write.get();
        assertEquals(409, conflict.statusCode(), conflict.body());
        assertEquals("2", Api.jsonBody(conflict).get("params").get("version").asText());
        assertEquals("Bob", okBody(api.sendGet("/people/" + person)).get("name").asText());
    }

    @Test
    void everyBulkWriteWaitsForAWriteThatRuns() throws Exception {
        TestRealm realm = TestRealm.withEmployer("bulk-after-write");
        Api api = realm.api;
        String unit = writtenId(api.postJson("/org-units", UNIT.formatted("A")));
        realm.refItem("WORK_LOCATION", "tokyo", "東京");
        // A write that can change the work location that applies to other units holds the realm alone too.
        String placed = writtenId(api.postJson("/org-units", UNIT.formatted("B")));
        String child = writtenId(api.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": "
                + "\"C\"}}, \"parentId\": \"" + placed + "\", \"validFrom\": \"2026-04-01\"}"));
        String renamed = writtenId(api.postJson("/org-units", UNIT.formatted("D")));
        JsonNode export = RealmExportIT.exportRealm(api);
        String definition = writtenId(api.postJson("/attribute-definitions",
                "{\"target\": \"PERSON\", \"name\": \"note\", \"type\": \"STRING\"}"));
        record Bulk(String name, Callable<HttpResponse<String>> call) {
        }
        List<Bulk> bulkWrites = List.of(
                new Bulk("import", () -> api.postJson("/imports", """
                        {"effectiveDate": "2026-04-01", "hierarchies": [{"externalId": "p", "code": "p", "name": "P"}]}""")),
                new Bulk("dry run", () -> api.postJson("/imports", """
                        {"effectiveDate": "2026-04-01", "dryRun": true,
                         "hierarchies": [{"externalId": "q", "code": "q", "name": "Q"}]}""")),
                new Bulk("csv", () -> api.postBytes("/imports/csv/hierarchies?effectiveDate=2026-04-01",
                        "text/csv; charset=UTF-8", "externalId,code,name\r\nr,r,R\r\n".getBytes(StandardCharsets.UTF_8))),
                new Bulk("fill", () -> api.postJson("/attribute-definitions", "{\"target\": \"PERSON\", "
                        + "\"name\": \"shift\", \"type\": \"STRING\", \"required\": true, \"fillValue\": \"day\"}")),
                new Bulk("clear", () -> api.deleteWithVersion("/attribute-definitions/" + definition
                        + "?clearValues=true")),
                new Bulk("work location", () -> api.putWithVersion("/org-units/" + placed, "{\"primaryLanguage\": "
                        + "\"ja\", \"names\": {\"ja\": {\"name\": \"B\"}}, \"workLocation\": \"tokyo\", "
                        + "\"validFrom\": \"2026-04-01\"}")),
                new Bulk("move", () -> api.putWithVersion("/org-units/" + child + "/parent",
                        "{\"validFrom\": \"2026-04-01\"}")),
                new Bulk("reorganization", () -> api.postWithVersion("/reorganizations", """
                        {"effectiveDate": "2026-04-01", "steps": [{"op": "move", "id": "%s", "parentId": "%s"}]}"""
                        .formatted(child, placed))),
                new Bulk("restore", () -> api.postJson("/restore?replace=true", export.toString())));

        for (Bulk bulk : bulkWrites) {
            CompletableFuture<HttpResponse<String>> write;
            CompletableFuture<HttpResponse<String>> bulkWrite;
            try (Connection first = holdingRow("fuhito_org_unit", unit)) {
                // The write of the unit waits for its row, and holds its share of the realm meanwhile.
                write = waitingFor(first, () -> api.putWithVersion("/org-units/" + unit, UNIT.formatted(bulk.name())));
                // The other writes share the realm and go on. So does a change of details that keeps the places.
                assertEquals(201,
                        finishSoon(() -> api.postJson("/org-units", UNIT.formatted(bulk.name()))).statusCode(),
                        bulk.name());
                assertEquals(200, finishSoon(() -> api.putWithVersion("/org-units/" + renamed,
                        UNIT.formatted(bulk.name()))).statusCode(), bulk.name());
                bulkWrite = waitingFor(waiterOf(first), bulk.call());
                first.commit();
            }
            okBody(write.get());
            okBody(bulkWrite.get());
        }
        // The restore came last, and put back the hierarchies of the export.
        assertEquals(List.of("default"), okBody(api.sendGet("/hierarchies")).findValuesAsText("code"));
    }

    @Test
    void twoImportsRunOneAfterTheOther() throws Exception {
        TestRealm realm = TestRealm.newRealm("bulk-two-imports");
        Api api = realm.api;
        String hierarchy = writtenId(api.postJson("/hierarchies", "{\"code\": \"project\", \"name\": \"P\"}"));

        CompletableFuture<HttpResponse<String>> firstImport;
        CompletableFuture<HttpResponse<String>> secondImport;
        try (Connection first = holdingRow("fuhito_hierarchy", hierarchy)) {
            firstImport = waitingFor(first, () -> api.postJson("/imports", renameHierarchy(hierarchy, "Q")));
            // The second import changes another hierarchy, and still waits for the first import.
            secondImport = waitingFor(waiterOf(first), () -> api.postJson("/imports", """
                    {"effectiveDate": "2026-04-01", "hierarchies": [{"externalId": "m", "code": "matrix", "name": "M"}]}"""));
            first.commit();
        }

        okBody(firstImport.get());
        okBody(secondImport.get());
        assertEquals("Q", okBody(api.sendGet("/hierarchies/" + hierarchy)).get("name").asText());
    }

    @Test
    void aMaskThatEmptiesTheNameWaitsForAnImportAndHoldsTheUserMeanwhile() throws Exception {
        TestRealm realm = TestRealm.newRealm("bulk-mask");
        Api api = realm.api;
        String hierarchy = writtenId(api.postJson("/hierarchies", "{\"code\": \"project\", \"name\": \"P\"}"));
        String user = realm.createUser("leaver", "Taro", "Sato");
        String person = writtenId(api.postJson("/people", "{\"userId\": \"" + user + "\"}"));

        CompletableFuture<HttpResponse<String>> imported;
        CompletableFuture<HttpResponse<String>> mask;
        try (Connection first = holdingRow("fuhito_hierarchy", hierarchy)) {
            imported = waitingFor(first, () -> api.postJson("/imports", renameHierarchy(hierarchy, "Q")));
            mask = waitingFor(waiterOf(first), () -> api.postWithVersion("/people/" + person
                    + "/mask?clearKeycloakName=true", ""));
            // So a change of the user in Keycloak waits for the import too.
            assertTrue(KeycloakEnvironment.sqlError("select id from user_entity where id = '" + user
                    + "' for no key update nowait").contains("could not obtain lock"));
            first.commit();
        }

        okBody(imported.get());
        assertTrue(okBody(mask.get()).get("keycloakNameCleared").asBoolean());
        assertEquals(List.of("", ""), realm.nameOfUser(user));
        assertEquals("Q", okBody(api.sendGet("/hierarchies/" + hierarchy)).get("name").asText());
    }

    // The mask reads the user of the person before it locks anything. A restore keeps the versions of its export, so
    // it can link the person to another user meanwhile, with the same version or another one.
    @Test
    void aMaskFailsWhenTheLinkOfThePersonChangesWhileItWaits() throws Exception {
        for (boolean countUp : List.of(true, false)) {
            TestRealm realm = TestRealm.newRealm("bulk-mask-link");
            Api api = realm.api;
            String linked = realm.createUser("linked", "Taro", "Sato");
            String other = realm.createUser("other", "Hanako", "Suzuki");
            String person = writtenId(api.postJson("/people", "{\"userId\": \"" + linked + "\"}"));

            CompletableFuture<HttpResponse<String>> mask;
            try (Connection bulk = holdingRealm(realm.realmId(), true)) {
                mask = waitingFor(bulk, () -> api.postWithVersion("/people/" + person
                        + "/mask?clearKeycloakName=true", ""));
                updateOne(bulk, "update fuhito_person set user_id = '" + other + "'"
                        + (countUp ? ", version = version + 1" : "") + " where id = ?", person);
                bulk.commit();
            }

            HttpResponse<String> conflict = mask.get();
            assertEquals(409, conflict.statusCode(), conflict.body());
            JsonNode error = Api.jsonBody(conflict);
            assertEquals("version.conflict", error.get("error").asText());
            assertEquals(countUp ? "2" : null, error.path("params").path("version").textValue());
            assertEquals(List.of("Taro", "Sato"), realm.nameOfUser(linked));
            assertEquals(List.of("Hanako", "Suzuki"), realm.nameOfUser(other));
        }
    }

    // A user whose department is the org unit with the code naika.
    private static String userInNaika(TestRealm realm) throws Exception {
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        // Without this, the user profile of Keycloak drops attributes that it does not know.
        UPConfig profile = admin.realm(realm.name).users().userProfile().getConfiguration();
        profile.setUnmanagedAttributePolicy(UPConfig.UnmanagedAttributePolicy.ADMIN_EDIT);
        admin.realm(realm.name).users().userProfile().update(profile);
        okBody(realm.api.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"内科\"}}, "
                + "\"code\": \"naika\", \"validFrom\": \"2020-04-01\"}"));
        var user = new UserRepresentation();
        user.setUsername("alice");
        user.setEnabled(true);
        user.singleAttribute("department", "naika");
        try (Response response = admin.realm(realm.name).users().create(user)) {
            return CreatedResponseUtil.getCreatedId(response);
        }
    }

    @Test
    void thePlanOfTheSyncRunsPastAWriteThatRunsButAPieceWaitsForIt() throws Exception {
        TestRealm realm = TestRealm.withEmployer("bulk-sync-plan", Map.of("fuhito.sync.enabled", "true"));
        Api api = realm.api;
        try (Connection write = holdingRealm(realm.realmId(), false)) {
            // With no user, the run is only its plan.
            assertEquals(0, okBody(finishSoon(() -> api.postJson("/attribute-sync/run", ""))).get("users").asInt());
            write.commit();
        }
        userInNaika(realm);

        CompletableFuture<HttpResponse<String>> sync;
        try (Connection write = holdingRealm(realm.realmId(), false)) {
            sync = waitingFor(write, () -> api.postJson("/attribute-sync/run", ""));
            write.commit();
        }
        assertEquals(1, okBody(sync.get()).get("assignmentsAdded").asInt());
    }

    @Test
    void aPieceOfTheSyncKeepsTheOtherWritesOfTheRealmWaiting() throws Exception {
        TestRealm realm = TestRealm.withEmployer("bulk-sync", Map.of("fuhito.sync.enabled", "true"));
        Api api = realm.api;
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        String alice = userInNaika(realm);
        okBody(api.postJson("/attribute-sync/run", ""));
        String assignment = okBody(api.sendGet("/users/" + alice + "/assignments")).get(0).get("assignmentId").asText();
        realm.refItem("JOB_TITLE", "head", "院長");
        UserRepresentation user = admin.realm(realm.name).users().get(alice).toRepresentation();
        user.singleAttribute("title", "院長");
        admin.realm(realm.name).users().get(alice).update(user);

        CompletableFuture<HttpResponse<String>> sync;
        CompletableFuture<HttpResponse<String>> write;
        try (Connection first = KeycloakEnvironment.openConnection()) {
            first.setAutoCommit(false);
            lockOne(first, "select id from fuhito_assignment_version where id = ? for no key update", assignment);
            // The piece of alice waits for her assignment, and holds the realm meanwhile.
            sync = waitingFor(first, () -> api.postJson("/attribute-sync/run", ""));
            write = waitingFor(waiterOf(first), () -> api.postJson("/org-units", UNIT.formatted("B")));
            first.commit();
        }

        assertEquals(1, okBody(sync.get()).get("assignmentsChanged").asInt());
        okBody(write.get());
    }

    @Test
    void theOtherWritesOfTheRealmWaitForAnImportButReadsAndOtherRealmsDoNot() throws Exception {
        TestRealm realm = TestRealm.withEmployer("bulk-others");
        TestRealm other = TestRealm.newRealm("bulk-others");
        Api api = realm.api;
        String hierarchy = writtenId(api.postJson("/hierarchies", "{\"code\": \"project\", \"name\": \"P\"}"));
        String unit = writtenId(api.postJson("/org-units", UNIT.formatted("A")));
        String organization = realm.createOrganization("bulk-others");
        okBody(api.putWithVersion("/org-units/" + unit + "/organization", "{\"organizationId\": \"" + organization + "\"}"));
        String user = realm.createUser("leaver");
        String periodOfService = writtenId(api.postJson("/periods-of-service", "{\"userId\": \"" + user
                + "\", \"validFrom\": \"2020-04-01\"}"));

        CompletableFuture<HttpResponse<String>> imported;
        CompletableFuture<HttpResponse<String>> write;
        CompletableFuture<HttpResponse<String>> userRemoval;
        CompletableFuture<HttpResponse<String>> organizationRemoval;
        try (Connection first = holdingRow("fuhito_hierarchy", hierarchy)) {
            imported = waitingFor(first, () -> api.postJson("/imports", renameHierarchy(hierarchy, "Q")));
            String importer = waiterOf(first);

            assertEquals(200, finishSoon(() -> api.sendGet("/org-units/" + unit)).statusCode());
            assertEquals(201, finishSoon(() -> other.api.postJson("/org-units", UNIT.formatted("B"))).statusCode());

            write = waitingFor(importer, () -> api.postJson("/org-units", UNIT.formatted("C")));
            userRemoval = waitingFor(importer, () -> {
                realm.removeUser(user);
                return null;
            });
            organizationRemoval = waitingFor(importer, () -> {
                KEYCLOAK.getKeycloakAdminClient().realm(realm.name).organizations().get(organization).delete()
                        .close();
                return null;
            });
            first.commit();
        }

        okBody(imported.get());
        okBody(write.get());
        userRemoval.get();
        organizationRemoval.get();
        // The removals came after the import, and wrote over what it left.
        assertTrue(okBody(api.sendGet("/periods-of-service/" + periodOfService)).has("validTo"));
        assertFalse(okBody(api.sendGet("/org-units/" + unit + "?asOf=2026-04-01")).has("keycloakOrganizationId"));
    }

    @Test
    void theFirstWritesOfARealmAddItsRowOnce() throws Exception {
        TestRealm realm = TestRealm.newRealm("bulk-first-write");
        Api api = realm.api;
        String rows = "select count(*) from fuhito_realm_write where realm_id = '" + realm.realmId() + "'";
        assertEquals("1", KeycloakEnvironment.runSql(rows));

        for (boolean commit : List.of(false, true)) {
            // A realm from before the row has none.
            KeycloakEnvironment.runSql("delete from fuhito_realm_write where realm_id = '" + realm.realmId() + "'");
            CompletableFuture<HttpResponse<String>> write;
            try (Connection first = KeycloakEnvironment.openConnection()) {
                // Another first write added the row and has not ended yet.
                first.setAutoCommit(false);
                updateOne(first, "insert into fuhito_realm_write (realm_id) values (?)", realm.realmId());
                write = waitingFor(first, () -> api.postJson("/org-units", UNIT.formatted("A")));
                if (commit) {
                    first.commit();
                } else {
                    first.rollback();
                }
            }
            okBody(write.get());
            assertEquals("1", KeycloakEnvironment.runSql(rows));
        }
    }
}
