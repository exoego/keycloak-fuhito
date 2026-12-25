package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnitRolesIT {

    private static JsonNode createdBody(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static String errorOf(int status, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        return Api.jsonBody(response).get("error").asText();
    }

    @Test
    void listsTheRolesOfADateAcrossTheRealmInPagesByIdWithTheirNames() throws Exception {
        TestRealm realm = TestRealm.withEmployer("unit-roles-list");
        Api api = realm.api;
        realm.refItem("UNIT_ROLE", "safety-officer", "安全管理者");
        String approverRole = realm.refItem("UNIT_ROLE", "approver", "承認者");
        String division = createdBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"看護部\"}}, \"validFrom\": \"2026-04-01\"}"))
                .get("id").asText();
        String ward = createdBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"parentId\": \"" + division
                + "\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();
        List<String> ids = new ArrayList<>();
        List<String> roles = List.of("safety-officer", "safety-officer", "approver");
        List<String> units = List.of(division, ward, ward);
        List<String> starts = List.of("2026-04-01", "2026-04-01", "2026-05-01");
        for (int i = 0; i < 3; i++) {
            String periodOfService = createdBody(api.postJson("/periods-of-service",
                    "{\"userId\": \"" + realm.createUser("holder-"
                    + i) + "\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();
            ids.add(createdBody(api.postJson("/unit-roles", "{\"periodOfServiceId\": \"" + periodOfService
                    + "\", \"orgUnitId\": \""
                    + units.get(i) + "\", \"role\": \"" + roles.get(i) + "\", \"includesDescendants\": " + (i == 0)
                    + ", \"validFrom\": \"" + starts.get(i) + "\"}")).get("id").asText());
        }
        String on = "asOf=2026-05-01";

        JsonNode every = Api.jsonBody(api.sendGet("/unit-roles?" + on));
        assertEquals(ids.stream().sorted().toList(), every.findValuesAsText("id"));
        JsonNode approver = every.get(every.findValuesAsText("id").indexOf(ids.get(2)));
        JsonNode stored = Api.jsonBody(api.sendGet("/unit-roles/" + ids.get(2)));
        for (String field : List.of("periodOfServiceId", "personId", "userId", "orgUnitId", "role", "validFrom")) {
            assertEquals(stored.get(field), approver.get(field), field);
        }
        assertEquals("承認者", approver.get("roleName").asText());
        assertEquals("1病棟", approver.get("orgUnitName").asText());
        assertFalse(approver.get("includesDescendants").asBoolean());
        assertFalse(approver.has("validTo"));
        // The default is today of the realm.
        assertEquals(ids.stream().sorted().toList(), Api.jsonBody(api.sendGet("/unit-roles")).findValuesAsText("id"));
        assertEquals(ids.subList(0, 2).stream().sorted().toList(),
                Api.jsonBody(api.sendGet("/unit-roles?asOf=2026-04-30")).findValuesAsText("id"));

        assertEquals(ids.subList(0, 2).stream().sorted().toList(),
                Api.jsonBody(api.sendGet("/unit-roles?role=safety-officer&" + on)).findValuesAsText("id"));
        // The safety officer of the division covers the ward, but is over the division.
        assertEquals(ids.subList(1, 3).stream().sorted().toList(),
                Api.jsonBody(api.sendGet("/unit-roles?orgUnitId=" + ward + "&" + on)).findValuesAsText("id"));
        assertEquals(List.of(ids.get(2)),
                Api.jsonBody(api.sendGet("/unit-roles?role=approver&orgUnitId=" + ward + "&" + on))
                        .findValuesAsText("id"));
        assertEquals(2, api.readCount("/unit-roles/count?role=safety-officer&" + on));
        assertEquals(1, api.readCount("/unit-roles/count?role=approver&orgUnitId=" + ward + "&" + on));
        assertEquals(2, api.readCount("/unit-roles/count?asOf=2026-04-30"));

        List<String> followed = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        String path = "/unit-roles?max=2&" + on;
        for (int first = 0; path != null; first += 2) {
            HttpResponse<String> page = api.sendGet(path);
            assertEquals(200, page.statusCode(), page.body());
            followed.addAll(Api.jsonBody(page).findValuesAsText("id"));
            skipped.addAll(Api.jsonBody(api.sendGet("/unit-roles?max=2&first=" + first + "&" + on))
                    .findValuesAsText("id"));
            path = page.headers().firstValue("Link")
                    .map(link -> link.substring(link.indexOf("/fuhito") + "/fuhito".length(), link.indexOf('>')))
                    .orElse(null);
        }
        assertEquals(every.findValuesAsText("id"), followed);
        assertEquals(followed, skipped);

        // A role renamed from a date keeps its old name for a read of an earlier date.
        HttpResponse<String> renamed = api.putWithVersion("/ref-items/" + approverRole,
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"決裁者\"}, \"en\": {\"name\": \"Approver\"}}, "
                        + "\"validFrom\": \"2026-06-01\"}");
        assertEquals(200, renamed.statusCode(), renamed.body());
        assertEquals(List.of("承認者"), Api.jsonBody(api.sendGet("/unit-roles?role=approver&asOf=2026-05-31"))
                .findValuesAsText("roleName"));
        assertEquals(List.of("決裁者"), Api.jsonBody(api.sendGet("/unit-roles?role=approver&asOf=2026-06-01"))
                .findValuesAsText("roleName"));
        assertEquals(List.of("Approver"), Api.jsonBody(api.withAcceptLanguage("en")
                .sendGet("/unit-roles?role=approver&asOf=2026-06-01")).findValuesAsText("roleName"));

        assertEquals("ref_item.unknown", errorOf(400, api.sendGet("/unit-roles?role=nurse")));
        assertEquals("ref_item.unknown", errorOf(400, api.sendGet("/unit-roles/count?role=nurse")));
        assertEquals("invalid.code", errorOf(400, api.sendGet("/unit-roles?role=a%20b")));
        assertEquals("invalid.cursor_with_first", errorOf(400, api.sendGet("/unit-roles?first=1&after=unit-roles.v1__"
                + ids.getFirst())));
        assertEquals("invalid.cursor", errorOf(400, api.sendGet("/unit-roles?after=people.v1__" + ids.getFirst())));
    }

    @Test
    void aReadOfTheRolesOfAUserChecksTheDateAlsoWhenTheUserHasNoPerson() throws Exception {
        TestRealm realm = TestRealm.withEmployer("unit-roles-no-person");
        Api api = realm.api;
        String withPerson = realm.createUser("with-person");
        assertEquals(201, api.postJson("/periods-of-service", "{\"userId\": \"" + withPerson
                + "\", \"validFrom\": \"2026-04-01\"}").statusCode());
        String withoutPerson = realm.createUser("without-person");
        List<String> expected = new ArrayList<>();
        List<String> got = new ArrayList<>();
        for (String user : List.of(withPerson, withoutPerson)) {
            for (String date : List.of("bad", "2026-02-30", "-5000-01-01")) {
                for (String path : List.of("/unit-roles", "/unit-roles/count")) {
                    HttpResponse<String> read = api.sendGet("/users/" + user + path + "?asOf=" + date);
                    expected.add(user + path + " " + date + " 400 invalid.date asOf");
                    got.add(user + path + " " + date + " " + read.statusCode() + " "
                            + Api.jsonBody(read).path("error").asText() + " "
                            + Api.jsonBody(read).path("params").path("field").asText());
                }
            }
            assertEquals(List.of(), Api.jsonBody(api.sendGet("/users/" + user + "/unit-roles?asOf=2026-05-01"))
                    .findValuesAsText("id"));
            assertEquals(0, api.readCount("/users/" + user + "/unit-roles/count?asOf=2026-05-01"));
        }
        assertEquals(expected, got);
    }

    @Test
    void anHrContactOfADivisionCoversItsWardsUntilThePeriodOfServiceEnds() throws Exception {
        TestRealm realm = TestRealm.withEmployer("unit-roles");
        Api api = realm.api;
        realm.refItem("UNIT_ROLE", "hr-contact", "人事担当");
        String division = createdBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"看護部\"}}, \"validFrom\": \"2026-04-01\"}"))
                .get("id").asText();
        String ward = createdBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"parentId\": \"" + division
                + "\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();
        String user = realm.createUser("hr-contact");
        String periodOfService = createdBody(api.postJson("/periods-of-service", "{\"userId\": \"" + user
                + "\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();

        JsonNode role = createdBody(api.postJson("/unit-roles", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \"" + division + "\", \"role\": \"hr-contact\", \"includesDescendants\": true, "
                + "\"validFrom\": \"2026-04-01\"}"));
        String id = role.get("id").asText();
        String person = role.get("personId").asText();

        assertEquals(user, role.get("userId").asText());
        assertEquals(role, Api.jsonBody(api.sendGet("/unit-roles/" + id)));
        assertEquals(List.of(id), Api.jsonBody(api.sendGet("/org-units/" + ward + "/role-holders?asOf=2026-05-01"))
                .findValuesAsText("id"));
        assertEquals(List.of(id), Api.jsonBody(api.sendGet("/users/" + user + "/unit-roles?asOf=2026-05-01"))
                .findValuesAsText("id"));
        for (String list : List.of("/org-units/" + ward + "/role-holders", "/users/" + user + "/unit-roles",
                "/people/" + person + "/unit-roles", "/unit-roles")) {
            JsonNode holder = Api.jsonBody(api.sendGet(list + "?asOf=2026-05-01")).get(0);
            assertEquals("看護部 人事担当", holder.get("orgUnitName").asText() + " " + holder.get("roleName").asText(),
                    list);
            assertFalse(holder.has("externalIds"), list);
        }
        realm.refItem("UNIT_ROLE", "approver", "承認者");
        String approver = createdBody(api.postJson("/unit-roles", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \"" + ward + "\", \"role\": \"approver\", \"validFrom\": \"2026-04-01\"}"))
                .get("id").asText();
        assertEquals(List.of(approver), Api.jsonBody(api.sendGet("/org-units/" + ward
                + "/role-holders?role=approver&asOf=2026-05-01")).findValuesAsText("id"));
        HttpResponse<String> ended = api.putWithVersion("/unit-roles/" + approver + "/end", "{\"validTo\": \"2026-06-01\"}");
        assertEquals(200, ended.statusCode(), ended.body());
        assertEquals("2026-06-01", Api.jsonBody(ended).get("validTo").asText());
        assertEquals(204, api.deleteWithVersion("/unit-roles/" + approver).statusCode());
        String wardContact = createdBody(api.postJson("/unit-roles", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \"" + ward + "\", \"role\": \"hr-contact\", \"validFrom\": \"2026-04-01\"}"))
                .get("id").asText();
        assertEquals(List.of(wardContact, id), Api.jsonBody(api.sendGet("/org-units/" + ward
                + "/role-holders?asOf=2026-05-01")).findValuesAsText("id"));
        // The HR contact of the ward hides the one of the division when only the nearest are asked for.
        assertEquals(List.of(wardContact), Api.jsonBody(api.sendGet("/org-units/" + ward
                + "/role-holders?nearest=true&asOf=2026-05-01")).findValuesAsText("id"));
        assertEquals(List.of(wardContact), Api.jsonBody(api.sendGet("/org-units/" + ward
                + "/role-holders?role=hr-contact&nearest=true&asOf=2026-05-01")).findValuesAsText("id"));
        assertEquals(2, api.readCount("/org-units/" + ward + "/role-holders/count?asOf=2026-05-01"));
        assertEquals(1, api.readCount("/org-units/" + ward + "/role-holders/count?nearest=true&asOf=2026-05-01"));
        assertEquals(1, api.readCount("/org-units/" + ward
                + "/role-holders/count?role=hr-contact&nearest=true&asOf=2026-05-01"));
        assertEquals(1,
                api.readCount("/org-units/" + division + "/role-holders/count?role=hr-contact&asOf=2026-05-01"));
        assertEquals(0, api.readCount("/org-units/" + ward + "/role-holders/count?role=approver&asOf=2026-05-01"));
        assertEquals("ref_item.unknown", Api.jsonBody(api.sendGet("/org-units/" + ward
                + "/role-holders/count?role=nurse")).get("error").asText());
        assertEquals(404, api.sendGet("/org-units/none/role-holders/count").statusCode());
        assertEquals(2, api.readCount("/people/" + person + "/unit-roles/count?asOf=2026-05-01"));
        assertEquals(2, api.readCount("/users/" + user + "/unit-roles/count?asOf=2026-05-01"));
        assertEquals(0, api.readCount("/users/" + user + "/unit-roles/count?asOf=2026-03-31"));
        assertEquals(204, api.deleteWithVersion("/unit-roles/" + wardContact).statusCode());
        assertEquals(List.of(id), Api.jsonBody(api.sendGet("/people/" + person + "/unit-roles?asOf=2026-05-01"))
                .findValuesAsText("id"));
        assertEquals(List.of("fuhito/unit-roles/" + id), Api.jsonBody(api.sendGet(
                "/change-log?resourceType=FUHITO_UNIT_ROLE&resourceId=" + id)).findValuesAsText("resourcePath"));
        assertTrue(Api.jsonBody(api.sendGet("/effective-changes?from=2026-04-01")).findValuesAsText("resourceType")
                .contains("FUHITO_UNIT_ROLE"));
        HttpResponse<String> unitEnd = api.putWithVersion("/org-units/" + ward + "/end", "{\"validTo\": \"2026-09-01\"}");
        assertEquals(200, unitEnd.statusCode(), unitEnd.body());
        HttpResponse<String> divisionEnd = api.putWithVersion("/org-units/" + division + "/end", "{\"validTo\": \"2026-10-01\"}");
        assertEquals("org_unit.has_unit_roles", Api.jsonBody(divisionEnd).get("error").asText());

        // The person leaves, and the role ends with the period of service.
        assertEquals(200, api.putWithVersion("/periods-of-service/" + periodOfService + "/end",
                "{\"validTo\": \"2026-10-01\"}").statusCode());
        assertEquals("2026-10-01", Api.jsonBody(api.sendGet("/unit-roles/" + id)).get("validTo").asText());
        assertEquals(List.of(), Api.jsonBody(api.sendGet("/org-units/" + division + "/role-holders?asOf=2026-10-01"))
                .findValuesAsText("id"));

        // An erase removes the role. Its entries in the change log hold only IDs, so they stay.
        assertEquals(204, api.deleteWithVersion("/people/" + person + "/data").statusCode());
        assertEquals(404, api.sendGet("/unit-roles/" + id).statusCode());
        // The user is still in Keycloak, but has no person and so no role.
        assertEquals(0, api.readCount("/users/" + user + "/unit-roles/count"));
        assertEquals(404, api.sendGet("/users/nobody/unit-roles/count").statusCode());
        assertEquals(404, api.sendGet("/people/" + person + "/unit-roles/count").statusCode());
        assertEquals("CREATE",
                Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_UNIT_ROLE&resourceId=" + id)).get(0)
                .get("operation").asText());
    }
}
