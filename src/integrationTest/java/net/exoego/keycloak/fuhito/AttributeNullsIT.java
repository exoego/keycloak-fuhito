package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.ImportIT.okBody;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A name with null in {@code attributes} has no value. Every write stores the attributes without it. The name still
 * needs a definition.
 */
class AttributeNullsIT {

    private static final String NAMES = "\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"%s\"}}";

    private static final Map<String, String> TABLES = new LinkedHashMap<>();

    static {
        TABLES.put("ORG_UNIT", "fuhito_org_unit_version");
        TABLES.put("PERSON", "fuhito_person");
        TABLES.put("PERIOD_OF_SERVICE_TERMS", "fuhito_period_of_service_terms");
        TABLES.put("ASSIGNMENT", "fuhito_assignment");
        TABLES.put("QUALIFICATION", "fuhito_qualification");
        TABLES.put("REF_ITEM", "fuhito_ref_item");
    }

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static void assertChanged(HttpResponse<String> response) {
        assertEquals(200, response.statusCode(), response.body());
    }

    private static String errorOf(HttpResponse<String> response) throws Exception {
        assertEquals(400, response.statusCode(), response.body());
        return Api.jsonBody(response).get("error").asText();
    }

    // The rows of the realm whose attributes have the name, also with null.
    private static String rowsWith(TestRealm realm, String target, String name) throws Exception {
        return KeycloakEnvironment.runSql("select count(*) from " + TABLES.get(target) + " where realm_id = '"
                + realm.realmId() + "' and cast(attributes as json) -> '" + name + "' is not null");
    }

    private static String attributesOf(String table, String id) throws Exception {
        return KeycloakEnvironment.runSql("select attributes from " + table + " where id = '" + id + "'");
    }

    private static Map<String, String> defineOnEachTarget(Api api, String name, String rest) throws Exception {
        Map<String, String> definitions = new LinkedHashMap<>();
        for (String target : TABLES.keySet()) {
            definitions.put(target, createdId(api.postJson("/attribute-definitions", "{\"target\": \"" + target
                    + "\", \"name\": \"" + name + "\", \"type\": \"STRING\"" + rest + "}")));
        }
        return definitions;
    }

    @Test
    void everyRestWriteStoresTheAttributesWithoutANameWithNull() throws Exception {
        TestRealm realm = TestRealm.withEmployer("attribute-nulls");
        Api api = realm.api;
        realm.refItem("QUALIFICATION", "license", "免許");
        Map<String, String> notes = defineOnEachTarget(api, "note", "");
        String note = "\"attributes\": {\"note\": null}";

        String person = createdId(api.postJson("/people", "{" + NAMES.formatted("山田 花子")
                + ", \"attributes\": {\"note\": \"a\"}}"));
        assertChanged(api.putWithVersion("/people/" + person, "{" + NAMES.formatted("山田 花子") + ", " + note + "}"));
        createdId(api.postJson("/people", "{" + NAMES.formatted("佐藤 次郎") + ", " + note + "}"));
        String user = realm.createUser("nurse");
        String periodOfService = createdId(api.postJson("/periods-of-service", "{\"userId\": \"" + user + "\", "
                + "\"validFrom\": \"2020-04-01\", " + note + "}"));
        assertChanged(api.putWithVersion("/periods-of-service/" + periodOfService + "/terms",
                "{\"validFrom\": \"2021-04-01\", " + "\"workPercent\": 80, " + note + "}"));
        String unit = createdId(api.postJson("/org-units", "{" + NAMES.formatted("京都支店")
                + ", \"validFrom\": \"2020-04-01\", " + note + "}"));
        assertChanged(api.putWithVersion("/org-units/" + unit, "{" + NAMES.formatted("京都支店")
                + ", \"validFrom\": \"2021-04-01\", " + note + "}"));
        String assignment = createdId(api.postJson("/assignments", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \"" + unit + "\", \"validFrom\": \"2021-04-01\", \"primary\": true, " + note
                + "}"));
        assertChanged(api.putWithVersion("/assignments/" + assignment + "/details", "{\"validFrom\": \"2022-04-01\", "
                + "\"head\": true, " + note + "}"));
        String qualification = createdId(api.postJson("/qualifications", "{\"userId\": \"" + user
                + "\", \"kind\": \"license\", \"validFrom\": \"2020-04-01\", " + note + "}"));
        assertChanged(api.putWithVersion("/qualifications/" + qualification, "{\"kind\": \"license\", "
                + "\"validFrom\": \"2020-04-01\", \"number\": \"1\", " + note + "}"));
        String item = createdId(api.postJson("/ref-items", "{\"kind\": \"QUALIFICATION\", \"code\": \"radiology\", "
                + NAMES.formatted("放射線") + ", " + note + "}"));
        assertChanged(api.putWithVersion("/ref-items/" + item, "{" + NAMES.formatted("放射線技師") + ", " + note + "}"));

        assertAll(TABLES.keySet().stream().map(target -> () -> assertEquals("0", rowsWith(realm, target, "note"),
                target)));
        // No row has the name, so a delete needs no clearValues.
        for (String target : TABLES.keySet()) {
            assertEquals(204, api.deleteWithVersion("/attribute-definitions/" + notes.get(target)).statusCode(),
                    target);
        }
    }

