package net.exoego.keycloak.fuhito;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.ImportIT.okBody;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A number that a field does not keep as sent fails with an error that names the field, and nothing is written. A
 * number of a free attribute must be one that a double gives back as the same number. A number that a field keeps is
 * stored as sent.
 */
class ExactNumbersIT {

    // Reads and writes the numbers of a body as they are written.
    private static final ObjectMapper EXACT = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
            .build();

    // A double gives back another number for each of these.
    private static final List<String> CHANGED = List.of("1e400", "-1e400", "1e-400", "50.000000000000001",
            "9007199254740993", "12345678901234567890");

    // A double gives back each of these, from the largest and the smallest one.
    private static final List<String> KEPT = List.of("1.7976931348623157e308", "-1.7976931348623157e308",
            "4.9e-324", "9007199254740992", "-9007199254740992", "0.1", "123456789012345.6",
            "100000000000000000000");

    // Jackson cannot read this number as a decimal.
    private static final String UNREADABLE = "1e9999999999";

    private static final String NAMES = "\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"甲\"}}";

    private static final String SETUP = """
            {"effectiveDate": "2026-04-01",
             "orgUnits": [
               {"externalId": "H", "primaryLanguage": "ja", "names": {"ja": {"name": "病院"}}, "validFrom": "2020-04-01"},
               {"externalId": "W", "primaryLanguage": "ja", "names": {"ja": {"name": "病棟"}},
                "parentExternalId": "H", "validFrom": "2020-04-01"}],
             "people": [{"externalId": "P1", "primaryLanguage": "ja", "names": {"ja": {"name": "山田"}}}],
             "periodsOfService": [{"externalId": "E1", "personExternalId": "P1", "validFrom": "2020-04-01",
                              "workPercent": 80}],
             "assignments": [
               {"externalId": "A1", "periodOfServiceExternalId": "E1", "orgUnitExternalId": "W", "validFrom":
               "2020-04-01",
                "allocationPercent": 50}]}
            """;

    // The status, the error, and the field of a response. A row of an import has its list and its place.
    private static String failureOf(HttpResponse<String> response) throws Exception {
        if (response.statusCode() < 300) {
            return String.valueOf(response.statusCode());
        }
        JsonNode body = Api.jsonBody(response);
        JsonNode row = body.path("errors").path(0);
        if (!row.isMissingNode()) {
            return response.statusCode() + " " + row.get("list").asText() + "[" + row.get("row").asInt() + "] "
                    + row.get("error").asText() + " " + fieldAndRule(row.path("params"));
        }
        if (!body.path("params").isObject()) {
            return response.statusCode() + " " + response.body();
        }
        return response.statusCode() + " " + body.get("error").asText() + " " + fieldAndRule(body.get("params"));
    }

    private static String fieldAndRule(JsonNode params) {
        String field = params.has("field") ? params.get("field").asText() : params.path("name").asText();
        return params.has("rule") ? field + " " + params.get("rule").asText() : field;
    }

    // A number in a form that does not depend on how it was written, or the value when it is no number.
    private static String plainNumber(JsonNode value) {
        return value.isNumber() ? value.decimalValue().stripTrailingZeros().toString() : value.toString();
    }

    private static List<String> plainNumbers(List<String> written) {
        return written.stream().map(n -> new BigDecimal(n).stripTrailingZeros().toString()).toList();
    }

    private static JsonNode readExact(Api api, String path) throws Exception {
        HttpResponse<String> response = api.sendGet(path);
        assertEquals(200, response.statusCode(), response.body());
        return EXACT.readTree(response.body());
    }

    private static String idOf(Api api, String resourceType, String externalId) throws Exception {
        return Api.jsonBody(api.sendGet("/external-ids/lookup?resourceType=" + resourceType
                + "&source=import&externalId="
                + externalId)).get("resourceId").asText();
    }

    private static TestRealm realmWithDefinitions(String prefix) throws Exception {
        TestRealm realm = TestRealm.withEmployer(prefix);
        Api api = realm.api;
        assertEquals(201, api.postJson("/attribute-definitions", "{\"target\": \"ORG_UNIT\", \"name\": \"beds\", "
                + "\"type\": \"NUMBER\"}").statusCode());
        assertEquals(201, api.postJson("/attribute-definitions", "{\"target\": \"ORG_UNIT\", \"name\": \"sizes\", "
                + "\"type\": \"NUMBER\", \"multiple\": true}").statusCode());
        okBody(api.postJson("/imports", SETUP));
        return realm;
    }

