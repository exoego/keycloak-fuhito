package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A hospital that groups its clinical departments under a new division on 2027-04-01.
 */
class ReorganizationIT {

    private static TestRealm realm;
    private static Api api;
    private static String hospital;
    private static String medicine;
    private static String surgery;
    private static String oldOffice;

    @BeforeAll
    static void createTheHospital() throws Exception {
        realm = TestRealm.newRealm("reorganization");
        api = realm.api;
        hospital = createUnit("X病院", null, 0);
        medicine = createUnit("内科", hospital, 1);
        surgery = createUnit("外科", hospital, 2);
        oldOffice = createUnit("旧事務室", hospital, 3);
    }

    private static String createUnit(String name, String parentId, int displayOrder) throws Exception {
        String parent = parentId == null ? "" : ", \"parentId\": \"" + parentId + "\"";
        HttpResponse<String> response = api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name + "\"}}" + parent
                + ", \"displayOrder\": " + displayOrder + ", \"validFrom\": \"2026-04-01\"}");
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static List<String> unitNamesOn(String asOf) throws Exception {
        return Api.namesOf(api.unitsInTreeOrder("asOf=" + asOf));
    }

    @Test
    void aMergerLinksTheOldUnitsToTheNewOne() throws Exception {
        Api own = TestRealm.newRealm("succession").api;
        String root = Api.jsonBody(own.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Y病院\"}}, \"validFrom\": \"2026-04-01\"}"))
                .get("id").asText();
        String east = Api.jsonBody(own.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"東病棟\"}}, \"parentId\": \"" + root
                + "\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();
        String west = Api.jsonBody(own.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"西病棟\"}}, \"parentId\": \"" + root
                + "\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();

        // A failed step writes no link.
        HttpResponse<String> bad = own.postWithVersion("/reorganizations", """
                {"effectiveDate": "2027-04-01", "steps": [
                  {"op": "create", "ref": "merged", "primaryLanguage": "ja", "names": {"ja": {"name": "中央病棟"}}, "parentId": "%s"},
                  {"op": "succeed", "id": "%s", "successorRefs": ["merged"]},
                  {"op": "succeed", "id": "%s"}
                ]}
                """.formatted(root, east, west));
        assertEquals(400, bad.statusCode(), bad.body());
        assertEquals("invalid.required", Api.jsonBody(bad).get("error").asText());
        assertEquals("2", Api.jsonBody(bad).get("params").get("step").asText());
        assertEquals(0, Api.jsonBody(own.sendGet("/org-units/" + east + "/succession")).get("successors").size());

        HttpResponse<String> response = own.postWithVersion("/reorganizations", """
                {"effectiveDate": "2027-04-01", "steps": [
                  {"op": "create", "ref": "merged", "primaryLanguage": "ja", "names": {"ja": {"name": "中央病棟"}}, "parentId": "%s"},
                  {"op": "succeed", "id": "%s", "successorRefs": ["merged"]},
                  {"op": "succeed", "id": "%s", "successorRefs": ["merged"]}
                ]}
                """.formatted(root, east, west));

        assertEquals(200, response.statusCode(), response.body());
        JsonNode results = Api.jsonBody(response).get("results");
        String merged = results.get(0).get("unit").get("id").asText();
        assertEquals(List.of("create", "succeed", "succeed"), results.findValuesAsText("op"));
        assertEquals(1, results.get(1).get("successorIds").size());
        assertEquals(merged, results.get(1).get("successorIds").get(0).asText());
        assertEquals("2027-04-01", results.get(1).get("unit").get("validTo").asText());
        assertEquals(List.of("Y病院", "中央病棟"), Api.namesOf(own.unitsInTreeOrder("asOf=2027-04-01")));

        JsonNode ofMerged = Api.jsonBody(own.sendGet("/org-units/" + merged + "/succession"));
        // Links of one date come in the order of their IDs.
        assertEquals(List.of(east, west).stream().sorted().toList(),
                ofMerged.get("predecessors").findValuesAsText("orgUnitId"));
        assertEquals(List.of("2027-04-01", "2027-04-01"), ofMerged.get("predecessors").findValuesAsText("effectiveDate"));
        assertEquals(0, ofMerged.get("successors").size());
        assertEquals(List.of(merged),
                Api.jsonBody(own.sendGet("/org-units/" + west + "/succession")).get("successors").findValuesAsText("orgUnitId"));
        assertEquals(List.of("fuhito/org-units/" + east, "fuhito/org-units/" + east + "/end",
                "fuhito/org-units/" + east + "/succession"), Api.jsonBody(own.sendGet(
                "/change-log?resourceType=FUHITO_ORG_UNIT&resourceId=" + east)).findValuesAsText("resourcePath"));
        assertEquals(404, own.sendGet("/org-units/nope/succession").statusCode());
    }

    @Test
    void appliesAReorganizationUnderAChangeOrder() throws Exception {
        String order = Api.jsonBody(api.postJson("/change-orders",
                "{\"title\": \"2027年度組織改編\", \"kind\": \"reorganization\", \"effectiveDate\": \"2027-04-01\"}")).get("id").asText();

        HttpResponse<String> response = api.postWithVersion("/reorganizations?changeOrder=" + order, """
                {"effectiveDate": "2027-04-01", "steps": [
                  {"op": "change", "id": "%s", "primaryLanguage": "ja", "names": {"ja": {"name": "X総合病院"}}},
                  {"op": "create", "ref": "clinical", "primaryLanguage": "ja", "names": {"ja": {"name": "診療部"}}, "parentId": "%s", "displayOrder": 1},
                  {"op": "move", "id": "%s", "parentRef": "clinical"},
                  {"op": "move", "id": "%s", "parentRef": "clinical"},
                  {"op": "end", "id": "%s"}
                ]}
                """.formatted(hospital, hospital, medicine, surgery, oldOffice));

        assertEquals(200, response.statusCode(), response.body());
        JsonNode results = Api.jsonBody(response).get("results");
        assertEquals(List.of("change", "create", "move", "move", "end"), results.findValuesAsText("op"));
        String clinical = results.get(1).get("unit").get("id").asText();
        assertEquals(clinical, results.get(2).get("unit").get("parentId").asText());
        assertEquals("2027-04-01", results.get(4).get("unit").get("validTo").asText());

        assertEquals(List.of("X病院", "内科", "外科", "旧事務室"), unitNamesOn("2027-03-31"));
        assertEquals(List.of("X総合病院", "診療部", "内科", "外科"), unitNamesOn("2027-04-01"));
        assertEquals(List.of("X総合病院", "診療部", "内科"),
                Api.namesOf(Api.jsonBody(api.sendGet("/org-units/" + medicine + "/path?asOf=2027-04-01"))));

        JsonNode changes = Api.jsonBody(api.sendGet("/change-orders/" + order + "/changes"));
        assertEquals(List.of(hospital, clinical, medicine, surgery, oldOffice), changes.findValuesAsText("resourceId"));
        assertEquals(List.of("UPDATE", "CREATE", "UPDATE", "UPDATE", "UPDATE"), changes.findValuesAsText("operation"));
        assertEquals("fuhito/org-units/" + medicine + "/parent", changes.get(2).get("resourcePath").asText());
        assertEquals("fuhito/org-units/" + oldOffice + "/end", changes.get(4).get("resourcePath").asText());
    }

    @Test
    void aFailedStepWritesNothing() throws Exception {
        TestRealm scratch = TestRealm.newRealm("reorganization-failed");
        String root = Api.jsonBody(scratch.api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Root\"}}, \"validFrom\": \"2026-04-01\"}")).get("id").asText();
        String child = Api.jsonBody(scratch.api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Child\"}}, \"parentId\": \"" + root + "\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();
        String before = scratch.api.unitsInTreeOrder("asOf=2030-01-01").toString();
        String rows = "select count(*) from fuhito_org_unit_version where realm_id = '" + scratch.realmId() + "'";
        String logRows = "select count(*) from fuhito_change_log where realm_id = '" + scratch.realmId() + "'";
        assertEquals("2", KeycloakEnvironment.runSql(rows));
        assertEquals("2", KeycloakEnvironment.runSql(logRows));

        // The last step fails, because the root still has a child.
        HttpResponse<String> response = scratch.api.postWithVersion("/reorganizations", """
                {"effectiveDate": "2027-04-01", "steps": [
                  {"op": "change", "id": "%s", "primaryLanguage": "ja", "names": {"ja": {"name": "Renamed"}}},
                  {"op": "create", "ref": "new", "primaryLanguage": "ja", "names": {"ja": {"name": "New"}}},
                  {"op": "end", "id": "%s"}
                ]}
                """.formatted(child, root));

        assertEquals(409, response.statusCode(), response.body());
        JsonNode error = Api.jsonBody(response);
        assertEquals("org_unit.has_children", error.get("error").asText());
        assertEquals("2", error.get("params").get("step").asText());
        assertEquals(before, scratch.api.unitsInTreeOrder("asOf=2030-01-01").toString());
        assertEquals("2", KeycloakEnvironment.runSql(rows));
        assertEquals("2", KeycloakEnvironment.runSql(logRows));
    }

    @Test
    void aStepOfAStoredUnitNamesItsVersion() throws Exception {
        Api own = TestRealm.newRealm("reorganization-versions").api;
        String root = Api.jsonBody(own.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Root\"}}, \"validFrom\": \"2026-04-01\"}"))
                .get("id").asText();
        String steps = """
                {"effectiveDate": "2027-04-01", "steps": [
                  {"op": "create", "ref": "new", "primaryLanguage": "ja", "names": {"ja": {"name": "New"}}},
                  {"op": "change", "id": "%s", "primaryLanguage": "ja", "names": {"ja": {"name": "Renamed"}}%s},
                  {"op": "move", "unitRef": "new", "parentId": "%s"}
                ]}""";

        HttpResponse<String> none = own.postJson("/reorganizations", steps.formatted(root, "", root));
        assertEquals(400, none.statusCode(), none.body());
        assertEquals("version.required", Api.jsonBody(none).get("error").asText());
        assertEquals("1", Api.jsonBody(none).get("params").get("step").asText());
        HttpResponse<String> old = own.postJson("/reorganizations", steps.formatted(root, ", \"version\": 2", root));
        assertEquals(409, old.statusCode(), old.body());
        assertEquals("version.conflict", Api.jsonBody(old).get("error").asText());
        assertEquals("1", Api.jsonBody(old).get("params").get("version").asText());
        assertEquals("1", Api.jsonBody(old).get("params").get("step").asText());
        assertEquals(List.of("Root"), Api.namesOf(own.unitsInTreeOrder("asOf=2027-04-01")));

        // A unit of a create step of the same request needs no version.
        HttpResponse<String> done = own.postJson("/reorganizations", steps.formatted(root, ", \"version\": 1", root));
        assertEquals(200, done.statusCode(), done.body());
        assertEquals(List.of("Renamed", "New"), Api.namesOf(own.unitsInTreeOrder("asOf=2027-04-01")));
        assertEquals(2, Api.jsonBody(own.sendGet("/org-units/" + root + "/history")).get("version").asLong());
    }

