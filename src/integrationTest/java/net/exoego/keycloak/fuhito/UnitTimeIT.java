package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A realm with a branch in a time zone that is on another date.
 */
class UnitTimeIT {

    private static String createUnit(TestRealm realm, String name, String parentId,
            LocalDate validFrom) throws Exception {
        HttpResponse<String> response = realm.api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name + "\"}}, \"validFrom\": \""
                + validFrom + "\"" + (parentId == null ? "" : ", \"parentId\": \"" + parentId + "\"") + "}");
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static int countAt(TestRealm realm, String path) throws Exception {
        HttpResponse<String> response = realm.api.sendGet(path);
        assertEquals(200, response.statusCode(), response.body());
        return Api.jsonBody(response).size();
    }

    @Test
    void aBranchInAnotherTimeZoneIsOnItsOwnDate() throws Exception {
        LocalDate realmToday = TestRealm.realmToday();
        String zone = RealmTimeIT.zoneOnAnotherDateThan(realmToday);
        LocalDate branchToday = LocalDate.now(ZoneId.of(zone));
        TestRealm realm = TestRealm.withEmployer("unit-time");
        assertNotEquals(realmToday, branchToday);
        LocalDate earlier = realmToday.isBefore(branchToday) ? realmToday : branchToday;
        LocalDate later = realmToday.isBefore(branchToday) ? branchToday : realmToday;
        LocalDate past = earlier.minusYears(1);
        String head = createUnit(realm, "Head office", null, past);
        String branch = createUnit(realm, "Branch", null, past);
        String branchTeam = createUnit(realm, "Branch team", branch, past);
        // These exist only for the place where the later date already started.
        createUnit(realm, "New in head office", head, later);
        createUnit(realm, "New in branch", branchTeam, later);
        String headUser = realm.createUser("head-user");
        String branchUser = realm.createUser("branch-user");
        for (String[] staff : new String[][] {{headUser, head}, {branchUser, branchTeam}}) {
            assertEquals(201, realm.api.postJson("/staff", "{\"userId\": \"" + staff[0] + "\", \"orgUnitId\": \""
                    + staff[1] + "\", \"validFrom\": \"" + later + "\"}").statusCode());
        }
        int headSees = realmToday.equals(later) ? 1 : 0;
        int branchSees = branchToday.equals(later) ? 1 : 0;
        assertEquals(headSees, countAt(realm, "/org-units/" + branchTeam + "/children"));

        HttpResponse<String> set = realm.api.putWithVersion("/org-units/" + branch + "/time-settings",
                "{\"timeZone\": \"" + zone + "\"}");

        assertEquals(200, set.statusCode(), set.body());
        assertEquals(zone, Api.jsonBody(set).get("timeZone").asText());
        assertEquals(branch, Api.jsonBody(set).get("orgUnitId").asText());
        assertEquals(zone, Api.jsonBody(realm.api.sendGet("/org-units/" + branch)).get("timeZone").asText());
        assertFalse(Api.jsonBody(realm.api.sendGet("/org-units/" + branchTeam)).has("timeZone"));
        assertEquals(zone, KeycloakEnvironment.runSql("select time_zone from fuhito_org_unit where id = '" + branch + "'"));
        // The unit below the branch follows the branch. The head office follows the realm.
        String where = "zone " + zone;
        assertEquals(branchSees, countAt(realm, "/org-units/" + branchTeam + "/children"), where);
        assertEquals(2 + branchSees, countAt(realm, "/org-units/" + branch + "/subtree"), where);
        assertEquals(branchSees, countAt(realm, "/org-units/" + branchTeam + "/members"), where);
        assertEquals(branchSees, countAt(realm, "/users/" + branchUser + "/assignments"), where);
        assertEquals(headSees, countAt(realm, "/org-units/" + head + "/children"), where);
        assertEquals(headSees, countAt(realm, "/org-units/" + head + "/members"), where);
        assertEquals(headSees, countAt(realm, "/users/" + headUser + "/assignments"), where);
        assertEquals(1 - headSees, branchSees);
        // The roots are the head office, the branch, and the legal entity of the realm, on any date.
        assertEquals(3, countAt(realm, "/org-units?roots=true"), where);
        // A date in the request never depends on a time zone.
        assertEquals(1, countAt(realm, "/org-units/" + branchTeam + "/children?asOf=" + later));
        assertEquals(0, countAt(realm, "/org-units/" + branchTeam + "/children?asOf=" + earlier));

        assertEquals(200, realm.api.putWithVersion("/org-units/" + branch + "/time-settings", "{}").statusCode());

        assertEquals(headSees, countAt(realm, "/org-units/" + branchTeam + "/children"));
        assertEquals("", KeycloakEnvironment.runSql(
                "select time_zone from fuhito_org_unit where id = '" + branch + "' and time_zone is not null"));
    }

