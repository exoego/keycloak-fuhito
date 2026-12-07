package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

// A caller who may read only the structure, in a realm with fuhito.structure.daysAhead, must not tell an org unit
// that starts after the limit from no org unit.
class StructureLimitIT {

    private static final List<String> READS = List.of("", "/children", "/children/count", "/subtree",
            "/subtree/count", "/path", "/succession");

    private static String unit(Api api, String name, LocalDate from, String more) throws Exception {
        HttpResponse<String> created = api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"" + name + "\"}}, \"validFrom\": \"" + from + "\"" + more + "}");
        assertEquals(201, created.statusCode(), created.body());
        return Api.json(created).get("id").asText();
    }

    private static String error(HttpResponse<String> response) throws Exception {
        return response.statusCode() + " " + Api.json(response).path("error").asText();
    }

    @Test
    void aUnitThatStartsAfterTheLimitAnswersAsNoUnitDoes() throws Exception {
        TestRealm realm = TestRealm.create("structure-limit-unit", Map.of("fuhito.structure.daysAhead", "30"));
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        Api limited = PermissionsIT.administrator(admin, realm.name, "realm-management", "limited",
                "fuhito-view-structure");
        Api everything = PermissionsIT.administrator(admin, realm.name, "realm-management", "everything",
                "fuhito-view-people");
        LocalDate lastDay = LocalDate.now(ZoneOffset.UTC).plusDays(30);
        String later = unit(realm.api, "Later", lastDay.plusDays(1), ", \"externalId\": \"L-1\", \"source\": \"hr\"");
        String soon = unit(realm.api, "Soon", lastDay, ", \"externalId\": \"S-1\", \"source\": \"hr\"");
        String none = UUID.randomUUID().toString();

        for (String read : READS) {
            // Each request gets the same answer for the unit and for no unit, also with a bad parameter.
            for (String query : List.of("", "?asOf=" + lastDay, "?hierarchy=none", "?asOf=" + lastDay.plusDays(1),
                    "?asOf=soon")) {
                HttpResponse<String> hidden = limited.get("/org-units/" + later + read + query);
                HttpResponse<String> missing = limited.get("/org-units/" + none + read + query);
                assertEquals(missing.statusCode(), hidden.statusCode(), read + query);
                assertEquals(missing.body().replace(none, later), hidden.body(), read + query);
            }
            assertEquals("404 org_unit.not_found", error(limited.get("/org-units/" + later + read)), read);
        }
        assertEquals("403 structure.too_far_ahead",
                error(limited.get("/org-units/" + later + "?asOf=" + lastDay.plusDays(1))));
        // A caller with no limit still learns that the unit starts later.
        assertEquals("404 org_unit.not_valid_on", error(everything.get("/org-units/" + later)));
        assertEquals(200, everything.get("/org-units/" + later + "/succession").statusCode());
        // So does the limited caller for a unit that starts on the last day that it may read.
        assertEquals("404 org_unit.not_valid_on", error(limited.get("/org-units/" + soon)));
        assertEquals(200, limited.get("/org-units/" + soon + "?asOf=" + lastDay).statusCode());
        assertEquals(200, limited.get("/org-units/" + soon + "/succession").statusCode());

        String list = "/external-ids?resourceType=ORG_UNIT&resourceId=";
        HttpResponse<String> hidden = limited.get(list + later);
        HttpResponse<String> missing = limited.get(list + none);
        assertEquals("404 external_id.resource_unknown", error(hidden));
        assertEquals(missing.body().replace(none, later), hidden.body());
        assertEquals(List.of("L-1"), Api.json(everything.get(list + later)).findValuesAsText("externalId"));
        assertEquals(List.of("S-1"), Api.json(limited.get(list + soon)).findValuesAsText("externalId"));
        assertEquals("400 invalid.required", error(limited.get("/external-ids?resourceType=ORG_UNIT")));
    }

    // The version counts every write of the unit. The docs say that a limited caller learns this much.
    @Test
    void aChangeAfterTheLimitCountsUpTheVersionAndShowsNothingElse() throws Exception {
        TestRealm realm = TestRealm.create("structure-limit-version", Map.of("fuhito.structure.daysAhead", "30"));
        Api limited = PermissionsIT.administrator(KEYCLOAK.getKeycloakAdminClient(), realm.name, "realm-management",
                "limited", "fuhito-view-structure");
        String unit = unit(realm.api, "Now", LocalDate.of(2020, 4, 1), "");
        JsonNode before = Api.json(limited.get("/org-units/" + unit));

        HttpResponse<String> renamed = realm.api.putWithVersion("/org-units/" + unit, "{\"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"Later\"}}, \"validFrom\": \""
                + LocalDate.now(ZoneOffset.UTC).plusDays(31) + "\"}");
        assertEquals(200, renamed.statusCode(), renamed.body());
        JsonNode after = Api.json(limited.get("/org-units/" + unit));

        assertNotEquals(before.get("version").asLong(), after.get("version").asLong());
        assertEquals(before.toString().replace("\"version\":" + before.get("version"),
                "\"version\":" + after.get("version")), after.toString());

        // The same holds for later names of a reference item.
        String title = realm.refItem("JOB_TITLE", "chief", "主任");
        JsonNode titleBefore = Api.json(limited.get("/ref-items/" + title));
        assertEquals(200, realm.api.putWithVersion("/ref-items/" + title, "{\"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"主任補佐\"}}, \"validFrom\": \""
                + LocalDate.now(ZoneOffset.UTC).plusDays(31) + "\"}").statusCode());
        JsonNode titleAfter = Api.json(limited.get("/ref-items/" + title));
        assertNotEquals(titleBefore.get("version").asLong(), titleAfter.get("version").asLong());
        assertEquals(titleBefore.toString().replace("\"version\":" + titleBefore.get("version"),
                "\"version\":" + titleAfter.get("version")), titleAfter.toString());
    }
}
