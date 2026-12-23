package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.representations.idm.RealmRepresentation;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The org units that a client may write for. The client {@code ward-app} may write for the ward and what is below it.
 */
class OrgUnitsOfAClientIT {

    private static final String MANAGEMENT = "realm-management";
    private static final String MASTER_CLIENT = "central-units-" + UUID.randomUUID();
    private static final ServiceClients CLIENTS = new ServiceClients();

    private static TestRealm realm;
    private static Api admin;
    private static Api wardApp;
    private static String hospital;
    private static String ward;
    private static String team;
    private static String clinic;

    @BeforeAll
    static void createClients() throws Exception {
        realm = TestRealm.newRealm("allowed-units", Map.of("fuhito.allowedOrgUnits.bad-app", "ward-1",
                "fuhito.sources.ward-app", "import", "fuhito.sources.no-setting", "import",
                "fuhito.masterAllowedOrgUnits." + MASTER_CLIENT, "*"));
        admin = realm.api;
        hospital = realm.legalEntity("病院");
        ward = createUnit("病棟", hospital);
        team = createUnit("チーム", ward);
        clinic = createUnit("外来", hospital);
        changeSetting("fuhito.allowedOrgUnits.ward-app", " " + ward + "\n" + UUID.randomUUID() + " ");
        wardApp = createClient("ward-app");
    }

    @AfterAll
    static void removeClients() {
        CLIENTS.close();
        realm.removeRealm();
    }

    private static Api createClient(String clientId) {
        return CLIENTS.createClient(realm.name, realm.name, clientId, MANAGEMENT, "fuhito-manage", "fuhito-erase",
                "fuhito-restore");
    }

    private static void changeSetting(String attribute, String value) {
        var ofRealm = KEYCLOAK.getKeycloakAdminClient().realm(realm.name);
        RealmRepresentation settings = ofRealm.toRepresentation();
        settings.getAttributes().put(attribute, value);
        ofRealm.update(settings);
    }

    private static String createUnit(String name, String parentId) throws Exception {
        return createdId(admin.postJson("/org-units", unitBody(name, parentId)));
    }

    private static String unitBody(String name, String parentId) {
        return json("{'validFrom': '2020-04-01', 'primaryLanguage': 'ja', 'names': {'ja': {'name': '%s'}}%s}",
                name, parentId == null ? "" : json(", 'parentId': '%s'", parentId));
    }

    private static String personBody(String name) {
        return json("{'primaryLanguage': 'ja', 'names': {'ja': {'name': '%s'}}}", name);
    }

    private static String createPeriodOfService(String personId) throws Exception {
        return createdId(admin.postJson("/periods-of-service",
                json("{'personId': '%s', 'employerId': '%s', 'validFrom': '2021-04-01'}", personId, hospital)));
    }

    private static String assignmentBody(String periodOfServiceId, String orgUnitId, String more) {
        return json("{'periodOfServiceId': '%s', 'orgUnitId': '%s', 'validFrom': '2021-04-01'%s}", periodOfServiceId,
                orgUnitId, more);
    }

    private static String orderBody(String orgUnitId) {
        return json("{'title': '異動', 'effectiveDate': '2026-04-01'%s}",
                orgUnitId == null ? "" : json(", 'orgUnitId': '%s'", orgUnitId));
    }

    private static String json(String template, Object... values) {
        return template.replace('\'', '"').formatted(values);
    }

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static void assertOk(HttpResponse<String> response) {
        assertTrue(response.statusCode() / 100 == 2, response.statusCode() + " " + response.body());
    }

    private static void assertDenied(String orgUnitId, HttpResponse<String> response) throws Exception {
        assertEquals(403, response.statusCode(), response.body());
        JsonNode error = Api.jsonBody(response);
        assertEquals("org_unit.not_allowed", error.get("error").asText(), response.body());
        assertEquals(orgUnitId, error.get("params").get("orgUnitId").asText());
        assertEquals("ward-app", error.get("params").get("client").asText());
        assertEquals("fuhito.allowedOrgUnits.ward-app", error.get("params").get("setting").asText());
    }

