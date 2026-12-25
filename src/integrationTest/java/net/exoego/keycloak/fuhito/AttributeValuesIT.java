package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.FixedValuesIT.outcomeOf;
import static net.exoego.keycloak.fuhito.ImportIT.okBody;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.runSql;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A write of a definition keeps the stored values valid. A new required attribute, or one that becomes required,
 * fills each row with no value, also a row of a past version. A delete removes the values first, or fails while
 * they are there.
 */
class AttributeValuesIT {

    private static final String NAMES = "\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"名\"}}";

    // One resource of each kind. The org unit, the terms of the period of service, and the assignment get a second
    // version in 2023.
    private static final String SETUP = """
            {"effectiveDate": "2020-04-01",
             "refItems": [{"externalId": "L", "kind": "QUALIFICATION", "code": "license", %1$s}],
             "orgUnits": [{"externalId": "U", "validFrom": "2020-04-01", %1$s}],
             "people": [{"externalId": "P", %1$s}],
             "qualifications": [{"externalId": "Q", "personExternalId": "P", "kind": "license"}],
             "periodsOfService": [{"externalId": "E", "personExternalId": "P", "validFrom": "2020-04-01",
               "workPercent": 80}],
             "assignments": [{"externalId": "A", "periodOfServiceExternalId": "E", "orgUnitExternalId": "U",
               "validFrom": "2020-04-01", "allocationPercent": 50}]}
            """.formatted(NAMES);

    private static final String LATER = """
            {"effectiveDate": "2023-04-01",
             "orgUnits": [{"externalId": "U", "names": {"ja": {"name": "新"}}}],
             "periodsOfService": [{"externalId": "E", "workPercent": 100}],
             "assignments": [{"externalId": "A", "allocationPercent": 100}]}
            """;

    /**
     * A kind of resource with attributes.
     *
     * @param target the target of a definition
     * @param table the table of the rows with attributes
     * @param resource the column of the table that names the resource
     * @param collection the first part of the path of the resource
     * @param idType the type of the resource for its IDs of other systems
     * @param externalId the ID of the resource of the setup in the system "import"
     * @param resourceType the type of the resource in the change log
     * @param rows the number of rows of the resource of the setup
     */
    private record Kind(String target, String table, String resource, String collection, String idType,
            String externalId, String resourceType, int rows) {
    }

    private static final List<Kind> KINDS = List.of(
            new Kind("ORG_UNIT", "fuhito_org_unit_version", "org_unit_id", "org-units", "ORG_UNIT", "U",
                    "FUHITO_ORG_UNIT", 2),
            new Kind("PERSON", "fuhito_person", "id", "people", "PERSON", "P", "FUHITO_PERSON", 1),
            new Kind("PERIOD_OF_SERVICE_TERMS", "fuhito_period_of_service_terms", "period_of_service_id",
                    "periods-of-service", "PERIOD_OF_SERVICE", "E", "FUHITO_PERIOD_OF_SERVICE", 2),
            new Kind("ASSIGNMENT", "fuhito_assignment", "assignment_id", "assignments", "ASSIGNMENT", "A",
                    "FUHITO_ASSIGNMENT", 2),
            new Kind("QUALIFICATION", "fuhito_qualification", "id", "qualifications", "QUALIFICATION", "Q",
                    "FUHITO_QUALIFICATION", 1),
            new Kind("REF_ITEM", "fuhito_ref_item", "id", "ref-items", "REF_ITEM", "L", "FUHITO_REF_ITEM", 1));

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static String createPerson(Api api, String attributes) throws Exception {
        return createdId(api.postJson("/people", "{" + NAMES + ", \"attributes\": " + attributes + "}"));
    }

    private static long countBySql(String sql) throws Exception {
        return Long.parseLong(runSql(sql));
    }

    private static String idOf(Api api, String type, String externalId) throws Exception {
        return okBody(api.sendGet("/external-ids/lookup?resourceType=" + type + "&source=import&externalId="
                + externalId))
                .get("resourceId").asText();
    }

