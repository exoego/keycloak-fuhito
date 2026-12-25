package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.ImportIT.okBody;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A number that a caller writes as text has the form of a number of JSON. A whole number in a query is also inside
 * the limits of the OpenAPI document. Another value fails with 400, {@code invalid.type} or
 * {@code invalid.out_of_range}, and the name of the parameter. JAX-RS answered 404 to a value that is no number, took
 * {@code ５}, {@code +5}, and an empty value, and the pages kept {@code first} and {@code max} in their limits. A
 * {@code version} that was no number read as none. A CSV cell that is no number in the form of JSON fails the row with
 * {@code csv.bad_number}, which names the column. Java read {@code ５}, {@code +5}, and {@code .5} as numbers.
 */
class NumberTextIT {

    private static final String INT = " 0 2147483647";
    private static final String LONG = " 0 9223372036854775807";
    private static final String PAGE = " 0 1000";
    private static final String VERSION = " -9223372036854775808 9223372036854775807";

    // Every read with first or max, and every write with version. The check comes before the endpoint reads an ID.
    private static final List<String> LISTS = List.of("/assignments", "/change-log", "/change-orders/x/changes",
            "/change-orders", "/effective-changes", "/periods-of-service", "/export/org-units", "/hierarchies",
            "/org-units/x/children", "/org-units/x/members", "/org-units/x/role-holders", "/org-units/x/subtree",
            "/org-units", "/people/x/reports", "/people/x/unit-roles", "/people", "/qualifications", "/ref-items",
            "/unit-roles", "/users/x/reports", "/users/x/unit-roles");
    private static final List<String> WRITES = List.of("/assignments/x/end", "/assignments/x",
            "/attribute-definitions/x", "/change-orders/x", "/periods-of-service/x/end", "/periods-of-service/x",
            "/external-ids",
            "/hierarchies/x", "/org-units/x/end", "/org-units/x/organization", "/org-units/x", "/people/x/data",
            "/people/x", "/qualifications/x", "/ref-items/x", "/ref-kinds/x", "/reporting-lines/x/end",
            "/reporting-lines/x", "/unit-roles/x/end", "/unit-roles/x");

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

    // The status, the error, the field, and the type or the limits of a response, or the status of another one.
    private static String failureOf(HttpResponse<String> response) throws Exception {
        if (response.statusCode() < 300) {
            return String.valueOf(response.statusCode());
        }
        JsonNode error = Api.jsonBody(response);
        JsonNode params = error.path("params");
        StringBuilder failure = new StringBuilder(response.statusCode() + " " + error.path("error").asText());
        for (String param : List.of("field", "type", "min", "max")) {
            if (params.has(param)) {
                failure.append(' ').append(params.get(param).asText());
            }
        }
        return failure.toString();
    }

