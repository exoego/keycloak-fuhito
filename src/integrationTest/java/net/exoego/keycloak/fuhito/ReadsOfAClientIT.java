package net.exoego.keycloak.fuhito;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What a client reads. The client {@code ward-app} has the ward, which is below the east hospital. The clinic is below
 * the west hospital.
 */
class ReadsOfAClientIT {

    private static final String TOMORROW = TestRealm.realmToday().plusDays(1).toString();
    private static final ServiceClients CLIENTS = new ServiceClients();

    private static TestRealm realm;
    private static Api admin;
    private static Api wardApp;
    private static String corporation;
    private static String east;
    private static String west;
    private static String ward;
    private static String team;
    private static String clinic;
    private static String moving;
    private static String approver;

    private record Worker(String person, String user, String periodOfService, String assignment) {
    }

    // Works in the ward, and has a second assignment in the clinic.
    private static Worker tanaka;
    private static String tanakaInClinic;
    // Works in the clinic only.
    private static Worker sato;
    // Worked in the ward, and works in the clinic now.
    private static Worker suzuki;
    // Leads the east hospital.
    private static Worker yamamoto;

    @BeforeAll
    static void fillRealm() throws Exception {
        realm = TestRealm.newRealm("reads-of-client", Map.of("fuhito.allowedOrgUnits.bad-app", "ward-1"));
        admin = realm.api;
        corporation = realm.legalEntity("法人");
        east = createUnit("東病院", corporation);
        west = createUnit("西病院", corporation);
        ward = createUnit("病棟", east);
        team = createUnit("チーム", ward);
        clinic = createUnit("外来", west);
        moving = createUnit("移る部署", west);
        assertOk(admin.putWithVersion("/org-units/" + moving + "/parent",
                jsonOf("{'parentId': '%s', 'validFrom': '%s'}", ward, TOMORROW)));
        approver = realm.refItem("UNIT_ROLE", "approver", "承認者");
        realm.refItem("QUALIFICATION", "nurse", "看護師");

        tanaka = createWorker("田中", ward, "");
        tanakaInClinic = createdId(admin.postJson("/assignments", assignmentBody(tanaka.periodOfService, clinic, "")));
        sato = createWorker("佐藤", clinic, "");
        suzuki = createWorker("鈴木", ward, ", 'validTo': '2024-04-01'");
        createdId(admin.postJson("/assignments", jsonOf("{'periodOfServiceId': '%s', 'orgUnitId': '%s', "
                + "'validFrom': '2024-04-01', 'primary': true}", suzuki.periodOfService, clinic)));
        yamamoto = createWorker("山本", east, ", 'head': true");
        for (Worker worker : List.of(tanaka, sato)) {
            createdId(admin.postJson("/qualifications",
                    jsonOf("{'personId': '%s', 'kind': 'nurse', 'validFrom': '2010-04-01'}", worker.person)));
        }

        changeSetting("fuhito.allowedOrgUnits.ward-app", ward);
        wardApp = createClient("ward-app");
    }

    @AfterAll
    static void removeClients() {
        CLIENTS.close();
        realm.removeRealm();
    }

    private static Api createClient(String clientId) {
        return CLIENTS.createClient(realm.name, realm.name, clientId, "realm-management", "fuhito-view-people");
    }

    private static void changeSetting(String attribute, String value) {
        var ofRealm = KEYCLOAK.getKeycloakAdminClient().realm(realm.name);
        RealmRepresentation settings = ofRealm.toRepresentation();
        settings.getAttributes().put(attribute, value);
        ofRealm.update(settings);
    }

    private static String createUnit(String name, String parentId) throws Exception {
        return createdId(admin.postJson("/org-units", jsonOf("{'validFrom': '2020-04-01', 'primaryLanguage': 'ja', "
                + "'names': {'ja': {'name': '%s'}}, 'parentId': '%s'}", name, parentId)));
    }

    private static Worker createWorker(String name, String orgUnitId, String more) throws Exception {
        String user = realm.createUser("user-" + UUID.randomUUID());
        String person = createdId(admin.postJson("/people", jsonOf(
                "{'userId': '%s', 'primaryLanguage': 'ja', 'names': {'ja': {'name': '%s'}}}", user, name)));
        String periodOfService = createPeriodOfService(person, corporation);
        String assignment = createdId(admin.postJson("/assignments",
                assignmentBody(periodOfService, orgUnitId, ", 'primary': true" + more)));
        return new Worker(person, user, periodOfService, assignment);
    }