    @Test
    void aRestWriteStoresANumberAsSentOrFailsAndWritesNothing() throws Exception {
        Api api = realmWithDefinitions("exact-rest").api;
        String hospital = idOf(api, "ORG_UNIT", "H");
        String person = idOf(api, "PERSON", "P1");
        ObjectNode before = RealmExportIT.exportRealm(api);
        String unit = "{" + NAMES + ", \"parentId\": \"" + hospital + "\", \"validFrom\": \"2026-05-01\", "
                + "\"attributes\": %s}";

        List<String> failures = new ArrayList<>();
        for (String number : CHANGED) {
            failures.add(failureOf(api.postJson("/org-units", unit.formatted("{\"beds\": " + number + "}"))));
        }
        failures.add(failureOf(api.postJson("/org-units", unit.formatted("{\"sizes\": [1, 1e400]}"))));
        failures.add(failureOf(api.postJson("/org-units", unit.formatted("{\"beds\": " + UNREADABLE + "}"))));
        failures.add(failureOf(api.postJson("/periods-of-service", "{\"personId\": \"" + person + "\", \"validFrom\": "
                + "\"2026-05-01\", \"workPercent\": " + UNREADABLE + "}")));

        List<String> expected = new ArrayList<>(CHANGED.stream().map(n -> "400 attribute.bad_value beds").toList());
        expected.addAll(List.of("400 attribute.bad_value sizes", "400 invalid.number attributes.beds",
                "400 invalid.number workPercent"));
        assertEquals(expected, failures);
        assertEquals(before, RealmExportIT.exportRealm(api));

        List<String> stored = new ArrayList<>();
        for (String number : KEPT) {
            HttpResponse<String> created = api.postJson("/org-units", unit.formatted("{\"beds\": " + number + "}"));
            assertEquals(201, created.statusCode(), created.body());
            stored.add(plainNumber(readExact(api,
                    "/org-units/" + Api.jsonBody(created).get("id").asText() + "?asOf=2026-05-01")
                    .at("/attributes/beds")));
        }
        assertEquals(plainNumbers(KEPT), stored);
        HttpResponse<String> list = api.postJson("/org-units", unit.formatted("{\"sizes\": [" + String.join(", ", KEPT)
                + "]}"));
        assertEquals(201, list.statusCode(), list.body());
        List<String> elements = new ArrayList<>();
        readExact(api, "/org-units/" + Api.jsonBody(list).get("id").asText() + "?asOf=2026-05-01")
                .at("/attributes/sizes")
                .forEach(element -> elements.add(plainNumber(element)));
        assertEquals(plainNumbers(KEPT), elements);
    }

    private static String importOf(String list, String rows) {
        return "{\"effectiveDate\": \"2026-05-01\", \"" + list + "\": [" + rows + "]}";
    }

    @Test
    void aRowOfAnImportReadsANumberAsSentAndWritesNothingWhenItFails() throws Exception {
        Api api = realmWithDefinitions("exact-import").api;
        ObjectNode before = RealmExportIT.exportRealm(api);
        String terms = "{\"externalId\": \"E1\", \"workPercent\": %s}";
        String allocation = "{\"externalId\": \"A1\", \"allocationPercent\": %s}";
        String beds = "{\"externalId\": \"W\", \"attributes\": {\"beds\": %s}}";

        List<String> failures = new ArrayList<>();
        failures.add(failureOf(api.postJson("/imports",
                importOf("periodsOfService", terms.formatted("50.000000000000001")))));
        failures.add(failureOf(api.postJson("/imports", "{\"dryRun\": true, " + importOf("periodsOfService",
                terms.formatted("50.000000000000001")).substring(1))));
        failures.add(failureOf(api.postJson("/imports", importOf("periodsOfService", terms.formatted("1e400")))));
        failures.add(failureOf(api.postJson("/imports",
                importOf("assignments", allocation.formatted("50.000000000000001")))));
        failures.add(failureOf(api.postJson("/imports", importOf("assignments", allocation.formatted("1e-400")))));
        for (String number : CHANGED) {
            failures.add(failureOf(api.postJson("/imports", importOf("orgUnits", beds.formatted(number)))));
        }
        failures.add(failureOf(api.postJson("/imports", importOf("orgUnits", beds.formatted(UNREADABLE)))));
        failures.add(failureOf(api.postJson("/imports", importOf("periodsOfService", terms.formatted(UNREADABLE)))));

        List<String> expected = new ArrayList<>(List.of("400 periodsOfService[0] invalid.percent workPercent",
                "400 periodsOfService[0] invalid.percent workPercent",
                "400 periodsOfService[0] invalid.percent workPercent",
                "400 assignments[0] invalid.percent allocationPercent",
                "400 assignments[0] invalid.percent allocationPercent"));
        CHANGED.forEach(n -> expected.add("400 orgUnits[0] attribute.bad_value beds"));
        expected.addAll(List.of("400 invalid.number orgUnits[0].attributes.beds",
                "400 invalid.number periodsOfService[0].workPercent"));
        assertEquals(expected, failures);
        assertEquals(before, RealmExportIT.exportRealm(api));

        String unit = "/org-units/" + idOf(api, "ORG_UNIT", "W") + "?asOf=2026-05-01";
        List<String> stored = new ArrayList<>();
        for (String number : KEPT) {
            okBody(api.postJson("/imports", importOf("orgUnits", beds.formatted(number))));
            stored.add(plainNumber(readExact(api, unit).at("/attributes/beds")));
        }
        assertEquals(plainNumbers(KEPT), stored);
        okBody(api.postJson("/imports", importOf("periodsOfService", terms.formatted("0.01"))));
        okBody(api.postJson("/imports", importOf("assignments", allocation.formatted("1E+2"))));
        assertEquals(List.of("0.01", "1E+2"), List.of(
                plainNumber(periodFromTheDate(readExact(api,
                        "/periods-of-service/" + idOf(api, "PERIOD_OF_SERVICE", "E1")).get("terms"))
                        .get("workPercent")),
                plainNumber(periodFromTheDate(readExact(api, "/assignments/" + idOf(api, "ASSIGNMENT", "A1"))
                        .get("periods"))
                        .get("allocationPercent"))));
    }

