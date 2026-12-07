package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// The next file of a system must not bring back a person that a mask or an erase cleared.
class RemovedIdsIT {

    private static String row(String externalId, String name) {
        return "{\"externalId\": \"" + externalId + "\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \""
                + name + "\"}}}";
    }

    private static String file(String... rows) {
        return "{\"effectiveDate\": \"2030-04-01\", \"source\": \"hr\", \"people\": [" + String.join(", ", rows) + "]}";
    }

    private static Map<String, String> peopleByName(Api api) throws Exception {
        Map<String, String> ids = new HashMap<>();
        for (JsonNode person : Api.json(api.get("/people"))) {
            ids.put(person.path("names").path("ja").path("name").asText(), person.get("id").asText());
        }
        return ids;
    }

    private static JsonNode error(int status, String code, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        assertEquals(code, Api.json(response).get("error").asText(), response.body());
        return Api.json(response).get("params");
    }

    private static String count(String realmId, String table, String more) throws Exception {
        return KeycloakEnvironment.sql("select count(*) from " + table + " where realm_id = '" + realmId + "'" + more);
    }

    @Test
    void theNextFileBringsBackNoPersonThatAMaskOrAnEraseCleared() throws Exception {
        TestRealm realm = TestRealm.create("removed-ids");
        String realmId = realm.id();
        Api api = realm.api;
        String file = file(row("P-1", "山田 太郎"), row("P-2", "佐藤 花子"), row("P-3", "鈴木 一郎"));
        assertEquals(200, api.post("/imports", file).statusCode());
        Map<String, String> people = peopleByName(api);
        String masked = people.get("山田 太郎");
        String stays = people.get("鈴木 一郎");
        // Another system has an ID for the first person too.
        assertEquals(200, api.putWithVersion("/external-ids", "{\"resourceType\": \"PERSON\", \"resourceId\": \""
                + masked + "\", \"source\": \"payroll\", \"externalId\": \"X-1\"}").statusCode());

        assertEquals(200, api.postWithVersion("/people/" + masked + "/mask", "").statusCode());
        assertEquals(204, api.deleteWithVersion("/people/" + people.get("佐藤 花子") + "/data").statusCode());

        // The same file again, as a dry run and for real.
        for (String dryRun : List.of("true", "false")) {
            HttpResponse<String> again = api.post("/imports", file.replaceFirst("\\{", "{\"dryRun\": " + dryRun + ", "));
            assertEquals(400, again.statusCode(), again.body());
            JsonNode report = Api.json(again);
            assertTrue(report.has("applied"), again.body());
            assertFalse(report.get("applied").asBoolean());
            assertEquals(List.of("external_id.removed", "external_id.removed"),
                    report.get("errors").findValuesAsText("error"));
            assertEquals(List.of("P-1", "P-2"), report.get("errors").findValuesAsText("externalId"));
            assertEquals(List.of("0", "1"), report.get("errors").findValuesAsText("row"));
        }
        assertEquals(Map.of("", masked, "鈴木 一郎", stays), peopleByName(api));

        // A single write gets the same answer, for the ID of each system.
        JsonNode refused = error(409, "external_id.removed", api.post("/people", "{\"source\": \"hr\", "
                + "\"externalId\": \"P-2\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"佐藤 花子\"}}}"));
        assertEquals("hr P-2", refused.get("source").asText() + " " + refused.get("externalId").asText());
        error(409, "external_id.removed", api.putWithVersion("/external-ids", "{\"resourceType\": \"PERSON\", "
                + "\"resourceId\": \"" + stays + "\", \"source\": \"payroll\", \"externalId\": \"X-1\"}"));
        // Only the IDs of people are remembered. Another kind of resource takes the same ID.
        assertEquals(201, api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病棟\"}}, "
                + "\"validFrom\": \"2020-04-01\", \"source\": \"hr\", \"externalId\": \"P-1\"}").statusCode());

        // The realm keeps a hash for each ID and one key, and neither holds an ID.
        assertEquals("3", count(realmId, "fuhito_removed_id", ""));
        assertEquals("3", count(realmId, "fuhito_removed_id", " and hash ~ '^[0-9a-f]{64}$'"));
        assertEquals("1", count(realmId, "fuhito_removed_id_key", ""));
        // Another realm has its own list.
        TestRealm other = TestRealm.create("removed-ids-other");
        assertEquals(200, other.api.post("/imports", file).statusCode());

        // The person comes back, so the ID is allowed again. The log tells who did it and when, and not the ID.
        assertEquals(204, api.delete("/removed-ids?source=hr&externalId=P-1").statusCode());
        JsonNode gone = error(404, "external_id.not_removed", api.delete("/removed-ids?source=hr&externalId=P-1"));
        assertEquals("hr P-1", gone.get("source").asText() + " " + gone.get("externalId").asText());
        HttpResponse<String> passed = api.post("/imports", file(row("P-1", "山田 太郎"), row("P-3", "鈴木 一郎")));
        assertEquals(200, passed.statusCode(), passed.body());
        assertEquals(1, Api.json(passed).get("counts").get("people").get("created").asInt());
        JsonNode log = Api.json(api.get("/change-log?resourceType=FUHITO_REMOVED_ID"));
        assertEquals(List.of("DELETE"), log.findValuesAsText("operation"));
        assertTrue(log.get(0).get("resourcePath").asText().startsWith("fuhito/removed-ids/"));
        assertTrue(log.get(0).has("actorUserId"), log.toString());
        assertFalse(log.toString().contains("P-1"));
        assertEquals("2", count(realmId, "fuhito_removed_id", ""));