    private static String createPeriodOfService(String person, String employer) throws Exception {
        return createdId(admin.postJson("/periods-of-service",
                jsonOf("{'personId': '%s', 'employerId': '%s', 'validFrom': '2021-04-01'}", person, employer)));
    }

    private static String assignmentBody(String periodOfServiceId, String orgUnitId, String more) {
        return jsonOf("{'periodOfServiceId': '%s', 'orgUnitId': '%s', 'validFrom': '2021-04-01'" + more + "}",
                periodOfServiceId, orgUnitId);
    }

    private static String jsonOf(String template, Object... values) {
        return template.replace('\'', '"').formatted(values);
    }

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static void assertOk(HttpResponse<String> response) {
        assertTrue(response.statusCode() / 100 == 2, response.statusCode() + " " + response.body());
    }

    private static JsonNode readJson(String path) throws Exception {
        HttpResponse<String> response = wardApp.sendGet(path);
        assertEquals(200, response.statusCode(), path + " " + response.body());
        return Api.jsonBody(response);
    }

    private static Set<String> idsOf(String path, String field) throws Exception {
        return new HashSet<>(readJson(path).findValuesAsText(field));
    }

    private static void assertNotFound(String path) throws Exception {
        HttpResponse<String> response = wardApp.sendGet(path);
        assertEquals(404, response.statusCode(), path + " " + response.body());
    }

    @Test
    void theStructureHasTheRangeAndTheOrgUnitsAboveIt() throws Exception {
        assertEquals(Set.of(corporation, east, west, ward, team, moving), idsOf("/org-units", "id"));
        assertEquals(6, wardApp.readCount("/org-units/count"));
        assertEquals(Set.of(corporation, east, west, ward, team, moving),
                idsOf("/org-units/" + corporation + "/subtree", "id"));
        assertEquals(Set.of(moving), idsOf("/org-units/" + west + "/children", "id"));
        assertEquals(1, wardApp.readCount("/org-units/" + west + "/children/count"));
        assertEquals(List.of(corporation, east, ward, team),
                readJson("/org-units/" + team + "/path").findValuesAsText("id"));
        for (String more : List.of("", "/children", "/subtree", "/path", "/history", "/members", "/role-holders")) {
            assertNotFound("/org-units/" + clinic + more);
        }
        assertOk(wardApp.sendGet("/ref-items?kind=UNIT_ROLE"));
        assertOk(wardApp.sendGet("/hierarchies"));
    }

    @Test
    void aPersonInsideAndOutsideTheRangeHasOnlyTheAssignmentsInside() throws Exception {
        assertEquals("田中", readJson("/people/" + tanaka.person).get("name").asText());
        assertEquals(Set.of(ward), idsOf("/people/" + tanaka.person + "/assignments", "orgUnitId"));
        assertEquals(Set.of(ward), idsOf("/users/" + tanaka.user + "/history", "orgUnitId"));
        assertEquals(1, readJson("/people/" + tanaka.person + "/qualifications").size());
        assertEquals(tanaka.person, readJson("/periods-of-service/" + tanaka.periodOfService).get("personId").asText());
        assertOk(wardApp.sendGet("/assignments/" + tanaka.assignment));
        assertNotFound("/assignments/" + tanakaInClinic);
        assertEquals(Set.of(tanaka.assignment), idsOf("/assignments", "assignmentId"));
        assertEquals(1, wardApp.readCount("/assignments/count"));
        assertEquals(0, readJson("/assignments?orgUnitId=" + clinic).size());
        assertEquals(Set.of(tanaka.person),
                idsOf("/org-units/" + corporation + "/members?includeDescendants=true", "personId"));
        assertEquals(1, wardApp.readCount("/org-units/" + corporation + "/members/count?includeDescendants=true"));
    }

