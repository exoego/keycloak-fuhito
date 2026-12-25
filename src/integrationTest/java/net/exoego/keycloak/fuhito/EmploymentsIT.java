package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.StreamSupport;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class EmploymentsIT {

    private static TestRealm realm;
    private static Api api;

    @BeforeAll
    static void createRealm() {
        realm = TestRealm.withEmployer("employments");
        api = realm.api;
    }

    private static JsonNode startPeriodOfService(String user, String validFrom, String validTo, String staffNumber)
            throws Exception {
        HttpResponse<String> response = api.postJson("/periods-of-service", "{\"userId\": \"" + user
                + "\", \"validFrom\": \"" + validFrom + "\""
                + (validTo == null ? "" : ", \"validTo\": \"" + validTo + "\"")
                + (staffNumber == null ? "" : ", \"staffNumber\": \"" + staffNumber + "\"") + "}");
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static JsonNode okBody(HttpResponse<String> response) throws Exception {
        assertEquals(200, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static List<String> idsOf(JsonNode list) {
        return StreamSupport.stream(list.spliterator(), false).map(e -> e.get("id").asText()).toList();
    }

    @Test
    void aStaffNumberNamesOneEmploymentOfThePersonAtTheEmployer() throws Exception {
        String user = realm.createUser("sato");
        JsonNode first = startPeriodOfService(user, "2010-04-01", "2015-04-01", "N-1");
        JsonNode back = startPeriodOfService(user, "2018-04-01", "2020-04-01", "N-1");
        JsonNode renumbered = startPeriodOfService(user, "2021-04-01", "2022-04-01", "N-2");
        JsonNode bare = startPeriodOfService(user, "2023-04-01", null, null);
        String employment = first.get("employmentId").asText();

        // A return with the same number joins the employment. A new number or none starts another.
        assertEquals(employment, back.get("employmentId").asText());
        assertNotEquals(employment, renumbered.get("employmentId").asText());
        assertNotEquals(employment, bare.get("employmentId").asText());
        JsonNode read = okBody(api.sendGet("/employments/" + employment));
        assertEquals("N-1", read.get("staffNumber").asText());
        assertEquals(user, read.get("userId").asText());
        assertEquals(first.get("employerId"), read.get("employerId"));
        assertEquals(List.of(first.get("id").asText(), back.get("id").asText()), idsOf(read.get("periodsOfService")));
        assertEquals("2015-04-01", read.get("periodsOfService").get(0).get("validTo").asText());

        // A staff number at an employer names one employment.
        assertEquals(List.of(employment), idsOf(okBody(api.sendGet("/employments?staffNumber=N-1&employerId="
                + first.get("employerId").asText()))));
        assertEquals(3, okBody(api.sendGet("/employments?personId=" + first.get("personId").asText())).size());

        // A count takes the filters of the list.
        assertEquals(1, api.readCount("/employments/count?staffNumber=N-1&employerId="
                + first.get("employerId").asText()));
        assertEquals(3, api.readCount("/employments/count?personId=" + first.get("personId").asText()));
        assertEquals(okBody(api.sendGet("/employments")).size(), api.readCount("/employments/count"));
        assertEquals("ref_item.unknown",
                Api.jsonBody(api.sendGet("/employments/count?externalEmployer=nope")).get("error").asText());
        assertEquals("employment.not_found", Api.jsonBody(api.sendGet("/employments/none")).get("error").asText());

        // The removal of the last period of service of an employment removes the employment too.
        String alone = bare.get("employmentId").asText();
        assertEquals(204, api.deleteWithVersion("/periods-of-service/" + bare.get("id").asText()).statusCode());
        assertEquals(404, api.sendGet("/employments/" + alone).statusCode());
        assertEquals(200, api.sendGet("/employments/" + employment).statusCode());
    }

    // The check finds no other person with the number, because the other write has not committed yet. The unique
    // index then stops the write, and it fails as the check does.
    @Test
    void aStaffNumberThatAnotherWriteTakesAtTheSameMomentFailsAsTheCheckDoes() throws Exception {
        JsonNode other = startPeriodOfService(realm.createUser("kato"), "2026-04-01", null, null);
        String user = realm.createUser("ito");
        CompletableFuture<HttpResponse<String>> later;
        try (Connection holder = KeycloakEnvironment.openConnection()) {
            holder.setAutoCommit(false);
            try (PreparedStatement insert = holder.prepareStatement("""
                    insert into fuhito_employment (id, realm_id, person_id, employer_id, staff_number)
                    select ?, realm_id, person_id, employer_id, 'N-9' from fuhito_period_of_service
                    where id = ?""")) {
                insert.setString(1, UUID.randomUUID().toString());
                insert.setString(2, other.get("id").asText());
                assertEquals(1, insert.executeUpdate());
            }
            later = KeycloakEnvironment.waitingFor(holder, () -> api.postJson("/periods-of-service",
                    "{\"userId\": \"" + user + "\", \"validFrom\": \"2026-04-01\", \"staffNumber\": \"N-9\"}"));
            holder.commit();
        }
        HttpResponse<String> response = later.get();
        assertEquals(409, response.statusCode(), response.body());
        assertEquals("employment.staff_number_taken", Api.jsonBody(response).get("error").asText());
        assertEquals("N-9", Api.jsonBody(response).get("params").get("staffNumber").asText());
    }
}
