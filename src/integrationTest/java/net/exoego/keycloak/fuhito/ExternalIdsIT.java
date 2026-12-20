package net.exoego.keycloak.fuhito;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreIds.uuidOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExternalIdsIT {

    private static JsonNode okBody(HttpResponse<String> response) throws Exception {
        assertEquals(200, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static String errorOf(int status, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        return Api.jsonBody(response).get("error").asText();
    }

    @Test
    void aUnitHasTheIdsOfSeveralSystems() throws Exception {
        TestRealm realm = TestRealm.withEmployer("external-ids");
        Api api = realm.api;
        HttpResponse<String> unit = api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2020-04-01\", "
                + "\"externalId\": \"W-1\", \"source\": \"hr\"}");
        assertEquals(201, unit.statusCode(), unit.body());
        String ward = Api.jsonBody(unit).get("id").asText();
        // The ID of the system that made the unit is a row of the table like any other.
        assertEquals(List.of("hr=W-1"), Api.externalIds(Api.jsonBody(unit)));
        JsonNode own = okBody(api.sendGet("/external-ids/lookup?resourceType=ORG_UNIT&source=hr&externalId=W-1"));
        assertEquals(ward, own.get("resourceId").asText());
        assertTrue(own.get("own").asBoolean());

        okBody(api.putWithVersion("/external-ids", "{\"resourceType\": \"ORG_UNIT\", \"resourceId\": \"" + ward
                + "\", \"source\": \"payroll\", \"externalId\": \"P-9\"}"));
        okBody(api.putWithVersion("/external-ids", "{\"resourceType\": \"ORG_UNIT\", \"resourceId\": \"" + ward
                + "\", \"source\": \"budget\", \"externalId\": \"B-3\"}"));
        JsonNode ids = okBody(api.sendGet("/external-ids?resourceType=ORG_UNIT&resourceId=" + ward));
        assertEquals(List.of("hr", "budget", "payroll"), ids.findValuesAsText("source"));
        assertEquals(List.of("true", "false", "false"), ids.findValuesAsText("own"));
        assertEquals(List.of("hr=W-1", "budget=B-3", "payroll=P-9"),
                Api.externalIds(okBody(api.sendGet("/org-units/" + ward + "?asOf=2020-04-01"))));
        assertEquals(ward,
                okBody(api.sendGet("/external-ids/lookup?resourceType=ORG_UNIT&source=payroll&externalId=P-9"))
                .get("resourceId").asText());
        assertEquals(List.of("CREATE", "UPDATE", "UPDATE"), okBody(api.sendGet("/change-log?resourceId=" + ward)).findValuesAsText("operation"));
        // A change of the details can give the unit the ID of one more system.
        assertEquals(List.of("hr=W-1", "budget=B-3", "ledger=L-1", "payroll=P-9"), Api.externalIds(okBody(api.putWithVersion(
                "/org-units/" + ward, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2020-04-01\", \"source\": \"ledger\", "
                        + "\"externalId\": \"L-1\"}"))));
        // A new unit or person cannot take an ID that names another one, whichever system made that one.
        for (String taken : List.of("\"externalId\": \"W-1\", \"source\": \"hr\"",
                "\"externalId\": \"P-9\", \"source\": \"payroll\"")) {
            assertEquals("external_id.taken", errorOf(409, api.postJson("/org-units",
                    "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"2病棟\"}}, \"validFrom\": \"2020-04-01\", " + taken + "}")));
        }
        String other = Api.jsonBody(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Other\"}}}")).get("id").asText();
        okBody(api.putWithVersion("/external-ids", "{\"resourceType\": \"PERSON\", \"resourceId\": \"" + other
                + "\", \"source\": \"payroll\", \"externalId\": \"E-1\"}"));
        assertEquals("external_id.taken", errorOf(409, api.postJson("/people",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"New\"}}, \"externalId\": \"E-1\", "
                        + "\"source\": \"payroll\"}")));
        String third = Api.jsonBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"3病棟\"}}, \"validFrom\": \"2020-04-01\"}"))
                .get("id").asText();
        assertEquals("external_id.taken", errorOf(409, api.putWithVersion("/external-ids", "{\"resourceType\": \"ORG_UNIT\", "
                + "\"resourceId\": \"" + third + "\", \"source\": \"hr\", \"externalId\": \"W-1\"}")));

        // The ID of the system that made the unit can change and go. The unit keeps the name of that system.
        okBody(api.putWithVersion("/external-ids", "{\"resourceType\": \"ORG_UNIT\", \"resourceId\": \"" + ward
                + "\", \"source\": \"hr\", \"externalId\": \"W-2\"}"));
        assertEquals(ward, okBody(api.sendGet("/external-ids/lookup?resourceType=ORG_UNIT&source=hr&externalId=W-2"))
                .get("resourceId").asText());
        assertEquals(204, api.deleteWithVersion("/external-ids?resourceType=ORG_UNIT&resourceId=" + ward + "&source=hr")
                .statusCode());
        JsonNode kept = okBody(api.sendGet("/org-units/" + ward + "?asOf=2020-04-01"));
        assertEquals("hr", kept.get("source").asText());
        assertEquals(List.of("budget=B-3", "ledger=L-1", "payroll=P-9"), Api.externalIds(kept));
        assertEquals("external_id.unknown", errorOf(404, api.sendGet(
                "/external-ids/lookup?resourceType=ORG_UNIT&source=hr&externalId=W-2")));
        assertEquals("hr", okBody(api.sendGet("/org-units/" + ward + "/history")).get("source").asText());
    }

    @Test
    void anIdFitsItsColumnOf255Characters() throws Exception {
        Api api = TestRealm.newRealm("external-id-length").api;
        // An emoji is one character in the column, though Java holds it in two chars.
        String fits = "😀".repeat(255);
        String tooLong = "😀".repeat(256);
        String unit = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"%s\"}}, "
                + "\"validFrom\": \"2020-04-01\", \"source\": \"hr\", \"externalId\": \"%s\"}";
        HttpResponse<String> created = api.postJson("/org-units", unit.formatted("1病棟", fits));
        assertEquals(201, created.statusCode(), created.body());
        String ward = Api.jsonBody(created).get("id").asText();
        assertEquals(List.of("hr=" + fits), Api.externalIds(Api.jsonBody(created)));
        assertEquals("external_id.bad_value", errorOf(400, api.postJson("/org-units", unit.formatted("2病棟", tooLong))));

        String put = "{\"resourceType\": \"ORG_UNIT\", \"resourceId\": \"" + ward
                + "\", \"source\": \"payroll\", \"externalId\": \"%s\"}";
        assertEquals(fits, okBody(api.putWithVersion("/external-ids", put.formatted(fits))).get("externalId").asText());
        assertEquals("external_id.bad_value", errorOf(400, api.putWithVersion("/external-ids", put.formatted(tooLong))));
        assertEquals(List.of(fits, fits), okBody(api.sendGet("/external-ids?resourceType=ORG_UNIT&resourceId=" + ward))
                .findValuesAsText("externalId"));
        // A lookup takes only the form that a write takes, so a value that no write stores gets its reason.
        String lookUp = "/external-ids/lookup?resourceType=ORG_UNIT&source=%s&externalId=%s";
        assertEquals("external_id.bad_value", errorOf(400, api.sendGet(lookUp.formatted("payroll",
                URLEncoder.encode(tooLong, StandardCharsets.UTF_8)))));
        assertEquals("invalid.code", errorOf(400, api.sendGet(lookUp.formatted("pay%20roll", "P-1"))));
        assertEquals("invalid.code", errorOf(400,
                api.sendDelete("/external-ids?resourceType=ORG_UNIT&resourceId=" + ward + "&source=pay%20roll")));
    }

    @Test
    void aMaskRemovesTheIdsOfAPersonAndEveryKindHasTheIdsOfEverySystem() throws Exception {
        TestRealm realm = TestRealm.withEmployer("external-ids-kinds");
        Api api = realm.api;
        String ward = Api.jsonBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2020-04-01\"}"))
                .get("id").asText();
        // A person who left is masked, and the IDs of the person in other systems go away.
        String user = realm.createUser("former");
        HttpResponse<String> periodOfService = api.postJson("/periods-of-service", "{\"userId\": \"" + user
                + "\", \"validFrom\": \"2020-04-01\", \"validTo\": \"2021-04-01\"}");
        assertEquals(201, periodOfService.statusCode(), periodOfService.body());
        String person = Api.jsonBody(periodOfService).get("personId").asText();
        okBody(api.putWithVersion("/external-ids", "{\"resourceType\": \"PERSON\", \"resourceId\": \"" + person
                + "\", \"source\": \"payroll\", \"externalId\": \"E-77\"}"));
        assertEquals(200, api.postWithVersion("/people/" + person + "/mask", "").statusCode());
        assertEquals(List.of(), okBody(api.sendGet("/external-ids?resourceType=PERSON&resourceId=" + person))
                .findValuesAsText("source"));
        assertEquals("external_id.unknown", errorOf(404, api.sendGet(
                "/external-ids/lookup?resourceType=PERSON&source=payroll&externalId=E-77")));
        assertFalse(api.sendGet("/change-log?max=1000").body().contains("E-77"));

        // Each kind of resource keeps the IDs of every system.
        realm.refItem("QUALIFICATION", "license", "免許");
        String nurse = realm.createUser("nurse");
        HttpResponse<String> staff = api.postJson("/staff", "{\"userId\": \"" + nurse + "\", \"orgUnitId\": \"" + ward
                + "\", \"validFrom\": \"2020-04-01\"}");
        assertEquals(201, staff.statusCode(), staff.body());
        String periodOfServiceId = Api.jsonBody(staff).get("periodOfService").get("id").asText();
        String assignmentId = Api.jsonBody(staff).get("assignment").get("id").asText();
        HttpResponse<String> license = api.postJson("/qualifications", "{\"userId\": \"" + nurse
                + "\", \"kind\": \"license\", \"validFrom\": \"2020-04-01\"}");
        assertEquals(201, license.statusCode(), license.body());
        String qualificationId = Api.jsonBody(license).get("id").asText();
        for (String[] resource : new String[][] {{"PERIOD_OF_SERVICE", periodOfServiceId}, {"ASSIGNMENT", assignmentId},
                {"QUALIFICATION", qualificationId}}) {
            for (String value : List.of("X-1", "X-2")) {
                okBody(api.putWithVersion("/external-ids",
                        "{\"resourceType\": \"" + resource[0] + "\", \"resourceId\": \""
                        + resource[1] + "\", \"source\": \"payroll\", \"externalId\": \"" + value + "\"}"));
            }
            assertEquals(List.of("X-2"), okBody(api.sendGet("/external-ids?resourceType=" + resource[0] + "&resourceId="
                    + resource[1])).findValuesAsText("externalId"));
            assertEquals(resource[1], okBody(api.sendGet("/external-ids/lookup?resourceType=" + resource[0]
                    + "&source=payroll&externalId=X-2")).get("resourceId").asText());
            assertEquals("external_id.unknown", errorOf(404, api.sendGet("/external-ids/lookup?resourceType="
                    + resource[0] + "&source=hr&externalId=none")));
        }
    }

    @Test
    void aRecordThatGoesAwayTakesItsIdsWithIt() throws Exception {
        TestRealm realm = TestRealm.withEmployer("external-ids-removal");
        Api api = realm.api;
        realm.refItem("QUALIFICATION", "license", "免許");
        String lookup = "/external-ids/lookup?resourceType=";

        String person = Api.jsonBody(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Temp\"}}, \"externalId\": \"P-1\", "
                + "\"source\": \"hr\"}")).get("id").asText();
        assertEquals(204, api.deleteWithVersion("/people/" + person).statusCode());
        assertEquals("external_id.unknown", errorOf(404, api.sendGet(lookup + "PERSON&source=hr&externalId=P-1")));
        assertEquals(201, api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Next\"}}, \"externalId\": \"P-1\", \"source\": \"hr\"}")
                .statusCode());

        String holder = Api.jsonBody(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Holder\"}}}")).get("id").asText();
        String license = Api.jsonBody(api.postJson("/qualifications", "{\"personId\": \"" + holder + "\", \"kind\": "
                + "\"license\", \"validFrom\": \"2020-04-01\", \"externalId\": \"Q-1\", \"source\": \"hr\"}"))
                .get("id").asText();
        assertEquals(204, api.deleteWithVersion("/qualifications/" + license).statusCode());
        assertEquals("external_id.unknown",
                errorOf(404, api.sendGet(lookup + "QUALIFICATION&source=hr&externalId=Q-1")));

        String unit = Api.jsonBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, \"validFrom\": \"2020-04-01\"}"))
                .get("id").asText();
        String periodOfService = Api.jsonBody(api.postJson("/periods-of-service", "{\"personId\": \"" + holder
                + "\", \"validFrom\": "
                + "\"2020-04-01\", \"externalId\": \"E-1\", \"source\": \"hr\"}")).get("id").asText();
        String planned = Api.jsonBody(api.postJson("/assignments",
                "{\"periodOfServiceId\": \"" + periodOfService + "\", "
                + "\"orgUnitId\": \"" + unit + "\", \"validFrom\": \"2027-04-01\", \"externalId\": \"A-1\", "
                + "\"source\": \"hr\"}")).get("id").asText();
        // The period of service ends before the planned assignment starts, so the assignment goes away.
        assertEquals(200, api.putWithVersion("/periods-of-service/" + periodOfService + "/end",
                "{\"validTo\": \"2026-04-01\"}")
                .statusCode());
        assertEquals(404, api.sendGet("/assignments/" + planned).statusCode());
        assertEquals("external_id.unknown", errorOf(404, api.sendGet(lookup + "ASSIGNMENT&source=hr&externalId=A-1")));
        assertEquals(204, api.deleteWithVersion("/periods-of-service/" + periodOfService).statusCode());
        assertEquals("external_id.unknown", errorOf(404, api.sendGet(lookup
                + "PERIOD_OF_SERVICE&source=hr&externalId=E-1")));
    }

    // Creates a resource with the ID of the system hr, and returns its ID.
    private static String createWithExternalId(Api api, String path, String body, String externalId) throws Exception {
        HttpResponse<String> response = api.postJson(path, body.substring(0, body.length() - 1)
                + ", \"source\": \"hr\", \"externalId\": \"" + externalId + "\"}");
        assertEquals(201, response.statusCode(), response.body());
        JsonNode resource = Api.jsonBody(response);
        assertEquals(List.of("hr=" + externalId), Api.externalIds(resource));
        // The create and its ID are one write.
        assertEquals(1, resource.get("version").asLong());
        // The same request again fails, before it writes anything.
        assertEquals("external_id.taken", errorOf(409, api.postJson(path, body.substring(0, body.length() - 1)
                + ", \"source\": \"hr\", \"externalId\": \"" + externalId + "\"}")));
        return resource.get("id").asText();
    }

    @Test
    void everyResourceWithAnIdHasTheIdsOfEverySystem() throws Exception {
        TestRealm realm = TestRealm.withEmployer("external-ids-every-kind");
        Api api = realm.api;
        String unit = Api.jsonBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, \"validFrom\": \"2020-04-01\"}"))
                .get("id").asText();
        JsonNode staff = Api.jsonBody(api.postJson("/staff",
                "{\"userId\": \"" + realm.createUser("nurse") + "\", \"orgUnitId\": \""
                + unit + "\", \"validFrom\": \"2020-04-01\"}"));
        realm.refItem("UNIT_ROLE", "approver", "承認者");
        String kind = createWithExternalId(api, "/ref-kinds", "{\"code\": \"site\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"拠点\"}}}", "K-1");
        String item = createWithExternalId(api, "/ref-items", "{\"kind\": \"site\", \"code\": \"tokyo\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"東京\"}}}", "I-1");
        String definition = createWithExternalId(api, "/attribute-definitions", "{\"target\": \"PERSON\", \"name\": \"beds\", \"type\": \"NUMBER\"}", "D-1");
        String hierarchy = createWithExternalId(api, "/hierarchies", "{\"code\": \"project\", \"name\": \"P\"}", "H-1");
        String order = createWithExternalId(api, "/change-orders",
                "{\"title\": \"異動\", \"effectiveDate\": \"2026-04-01\"}", "O-1");
        String role = createWithExternalId(api, "/unit-roles",
                "{\"periodOfServiceId\": \"" + staff.get("periodOfService").get("id")
                .asText()
                + "\", \"orgUnitId\": \"" + unit + "\", \"role\": \"approver\", \"validFrom\": \"2020-04-01\"}", "R-1");
        String line = createWithExternalId(api, "/reporting-lines", "{\"assignmentId\": \"" + staff.get("assignment").get("id").asText()
                + "\", \"managerUserId\": \"" + realm.createUser("boss") + "\", \"validFrom\": \"2021-04-01\"}", "L-1");

        String[][] resources = {{"REF_KIND", kind, "/ref-kinds/site"}, {"REF_ITEM", item, "/ref-items/" + item},
                {"ATTRIBUTE_DEFINITION", definition, "/attribute-definitions/" + definition},
                {"HIERARCHY", hierarchy, "/hierarchies/" + hierarchy}, {"CHANGE_ORDER", order, "/change-orders/" + order},
                {"UNIT_ROLE", role, "/unit-roles/" + role}, {"REPORTING_LINE", line, "/reporting-lines/" + line}};
        for (int i = 0; i < resources.length; i++) {
            String type = resources[i][0];
            String id = resources[i][1];
            String path = resources[i][2];
            JsonNode found = okBody(api.sendGet("/external-ids/lookup?resourceType=" + type + "&source=hr&externalId="
                    + Api.externalIds(readResource(api, path)).getFirst().substring("hr=".length())));
            assertEquals(id, found.get("resourceId").asText(), type);
            assertFalse(found.get("own").asBoolean(), type);

            // A change of an ID is a write of its resource.
            String payroll = "{\"resourceType\": \"" + type + "\", \"resourceId\": \"" + id
                    + "\", \"source\": \"payroll\", \"externalId\": \"P-" + i + "\"}";
            okBody(api.putWithVersion("/external-ids", payroll));
            JsonNode changed = readResource(api, path);
            assertEquals(2, changed.get("version").asLong(), type);
            assertEquals("payroll=P-" + i, Api.externalIds(changed).getLast(), type);
            assertEquals(List.of("hr", "payroll"), okBody(api.sendGet("/external-ids?resourceType=" + type
                    + "&resourceId="
                    + id)).findValuesAsText("source"), type);
            assertEquals(204, api.deleteWithVersion("/external-ids?resourceType=" + type + "&resourceId=" + id
                    + "&source=payroll").statusCode(), type);
            assertEquals(3, readResource(api, path).get("version").asLong(), type);
            assertEquals("external_id.resource_unknown", errorOf(404, api.putWithVersion("/external-ids",
                    payroll.replace(id, uuidOf("nope")))), type);
        }

        // A list reads the IDs of every entry at once.
        String person = staff.get("periodOfService").get("personId").asText();
        Map<String, String> lists = Map.of("/ref-kinds", "K-1", "/ref-items?kind=site", "I-1",
                "/attribute-definitions", "D-1", "/hierarchies", "H-1", "/change-orders", "O-1",
                "/people/" + person + "/unit-roles", "R-1", "/org-units/" + unit + "/role-holders", "R-1");
        for (Map.Entry<String, String> list : lists.entrySet()) {
            List<String> ids = new ArrayList<>();
            okBody(api.sendGet(list.getKey())).forEach(entry -> entry.path("externalIds")
                    .forEach(id -> ids.add(id.get("externalId").asText())));
            assertEquals(List.of(list.getValue()), ids, list.getKey());
        }

        // An import that changes a hierarchy and gives it an ID writes it once.
        HttpResponse<String> imported = api.postJson("/imports", """
                {"effectiveDate": "2026-04-01", "source": "sheet", "hierarchies": [{"id": "%s", "name": "Q"}],
                 "externalIds": [{"resourceType": "HIERARCHY", "resourceId": "%s", "externalId": "S-1"}]}"""
                .formatted(hierarchy, hierarchy));
        assertEquals(200, imported.statusCode(), imported.body());
        JsonNode renamed = okBody(api.sendGet("/hierarchies/" + hierarchy));
        assertEquals("Q", renamed.get("name").asText());
        assertEquals(4, renamed.get("version").asLong());
        assertEquals(List.of("hr=H-1", "sheet=S-1"), Api.externalIds(renamed));

        // A resource that goes away takes its IDs with it.
        for (int i = resources.length - 1; i >= 0; i--) {
            String path = resources[i][2];
            String externalId = Api.externalIds(readResource(api, path)).getFirst().substring("hr=".length());
            assertEquals(204, api.deleteWithVersion(path).statusCode(), path);
            assertEquals("external_id.unknown", errorOf(404, api.sendGet("/external-ids/lookup?resourceType="
                    + resources[i][0] + "&source=hr&externalId=" + externalId)));
        }
        assertEquals(201, api.postJson("/hierarchies", "{\"code\": \"project\", \"name\": \"P\", \"source\": \"hr\", "
                + "\"externalId\": \"H-1\"}").statusCode());
    }

    @Test
    void aTransferGivesTheIdsOfWhatTheEndRemovesToTheCopies() throws Exception {
        TestRealm realm = TestRealm.newRealm("external-ids-transfer");
        Api api = realm.api;
        String corporation = realm.legalEntity("医療法人X会");
        String company = realm.legalEntity("株式会社Yサービス");
        realm.refItem("UNIT_ROLE", "approver", "承認者");
        realm.refItem("UNIT_ROLE", "hr-contact", "人事担当");
        String kitchen = Api.jsonBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"栄養科\"}}, \"parentId\": \""
                + corporation + "\", \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        String ward = Api.jsonBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, \"parentId\": \""
                + corporation + "\", \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        JsonNode staff = Api.jsonBody(api.postJson("/staff",
                "{\"userId\": \"" + realm.createUser("cook") + "\", \"employerId\": \""
                + company + "\", \"orgUnitId\": \"" + kitchen + "\", \"validFrom\": \"2020-04-01\"}"));
        String periodOfService = staff.get("periodOfService").get("id").asText();
        String assignment = staff.get("assignment").get("id").asText();
        String boss = realm.createUser("boss");
        String heldLine = createWithExternalId(api, "/reporting-lines", "{\"assignmentId\": \"" + assignment
                + "\", \"managerUserId\": \"" + boss + "\", \"validFrom\": \"2020-04-01\"}", "L-1");
        String plannedLine = createWithExternalId(api, "/reporting-lines", "{\"assignmentId\": \"" + assignment
                + "\", \"managerUserId\": \"" + boss + "\", \"kind\": \"DOTTED\", \"validFrom\": \"2027-07-01\"}", "L-2");
        String heldRole = createWithExternalId(api, "/unit-roles", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \""
                + kitchen + "\", \"role\": \"approver\", \"validFrom\": \"2020-04-01\"}", "R-1");
        String plannedRole = createWithExternalId(api, "/unit-roles", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \""
                + kitchen + "\", \"role\": \"hr-contact\", \"validFrom\": \"2027-04-01\"}", "R-2");
        HttpResponse<String> planned = api.postJson("/assignments", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \"" + ward + "\", \"validFrom\": \"2027-07-01\", \"externalId\": \"A-1\", "
                + "\"source\": \"hr\"}");
        assertEquals(201, planned.statusCode(), planned.body());
        String plannedAssignment = Api.jsonBody(planned).get("id").asText();

        HttpResponse<String> response = api.postWithVersion("/periods-of-service/" + periodOfService + "/transfer",
                "{\"employerId\": \"" + corporation + "\", \"validFrom\": \"2027-04-01\"}");
        assertEquals(201, response.statusCode(), response.body());
        JsonNode transfer = Api.jsonBody(response);

        // A line and a role that hold before the date are only ended. They keep their IDs, and their copies get none.
        String lookup = "/external-ids/lookup?resourceType=";
        assertEquals(heldLine, okBody(api.sendGet(lookup + "REPORTING_LINE&source=hr&externalId=L-1")).get("resourceId").asText());
        assertEquals(heldRole,
                okBody(api.sendGet(lookup + "UNIT_ROLE&source=hr&externalId=R-1")).get("resourceId").asText());
        // The end removes the ones that start on the date or later, and their copies take their IDs.
        // Each kind names the field and the value that tell the copy of the removed one.
        String[][] kinds = {
                {"reportingLines", "/reporting-lines/", "REPORTING_LINE", "L-2", plannedLine, "validFrom", "2027-07-01"},
                {"unitRoles", "/unit-roles/", "UNIT_ROLE", "R-2", plannedRole, "role", "hr-contact"},
                {"assignments", "/assignments/", "ASSIGNMENT", "A-1", plannedAssignment, "validFrom", "2027-07-01"}};
        for (String[] kind : kinds) {
            assertEquals(2, transfer.get(kind[0]).size(), kind[0]);
            String copy = null;
            for (JsonNode each : transfer.get(kind[0])) {
                boolean later = each.get(kind[5]).asText().equals(kind[6]);
                assertEquals(later ? List.of("hr=" + kind[3]) : List.of(), Api.externalIds(each), kind[0]);
                assertEquals(1, each.get("version").asLong(), kind[0]);
                if (later) {
                    copy = each.get("id").asText();
                }
            }
            assertEquals(List.of("hr=" + kind[3]), Api.externalIds(okBody(api.sendGet(kind[1] + copy))), kind[0]);
            assertEquals(1, okBody(api.sendGet(kind[1] + copy)).get("version").asLong(), kind[0]);
            assertEquals(copy, okBody(api.sendGet(lookup + kind[2] + "&source=hr&externalId=" + kind[3]))
                    .get("resourceId").asText(), kind[0]);
            // The ID is the same row, written once more.
            assertEquals(List.of("2"),
                    okBody(api.sendGet("/external-ids?resourceType=" + kind[2] + "&resourceId=" + copy))
                    .findValuesAsText("version"), kind[0]);
            assertEquals(404, api.sendGet(kind[1] + kind[4]).statusCode(), kind[0]);
        }
    }

    @Test
    void aMaskAndAnEraseRemoveTheIdsOfTheLinesAndTheRolesOfThePerson() throws Exception {
        TestRealm realm = TestRealm.withEmployer("external-ids-person-data");
        Api api = realm.api;
        String unit = Api.jsonBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, \"validFrom\": \"2020-04-01\"}"))
                .get("id").asText();
        realm.refItem("UNIT_ROLE", "approver", "承認者");
        String boss = realm.createUser("boss");
        String lookup = "/external-ids/lookup?resourceType=";
        for (String name : List.of("masked", "erased")) {
            JsonNode staff = Api.jsonBody(api.postJson("/staff",
                    "{\"userId\": \"" + realm.createUser(name) + "\", \"orgUnitId\": \""
                    + unit + "\", \"validFrom\": \"2020-04-01\"}"));
            String periodOfService = staff.get("periodOfService").get("id").asText();
            String person = staff.get("periodOfService").get("personId").asText();
            String role = createWithExternalId(api, "/unit-roles", "{\"periodOfServiceId\": \"" + periodOfService
                    + "\", \"orgUnitId\": \""
                    + unit + "\", \"role\": \"approver\", \"validFrom\": \"2020-04-01\"}", "R-" + name);
            String line = createWithExternalId(api, "/reporting-lines", "{\"assignmentId\": \""
                    + staff.get("assignment").get("id").asText() + "\", \"managerUserId\": \"" + boss
                    + "\", \"validFrom\": \"2020-04-01\"}", "L-" + name);
            assertEquals(200, api.putWithVersion("/periods-of-service/" + periodOfService + "/end",
                    "{\"validTo\": \"2021-04-01\"}").statusCode());
            long roleVersion = okBody(api.sendGet("/unit-roles/" + role)).get("version").asLong();
            long lineVersion = okBody(api.sendGet("/reporting-lines/" + line)).get("version").asLong();

            if (name.equals("masked")) {
                assertEquals(200, api.postWithVersion("/people/" + person + "/mask", "").statusCode());
                // The line and the role stay, and lose their IDs.
                assertEquals(List.of(), Api.externalIds(okBody(api.sendGet("/unit-roles/" + role))));
                assertEquals(roleVersion + 1, okBody(api.sendGet("/unit-roles/" + role)).get("version").asLong());
                assertEquals(lineVersion + 1, okBody(api.sendGet("/reporting-lines/" + line)).get("version").asLong());
            } else {
                assertEquals(204, api.deleteWithVersion("/people/" + person + "/data").statusCode());
            }
            assertEquals("external_id.unknown", errorOf(404, api.sendGet(lookup + "UNIT_ROLE&source=hr&externalId=R-"
                    + name)));
            assertEquals("external_id.unknown",
                    errorOf(404, api.sendGet(lookup + "REPORTING_LINE&source=hr&externalId=L-" + name)));
        }
    }

    @Test
    void aRestoreKeepsTheIdsOfEveryKind() throws Exception {
        TestRealm source = TestRealm.newRealm("external-ids-export");
        String hierarchy = createWithExternalId(source.api, "/hierarchies", "{\"code\": \"project\", \"name\": \"P\"}",
                "H-1");
        String order = createWithExternalId(source.api, "/change-orders", "{\"title\": \"異動\", \"effectiveDate\": \"2026-04-01\"}", "O-1");
        String kind = createWithExternalId(source.api, "/ref-kinds", "{\"code\": \"site\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"拠点\"}}}", "K-1");
        var export = RealmExportIT.exportRealm(source.api);

        TestRealm target = TestRealm.newRealm("external-ids-restore");
        source.removeRealm();
        HttpResponse<String> restored = target.api.postJson("/restore", export.toString());
        assertEquals(200, restored.statusCode(), restored.body());

        String lookup = "/external-ids/lookup?resourceType=";
        assertEquals(hierarchy,
                okBody(target.api.sendGet(lookup + "HIERARCHY&source=hr&externalId=H-1")).get("resourceId")
                .asText());
        assertEquals(order,
                okBody(target.api.sendGet(lookup + "CHANGE_ORDER&source=hr&externalId=O-1")).get("resourceId")
                .asText());
        assertEquals(kind, okBody(target.api.sendGet(lookup + "REF_KIND&source=hr&externalId=K-1")).get("resourceId")
                .asText());
        // A restore writes no resource again.
        assertEquals(1, okBody(target.api.sendGet("/change-orders/" + order)).get("version").asLong());
        assertEquals(1, okBody(target.api.sendGet("/hierarchies/" + hierarchy)).get("version").asLong());
        assertEquals(export, RealmExportIT.exportRealm(target.api));
    }

    // A kind of reference data is read from the list of kinds.
    static JsonNode readResource(Api api, String path) throws Exception {
        if (path.startsWith("/ref-kinds/")) {
            for (JsonNode kind : okBody(api.sendGet("/ref-kinds"))) {
                if (kind.get("code").asText().equals(path.substring("/ref-kinds/".length()))) {
                    return kind;
                }
            }
            throw new AssertionError(path);
        }
        return okBody(api.sendGet(path));
    }
}
