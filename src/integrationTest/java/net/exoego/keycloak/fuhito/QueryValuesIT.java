package net.exoego.keycloak.fuhito;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.ImportIT.okBody;
import static net.exoego.keycloak.fuhito.RestoreIds.uuidOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A boolean query parameter takes only {@code true} or {@code false}, as a boolean of JSON does. A text query
 * parameter is not empty and not only spaces, as a text of a JSON body is not. Another value fails with 400,
 * {@code invalid.type} or {@code invalid.blank}, and the name of the parameter. JAX-RS read any other boolean as
 * false or as no value, and an empty text as no value. So a typo in {@code dryRun} wrote an import.
 */
class QueryValuesIT {

    private static final byte[] NO_ROWS = new byte[0];

    // Each endpoint with its text parameters, as the OpenAPI document lists them. An ID in the path has the form of
    // an ID and names nothing, as the check comes before the endpoint reads an ID.
    private static final Map<String, List<String>> TEXTS = Map.ofEntries(
            Map.entry("DELETE /external-ids", List.of("resourceId", "resourceType", "source")),
            Map.entry("GET /assignments", List.of("after", "asOf", "jobTitle", "kind", "occupation", "orgUnitId")),
            Map.entry("GET /assignments/count", List.of("asOf", "jobTitle", "kind", "occupation", "orgUnitId")),
            Map.entry("GET /attribute-definitions", List.of("target")),
            Map.entry("GET /change-log", List.of("resourceId", "resourceType")),
            Map.entry("GET /change-log/count", List.of("resourceId", "resourceType")),
            Map.entry("GET /change-orders", List.of("from", "to")),
            Map.entry("GET /change-orders/count", List.of("from", "to")),
            Map.entry("GET /effective-changes", List.of("from", "to")),
            Map.entry("GET /effective-changes/count", List.of("from", "to")),
            Map.entry("GET /periods-of-service", List.of("after", "asOf", "contractEndFrom", "contractEndTo",
            "employerId",
                    "externalEmployer", "staffNumber")),
            Map.entry("GET /periods-of-service/count", List.of("asOf", "contractEndFrom", "contractEndTo", "employerId",
                    "externalEmployer", "staffNumber")),
            Map.entry("GET /export/{list}", List.of("after")),
            Map.entry("GET /external-ids", List.of("resourceId", "resourceType")),
            Map.entry("GET /external-ids/lookup", List.of("externalId", "resourceType", "source")),
            Map.entry("GET /imports/csv/{list}", List.of("asOf", "header")),
            Map.entry("GET /org-units", List.of("after", "asOf", "code", "hierarchy", "q", "unitType")),
            Map.entry("GET /org-units/count", List.of("asOf", "code", "hierarchy", "q", "unitType")),
            Map.entry("GET /org-units/{id}", List.of("asOf", "hierarchy")),
            Map.entry("GET /org-units/{id}/children", List.of("asOf", "hierarchy")),
            Map.entry("GET /org-units/{id}/children/count", List.of("asOf", "hierarchy")),
            Map.entry("GET /org-units/{id}/members", List.of("after", "asOf", "costCenter", "hierarchy", "jobTitle",
                    "occupation", "status", "workLocation")),
            Map.entry("GET /org-units/{id}/members/count", List.of("asOf", "costCenter", "hierarchy", "jobTitle",
                    "occupation", "status", "workLocation")),
            Map.entry("GET /org-units/{id}/path", List.of("asOf", "hierarchy")),
            Map.entry("GET /org-units/{id}/role-holders", List.of("asOf", "role")),
            Map.entry("GET /org-units/{id}/role-holders/count", List.of("asOf", "role")),
            Map.entry("GET /org-units/{id}/subtree", List.of("asOf", "hierarchy")),
            Map.entry("GET /org-units/{id}/subtree/count", List.of("asOf", "hierarchy")),
            Map.entry("GET /people", List.of("after", "q", "staffNumber", "userId")),
            Map.entry("GET /people/count", List.of("q", "staffNumber", "userId")),
            Map.entry("GET /people/{id}/assignments", List.of("asOf")),
            Map.entry("GET /people/{id}/managers", List.of("asOf")),
            Map.entry("GET /people/{id}/qualifications", List.of("asOf")),
            Map.entry("GET /people/{id}/reports", List.of("asOf")),
            Map.entry("GET /people/{id}/reports/count", List.of("asOf")),
            Map.entry("GET /people/{id}/unit-roles", List.of("asOf")),
            Map.entry("GET /people/{id}/unit-roles/count", List.of("asOf")),
            Map.entry("GET /qualifications", List.of("after", "asOf", "kind")),
            Map.entry("GET /qualifications/count", List.of("asOf", "kind")),
            Map.entry("GET /ref-items", List.of("asOf", "kind")),
            Map.entry("GET /ref-items/count", List.of("kind")),
            Map.entry("GET /ref-items/{id}", List.of("asOf")),
            Map.entry("GET /unit-roles", List.of("after", "asOf", "orgUnitId", "role")),
            Map.entry("GET /unit-roles/count", List.of("asOf", "orgUnitId", "role")),
            Map.entry("GET /users/{userId}/assignments", List.of("asOf")),
            Map.entry("GET /users/{userId}/managers", List.of("asOf")),
            Map.entry("GET /users/{userId}/qualifications", List.of("asOf")),
            Map.entry("GET /users/{userId}/reports", List.of("asOf")),
            Map.entry("GET /users/{userId}/reports/count", List.of("asOf")),
            Map.entry("GET /users/{userId}/unit-roles", List.of("asOf")),
            Map.entry("GET /users/{userId}/unit-roles/count", List.of("asOf")),
            Map.entry("POST /imports/csv/{list}", List.of("effectiveDate", "source")),
            Map.entry("PUT /org-units/{id}/parent", List.of("hierarchy")),
            // Every write takes the change order. These are some of them.
            Map.entry("POST /org-units", List.of("changeOrder")),
            Map.entry("PUT /org-units/{id}", List.of("changeOrder")),
            Map.entry("DELETE /periods-of-service/{id}", List.of("changeOrder")),
            Map.entry("POST /imports", List.of("changeOrder")),
            Map.entry("POST /restore", List.of("changeOrder")));

