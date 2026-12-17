package net.exoego.keycloak.fuhito;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreIds.uuidOf;
import static net.exoego.keycloak.fuhito.RealmExportIT.withNames;
import static net.exoego.keycloak.fuhito.RestoreMissingValuesIT.assertBadValue;
import static org.junit.jupiter.api.Assertions.assertEquals;

class DateRangeIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    // Java reads each of them. PostgreSQL cannot hold the first, and other databases cannot hold the others.
    private static final List<String> OUTSIDE = List.of("-5000-01-01", "+10000-01-01", "0000-12-31");
    private static final List<String> EDGES = List.of("0001-01-01", "9999-12-31");

    private static Api api;

    @BeforeAll
    static void createRealm() {
        api = TestRealm.newRealm("date-range").api;
    }

    private static String encodeDate(String date) {
        return URLEncoder.encode(date, StandardCharsets.UTF_8);
    }

    private static void assertInvalidDate(HttpResponse<String> response, String field, String date) throws Exception {
        assertEquals(400, response.statusCode(), response.body());
        JsonNode error = Api.jsonBody(response);
        assertEquals("invalid.date", error.get("error").asText(), response.body());
        assertEquals(JSON.valueToTree(Map.of("field", field, "value", date)), error.get("params"));
    }

    // A bad row fails the whole import, and the report names the row.
    private static void assertInvalidRow(HttpResponse<String> response, String field) throws Exception {
        assertEquals(400, response.statusCode(), response.body());
        JsonNode error = Api.jsonBody(response).get("errors").get(0);
        assertEquals("invalid.date", error.get("error").asText(), response.body());
        assertEquals(field, error.get("params").get("field").asText(), response.body());
    }

    private static String orderBody(String date) {
        return "{\"title\": \"日付の端\", \"effectiveDate\": \"" + date + "\"}";
    }

    private static String unitBody(String name, String date) {
        return "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name + "\"}}, \"validFrom\": \""
                + date + "\"}";
    }

    @Test
    void aChangeOrderTakesOnlyADateInTheRange() throws Exception {
        for (String date : OUTSIDE) {
            assertInvalidDate(api.postJson("/change-orders", orderBody(date)), "effectiveDate", date);
            assertInvalidDate(api.sendGet("/change-orders?from=" + encodeDate(date)), "from", date);
            assertInvalidDate(api.sendGet("/change-orders?to=" + encodeDate(date)), "to", date);
        }
        for (String date : EDGES) {
            HttpResponse<String> created = api.postJson("/change-orders", orderBody(date));
            assertEquals(201, created.statusCode(), created.body());
            assertEquals(date, Api.jsonBody(created).get("effectiveDate").asText());
        }
        HttpResponse<String> listed = api.sendGet("/change-orders?from=0001-01-01&to=9999-12-31");
        assertEquals(200, listed.statusCode(), listed.body());
        assertEquals(List.of("0001-01-01"), Api.jsonBody(listed).findValuesAsText("effectiveDate"));
    }

    @Test
    void aListOfChangeOrdersWithNoEndHasTheLastDate() throws Exception {
        Api orders = TestRealm.newRealm("date-range-orders").api;
        for (String date : EDGES) {
            HttpResponse<String> created = orders.postJson("/change-orders", orderBody(date));
            assertEquals(201, created.statusCode(), created.body());
        }
        HttpResponse<String> last = orders.sendGet("/change-orders?from=9999-12-31");
        assertEquals(200, last.statusCode(), last.body());
        assertEquals(List.of("9999-12-31"), Api.jsonBody(last).findValuesAsText("effectiveDate"));
        assertEquals(1, orders.readCount("/change-orders/count?from=9999-12-31"));
        HttpResponse<String> all = orders.sendGet("/change-orders");
        assertEquals(200, all.statusCode(), all.body());
        assertEquals(List.of("9999-12-31", "0001-01-01"), Api.jsonBody(all).findValuesAsText("effectiveDate"));
        assertEquals(2, orders.readCount("/change-orders/count"));
    }

    @Test
    void aPeriodOfServiceFromTheLastDateKeepsItsEmployerALegalEntity() throws Exception {
        TestRealm realm = TestRealm.newRealm("date-range-employer");
        String company = realm.legalEntity("最後の日の雇用主");
        realm.refItem("UNIT_TYPE", "department", "部");
        HttpResponse<String> periodOfService = realm.api.postJson("/periods-of-service",
                "{\"userId\": \"" + realm.createUser("last-day") + "\", \"employerId\": \"" + company
                + "\", \"validFrom\": \"9999-12-31\"}");
        assertEquals(201, periodOfService.statusCode(), periodOfService.body());

        HttpResponse<String> changed = realm.api.putWithVersion("/org-units/" + company, "{\"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"最後の日の雇用主\"}}, \"unitType\": \"department\", "
                + "\"validFrom\": \"9999-12-31\"}");
        assertEquals(409, changed.statusCode(), changed.body());
        assertEquals("org_unit.is_employer", Api.jsonBody(changed).get("error").asText());
    }

    @Test
    void anOrgUnitTakesOnlyADateInTheRangeAndSoDoesARead() throws Exception {
        for (String date : OUTSIDE) {
            assertInvalidDate(api.postJson("/org-units", unitBody("範囲外", date)), "validFrom", date);
        }
        HttpResponse<String> first = api.postJson("/org-units", unitBody("最初の日から", "0001-01-01"));
        assertEquals(201, first.statusCode(), first.body());
        HttpResponse<String> last = api.postJson("/org-units", unitBody("最後の日から", "9999-12-31"));
        assertEquals(201, last.statusCode(), last.body());
        String id = Api.jsonBody(first).get("id").asText();

        for (String date : OUTSIDE) {
            assertInvalidDate(api.sendGet("/org-units/" + id + "?asOf=" + encodeDate(date)), "asOf", date);
            assertInvalidDate(api.sendGet("/org-units?asOf=" + encodeDate(date)), "asOf", date);
        }
        for (String date : EDGES) {
            HttpResponse<String> read = api.sendGet("/org-units/" + id + "?asOf=" + date);
            assertEquals(200, read.statusCode(), read.body());
            assertEquals("最初の日から", Api.jsonBody(read).get("name").asText());
            assertEquals(200, api.sendGet("/org-units?asOf=" + date).statusCode());
        }
        HttpResponse<String> lastRead = api.sendGet("/org-units/" + Api.jsonBody(last).get("id").asText()
                + "?asOf=9999-12-31");
        assertEquals("最後の日から", Api.jsonBody(lastRead).get("name").asText());
    }

    @Test
    void anImportTakesOnlyADateInTheRange() throws Exception {
        for (String date : OUTSIDE) {
            assertInvalidDate(api.postJson("/imports", "{\"effectiveDate\": \"" + date + "\"}"), "effectiveDate", date);
            assertInvalidDate(api.postJson("/imports", importDocument("2026-04-01", "bad", date)),
                    "orgUnits[0].validFrom", date);
        }
        for (String date : EDGES) {
            HttpResponse<String> response = api.postJson("/imports", importDocument(date, "edge-" + date, date));
            assertEquals(200, response.statusCode(), response.body());
        }
    }

    private static String importDocument(String effectiveDate, String externalId, String validFrom) {
        return "{\"effectiveDate\": \"" + effectiveDate + "\", \"orgUnits\": [{\"externalId\": \"" + externalId
                + "\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + externalId + "\"}}, "
                + "\"validFrom\": \"" + validFrom + "\"}]}";
    }

    @Test
    void aCsvFileTakesOnlyADateInTheRange() throws Exception {
        for (String date : OUTSIDE) {
            assertInvalidDate(postCsv(encodeDate(date), "externalId,primaryLanguage,name\r\ncsv-bad,ja,範囲外\r\n"),
                    "effectiveDate", date);
            assertInvalidRow(postCsv("2026-04-01", "externalId,primaryLanguage,name,validFrom\r\ncsv-bad,ja,範囲外,"
                    + date + "\r\n"), "validFrom");
        }
        for (String date : EDGES) {
            HttpResponse<String> loaded = postCsv(date, "externalId,primaryLanguage,name,validFrom\r\ncsv-" + date
                    + ",ja,ファイル " + date + "," + date + "\r\n");
            assertEquals(200, loaded.statusCode(), loaded.body());
        }
    }

    private static HttpResponse<String> postCsv(String effectiveDate, String body) throws Exception {
        return api.postBytes("/imports/csv/org-units?effectiveDate=" + effectiveDate, "text/csv; charset=UTF-8",
                body.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void aRestoreTakesOnlyADateInTheRange() throws Exception {
        TestRealm target = TestRealm.newRealm("date-range-restore");
        for (String date : OUTSIDE) {
            assertInvalidDate(target.api.postJson("/restore", JSON.writeValueAsString(restoreDocument(date,
                    "2026-04-01T00:00:00Z", "2026-04-01"))), "changeOrders[0].effectiveDate", date);
            assertBadValue(target.api, restoreDocument("2026-04-01", date + "T00:00:00Z", "2026-04-01"),
                    Map.of("list", "change-orders", "id", uuidOf("dates-o"), "field", "createdAt"));
            assertInvalidDate(target.api.postJson("/restore", JSON.writeValueAsString(restoreDocument("2026-04-01",
                    "2026-04-01T00:00:00Z", date))), "orgUnits[0].versions[0].validFrom", date);
        }
        assertEquals(0, Api.jsonBody(target.api.sendGet("/export/change-orders")).size());

        ObjectNode edges = restoreDocument("0001-01-01", "0001-01-01T00:00:00Z", "9999-12-31");
        ((ObjectNode) edges.get("changeOrders").get(0)).put("orderDate", "9999-12-31");
        HttpResponse<String> response = target.api.postJson("/restore", JSON.writeValueAsString(edges));
        assertEquals(200, response.statusCode(), response.body());
        JsonNode order = Api.jsonBody(target.api.sendGet("/export/change-orders")).get(0);
        assertEquals("0001-01-01", order.get("effectiveDate").asText());
        assertEquals("9999-12-31", order.get("orderDate").asText());
    }

    // The IDs of a restore are unique in the database, so they differ from those of the other tests.
    private static ObjectNode restoreDocument(String effectiveDate, String createdAt, String validFrom) {
        ObjectNode document = JSON.createObjectNode().put("format", "fuhito.export.v1");
        document.putArray("changeOrders").addObject().put("id", uuidOf("dates-o")).put("title", "日付の端")
                .put("effectiveDate", effectiveDate).put("createdAt", createdAt);
        ObjectNode unit = document.putArray("orgUnits").addObject().put("id", uuidOf("dates-u"));
        withNames(unit.putArray("versions").addObject().put("id", uuidOf("dates-v")).put("validFrom", validFrom))
                .putObject("attributes");
        unit.putArray("parents");
        unit.putArray("successors");
        return document;
    }
}