    @Test
    void aClientWritesTheOrgUnitsOfItsRange() throws Exception {
        assertOk(wardApp.putWithVersion("/org-units/" + ward, unitBody("第一病棟", null)));
        String added = createdId(wardApp.postJson("/org-units", unitBody("新チーム", team)));
        assertOk(wardApp.putWithVersion("/org-units/" + added + "/parent",
                json("{'parentId': '%s', 'validFrom': '2026-04-01'}", ward)));
        assertOk(wardApp.putWithVersion("/org-units/" + added + "/time-settings", json("{'dayStart': '05:00'}")));
        assertOk(wardApp.putWithVersion("/org-units/" + added + "/end", json("{'validTo': '2030-04-01'}")));
        assertOk(wardApp.putWithVersion("/org-units/" + added + "/end", json("{'validTo': '2031-04-01'}")));
        assertOk(wardApp.deleteWithVersion("/org-units/" + added + "/end"));

        assertDenied(clinic, wardApp.putWithVersion("/org-units/" + clinic, unitBody("第一外来", null)));
        assertDenied(hospital, wardApp.postJson("/org-units", unitBody("新部署", hospital)));
        assertDenied("*", wardApp.postJson("/org-units", unitBody("新法人", null)));
        String toClinic = json("{'parentId': '%s', 'validFrom': '2026-04-01'}", clinic);
        assertDenied(clinic, wardApp.putWithVersion("/org-units/" + added + "/parent", toClinic));
        assertDenied(hospital, wardApp.putWithVersion("/org-units/" + ward + "/parent", toClinic));
        assertDenied("*", wardApp.putWithVersion("/org-units/" + added + "/parent",
                json("{'validFrom': '2026-04-01'}")));
        assertOk(wardApp.deleteWithVersion("/org-units/" + added));
    }

    @Test
    void aClientWritesThePeopleWhoseAssignmentsAreAllInItsRange() throws Exception {
        String person = createdId(wardApp.postJson("/people", personBody("看護 花子")));
        String periodOfService = createPeriodOfService(person);
        String primary = ", 'primary': true".replace('\'', '"');
        createdId(wardApp.postJson("/assignments", assignmentBody(periodOfService, team, primary)));
        assertOk(wardApp.putWithVersion("/people/" + person, personBody("看護 良子")));
        assertDenied(clinic, wardApp.postJson("/assignments", assignmentBody(periodOfService, clinic, "")));

        String past = assignmentBody(periodOfService, clinic, json(", 'validTo': '2022-04-01'"));
        assertOk(admin.postJson("/assignments", past));
        assertOk(wardApp.putWithVersion("/people/" + person, personBody("看護 花子")));
        // The primary flag of the clinic is not for this client to take.
        String other = createdId(admin.postJson("/assignments",
                assignmentBody(periodOfService, clinic, json(", 'primary': true, 'switchPrimary': true"))));
        assertDenied(clinic, wardApp.putWithVersion("/people/" + person, personBody("看護 良子")));
        assertDenied(clinic, wardApp.deleteWithVersion("/periods-of-service/" + periodOfService + "/end"));
        assertDenied(clinic, wardApp.postJson("/assignments",
                assignmentBody(periodOfService, ward, json(", 'primary': true, 'switchPrimary': true"))));
        assertDenied(clinic, wardApp.putWithVersion("/assignments/" + other + "/end",
                json("{'validTo': '2026-04-01'}")));
        assertDenied(clinic, wardApp.postWithVersion("/assignments/" + other + "/move",
                json("{'orgUnitId': '%s', 'validFrom': '2026-04-01'}", ward)));
    }

    @Test
    void aClientWritesTheChangeOrdersOfItsRange() throws Exception {
        String order = "/change-orders/" + createdId(wardApp.postJson("/change-orders", orderBody(team)));
        assertOk(wardApp.putWithVersion(order, orderBody(ward)));
        assertDenied(clinic, wardApp.putWithVersion(order, orderBody(clinic)));
        assertDenied("*", wardApp.putWithVersion(order, orderBody(null)));
        assertDenied("*", wardApp.postJson("/change-orders", orderBody(null)));
        assertOk(wardApp.postWithVersion(order + "/announce", ""));
        assertOk(admin.putWithVersion(order, orderBody(clinic)));
        assertDenied(clinic, wardApp.putWithVersion(order, orderBody(ward)));
        assertDenied(clinic, wardApp.deleteWithVersion(order));
    }