    // Each endpoint with its boolean parameters, as the OpenAPI document lists them.
    private static final Map<String, List<String>> BOOLEANS = Map.ofEntries(
            Map.entry("DELETE /attribute-definitions/{id}", List.of("clearValues")),
            Map.entry("GET /org-units", List.of("lateral", "legalEntity", "rollup", "roots")),
            Map.entry("GET /org-units/count", List.of("lateral", "legalEntity", "rollup", "roots")),
            Map.entry("GET /org-units/{id}/children", List.of("lateral")),
            Map.entry("GET /org-units/{id}/children/count", List.of("lateral")),
            Map.entry("GET /org-units/{id}/members", List.of("includeDescendants", "seconded")),
            Map.entry("GET /org-units/{id}/members/count", List.of("includeDescendants", "seconded")),
            Map.entry("GET /org-units/{id}/role-holders", List.of("nearest")),
            Map.entry("GET /org-units/{id}/role-holders/count", List.of("nearest")),
            Map.entry("GET /org-units/{id}/subtree", List.of("lateral")),
            Map.entry("GET /org-units/{id}/subtree/count", List.of("lateral")),
            Map.entry("GET /people/{id}/assignments", List.of("includePath")),
            Map.entry("GET /people/{id}/qualifications", List.of("all")),
            Map.entry("GET /ref-items", List.of("includeInactive")),
            Map.entry("GET /ref-items/count", List.of("includeInactive")),
            Map.entry("GET /users/{userId}/assignments", List.of("includePath")),
            Map.entry("GET /users/{userId}/qualifications", List.of("all")),
            Map.entry("POST /attribute-sync/run", List.of("dryRun")),
            Map.entry("POST /imports/csv/{list}", List.of("dryRun")),
            Map.entry("POST /people/{id}/mask", List.of("clearKeycloakName")),
            Map.entry("POST /restore", List.of("replace")),
            Map.entry("POST /users/{userId}/mask", List.of("clearKeycloakName")));