    @Test
    void rejectsBadRequests() throws Exception {
        assertEquals(400, api.postWithVersion("/reorganizations", "{\"steps\": [{\"op\": \"end\", \"id\": \"" + oldOffice + "\"}]}").statusCode());
        HttpResponse<String> noSteps = api.postJson("/reorganizations", "{\"effectiveDate\": \"2027-04-01\", \"steps\": []}");
        assertEquals(400, noSteps.statusCode(), noSteps.body());
        assertEquals("invalid.blank", Api.jsonBody(noSteps).get("error").asText());
        assertEquals("steps", Api.jsonBody(noSteps).get("params").get("field").asText());
        for (String field : List.of("successorIds", "successorRefs")) {
            HttpResponse<String> noSuccessors = api.postWithVersion("/reorganizations", "{\"effectiveDate\": "
                    + "\"2028-04-01\", \"steps\": [{\"op\": \"succeed\", \"id\": \"" + oldOffice + "\", \"" + field
                    + "\": []}]}");
            assertEquals(400, noSuccessors.statusCode(), noSuccessors.body());
            JsonNode error = Api.jsonBody(noSuccessors);
            assertEquals("invalid.blank", error.get("error").asText());
            assertEquals(field, error.get("params").get("field").asText());
            assertEquals("0", error.get("params").get("step").asText());
        }
        HttpResponse<String> badRef = api.postJson("/reorganizations",
                "{\"effectiveDate\": \"2028-04-01\", \"steps\": [{\"op\": \"create\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"x\"}}, \"parentRef\": \"nope\"}]}");
        assertEquals(400, badRef.statusCode());
        assertEquals("reorganization.ref_unknown", Api.jsonBody(badRef).get("error").asText());
        HttpResponse<String> badOp = api.postWithVersion("/reorganizations",
                "{\"effectiveDate\": \"2028-04-01\", \"steps\": [{\"op\": \"merge\", \"id\": \"" + medicine + "\"}]}");
        assertEquals("invalid.choice", Api.jsonBody(badOp).get("error").asText());
    }
}