    @Test
    void anImportReportsEveryRowOutsideTheRangeAndWritesNothing() throws Exception {
        String rows = """
                {"effectiveDate": "2026-04-01",
                 "refItems": [{"externalId": "G9", "kind": "GRADE", "code": "G9", "primaryLanguage": "ja", "names": {"ja": {"name": "9"}}}],
                 "orgUnits": [{"id": "%s", "names": {"ja": {"name": "外来"}}},
                              {"externalId": "I1", "primaryLanguage": "ja", "names": {"ja": {"name": "新"}},
                               "parentId": "%s"},
                              {"externalId": "I2", "primaryLanguage": "ja", "names": {"ja": {"name": "新新"}},
                               "parentExternalId": "I1"},
                              {"externalId": "I3", "primaryLanguage": "ja", "names": {"ja": {"name": "外"}},
                               "parentId": "%s"}]}
                """.formatted(clinic, team, clinic);
        HttpResponse<String> response = wardApp.postJson("/imports", rows);

        JsonNode errors = Api.jsonBody(response).get("errors");
        assertEquals(2, errors.size(), response.body());
        assertEquals(List.of("refItems", "orgUnits"), errors.findValuesAsText("list"));
        assertEquals(List.of("0", "3"), errors.findValuesAsText("row"));
        assertEquals(List.of("org_unit.not_allowed", "org_unit.not_allowed"), errors.findValuesAsText("error"));
        assertEquals(404, admin.sendGet("/external-ids/lookup?resourceType=ORG_UNIT&source=import&externalId=I1")
                .statusCode());
    }

    @Test
    void aBadSettingFailsEveryWriteAndAClientOfTheMasterRealmHasItsOwnSetting() throws Exception {
        HttpResponse<String> bad = createClient("bad-app").postJson("/people", personBody("看護 花子"));
        assertEquals(409, bad.statusCode(), bad.body());
        assertEquals("org_unit.setting_invalid", Api.jsonBody(bad).get("error").asText());

        Api central = CLIENTS.createClient(realm.name, "master", MASTER_CLIENT, realm.name + "-realm",
                "fuhito-manage");
        createdId(central.postJson("/change-orders", orderBody(null)));
    }

    /**
     * A write operation of the API.
     *
     * @param operation the method and the path as docs/openapi.yaml has them
     * @param path the path of the call
     * @param body the body of the call, or null for none
     */
    private record WriteCall(String operation, String path, String body) {

        HttpResponse<String> send(Api api) throws Exception {
            if (operation.endsWith("/imports/csv/{list}")) {
                return api.postBytes(path, "text/csv; charset=UTF-8", body.getBytes(StandardCharsets.UTF_8));
            }
            return switch (operation.split(" ", -1)[0]) {
                case "POST" -> api.postWithVersion(path, body);
                case "PUT" -> api.putWithVersion(path, body);
                default -> api.deleteWithVersion(path);
            };
        }
    }

    private static final class WriteCalls {

        private final List<WriteCall> calls = new ArrayList<>();

        void add(String operation, String id, String body) {
            String path = operation.substring(operation.indexOf(' ') + 1).replaceAll("\\{\\w+}", id);
            String bare = operation.split("\\?", -1)[0];
            calls.add(new WriteCall(bare, path, body == null ? null : body.replace('\'', '"')));
        }
    }

    @Test
    void aClientWithNoSettingWritesNothing() throws Exception {
        WriteCalls writes = new WriteCalls();
        addStructureWrites(writes);
        addPeopleWrites(writes);
        Api unset = createClient("no-setting");

        Set<String> operations = new HashSet<>();
        List<String> notRefused = new ArrayList<>();
        for (WriteCall call : writes.calls) {
            HttpResponse<String> response = call.send(unset);
            boolean refused = response.body().contains("org_unit.not_allowed")
                    && (response.statusCode() == 403 || call.path().startsWith("/imports"));
            if (!refused) {
                notRefused.add(call + " " + response.statusCode() + " " + response.body());
            }
            operations.add(call.operation());
        }
        assertEquals(List.of(), notRefused);
        assertEquals(writeOperations(), operations);
    }

    // Every operation of the API that is not a read.
    private static Set<String> writeOperations() throws Exception {
        Pattern pathLine = Pattern.compile("  (/\\S*):");
        Pattern methodLine = Pattern.compile("    (post|put|patch|delete):");
        Set<String> operations = new HashSet<>();
        String path = null;
        for (String line : Files.readAllLines(Path.of("docs/openapi.yaml"))) {
            Matcher ofPath = pathLine.matcher(line);
            Matcher ofMethod = methodLine.matcher(line);
            if (ofPath.matches()) {
                path = ofPath.group(1);
            } else if (ofMethod.matches()) {
                operations.add(ofMethod.group(1).toUpperCase(Locale.ROOT) + " " + path);
            }
        }
        return operations;
    }