    // A value of the right form for each text parameter. The endpoint may still fail on it for another reason.
    private static final Map<String, String> GOOD = Map.ofEntries(
            Map.entry("asOf", "2026-04-01"), Map.entry("from", "2026-04-01"), Map.entry("to", "2026-04-01"),
            Map.entry("contractEndFrom", "2026-04-01"), Map.entry("contractEndTo", "2026-04-01"),
            Map.entry("effectiveDate", "2026-04-01"), Map.entry("status", "ACTIVE"), Map.entry("target", "ORG_UNIT"),
            Map.entry("resourceType", "ORG_UNIT"), Map.entry("header", "ja"), Map.entry("orgUnitId", uuidOf("x")),
            Map.entry("employerId", uuidOf("x")), Map.entry("personId", uuidOf("x")),
            Map.entry("resourceId", uuidOf("x")), Map.entry("changeOrder", uuidOf("x")));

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

    // The status, the error, the field, and the type of a response, or the status of another one.
    private static String failureOf(HttpResponse<String> response) throws Exception {
        if (response.statusCode() < 300) {
            return String.valueOf(response.statusCode());
        }
        JsonNode error = Api.jsonBody(response);
        JsonNode params = error.path("params");
        StringBuilder failure = new StringBuilder(response.statusCode() + " " + error.path("error").asText());
        for (String param : List.of("field", "type")) {
            if (params.has(param)) {
                failure.append(' ').append(params.get(param).asText());
            }
        }
        return failure.toString();
    }