    // The period of a read that starts on the date of the rows.
    private static JsonNode periodFromTheDate(JsonNode periods) {
        for (JsonNode period : periods) {
            if (period.get("validFrom").asText().equals("2026-05-01")) {
                return period;
            }
        }
        throw new AssertionError("No period starts on 2026-05-01 in " + periods);
    }

    private static HttpResponse<String> postCsv(Api api, String cell) throws Exception {
        return api.postBytes("/imports/csv/org-units?effectiveDate=2026-05-01", "text/csv; charset=UTF-8",
                ("外部ID,attributes.beds\r\nW," + cell + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void aCsvCellOfANumberAttributeStoresItsNumberAsWrittenOrFailsAndWritesNothing() throws Exception {
        Api api = realmWithDefinitions("exact-csv").api;
        ObjectNode before = RealmExportIT.exportRealm(api);

        List<String> failures = new ArrayList<>();
        for (String number : Stream.concat(CHANGED.stream(), Stream.of("1e999999999", UNREADABLE)).toList()) {
            failures.add(failureOf(postCsv(api, number)));
        }

        assertEquals(Stream.concat(CHANGED.stream(), Stream.of("1e999999999", UNREADABLE))
                .map(n -> "400 orgUnits[0] csv.bad_number attributes.beds").toList(), failures);
        assertEquals(before, RealmExportIT.exportRealm(api));

        String unit = "/org-units/" + idOf(api, "ORG_UNIT", "W") + "?asOf=2026-05-01";
        List<String> stored = new ArrayList<>();
        for (String number : KEPT) {
            HttpResponse<String> loaded = postCsv(api, number);
            assertEquals(200, loaded.statusCode(), loaded.body());
            stored.add(plainNumber(readExact(api, unit).at("/attributes/beds")));
        }
        assertEquals(plainNumbers(KEPT), stored);
    }

    // The numbers are written into the text of the document, so that no mapper reads them first.
    private static String withAttributes(String attributes) throws Exception {
        ObjectNode document = RestoreKeysIT.baseDocument();
        RestoreKeysIT.changeAt(document, "/attributeDefinitions", "{\"id\": \"d-2\", \"target\": \"PERSON\", "
                + "\"name\": \"beds\", \"type\": \"NUMBER\"}");
        RestoreKeysIT.changeAt(document, "/attributeDefinitions", "{\"id\": \"d-3\", \"target\": \"PERSON\", "
                + "\"name\": \"sizes\", \"type\": \"NUMBER\", \"multiple\": true}");
        ((ObjectNode) document.at("/people/0")).put("attributes", "ATTRIBUTES");
        return EXACT.writeValueAsString(document).replace("\"ATTRIBUTES\"", attributes);
    }

    // An export gives only numbers that a write stored, and a write stores only the numbers that a double keeps.
    @Test
    void aRestoreTakesTheNumbersOfAttributesThatAWriteStores() throws Exception {
        TestRealm target = RestoreKeysIT.targetRealm("exact-restore");
        try {
            Api api = target.api;
            List<String> failures = new ArrayList<>();
            for (String number : CHANGED) {
                failures.add(failureOf(api.postJson("/restore?replace=true",
                        withAttributes("{\"beds\": " + number + "}"))));
            }
            failures.add(failureOf(api.postJson("/restore?replace=true", withAttributes("{\"sizes\": [1, 1e400]}"))));
            failures.add(failureOf(api.postJson("/restore?replace=true",
                    withAttributes("{\"beds\": " + UNREADABLE + "}"))));

            List<String> expected = new ArrayList<>(CHANGED.stream()
                    .map(n -> "400 restore.bad_value attributes.beds attribute.bad_value").toList());
            expected.addAll(List.of("400 restore.bad_value attributes.sizes attribute.bad_value",
                    "400 invalid.number people[0].attributes.beds"));
            assertEquals(expected, failures);
            assertEquals("0", KeycloakEnvironment.runSql("select count(*) from fuhito_person where realm_id = '"
                    + target.realmId() + "'"));

            HttpResponse<String> restored = api.postJson("/restore", withAttributes("{\"sizes\": ["
                    + String.join(", ", KEPT) + "]}"));
            assertEquals(200, restored.statusCode(), restored.body());
            List<String> elements = new ArrayList<>();
            readExact(api, "/people/" + RestoreIds.uuidOf("p-1")).at("/attributes/sizes")
                    .forEach(element -> elements.add(plainNumber(element)));
            assertEquals(plainNumbers(KEPT), elements);
        } finally {
            target.removeRealm();
        }
    }
}
