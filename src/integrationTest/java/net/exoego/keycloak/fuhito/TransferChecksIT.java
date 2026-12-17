package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreIds.uuidOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * A transfer checks its values before it writes anything. A transfer of every person of an employer checks them also
 * when nobody moves.
 */
class TransferChecksIT {

    private static TestRealm realm;
    private static Api api;
    private static String company;
    private static String dormant;
    private static String corporation;
    private static String later;
    private static String ward;

    @BeforeAll
    static void createRealm() throws Exception {
        realm = TestRealm.newRealm("transfer-checks");
        api = realm.api;
        company = realm.legalEntity("株式会社Yサービス");
        dormant = realm.legalEntity("休眠会社");
        corporation = realm.legalEntity("医療法人X会");
        later = createdBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": "
                + "\"新会社\"}}, \"unitType\": \"legal-entity\", \"validFrom\": \"2030-04-01\"}")).get("id").asText();
        ward = createdBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": "
                + "\"病棟\"}}, \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        realm.refItem("END_REASON", "merger", "合併");
        String closed = realm.refItem("END_REASON", "closed", "使わない理由");
        assertEquals(200, api.putWithVersion("/ref-items/" + closed, "{\"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"使わない理由\"}}, \"active\": false}").statusCode());
        createdBody(api.postJson("/periods-of-service",
                "{\"userId\": \"" + realm.createUser("sato") + "\", \"employerId\": \""
                + company + "\", \"validFrom\": \"2020-04-01\"}"));
    }

    private static JsonNode createdBody(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static String mergerBody(String from, String to, String endReason, boolean endEmployer) {
        return "{\"fromEmployerId\": \"" + from + "\", \"toEmployerId\": \"" + to + "\", \"validFrom\": "
                + "\"2027-04-01\", \"endReason\": \"" + endReason + "\", \"endEmployer\": " + endEmployer + "}";
    }

    // Each bad value of a merger from one employer, with the code of its error. The old employer must not end.
    private static Map<String, String> badValues(String from) {
        Map<String, String> requests = new HashMap<>();
        for (boolean endEmployer : List.of(false, true)) {
            requests.put(mergerBody(from, uuidOf("nope"), "merger", endEmployer), "period_of_service.employer_unknown");
            requests.put(mergerBody(from, later, "merger", endEmployer), "period_of_service.employer_unknown");
            requests.put(mergerBody(from, ward, "merger", endEmployer), "period_of_service.employer_not_legal_entity");
            requests.put(mergerBody(from, from, "merger", endEmployer), "period_of_service.same_employer");
            requests.put(mergerBody(from, corporation, "nope", endEmployer), "ref_item.unknown");
            requests.put(mergerBody(from, corporation, "closed", endEmployer), "ref_item.unknown");
        }
        return requests;
    }

    private static void failsAndWritesNothing(Map<String, String> requests) throws Exception {
        ObjectNode before = RealmExportIT.exportRealm(api);
        Map<String, String> expected = new TreeMap<>();
        Map<String, String> actual = new TreeMap<>();
        for (var request : requests.entrySet()) {
            HttpResponse<String> response = api.postJson("/periods-of-service/transfers", request.getKey());
            expected.put(request.getKey(), "400 " + request.getValue());
            actual.put(request.getKey(), response.statusCode() + " " + Api.jsonBody(response).path("error").asText());
        }
        assertEquals(expected, actual);
        assertEquals(before, RealmExportIT.exportRealm(api));
    }

    @Test
    void aMergerThatMovesNobodyFailsOnABadValueAndWritesNothing() throws Exception {
        Map<String, String> requests = badValues(dormant);
        for (boolean endEmployer : List.of(false, true)) {
            requests.put(mergerBody(uuidOf("nope"), corporation, "merger", endEmployer),
                    "period_of_service.employer_unknown");
            requests.put(mergerBody(later, corporation, "merger", endEmployer), "period_of_service.employer_unknown");
            requests.put(mergerBody(ward, corporation, "merger", endEmployer),
                    "period_of_service.employer_not_legal_entity");
        }
        failsAndWritesNothing(requests);
    }

    @Test
    void aMergerThatMovesPeopleFailsOnTheSameValues() throws Exception {
        failsAndWritesNothing(badValues(company));
    }

    @Test
    void aGoodMergerThatMovesNobodyStillSucceeds() throws Exception {
        String empty = TestRealm.legalEntity(api, "空の会社");
        ObjectNode before = RealmExportIT.exportRealm(api);

        JsonNode nobody = createdBody(api.postJson("/periods-of-service/transfers", mergerBody(empty, corporation,
                "merger", false)));
        assertEquals(0, nobody.get("transferred").asInt());
        assertFalse(nobody.has("endedEmployer"));
        assertEquals(before, RealmExportIT.exportRealm(api));

        // The old employer still ends, as the request asks.
        JsonNode ended = createdBody(api.postJson("/periods-of-service/transfers",
                mergerBody(empty, corporation, "merger", true)));
        assertEquals(0, ended.get("transferred").asInt());
        assertEquals("2027-04-01", ended.get("endedEmployer").get("validTo").asText());
    }

    private interface Request {
        HttpResponse<String> sendRequest() throws Exception;
    }

    private static String closingOn(Api on, String name) throws Exception {
        String id = TestRealm.legalEntity(on, name);
        assertEquals(200, on.putWithVersion("/org-units/" + id + "/end", "{\"validTo\": \"2030-04-01\"}")
                .statusCode());
        return id;
    }

    private static String periodOfService(Api on, String userId, String employerId, String fields) throws Exception {
        return createdBody(on.postJson("/periods-of-service",
                "{\"userId\": \"" + userId + "\", \"employerId\": \"" + employerId
                + "\", " + fields + "}")).get("id").asText();
    }

    private static Request transferRequest(Api on, String periodOfServiceId, String employerId) {
        return () -> on.postWithVersion("/periods-of-service/" + periodOfServiceId + "/transfer", "{\"employerId\": \""
                + employerId + "\", \"validFrom\": \"2027-04-01\"}");
    }

    private static String failureOf(HttpResponse<String> response) throws Exception {
        JsonNode error = Api.jsonBody(response);
        Map<String, String> params = new TreeMap<>();
        error.path("params").properties().forEach(param -> params.put(param.getKey(), param.getValue().asText()));
        return response.statusCode() + " " + error.path("error").asText() + " " + params;
    }

    // The requests run in the order given.
    private static void eachFailsAndWritesNothing(String failure, List<Map.Entry<String, Request>> requests)
            throws Exception {
        ObjectNode before = RealmExportIT.exportRealm(api);
        Map<String, String> expected = new TreeMap<>();
        Map<String, String> actual = new TreeMap<>();
        for (var request : requests) {
            expected.put(request.getKey(), failure);
            actual.put(request.getKey(), failureOf(request.getValue().sendRequest()));
        }
        assertEquals(expected, actual);
        assertEquals(before, RealmExportIT.exportRealm(api));
    }

    @Test
    void aTransferToAnEmployerThatEndsFirstFailsAndWritesNothing() throws Exception {
        String hospital = TestRealm.legalEntity(api, "X病院");
        String closing = closingOn(api, "閉鎖予定の会社");
        // The first period of service ends in time, so a merger fails only on a later one.
        periodOfService(api, realm.createUser("in-time"), hospital,
                "\"validFrom\": \"2019-04-01\", \"validTo\": \"2030-04-01\"");
        String open = periodOfService(api, realm.createUser("open"), hospital, "\"validFrom\": \"2020-04-01\"");
        String late = periodOfService(api, realm.createUser("late"), hospital,
                "\"validFrom\": \"2020-04-01\", \"validTo\": \"2031-04-01\"");

        eachFailsAndWritesNothing("409 period_of_service.employer_ends {date=2030-04-01, employerId=" + closing + "}",
                List.of( Map.entry("open", transferRequest(api, open, closing)),
                Map.entry("late", transferRequest(api, late, closing)),
                Map.entry("merger", () -> api.postJson("/periods-of-service/transfers",
                        mergerBody(hospital, closing, "merger", false)))));
    }

    @Test
    void aTransferOfTermsWhoseContractEndsBeforeTheDateFailsAndWritesNothing() throws Exception {
        String clinic = TestRealm.legalEntity(api, "Xクリニック");
        // A contract that ends on the date is fine, so a merger fails only on a later period of service.
        periodOfService(api, realm.createUser("on-the-date"), clinic,
                "\"validFrom\": \"2019-04-01\", \"contractEndDate\": \"2027-04-01\"");
        String ended = periodOfService(api, realm.createUser("contract-ended"), clinic,
                "\"validFrom\": \"2020-04-01\", \"contractEndDate\": \"2025-03-31\"");

        eachFailsAndWritesNothing(
                "400 period_of_service.contract_end_before_terms {contractEndDate=2025-03-31, validFrom=2027-04-01}",
                List.of(
                        Map.entry("transfer", transferRequest(api, ended, corporation)),
                        Map.entry("merger", () -> api.postJson("/periods-of-service/transfers",
                                mergerBody(clinic, corporation, "merger", false)))));
    }

    @Test
    void aTransferToAnEmployerThatHoldsLongEnoughWorksAndItsExportRestores() throws Exception {
        TestRealm scratch = TestRealm.newRealm("transfer-checks-in-time");
        try {
            Api on = scratch.api;
            String hospital = TestRealm.legalEntity(on, "X病院");
            String clinic = TestRealm.legalEntity(on, "Xクリニック");
            String closing = closingOn(on, "閉鎖予定の会社");
            scratch.refItem("END_REASON", "merger", "合併");
            String one = periodOfService(on, scratch.createUser("one"), hospital,
                    "\"validFrom\": \"2020-04-01\", \"validTo\": \"2030-04-01\", \"contractEndDate\": \"2027-04-01\"");
            periodOfService(on, scratch.createUser("early"), clinic,
                    "\"validFrom\": \"2020-04-01\", \"validTo\": \"2029-04-01\"");
            periodOfService(on, scratch.createUser("last-day"), clinic,
                    "\"validFrom\": \"2020-04-01\", \"validTo\": \"2030-04-01\"");

            JsonNode started = createdBody(transferRequest(on, one, closing).sendRequest()).get("started");
            assertEquals(closing, started.get("employerId").asText());
            assertEquals("2030-04-01", started.get("validTo").asText());
            assertEquals("2027-04-01", started.get("terms").get(0).get("contractEndDate").asText());
            JsonNode merger = createdBody(on.postJson("/periods-of-service/transfers", mergerBody(clinic, closing,
                    "merger", false)));
            assertEquals(2, merger.get("transferred").asInt());

            ObjectNode before = RealmExportIT.exportRealm(on);
            HttpResponse<String> restored = on.postJson("/restore?replace=true", before.toString());
            assertEquals(200, restored.statusCode(), restored.body());
            assertEquals(before, RealmExportIT.exportRealm(on));
        } finally {
            scratch.removeRealm();
        }
    }
}