    @Test
    void aPersonOutsideTheRangeIsNotFound() throws Exception {
        for (Worker hidden : List.of(sato, suzuki, yamamoto)) {
            assertNotFound("/assignments/" + hidden.assignment);
            assertNotFound("/periods-of-service/" + hidden.periodOfService);
            for (String more : List.of("", "/assignments", "/history", "/managers", "/reports", "/qualifications",
                    "/unit-roles")) {
                assertNotFound("/people/" + hidden.person + more);
                if (!more.isEmpty()) {
                    HttpResponse<String> response = wardApp.sendGet("/users/" + hidden.user + more);
                    assertEquals(404, response.statusCode(), response.body());
                    assertEquals("user.not_found", Api.jsonBody(response).get("error").asText());
                }
            }
            assertEquals(0, readJson("/people?userId=" + hidden.user).size());
        }
        Set<String> people = idsOf("/people?max=1000", "id");
        assertTrue(people.contains(tanaka.person));
        assertFalse(people.contains(sato.person) || people.contains(suzuki.person)
                || people.contains(yamamoto.person));
        assertEquals(people.size(), wardApp.readCount("/people/count"));
        assertEquals(0, readJson("/people?q=" + URLEncoder.encode("佐藤",
                StandardCharsets.UTF_8)).size());
        assertEquals(Set.of(tanaka.person), idsOf("/qualifications", "personId"));
        // The past list has a gap, because the person works elsewhere now.
        assertFalse(idsOf("/org-units/" + ward + "/members?asOf=2023-04-01", "personId").contains(suzuki.person));
    }

    @Test
    void aReadByUserKnowsAUserInTheRangeAndAUserWithNoPerson() throws Exception {
        assertEquals(1, readJson("/users/" + tanaka.user + "/qualifications").size());
        assertEquals(0, readJson("/users/" + realm.createUser("no-person") + "/qualifications").size());
        assertNotFound("/users/nobody/qualifications");
    }

    @Test
    void aPersonWithNoAssignmentFromTodayOnIsVisible() throws Exception {
        String added = createdId(admin.postJson("/people",
                jsonOf("{'primaryLanguage': 'ja', 'names': {'ja': {'name': '新人'}}}")));
        String periodOfService = createPeriodOfService(added, corporation);
        assertOk(wardApp.sendGet("/people/" + added));
        assertOk(wardApp.sendGet("/periods-of-service/" + periodOfService));

        Worker left = createWorker("退職", clinic, ", 'validTo': '2024-04-01'");
        assertOk(wardApp.sendGet("/people/" + left.person));
        assertEquals(0, readJson("/people/" + left.person + "/assignments?asOf=2023-04-01").size());
        assertNotFound("/periods-of-service/" + left.periodOfService);
    }

    @Test
    void aPeriodOfServiceOutsideTheRangeIsHidden() throws Exception {
        String other = realm.legalEntity("別法人");
        String second = createPeriodOfService(tanaka.person, other);
        assertOk(wardApp.sendGet("/periods-of-service/" + second));
        String assignment = createdId(admin.postJson("/assignments", assignmentBody(second, clinic, "")));
        assertNotFound("/periods-of-service/" + second);
        JsonNode history = readJson("/people/" + tanaka.person + "/history").get("periodsOfService");
        assertEquals(1, history.size(), history.toString());
        assertEquals(tanaka.periodOfService, history.get(0).get("id").asText());
        assertEquals(1, readJson("/employments?personId=" + tanaka.person).size());
        assertEquals(2, Api.jsonBody(admin.sendGet("/employments?personId=" + tanaka.person)).size());
        assertEquals(1, wardApp.readCount("/employments/count?personId=" + tanaka.person));
        assertEquals(2, admin.readCount("/employments/count?personId=" + tanaka.person));
        assertOk(admin.deleteWithVersion("/assignments/" + assignment));
        assertOk(admin.deleteWithVersion("/periods-of-service/" + second));
    }

