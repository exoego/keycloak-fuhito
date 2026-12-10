package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreIds.uuid;
import static net.exoego.keycloak.fuhito.ImportIT.ok;
import static net.exoego.keycloak.fuhito.ImportIT.rows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

// The import, the export, and the restore of periods of service by an employer outside the realm. PeriodsOfServiceIT
// has the writes and the reads of such periods of service, and CsvImportIT has their CSV files.
class ExternalEmployerIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void anImportNamesAnAgencyAndCannotChangeIt() throws Exception {
        TestRealm realm = TestRealm.create("import-agency");
        Api api = realm.api;
        String sato = realm.user("sato");
        realm.user("suzuki");
        String document = """
                {"effectiveDate": "2026-04-01", "source": "sheet",
                 "refItems": [
                   {"externalId": "UNIT_TYPE.company", "kind": "UNIT_TYPE", "code": "company", "primaryLanguage": "ja", "names": {"ja": {"name": "会社"}}, "legalEntity": true},
                   {"externalId": "AGENCY.staffing", "kind": "EXTERNAL_EMPLOYER", "code": "staffing", "primaryLanguage": "ja", "names": {"ja": {"name": "Yスタッフ"}}},
                   {"externalId": "AGENCY.contracting", "kind": "EXTERNAL_EMPLOYER", "code": "contracting", "primaryLanguage": "ja", "names": {"ja": {"name": "Z請負"}}}
                 ],
                 "orgUnits": [
                   {"externalId": "X", "primaryLanguage": "ja", "names": {"ja": {"name": "医療法人X会"}}, "unitType": "company"},
                   {"externalId": "Y", "primaryLanguage": "ja", "names": {"ja": {"name": "株式会社Yサービス"}}, "unitType": "company"}
                 ],
                 "periodsOfService": [
                   {"externalId": "E1", "username": "sato", "staffNumber": "1001", "externalEmployer": "staffing"},
                   {"externalId": "E2", "username": "suzuki", "staffNumber": "1001", "employerExternalId": "X"}
                 ],
                 "assignments": [
                   {"externalId": "A1", "periodOfServiceExternalId": "E1", "orgUnitExternalId": "Y", "primary": true}
                 ]}
                """;

        JsonNode first = ok(api.post("/imports", document));

        assertEquals(2, first.get("counts").get("periodsOfService").get("created").asInt());
        JsonNode ofSato = Api.json(api.get("/users/" + sato + "/history")).get("periodsOfService").get(0);
        assertEquals("staffing", ofSato.get("externalEmployer").asText());
        assertFalse(ofSato.has("employerId"));
        assertFalse(Api.json(api.get("/users/" + sato + "/assignments?asOf=2026-04-01")).get(0).get("seconded")
                .asBoolean());

        // The same document changes nothing, also when the agency takes no new periods of service.
        JsonNode again = ok(api.post("/imports", document.replace("\"names\": {\"ja\": {\"name\": \"Yスタッフ\"}}",
                "\"names\": {\"ja\": {\"name\": \"Yスタッフ\"}}, \"active\": false")));
        assertEquals(2, again.get("counts").get("periodsOfService").get("unchanged").asInt());

