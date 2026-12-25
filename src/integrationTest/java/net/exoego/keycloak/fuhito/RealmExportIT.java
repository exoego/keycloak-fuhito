package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreIds.uuidOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealmExportIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> LISTS = List.of("ref-kinds", "ref-items", "attribute-definitions",
            "hierarchies", "org-units", "people", "periods-of-service", "assignments", "reporting-lines", "unit-roles",
            "qualifications", "external-ids", "change-orders", "erasures");
    private static final List<String> USERS = List.of("nurse", "doctor", "former");

    private static String writtenId(HttpResponse<String> response) throws Exception {
        assertTrue(response.statusCode() == 200 || response.statusCode() == 201, response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static void assertOk(HttpResponse<String> response) {
        assertTrue(response.statusCode() < 300, response.statusCode() + " " + response.body());
    }

    // Small pages, so that the export follows its links.
    static ObjectNode exportRealm(Api api) throws Exception {
        ObjectNode document = JSON.createObjectNode().put("format", "fuhito.export.v1");
        for (String list : LISTS) {
            ArrayNode rows = document.putArray(camelCase(list));
            String next = "/export/" + list + "?max=2";
            while (next != null) {
                HttpResponse<String> response = api.sendGet(next);
                assertEquals(200, response.statusCode(), response.body());
                Api.jsonBody(response).forEach(rows::add);
                next = response.headers().firstValue("Link")
                        .map(link -> link.substring(link.indexOf("/fuhito") + "/fuhito".length(), link.indexOf('>')))
                        .orElse(null);
            }
        }
        return document;
    }

    private static String line;

    private static JsonNode defaultHierarchy(Api api) throws Exception {
        JsonNode hierarchies = Api.jsonBody(api.sendGet("/hierarchies"));
        return hierarchies.get(hierarchies.findValuesAsText("code").indexOf("default"));
    }

    private static String camelCase(String list) {
        StringBuilder name = new StringBuilder();
        boolean upper = false;
        for (int i = 0; i < list.length(); i++) {
            char c = list.charAt(i);
            if (c == '-') {
                upper = true;
            } else {
                name.append(upper ? Character.toUpperCase(c) : c);
                upper = false;
            }
        }
        return name.toString();
    }

    @Test
    void anExportLoadsIntoAnEmptyRealmAndGivesTheSameExportAgain() throws Exception {
        TestRealm source = TestRealm.withEmployer("export");
        Api api = source.api;
        Map<String, String> ids = new HashMap<>();
        USERS.forEach(username -> ids.put(username, source.createUser(username)));
        assertOk(api.postJson("/ref-kinds", "{\"code\": \"site\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"拠点\"}, \"en\": {\"name\": \"Site\"}}}"));
        assertOk(api.postJson("/ref-items", "{\"kind\": \"site\", \"code\": \"tokyo\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"東京\"}}}"));
        source.refItem("JOB_TITLE", "chief", "主任");
        source.refItem("LEAVE_REASON", "parental", "育児休業");
        source.refItem("UNIT_ROLE", "approver", "承認者");
        source.refItem("QUALIFICATION", "license", "免許");
        source.refItem("WORK_LOCATION", "tokyo", "東京");
        source.refItem("COST_CENTER", "cc-ward", "病棟");
        assertOk(api.postJson("/attribute-definitions",
                "{\"target\": \"PERSON\", \"name\": \"site\", \"type\": \"REF_ITEM\", "
                + "\"refKind\": \"site\", \"multiple\": true}"));
        assertOk(api.postJson("/hierarchies", "{\"code\": \"project\", \"name\": \"プロジェクト\"}"));
        // The default hierarchy goes with its ID and its name.
        line = defaultHierarchy(api).get("id").asText();
        assertOk(api.putWithVersion("/hierarchies/" + line, "{\"name\": \"組織図\"}"));
        String hospital = writtenId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病院\"}}, \"workLocation\": \"tokyo\", "
                + "\"validFrom\": \"2020-04-01\", \"externalId\": \"H-1\", \"source\": \"hr\"}"));
        assertOk(api.putWithVersion("/org-units/" + hospital + "/organization", "{\"organizationId\": \""
                + source.createOrganization("x-hospital") + "\"}"));
        String ward = writtenId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"parentId\": \"" + hospital
                + "\", \"validFrom\": \"2020-04-01\"}"));
        assertOk(api.putWithVersion("/org-units/" + ward, "{\"code\": \"W1\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"第1病棟\"}}, \"validFrom\": \"2024-04-01\"}"));
        assertOk(api.putWithVersion("/org-units/" + ward + "/parent?hierarchy=project", "{\"parentId\": \"" + hospital
                + "\", \"validFrom\": \"2021-04-01\"}"));
        String old = writtenId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"旧病棟\"}}, \"validFrom\": \"2020-04-01\"}"));
        assertOk(api.postWithVersion("/reorganizations", "{\"effectiveDate\": \"2023-04-01\", \"steps\": [{\"op\": \"succeed\", "
                + "\"id\": \"" + old + "\", \"successorIds\": [\"" + ward + "\"]}]}"));
        JsonNode nurse = Api.jsonBody(api.postJson("/staff",
                "{\"userId\": \"" + ids.get("nurse") + "\", \"orgUnitId\": \""
                + ward + "\", \"validFrom\": \"2020-04-01\", \"jobTitle\": \"chief\", \"costCenter\": \"cc-ward\", "
                + "\"contractEndDate\": \"2030-03-31\"}"));
        String nursePeriodOfService = nurse.get("periodOfService").get("id").asText();
        assertOk(api.postWithVersion("/periods-of-service/" + nursePeriodOfService + "/leave",
                "{\"validFrom\": \"2022-04-01\", " + "\"validTo\": \"2023-04-01\", \"reason\": \"parental\"}"));
        JsonNode doctor = Api.jsonBody(api.postJson("/staff", "{\"userId\": \"" + ids.get("doctor")
                + "\", \"orgUnitId\": \"" + hospital + "\", \"validFrom\": \"2020-04-01\"}"));
        assertOk(api.postJson("/reporting-lines", "{\"assignmentId\": \"" + nurse.get("assignment").get("id").asText()
                + "\", \"managerUserId\": \"" + ids.get("doctor") + "\", \"validFrom\": \"2021-04-01\"}"));
        assertOk(api.postJson("/unit-roles",
                "{\"periodOfServiceId\": \"" + doctor.get("periodOfService").get("id").asText()
                + "\", \"orgUnitId\": \"" + ward + "\", \"role\": \"approver\", \"validFrom\": \"2020-04-01\"}"));
        assertOk(api.postJson("/qualifications", "{\"userId\": \"" + ids.get("nurse") + "\", \"kind\": \"license\", "
                + "\"number\": \"1\", \"validFrom\": \"2010-04-01\"}"));
        assertOk(api.putWithVersion("/external-ids", "{\"resourceType\": \"ORG_UNIT\", \"resourceId\": \"" + ward
                + "\", \"source\": \"payroll\", \"externalId\": \"P-1\"}"));
        assertOk(api.postJson("/change-orders",
                "{\"title\": \"異動\", \"effectiveDate\": \"2024-04-01\", \"approverUserId\": \""
                + ids.get("doctor") + "\", \"orgUnitId\": \"" + ward + "\"}"));
        assertOk(api.postJson("/periods-of-service", "{\"userId\": \"" + ids.get("former")
                + "\", \"validFrom\": \"2010-04-01\", \"validTo\": \"2015-04-01\"}"));
        assertOk(api.postJson("/users/" + ids.get("former") + "/mask", ""));
        assertOk(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\", \"phoneticName\": \"やまだ はなこ\"}, \"en\": {\"name\": \"Hanako Yamada\"}}, \"attributes\": {\"site\": [\"tokyo\"]}}"));

        ObjectNode first = exportRealm(api);
        assertTrue(first.get("attributeDefinitions").get(0).get("multiple").asBoolean(), first.toString());
        // The leave keeps the end of the contract, so all three terms of the nurse have it.
        assertEquals(3, first.get("periodsOfService").findValuesAsText("contractEndDate").stream()
                .filter("2030-03-31"::equals).count(), first.toString());
        assertEquals(2, first.get("orgUnits").get(0).get("versions").size() + first.get("orgUnits").get(1)
                .get("versions").size() + first.get("orgUnits").get(2).get("versions").size()
                + first.get("orgUnits").get(3).get("versions").size() - 3);

        // A new realm with the same users, after the first one is gone.
        TestRealm target = TestRealm.newRealm("export-target");
        USERS.forEach(username -> target.createUser(username));
        // The organization of the new realm has the same alias and another ID.
        String organization = target.createOrganization("x-hospital");
        source.removeRealm();
        // A run of a job before the restore leaves its record, and the realm still counts as empty.
        assertEquals(409, target.api.postJson("/attribute-sync/run", "").statusCode());
        HttpResponse<String> restored = target.api.postJson("/restore", JSON.writeValueAsString(first));

        assertEquals(200, restored.statusCode(), restored.body());
        assertEquals(4, Api.jsonBody(restored).get("org-units").asInt());
        assertEquals(first, exportRealm(target.api));
        assertEquals(organization, Api.jsonBody(target.api.sendGet("/org-units/" + hospital + "?asOf=2024-04-01"))
                .get("keycloakOrganizationId").asText());
        JsonNode nursePeriod = Api.jsonBody(target.api.sendGet("/assignments/"
                + nurse.get("assignment").get("id").asText()))
                .get("periods").get(0);
        assertEquals("tokyo", nursePeriod.get("effectiveWorkLocation").asText());
        assertEquals("cc-ward", nursePeriod.get("costCenter").asText());
        assertEquals(line, defaultHierarchy(target.api).get("id").asText());
        assertEquals("組織図", defaultHierarchy(target.api).get("name").asText());
        assertEquals("restore.realm_not_empty",
                Api.jsonBody(target.api.postJson("/restore", JSON.writeValueAsString(first)))
                .get("error").asText());
        assertEquals(404, target.api.sendGet("/export/nothing").statusCode());
    }

    @Test
    void aRestoreKeepsEveryPeriodOfTheNamesOfAReferenceItem() throws Exception {
        TestRealm source = TestRealm.newRealm("export-names");
        Api api = source.api;
        String chief = source.refItem("JOB_TITLE", "chief", "主任");
        assertOk(api.putWithVersion("/ref-items/" + chief, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"主任看護師\"}}, \"validFrom\": \"2024-04-01\"}"));
        String head = writtenId(api.postJson("/ref-items", "{\"kind\": \"JOB_TITLE\", \"code\": \"head\", \"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"師長\"}, \"en\": {\"name\": \"Head nurse\"}}, "
                + "\"validFrom\": \"2021-04-01\"}"));
        ObjectNode first = exportRealm(api);
        TestRealm target = TestRealm.newRealm("export-names-target");
        source.removeRealm();

        assertOk(target.api.postJson("/restore", JSON.writeValueAsString(first)));

        assertEquals(first, exportRealm(target.api));
        assertEquals("主任",
                Api.jsonBody(target.api.sendGet("/ref-items/" + chief + "?asOf=2024-03-31")).get("name").asText());
        assertEquals("主任看護師", Api.jsonBody(target.api.sendGet("/ref-items/" + chief + "?asOf=2024-04-01")).get("name")
                .asText());
        assertEquals(2, Api.jsonBody(target.api.sendGet("/ref-items/" + chief + "/history")).get("versions").size());
        assertEquals("2021-04-01",
                Api.jsonBody(target.api.sendGet("/ref-items/" + head + "/history")).get("versions").get(0)
                .get("validFrom").asText());
        assertEquals("Head nurse",
                Api.jsonBody(target.api.withAcceptLanguage("en").sendGet("/ref-items/" + head)).get("name")
                .asText());

        // Every item has names on every date, so a restore needs the periods of its names.
        ObjectNode nameless = first.deepCopy();
        nameless.get("refItems").forEach(row -> ((ObjectNode) row).remove("versions"));
        JsonNode error = Api.jsonBody(target.api.postJson("/restore?replace=true", JSON.writeValueAsString(nameless)));
        assertEquals("restore.bad_value", error.get("error").asText(), error.toString());
        assertEquals(JSON.valueToTree(Map.of("list", "ref-items", "id", first.get("refItems").get(0).get("id").asText(),
                "field", "versions")), error.get("params"));
        assertEquals("主任",
                Api.jsonBody(target.api.sendGet("/ref-items/" + chief + "?asOf=2024-03-31")).get("name").asText());
    }

    @Test
    void aRestoreKeepsEveryPeriodOfTheNamesOfAPerson() throws Exception {
        TestRealm source = TestRealm.newRealm("export-person-names");
        Api api = source.api;
        String hanako = writtenId(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"山田 花子\", \"phoneticName\": \"やまだ はなこ\"}, "
                + "\"en\": {\"name\": \"Hanako Yamada\"}}}"));
        assertOk(api.putWithVersion("/people/" + hanako, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"佐藤 花子\"}}, \"validFrom\": \"2024-04-01\"}"));
        String taro = writtenId(api.postJson("/people", "{\"primaryLanguage\": \"en\", \"names\": {\"en\": "
                + "{\"name\": \"Taro Suzuki\"}}, \"validFrom\": \"2021-04-01\"}"));
        String linked = writtenId(api.postJson("/people", "{\"userId\": \"" + source.createUser("nameless") + "\"}"));
        ObjectNode first = exportRealm(api);
        Map<String, JsonNode> people = new HashMap<>();
        first.get("people").forEach(row -> people.put(row.get("id").asText(), row));
        JsonNode versions = people.get(hanako).get("versions");
        assertEquals(List.of("山田 花子", "佐藤 花子"), List.of(versions.get(0).get("names").get("ja").get("name").asText(),
                versions.get(1).get("names").get("ja").get("name").asText()));
        assertEquals("Hanako Yamada", versions.get(0).get("names").get("en").get("name").asText());
        assertEquals("2024-04-01", versions.get(0).get("validTo").asText());
        assertEquals("2024-04-01", versions.get(1).get("validFrom").asText());
        assertEquals(0, people.get(linked).get("versions").size());
        assertFalse(people.get(hanako).has("names"));
        TestRealm target = TestRealm.newRealm("export-person-names-target");
        target.createUser("nameless");
        source.removeRealm();

        assertOk(target.api.postJson("/restore", JSON.writeValueAsString(first)));

        assertEquals(first, exportRealm(target.api));
        JsonNode before = Api.jsonBody(target.api.sendGet("/people/" + hanako + "?asOf=2024-03-31"));
        assertEquals("山田 花子", before.get("name").asText());
        assertEquals("やまだ はなこ", before.get("phoneticName").asText());
        assertEquals("2024-04-01", before.get("validTo").asText());
        assertEquals("佐藤 花子", Api.jsonBody(target.api.sendGet("/people/" + hanako)).get("name").asText());
        assertEquals("2021-04-01", Api.jsonBody(target.api.sendGet("/people/" + taro)).get("validFrom").asText());
        assertEquals(0, Api.jsonBody(target.api.sendGet("/people/" + linked)).get("names").size());

        // The names of a person have no gap, and the last ones have no end.
        ObjectNode gap = first.deepCopy();
        gap.get("people").forEach(row -> {
            if (row.get("id").asText().equals(hanako)) {
                ((ObjectNode) row.get("versions").get(1)).put("validFrom", "2025-04-01");
            }
        });
        JsonNode error = Api.jsonBody(target.api.postJson("/restore?replace=true", JSON.writeValueAsString(gap)));
        assertEquals("restore.bad_value", error.get("error").asText(), error.toString());
        assertEquals(JSON.valueToTree(Map.of("list", "person-names", "id", versions.get(1).get("id").asText(),
                "field", "validFrom")), error.get("params"));
        assertEquals("山田 花子",
                Api.jsonBody(target.api.sendGet("/people/" + hanako + "?asOf=2024-03-31")).get("name").asText());
    }

    @Test
    void aRestoreKeepsTheMarkOfRollupUnitsAndKeepsTheirUnitsOutOfTheDefaultHierarchy() throws Exception {
        TestRealm source = TestRealm.newRealm("export-rollup");
        Api api = source.api;
        String region = writtenId(api.postJson("/ref-items", "{\"kind\": \"UNIT_TYPE\", \"code\": \"region\", "
                + "\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"地域\"}}, "
                + "\"unitCategory\": \"ROLLUP_UNIT\"}"));
        assertOk(api.postJson("/hierarchies", "{\"code\": \"region\", \"name\": \"地域\"}"));
        String company = writtenId(api.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": "
                + "\"本社\"}}, \"validFrom\": \"2020-04-01\"}"));
        String kanto = writtenId(api.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": "
                + "\"関東\"}}, \"unitType\": \"region\", \"validFrom\": \"2020-04-01\"}"));
        assertOk(api.putWithVersion("/org-units/" + company + "/parent?hierarchy=region", "{\"parentId\": \"" + kanto
                + "\", \"validFrom\": \"2020-04-01\"}"));
        ObjectNode first = exportRealm(api);
        for (JsonNode item : first.get("refItems")) {
            assertEquals(item.get("id").asText().equals(region),
                    item.path("unitCategory").asText().equals("ROLLUP_UNIT"), item.toString());
        }
        TestRealm target = TestRealm.newRealm("export-rollup-target");
        source.removeRealm();

        assertOk(target.api.postJson("/restore", JSON.writeValueAsString(first)));

        assertEquals(first, exportRealm(target.api));
        assertEquals("ROLLUP_UNIT",
                Api.jsonBody(target.api.sendGet("/ref-items/" + region)).get("unitCategory").asText());
        assertEquals("ROLLUP_UNIT", Api.jsonBody(target.api.sendGet("/org-units/" + kanto + "?asOf=2024-04-01"))
                .get("unitCategory").asText());
        assertEquals(List.of("本社"),
                Api.namesOf(Api.jsonBody(target.api.sendGet("/org-units?roots=true&asOf=2024-04-01"))));
        assertEquals(List.of("関東", "本社"), Api.namesOf(Api.jsonBody(target.api.sendGet("/org-units/" + kanto
                + "/subtree?hierarchy=region&asOf=2024-04-01"))));
    }

    // A unit names only the system that made it. Every ID is in the list of IDs.
    private static void assertIdsAreApart(JsonNode export, String unit) {
        JsonNode exported = null;
        for (JsonNode row : export.get("orgUnits")) {
            exported = row.get("id").asText().equals(unit) ? row : exported;
        }
        assertEquals("hr", exported.get("source").asText());
        assertFalse(exported.has("externalId"));
        assertEquals(List.of("H-1", "P-1"), export.get("externalIds").findValuesAsText("externalId").stream()
                .sorted().toList());
    }

    @Test
    void aRestoreWithReplaceBringsBackTheDataOfTheExport() throws Exception {
        TestRealm realm = TestRealm.withEmployer("export-replace", Map.of());
        Api api = realm.api;
        String nurse = realm.createUser("nurse");
        String hospital = writtenId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病院\"}}, \"validFrom\": \"2020-04-01\", "
                + "\"externalId\": \"H-1\", \"source\": \"hr\"}"));
        assertOk(api.putWithVersion("/external-ids", "{\"resourceType\": \"ORG_UNIT\", \"resourceId\": \"" + hospital
                + "\", \"source\": \"payroll\", \"externalId\": \"P-1\"}"));
        String organization = realm.createOrganization("x-hospital");
        assertOk(api.putWithVersion("/org-units/" + hospital + "/organization", "{\"organizationId\": \"" + organization + "\"}"));
        assertOk(api.postJson("/staff", "{\"userId\": \"" + nurse + "\", \"orgUnitId\": \"" + hospital
                + "\", \"validFrom\": \"2020-04-01\"}"));
        realm.refItem("QUALIFICATION", "license", "免許");
        String license = writtenId(api.postJson("/qualifications",
                "{\"userId\": \"" + nurse + "\", \"kind\": \"license\", "
                + "\"number\": \"1\", \"validFrom\": \"2010-04-01\"}"));
        ObjectNode before = exportRealm(api);
        assertIdsAreApart(before, hospital);

        // Changes by mistake after the export.
        assertOk(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"新病棟\"}}, \"validFrom\": \"2020-04-01\"}"));
        assertOk(api.putWithVersion("/org-units/" + hospital, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"誤った名前\"}}, \"validFrom\": \"2025-04-01\"}"));
        assertOk(api.deleteWithVersion("/qualifications/" + license));
        assertOk(api.deleteWithVersion("/org-units/" + hospital + "/organization"));
        assertOk(api.deleteWithVersion("/external-ids?resourceType=ORG_UNIT&resourceId=" + hospital + "&source=hr"));

        assertEquals("restore.realm_not_empty", errorOf(api.postJson("/restore", JSON.writeValueAsString(before))));
        HttpResponse<String> restored = api.postJson("/restore?replace=true", JSON.writeValueAsString(before));

        assertEquals(200, restored.statusCode(), restored.body());
        assertEquals(before, exportRealm(api));
        assertEquals(organization, Api.jsonBody(api.sendGet("/org-units/" + hospital + "?asOf=2024-04-01"))
                .get("keycloakOrganizationId").asText());
        // The change log keeps what happened, the mistakes too.
        assertTrue(Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_QUALIFICATION&resourceId=" + license))
                .findValuesAsText("operation").contains("DELETE"));
    }

    @Test
    void aRestoreDoesNotBringBackErasedDataAndKeepsTheMasksOfTheExport() throws Exception {
        TestRealm realm = TestRealm.withEmployer("export-erased");
        String hospital = writtenId(realm.api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病院\"}}, \"validFrom\": \"2020-04-01\"}"));
        List<String> users = List.of("erased", "masked");
        Map<String, String> people = new HashMap<>();
        for (String username : users) {
            people.put(username, writtenId(realm.api.postJson("/people", "{\"userId\": \"" + realm.createUser(username)
                    + "\", \"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"" + username + "\"}}}")));
        }
        // A mask needs a person with no open period of service.
        String assignment = Api.jsonBody(realm.api.postJson("/staff", "{\"personId\": \"" + people.get("erased")
                + "\", \"orgUnitId\": \"" + hospital + "\", \"validFrom\": \"2020-04-01\"}")).get("assignment").get("id").asText();
        ObjectNode before = exportRealm(realm.api);

        assertEquals(204, realm.api.deleteWithVersion("/people/" + people.get("erased") + "/data").statusCode());
        assertOk(realm.api.postWithVersion("/people/" + people.get("masked") + "/mask", ""));
        assertOk(realm.api.postJson("/restore?replace=true", JSON.writeValueAsString(before)));

        assertEquals(404, realm.api.sendGet("/people/" + people.get("erased")).statusCode());
        assertEquals(0, KeycloakEnvironment.versionRows(assignment));
        // The mask came after the export, so the person is back as the export has it.
        JsonNode masked = Api.jsonBody(realm.api.sendGet("/people/" + people.get("masked")));
        assertEquals("masked", masked.get("name").asText(), masked.toString());

        // An export after the erase has its record. A restore erases the person of the record in a new realm too.
        ObjectNode after = exportRealm(realm.api);
        assertEquals(people.get("erased"), after.get("erasures").get(0).get("personId").asText());
        before.set("erasures", after.get("erasures"));
        TestRealm target = TestRealm.newRealm("export-erased-target");
        users.forEach(target::createUser);
        realm.removeRealm();
        assertOk(target.api.postJson("/restore", JSON.writeValueAsString(before)));
        assertEquals(404, target.api.sendGet("/people/" + people.get("erased")).statusCode());
        assertEquals(0, KeycloakEnvironment.versionRows(assignment));
        assertEquals(after.get("erasures"), exportRealm(target.api).get("erasures"));
    }

    @Test
    void aRestoreChecksTheExportBeforeItWrites() throws Exception {
        TestRealm source = TestRealm.withEmployer("export-copy");
        String person = Api.jsonBody(source.api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Ann\"}}}")).get("id").asText();
        ObjectNode copy = exportRealm(source.api);
        TestRealm target = TestRealm.newRealm("export-copy-target");

        // The first realm is still there, so its IDs are taken in this database.
        assertEquals("restore.id_taken", errorOf(target.api.postJson("/restore", JSON.writeValueAsString(copy))));

        // A row may name only rows of the same export, not those of another realm.
        ObjectNode foreign = JSON.createObjectNode().put("format", "fuhito.export.v1");
        foreign.putArray("qualifications").addObject().put("id", uuidOf("q-1")).put("personId", person)
                .put("kindId", uuidOf("k-1")).put("validFrom", "2020-04-01").putObject("attributes");
        HttpResponse<String> named = target.api.postJson("/restore", JSON.writeValueAsString(foreign));
        assertEquals(400, named.statusCode(), named.body());
        assertEquals("restore.reference_unknown", Api.jsonBody(named).get("error").asText());
        assertEquals("personId", Api.jsonBody(named).get("params").get("field").asText());

        ObjectNode located = JSON.createObjectNode().put("format", "fuhito.export.v1");
        ObjectNode placed = located.putArray("orgUnits").addObject().put("id", uuidOf("u-0"));
        withNames(placed.putArray("versions").addObject().put("id", uuidOf("v-0")).put("validFrom", "2020-04-01"))
                .put("workLocationId", uuidOf("l-1")).putObject("attributes");
        placed.putArray("parents");
        placed.putArray("successors");
        HttpResponse<String> location = target.api.postJson("/restore", JSON.writeValueAsString(located));
        assertEquals("restore.reference_unknown", errorOf(location));
        assertEquals("workLocationId", Api.jsonBody(location).get("params").get("field").asText());

        // The list of IDs keeps the rules of the table. One ID names one unit, and a unit has one ID of a system.
        for (String[] twice : new String[][] {{"u-3", "W-1", "u-4", "W-1", "externalId"},
                {"u-3", "W-1", "u-3", "W-2", "source"}}) {
            ObjectNode ids = JSON.createObjectNode().put("format", "fuhito.export.v1");
            ArrayNode units = ids.putArray("orgUnits");
            for (String unitId : List.of("u-3", "u-4")) {
                ObjectNode row = units.addObject().put("id", uuidOf(unitId)).put("source", "hr");
                withNames(row.putArray("versions").addObject().put("id", uuidOf("v-" + unitId))
                        .put("validFrom", "2020-04-01")).putObject("attributes");
                row.putArray("parents");
                row.putArray("successors");
            }
            ArrayNode rows = ids.putArray("externalIds");
            rows.addObject().put("id", uuidOf("x-1")).put("resourceType", "ORG_UNIT")
                    .put("resourceId", uuidOf(twice[0]))
                    .put("source", "hr").put("externalId", twice[1]);
            rows.addObject().put("id", uuidOf("x-2")).put("resourceType", "ORG_UNIT")
                    .put("resourceId", uuidOf(twice[2]))
                    .put("source", "hr").put("externalId", twice[3]);
            HttpResponse<String> response = target.api.postJson("/restore", JSON.writeValueAsString(ids));
            assertEquals("restore.duplicate", errorOf(response));
            assertEquals(twice[4], Api.jsonBody(response).get("params").get("field").asText());
        }

        // A date that cannot be read, and a unit with no list of versions.
        ObjectNode badDate = JSON.createObjectNode().put("format", "fuhito.export.v1");
        ObjectNode unit = badDate.putArray("orgUnits").addObject().put("id", uuidOf("u-1"));
        withNames(unit.putArray("versions").addObject().put("id", uuidOf("v-1")).put("validFrom", "someday"))
                .putObject("attributes");
        unit.putArray("parents");
        unit.putArray("successors");
        HttpResponse<String> unread = target.api.postJson("/restore", JSON.writeValueAsString(badDate));
        assertEquals("invalid.date", errorOf(unread));
        assertEquals("orgUnits[0].versions[0].validFrom", Api.jsonBody(unread).get("params").get("field").asText());
        ObjectNode noVersions = JSON.createObjectNode().put("format", "fuhito.export.v1");
        ObjectNode bare = noVersions.putArray("orgUnits").addObject().put("id", uuidOf("u-2"));
        bare.putArray("parents");
        bare.putArray("successors");
        assertEquals("restore.bad_value",
                errorOf(target.api.postJson("/restore", JSON.writeValueAsString(noVersions))));
        // Nothing was written.
        assertEquals(0, Api.jsonBody(target.api.sendGet("/export/org-units")).size());
    }

    // Gives a row of a document of a restore its names.
    static ObjectNode withNames(ObjectNode row) {
        row.put("primaryLanguage", "ja").putObject("names").putObject("ja").put("name", "X");
        return row;
    }

    // Gives a person of a document of a restore one period of names.
    static ObjectNode withNamesOfOnePeriod(ObjectNode person) {
        withNames(person.putArray("versions").addObject().put("id", uuidOf("names of " + person.get("id").asText())));
        return person;
    }

    private static String errorOf(HttpResponse<String> response) throws Exception {
        assertTrue(response.statusCode() == 400 || response.statusCode() == 409, response.body());
        return Api.jsonBody(response).get("error").asText();
    }

    @Test
    void anAdminOfAnotherRealmIsNotNamedInTheExport() throws Exception {
        // The admin of the tests belongs to the master realm.
        TestRealm source = TestRealm.newRealm("export-announcer");
        String order = writtenId(source.api.postJson("/change-orders",
                "{\"title\": \"異動\", \"effectiveDate\": \"2026-04-01\"}"));
        assertOk(source.api.postWithVersion("/change-orders/" + order + "/announce", ""));
        ObjectNode document = exportRealm(source.api);

        JsonNode announcedBy = document.get("changeOrders").get(0).get("announcedBy");
        assertTrue(announcedBy == null || announcedBy.isNull(), String.valueOf(announcedBy));
        TestRealm target = TestRealm.newRealm("export-announcer");
        source.removeRealm();
        assertOk(target.api.postJson("/restore", JSON.writeValueAsString(document)));
    }

    @Test
    void aRestoreNeedsTheFormatAndAnOrganizationOfTheRealm() throws Exception {
        TestRealm target = TestRealm.newRealm("export-users");
        assertEquals("restore.format", Api.jsonBody(target.api.postJson("/restore", "{\"format\": \"other\"}"))
                .get("error").asText());

        ObjectNode linked = JSON.createObjectNode().put("format", "fuhito.export.v1");
        ObjectNode unit = linked.putArray("orgUnits").addObject().put("id", uuidOf("u-1"))
                .put("organizationAlias", "nope");
        withNames(unit.putArray("versions").addObject().put("id", uuidOf("v-1")).put("validFrom", "2020-04-01"))
                .putObject("attributes");
        unit.putArray("parents");
        unit.putArray("successors");
        HttpResponse<String> unknown = target.api.postJson("/restore", JSON.writeValueAsString(linked));
        assertEquals(400, unknown.statusCode(), unknown.body());
        assertEquals("restore.organization_unknown", Api.jsonBody(unknown).get("error").asText());
    }
}