    // The operation and the path of each entry of the change log of one resource.
    private static List<String> logOf(Api api, String resourceType, String id) throws Exception {
        List<String> entries = new ArrayList<>();
        okBody(api.sendGet("/change-log?resourceType=" + resourceType + "&resourceId=" + id))
                .forEach(entry -> entries.add(entry.get("operation").asText() + " " + entry.get("resourcePath")
                        .asText()));
        return entries;
    }

    @Test
    void eachKindOfResourceGetsTheValueInEveryVersionAndLosesItWithClearValues() throws Exception {
        TestRealm realm = TestRealm.withEmployer("attribute-values-kinds");
        Api api = realm.api;
        okBody(api.postJson("/imports", SETUP));
        okBody(api.postJson("/imports", LATER));
        String realmId = realm.realmId();

        for (Kind kind : KINDS) {
            String target = kind.target();
            String id = idOf(api, kind.idType(), kind.externalId());
            String path = "/" + kind.collection() + "/" + id;
            String rows = "from " + kind.table() + " where realm_id = '" + realmId + "'";
            assertEquals(kind.rows(), countBySql("select count(*) " + rows + " and " + kind.resource() + " = '" + id
                    + "'"), target);
            long all = countBySql("select count(*) " + rows);
            long resources = countBySql("select count(distinct " + kind.resource() + ") " + rows);
            long version = api.readVersion(path);
            long logged = api.readCount("/change-log/count?resourceType=" + kind.resourceType());
            String definition = "{\"target\": \"" + target + "\", \"name\": \"flag\", \"type\": \"BOOLEAN\", "
                    + "\"required\": true%s}";

            assertEquals("400 attribute.fill_value_required " + all,
                    outcomeOf(api.postJson("/attribute-definitions", definition.formatted("")), "count"), target);
            assertEquals(0, countBySql("select count(*) " + rows + " and attributes like '%\"flag\"%'"), target);
            String created = createdId(api.postJson("/attribute-definitions",
                    definition.formatted(", \"fillValue\": true")));
            assertEquals(all, countBySql("select count(*) " + rows + " and attributes like '%\"flag\":true%'"), target);
            assertEquals(version + 1, api.readVersion(path), target);
            assertEquals(logged + resources, api.readCount("/change-log/count?resourceType=" + kind.resourceType()),
                    target);
            assertEquals("UPDATE fuhito" + path, logOf(api, kind.resourceType(), id).getLast(), target);

            String delete = "/attribute-definitions/" + created;
            assertEquals("409 attribute.in_use " + all, outcomeOf(api.deleteWithVersion(delete), "count"), target);
            assertEquals(204, api.deleteWithVersion(delete + "?clearValues=true").statusCode(), target);
            assertEquals(0, countBySql("select count(*) " + rows + " and attributes like '%\"flag\"%'"), target);
            assertEquals(version + 2, api.readVersion(path), target);
            assertEquals(logged + 2 * resources, api.readCount("/change-log/count?resourceType=" + kind.resourceType()),
                    target);
            assertEquals(404, api.sendGet(delete).statusCode(), target);
        }
    }

