package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.ImportIT.countRows;
import static net.exoego.keycloak.fuhito.ImportIT.okBody;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A write stores a text as it is sent. A text with white space at its start or end fails, in REST, in a JSON import,
 * and in a CSV import. U+3000 is the space of Japanese text.
 */
class SurroundingSpaceIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String NAMES = "\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"%s\"}}";

    private static String jsonOf(String text) throws Exception {
        return JSON.writeValueAsString(text);
    }

    // The error and the field of a failed write.
    private static String failureOf(HttpResponse<String> response) throws Exception {
        assertEquals(400, response.statusCode(), response.body());
        JsonNode error = Api.jsonBody(response);
        return error.get("error").asText() + " " + error.get("params").get("field").asText();
    }

    // The error and the field of each bad row of an import.
    private static List<String> rowFailures(HttpResponse<String> response) throws Exception {
        assertEquals(400, response.statusCode(), response.body());
        return Api.jsonBody(response).get("errors").valueStream()
                .map(e -> e.get("list").asText() + "[" + e.get("row").asText() + "] " + e.get("error").asText() + " "
                        + e.get("params").get("field").asText())
                .toList();
    }

    private static HttpResponse<String> postCsv(Api api, String list, String csv) throws Exception {
        return api.postBytes("/imports/csv/" + list + "?effectiveDate=2026-04-01", "text/csv; charset=UTF-8",
                csv.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void aRestWriteRejectsATextWithSpacesAroundItAndStoresATextAsSent() throws Exception {
        TestRealm realm = TestRealm.newRealm("surrounding-space-rest");
        Api api = realm.api;
        assertEquals(201, api.postJson("/attribute-definitions",
                "{\"target\": \"PERSON\", \"name\": \"note\", \"type\": \"STRING\"}").statusCode());
        String unit = Api.jsonBody(api.postJson("/org-units", "{" + NAMES.formatted("内科") + ", \"validFrom\": "
                + "\"2020-04-01\"}")).get("id").asText();
        String order = "{\"title\": %s, \"effectiveDate\": \"2026-04-01\", \"externalReference\": %s}";
        String id = "{\"resourceType\": \"ORG_UNIT\", \"resourceId\": \"" + unit + "\", \"source\": \"payroll\", "
                + "\"externalId\": %s}";
        String hierarchies = countRows(realm, "fuhito_hierarchy");

        assertEquals("invalid.surrounding_space names.ja.name", failureOf(api.postJson("/org-units", "{"
                + NAMES.formatted("外科　") + ", \"validFrom\": \"2020-04-01\"}")));
        assertEquals("invalid.surrounding_space names.ja.phoneticName", failureOf(api.postJson("/people",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田\", \"phoneticName\": \" やまだ\"}}}")));
        assertEquals("invalid.surrounding_space name", failureOf(api.postJson("/hierarchies",
                "{\"code\": \"project\", \"name\": \"Project \"}")));
        assertEquals("invalid.surrounding_space title", failureOf(api.postJson("/change-orders",
                order.formatted(jsonOf("\t異動"), "null"))));
        assertEquals("invalid.surrounding_space externalReference", failureOf(api.postJson("/change-orders",
                order.formatted(jsonOf("異動"), jsonOf("DOC-9\n")))));
        assertEquals("invalid.surrounding_space timeZone", failureOf(api.putWithVersion(
                "/org-units/" + unit + "/time-settings", "{\"timeZone\": \" Asia/Tokyo\"}")));
        assertEquals("invalid.surrounding_space dayStart", failureOf(api.putWithVersion(
                "/org-units/" + unit + "/time-settings", "{\"dayStart\": \"04:00　\"}")));
        assertEquals("invalid.surrounding_space externalId", failureOf(api.putWithVersion("/external-ids",
                id.formatted(jsonOf("P-1 ")))));
        assertEquals("invalid.surrounding_space attributes.note", failureOf(api.postJson("/people", "{"
                + NAMES.formatted("山田") + ", \"attributes\": {\"note\": " + jsonOf("line 1\nline 2\n") + "}}")));
        assertEquals("1", countRows(realm, "fuhito_org_unit"));
        assertEquals("0", countRows(realm, "fuhito_person"));
        assertEquals(hierarchies, countRows(realm, "fuhito_hierarchy"));
        assertEquals("0", countRows(realm, "fuhito_change_order"));
        assertEquals("0", countRows(realm, "fuhito_external_id"));

        // A space or a line break inside a text is kept.
        HttpResponse<String> created = api.postJson("/change-orders", order.formatted(jsonOf("4月の 異動"),
                jsonOf("line 1\nline 2")));
        assertEquals(201, created.statusCode(), created.body());
        assertEquals("4月の 異動", Api.jsonBody(created).get("title").asText());
        assertEquals("line 1\nline 2", Api.jsonBody(created).get("externalReference").asText());
        assertEquals("P 1", okBody(api.putWithVersion("/external-ids", id.formatted(jsonOf("P 1"))))
                .get("externalId").asText());
    }

    @Test
    void aJsonImportRejectsARowWithATextWithSpacesAroundIt() throws Exception {
        TestRealm realm = TestRealm.newRealm("surrounding-space-json");
        Api api = realm.api;
        assertEquals(201, api.postJson("/attribute-definitions",
                "{\"target\": \"PERSON\", \"name\": \"tags\", \"type\": \"STRING\", \"multiple\": true}")
                .statusCode());
        String document = """
                {"effectiveDate": "2026-04-01", "source": "sheet",
                 "orgUnits": [
                   {"externalId": "A", "primaryLanguage": "ja", "names": {"ja": {"name": "内科 "}}},
                   {"externalId": "B\\t", "primaryLanguage": "ja", "names": {"ja": {"name": "外科"}}},
                   {"externalId": "C", "primaryLanguage": "ja", "names": {"ja": {"name": "眼科"}},
                    "timeZone": "　Asia/Tokyo"}],
                 "people": [{"externalId": "P", "primaryLanguage": "ja", "names": {"ja": {"name": "山田"}},
                             "attributes": {"tags": ["night", "day\\n"]}}],
                 "changeOrders": [{"externalId": "O", "title": "異動", "externalReference": " DOC-9"}]}
                """;

        // A bad key fails before the import reads stored data, so its row comes first in its list.
        assertEquals(List.of("orgUnits[1] invalid.surrounding_space externalId",
                "orgUnits[0] invalid.surrounding_space names.ja.name",
                "orgUnits[2] invalid.surrounding_space timeZone",
                "changeOrders[0] invalid.surrounding_space externalReference",
                "people[0] invalid.surrounding_space attributes.tags"),
                rowFailures(api.postJson("/imports", document)));
        assertEquals("0", countRows(realm, "fuhito_org_unit"));
        assertEquals("0", countRows(realm, "fuhito_person"));
        assertEquals("0", countRows(realm, "fuhito_change_order"));
    }

    // A row names stored things by these keys, so a bad key fails before the import looks it up.
    @Test
    void anImportRowWithAKeyWithSpacesAroundItFailsWithTheErrorOfTheKey() throws Exception {
        TestRealm realm = TestRealm.newRealm("surrounding-space-keys");
        Api api = realm.api;
        okBody(api.postJson("/imports", "{\"effectiveDate\": \"2026-04-01\", \"orgUnits\": [{\"externalId\": \"H\", "
                + NAMES.formatted("病院") + "}]}"));
        String lookup = "/external-ids/lookup?resourceType=ORG_UNIT&source=import&externalId=";
        String h = okBody(api.sendGet(lookup + "H")).get("resourceId").asText();
        String document = "{\"effectiveDate\": \"2026-05-01\", \"orgUnits\": [{\"id\": \"" + h + "\", "
                + "\"externalId\": \"H \", " + NAMES.formatted("本院") + "}, {\"externalId\": \"W\", "
                + NAMES.formatted("病棟") + ", \"parentExternalId\": \"\\tH\"}]}";

        assertEquals(List.of("orgUnits[0] invalid.surrounding_space externalId",
                "orgUnits[1] invalid.surrounding_space parentExternalId"),
                rowFailures(api.postJson("/imports", document)));
        assertEquals(List.of("orgUnits[0] invalid.surrounding_space externalId"),
                rowFailures(postCsv(api, "org-units", "id,externalId,name\r\n" + h + ",H ,本院\r\n")));
        // A read takes an ID only in the form that a write stores, so an ID with spaces around it gets its reason.
        HttpResponse<String> read = api.sendGet(lookup + "H%20");
        assertEquals(400, read.statusCode(), read.body());
        assertEquals("invalid.surrounding_space", Api.jsonBody(read).get("error").asText());
        assertEquals("病院", Api.jsonBody(api.sendGet("/org-units/" + h + "?asOf=2026-05-01")).get("name").asText());
        assertEquals("1", countRows(realm, "fuhito_org_unit"));
    }

    @Test
    void aCsvImportReadsEachCellAndEachItemAsItIs() throws Exception {
        TestRealm realm = TestRealm.newRealm("surrounding-space-csv");
        Api api = realm.api;
        assertEquals(201, api.postJson("/attribute-definitions",
                "{\"target\": \"ORG_UNIT\", \"name\": \"tags\", \"type\": \"STRING\", \"multiple\": true}")
                .statusCode());

        HttpResponse<String> header = postCsv(api, "org-units", "externalId,primaryLanguage,name \r\nA,ja,内科\r\n");
        assertEquals(400, header.statusCode(), header.body());
        assertEquals(Map.of("error", "csv.bad_column", "column", "name "), Map.of(
                "error", Api.jsonBody(header).get("error").asText(),
                "column", Api.jsonBody(header).get("params").get("column").asText()));

        HttpResponse<String> cells = postCsv(api, "org-units", """
                externalId,primaryLanguage,name,timeZone,attributes.tags
                A,ja,内科 ,,
                B,ja,  ,,
                C,ja,眼科,Asia/Tokyo\t,
                D,ja,皮膚科,,night| day
                E,ja,歯科,,night| |day
                F ,ja,耳鼻科,,
                """);
        assertEquals(List.of("orgUnits[1] invalid.blank name", "orgUnits[4] invalid.blank attributes.tags",
                "orgUnits[5] invalid.surrounding_space externalId",
                "orgUnits[0] invalid.surrounding_space names.ja.name", "orgUnits[2] invalid.surrounding_space timeZone",
                "orgUnits[3] invalid.surrounding_space attributes.tags"), rowFailures(cells));
        assertEquals("0", countRows(realm, "fuhito_org_unit"));

        okBody(postCsv(api, "org-units",
                "externalId,primaryLanguage,name,attributes.tags\r\nA,ja,\"内 科\",night|day\r\n"));
        JsonNode unit = Api.jsonBody(api.sendGet("/org-units?asOf=2026-04-01")).get(0);
        assertEquals("内 科", unit.get("name").asText());
        assertEquals(List.of("night", "day"), unit.get("attributes").get("tags").valueStream().map(JsonNode::asText)
                .toList());
    }
}