    private static String urlEncoded(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static HttpResponse<String> sendTo(Api api, String endpoint, String query) throws Exception {
        int space = endpoint.indexOf(' ');
        String path = endpoint.substring(space + 1).replace("{id}", uuidOf("x")).replace("{userId}", "x")
                .replace("{list}", "org-units") + "?" + query;
        return switch (endpoint.substring(0, space)) {
            case "GET" -> api.sendGet(path);
            case "DELETE" -> api.sendDelete(path);
            case "PUT" -> api.putJson(path, "");
            default -> path.startsWith("/imports/csv/") ? api.postBytes(path, "text/csv; charset=UTF-8", NO_ROWS)
                    : api.postJson(path, "");
        };
    }

    private static HttpResponse<String> postCsv(Api api, String query) throws Exception {
        return api.postBytes("/imports/csv/org-units?" + query, "text/csv; charset=UTF-8",
                "externalId,primaryLanguage,name\r\nU1,ja,病棟\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private static String idOf(Api api, String resourceType, String externalId) throws Exception {
        return Api.jsonBody(api.sendGet("/external-ids/lookup?resourceType=" + resourceType
                + "&source=import&externalId="
                + externalId)).get("resourceId").asText();
    }

    @Test
    void aBooleanOtherThanTrueOrFalseFailsAndWritesNothing() throws Exception {
        Api api = TestRealm.withEmployer("query-boolean").api;
        okBody(api.postJson("/imports", SETUP));
        String person = idOf(api, "PERSON", "P1");
        ObjectNode before = RealmExportIT.exportRealm(api);

        // Quarkus REST read each of these as false, so the import wrote the row. JSON has only true and false in
        // lower case.
        for (String dryRun : List.of("dryRun=abc", "dryRun=", "dryRun", "dryRun=True", "dryRun=TRUE", "dryRun=1",
                "dryRun=yes", "dryRun=%20true", "dryRun=true%20", "dryRun=%22true%22")) {
            assertEquals("400 invalid.type dryRun boolean",
                    failureOf(postCsv(api, "effectiveDate=2026-04-01&" + dryRun)), dryRun);
        }
        assertEquals("400 invalid.type dryRun boolean", failureOf(api.postJson("/attribute-sync/run?dryRun=abc", "")));
        assertEquals("400 invalid.type clearKeycloakName boolean",
                failureOf(api.postJson("/people/" + person + "/mask?clearKeycloakName=yes", "")));
        assertEquals("400 invalid.type replace boolean",
                failureOf(api.postJson("/restore?replace=abc", before.toString())));
        for (String query : List.of("roots=abc", "roots=", "roots", "roots=False")) {
            assertEquals("400 invalid.type roots boolean", failureOf(api.sendGet("/org-units?" + query)), query);
        }
        // Quarkus REST read these as no value, so the list had every unit.
        for (String query : List.of("lateral=abc", "lateral=", "lateral", "lateral=TRUE")) {
            assertEquals("400 invalid.type lateral boolean", failureOf(api.sendGet("/org-units?" + query)), query);
        }
        assertEquals("dryRun は boolean 型の値にしてください。別の型の値は変換しません。本文の \"3\" は数値ではなく、3.0 は整数ではありません。"
                + "クエリの数値は JSON と同じ形で、0 から 9 の数字だけで書いてください。クエリの真偽値は小文字の true か false にしてください。",
                Api.jsonBody(api.withAcceptLanguage("ja").postBytes("/imports/csv/org-units?effectiveDate=2026-04-01"
                        + "&dryRun=True", "text/csv; charset=UTF-8", NO_ROWS)).get("message").asText());
        assertEquals(before, RealmExportIT.exportRealm(api));

        JsonNode dryRun = okBody(postCsv(api, "effectiveDate=2026-04-01&dryRun=true"));
        assertTrue(dryRun.get("dryRun").asBoolean(), dryRun.toString());
        assertEquals(before, RealmExportIT.exportRealm(api));
        JsonNode applied = okBody(postCsv(api, "effectiveDate=2026-04-01&dryRun=false"));
        assertFalse(applied.get("dryRun").asBoolean(), applied.toString());
        assertNotEquals(before, RealmExportIT.exportRealm(api));
    }

    @Test
    void anEmptyTextFailsAndWritesNothing() throws Exception {
        Api api = TestRealm.withEmployer("query-text").api;
        okBody(api.postJson("/imports", SETUP));
        ObjectNode before = RealmExportIT.exportRealm(api);

        // Quarkus REST read each of these as no value. So the list had the units of today, every person, or the
        // first page, and the import had no source.
        assertEquals("400 invalid.blank asOf", failureOf(api.sendGet("/org-units?asOf=")));
        assertEquals("400 invalid.blank q", failureOf(api.sendGet("/people?q=")));
        assertEquals("400 invalid.blank q", failureOf(api.sendGet("/people?q")));
        assertEquals("400 invalid.blank after", failureOf(api.sendGet("/people?after=")));
        assertEquals("400 invalid.blank source", failureOf(postCsv(api, "effectiveDate=2026-04-01&source=")));
        // This said that the date was missing.
        assertEquals("400 invalid.blank effectiveDate", failureOf(postCsv(api, "effectiveDate=")));
        assertEquals("400 invalid.required effectiveDate", failureOf(postCsv(api, "dryRun=true")));
        assertEquals("400 invalid.blank changeOrder", failureOf(postCsv(api, "effectiveDate=2026-04-01&changeOrder=")));
        assertEquals("q を空や空白だけにすることはできません。値がないときは、本文では null にし、クエリではパラメーターを省いてください。",
                Api.jsonBody(api.withAcceptLanguage("ja").sendGet("/people?q=")).get("message").asText());
        assertEquals("q must not be empty or only spaces. For no value, use null in a body, and leave the parameter "
                + "out of a query.",
                Api.jsonBody(api.withAcceptLanguage("en").sendGet("/people?q=")).get("message").asText());
        assertEquals(before, RealmExportIT.exportRealm(api));

        String hospital = idOf(api, "ORG_UNIT", "H");
        // The realm also has the unit of its legal entity.
        assertEquals(List.of("法人", "病院"),
                Api.namesOf(Api.jsonBody(api.sendGet("/org-units?asOf=2026-04-01&roots=true"))));
        assertEquals(3, Api.jsonBody(api.sendGet("/org-units?asOf=2026-04-01&roots=false")).size());
        assertEquals(List.of("法人"),
                Api.namesOf(Api.jsonBody(api.sendGet("/org-units?asOf=2026-04-01&legalEntity=true"))));
        assertEquals(2, Api.jsonBody(api.sendGet("/org-units?asOf=2026-04-01&legalEntity=false")).size());
        assertEquals(List.of("法人"), Api.namesOf(Api.jsonBody(api.sendGet("/org-units?asOf=2020-03-31"))));
        assertEquals(1, Api.jsonBody(api.sendGet("/org-units/" + hospital
                + "/members?asOf=2026-04-01&includeDescendants=true")).size());
        assertEquals(0, Api.jsonBody(api.sendGet("/org-units/" + hospital
                + "/members?asOf=2026-04-01&includeDescendants=false")).size());
        assertEquals(1, api.readCount("/people/count?q=" + urlEncoded("山田")));
        assertEquals(0, api.readCount("/people/count?q=" + urlEncoded("佐藤")));
        okBody(postCsv(api, "effectiveDate=2026-04-01&source=hr"));
        assertEquals(200, api.sendGet("/external-ids/lookup?resourceType=ORG_UNIT&source=hr&externalId=U1")
                .statusCode());
    }

    // A text of only spaces is blank as String.isBlank says, in a body and in a query. A no-break space is not one.
    @Test
    void aTextOfOnlySpacesFailsAsInABody() throws Exception {
        Api api = TestRealm.newRealm("query-spaces").api;

        for (String spaces : List.of(" ", "   ", "\t", "\n", "\u3000", " \t\u3000")) {
            assertEquals("400 invalid.blank title", failureOf(api.postJson("/change-orders",
                    "{\"title\": \"" + spaces.replace("\t", "\\t").replace("\n", "\\n") + "\"}")), spaces);
            assertEquals("400 invalid.blank q", failureOf(api.sendGet("/people?q=" + urlEncoded(spaces))), spaces);
        }
        for (String text : List.of("\u00A0", "a b")) {
            assertEquals("400 invalid.required effectiveDate", failureOf(api.postJson("/change-orders",
                    "{\"title\": \"" + text + "\"}")), text);
        }
        // A search keeps no text, so it takes the spaces around a text.
        for (String text : List.of("\u00A0", " a ")) {
            assertEquals("200", failureOf(api.sendGet("/people?q=" + urlEncoded(text))), text);
        }
    }

    // An ID that the extension makes is the text of a UUID in lower case, in a query and in a body.
    @Test
    void anIdInAnotherFormFailsAsInABody() throws Exception {
        Api api = TestRealm.withEmployer("query-ids").api;
        String unit = createdId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"x\"}}, \"validFrom\": \"2026-04-01\"}"));

        for (String bad : List.of("nope", unit.toUpperCase(Locale.ROOT), "{" + unit + "}")) {
            String query = urlEncoded(bad);
            assertEquals("400 invalid.id orgUnitId", failureOf(api.sendGet("/assignments?orgUnitId=" + query)), bad);
            assertEquals("400 invalid.id employerId",
                    failureOf(api.sendGet("/periods-of-service?employerId=" + query)), bad);
            assertEquals("400 invalid.id personId", failureOf(api.sendGet("/employments?personId=" + query)), bad);
            assertEquals("400 invalid.id resourceId",
                    failureOf(api.sendGet("/external-ids?resourceType=ORG_UNIT&resourceId=" + query)), bad);
            assertEquals("400 invalid.id parentId", failureOf(api.postJson("/org-units", "{\"primaryLanguage\": "
                    + "\"ja\", \"names\": {\"ja\": {\"name\": \"y\"}}, \"validFrom\": \"2026-04-01\", \"parentId\": \""
                    + bad + "\"}")), bad);
        }
        assertEquals("200", failureOf(api.sendGet("/assignments?orgUnitId=" + unit)));
        // The change log also names a realm, whose ID Keycloak lets an administrator choose.
        assertEquals("200", failureOf(api.sendGet("/change-log?resourceId=nope")));
    }

