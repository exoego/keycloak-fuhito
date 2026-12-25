package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersonMaskIT {

    static JsonNode createdBody(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    // A period of service from 2020 to 2024 with every identifying value, an assignment, and a qualification.
    static List<String> hireUser(TestRealm realm, String userId, String unit, String staffNumber) throws Exception {
        Api api = realm.api;
        String periodOfService = createdBody(api.postJson("/periods-of-service", "{\"userId\": \"" + userId
                + "\", \"validFrom\": \"2020-04-01\", \"validTo\": \"2024-04-01\", \"staffNumber\": \"" + staffNumber
                + "\", \"employmentType\": \"full-time\", \"attributes\": {\"住所\": \"東京都\"}, "
                + "\"externalId\": \"HR-" + staffNumber + "\", \"source\": \"hr\"}")).get("id").asText();
        assertEquals(200, api.putWithVersion("/periods-of-service/" + periodOfService + "/terms",
                "{\"validFrom\": \"2022-04-01\", "
                + "\"employmentType\": \"full-time\", \"status\": \"ON_LEAVE\", \"leaveReason\": \"sick-leave\", \"attributes\": {\"理由\": \"育休\"}}").statusCode());
        assertEquals(200, api.putWithVersion("/periods-of-service/" + periodOfService + "/end",
                "{\"validTo\": \"2024-04-01\", \"endReason\": \"dismissal\"}").statusCode());
        String assignment = createdBody(api.postJson("/assignments", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \"" + unit + "\", \"validFrom\": \"2020-04-01\", \"jobTitle\": \"chief\", "
                + "\"occupation\": \"nurse\", \"primary\": true, \"attributes\": {\"内線\": \"ext-1234\"}, "
                + "\"externalId\": \"A-" + staffNumber + "\", \"source\": \"hr\"}")).get("id").asText();
        String qualification = createdBody(api.postJson("/qualifications", "{\"userId\": \"" + userId
                + "\", \"kind\": \"license\", \"number\": \"第" + staffNumber + "号\", \"validFrom\": \"2010-05-01\", "
                + "\"attributes\": {\"発行\": \"東京都\"}}")).get("id").asText();
        return List.of(periodOfService, assignment, qualification);
    }

    static TestRealm realmWithRefItems() throws Exception {
        TestRealm realm = TestRealm.withEmployer("person-mask");
        realm.refItem("EMPLOYMENT_TYPE", "full-time", "常勤");
        realm.refItem("JOB_TITLE", "chief", "主任");
        realm.refItem("OCCUPATION", "nurse", "看護師");
        realm.refItem("QUALIFICATION", "license", "免許");
        realm.refItem("LEAVE_REASON", "sick-leave", "病気休職");
        realm.refItem("END_REASON", "dismissal", "解雇");
        realm.defineAttribute("PERIOD_OF_SERVICE_TERMS", "住所", "STRING");
        realm.defineAttribute("PERIOD_OF_SERVICE_TERMS", "理由", "STRING");
        realm.defineAttribute("ASSIGNMENT", "内線", "STRING");
        realm.defineAttribute("QUALIFICATION", "発行", "STRING");
        return realm;
    }

    @Test
    void maskingKeepsEveryRecordAndClearsWhatIdentifiesThePerson() throws Exception {
        TestRealm realm = realmWithRefItems();
        Api api = realm.api;
        String unit = createdBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        String left = realm.createUser("left");
        String other = realm.createUser("other");
        List<String> ids = hireUser(realm, left, unit, "N-001");
        List<String> otherIds = hireUser(realm, other, unit, "N-002");
        JsonNode otherBefore = Api.jsonBody(api.sendGet("/users/" + other + "/history"));
        assertEquals("dismissal", otherBefore.get("periodsOfService").get(0).get("endReason").asText());
        assertFalse(Api.jsonBody(api.sendGet("/users/" + left + "/history")).has("maskedAt"));
        HttpResponse<String> logBefore = api.sendGet("/change-log?max=1000");

        HttpResponse<String> response = api.postJson("/users/" + left + "/mask", "");

        assertEquals(200, response.statusCode(), response.body());
        String maskedAt = Api.jsonBody(response).get("maskedAt").asText();
        assertTrue(maskedAt.endsWith("Z"));
        assertEquals(left, Api.jsonBody(response).get("userId").asText());

        // Every record is still there with the same ID, and the structure is intact.
        JsonNode history = Api.jsonBody(api.sendGet("/users/" + left + "/history"));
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
        JsonNode qualification = Api.jsonBody(api.sendGet("/qualifications/" + ids.get(2)));
        assertEquals("license", qualification.get("kind").asText());
        assertEquals("2010-05-01", qualification.get("validFrom").asText());
        assertEquals(List.of(left, other).stream().sorted().toList(),
                Api.jsonBody(api.sendGet("/org-units/" + unit + "/members?asOf=2021-04-01")).findValuesAsText("userId").stream().sorted().toList());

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
        JsonNode earlier = Api.jsonBody(logBefore);
        assertEquals(earlier, Api.jsonBody(api.sendGet("/change-log?max=" + earlier.size())));
        assertEquals(3,
                Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_PERIOD_OF_SERVICE&resourceId=" + ids.get(0)))
                .size());

        // The other user is untouched.
        assertEquals(otherBefore, Api.jsonBody(api.sendGet("/users/" + other + "/history")));
        assertEquals("第N-002号", Api.jsonBody(api.sendGet("/qualifications/" + otherIds.get(2))).get("number").asText());

        // The log says who masked whom. Masking again keeps the first time.
        String person = Api.jsonBody(response).get("personId").asText();
        assertEquals(person, periodOfService.get("personId").asText());
        JsonNode maskLog = Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_PERSON_DATA&resourceId="
                + person));
        assertEquals(List.of("UPDATE"), maskLog.findValuesAsText("operation"));
        assertEquals("fuhito/people/" + person + "/mask", maskLog.get(0).get("resourcePath").asText());
        assertEquals(earlier.get(earlier.size() - 1).get("sequence").asLong() + 1, maskLog.get(0).get("sequence").asLong());
        assertEquals(maskedAt, Api.jsonBody(api.postJson("/users/" + left + "/mask", "")).get("maskedAt").asText());
    }

    @Test
    void aMaskClearsTheNameInKeycloakOnlyOnRequest() throws Exception {
        TestRealm realm = realmWithRefItems();
        Api api = realm.api;
        String kept = realm.createUser("kept", "Hanako", "Yamada");
        String cleared = realm.createUser("cleared", "Taro", "Sato");
        String removed = realm.createUser("gone", "Jiro", "Suzuki");
        String removedPerson = createdBody(api.postJson("/people", "{\"userId\": \"" + removed + "\"}")).get("id")
                .asText();
        realm.removeUser(removed);
        String unlinked = createdBody(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"田中 三郎\"}}}")).get("id").asText();

        JsonNode plain = Api.jsonBody(api.postJson("/users/" + kept + "/mask", ""));
        assertFalse(plain.get("keycloakNameCleared").asBoolean());
        assertEquals(List.of("Hanako", "Yamada"), realm.nameOfUser(kept));
        String keptPerson = plain.get("personId").asText();
        assertEquals("Hanako Yamada", Api.jsonBody(api.sendGet("/people/" + keptPerson)).get("name").asText());

        // A later mask with the request clears the name, and the person then shows none.
        JsonNode again = Api.jsonBody(api.postWithVersion("/people/" + keptPerson + "/mask?clearKeycloakName=true",
                ""));
        assertTrue(again.get("keycloakNameCleared").asBoolean());
        assertEquals(plain.get("maskedAt"), again.get("maskedAt"));
        assertEquals(List.of("", ""), realm.nameOfUser(kept));
        assertFalse(Api.jsonBody(api.sendGet("/people/" + keptPerson)).has("name"));

        JsonNode byUser = Api.jsonBody(api.postJson("/users/" + cleared + "/mask?clearKeycloakName=true", ""));
        assertTrue(byUser.get("keycloakNameCleared").asBoolean());
        assertEquals(List.of("", ""), realm.nameOfUser(cleared));
        JsonNode logged = Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_PERSON_DATA&resourceId="
                + byUser.get("personId").asText()));
        assertEquals(List.of("UPDATE"), logged.findValuesAsText("operation"));

        // There is no name to clear for a person whose user is gone, or who never had one.
        for (String person : List.of(removedPerson, unlinked)) {
            HttpResponse<String> response = api.postWithVersion("/people/" + person + "/mask?clearKeycloakName=true", "");
            assertEquals(200, response.statusCode(), response.body());
            assertFalse(Api.jsonBody(response).get("keycloakNameCleared").asBoolean());
        }
    }

    @Test
    void aRemovedUserCanBeMaskedAndAnEmployedUserCannot() throws Exception {
        TestRealm realm = realmWithRefItems();
        Api api = realm.api;
        String unit = createdBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        String removed = realm.createUser("removed");
        String employed = realm.createUser("employed");
        List<String> removedIds = hireUser(realm, removed, unit, "N-010");
        hireUser(realm, employed, unit, "N-020");
        createdBody(api.postJson("/periods-of-service", "{\"userId\": \"" + employed
                + "\", \"validFrom\": \"2025-04-01\", \"staffNumber\": \"N-020\"}"));
        realm.removeUser(removed);

        assertEquals(200, api.postJson("/users/" + removed + "/mask", "").statusCode());
        assertFalse(Api.jsonBody(api.sendGet("/periods-of-service/" + removedIds.get(0))).has("staffNumber"));

        HttpResponse<String> rejected = api.postJson("/users/" + employed + "/mask", "");
        assertEquals(409, rejected.statusCode(), rejected.body());
        assertEquals("person.still_employed", Api.jsonBody(rejected).get("error").asText());
        assertEquals("N-020", Api.jsonBody(api.sendGet("/users/" + employed
                + "/history")).get("periodsOfService").get(0).get("staffNumber").asText());
        assertEquals(404, api.postJson("/users/no-such-user/mask", "").statusCode());

        // Erasing is still possible after masking, and removes the mark too.
        String person = Api.jsonBody(api.sendGet("/users/" + removed + "/history")).get("personId").asText();
        assertEquals("1", KeycloakEnvironment.runSql("select count(*) from fuhito_person_mask where person_id = '" + person + "'"));
        assertEquals(204, api.sendDelete("/users/" + removed + "/data").statusCode());
        assertEquals("0", KeycloakEnvironment.runSql("select count(*) from fuhito_person_mask where person_id = '" + person + "'"));
    }

    @Test
    void aUserWithOnlyAQualificationCanBeMasked() throws Exception {
        TestRealm realm = realmWithRefItems();
        Api api = realm.api;
        String user = realm.createUser("licensed");
        String kept = createdBody(api.postJson("/qualifications", "{\"userId\": \"" + user
                + "\", \"kind\": \"license\", \"number\": \"L-1\", \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        String deleted = createdBody(api.postJson("/qualifications", "{\"userId\": \"" + user
                + "\", \"kind\": \"license\", \"number\": \"L-2\", \"validFrom\": \"2021-04-01\"}")).get("id").asText();
        assertEquals(204, api.deleteWithVersion("/qualifications/" + deleted).statusCode());

        assertEquals(200, api.postJson("/users/" + user + "/mask", "").statusCode());

        assertFalse(Api.jsonBody(api.sendGet("/qualifications/" + kept)).has("number"));
        assertEquals(List.of("CREATE", "DELETE"), Api.jsonBody(api.sendGet(
                "/change-log?resourceType=FUHITO_QUALIFICATION&resourceId=" + deleted)).findValuesAsText("operation"));
    }
}
