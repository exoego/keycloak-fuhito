package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A restore takes a version that a write can count up, and a count-up of the largest long fails.
 */
class VersionLimitsIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static JsonNode okBody(HttpResponse<String> response) throws Exception {
        assertTrue(response.statusCode() < 300, response.statusCode() + " " + response.body());
        return Api.jsonBody(response);
    }

    private static long versionOf(HttpResponse<String> response) throws Exception {
        return okBody(response).get("version").asLong();
    }

    private static RestoreRulesIT.Case badVersion(String list, String id, String pointer, String version) {
        return RestoreRulesIT.breakingRule(list, id, "version", null, RestoreRulesIT.changeAt(pointer,
                "{\"version\": " + version
                + "}"));
    }

    // A write gives 1 to a new resource and counts it up by one. A client in JavaScript reads every version up to
    // 9007199254740991 exactly.
    @Test
    void aRestoreTakesAVersionFromOneTo9007199254740991() throws Exception {
        RestoreRulesIT.assertEachBreaks("versions-range", List.of(
                badVersion("hierarchies", "h-1", "/hierarchies/0", "0"),
                badVersion("hierarchies", "h-1", "/hierarchies/0", "-1"),
                badVersion("hierarchies", "h-1", "/hierarchies/0", "9007199254740992"),
                badVersion("hierarchies", "h-1", "/hierarchies/0", "9223372036854775807"),
                badVersion("ref-kinds", "k-1", "/refKinds/0", "0"),
                badVersion("ref-items", "role-1", "/refItems/0", "9007199254740992"),
                badVersion("attribute-definitions", "d-1", "/attributeDefinitions/0", "0"),
                badVersion("org-units", "u-1", "/orgUnits/0", "0"),
                badVersion("people", "p-1", "/people/0", "0"),
                badVersion("periods-of-service", "e-1", "/periodsOfService/0", "0"),
                badVersion("assignments", "a-1", "/assignments/0", "0"),
                badVersion("unit-roles", "ur-1", "/unitRoles/0", "0"),
                badVersion("external-ids", "x-1", "/externalIds/0", "0"),
                badVersion("change-orders", "o-1", "/changeOrders/0", "0")));

        TestRealm target = RestoreKeysIT.targetRealm("versions-limits");
        try {
            ObjectNode document = RestoreKeysIT.baseDocument();
            RestoreKeysIT.changeAt(document, "/hierarchies/0", "{\"version\": 9007199254740991}");
            RestoreKeysIT.changeAt(document, "/people/0", "{\"version\": 1}");
            okBody(target.api.postJson("/restore", JSON.writeValueAsString(document)));
            String hierarchy = "/hierarchies/" + RestoreIds.uuidOf("h-1");
            assertEquals(List.of(9007199254740991L, 1L), List.of(versionOf(target.api.sendGet(hierarchy)),
                    versionOf(target.api.sendGet("/people/" + RestoreIds.uuidOf("p-1")))));
            assertEquals(9007199254740992L, versionOf(target.api.putJson(hierarchy,
                    "{\"code\": \"project\", \"name\": \"Race\", \"version\": 9007199254740991}")));
        } finally {
            target.removeRealm();
        }
    }

    // No write gives such a version. A version that wraps around would be one that a write gave long before.
    @Test
    void aVersionAtTheLargestLongFailsToCountUpAndNothingIsWritten() throws Exception {
        TestRealm realm = TestRealm.withEmployer("versions-largest");
        Api api = realm.api;
        String hierarchy = okBody(api.postJson("/hierarchies", "{\"code\": \"project\", \"name\": \"P\"}")).get("id")
                .asText();
        String unit = okBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": "
                + "\"病院\"}}, \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        String assignment = okBody(api.postJson("/staff",
                "{\"userId\": \"" + realm.createUser("nurse") + "\", \"orgUnitId\": \""
                + unit + "\", \"validFrom\": \"2020-04-01\"}")).get("assignment").get("id").asText();
        String payroll = "{\"resourceType\": \"ORG_UNIT\", \"resourceId\": \"" + unit
                + "\", \"source\": \"payroll\", \"externalId\": \"%s\"}";
        okBody(api.putWithVersion("/external-ids", payroll.formatted("P-1")));
        KeycloakEnvironment.runSql("update fuhito_hierarchy set version = " + Long.MAX_VALUE + " where id = '"
                + hierarchy + "'");
        KeycloakEnvironment.runSql("update fuhito_assignment_version set version = " + Long.MAX_VALUE
                + " where id = '" + assignment + "'");
        KeycloakEnvironment.runSql("update fuhito_external_id set version = " + Long.MAX_VALUE
                + " where resource_id = '" + unit + "' and source = 'payroll'");
        ObjectNode before = RealmExportIT.exportRealm(api);

        List<Integer> statuses = List.of(
                api.putJson("/hierarchies/" + hierarchy, "{\"code\": \"project\", \"name\": \"Q\", \"version\": "
                        + Long.MAX_VALUE + "}").statusCode(),
                api.putWithVersion("/assignments/" + assignment + "/details",
                        "{\"validFrom\": \"2021-04-01\", \"displayOrder\": 1}").statusCode(),
                api.putWithVersion("/external-ids", payroll.formatted("P-2")).statusCode());

        assertEquals(List.of(500, 500, 500), statuses);
        assertEquals(before, RealmExportIT.exportRealm(api));
        assertEquals(Long.MAX_VALUE, versionOf(api.sendGet("/hierarchies/" + hierarchy)));
    }
}