    private static String periodOfService(TestRealm realm) throws Exception {
        Api api = realm.api;
        String ward = Api.jsonBody(api.postJson("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": "
                + "\"病棟\"}}, \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        HttpResponse<String> staff = api.postJson("/staff", "{\"userId\": \"" + realm.createUser("nurse") + "\", \"orgUnitId\": \""
                + ward + "\", \"validFrom\": \"2020-04-01\", \"staffNumber\": \"N-1\"}");
        assertEquals(201, staff.statusCode(), staff.body());
        return Api.jsonBody(staff).get("periodOfService").get("id").asText();
    }

    @Test
    void aValueThatIsNoWholeNumberFails() throws Exception {
        TestRealm realm = TestRealm.withEmployer("number-type");
        Api api = realm.api;
        String periodOfService = "/periods-of-service/" + periodOfService(realm);
        ObjectNode before = RealmExportIT.exportRealm(api);

        // JAX-RS answered 404, and a DELETE got version.required.
        for (String max : List.of("1.5", "1e2", "1.0", "%EF%BC%95", "%2B5", "%205", "5%20", "007", "-", "0x10",
                "", "1%2C000")) {
            assertEquals("400 invalid.type max integer", failureOf(api.sendGet("/people?max=" + max)), max);
        }
        assertEquals("400 invalid.type max integer", failureOf(api.sendGet("/people?max")));
        assertEquals("400 invalid.type first integer", failureOf(api.sendGet("/people?first=")));
        assertEquals("400 invalid.type first integer", failureOf(api.sendGet("/people?first=1.5")));
        for (String after : List.of("abc", "1.5", "", "%EF%BC%91")) {
            assertEquals("400 invalid.type after integer", failureOf(api.sendGet("/change-log?after=" + after)), after);
        }
        for (String version : List.of("abc", "2e0", "%EF%BC%92", "%2B2", "%202%20", "", "1.0")) {
            assertEquals("400 invalid.type version integer", failureOf(api.sendDelete(periodOfService + "?version="
                    + version)), version);
        }
        assertEquals("400 invalid.type version integer", failureOf(api.sendDelete(periodOfService + "?version")));
        for (String list : LISTS) {
            assertEquals("400 invalid.type max integer", failureOf(api.sendGet(list + "?max=abc")), list);
        }
        for (String write : WRITES) {
            assertEquals("400 invalid.type version integer", failureOf(api.sendDelete(write + "?version=abc")), write);
        }
        assertEquals(before, RealmExportIT.exportRealm(api));
    }

    @Test
    void aNumberOutsideTheLimitsOfTheDocumentFails() throws Exception {
        TestRealm realm = TestRealm.withEmployer("number-range");
        Api api = realm.api;
        String periodOfService = "/periods-of-service/" + periodOfService(realm);
        ObjectNode before = RealmExportIT.exportRealm(api);

        // A page read 5000 as 1000, -1 as 0, and a first of -1 as 0. The change log took -1. JAX-RS answered 404 to
        // a number too large for its type, and a DELETE got version.required.
        for (String max : List.of("5000", "-1", "99999999999", "2147483648", "99999999999999999999")) {
            assertEquals("400 invalid.out_of_range max" + PAGE, failureOf(api.sendGet("/people?max=" + max)), max);
        }
        for (String first : List.of("99999999999", "2147483648")) {
            assertEquals("400 invalid.out_of_range first" + INT, failureOf(api.sendGet("/people?first=" + first)),
                    first);
        }
        for (String after : List.of("-1", "9223372036854775808", "99999999999999999999")) {
            assertEquals("400 invalid.out_of_range after" + LONG, failureOf(api.sendGet("/change-log?after=" + after)),
                    after);
        }
        for (String version : List.of("9223372036854775808", "-9223372036854775809", "99999999999999999999")) {
            assertEquals("400 invalid.out_of_range version" + VERSION,
                    failureOf(api.sendDelete(periodOfService + "?version=" + version)), version);
        }
        for (String list : LISTS) {
            assertEquals("400 invalid.out_of_range max" + PAGE, failureOf(api.sendGet(list + "?max=1001")), list);
            if (!list.startsWith("/export/")) {
                assertEquals("400 invalid.out_of_range first" + INT, failureOf(api.sendGet(list + "?first=-1")), list);
            }
        }
        assertEquals(before, RealmExportIT.exportRealm(api));
    }

    @Test
    void aNumberAtEachLimitWorks() throws Exception {
        TestRealm realm = TestRealm.withEmployer("number-limits");
        Api api = realm.api;
        periodOfService(realm);
        String hierarchy = "/hierarchies/" + Api.jsonBody(api.postJson("/hierarchies", "{\"code\": \"project\", "
                + "\"name\": \"プロジェクト\"}")).get("id").asText();
        int people = Api.jsonBody(api.sendGet("/people")).size();

        assertEquals(0, Api.jsonBody(api.sendGet("/people?max=0")).size());
        assertEquals(0, Api.jsonBody(api.sendGet("/people?max=-0")).size());
        assertEquals(people, Api.jsonBody(api.sendGet("/people?max=1000")).size());
        assertEquals(people, Api.jsonBody(api.sendGet("/people?first=0")).size());
        assertEquals(0, Api.jsonBody(api.sendGet("/people?first=2147483647")).size());
        assertEquals(0, Api.jsonBody(api.sendGet("/export/people?max=0")).size());
        assertEquals(people, Api.jsonBody(api.sendGet("/export/people?max=1000")).size());
        JsonNode log = Api.jsonBody(api.sendGet("/change-log?after=0&first=0&max=1000"));
        assertEquals(1, log.get(0).get("sequence").asLong());
        assertEquals(log.size() - 1, Api.jsonBody(api.sendGet("/change-log?after=1")).size());
        // The largest number passes the check of the query, and then fails because no entry of the realm had it.
        assertEquals("400 invalid.out_of_range after 0 " + log.get(log.size() - 1).get("sequence").asText(),
                failureOf(api.sendGet("/change-log?after=9223372036854775807")));

        // The version passes the check and then fails as any other version that is not the one stored.
        for (String version : List.of("-9223372036854775808", "-1", "0", "9223372036854775807")) {
            assertEquals("409 version.conflict", failureOf(api.sendDelete(hierarchy + "?version=" + version)), version);
        }
        assertEquals("400 version.required", failureOf(api.sendDelete(hierarchy)));
        assertEquals(204, api.sendDelete(hierarchy + "?version=" + api.readVersion(hierarchy)).statusCode());
    }

    @Test
    void theFirstParameterInTheOrderOfNamesFails() throws Exception {
        Api api = TestRealm.newRealm("number-order").api;

        assertEquals("400 invalid.parameter_twice max", failureOf(api.sendGet("/people?max=abc&max=abc")));
        assertEquals("400 invalid.type first integer", failureOf(api.sendGet("/people?max=5000&first=abc")));
        assertEquals("400 invalid.unknown_parameter a", failureOf(api.sendGet("/people?max=abc&a=1")));
    }

    // The line, the list, the row, the error, the column, and the cell of the first row that fails.
    private static String rowFailure(HttpResponse<String> response) throws Exception {
        if (response.statusCode() < 300) {
            return String.valueOf(response.statusCode());
        }
        JsonNode row = Api.jsonBody(response).path("errors").path(0);
        return response.statusCode() + " line " + row.path("line").asText() + " " + row.path("list").asText() + "["
                + row.path("row").asText() + "] " + row.path("error").asText() + " "
                + row.path("params").path("field").asText() + " " + row.path("params").path("value").asText();
    }

    private static HttpResponse<String> postCsv(Api api, String list, String header, String row) throws Exception {
        return api.postBytes("/imports/csv/" + list + "?effectiveDate=2026-05-01", "text/csv; charset=UTF-8",
                (header + "\r\n" + row + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void aCsvCellThatIsNoNumberInTheFormOfJsonFailsTheRow() throws Exception {
        TestRealm realm = TestRealm.withEmployer("number-csv");
        Api api = realm.api;
        assertEquals(201, api.postJson("/attribute-definitions", "{\"target\": \"ORG_UNIT\", \"name\": \"beds\", "
                + "\"type\": \"NUMBER\"}").statusCode());
        okBody(api.postJson("/imports", SETUP));
        ObjectNode before = RealmExportIT.exportRealm(api);

        // Java read the full-width digits, a plus sign, a leading zero, and a point with no digit on one side.
        List<String> wholes = List.of("\uFF15", "\u0665", "+5", "05", "1.0", "1e2", "2147483648");
        List<String> decimals = List.of("\uFF15\uFF10", "+50", ".5", "50.", "050", "0x10");
        List<String> failures = new ArrayList<>();
        List<String> expected = new ArrayList<>();
        for (String cell : wholes) {
            failures.add(rowFailure(postCsv(api, "org-units", "外部ID,表示順", "W,\"" + cell + "\"")));
            expected.add("400 line 2 orgUnits[0] csv.bad_number displayOrder " + cell);
        }
        for (String cell : decimals) {
            failures.add(rowFailure(postCsv(api, "org-units", "外部ID,attributes.beds", "W,\"" + cell + "\"")));
            failures.add(rowFailure(postCsv(api, "periods-of-service", "外部ID,勤務割合", "E1,\"" + cell + "\"")));
            failures.add(rowFailure(postCsv(api, "assignments", "外部ID,配分割合", "A1,\"" + cell + "\"")));
            expected.add("400 line 2 orgUnits[0] csv.bad_number attributes.beds " + cell);
            expected.add("400 line 2 periodsOfService[0] csv.bad_number workPercent " + cell);
            expected.add("400 line 2 assignments[0] csv.bad_number allocationPercent " + cell);
        }
        assertEquals(expected, failures);
        assertEquals("表示順 は、JSON と同じ形で 0 から 9 の数字だけで書いた、列に合う数値にしてください。指定された値は「+5」です。"
                .replace("表示順", "displayOrder"), Api.jsonBody(api.withAcceptLanguage("ja").postBytes(
                        "/imports/csv/org-units?effectiveDate=2026-05-01", "text/csv; charset=UTF-8",
                        "外部ID,表示順\r\nW,+5\r\n".getBytes(StandardCharsets.UTF_8)))
                .get("errors").get(0).get("message").asText());
        assertEquals(before, RealmExportIT.exportRealm(api));

        assertEquals("200", rowFailure(postCsv(api, "org-units", "外部ID,表示順,attributes.beds", "W,-2147483648,5E1")));
        String unit = "/org-units/" + Api.jsonBody(api.sendGet(
                "/external-ids/lookup?resourceType=ORG_UNIT&source=import"
                + "&externalId=W")).get("resourceId").asText() + "?asOf=2026-05-01";
        assertEquals(Integer.MIN_VALUE, Api.jsonBody(api.sendGet(unit)).get("displayOrder").asInt());
        assertEquals(50, Api.jsonBody(api.sendGet(unit)).get("attributes").get("beds").asInt());
        assertEquals("200", rowFailure(postCsv(api, "org-units", "外部ID,表示順", "W,2147483647")));
        assertEquals("200", rowFailure(postCsv(api, "periods-of-service", "外部ID,勤務割合", "E1,0.01")));
        assertEquals("200", rowFailure(postCsv(api, "assignments", "外部ID,配分割合", "A1,1E+2")));
    }
}