    private static void addStructureWrites(WriteCalls writes) throws Exception {
        String names = "'primaryLanguage': 'ja', 'names': {'ja': {'name': 'X'}}";
        String unit = createUnit("対象", ward);
        writes.add("POST /org-units", "", unitBody("X", ward));
        writes.add("PUT /org-units/{id}", unit, unitBody("X", null));
        writes.add("DELETE /org-units/{id}", unit, null);
        writes.add("PUT /org-units/{id}/end", unit, "{'validTo': '2030-04-01'}");
        writes.add("DELETE /org-units/{id}/end", unit, null);
        writes.add("PUT /org-units/{id}/parent", unit, "{'validFrom': '2026-04-01', 'parentId': '" + clinic + "'}");
        writes.add("PUT /org-units/{id}/time-settings", unit, "{'dayStart': '05:00'}");
        writes.add("PUT /org-units/{id}/organization", unit, "{'organizationId': 'x'}");
        writes.add("DELETE /org-units/{id}/organization", unit, null);
        writes.add("POST /reorganizations", "", "{'effectiveDate': '2026-04-01', 'steps': [{'op': 'end', 'id': '"
                + unit + "'}]}");
        String item = realm.refItem("GRADE", "G1", "1");
        writes.add("POST /ref-items", "", "{'kind': 'GRADE', 'code': 'G2', " + names + "}");
        writes.add("PUT /ref-items/{id}", item, "{'kind': 'GRADE', 'code': 'G1', " + names + "}");
        writes.add("DELETE /ref-items/{id}", item, null);
        String kind = "{'code': 'site', " + names + "}";
        createdId(admin.postJson("/ref-kinds", json(kind)));
        writes.add("POST /ref-kinds", "", kind.replace("site", "room"));
        writes.add("PUT /ref-kinds/{code}", "site", kind);
        writes.add("DELETE /ref-kinds/{code}", "site", null);
        String hierarchy = createdId(admin.postJson("/hierarchies", json("{'code': 'project', 'name': 'P'}")));
        writes.add("POST /hierarchies", "", "{'code': 'other', 'name': 'O'}");
        writes.add("PUT /hierarchies/{id}", hierarchy, "{'code': 'project', 'name': 'X'}");
        writes.add("DELETE /hierarchies/{id}", hierarchy, null);
        String definition = "{'target': 'PERSON', 'name': 'site', 'type': 'STRING'}";
        String stored = createdId(admin.postJson("/attribute-definitions", json(definition)));
        writes.add("POST /attribute-definitions", "", definition.replace("site", "room"));
        writes.add("PUT /attribute-definitions/{id}", stored, definition);
        writes.add("DELETE /attribute-definitions/{id}", stored, null);
        String order = createdId(admin.postJson("/change-orders", orderBody(ward)));
        writes.add("POST /change-orders", "", orderBody(ward));
        writes.add("PUT /change-orders/{id}", order, orderBody(ward));
        writes.add("POST /change-orders/{id}/announce", order, "{}");
        writes.add("DELETE /change-orders/{id}", order, null);
        writes.add("POST /attribute-sync/run", "", "");
        writes.add("POST /restore", "", "{'format': 'x'}");
        writes.add("POST /imports", "", "{'effectiveDate': '2026-04-01', 'hierarchies': [{'id': '" + hierarchy
                + "', 'name': 'X'}]}");
    }