    @Test
    void aFillKeepsTheOtherValuesAsTheyAreStoredAndAFailedFillWritesNothing() throws Exception {
        TestRealm realm = TestRealm.newRealm("attribute-values-text");
        Api api = realm.api;
        realm.defineAttribute("ORG_UNIT", "size", "NUMBER");
        realm.textList("ORG_UNIT", "tags");
        String unit = createdId(api.postJson("/org-units", "{" + NAMES + ", \"validFrom\": \"2020-04-01\", "
                + "\"attributes\": {\"size\": 1e300, \"tags\": [\"a\", \"b\\\"c\"]}}"));
        String rowOfUnit = "select attributes from fuhito_org_unit_version where org_unit_id = '" + unit + "'";
        String stored = runSql(rowOfUnit);
        ObjectNode before = RealmExportIT.exportRealm(api);
        long logged = api.readCount("/change-log/count");
        String beds = "{\"target\": \"ORG_UNIT\", \"name\": \"beds\", \"type\": \"%s\", \"required\": true, "
                + "\"fillValue\": %s}";

        assertEquals("400 attribute.fill_value_required 1", outcomeOf(api.postJson("/attribute-definitions",
                "{\"target\": \"ORG_UNIT\", \"name\": \"beds\", \"type\": \"NUMBER\", \"required\": true}"), "count"));
        assertEquals("400 attribute.bad_value beds", outcomeOf(api.postJson("/attribute-definitions",
                beds.formatted("NUMBER", "\"30\"")), "name"));
        assertEquals("400 invalid.blank fillValue", outcomeOf(api.postJson("/attribute-definitions",
                beds.formatted("STRING", "\" \"")), "field"));
        // The value alone fits in 64 KB, but not with the values that the row has.
        assertEquals("400 attribute.too_large", outcomeOf(api.postJson("/attribute-definitions",
                beds.formatted("STRING", "\"" + "x".repeat(65_500) + "\""))));
        assertEquals(before, RealmExportIT.exportRealm(api));
        assertEquals(logged, api.readCount("/change-log/count"));
        assertEquals(stored, runSql(rowOfUnit));

        createdId(api.postJson("/attribute-definitions", beds.formatted("NUMBER", "30")));
        assertEquals(stored.substring(0, stored.length() - 1) + ",\"beds\":30}", runSql(rowOfUnit));
        JsonNode read = okBody(api.sendGet("/org-units/" + unit));
        assertEquals(30, read.get("attributes").get("beds").asInt());
        assertEquals("b\"c", read.get("attributes").get("tags").get(1).asText());
        // A read of the unit is a body of a write.
        okBody(api.putJson("/org-units/" + unit, read.toString()));
    }

    @Test
    void aChangeToRequiredFillsOnlyTheRowsWithNoValue() throws Exception {
        TestRealm realm = TestRealm.newRealm("attribute-values-required");
        Api api = realm.api;
        realm.refItem("OCCUPATION", "nurse", "看護師");
        realm.refItem("OCCUPATION", "clerk", "事務");
        String jobs = createdId(api.postJson("/attribute-definitions", "{\"target\": \"PERSON\", \"name\": \"jobs\", "
                + "\"type\": \"REF_ITEM\", \"refKind\": \"OCCUPATION\", \"multiple\": true}"));
        String clerk = createPerson(api, "{\"jobs\": [\"clerk\"]}");
        String none = createPerson(api, "{}");
        // A row with null for the name has no value.
        runSql("update fuhito_person set attributes = '{\"jobs\":null}' where id = '" + none + "'");
        String path = "/attribute-definitions/" + jobs;

        assertEquals("400 attribute.fill_value_required 1",
                outcomeOf(api.putWithVersion(path, "{\"required\": true}"), "count"));
        for (String bad : List.of("\"nurse\"", "[\"driver\"]", "[1]", "{\"a\": \"nurse\"}")) {
            assertEquals("400 attribute.bad_value", outcomeOf(api.putWithVersion(path,
                    "{\"required\": true, \"fillValue\": " + bad + "}")), bad);
        }
        assertEquals("400 invalid.blank fillValue", outcomeOf(api.putWithVersion(path,
                "{\"required\": true, \"fillValue\": []}"), "field"));
        assertEquals("400 invalid.not_together fillValue required", outcomeOf(api.putWithVersion(path,
                "{\"required\": false, \"fillValue\": [\"nurse\"]}"), "field", "otherField"));
        assertEquals("400 invalid.not_together fillValue required", outcomeOf(api.postJson("/attribute-definitions",
                "{\"target\": \"PERSON\", \"name\": \"note\", \"type\": \"STRING\", \"fillValue\": \"a\"}"),
                "field", "otherField"));
        assertFalse(okBody(api.sendGet(path)).get("required").asBoolean());
        assertEquals(1, api.readVersion("/people/" + none));

        JsonNode changed = okBody(api.putWithVersion(path, "{\"required\": true, \"fillValue\": [\"nurse\"]}"));
        assertTrue(changed.get("required").asBoolean());
        assertFalse(changed.has("fillValue"), changed.toString());
        assertEquals("[\"clerk\"]", okBody(api.sendGet("/people/" + clerk)).get("attributes").get("jobs").toString());
        assertEquals("[\"nurse\"]", okBody(api.sendGet("/people/" + none)).get("attributes").get("jobs").toString());
        assertEquals("{\"jobs\":[\"nurse\"]}",
                runSql("select attributes from fuhito_person where id = '" + none + "'"));
        assertEquals(1, api.readVersion("/people/" + clerk));
        assertEquals(2, api.readVersion("/people/" + none));
        assertEquals(List.of("CREATE fuhito/people/" + clerk), logOf(api, "FUHITO_PERSON", clerk));
        assertEquals(List.of("CREATE fuhito/people/" + none, "UPDATE fuhito/people/" + none),
                logOf(api, "FUHITO_PERSON", none));

        // A read is a body of a write. Every row has a value, so nothing is filled.
        okBody(api.putJson(path, okBody(api.sendGet(path)).toString()));
        okBody(api.putWithVersion(path, "{\"required\": false}"));
        okBody(api.putWithVersion(path, "{\"required\": true, \"fillValue\": [\"clerk\"]}"));
        assertEquals(2, api.readVersion("/people/" + none));
        assertEquals("[\"nurse\"]", okBody(api.sendGet("/people/" + none)).get("attributes").get("jobs").toString());
        assertEquals(2, logOf(api, "FUHITO_PERSON", none).size());
        // A later write that leaves the attribute out is not filled.
        assertEquals("400 attribute.required", outcomeOf(api.postJson("/people", "{" + NAMES + "}")));
    }