    @Test
    void rejectsBadSettings() throws Exception {
        TestRealm realm = TestRealm.newRealm("unit-time-bad");
        String unit = createUnit(realm, "Branch", null, LocalDate.of(2020, 4, 1));
        assertEquals(200, realm.api.putWithVersion("/org-units/" + unit + "/time-settings",
                "{\"timeZone\": \"Asia/Tokyo\", \"dayStart\": \"04:00\"}").statusCode());

        HttpResponse<String> badZone = realm.api.withAcceptLanguage("ja")
                .putWithVersion("/org-units/" + unit + "/time-settings", "{\"timeZone\": \"Tokyo\"}");
        HttpResponse<String> badStart = realm.api.putWithVersion("/org-units/" + unit + "/time-settings",
                "{\"dayStart\": \"4am\"}");

        assertEquals(400, badZone.statusCode(), badZone.body());
        JsonNode zoneError = Api.jsonBody(badZone);
        assertEquals("org_unit.time_zone_invalid", zoneError.get("error").asText());
        assertEquals("Tokyo", zoneError.get("params").get("value").asText());
        assertTrue(zoneError.get("message").asText().contains("タイムゾーン"), zoneError.toString());
        assertEquals(400, badStart.statusCode(), badStart.body());
        assertEquals("org_unit.day_start_invalid", Api.jsonBody(badStart).get("error").asText());
        // Java would store "+9" as "+09:00", so only the form that Java gives back is taken.
        HttpResponse<String> shortOffset = realm.api.putWithVersion("/org-units/" + unit + "/time-settings",
                "{\"timeZone\": \"+9\"}");
        assertEquals(400, shortOffset.statusCode(), shortOffset.body());
        assertEquals("org_unit.time_zone_invalid", Api.jsonBody(shortOffset).get("error").asText());
        assertEquals(404, realm.api.putWithVersion("/org-units/nope/time-settings", "{}").statusCode());
        JsonNode kept = Api.jsonBody(realm.api.sendGet("/org-units/" + unit));
        assertEquals("Asia/Tokyo", kept.get("timeZone").asText());
        assertEquals("04:00", kept.get("dayStart").asText());
    }

    @Test
    void anEmptySettingFailsAndNullRemovesIt() throws Exception {
        TestRealm realm = TestRealm.newRealm("unit-time-empty");
        String unit = createUnit(realm, "Branch", null, LocalDate.of(2020, 4, 1));
        String path = "/org-units/" + unit + "/time-settings";
        assertEquals(200, realm.api.putWithVersion(path, "{\"timeZone\": \"Asia/Tokyo\", \"dayStart\": \"04:00\"}")
                .statusCode());

        for (String body : new String[] {"{\"timeZone\": \"\", \"dayStart\": \"04:00\"}",
            "{\"timeZone\": \"Asia/Tokyo\", \"dayStart\": \"  \"}"}) {
            HttpResponse<String> empty = realm.api.putWithVersion(path, body);
            assertEquals(400, empty.statusCode(), empty.body());
            JsonNode error = Api.jsonBody(empty);
            assertEquals("invalid.blank", error.get("error").asText());
            assertEquals(body.contains("\"\"") ? "timeZone" : "dayStart", error.get("params").get("field").asText());
        }
        JsonNode kept = Api.jsonBody(realm.api.sendGet("/org-units/" + unit));
        assertEquals("Asia/Tokyo", kept.get("timeZone").asText());
        assertEquals("04:00", kept.get("dayStart").asText());

        assertEquals(200, realm.api.putWithVersion(path, "{\"timeZone\": null, \"dayStart\": \"04:00\"}")
                .statusCode());
        assertFalse(Api.jsonBody(realm.api.sendGet("/org-units/" + unit)).has("timeZone"));
    }
}
