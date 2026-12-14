package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionsIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static JsonNode okBody(HttpResponse<String> response) throws Exception {
        assertTrue(response.statusCode() < 300, response.statusCode() + " " + response.body());
        return response.body().isEmpty() ? null : Api.jsonBody(response);
    }

    private static long versionOf(HttpResponse<String> response) throws Exception {
        return okBody(response).get("version").asLong();
    }

    private static String writtenId(HttpResponse<String> response) throws Exception {
        return okBody(response).get("id").asText();
    }

    // The entry of a list with the ID.
    private static JsonNode entryWith(JsonNode list, String field, String id) {
        for (JsonNode each : list) {
            if (each.get(field).asText().equals(id)) {
                return each;
            }
        }
        throw new AssertionError(id + " is not in " + list);
    }

    @Test
    void aNewResourceHasOneAndEachWriteCountsItUpByOne() throws Exception {
        TestRealm realm = TestRealm.withEmployer("versions");
        Api api = realm.api;

        assertEquals(1, versionOf(api.postJson("/ref-kinds", "{\"code\": \"site\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"拠点\"}}}")));
        assertEquals(2, versionOf(api.putWithVersion("/ref-kinds/site", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"事業所\"}}}")));
        assertEquals(2, entryWith(okBody(api.sendGet("/ref-kinds")), "code", "site").get("version").asLong());
        assertFalse(entryWith(okBody(api.sendGet("/ref-kinds")), "code", "UNIT_TYPE").has("version"));

        HttpResponse<String> item = api.postJson("/ref-items", "{\"kind\": \"site\", \"code\": \"tokyo\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"東京\"}}}");
        String itemId = writtenId(item);
        assertEquals(1, versionOf(item));
        assertEquals(2, versionOf(api.putWithVersion("/ref-items/" + itemId, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"東京本社\"}}}")));
        assertEquals(2, versionOf(api.sendGet("/ref-items/" + itemId)));

        HttpResponse<String> hierarchy = api.postJson("/hierarchies", "{\"code\": \"project\", \"name\": \"P\"}");
        String hierarchyId = writtenId(hierarchy);
        assertEquals(1, versionOf(hierarchy));
        assertEquals(2, versionOf(api.putWithVersion("/hierarchies/" + hierarchyId, "{\"name\": \"プロジェクト\"}")));
        assertEquals(2, versionOf(api.sendGet("/hierarchies/" + hierarchyId)));

        HttpResponse<String> definition = api.postJson("/attribute-definitions",
                "{\"target\": \"PERSON\", \"name\": \"beds\", \"type\": \"NUMBER\"}");
        String definitionId = writtenId(definition);
        assertEquals(1, versionOf(definition));
        assertEquals(2, versionOf(api.putWithVersion("/attribute-definitions/" + definitionId, "{\"type\": \"NUMBER\"}")));
        assertEquals(2, versionOf(api.sendGet("/attribute-definitions/" + definitionId)));

        HttpResponse<String> order = api.postJson("/change-orders", "{\"title\": \"異動\", \"effectiveDate\": \"2026-04-01\"}");
        String orderId = writtenId(order);
        assertEquals(1, versionOf(order));
        assertEquals(2, versionOf(api.putWithVersion("/change-orders/" + orderId,
                "{\"title\": \"人事異動\", \"effectiveDate\": \"2026-04-01\"}")));
        assertEquals(3, versionOf(api.postWithVersion("/change-orders/" + orderId + "/announce", "")));
        assertEquals(3, versionOf(api.sendGet("/change-orders/" + orderId)));

        // A write of the person and of its ID of another system is one write of the person.
        HttpResponse<String> person = api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Ann\"}}}");
        String personId = writtenId(person);
        assertEquals(1, versionOf(person));
        assertEquals(2, versionOf(api.putWithVersion("/people/" + personId, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Anne\"}}}")));
        assertEquals(3, versionOf(api.putWithVersion("/people/" + personId,
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Annie\"}}, \"source\": \"hr\", "
                        + "\"externalId\": \"P-1\"}")));
        String payroll = "{\"resourceType\": \"PERSON\", \"resourceId\": \"" + personId
                + "\", \"source\": \"payroll\", \"externalId\": \"%s\"}";
        assertEquals(1, versionOf(api.putWithVersion("/external-ids", payroll.formatted("X-1"))));
        assertEquals(4, versionOf(api.sendGet("/people/" + personId)));
        assertEquals(2, versionOf(api.putWithVersion("/external-ids", payroll.formatted("X-2"))));
        assertEquals(2, entryWith(okBody(api.sendGet("/external-ids?resourceType=PERSON&resourceId=" + personId)),
                "source", "payroll").get("version").asLong());
        assertEquals(5, versionOf(api.sendGet("/people/" + personId)));
        okBody(api.deleteWithVersion("/external-ids?resourceType=PERSON&resourceId=" + personId + "&source=payroll"));
        assertEquals(6, versionOf(api.sendGet("/people/" + personId)));

        realm.refItem("QUALIFICATION", "license", "免許");
        HttpResponse<String> qualification = api.postJson("/qualifications", "{\"personId\": \"" + personId
                + "\", \"kind\": \"license\", \"validFrom\": \"2020-04-01\"}");
        String qualificationId = writtenId(qualification);
        assertEquals(1, versionOf(qualification));
        assertEquals(2, versionOf(api.putWithVersion("/qualifications/" + qualificationId,
                "{\"kind\": \"license\", \"number\": \"9\", \"validFrom\": \"2020-04-01\"}")));
        assertEquals(2, versionOf(api.sendGet("/qualifications/" + qualificationId)));
        assertEquals(6, versionOf(api.sendGet("/people/" + personId)));

        String unit = writtenId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病院\"}}, \"validFrom\": \"2020-04-01\"}"));
        JsonNode nurse = okBody(api.postJson("/staff",
                "{\"userId\": \"" + realm.createUser("nurse") + "\", \"orgUnitId\": \""
                + unit + "\", \"validFrom\": \"2020-04-01\"}"));
        realm.refItem("UNIT_ROLE", "approver", "承認者");
        HttpResponse<String> role = api.postJson("/unit-roles", "{\"periodOfServiceId\": \""
                + nurse.get("periodOfService").get("id").asText() + "\", \"orgUnitId\": \"" + unit
                + "\", \"role\": \"approver\", \"validFrom\": \"2020-04-01\"}");
        String roleId = writtenId(role);
        assertEquals(1, versionOf(role));
        assertEquals(2,
                versionOf(api.putWithVersion("/unit-roles/" + roleId + "/end", "{\"validTo\": \"2030-04-01\"}")));
        assertEquals(2, versionOf(api.sendGet("/unit-roles/" + roleId)));

        HttpResponse<String> line = api.postJson("/reporting-lines", "{\"assignmentId\": \""
                + nurse.get("assignment").get("id").asText() + "\", \"managerUserId\": \"" + realm.createUser("boss")
                + "\", \"validFrom\": \"2021-04-01\"}");
        String lineId = writtenId(line);
        assertEquals(1, versionOf(line));
        assertEquals(2, versionOf(api.putWithVersion("/reporting-lines/" + lineId + "/end", "{\"validTo\": \"2030-04-01\"}")));
        assertEquals(2, versionOf(api.sendGet("/reporting-lines/" + lineId)));
        // The line and the role are no part of the assignment and the period of service.
        assertEquals(1, versionOf(api.sendGet("/assignments/" + nurse.get("assignment").get("id").asText())));
        assertEquals(1,
                versionOf(api.sendGet("/periods-of-service/" + nurse.get("periodOfService").get("id").asText())));
    }

    @Test
    void aChangeOfAPeriodOrOfAParentCountsUpTheOrgUnitOnce() throws Exception {
        TestRealm realm = TestRealm.withEmployer("versions-unit");
        Api api = realm.api;
        String hospital = writtenId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病院\"}}, \"validFrom\": \"2020-04-01\"}"));
        String other = writtenId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"別院\"}}, \"validFrom\": \"2020-04-01\"}"));
        HttpResponse<String> created = api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, \"parentId\": \"" + hospital
                + "\", \"validFrom\": \"2020-04-01\", \"source\": \"hr\", \"externalId\": \"W\"}");
        String ward = writtenId(created);
        assertEquals(1, versionOf(created));

        // The new name splits the period in two rows. It is one write.
        assertEquals(2, versionOf(api.putWithVersion("/org-units/" + ward, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"第1病棟\"}}, \"validFrom\": \"2027-04-01\"}")));
        assertEquals(2, versionOf(api.sendGet("/org-units/" + ward + "?asOf=2020-05-01")));
        assertEquals(2, versionOf(api.sendGet("/org-units/" + ward + "?asOf=2027-05-01")));
        JsonNode history = okBody(api.sendGet("/org-units/" + ward + "/history"));
        assertEquals(2, history.get("version").asLong());
        history.get("versions").forEach(period -> assertEquals(2, period.get("version").asLong()));

        // The old parent link ends, and a new one starts.
        assertEquals(3, versionOf(api.putWithVersion("/org-units/" + ward + "/parent", "{\"parentId\": \"" + other
                + "\", \"validFrom\": \"2025-04-01\"}")));
        assertEquals(4, versionOf(api.putWithVersion("/org-units/" + ward + "/end", "{\"validTo\": \"2030-04-01\"}")));
        assertEquals(5, versionOf(api.deleteWithVersion("/org-units/" + ward + "/end")));
        assertEquals(6, versionOf(api.putWithVersion("/org-units/" + ward + "/time-settings", "{\"timeZone\": \"Asia/Tokyo\"}")));
        assertEquals(1, versionOf(api.putWithVersion("/external-ids", "{\"resourceType\": \"ORG_UNIT\", \"resourceId\": \""
                + ward + "\", \"source\": \"payroll\", \"externalId\": \"P-1\"}")));
        assertEquals(7, versionOf(api.sendGet("/org-units/" + ward)));
        String organization = realm.createOrganization("x-ward");
        assertEquals(8, versionOf(api.putWithVersion("/org-units/" + ward + "/organization", "{\"organizationId\": \""
                + organization + "\"}")));
        assertEquals(8, versionOf(api.sendGet("/org-units/" + ward)));
        // A write of the child is no write of the parents.
        assertEquals(1, versionOf(api.sendGet("/org-units/" + hospital)));
        assertEquals(1, versionOf(api.sendGet("/org-units/" + other)));

        // The removal of the organization in Keycloak removes the link with one query.
        KEYCLOAK.getKeycloakAdminClient().realm(realm.name).organizations().get(organization).delete().close();
        JsonNode unlinked = okBody(api.sendGet("/org-units/" + ward));
        assertFalse(unlinked.has("keycloakOrganizationId"));
        assertEquals(9, unlinked.get("version").asLong());
        assertEquals(10, versionOf(api.deleteWithVersion("/org-units/" + ward + "/organization")));
    }

    @Test
    void aChangeOfTheTermsOrOfAPeriodCountsUpThePeriodOfServiceOrTheAssignmentOnce() throws Exception {
        TestRealm realm = TestRealm.withEmployer("versions-employment");
        Api api = realm.api;
        String hospital = writtenId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病院\"}}, \"validFrom\": \"2020-04-01\"}"));
        String other = writtenId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"別院\"}}, \"validFrom\": \"2020-04-01\"}"));
        realm.refItem("GRADE", "g2", "2級");
        realm.refItem("JOB_TITLE", "chief", "主任");
        JsonNode staff = okBody(api.postJson("/staff",
                "{\"userId\": \"" + realm.createUser("nurse") + "\", \"orgUnitId\": \""
                + hospital + "\", \"validFrom\": \"2020-04-01\"}"));
        String periodOfService = staff.get("periodOfService").get("id").asText();
        String assignment = staff.get("assignment").get("id").asText();
        assertEquals(1, staff.get("periodOfService").get("version").asLong());
        assertEquals(1, staff.get("assignment").get("version").asLong());

        // A promotion is one write of the period of service and one of the assignment.
        JsonNode promoted = okBody(api.postWithVersion("/periods-of-service/" + periodOfService + "/promotion",
                "{\"validFrom\": \"2026-10-01\", \"grade\": \"g2\", \"jobTitle\": \"chief\"}"));
        assertEquals(2, promoted.get("periodOfService").get("version").asLong());
        assertEquals(2, promoted.get("assignment").get("version").asLong());
        assertEquals(3, versionOf(api.putWithVersion("/periods-of-service/" + periodOfService + "/terms",
                "{\"validFrom\": \"2027-04-01\", \"workPercent\": 50}")));
        assertEquals(4, versionOf(api.postWithVersion("/periods-of-service/" + periodOfService + "/leave",
                "{\"validFrom\": \"2028-04-01\", \"validTo\": \"2028-10-01\"}")));
        assertEquals(4, versionOf(api.sendGet("/periods-of-service/" + periodOfService)));
        // The end of the period of service ends the assignment too.
        assertEquals(5, versionOf(api.putWithVersion("/periods-of-service/" + periodOfService + "/end",
                "{\"validTo\": \"2031-04-01\"}")));
        assertEquals(3, versionOf(api.sendGet("/assignments/" + assignment)));
        assertEquals(6, versionOf(api.deleteWithVersion("/periods-of-service/" + periodOfService + "/end")));

        // Every period of an assignment has the version of the assignment.
        JsonNode details = okBody(api.putWithVersion("/assignments/" + assignment + "/details",
                "{\"validFrom\": \"2029-04-01\", \"jobTitle\": \"chief\", \"displayOrder\": 2}"));
        assertEquals(4, details.get("version").asLong());
        assertEquals(3, details.get("periods").size());
        assertEquals(5, versionOf(api.putWithVersion("/assignments/" + assignment + "/end", "{\"validTo\": \"2030-10-01\"}")));
        assertEquals(6, versionOf(api.deleteWithVersion("/assignments/" + assignment + "/end")));
        JsonNode moved = okBody(api.postWithVersion("/assignments/" + assignment + "/move", "{\"orgUnitId\": \"" + other
                + "\", \"validFrom\": \"2029-10-01\"}"));
        assertEquals(7, moved.get("ended").get("version").asLong());
        assertEquals(1, moved.get("started").get("version").asLong());
        assertEquals(6, versionOf(api.sendGet("/periods-of-service/" + periodOfService)));

        // A transfer ends the period of service and starts new ones.
        String second = TestRealm.legalEntity(api, "第二法人");
        JsonNode transfer = okBody(api.postWithVersion("/periods-of-service/" + periodOfService + "/transfer",
                "{\"employerId\": \"" + second + "\", \"validFrom\": \"2027-10-01\"}"));
        assertEquals(7, transfer.get("ended").get("version").asLong());
        assertEquals(1, transfer.get("started").get("version").asLong());
        transfer.get("assignments").forEach(copy -> assertEquals(1, copy.get("version").asLong()));
    }

    @Test
    void writesThatDoNotComeThroughTheApiCountUpToo() throws Exception {
        TestRealm realm = TestRealm.withEmployer("versions-outside");
        Api api = realm.api;
        String unit = writtenId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病院\"}}, \"validFrom\": \"2020-04-01\"}"));
        realm.refItem("QUALIFICATION", "license", "免許");

        // A mask writes the person and everything that names it.
        String masked = realm.createUser("masked");
        JsonNode staff = okBody(api.postJson("/staff", "{\"userId\": \"" + masked + "\", \"orgUnitId\": \"" + unit
                + "\", \"validFrom\": \"2020-04-01\", \"staffNumber\": \"S-1\"}"));
        String qualification = writtenId(api.postJson("/qualifications", "{\"userId\": \"" + masked
                + "\", \"kind\": \"license\", \"number\": \"1\", \"validFrom\": \"2010-04-01\"}"));
        String person = staff.get("periodOfService").get("personId").asText();
        String periodOfService = staff.get("periodOfService").get("id").asText();
        assertEquals(2, versionOf(api.putWithVersion("/periods-of-service/" + periodOfService + "/end",
                "{\"validTo\": \"2024-04-01\"}")));
        assertEquals(2, versionOf(api.postWithVersion("/people/" + person + "/mask", "")));
        assertEquals(2, versionOf(api.sendGet("/people/" + person)));
        assertEquals(3, versionOf(api.sendGet("/periods-of-service/" + periodOfService)));
        assertEquals(3, versionOf(api.sendGet("/assignments/" + staff.get("assignment").get("id").asText())));
        assertEquals(2, versionOf(api.sendGet("/qualifications/" + qualification)));

        // The removal of a user ends what is open, with the lines where the user is the manager.
        String leaver = realm.createUser("leaver");
        JsonNode left = okBody(api.postJson("/staff", "{\"userId\": \"" + leaver + "\", \"orgUnitId\": \"" + unit
                + "\", \"validFrom\": \"2020-04-01\"}"));
        JsonNode stays = okBody(api.postJson("/staff",
                "{\"userId\": \"" + realm.createUser("stays") + "\", \"orgUnitId\": \""
                + unit + "\", \"validFrom\": \"2020-04-01\"}"));
        String managed = writtenId(api.postJson("/reporting-lines", "{\"assignmentId\": \""
                + stays.get("assignment").get("id").asText() + "\", \"managerUserId\": \"" + leaver
                + "\", \"validFrom\": \"2020-04-01\"}"));
        realm.removeUser(leaver);
        assertEquals(2,
                versionOf(api.sendGet("/periods-of-service/" + left.get("periodOfService").get("id").asText())));
        assertEquals(2, versionOf(api.sendGet("/assignments/" + left.get("assignment").get("id").asText())));
        assertEquals(2, versionOf(api.sendGet("/reporting-lines/" + managed)));
        assertEquals(1, versionOf(api.sendGet("/assignments/" + stays.get("assignment").get("id").asText())));

        // An import that creates a unit with its time settings creates it once. A later change of its details
        // and of its parent is one write.
        okBody(api.postJson("/imports", """
                {"effectiveDate": "2026-04-01", "source": "sheet", "orgUnits": [
                  {"externalId": "H", "primaryLanguage": "ja", "names": {"ja": {"name": "本院"}}},
                  {"externalId": "W", "primaryLanguage": "ja", "names": {"ja": {"name": "病棟"}}, "parentExternalId": "H", "timeZone": "Asia/Tokyo"}
                ]}"""));
        String imported = okBody(api.sendGet("/external-ids/lookup?resourceType=ORG_UNIT&source=sheet&externalId=W"))
                .get("resourceId").asText();
        assertEquals(1, versionOf(api.sendGet("/org-units/" + imported)));
        okBody(api.postJson("/imports", """
                {"effectiveDate": "2027-04-01", "source": "sheet", "orgUnits": [
                  {"externalId": "W", "primaryLanguage": "ja", "names": {"ja": {"name": "東病棟"}}, "parentId": "%s"}
                ]}""".formatted(unit)));
        JsonNode changed = okBody(api.sendGet("/org-units/" + imported + "?asOf=2027-04-01"));
        assertEquals("東病棟", changed.get("name").asText());
        assertEquals(unit, changed.get("parentId").asText());
        assertEquals(2, changed.get("version").asLong());
    }

    @Test
    void everyListHasTheVersionOfEachEntry() throws Exception {
        TestRealm realm = TestRealm.withEmployer("versions-lists");
        Api api = realm.api;
        String hospital = writtenId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病院\"}}, \"validFrom\": \"2020-04-01\"}"));
        String ward = writtenId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, \"parentId\": \"" + hospital
                + "\", \"validFrom\": \"2020-04-01\"}"));
        okBody(api.putWithVersion("/org-units/" + ward, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"第1病棟\"}}, \"validFrom\": \"2020-04-01\"}"));
        String nurse = realm.createUser("nurse");
        JsonNode staff = okBody(api.postJson("/staff", "{\"userId\": \"" + nurse + "\", \"orgUnitId\": \"" + ward
                + "\", \"validFrom\": \"2020-04-01\"}"));
        String periodOfService = staff.get("periodOfService").get("id").asText();
        String assignment = staff.get("assignment").get("id").asText();
        String person = staff.get("periodOfService").get("personId").asText();
        okBody(api.putWithVersion("/periods-of-service/" + periodOfService + "/terms",
                "{\"validFrom\": \"2021-04-01\", \"workPercent\": 80}"));
        okBody(api.putWithVersion("/assignments/" + assignment + "/details", "{\"validFrom\": \"2021-04-01\", \"displayOrder\": 1}"));
        okBody(api.putWithVersion("/assignments/" + assignment + "/details", "{\"validFrom\": \"2022-04-01\", \"displayOrder\": 2}"));
        okBody(api.putWithVersion("/people/" + person, "{\"userId\": \"" + nurse + "\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"花子\"}}}"));
        realm.refItem("UNIT_ROLE", "approver", "承認者");
        String role = writtenId(api.postJson("/unit-roles", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \"" + hospital + "\", \"role\": \"approver\", \"validFrom\": \"2020-04-01\"}"));
        okBody(api.putWithVersion("/unit-roles/" + role + "/end", "{\"validTo\": \"2040-04-01\"}"));

        // Each list has the same version as the read of one resource.
        long unitVersion = versionOf(api.sendGet("/org-units/" + ward));
        assertEquals(2, unitVersion);
        String date = "asOf=2023-04-01";
        assertEquals(unitVersion,
                entryWith(okBody(api.sendGet("/org-units?" + date)), "id", ward).get("version").asLong());
        assertEquals(unitVersion,
                entryWith(okBody(api.sendGet("/org-units/" + hospital + "/children?" + date)), "id", ward)
                .get("version").asLong());
        assertEquals(unitVersion,
                entryWith(okBody(api.sendGet("/org-units/" + hospital + "/subtree?" + date)), "id", ward)
                .get("version").asLong());
        assertEquals(unitVersion,
                okBody(api.sendGet("/org-units/" + ward + "/path?" + date)).get(1).get("version").asLong());
        assertEquals(1, okBody(api.sendGet("/org-units/" + ward + "/path?" + date)).get(0).get("version").asLong());

        long assignmentVersion = versionOf(api.sendGet("/assignments/" + assignment));
        assertEquals(3, assignmentVersion);
        assertEquals(assignmentVersion, entryWith(okBody(api.sendGet("/org-units/" + ward + "/members?" + date)),
                "assignmentId", assignment).get("version").asLong());
        assertEquals(assignmentVersion,
                entryWith(okBody(api.sendGet("/assignments?" + date)), "assignmentId", assignment)
                .get("version").asLong());
        assertEquals(assignmentVersion, entryWith(okBody(api.sendGet("/users/" + nurse + "/assignments?" + date)),
                "assignmentId", assignment).get("version").asLong());
        assertEquals(assignmentVersion, entryWith(okBody(api.sendGet("/people/" + person + "/assignments?" + date)),
                "assignmentId", assignment).get("version").asLong());

        long periodOfServiceVersion = versionOf(api.sendGet("/periods-of-service/" + periodOfService));
        assertEquals(2, periodOfServiceVersion);
        assertEquals(periodOfServiceVersion, entryWith(okBody(api.sendGet("/periods-of-service")), "id",
                periodOfService).get("version").asLong());
        JsonNode history = okBody(api.sendGet("/users/" + nurse + "/history"));
        assertEquals(periodOfServiceVersion, history.get("periodsOfService").get(0).get("version").asLong());
        assertEquals(assignmentVersion, history.get("assignments").get(0).get("version").asLong());

        assertEquals(2, entryWith(okBody(api.sendGet("/people")), "id", person).get("version").asLong());
        assertEquals(2, entryWith(okBody(api.sendGet("/unit-roles?" + date)), "id", role).get("version").asLong());
        assertEquals(2, entryWith(okBody(api.sendGet("/org-units/" + hospital + "/role-holders?" + date)), "id", role)
                .get("version").asLong());
        assertEquals(2, entryWith(okBody(api.sendGet("/people/" + person + "/unit-roles?" + date)), "id", role)
                .get("version").asLong());
        assertEquals(1, entryWith(okBody(api.sendGet("/hierarchies")), "code", "default").get("version").asLong());
        okBody(api.sendGet("/ref-items?kind=UNIT_ROLE")).forEach(item -> assertEquals(1, item.get("version").asLong()));
    }

    @Test
    void aRestoreKeepsTheVersionsOfTheExport() throws Exception {
        TestRealm source = TestRealm.withEmployer("versions-export");
        Api api = source.api;
        String nurseUser = source.createUser("nurse");
        String bossUser = source.createUser("boss");
        okBody(api.postJson("/ref-kinds", "{\"code\": \"site\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"拠点\"}}}"));
        okBody(api.putWithVersion("/ref-kinds/site", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"事業所\"}}}"));
        String item = writtenId(api.postJson("/ref-items", "{\"kind\": \"site\", \"code\": \"tokyo\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"東京\"}}}"));
        okBody(api.putWithVersion("/ref-items/" + item, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"東京本社\"}}}"));
        String definition = writtenId(api.postJson("/attribute-definitions",
                "{\"target\": \"PERSON\", \"name\": \"beds\", \"type\": \"NUMBER\"}"));
        okBody(api.putWithVersion("/attribute-definitions/" + definition, "{\"type\": \"NUMBER\"}"));
        String hierarchy = writtenId(api.postJson("/hierarchies", "{\"code\": \"project\", \"name\": \"P\"}"));
        okBody(api.putWithVersion("/hierarchies/" + hierarchy, "{\"name\": \"プロジェクト\"}"));
        String unit = writtenId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病院\"}}, \"validFrom\": \"2020-04-01\"}"));
        okBody(api.putWithVersion("/org-units/" + unit, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"本院\"}}, \"validFrom\": \"2024-04-01\"}"));
        JsonNode nurse = okBody(api.postJson("/staff", "{\"userId\": \"" + nurseUser + "\", \"orgUnitId\": \"" + unit
                + "\", \"validFrom\": \"2020-04-01\"}"));
        String periodOfService = nurse.get("periodOfService").get("id").asText();
        String assignment = nurse.get("assignment").get("id").asText();
        okBody(api.putWithVersion("/periods-of-service/" + periodOfService + "/terms",
                "{\"validFrom\": \"2021-04-01\", \"workPercent\": 80}"));
        okBody(api.putWithVersion("/assignments/" + assignment + "/details", "{\"validFrom\": \"2021-04-01\", \"displayOrder\": 1}"));
        okBody(api.putWithVersion("/assignments/" + assignment + "/details", "{\"validFrom\": \"2022-04-01\", \"displayOrder\": 2}"));
        String person = nurse.get("periodOfService").get("personId").asText();
        okBody(api.putWithVersion("/people/" + person, "{\"userId\": \"" + nurseUser + "\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"花子\"}}}"));
        String line = writtenId(api.postJson("/reporting-lines", "{\"assignmentId\": \"" + assignment
                + "\", \"managerUserId\": \"" + bossUser + "\", \"validFrom\": \"2021-04-01\"}"));
        okBody(api.putWithVersion("/reporting-lines/" + line + "/end", "{\"validTo\": \"2040-04-01\"}"));
        source.refItem("UNIT_ROLE", "approver", "承認者");
        String role = writtenId(api.postJson("/unit-roles", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \"" + unit + "\", \"role\": \"approver\", \"validFrom\": \"2020-04-01\"}"));
        okBody(api.putWithVersion("/unit-roles/" + role + "/end", "{\"validTo\": \"2040-04-01\"}"));
        source.refItem("QUALIFICATION", "license", "免許");
        String qualification = writtenId(api.postJson("/qualifications", "{\"personId\": \"" + person
                + "\", \"kind\": \"license\", \"validFrom\": \"2010-04-01\"}"));
        okBody(api.putWithVersion("/qualifications/" + qualification,
                "{\"kind\": \"license\", \"number\": \"9\", \"validFrom\": \"2010-04-01\"}"));
        String payroll = "{\"resourceType\": \"ORG_UNIT\", \"resourceId\": \"" + unit
                + "\", \"source\": \"payroll\", \"externalId\": \"%s\"}";
        okBody(api.putWithVersion("/external-ids", payroll.formatted("P-1")));
        okBody(api.putWithVersion("/external-ids", payroll.formatted("P-2")));
        String order = writtenId(api.postJson("/change-orders",
                "{\"title\": \"異動\", \"effectiveDate\": \"2026-04-01\"}"));
        okBody(api.postWithVersion("/change-orders/" + order + "/announce", ""));

        ObjectNode before = RealmExportIT.exportRealm(api);
        // The two IDs of another system wrote the unit twice more.
        assertEquals(List.of(2L, 2L, 2L, 2L, 4L, 2L, 2L, 3L, 2L, 2L, 2L, 2L, 2L),
                List.of(before.get("refKinds").get(0), entryWith(before.get("refItems"), "id", item),
                        entryWith(before.get("attributeDefinitions"), "id", definition),
                        entryWith(before.get("hierarchies"), "id", hierarchy),
                        entryWith(before.get("orgUnits"), "id", unit),
                        entryWith(before.get("people"), "id", person), entryWith(before.get("periodsOfService"), "id",
                        periodOfService), entryWith(before.get("assignments"), "assignmentId", assignment),
                        entryWith(before.get("reportingLines"), "id", line),
                        entryWith(before.get("unitRoles"), "id", role),
                        entryWith(before.get("qualifications"), "id", qualification),
                        entryWith(before.get("externalIds"), "source", "payroll"),
                        entryWith(before.get("changeOrders"), "id", order))
                        .stream().map(row -> row.get("version").asLong()).toList());

        TestRealm target = TestRealm.newRealm("versions-target");
        target.createUser("nurse");
        target.createUser("boss");
        source.removeRealm();
        okBody(target.api.postJson("/restore", JSON.writeValueAsString(before)));

        assertEquals(before, RealmExportIT.exportRealm(target.api));
        assertEquals(4, versionOf(target.api.sendGet("/org-units/" + unit)));
        assertEquals(3, versionOf(target.api.sendGet("/assignments/" + assignment)));
        assertEquals(2, versionOf(target.api.sendGet("/periods-of-service/" + periodOfService)));
        assertEquals(2, versionOf(target.api.sendGet("/ref-items/" + item)));
        assertEquals(2, versionOf(target.api.sendGet("/change-orders/" + order)));

        // An export from before the versions has none. Its resources start at 1.
        before.get("refKinds").forEach(kind -> ((ObjectNode) kind).remove("version"));
        before.get("assignments").forEach(rows -> ((ObjectNode) rows).remove("version"));
        okBody(target.api.postJson("/restore?replace=true", JSON.writeValueAsString(before)));
        assertEquals(1, entryWith(okBody(target.api.sendGet("/ref-kinds")), "code", "site").get("version").asLong());
        assertEquals(1, versionOf(target.api.sendGet("/assignments/" + assignment)));
        assertEquals(4, versionOf(target.api.sendGet("/org-units/" + unit)));
    }
}