    @Test
    void aDeleteCountsEveryRowWithAValueAndAReadIsABodyAfterTheClear() throws Exception {
        TestRealm realm = TestRealm.newRealm("attribute-values-delete");
        Api api = realm.api;
        String note = createdId(api.postJson("/attribute-definitions", "{\"target\": \"PERSON\", \"name\": \"note\", "
                + "\"type\": \"STRING\"}"));
        realm.defineAttribute("PERSON", "memo", "STRING");
        String noted = createPerson(api, "{\"memo\": \"y\", \"note\": \"x\"}");
        String other = createPerson(api, "{\"memo\": \"z\"}");
        // A write before the rule of null kept the name with null. Such a row has no value.
        String withNull = createPerson(api, "{\"memo\": \"w\"}");
        runSql("update fuhito_person set attributes = '{\"note\":null,\"memo\":\"w\"}' where id = '" + withNull + "'");
        String path = "/attribute-definitions/" + note;

        HttpResponse<String> inUse = api.deleteWithVersion(path);
        assertEquals("409 attribute.in_use 1 note PERSON", outcomeOf(inUse, "count", "name", "target"));
        assertEquals("PERSON の 1 行に属性「note」があります。先に値を消すか、clearValues=true で定義を削除してください。",
                Api.jsonBody(api.withAcceptLanguage("ja").deleteWithVersion(path)).get("message").asText());
        assertEquals("x", okBody(api.sendGet("/people/" + noted)).get("attributes").get("note").asText());

        assertEquals(204, api.deleteWithVersion(path + "?clearValues=true").statusCode());
        assertEquals("{\"memo\":\"y\"}", runSql("select attributes from fuhito_person where id = '" + noted + "'"));
        assertEquals("{\"note\":null,\"memo\":\"w\"}",
                runSql("select attributes from fuhito_person where id = '" + withNull + "'"));
        JsonNode read = okBody(api.sendGet("/people/" + noted));
        assertFalse(read.get("attributes").has("note"), read.toString());
        assertEquals(2, read.get("version").asLong());
        assertEquals(1, api.readVersion("/people/" + withNull));
        assertEquals(1, api.readVersion("/people/" + other));
        okBody(api.putJson("/people/" + noted, read.toString()));
        assertEquals("400 attribute.unknown", outcomeOf(api.postJson("/people", "{" + NAMES
                + ", \"attributes\": {\"note\": \"x\"}}")));
    }