    @Test
    void aManagerAndARoleHolderOutsideTheRangeGiveTheirIds() throws Exception {
        JsonNode managers = readJson("/people/" + tanaka.person + "/managers");
        assertEquals(List.of(yamamoto.person), managers.findValuesAsText("personId"));
        assertTrue(managers.get(0).get("derived").asBoolean());

        String role = createdId(admin.postJson("/unit-roles", jsonOf("{'periodOfServiceId': '%s', 'orgUnitId': '%s', "
                + "'role': 'approver', 'includesDescendants': true, 'validFrom': '2022-04-01'}",
                yamamoto.periodOfService, east)));
        String inClinic = createdId(admin.postJson("/unit-roles", jsonOf("{'periodOfServiceId': '%s', "
                + "'orgUnitId': '%s', 'role': 'approver', 'validFrom': '2022-04-01'}", tanaka.periodOfService,
                clinic)));
        assertEquals(Set.of(yamamoto.person), idsOf("/org-units/" + ward + "/role-holders", "personId"));
        assertEquals(1, wardApp.readCount("/org-units/" + ward + "/role-holders/count"));
        assertEquals(yamamoto.person, readJson("/unit-roles/" + role).get("personId").asText());
        assertNotFound("/unit-roles/" + inClinic);
        assertEquals(Set.of(role), idsOf("/unit-roles", "id"));
        assertEquals(1, wardApp.readCount("/unit-roles/count"));
        assertEquals(0, readJson("/people/" + tanaka.person + "/unit-roles").size());

        String line = "{'assignmentId': '%s', 'managerPersonId': '%s', 'kind': 'DOTTED', 'validFrom': '2022-04-01'}";
        String ofTanaka = createdId(admin.postJson("/reporting-lines", jsonOf(line, tanaka.assignment, sato.person)));
        String ofSato = createdId(admin.postJson("/reporting-lines", jsonOf(line, sato.assignment, tanaka.person)));
        assertEquals(Set.of(sato.person, yamamoto.person),
                idsOf("/people/" + tanaka.person + "/managers", "personId"));
        assertEquals(sato.person, readJson("/reporting-lines/" + ofTanaka).get("managerPersonId").asText());
        assertNotFound("/reporting-lines/" + ofSato);
        assertEquals(0, readJson("/people/" + tanaka.person + "/reports").size());
        assertEquals(0, wardApp.readCount("/people/" + tanaka.person + "/reports/count"));
        assertOk(admin.deleteWithVersion("/reporting-lines/" + ofTanaka));
        assertOk(admin.deleteWithVersion("/reporting-lines/" + ofSato));
    }

    @Test
    void theChangeLogIsWholeAndTheChangeOrdersAreInTheRangeOrOfTheRealm() throws Exception {
        assertTrue(idsOf("/change-log?max=1000", "resourceId").contains(sato.person));
        assertEquals(admin.readCount("/effective-changes/count?from=2020-01-01&to=2022-01-01"),
                wardApp.readCount("/effective-changes/count?from=2020-01-01&to=2022-01-01"));
        assertTrue(idsOf("/effective-changes?from=2020-01-01&to=2022-01-01&max=1000", "resourceId")
                .contains(sato.assignment));

        String order = "{'title': '異動', 'effectiveDate': '2026-04-01'%s}";
        String ofRealm = createdId(admin.postJson("/change-orders", jsonOf(order, "")));
        String ofWard = createdId(admin.postJson("/change-orders",
                jsonOf(order, jsonOf(", 'orgUnitId': '%s'", team))));
        String ofClinic = createdId(admin.postJson("/change-orders",
                jsonOf(order, jsonOf(", 'orgUnitId': '%s'", clinic))));
        assertEquals(Set.of(ofRealm, ofWard), idsOf("/change-orders", "id"));
        assertEquals(2, wardApp.readCount("/change-orders/count"));
        assertNotFound("/change-orders/" + ofClinic);
        assertNotFound("/change-orders/" + ofClinic + "/changes");
    }

    @Test
    void theCsvFilesHaveOnlyTheRangeAndTheExportNeedsTheWholeRealm() throws Exception {
        String people = wardApp.sendGet("/imports/csv/people").body();
        assertTrue(people.contains(tanaka.person), people);
        assertFalse(people.contains(sato.person), people);
        String assignments = wardApp.sendGet("/imports/csv/assignments").body();
        assertTrue(assignments.contains(tanaka.assignment), assignments);
        assertFalse(assignments.contains(tanakaInClinic), assignments);
        HttpResponse<String> export = wardApp.sendGet("/export/people");
        assertEquals(403, export.statusCode(), export.body());
        assertEquals("org_unit.not_allowed", Api.jsonBody(export).get("error").asText());
    }

    @Test
    void anExternalIdOutsideTheRangeIsUnknown() throws Exception {
        Map<String, String> hidden = Map.of("PERSON", sato.person, "PERIOD_OF_SERVICE", sato.periodOfService,
                "ASSIGNMENT", sato.assignment, "ORG_UNIT", clinic);
        Map<String, String> shown = Map.of("PERSON", tanaka.person, "PERIOD_OF_SERVICE", tanaka.periodOfService,
                "ASSIGNMENT", tanaka.assignment, "ORG_UNIT", ward);
        for (String type : hidden.keySet()) {
            for (Map.Entry<String, String> resource : Map.of("in", shown.get(type), "out", hidden.get(type))
                    .entrySet()) {
                assertOk(admin.putWithVersion("/external-ids", jsonOf("{'resourceType': '%s', 'resourceId': '%s', "
                        + "'source': 'hr', 'externalId': '%s'}", type, resource.getValue(), resource.getKey())));
            }
            String lookup = "/external-ids/lookup?resourceType=" + type + "&source=hr&externalId=";
            assertOk(wardApp.sendGet(lookup + "in"));
            assertNotFound(lookup + "out");
            assertNotFound("/external-ids?resourceType=" + type + "&resourceId=" + hidden.get(type));
        }
        String file = wardApp.sendGet("/imports/csv/external-ids").body();
        assertTrue(file.contains(tanaka.person), file);
        assertFalse(file.contains(sato.person), file);
    }