    // A JSON import fails as a whole, as for a bad date. A CSV import names the row.
    @Test
    void anIdInAnotherFormFailsAnImport() throws Exception {
        Api api = TestRealm.newRealm("import-ids").api;

        assertEquals("400 invalid.id orgUnits[0].parentId", failureOf(api.postJson("/imports", "{\"effectiveDate\": "
                + "\"2026-04-01\", \"orgUnits\": [{\"externalId\": \"W\", \"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"病棟\"}}, \"parentId\": \"nope\"}]}")));
        HttpResponse<String> csv = api.postBytes("/imports/csv/org-units?effectiveDate=2026-04-01",
                "text/csv; charset=UTF-8", "externalId,primaryLanguage,name,parentId\r\nW,ja,病棟,nope\r\n"
                        .getBytes(StandardCharsets.UTF_8));
        assertEquals(400, csv.statusCode(), csv.body());
        JsonNode error = Api.jsonBody(csv).get("errors").get(0);
        assertEquals("invalid.id", error.get("error").asText(), csv.body());
        assertEquals("parentId", error.get("params").get("field").asText(), csv.body());
        assertEquals("nope", error.get("params").get("value").asText(), csv.body());
    }

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    // The check of a value is the same for every endpoint, and the other tests have each form of a bad value. Only
    // the type of a parameter comes from its endpoint, so one bad value shows it.
    @Test
    void everyTextAndBooleanParameterIsChecked() throws Exception {
        Api api = TestRealm.newRealm("query-values").api;
        ObjectNode before = RealmExportIT.exportRealm(api);

        for (Map.Entry<String, List<String>> endpoint : TEXTS.entrySet()) {
            for (String name : endpoint.getValue()) {
                assertEquals("400 invalid.blank " + name, failureOf(sendTo(api, endpoint.getKey(), name + "=")),
                        endpoint.getKey() + " " + name);
            }
        }
        for (Map.Entry<String, List<String>> endpoint : BOOLEANS.entrySet()) {
            for (String name : endpoint.getValue()) {
                assertEquals("400 invalid.type " + name + " boolean",
                        failureOf(sendTo(api, endpoint.getKey(), name + "=abc")), endpoint.getKey() + " " + name);
            }
        }
        assertEquals(before, RealmExportIT.exportRealm(api));

        // The endpoint gets a value of the right form, and then answers as before.
        for (Map.Entry<String, List<String>> endpoint : TEXTS.entrySet()) {
            for (String name : endpoint.getValue()) {
                String failure = failureOf(sendTo(api, endpoint.getKey(), name + "=" + GOOD.getOrDefault(name, "x")));
                assertFalse(failure.equals("400 invalid.blank " + name), endpoint.getKey() + " " + name);
            }
        }
        for (Map.Entry<String, List<String>> endpoint : BOOLEANS.entrySet()) {
            for (String name : endpoint.getValue()) {
                for (String good : List.of("true", "false")) {
                    String failure = failureOf(sendTo(api, endpoint.getKey(), name + "=" + good));
                    assertFalse(failure.equals("400 invalid.type " + name + " boolean"),
                            endpoint.getKey() + " " + name + "=" + good);
                }
            }
        }
    }

    @Test
    void theFirstParameterInTheOrderOfNamesFails() throws Exception {
        Api api = TestRealm.newRealm("query-values-order").api;

        assertEquals("400 invalid.type max integer", failureOf(api.sendGet("/people?q=&max=abc")));
        assertEquals("400 invalid.blank asOf", failureOf(api.sendGet("/org-units?roots=abc&asOf=")));
        assertEquals("400 invalid.parameter_twice roots", failureOf(api.sendGet("/org-units?roots=abc&roots=abc")));
        assertEquals("400 invalid.unknown_parameter a", failureOf(api.sendGet("/org-units?roots=abc&a=1")));
    }
}
