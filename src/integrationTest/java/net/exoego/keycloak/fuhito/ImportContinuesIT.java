package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.ImportIT.countRows;
import static net.exoego.keycloak.fuhito.ImportIT.idOf;
import static net.exoego.keycloak.fuhito.ImportIT.okBody;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ImportContinuesIT {

    private static final String TWO_COMPANIES = """
            {"effectiveDate": "2020-04-01", "source": "sheet",
             "refItems": [{"externalId": "UNIT_TYPE.company", "kind": "UNIT_TYPE", "code": "company",
             "primaryLanguage": "ja", "names": {"ja": {"name": "会社"}}, "unitCategory": "LEGAL_ENTITY"}],
             "orgUnits": [
               {"externalId": "X", "primaryLanguage": "ja", "names": {"ja": {"name": "医療法人X会"}}, "unitType": "company"},
               {"externalId": "Y", "primaryLanguage": "ja", "names": {"ja": {"name": "株式会社Yサービス"}}, "unitType": "company"},
               {"externalId": "K", "primaryLanguage": "ja", "names": {"ja": {"name": "栄養科"}}, "parentExternalId": "X"},
               {"externalId": "M", "primaryLanguage": "ja", "names": {"ja": {"name": "検査科"}}, "parentExternalId": "X"},
               {"externalId": "L", "primaryLanguage": "ja", "names": {"ja": {"name": "給食課"}}, "parentExternalId": "Y"}
             ],
             "periodsOfService": [
               {"externalId": "E1", "username": "sato", "employerExternalId": "X"},
               {"externalId": "E3", "username": "suzuki", "employerExternalId": "X"}
             ],
             "assignments": [
               {"externalId": "A1", "periodOfServiceExternalId": "E1", "orgUnitExternalId": "K", "primary": true},
               {"externalId": "A3", "periodOfServiceExternalId": "E3", "orgUnitExternalId": "K", "primary": true}
             ]}
            """;

    private static TestRealm twoCompanies(String prefix) throws Exception {
        TestRealm realm = TestRealm.newRealm(prefix);
        realm.createUser("sato");
        realm.createUser("suzuki");
        okBody(realm.api.postJson("/imports", TWO_COMPANIES));
        return realm;
    }

    private static List<String> rowErrors(HttpResponse<String> response) throws Exception {
        assertEquals(400, response.statusCode(), response.body());
        List<String> errors = new ArrayList<>();
        for (JsonNode error : Api.jsonBody(response).get("errors")) {
            errors.add(error.get("list").asText() + "[" + error.get("row").asInt() + "] " + error.get("error").asText()
                    + " " + error.path("params").path("id").asText());
        }
        return errors;
    }

    @Test
    void aRowFailsWhileThePeriodOfServiceThatItContinuesHasNotEnded() throws Exception {
        TestRealm realm = twoCompanies("import-continues-holds");
        Api api = realm.api;
        String e1 = idOf(api, "PERIOD_OF_SERVICE", "E1");
        String e3 = idOf(api, "PERIOD_OF_SERVICE", "E3");
        String a1 = idOf(api, "ASSIGNMENT", "A1");

        // Sato moves to company Y with no row that ends the old period of service. The old period of service of Suzuki
        // ends a month after the new one starts.
        HttpResponse<String> unended = api.postJson("/imports", """
                {"effectiveDate": "2026-04-01", "source": "sheet",
                 "periodsOfService": [
                   {"externalId": "E2", "username": "sato", "employerExternalId": "Y",
                   "continuesPeriodOfServiceExternalId": "E1"},
                   {"externalId": "E3", "username": "suzuki", "employerExternalId": "X", "validTo": "2026-05-01"},
                   {"externalId": "E4", "username": "suzuki", "employerExternalId": "Y",
                   "continuesPeriodOfServiceExternalId": "E3"}
                 ]}
                """);

        assertEquals(List.of("periodsOfService[0] period_of_service.continues_holds " + e1,
                "periodsOfService[2] period_of_service.continues_holds " + e3), rowErrors(unended));
        assertEquals("The period of service \"" + e1
                + "\" does not end by 2026-04-01, when the period of service that continues "
                + "it starts. Its end must be on that date or before.",
                Api.jsonBody(unended).get("errors").get(0).get("message").asText());
        assertEquals("2", countRows(realm, "fuhito_period_of_service"));

        // The row that ends the old period of service of Sato comes after the row of the new one. Suzuki starts at
        // company Y a month after the old period of service ends. The old assignments end with the old periods of
        // service.
        JsonNode moved = okBody(api.postJson("/imports", """
                {"effectiveDate": "2026-04-01", "source": "sheet",
                 "periodsOfService": [
                   {"externalId": "E2", "username": "sato", "employerExternalId": "Y",
                   "continuesPeriodOfServiceExternalId": "E1"},
                   {"externalId": "E1", "username": "sato", "employerExternalId": "X", "validTo": "2026-04-01"},
                   {"externalId": "E3", "username": "suzuki", "employerExternalId": "X", "validTo": "2026-04-01"},
                   {"externalId": "E4", "username": "suzuki", "employerExternalId": "Y", "validFrom": "2026-05-01",
                    "continuesPeriodOfServiceExternalId": "E3"}
                 ],
                 "assignments": [
                   {"externalId": "A2", "periodOfServiceExternalId": "E2", "orgUnitExternalId": "L", "primary": true},
                   {"externalId": "A4", "periodOfServiceExternalId": "E4", "orgUnitExternalId": "L", "primary": true,
                    "validFrom": "2026-05-01"}
                 ]}
                """));
        assertEquals(2, moved.get("counts").get("periodsOfService").get("created").asInt(), moved.toString());
        assertEquals(2, moved.get("counts").get("periodsOfService").get("changed").asInt(), moved.toString());
        assertEquals(2, moved.get("counts").get("assignments").get("created").asInt(), moved.toString());
        assertEquals(e3, okBody(api.sendGet("/periods-of-service/" + idOf(api, "PERIOD_OF_SERVICE", "E4"))).get(
                "continuesPeriodOfServiceId")
                .asText());
        // The new assignment of Sato starts on the end of the old one. The one of Suzuki starts after a gap.
        assertEquals(List.of(a1),
                okBody(api.sendGet("/assignments/" + idOf(api, "ASSIGNMENT", "A2"))).get("endedOnStart")
                .findValuesAsText("assignmentId"));
        assertFalse(okBody(api.sendGet("/assignments/" + idOf(api, "ASSIGNMENT", "A4"))).has("endedOnStart"));

        // A later file cannot open the old period of service again.
        HttpResponse<String> reopened = api.postJson("/imports", """
                {"effectiveDate": "2026-04-01", "source": "sheet",
                 "periodsOfService": [{"externalId": "E1", "username": "sato", "employerExternalId": "X", "validTo":
                 "2026-10-01"}]}
                """);
        assertEquals(List.of("periodsOfService[0] period_of_service.continues_holds " + e1), rowErrors(reopened));
        assertEquals("2026-04-01", okBody(api.sendGet("/periods-of-service/" + e1)).get("validTo").asText());
    }

    // An assignment that is not primary may hold on beside the one that a move started.
    @Test
    void aFileCannotOpenAgainWhatATransferEndedButCanOpenAMovedAssignment() throws Exception {
        TestRealm realm = twoCompanies("import-continues-reopen");
        Api api = realm.api;
        okBody(api.postJson("/imports", """
                {"effectiveDate": "2020-04-01", "source": "sheet",
                 "assignments": [{"externalId": "C3", "periodOfServiceExternalId": "E3", "orgUnitExternalId": "K"}]}
                """));
        String e1 = idOf(api, "PERIOD_OF_SERVICE", "E1");
        String c3 = idOf(api, "ASSIGNMENT", "C3");
        assertEquals(201, api.postWithVersion("/periods-of-service/" + e1 + "/transfer", "{\"employerId\": \""
                + idOf(api, "ORG_UNIT", "Y") + "\", \"validFrom\": \"2026-04-01\"}").statusCode());
        assertEquals(201, api.postWithVersion("/assignments/" + c3 + "/move", "{\"orgUnitId\": \""
                + idOf(api, "ORG_UNIT", "M") + "\", \"validFrom\": \"2026-04-01\"}").statusCode());

        HttpResponse<String> reopened = api.postJson("/imports", """
                {"effectiveDate": "2026-04-01", "source": "sheet",
                 "periodsOfService": [{"externalId": "E1", "username": "sato", "employerExternalId": "X", "validTo":
                 "2026-10-01"}],
                 "assignments": [{"externalId": "C3", "validTo": "2026-10-01"}]}
                """);

        assertEquals(List.of("periodsOfService[0] period_of_service.continues_holds " + e1), rowErrors(reopened));
        assertEquals("2026-04-01", okBody(api.sendGet("/assignments/" + c3)).get("validTo").asText());
        okBody(api.postJson("/imports", """
                {"effectiveDate": "2026-04-01", "source": "sheet",
                 "assignments": [{"externalId": "C3", "validTo": "2026-10-01"}]}
                """));
        assertEquals("2026-10-01", okBody(api.sendGet("/assignments/" + c3)).get("validTo").asText());
    }
}