    // Every read of the API.
    private static List<String> readPaths() throws Exception {
        Pattern pathLine = Pattern.compile("  (/\\S*):");
        List<String> paths = new ArrayList<>();
        String path = null;
        for (String line : Files.readAllLines(Path.of("docs/openapi.yaml"))) {
            Matcher matcher = pathLine.matcher(line);
            if (matcher.matches()) {
                path = matcher.group(1);
            } else if (line.equals("    get:")) {
                paths.add(path);
            }
        }
        assertTrue(paths.size() > 60, paths.toString());
        return paths;
    }

    @Test
    void aClientWithNoRangeReadsNothing() throws Exception {
        Api unset = createClient("no-setting");
        Api bad = createClient("bad-app");
        List<String> wrong = new ArrayList<>();
        for (String path : readPaths()) {
            String called = path.replace("{list}", "people").replaceAll("\\{\\w+}", tanaka.person)
                    + (path.endsWith("/external-ids") ? "?resourceType=PERSON&resourceId=" + tanaka.person : "")
                    + (path.endsWith("/lookup") ? "?resourceType=PERSON&source=hr&externalId=1" : "");
            HttpResponse<String> response = unset.sendGet(called);
            if (response.statusCode() != 403 || !response.body().contains("org_unit.not_allowed")) {
                wrong.add(path + " " + response.statusCode() + " " + response.body());
            }
            response = bad.sendGet(called);
            if (response.statusCode() != 409 || !response.body().contains("org_unit.setting_invalid")) {
                wrong.add(path + " " + response.statusCode() + " " + response.body());
            }
        }
        assertEquals(List.of(), wrong);
    }

    @Test
    void aClientWhoseOrgUnitsDoNotExistReadsNothing() throws Exception {
        changeSetting("fuhito.allowedOrgUnits.unknown-app", UUID.randomUUID().toString());
        HttpResponse<String> response = createClient("unknown-app").sendGet("/people");
        assertEquals(403, response.statusCode(), response.body());
        assertEquals("org_unit.not_allowed", Api.jsonBody(response).get("error").asText());
    }

    // The IDs of the clinic and of its people are in no read but the ones that give every ID.
    @Test
    void noOtherReadGivesAnIdOutsideTheRange() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (String path : readPaths()) {
            if (path.startsWith("/change-log") || path.startsWith("/effective-changes") || path.startsWith("/export")
                    || path.startsWith("/external-ids") || path.equals("/attribute-sync/last-run")) {
                continue;
            }
            Map<String, String> ids = Map.of("/people", tanaka.person, "/users", tanaka.user, "/org-units",
                    corporation, "/periods-of-service", tanaka.periodOfService, "/assignments", tanaka.assignment,
                    "/ref-items", approver);
            for (String list : path.contains("{list}") ? List.of("people", "org-units", "periods-of-service",
                    "assignments", "reporting-lines", "unit-roles", "qualifications", "external-ids", "change-orders")
                    : List.of("")) {
                String first = "/" + path.split("/", -1)[1];
                if (path.contains("{") && list.isEmpty() && !ids.containsKey(first)) {
                    continue;
                }
                String called = path.replace("{list}", list).replaceAll("\\{\\w+}", ids.getOrDefault(first, ""))
                        + (path.matches("/ref-items(/count)?") ? "?kind=UNIT_ROLE" : "");
                HttpResponse<String> response = wardApp.sendGet(called);
                if (response.statusCode() != 200) {
                    wrong.add(called + " " + response.statusCode() + " " + response.body());
                }
                for (String hidden : List.of(clinic, sato.person, sato.user, sato.periodOfService, sato.assignment,
                        suzuki.person, suzuki.assignment, tanakaInClinic)) {
                    if (response.body().contains(hidden)) {
                        wrong.add(called + " gives " + hidden + " in " + response.body());
                    }
                }
            }
        }
        assertEquals(List.of(), wrong);
    }
}
