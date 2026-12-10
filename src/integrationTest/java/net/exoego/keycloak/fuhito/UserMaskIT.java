package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserMaskIT {

    static JsonNode created(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.json(response);
    }

    // A period of service from 2020 to 2024 with every identifying value, an assignment, and a qualification.
    static List<String> hire(TestRealm realm, String userId, String unit, String staffNumber) throws Exception {
        Api api = realm.api;
        String periodOfService = created(api.post("/periods-of-service", "{\"userId\": \"" + userId
                + "\", \"validFrom\": \"2020-04-01\", \"validTo\": \"2024-04-01\", \"staffNumber\": \"" + staffNumber
                + "\", \"employmentType\": \"full-time\", \"attributes\": {\"住所\": \"東京都\"}, "
                + "\"externalId\": \"HR-" + staffNumber + "\", \"source\": \"hr\"}")).get("id").asText();
        assertEquals(200, api.putWithVersion("/periods-of-service/" + periodOfService + "/terms",
                "{\"validFrom\": \"2022-04-01\", "
                + "\"employmentType\": \"full-time\", \"status\": \"ON_LEAVE\", \"leaveReason\": \"sick-leave\", \"attributes\": {\"理由\": \"育休\"}}").statusCode());
        assertEquals(200, api.putWithVersion("/periods-of-service/" + periodOfService + "/end",
                "{\"validTo\": \"2024-04-01\", \"endReason\": \"dismissal\"}").statusCode());
        String assignment = created(api.post("/assignments", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \"" + unit + "\", \"validFrom\": \"2020-04-01\", \"jobTitle\": \"chief\", "
                + "\"occupation\": \"nurse\", \"primary\": true, \"attributes\": {\"内線\": \"ext-1234\"}, "
                + "\"externalId\": \"A-" + staffNumber + "\", \"source\": \"hr\"}")).get("id").asText();
        String qualification = created(api.post("/qualifications", "{\"userId\": \"" + userId
                + "\", \"kind\": \"license\", \"number\": \"第" + staffNumber + "号\", \"validFrom\": \"2010-05-01\", "
                + "\"attributes\": {\"発行\": \"東京都\"}}")).get("id").asText();
        return List.of(periodOfService, assignment, qualification);
    }

    static TestRealm realm() throws Exception {
        TestRealm realm = TestRealm.withEmployer("user-mask");
        realm.refItem("EMPLOYMENT_TYPE", "full-time", "常勤");
        realm.refItem("JOB_TITLE", "chief", "主任");
        realm.refItem("OCCUPATION", "nurse", "看護師");
        realm.refItem("QUALIFICATION", "license", "免許");
        realm.refItem("LEAVE_REASON", "sick-leave", "病気休職");
        realm.refItem("END_REASON", "dismissal", "解雇");
        realm.attribute("EMPLOYMENT_TERMS", "住所", "STRING");
        realm.attribute("EMPLOYMENT_TERMS", "理由", "STRING");
        realm.attribute("ASSIGNMENT", "内線", "STRING");
        realm.attribute("QUALIFICATION", "発行", "STRING");
        return realm;
    }

    @Test
    void maskingKeepsEveryRecordAndClearsWhatIdentifiesThePerson() throws Exception {
        TestRealm realm = realm();
        Api api = realm.api;
        String unit = created(api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        String left = realm.user("left");
        String other = realm.user("other");
        List<String> ids = hire(realm, left, unit, "N-001");
        List<String> otherIds = hire(realm, other, unit, "N-002");
        JsonNode otherBefore = Api.json(api.get("/users/" + other + "/history"));
        assertEquals("dismissal", otherBefore.get("periodsOfService").get(0).get("endReason").asText());
        assertFalse(Api.json(api.get("/users/" + left + "/history")).has("maskedAt"));
        HttpResponse<String> logBefore = api.get("/change-log?max=1000");

        HttpResponse<String> response = api.post("/users/" + left + "/mask", "");

        assertEquals(200, response.statusCode(), response.body());
        String maskedAt = Api.json(response).get("maskedAt").asText();
        assertTrue(maskedAt.endsWith("Z"));
        assertEquals(left, Api.json(response).get("userId").asText());

        // Every record is still there with the same ID, and the structure is intact.
        JsonNode history = Api.json(api.get("/users/" + left + "/history"));
        assertEquals(maskedAt, history.get("maskedAt").asText());
        JsonNode periodOfService = history.get("periodsOfService").get(0);
        assertEquals(ids.get(0), periodOfService.get("id").asText());
        assertEquals(left, periodOfService.get("userId").asText());
        assertEquals("2020-04-01", periodOfService.get("validFrom").asText());
        assertEquals("2024-04-01", periodOfService.get("validTo").asText());
        assertEquals(List.of("ACTIVE", "ON_LEAVE"), periodOfService.get("terms").findValuesAsText("status"));
        assertEquals(List.of("full-time", "full-time"), periodOfService.get("terms").findValuesAsText(
                "employmentType"));
        JsonNode assignment = history.get("assignments").get(0);
        assertEquals(ids.get(1), assignment.get("id").asText());
        assertEquals(unit, assignment.get("orgUnitId").asText());
        assertEquals("chief", assignment.get("periods").get(0).get("jobTitle").asText());
        assertEquals("nurse", assignment.get("periods").get(0).get("occupation").asText());
        JsonNode qualification = Api.json(api.get("/qualifications/" + ids.get(2)));
        assertEquals("license", qualification.get("kind").asText());
        assertEquals("2010-05-01", qualification.get("validFrom").asText());
        assertEquals(List.of(left, other).stream().sorted().toList(),
                Api.json(api.get("/org-units/" + unit + "/members?asOf=2021-04-01")).findValuesAsText("userId").stream().sorted().toList());

        // What identifies the person is gone.
        assertFalse(periodOfService.has("staffNumber"));
        assertFalse(periodOfService.has("endReason"));
        assertEquals(List.of(), Api.externalIds(periodOfService));
        assertEquals("hr", periodOfService.get("source").asText());
        periodOfService.get("terms").forEach(terms -> assertEquals(0, terms.get("attributes").size()));
        periodOfService.get("terms").forEach(terms -> assertFalse(terms.has("leaveReason")));
        assertEquals(List.of(), Api.externalIds(assignment));
        assertEquals("hr", assignment.get("source").asText());
        assertEquals(0, assignment.get("periods").get(0).get("attributes").size());
        assertFalse(qualification.has("number"));
        assertEquals(0, qualification.get("attributes").size());

        // The change log never had the personal data. The mask leaves its entries as they are.
        for (String secret : List.of("N-001", "N-002", "東京都", "育休", "ext-1234", "sick-leave", "ON_LEAVE",
                "dismissal")) {
            assertFalse(logBefore.body().contains(secret), secret);
        }
        JsonNode earlier = Api.json(logBefore);
        assertEquals(earlier, Api.json(api.get("/change-log?max=" + earlier.size())));
        assertEquals(3, Api.json(api.get("/change-log?resourceType=FUHITO_PERIOD_OF_SERVICE&resourceId=" + ids.get(0)))
                .size());

        // The other user is untouched.
        assertEquals(otherBefore, Api.json(api.get("/users/" + other + "/history")));
        assertEquals("第N-002号", Api.json(api.get("/qualifications/" + otherIds.get(2))).get("number").asText());

        // The log says who masked whom. Masking again keeps the first time.
        String person = Api.json(response).get("personId").asText();
        assertEquals(person, periodOfService.get("personId").asText());
        JsonNode maskLog = Api.json(api.get("/change-log?resourceType=FUHITO_PERSON_DATA&resourceId=" + person));
        assertEquals(List.of("UPDATE"), maskLog.findValuesAsText("operation"));
        assertEquals("fuhito/people/" + person + "/mask", maskLog.get(0).get("resourcePath").asText());
        assertEquals(earlier.get(earlier.size() - 1).get("sequence").asLong() + 1, maskLog.get(0).get("sequence").asLong());
        assertEquals(maskedAt, Api.json(api.post("/users/" + left + "/mask", "")).get("maskedAt").asText());
    }

    @Test
    void aMaskClearsTheNameInKeycloakOnlyOnRequest() throws Exception {
        TestRealm realm = realm();
        Api api = realm.api;
        String kept = realm.user("kept", "Hanako", "Yamada");
        String cleared = realm.user("cleared", "Taro", "Sato");
        String removed = realm.user("gone", "Jiro", "Suzuki");
        String removedPerson = created(api.post("/people", "{\"userId\": \"" + removed + "\"}")).get("id").asText();
        realm.removeUser(removed);
        String unlinked = created(api.post("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"田中 三郎\"}}}")).get("id").asText();

        JsonNode plain = Api.json(api.post("/users/" + kept + "/mask", ""));
        assertFalse(plain.get("keycloakNameCleared").asBoolean());
        assertEquals(List.of("Hanako", "Yamada"), realm.nameOfUser(kept));
        String keptPerson = plain.get("personId").asText();
        assertEquals("Hanako Yamada", Api.json(api.get("/people/" + keptPerson)).get("name").asText());

        // A later mask with the request clears the name, and the person then shows none.
        JsonNode again = Api.json(api.postWithVersion("/people/" + keptPerson + "/mask?clearKeycloakName=true", ""));
        assertTrue(again.get("keycloakNameCleared").asBoolean());
        assertEquals(plain.get("maskedAt"), again.get("maskedAt"));
        assertEquals(List.of("", ""), realm.nameOfUser(kept));
        assertFalse(Api.json(api.get("/people/" + keptPerson)).has("name"));

        JsonNode byUser = Api.json(api.post("/users/" + cleared + "/mask?clearKeycloakName=true", ""));
        assertTrue(byUser.get("keycloakNameCleared").asBoolean());
        assertEquals(List.of("", ""), realm.nameOfUser(cleared));
        JsonNode logged = Api.json(api.get("/change-log?resourceType=FUHITO_PERSON_DATA&resourceId="
                + byUser.get("personId").asText()));
        assertEquals(List.of("UPDATE"), logged.findValuesAsText("operation"));

        // There is no name to clear for a person whose user is gone, or who never had one.
        for (String person : List.of(removedPerson, unlinked)) {
            HttpResponse<String> response = api.postWithVersion("/people/" + person + "/mask?clearKeycloakName=true", "");
            assertEquals(200, response.statusCode(), response.body());
            assertFalse(Api.json(response).get("keycloakNameCleared").asBoolean());
        }
    }

    @Test
    void aRemovedUserCanBeMaskedAndAnEmployedUserCannot() throws Exception {
        TestRealm realm = realm();
        Api api = realm.api;
        String unit = created(api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        String removed = realm.user("removed");
        String employed = realm.user("employed");
        List<String> removedIds = hire(realm, removed, unit, "N-010");
        hire(realm, employed, unit, "N-020");
        created(api.post("/periods-of-service", "{\"userId\": \"" + employed
                + "\", \"validFrom\": \"2025-04-01\", \"staffNumber\": \"N-020\"}"));
        realm.removeUser(removed);

        assertEquals(200, api.post("/users/" + removed + "/mask", "").statusCode());
        assertFalse(Api.json(api.get("/periods-of-service/" + removedIds.get(0))).has("staffNumber"));

        HttpResponse<String> rejected = api.post("/users/" + employed + "/mask", "");
        assertEquals(409, rejected.statusCode(), rejected.body());
        assertEquals("person.still_employed", Api.json(rejected).get("error").asText());
        assertEquals("N-020", Api.json(api.get("/users/" + employed + "/history")).get("periodsOfService").get(0).get(
                "staffNumber").asText());
        assertEquals(404, api.post("/users/no-such-user/mask", "").statusCode());
        assertEquals(401, new Api(realm.name, null).post("/users/" + removed + "/mask", "").statusCode());

        // Erasing is still possible after masking, and removes the mark too.
        String person = Api.json(api.get("/users/" + removed + "/history")).get("personId").asText();
        assertEquals("1", KeycloakEnvironment.sql("select count(*) from fuhito_user_mask where person_id = '" + person + "'"));
        assertEquals(204, api.delete("/users/" + removed + "/data").statusCode());
        assertEquals("0", KeycloakEnvironment.sql("select count(*) from fuhito_user_mask where person_id = '" + person + "'"));
    }

    @Test
    void aUserWithOnlyAQualificationCanBeMasked() throws Exception {
        TestRealm realm = realm();
        Api api = realm.api;
        String user = realm.user("licensed");
        String kept = created(api.post("/qualifications", "{\"userId\": \"" + user
                + "\", \"kind\": \"license\", \"number\": \"L-1\", \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        String deleted = created(api.post("/qualifications", "{\"userId\": \"" + user
                + "\", \"kind\": \"license\", \"number\": \"L-2\", \"validFrom\": \"2021-04-01\"}")).get("id").asText();
        assertEquals(204, api.deleteWithVersion("/qualifications/" + deleted).statusCode());

        assertEquals(200, api.post("/users/" + user + "/mask", "").statusCode());

        assertFalse(Api.json(api.get("/qualifications/" + kept)).has("number"));
        assertEquals(List.of("CREATE", "DELETE"), Api.json(api.get(
                "/change-log?resourceType=FUHITO_QUALIFICATION&resourceId=" + deleted)).findValuesAsText("operation"));
    }
}