    @Test
    void anImportFillsTheRowsAndAFailedImportWritesNothing() throws Exception {
        TestRealm realm = TestRealm.newRealm("attribute-values-import");
        Api api = realm.api;
        okBody(api.postJson("/imports", "{\"effectiveDate\": \"2020-04-01\", \"people\": [{\"externalId\": \"P1\", "
                + NAMES + "}, {\"externalId\": \"P2\", " + NAMES + "}]}"));
        String first = idOf(api, "PERSON", "P1");
        String second = idOf(api, "PERSON", "P2");
        ObjectNode before = RealmExportIT.exportRealm(api);
        long logged = api.readCount("/change-log/count");
        String document = """
                {"effectiveDate": "2020-04-01", "dryRun": %s,
                 "attributeDefinitions": [{"externalId": "D", "target": "PERSON", "name": "beds", "type": "NUMBER",
                   "required": true%s}],
                 "people": [%s]}""";

        HttpResponse<String> missing = api.postJson("/imports", document.formatted(false, "", ""));
        assertEquals(400, missing.statusCode(), missing.body());
        assertEquals(List.of("attribute.fill_value_required"), Api.jsonBody(missing).findValuesAsText("error"));
        // A later row fails, so the fill is undone too.
        HttpResponse<String> failed = api.postJson("/imports", document.formatted(false, ", \"fillValue\": 3",
                "{\"externalId\": \"P3\", " + NAMES + "}"));
        assertEquals(400, failed.statusCode(), failed.body());
        assertEquals(List.of("attribute.required"), Api.jsonBody(failed).findValuesAsText("error"));
        okBody(api.postJson("/imports", document.formatted(true, ", \"fillValue\": 3", "")));
        assertEquals(before, RealmExportIT.exportRealm(api));
        assertEquals(logged, api.readCount("/change-log/count"));

        okBody(api.postJson("/imports", document.formatted(false, ", \"fillValue\": 3",
                "{\"externalId\": \"P2\", \"attributes\": {\"beds\": 5}}")));
        assertEquals(3, okBody(api.sendGet("/people/" + first)).get("attributes").get("beds").asInt());
        assertEquals(5, okBody(api.sendGet("/people/" + second)).get("attributes").get("beds").asInt());
        // The fill and the row of the person are one write of the import, so the version counts up once.
        assertEquals(2, api.readVersion("/people/" + first));
        assertEquals(2, api.readVersion("/people/" + second));
        assertEquals(List.of("CREATE fuhito/people/" + second, "UPDATE fuhito/people/" + second,
                "UPDATE fuhito/people/" + second), logOf(api, "FUHITO_PERSON", second));

        HttpResponse<String> retyped = api.postJson("/imports", "{\"effectiveDate\": \"2020-04-01\", "
                + "\"attributeDefinitions\": [{\"externalId\": \"D\", \"type\": \"STRING\"}]}");
        assertEquals(400, retyped.statusCode(), retyped.body());
        assertEquals(List.of("import.value_fixed"), Api.jsonBody(retyped).findValuesAsText("error"));

        HttpResponse<String> csv = api.postBytes("/imports/csv/attribute-definitions?effectiveDate=2020-04-01",
                "text/csv; charset=UTF-8", """
                        externalId,target,name,type,multiple,required,fillValue
                        T,PERSON,tags,NUMBER,true,true,1|2.50
                        """.getBytes(StandardCharsets.UTF_8));
        assertEquals(200, csv.statusCode(), csv.body());
        assertEquals("[1,2.5]", okBody(api.sendGet("/people/" + first)).get("attributes").get("tags").toString());
        assertEquals(3, api.readVersion("/people/" + first));
    }
}
