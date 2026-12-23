package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChangeOrdersIT {

    private static TestRealm realm;
    private static TestRealm otherRealm;
    private static Api api;
    private static String director;
    private static String hr;

    @BeforeAll
    static void createRealms() {
        realm = TestRealm.newRealm("change-orders");
        otherRealm = TestRealm.newRealm("change-orders");
        api = realm.api;
        director = realm.createUser("director");
        hr = realm.createUser("hr-staff");
    }

    private static JsonNode createdBody(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static String errorOf(int status, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        return Api.jsonBody(response).get("error").asText();
    }

    @Test
    void createsReadsUpdatesAndDeletesAnOrder() throws Exception {
        JsonNode order = createdBody(api.postJson("/change-orders",
                "{\"number\": \"2026-0042\", \"kind\": \"personnel\", "
                + "\"title\": \"2026年4月定期異動\", \"note\": \"理事会承認済み\", \"orderDate\": \"2026-03-15\", "
                + "\"effectiveDate\": \"2026-04-01\", \"approverUserId\": \"" + director + "\", "
                + "\"requesterUserId\": \"" + hr + "\", \"externalReference\": \"稟議-123\"}"));
        String id = order.get("id").asText();

        assertEquals("2026年4月定期異動", order.get("title").asText());
        assertEquals("2026-03-15", order.get("orderDate").asText());
        assertEquals("2026-04-01", order.get("effectiveDate").asText());
        assertEquals(director, order.get("approverUserId").asText());
        assertEquals(hr, order.get("requesterUserId").asText());
        assertEquals("稟議-123", order.get("externalReference").asText());
        assertTrue(order.get("createdAt").asText().endsWith("Z"));
        assertEquals(order, Api.jsonBody(api.sendGet("/change-orders/" + id)));

        HttpResponse<String> response = api.putWithVersion("/change-orders/" + id,
                "{\"number\": \"2026-0042\", \"title\": \"訂正後\", \"effectiveDate\": \"2026-05-01\"}");
        assertEquals(200, response.statusCode(), response.body());
        JsonNode changed = Api.jsonBody(response);
        assertEquals("訂正後", changed.get("title").asText());
        assertFalse(changed.has("approverUserId"));
        assertEquals(order.get("createdAt"), changed.get("createdAt"));
        assertEquals(changed, Api.jsonBody(api.sendGet("/change-orders/" + id)));

        assertEquals(204, api.deleteWithVersion("/change-orders/" + id).statusCode());
        assertEquals("change_order.not_found", errorOf(404, api.sendGet("/change-orders/" + id)));
    }

    @Test
    void anEmptyNoteOrTextFails() throws Exception {
        for (String field : List.of("note", "externalReference", "title", "number", "kind", "approverUserId")) {
            for (String empty : List.of("", "  ")) {
                String title = field.equals("title") ? "" : "\"title\": \"空\", ";
                HttpResponse<String> response = api.postJson("/change-orders", "{" + title
                        + "\"effectiveDate\": \"2027-04-01\", \"" + field + "\": \"" + empty + "\"}");
                assertEquals("invalid.blank", errorOf(400, response), field);
                assertEquals(field, Api.jsonBody(response).get("params").get("field").asText());
            }
        }
        JsonNode order = createdBody(api.postJson("/change-orders", "{\"title\": \"空\", \"note\": \"メモ\", "
                + "\"effectiveDate\": \"2027-04-01\"}"));
        String path = "/change-orders/" + order.get("id").asText();

        assertEquals("invalid.blank", errorOf(400, api.putWithVersion(path, "{\"title\": \"空\", \"note\": \"\", "
                + "\"effectiveDate\": \"2027-04-01\"}")));
        assertEquals("メモ", Api.jsonBody(api.sendGet(path)).get("note").asText());
        HttpResponse<String> cleared = api.putWithVersion(path, "{\"title\": \"空\", \"note\": null, "
                + "\"effectiveDate\": \"2027-04-01\"}");
        assertEquals(200, cleared.statusCode(), cleared.body());
        assertFalse(Api.jsonBody(cleared).has("note"));
    }

    @Test
    void anExternalReferenceFitsItsColumnOf255Characters() throws Exception {
        // An emoji is one character in the column, though Java holds it in two chars.
        String fits = "😀".repeat(255);
        String body = "{\"title\": \"参照\", \"effectiveDate\": \"2027-04-01\", \"externalReference\": \"%s\"}";
        JsonNode order = createdBody(api.postJson("/change-orders", body.formatted(fits)));
        assertEquals(fits, order.get("externalReference").asText());
        String path = "/change-orders/" + order.get("id").asText();

        for (String tooLong : List.of("😀".repeat(256), "x".repeat(256))) {
            HttpResponse<String> response = api.postJson("/change-orders", body.formatted(tooLong));
            assertEquals("invalid.too_long", errorOf(400, response));
            JsonNode params = Api.jsonBody(response).get("params");
            assertEquals("externalReference", params.get("field").asText());
            assertEquals("255", params.get("max").asText());
            assertEquals("invalid.too_long", errorOf(400, api.putWithVersion(path, body.formatted(tooLong))));
        }
        assertEquals(fits, Api.jsonBody(api.sendGet(path)).get("externalReference").asText());
    }

    @Test
    void recordsThatAnOrderWasAnnounced() throws Exception {
        JsonNode order = createdBody(api.postJson("/change-orders",
                "{\"title\": \"内示\", \"effectiveDate\": \"2027-04-01\"}"));
        String id = order.get("id").asText();
        assertFalse(order.has("announcedAt"));
        // A request cannot set the announcement.
        assertFalse(createdBody(api.postJson("/change-orders", "{\"title\": \"x\", \"effectiveDate\": \"2027-04-01\", "
                + "\"announcedAt\": \"2020-01-01T00:00:00Z\"}")).has("announcedAt"));

        HttpResponse<String> response = api.postWithVersion("/change-orders/" + id + "/announce", "");

        assertEquals(200, response.statusCode(), response.body());
        JsonNode announced = Api.jsonBody(response);
        assertTrue(announced.get("announcedAt").asText().endsWith("Z"));
        assertFalse(announced.get("announcedByUserId").asText().isEmpty());
        assertEquals(announced, Api.jsonBody(api.sendGet("/change-orders/" + id)));
        // A replace keeps it.
        assertEquals(announced.get("announcedAt"), Api.jsonBody(api.putWithVersion("/change-orders/" + id,
                "{\"title\": \"発令\", \"effectiveDate\": \"2027-04-01\"}")).get("announcedAt"));
        assertEquals(List.of("CREATE", "UPDATE", "UPDATE"), Api.jsonBody(api.sendGet(
                "/change-log?resourceType=FUHITO_CHANGE_ORDER&resourceId=" + id)).findValuesAsText("operation"));

        assertEquals("change_order.already_announced", errorOf(409, api.postWithVersion("/change-orders/" + id + "/announce", "")));
        assertEquals("change_order.not_found", errorOf(404, api.postWithVersion("/change-orders/nope/announce", "")));
        assertEquals("change_order.not_found",
                errorOf(404, otherRealm.api.postWithVersion("/change-orders/" + id + "/announce", "")));
    }

    @Test
    void anOrderThatWasAnnouncedOrHasWritesKeepsItsDateItsApproverAndItsRequester() throws Exception {
        String body = "{\"title\": \"%s\", \"effectiveDate\": \"%s\", \"approverUserId\": %s, "
                + "\"requesterUserId\": %s}";
        String approver = "\"" + director + "\"";
        String requester = "\"" + hr + "\"";
        String announced = createdBody(api.postJson("/change-orders", body.formatted("公表", "2027-04-01", approver,
                requester))).get("id").asText();
        String written = createdBody(api.postJson("/change-orders", body.formatted("記録", "2027-04-01", approver,
                requester))).get("id").asText();
        String unused = createdBody(api.postJson("/change-orders", body.formatted("下書き", "2027-04-01", approver,
                requester))).get("id").asText();
        assertEquals(200, api.postWithVersion("/change-orders/" + announced + "/announce", "").statusCode());
        createdBody(api.postJson("/people?changeOrder=" + written,
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"異動する人\"}}}"));

        for (String id : List.of(announced, written)) {
            String path = "/change-orders/" + id;
            for (List<String> change : List.of(
                    List.of("effectiveDate", body.formatted("訂正", "2027-05-01", approver, requester)),
                    List.of("approverUserId", body.formatted("訂正", "2027-04-01", requester, requester)),
                    List.of("approverUserId", body.formatted("訂正", "2027-04-01", "null", requester)),
                    List.of("requesterUserId", body.formatted("訂正", "2027-04-01", approver, "null")))) {
                HttpResponse<String> fixed = api.putWithVersion(path, change.get(1));
                assertEquals("change_order.value_fixed", errorOf(409, fixed));
                assertEquals(id, Api.jsonBody(fixed).get("params").get("id").asText());
                assertEquals(change.get(0), Api.jsonBody(fixed).get("params").get("field").asText());
            }
            // Every other value still changes.
            HttpResponse<String> changed = api.putWithVersion(path, "{\"title\": \"訂正\", \"note\": \"誤字の訂正\", "
                    + "\"orderDate\": \"2027-03-15\", \"effectiveDate\": \"2027-04-01\", \"approverUserId\": "
                    + approver + ", \"requesterUserId\": " + requester + "}");
            assertEquals(200, changed.statusCode(), changed.body());
            JsonNode order = Api.jsonBody(changed);
            assertEquals(List.of("訂正", "誤字の訂正", "2027-03-15", director, hr), List.of("title", "note",
                    "orderDate", "approverUserId", "requesterUserId").stream()
                    .map(field -> order.get(field).asText()).toList());
        }
        HttpResponse<String> changed = api.putWithVersion("/change-orders/" + unused,
                body.formatted("下書き", "2027-05-01", requester, "null"));
        assertEquals(200, changed.statusCode(), changed.body());
        assertEquals("2027-05-01", Api.jsonBody(changed).get("effectiveDate").asText());
    }

    @Test
    void anOrderKeepsAUserThatKeycloakRemoved() throws Exception {
        String gone = realm.createUser("left-the-company");
        String path = "/change-orders/" + createdBody(api.postJson("/change-orders", "{\"title\": \"承認\", "
                + "\"effectiveDate\": \"2027-04-01\", \"approverUserId\": \"" + gone + "\"}")).get("id").asText();
        realm.removeUser(gone);

        HttpResponse<String> changed = api.putWithVersion(path, "{\"title\": \"訂正\", "
                + "\"effectiveDate\": \"2027-04-01\", \"approverUserId\": \"" + gone + "\"}");

        assertEquals(200, changed.statusCode(), changed.body());
        assertEquals(List.of("訂正", gone),
                List.of(Api.jsonBody(changed).get("title").asText(),
                        Api.jsonBody(changed).get("approverUserId").asText()));
        // The user is not one that another field can take.
        assertEquals("change_order.user_unknown", errorOf(400, api.putWithVersion(path, "{\"title\": \"訂正\", "
                + "\"effectiveDate\": \"2027-04-01\", \"approverUserId\": \"" + gone + "\", "
                + "\"requesterUserId\": \"" + gone + "\"}")));
    }

    @Test
    void aNoteHasAtMost4000Characters() throws Exception {
        String body = "{\"title\": \"備考\", \"effectiveDate\": \"2027-04-01\", \"note\": \"%s\"}";
        String fits = "😀".repeat(4000);
        JsonNode order = createdBody(api.postJson("/change-orders", body.formatted(fits)));
        assertEquals(fits, order.get("note").asText());
        String path = "/change-orders/" + order.get("id").asText();

        for (String tooLong : List.of("😀".repeat(4001), "x".repeat(4001))) {
            HttpResponse<String> response = api.postJson("/change-orders", body.formatted(tooLong));
            assertEquals("invalid.too_long", errorOf(400, response));
            assertEquals("note", Api.jsonBody(response).get("params").get("field").asText());
            assertEquals("4000", Api.jsonBody(response).get("params").get("max").asText());
            assertEquals("invalid.too_long", errorOf(400, api.putWithVersion(path, body.formatted(tooLong))));
        }
        assertEquals(fits, Api.jsonBody(api.sendGet(path)).get("note").asText());
    }

    @Test
    void listsOrdersByEffectiveDate() throws Exception {
        TestRealm listRealm = TestRealm.newRealm("change-orders-list");
        for (String date : List.of("2026-04-01", "2027-04-01", "2026-10-01")) {
            createdBody(listRealm.api.postJson("/change-orders", "{\"title\": \"" + date + "\", \"effectiveDate\": \"" + date + "\"}"));
        }

        assertEquals(List.of("2027-04-01", "2026-10-01", "2026-04-01"),
                Api.jsonBody(listRealm.api.sendGet("/change-orders")).findValuesAsText("title"));
        assertEquals(List.of("2026-10-01"),
                Api.jsonBody(listRealm.api.sendGet("/change-orders?from=2026-04-02&to=2027-04-01"))
                        .findValuesAsText("title"));
        assertEquals(List.of("2026-10-01"),
                Api.jsonBody(listRealm.api.sendGet("/change-orders?first=1&max=1")).findValuesAsText("title"));
        assertEquals(400, listRealm.api.sendGet("/change-orders?from=nope").statusCode());
        assertEquals(3, listRealm.api.readCount("/change-orders/count"));
        assertEquals(1, listRealm.api.readCount("/change-orders/count?from=2026-04-02&to=2027-04-01"));
        assertEquals(400, listRealm.api.sendGet("/change-orders/count?to=nope").statusCode());
    }

    @Test
    void anOrgUnitThatAnOrderIsForCannotBeDeleted() throws Exception {
        String ward = createdBody(api.postJson("/org-units", "{\"validFrom\": \"2020-04-01\", "
                + "\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}}")).get("id").asText();
        String body = "{\"title\": \"x\", \"effectiveDate\": \"2026-04-01\", \"orgUnitId\": \"" + ward + "\"}";
        JsonNode order = createdBody(api.postJson("/change-orders", body));
        String path = "/change-orders/" + order.get("id").asText();
        assertEquals(ward, order.get("orgUnitId").asText());
        assertEquals(ward, Api.jsonBody(api.sendGet(path)).get("orgUnitId").asText());

        HttpResponse<String> used = api.deleteWithVersion("/org-units/" + ward);
        assertEquals("org_unit.in_use", errorOf(409, used));
        assertEquals("changeOrders", Api.jsonBody(used).get("params").get("uses").asText());
        assertEquals("change_order.org_unit_unknown", errorOf(400, otherRealm.api.postJson("/change-orders", body)));

        HttpResponse<String> cleared = api.putWithVersion(path,
                "{\"title\": \"x\", \"effectiveDate\": \"2026-04-01\"}");
        assertEquals(200, cleared.statusCode(), cleared.body());
        assertFalse(Api.jsonBody(cleared).hasNonNull("orgUnitId"));
        assertEquals(204, api.deleteWithVersion("/org-units/" + ward).statusCode());
    }

    @Test
    void rejectsBadRequests() throws Exception {
        createdBody(api.postJson("/change-orders", "{\"number\": \"TAKEN\", \"title\": \"x\", \"effectiveDate\": \"2026-04-01\"}"));

        assertEquals("change_order.number_taken", errorOf(409, api.postJson("/change-orders",
                "{\"number\": \"TAKEN\", \"title\": \"y\", \"effectiveDate\": \"2026-04-01\"}")));
        assertEquals("invalid.required", errorOf(400, api.postJson("/change-orders", "{\"title\": \"x\"}")));
        assertEquals("invalid.required", errorOf(400, api.postJson("/change-orders", "{\"effectiveDate\": \"2026-04-01\"}")));
        assertEquals("change_order.user_unknown", errorOf(400, api.postJson("/change-orders",
                "{\"title\": \"x\", \"effectiveDate\": \"2026-04-01\", \"approverUserId\": \"nobody\"}")));
    }

    @Test
    void oneRealmDoesNotSeeTheOrdersOrUsersOfAnother() throws Exception {
        String body = "{\"number\": \"PER-REALM\", \"title\": \"x\", \"effectiveDate\": \"2026-04-01\"}";
        String id = createdBody(api.postJson("/change-orders", body)).get("id").asText();

        assertEquals("change_order.not_found", errorOf(404, otherRealm.api.sendGet("/change-orders/" + id)));
        assertEquals("change_order.not_found", errorOf(404, otherRealm.api.putWithVersion("/change-orders/" + id, body)));
        assertEquals("change_order.not_found", errorOf(404, otherRealm.api.deleteWithVersion("/change-orders/" + id)));
        assertFalse(Api.jsonBody(otherRealm.api.sendGet("/change-orders")).findValuesAsText("id").contains(id));
        assertEquals("change_order.user_unknown", errorOf(400, otherRealm.api.postJson("/change-orders",
                "{\"title\": \"x\", \"effectiveDate\": \"2026-04-01\", \"approverUserId\": \"" + director + "\"}")));
        createdBody(otherRealm.api.postJson("/change-orders", body));
    }
}