        HttpResponse<String> bad = api.post("/imports", """
                {"effectiveDate": "2026-04-01", "source": "sheet",
                 "periodsOfService": [
                   {"externalId": "E1", "username": "sato", "externalEmployer": "contracting"},
                   {"externalId": "E2", "username": "suzuki", "externalEmployer": "staffing"},
                   {"externalId": "E3", "username": "sato", "validFrom": "2027-04-01", "externalEmployer": "staffing"},
                   {"externalId": "E4", "username": "sato", "validFrom": "2027-04-01", "externalEmployer": "nope"},
                   {"externalId": "E5", "username": "sato", "validFrom": "2027-04-01", "externalEmployer": "contracting",
                    "employerExternalId": "X"}
                 ]}
                """);
        assertEquals(400, bad.statusCode(), bad.body());
        assertEquals(List.of("import.employer_mismatch", "import.employer_mismatch",
                "period_of_service.external_employer_inactive", "period_of_service.external_employer_unknown",
                "period_of_service.employer_twice"), Api.json(bad).get("errors").findValuesAsText("error"));
        assertEquals("2", rows(realm, "fuhito_period_of_service"));
    }

    // The source realm is removed before the restore, with its period of service by the agency.
    @Test
    void anExportWithAnAgencyLoadsIntoAnEmptyRealmAndGivesTheSameExportAgain() throws Exception {
        TestRealm source = TestRealm.withEmployer("export-agency");
        String sato = source.user("sato");
        String agency = source.refItem("EXTERNAL_EMPLOYER", "staffing", "Yスタッフ");
        String dispatched = Api.json(source.api.post("/periods-of-service", "{\"userId\": \"" + sato
                + "\", \"externalEmployer\": \"staffing\", \"staffNumber\": \"S-1\", \"validFrom\": \"2021-04-01\"}"))
                .get("id").asText();
        String direct = Api.json(source.api.post("/periods-of-service", "{\"userId\": \"" + sato
                + "\", \"validFrom\": \"2024-04-01\"}")).get("id").asText();

        ObjectNode first = RealmExportIT.export(source.api);
        JsonNode periodsOfService = first.get("periodsOfService");
        assertEquals(2, periodsOfService.size(), periodsOfService.toString());
        assertEquals(List.of(agency), periodsOfService.findValuesAsText("externalEmployerId"));
        assertEquals(1, periodsOfService.findValuesAsText("employerId").size(), periodsOfService.toString());
        assertFalse(Api.json(source.api.get("/periods-of-service/" + direct)).has("externalEmployer"));

        TestRealm target = TestRealm.create("export-agency-target");
        target.user("sato");
        source.remove();
        HttpResponse<String> restored = target.api.post("/restore", JSON.writeValueAsString(first));

        assertEquals(200, restored.statusCode(), restored.body());
        assertEquals(first, RealmExportIT.export(target.api));
        JsonNode read = Api.json(target.api.get("/periods-of-service/" + dispatched));
        assertEquals("staffing", read.get("externalEmployer").asText());
        assertFalse(read.has("employerId"));
        assertEquals(List.of(dispatched), Api.json(target.api.get("/periods-of-service?externalEmployer=staffing"))
                .findValuesAsText("id"));
    }

    @Test
    void aRestoreNeedsTheExternalEmployerInTheExportAndNoLegalEntityBesideIt() throws Exception {
        TestRealm target = TestRealm.create("export-agency-check");
        ObjectNode document = JSON.createObjectNode().put("format", "fuhito.export.v1");
        document.putArray("people").addObject().put("id", uuid("p-9")).putObject("attributes");
        ObjectNode periodOfService = document.putArray("periodsOfService").addObject().put("id", uuid("e-9"))
                .put("employmentId", uuid("m-9")).put("personId", uuid("p-9")).put("externalEmployerId", uuid("r-9"))
                .put("validFrom", "2020-04-01");

        HttpResponse<String> unknown = target.api.post("/restore", JSON.writeValueAsString(document));
        assertEquals(400, unknown.statusCode(), unknown.body());
        assertEquals("restore.reference_unknown", Api.json(unknown).get("error").asText());
        assertEquals("externalEmployerId", Api.json(unknown).get("params").get("field").asText());

        document.putArray("refItems").addObject().put("id", uuid("r-9")).put("kind", "EXTERNAL_EMPLOYER")
                .put("code", "agency").putObject("attributes");
        ObjectNode unit = document.putArray("orgUnits").addObject().put("id", uuid("u-9"));
        unit.putArray("parents");
        unit.putArray("successors");
        periodOfService.put("employerId", uuid("u-9"));
        HttpResponse<String> twice = target.api.post("/restore", JSON.writeValueAsString(document));
        assertEquals(400, twice.statusCode(), twice.body());
        assertEquals("restore.bad_value", Api.json(twice).get("error").asText());
        assertEquals(JSON.valueToTree(Map.of("list", "periods-of-service", "id", uuid("e-9"), "field",
                "externalEmployerId", "rule", "period_of_service.employer_twice")), Api.json(twice).get("params"));
        assertEquals(0, Api.json(target.api.get("/export/periods-of-service")).size());
    }
}