    @Test
    void aRequiredNameWithNullFailsEveryRestWrite() throws Exception {
        TestRealm realm = TestRealm.withEmployer("attribute-nulls-required");
        Api api = realm.api;
        String item = realm.refItem("QUALIFICATION", "license", "免許");
        String person = createdId(api.postJson("/people", "{" + NAMES.formatted("山田 花子") + "}"));
        String user = realm.createUser("nurse");
        String periodOfService = createdId(api.postJson("/periods-of-service", "{\"userId\": \"" + user + "\", "
                + "\"validFrom\": \"2020-04-01\"}"));
        String unit = createdId(api.postJson("/org-units", "{" + NAMES.formatted("京都支店")
                + ", \"validFrom\": \"2020-04-01\"}"));
        String assignment = createdId(api.postJson("/assignments", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \"" + unit + "\", \"validFrom\": \"2021-04-01\", \"primary\": true}"));
        String qualification = createdId(api.postJson("/qualifications", "{\"userId\": \"" + user
                + "\", \"kind\": \"license\", \"validFrom\": \"2020-04-01\"}"));
        defineOnEachTarget(api, "badge", ", \"required\": true, \"fillValue\": \"x\"");
        String badge = "\"attributes\": {\"badge\": null}";

        List<HttpResponse<String>> writes = List.of(
                api.postJson("/people", "{" + NAMES.formatted("佐藤 次郎") + ", " + badge + "}"),
                api.putWithVersion("/people/" + person, "{" + NAMES.formatted("山田 花子") + ", " + badge + "}"),
                api.putWithVersion("/periods-of-service/" + periodOfService + "/terms",
                "{\"validFrom\": \"2021-04-01\", "
                        + "\"workPercent\": 80, " + badge + "}"),
                api.postJson("/org-units", "{" + NAMES.formatted("大阪支店") + ", \"validFrom\": \"2020-04-01\", "
                        + badge + "}"),
                api.putWithVersion("/org-units/" + unit, "{" + NAMES.formatted("京都支店")
                        + ", \"validFrom\": \"2021-04-01\", " + badge + "}"),
                api.putWithVersion("/assignments/" + assignment + "/details", "{\"validFrom\": \"2022-04-01\", "
                        + "\"head\": true, " + badge + "}"),
                api.putWithVersion("/qualifications/" + qualification, "{\"kind\": \"license\", "
                        + "\"validFrom\": \"2020-04-01\", " + badge + "}"),
                api.postJson("/ref-items", "{\"kind\": \"QUALIFICATION\", \"code\": \"radiology\", "
                        + NAMES.formatted("放射線") + ", " + badge + "}"),
                api.putWithVersion("/ref-items/" + item, "{" + NAMES.formatted("免許") + ", " + badge + "}"));

        for (HttpResponse<String> write : writes) {
            assertEquals("attribute.required", errorOf(write), write.request().uri().toString());
        }
    }

    @Test
    void anImportAndARestWriteOfTheSameValuesStoreTheSameRow() throws Exception {
        TestRealm realm = TestRealm.newRealm("attribute-nulls-import");
        Api api = realm.api;
        realm.defineAttribute("PERSON", "note", "STRING");
        realm.defineAttribute("PERSON", "rank", "STRING");
        String attributes = "\"attributes\": {\"note\": null, \"rank\": \"a\"}";

        String written = createdId(api.postJson("/people", "{" + NAMES.formatted("山田 花子") + ", " + attributes + "}"));
        okBody(api.postJson("/imports", "{\"effectiveDate\": \"2026-04-01\", \"people\": [{\"externalId\": \"P1\", "
                + NAMES.formatted("佐藤 次郎") + ", " + attributes + "}]}"));
        String imported = KeycloakEnvironment.runSql("select id from fuhito_person where realm_id = '" + realm.realmId()
                + "' and id <> '" + written + "'");

        assertEquals("{\"rank\":\"a\"}", attributesOf("fuhito_person", written));
        assertEquals(attributesOf("fuhito_person", written), attributesOf("fuhito_person", imported));
    }