        realm.remove();
        assertEquals("0", count(realmId, "fuhito_removed_id", ""));
        assertEquals("0", count(realmId, "fuhito_removed_id_key", ""));
    }

    @Test
    void aPersonTakesItsIdAgainOnlyAfterTheMaskIsGoneAndTheIdIsAllowed() throws Exception {
        TestRealm realm = TestRealm.create("removed-ids-back");
        Api api = realm.api;
        assertEquals(200, api.post("/imports", file(row("P-1", "山田 太郎"))).statusCode());
        String person = peopleByName(api).get("山田 太郎");
        HttpResponse<String> mask = api.postWithVersion("/people/" + person + "/mask", "");
        assertEquals(200, mask.statusCode(), mask.body());
        ObjectNode back = (ObjectNode) Api.json(api.get("/people/" + person));
        back.put("externalId", "P-1").put("primaryLanguage", "ja").putObject("names").putObject("ja")
                .put("name", "山田 太郎");

        error(409, "person.masked", api.put("/people/" + person, back.toString()));
        assertEquals(204, api.deleteWithVersion("/people/" + person + "/mask").statusCode());
        back.put("version", back.get("version").asLong() + 1);
        error(409, "external_id.removed", api.put("/people/" + person, back.toString()));
        assertEquals(204, api.delete("/removed-ids?source=hr&externalId=P-1").statusCode());

        HttpResponse<String> given = api.put("/people/" + person, back.toString());
        assertEquals(200, given.statusCode(), given.body());
        assertEquals(person, Api.json(api.get("/external-ids/lookup?resourceType=PERSON&source=hr&externalId=P-1"))
                .get("resourceId").asText());
    }

    @Test
    void aRestoreKeepsTheListAndAnExportHasNoneOfIt() throws Exception {
        TestRealm realm = TestRealm.create("removed-ids-restore");
        Api api = realm.api;
        assertEquals(200, api.post("/imports", file(row("P-1", "山田 太郎"), row("P-2", "佐藤 花子"))).statusCode());
        Map<String, String> people = peopleByName(api);
        ObjectNode before = RealmExportIT.export(api);
        assertEquals(200, api.postWithVersion("/people/" + people.get("山田 太郎") + "/mask", "").statusCode());
        assertEquals(204, api.deleteWithVersion("/people/" + people.get("佐藤 花子") + "/data").statusCode());
        String hash = KeycloakEnvironment.sql("select hash from fuhito_removed_id where realm_id = '" + realm.id()
                + "'");
        String key = KeycloakEnvironment.sql("select secret from fuhito_removed_id_key where realm_id = '"
                + realm.id() + "'");

        ObjectNode after = RealmExportIT.export(api);
        assertEquals(64, hash.length());
        assertEquals(44, key.length());
        assertFalse(after.toString().contains(hash));
        assertFalse(after.toString().contains(key));
        assertFalse(api.get("/change-log?max=1000").body().contains(hash));

        // The export from after the mask and the erase has neither ID. The realm still knows both.
        assertEquals(200, api.post("/restore?replace=true", after.toString()).statusCode());
        assertEquals(400, api.post("/imports", file(row("P-1", "山田 太郎"), row("P-2", "佐藤 花子"))).statusCode());
        // The export from before them has both people. The erased one is erased again, and the masked one is back
        // with the ID. The ID stays in the list, so the person keeps it and no other person takes it.
        before.set("erasures", after.get("erasures"));
        assertEquals(200, api.post("/restore?replace=true", before.toString()).statusCode());
        assertEquals("2", count(realm.id(), "fuhito_removed_id", ""));
        HttpResponse<String> again = api.post("/imports", file(row("P-1", "山田 次郎"), row("P-2", "佐藤 花子")));
        assertEquals(400, again.statusCode(), again.body());
        assertEquals(List.of("P-2"), Api.json(again).get("errors").findValuesAsText("externalId"));

        // A realm on another server knows only the IDs of the people that the restore erases again. The first
        // realm goes away, because an ID of a row names one row of the whole database.
        TestRealm target = TestRealm.create("removed-ids-target");
        realm.remove();
        HttpResponse<String> restored = target.api.post("/restore", before.toString());
        assertEquals(200, restored.statusCode(), restored.body());
        assertEquals("1", count(target.id(), "fuhito_removed_id", ""));
        HttpResponse<String> elsewhere = target.api.post("/imports", file(row("P-2", "佐藤 花子")));
        assertEquals(400, elsewhere.statusCode(), elsewhere.body());
        assertEquals(List.of("external_id.removed"), Api.json(elsewhere).get("errors").findValuesAsText("error"));
    }

    @Test
    void allowingAnIdNeedsTheSystemAndBothValues() throws Exception {
        TestRealm realm = TestRealm.create("removed-ids-caller");
        Api api = realm.api;

        // The realm lists no system "other" for the client of the test.
        assertEquals("other", error(403, "source.not_allowed",
                api.delete("/removed-ids?source=other&externalId=P-1")).get("source").asText());
        assertEquals("source", error(400, "invalid.required", api.delete("/removed-ids?externalId=P-1"))
                .get("field").asText());
        assertEquals("externalId", error(400, "invalid.required", api.delete("/removed-ids?source=hr"))
                .get("field").asText());
        // A realm where no mask and no erase ran has no key and no list.
        error(404, "external_id.not_removed", api.delete("/removed-ids?source=hr&externalId=P-1"));
        assertEquals("0", count(realm.id(), "fuhito_removed_id_key", ""));
        assertEquals(401, new Api(realm.name, null).delete("/removed-ids?source=hr&externalId=P-1").statusCode());
    }
}