    private static void addPeopleWrites(WriteCalls writes) throws Exception {
        String user = realm.createUser("unlimited");
        String person = createdId(admin.postJson("/people", json("{'userId': '%s'}", user)));
        String service = createPeriodOfService(person);
        String assignment = createdId(admin.postJson("/assignments",
                assignmentBody(service, ward, json(", 'primary': true"))));
        String other = createdId(admin.postJson("/people", personBody("上司")));
        writes.add("POST /people", "", personBody("X"));
        writes.add("PUT /people/{id}", person, personBody("X"));
        writes.add("DELETE /people/{id}", other, null);
        writes.add("POST /people/{id}/mask", person, "{}");
        writes.add("DELETE /people/{id}/mask", person, null);
        writes.add("DELETE /people/{id}/data", person, null);
        writes.add("POST /users/{userId}/mask", user, "");
        writes.add("DELETE /users/{userId}/mask", user, null);
        writes.add("DELETE /users/{userId}/data", user, null);
        writes.add("POST /imports/csv/{list}?effectiveDate=2026-04-01", "people",
                "id,name\r\n" + other + ",X\r\n");
        writes.add("PUT /external-ids", "", "{'resourceType': 'PERSON', 'resourceId': '" + person
                + "', 'source': 'import', 'externalId': 'X'}");
        String id = "resourceType=PERSON&resourceId=" + other + "&source=import";
        assertOk(admin.putWithVersion("/external-ids", json("{'resourceType': 'PERSON', 'resourceId': '%s', "
                + "'source': 'import', 'externalId': 'X-1'}", other)));
        writes.add("DELETE /external-ids?" + id, "", null);
        writes.add("DELETE /removed-ids?source=import&externalId=X", "", null);
        addPeriodOfServiceWrites(writes, service, person);
        writes.add("POST /assignments", "", assignmentBody(service, ward, ""));
        writes.add("PUT /assignments/{id}/details", assignment, "{'validFrom': '2026-04-01', 'head': true}");
        writes.add("PUT /assignments/{id}/end", assignment, "{'validTo': '2026-04-01'}");
        writes.add("DELETE /assignments/{id}/end", assignment, null);
        writes.add("POST /assignments/{id}/move", assignment, "{'validFrom': '2026-04-01', 'orgUnitId': '" + team
                + "'}");
        writes.add("DELETE /assignments/{id}", assignment, null);
        String line = "{'assignmentId': '" + assignment + "', 'managerPersonId': '" + other + "', 'kind': '%s', "
                + "'validFrom': '2022-04-01'}";
        String storedLine = createdId(admin.postJson("/reporting-lines", json(line, "SOLID")));
        writes.add("POST /reporting-lines", "", line.formatted("DOTTED"));
        writes.add("PUT /reporting-lines/{id}/end", storedLine, "{'validTo': '2026-04-01'}");
        writes.add("DELETE /reporting-lines/{id}", storedLine, null);
        realm.refItem("UNIT_ROLE", "approver", "承認者");
        String role = "{'periodOfServiceId': '" + service + "', 'orgUnitId': '%s', 'role': 'approver', "
                + "'validFrom': '2022-04-01'}";
        String storedRole = createdId(admin.postJson("/unit-roles", json(role, ward)));
        writes.add("POST /unit-roles", "", role.formatted(team));
        writes.add("PUT /unit-roles/{id}/end", storedRole, "{'validTo': '2026-04-01'}");
        writes.add("DELETE /unit-roles/{id}", storedRole, null);
        realm.refItem("QUALIFICATION", "license", "免許");
        String qualification = "{'personId': '" + person + "', 'kind': 'license', 'validFrom': '2010-04-01'}";
        String storedQualification = createdId(admin.postJson("/qualifications", json(qualification)));
        writes.add("POST /qualifications", "", qualification);
        writes.add("PUT /qualifications/{id}", storedQualification, qualification);
        writes.add("DELETE /qualifications/{id}", storedQualification, null);
    }

    private static void addPeriodOfServiceWrites(WriteCalls writes, String service, String person) throws Exception {
        String employer = realm.legalEntity("別法人");
        realm.refItem("GRADE", "P1", "1");
        String onLeave = createPeriodOfService(createdId(admin.postJson("/people", personBody("休職 太郎"))));
        assertOk(admin.postWithVersion("/periods-of-service/" + onLeave + "/leave", json("{'validFrom': '2025-04-01'}")));
        writes.add("POST /periods-of-service", "", "{'personId': '" + person + "', 'employerId': '" + employer
                + "', 'validFrom': '2026-04-01'}");
        writes.add("PUT /periods-of-service/{id}/terms", service, "{'validFrom': '2026-04-01', 'grade': 'P1'}");
        writes.add("PUT /periods-of-service/{id}/end", service, "{'validTo': '2026-04-01'}");
        writes.add("DELETE /periods-of-service/{id}/end", service, null);
        writes.add("POST /periods-of-service/{id}/leave", service, "{'validFrom': '2026-04-01'}");
        writes.add("POST /periods-of-service/{id}/return", onLeave, "{'validFrom': '2026-04-01'}");
        writes.add("POST /periods-of-service/{id}/promotion", service, "{'validFrom': '2026-04-01', 'grade': 'P1'}");
        writes.add("POST /periods-of-service/{id}/transfer", service, "{'validFrom': '2026-04-01', 'employerId': '"
                + employer + "'}");
        writes.add("POST /periods-of-service/transfers", "", "{'validFrom': '2026-04-01', 'fromEmployerId': '"
                + hospital + "', 'toEmployerId': '" + employer + "'}");
        writes.add("DELETE /periods-of-service/{id}", service, null);
        writes.add("POST /staff", "", "{'personId': '" + person + "', 'employerId': '" + employer + "', 'orgUnitId': '"
                + ward + "', 'validFrom': '2026-04-01'}");
    }
}