    // One resource of each kind. The second part goes into each row.
    private static final String ROWS = """
            {"effectiveDate": "2020-04-01",
             "refItems": [{"externalId": "L", "kind": "QUALIFICATION", "code": "license", %1$s%2$s}],
             "orgUnits": [{"externalId": "U", "validFrom": "2020-04-01", %1$s%2$s}],
             "people": [{"externalId": "P", %1$s%2$s}],
             "qualifications": [{"externalId": "Q", "personExternalId": "P", "kind": "license"%2$s}],
             "periodsOfService": [{"externalId": "E", "personExternalId": "P", "validFrom": "2020-04-01"%2$s}],
             "assignments": [{"externalId": "A", "periodOfServiceExternalId": "E", "orgUnitExternalId": "U",
               "validFrom": "2020-04-01"%2$s}]}
            """;

    @Test
    void aNameWithNoDefinitionFailsAlsoWithNullInARestWriteAndAnImport() throws Exception {
        TestRealm realm = TestRealm.withEmployer("attribute-nulls-unknown");
        Api api = realm.api;
        realm.defineAttribute("PERSON", "note", "STRING");
        String typo = ", \"attributes\": {\"typo\": null}";
        String names = NAMES.formatted("名");
        okBody(api.postJson("/imports", ROWS.formatted(names, "")));
        String person = Api.jsonBody(api.sendGet("/people")).get(0).get("id").asText();

        assertEquals("attribute.unknown", errorOf(api.postJson("/people", "{" + names + typo + "}")));
        assertEquals("attribute.unknown", errorOf(api.putWithVersion("/people/" + person, "{" + names + typo + "}")));
        // Each row changes nothing else, so only the check of its names finds the name.
        HttpResponse<String> stored = api.postJson("/imports", ROWS.formatted(names, typo));
        assertEquals(List.of("refItems", "orgUnits", "people", "qualifications", "periodsOfService", "assignments"),
                Api.jsonBody(stored).get("errors").findValuesAsText("list"), stored.body());
        assertEquals(List.of("attribute.unknown"), Api.jsonBody(stored).get("errors").findValuesAsText("error").stream()
                .distinct().toList(), stored.body());
        HttpResponse<String> added = api.postJson("/imports", "{\"effectiveDate\": \"2020-04-01\", \"people\": [{"
                + "\"externalId\": \"P2\", " + names + ", \"attributes\": {\"note\": null, \"typo\": null}}]}");
        assertEquals(400, added.statusCode(), added.body());
        assertEquals("attribute.unknown typo", Api.jsonBody(added).at("/errors/0/error").asText() + " "
                + Api.jsonBody(added).at("/errors/0/params/name").asText(), added.body());
        // A CSV file has a column for each name, and a column of a name with no definition fails the file.
        HttpResponse<String> csv = api.postBytes("/imports/csv/people?effectiveDate=2020-04-01",
                "text/csv; charset=UTF-8", "externalId,attributes.typo\nP,#CLEAR\n".getBytes(StandardCharsets.UTF_8));
        assertEquals("csv.bad_column", errorOf(csv));
        assertEquals("1", KeycloakEnvironment.runSql("select count(*) from fuhito_person where realm_id = '"
                + realm.realmId() + "'"));
    }

    // A write before the rule of null kept the name with null. Such a row has no value.
    @Test
    void aStoredNullBlocksNoDeleteAndAnExportAndARestoreLeaveItOut() throws Exception {
        TestRealm realm = TestRealm.newRealm("attribute-nulls-stored");
        Api api = realm.api;
        String note = createdId(api.postJson("/attribute-definitions", "{\"target\": \"PERSON\", \"name\": \"note\", "
                + "\"type\": \"STRING\"}"));
        String person = createdId(api.postJson("/people", "{" + NAMES.formatted("山田 花子")
                + ", \"attributes\": {\"note\": \"a\"}}"));
        KeycloakEnvironment.runSql("update fuhito_person set attributes = '{\"note\":null}' where id = '" + person
                + "'");

        assertEquals(204, api.deleteWithVersion("/attribute-definitions/" + note).statusCode());
        assertEquals(1, api.readVersion("/people/" + person));
        ObjectNode document = RealmExportIT.exportRealm(api);
        assertEquals("{}", document.get("people").get(0).get("attributes").toString(), document.toString());
        HttpResponse<String> restored = api.postJson("/restore?replace=true", document.toString());
        assertEquals(200, restored.statusCode(), restored.body());
        assertEquals("{}", attributesOf("fuhito_person", person));
    }
}
