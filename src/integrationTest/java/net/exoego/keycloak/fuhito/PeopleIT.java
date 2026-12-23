package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.ws.rs.core.Response;
import net.exoego.keycloak.userstore.UsersWithNoRow;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.representations.idm.ComponentRepresentation;

import static net.exoego.keycloak.fuhito.RestoreIds.uuidOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PeopleIT {

    private static TestRealm realm;
    private static TestRealm otherRealm;
    private static Api api;

    @BeforeAll
    static void createRealms() {
        realm = TestRealm.withEmployer("people");
        otherRealm = TestRealm.withEmployer("people");
        api = realm.api;
    }

    private static JsonNode createdBody(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static JsonNode okBody(HttpResponse<String> response) throws Exception {
        assertEquals(200, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static String errorOf(int status, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        return Api.jsonBody(response).get("error").asText();
    }

    @Test
    void createsReadsReplacesAndDeletesAPersonWithNoUser() throws Exception {
        realm.defineAttribute("PERSON", "派遣元", "STRING");
        JsonNode person = createdBody(api.postJson("/people", """
                {"primaryLanguage": "ja", "names": {
                  "ja": {"name": "山田 太郎", "phoneticName": "やまだ たろう"},
                  "en-US": {"name": "Taro Yamada"}},
                 "attributes": {"派遣元": "A社"}, "externalId": "P-1", "source": "hr"}
                """));
        String id = person.get("id").asText();

        assertFalse(person.has("userId"));
        // With no Accept-Language, a read gives the primary names.
        assertEquals("山田 太郎", person.get("name").asText());
        assertEquals("やまだ たろう", person.get("phoneticName").asText());
        assertEquals("RECORD", person.get("nameSource").asText());
        assertEquals("ja", person.get("primaryLanguage").asText());
        assertEquals("Taro Yamada", person.get("names").get("en-US").get("name").asText());
        assertEquals("A社", person.get("attributes").get("派遣元").asText());
        assertEquals(List.of("hr=P-1"), Api.externalIds(person));
        assertFalse(person.has("externalId"));
        assertEquals("hr", person.get("source").asText());
        assertEquals(person, okBody(api.sendGet("/people/" + id)));
        // The first language of Accept-Language gives the names of that tag in any case, else of that language with
        // no region.
        Api english = api.withAcceptLanguage("en-US, ja;q=0.5");
        JsonNode inEnglish = okBody(english.sendGet("/people/" + id));
        assertEquals("Taro Yamada", inEnglish.get("name").asText());
        assertFalse(inEnglish.has("phoneticName"));
        assertEquals(person.get("names"), inEnglish.get("names"));
        JsonNode found = okBody(english.sendGet("/people?q=taro%20yamada"));
        assertEquals(1, found.size());
        assertEquals("Taro Yamada", found.get(0).get("name").asText());
        assertEquals("山田 太郎", okBody(api.withAcceptLanguage("en").sendGet("/people/" + id)).get("name").asText());

        JsonNode changed = okBody(api.putWithVersion("/people/" + id, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\"}}}"));
        assertEquals("山田 花子", changed.get("name").asText());
        assertEquals(1, changed.get("names").size());
        assertFalse(changed.has("phoneticName"));
        assertEquals(List.of("hr=P-1"), Api.externalIds(changed));
        // A replace with the ID of another system adds it. The person keeps the system that made it.
        JsonNode payroll = okBody(api.putWithVersion("/people/" + id, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\"}}, \"source\": \"payroll\", "
                + "\"externalId\": \"E-5\"}"));
        assertEquals(List.of("hr=P-1", "payroll=E-5"), Api.externalIds(payroll));
        assertEquals("hr", payroll.get("source").asText());

        assertEquals(204, api.deleteWithVersion("/people/" + id).statusCode());
        assertEquals("person.not_found", errorOf(404, api.sendGet("/people/" + id)));
        assertEquals(List.of("CREATE", "UPDATE", "UPDATE", "DELETE"),
                Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_PERSON&resourceId=" + id))
                        .findValuesAsText("operation"));
    }

    @Test
    void aPersonWithNoNameOfItsOwnShowsTheNameOfKeycloak() throws Exception {
        String user = realm.createUser("taro", "Taro", "Yamada");
        String nameless = realm.createUser("nameless");

        JsonNode person = createdBody(api.postJson("/people", "{\"userId\": \"" + user + "\"}"));
        assertEquals(user, person.get("userId").asText());
        assertEquals("Taro Yamada", person.get("name").asText());
        assertEquals("KEYCLOAK", person.get("nameSource").asText());
        // The change log has no name.
        HttpResponse<String> log = api.sendGet("/change-log?resourceType=FUHITO_PERSON&resourceId=" + person.get("id").asText());
        assertEquals(1, Api.jsonBody(log).size());
        assertFalse(log.body().contains("Taro"), log.body());

        assertFalse(person.has("primaryLanguage"));
        assertEquals(0, person.get("names").size());

        JsonNode noName = createdBody(api.postJson("/people", "{\"userId\": \"" + nameless + "\"}"));
        assertFalse(noName.has("name"));
        assertFalse(noName.has("nameSource"));

        // A list reads the users of its page together, and gives the same names.
        Map<String, JsonNode> listed = new HashMap<>();
        okBody(api.sendGet("/people?max=1000")).forEach(row -> listed.put(row.get("id").asText(), row));
        assertEquals("Taro Yamada", listed.get(person.get("id").asText()).get("name").asText());
        assertEquals("KEYCLOAK", listed.get(person.get("id").asText()).get("nameSource").asText());
        assertFalse(listed.get(noName.get("id").asText()).has("name"));

        // A name of the record wins from then on.
        JsonNode named = okBody(api.putWithVersion("/people/" + person.get("id").asText(), "{\"userId\": \"" + user
                + "\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 太郎\"}}}"));
        assertEquals("山田 太郎", named.get("name").asText());
        assertEquals("RECORD", named.get("nameSource").asText());

        JsonNode found = okBody(api.sendGet("/people?userId=" + user));
        assertEquals(List.of(person.get("id").asText()), found.findValuesAsText("id"));
        assertEquals(0, okBody(api.sendGet("/people?userId=nobody")).size());
        assertEquals(1, api.readCount("/people/count?userId=" + user));
        assertEquals(0, api.readCount("/people/count?userId=nobody"));
    }

    @Test
    void aUserThatAProviderImportedIsReadFromItsRow() throws Exception {
        String user = realm.createUser("imported", "Hanako", "Suzuki");
        String person = createdBody(api.postJson("/people", "{\"userId\": \"" + user + "\"}")).get("id").asText();
        // Keycloak has no provider with this ID, so its own read of the user fails or gives the old name.
        KeycloakEnvironment.runSql("update user_entity set federation_link = 'no-provider', last_name = 'Tanaka'"
                + " where id = '" + user + "' returning id");

        assertEquals("Hanako Tanaka", okBody(api.sendGet("/people/" + person)).get("name").asText());
        JsonNode listed = okBody(api.sendGet("/people?userId=" + user));
        assertEquals("Hanako Tanaka", listed.get(0).get("name").asText());
        List<String> usernames = okBody(api.sendGet("/export/people?max=1000")).findValuesAsText("username");
        assertTrue(usernames.contains("imported"), usernames.toString());
    }

    @Test
    void aUserWithNoRowIsReadThroughKeycloak() throws Exception {
        TestRealm stores = TestRealm.newRealm("user-store");
        var ofRealm = KeycloakEnvironment.KEYCLOAK.getKeycloakAdminClient().realm(stores.name);
        var store = new ComponentRepresentation();
        store.setName("store");
        store.setProviderId(UsersWithNoRow.PROVIDER_ID);
        store.setProviderType("org.keycloak.storage.UserStorageProvider");
        store.setParentId(ofRealm.toRepresentation().getId());
        String user;
        try (Response created = ofRealm.components().add(store)) {
            user = "f:" + CreatedResponseUtil.getCreatedId(created) + ":" + UsersWithNoRow.ONLY_USER;
        }
        String person = createdBody(stores.api.postJson("/people", "{\"userId\": \"" + user + "\"}"))
                .get("id").asText();

        assertEquals("Jiro Sato", okBody(stores.api.sendGet("/people/" + person)).get("name").asText());
        assertEquals(List.of("Jiro Sato"), okBody(stores.api.sendGet("/people")).findValuesAsText("name"));
        assertEquals(List.of(UsersWithNoRow.ONLY_USER),
                okBody(stores.api.sendGet("/export/people")).findValuesAsText("username"));
        stores.removeRealm();
    }

    @Test
    void aRealmCanPutTheFamilyNameFirst() throws Exception {
        TestRealm japanese = TestRealm.withEmployer("people-order", Map.of("fuhito.nameOrder", "family-first"));
        String user = japanese.createUser("taro", "太郎", "山田");

        JsonNode person = createdBody(japanese.api.postJson("/people", "{\"userId\": \"" + user + "\"}"));

        assertEquals("山田 太郎", person.get("name").asText());
        assertEquals("KEYCLOAK", person.get("nameSource").asText());
    }

    @Test
    void listsThePeopleInPages() throws Exception {
        TestRealm scratch = TestRealm.withEmployer("people-list");
        for (String name : List.of("A", "B", "C")) {
            createdBody(scratch.api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name + "\"}}}"));
        }

        List<String> all = okBody(scratch.api.sendGet("/people")).findValuesAsText("id");
        assertEquals(3, all.size());
        assertEquals(all.stream().sorted().toList(), all);
        assertEquals(all.subList(1, 3), okBody(scratch.api.sendGet("/people?first=1&max=5")).findValuesAsText("id"));
        assertEquals(all.subList(0, 1), okBody(scratch.api.sendGet("/people?max=1")).findValuesAsText("id"));
        assertEquals(0, okBody(otherRealm.api.sendGet("/people")).size());
        // The path segment count wins over the ID of a person, and the ID still reads the person.
        assertEquals(3, scratch.api.readCount("/people/count"));
        assertEquals(all.get(0), okBody(scratch.api.sendGet("/people/" + all.get(0))).get("id").asText());
        assertEquals(0, otherRealm.api.readCount("/people/count"));
    }

    @Test
    void theLinkHeaderLeadsThroughEveryPage() throws Exception {
        TestRealm scratch = TestRealm.newRealm("people-cursor");
        for (String name : List.of("A", "B", "C", "D", "E")) {
            createdBody(scratch.api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name + "\"}}}"));
        }
        List<String> all = okBody(scratch.api.sendGet("/people")).findValuesAsText("id");
        String prefix = "/admin/realms/" + scratch.name + "/fuhito";

        // A page that is not full has no link.
        assertTrue(scratch.api.sendGet("/people").headers().firstValue("Link").isEmpty());

        List<String> followed = new ArrayList<>();
        String path = "/people?max=2";
        int pages = 0;
        while (path != null) {
            HttpResponse<String> response = scratch.api.sendGet(path);
            assertEquals(200, response.statusCode(), response.body());
            followed.addAll(Api.jsonBody(response).findValuesAsText("id"));
            pages++;
            String link = response.headers().firstValue("Link").orElse(null);
            if (link == null) {
                path = null;
            } else {
                assertTrue(link.endsWith(">; rel=\"next\""), link);
                String url = link.substring(1, link.indexOf('>'));
                assertTrue(url.contains("after=people.v1__") && url.contains("max=2") && !url.contains("first="), url);
                path = url.substring(url.indexOf(prefix) + prefix.length());
            }
        }
        assertEquals(all, followed);
        // Two full pages, and one with the last person and no link.
        assertEquals(3, pages);

        // A cursor of another list, of another version, or with no name is rejected.
        for (String cursor : List.of("members.v1__u__1__2026-04-01__a", "people.v0__" + all.get(0), all.get(0))) {
            HttpResponse<String> bad = scratch.api.sendGet("/people?after=" + cursor);
            assertEquals(400, bad.statusCode(), bad.body());
            assertEquals("invalid.cursor", Api.jsonBody(bad).get("error").asText());
            assertTrue(Api.jsonBody(bad).get("message").asText().contains("people.v1"), bad.body());
        }
        assertEquals(all.subList(1, 5), okBody(scratch.api.sendGet("/people?after=people.v1__" + all.get(0))).findValuesAsText("id"));
        HttpResponse<String> both = scratch.api.sendGet("/people?first=1&after=people.v1__" + all.get(0));
        assertEquals(400, both.statusCode(), both.body());
        assertEquals("invalid.cursor_with_first", Api.jsonBody(both).get("error").asText());
    }

    @Test
    void rejectsBadRequests() throws Exception {
        String user = realm.createUser("linked");
        String id = createdBody(api.postJson("/people", "{\"userId\": \"" + user
                + "\", \"externalId\": \"P-9\", \"source\": \"hr\"}")).get("id").asText();
        String other = createdBody(api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Other\"}}}")).get("id").asText();

        assertEquals("person.name_required", errorOf(400, api.postJson("/people", "{}")));
        assertEquals("person.user_unknown", errorOf(400, api.postJson("/people", "{\"userId\": \"nobody\"}")));
        assertEquals("person.user_taken", errorOf(409, api.postJson("/people", "{\"userId\": \"" + user + "\"}")));
        assertEquals("person.user_taken", errorOf(409, api.putWithVersion("/people/" + other,
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Other\"}}, \"userId\": \"" + user
                        + "\"}")));
        assertEquals("external_id.taken", errorOf(409, api.postJson("/people",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"X\"}}, \"externalId\": \"P-9\", "
                        + "\"source\": \"hr\"}")));
        // The names need a primary language, which must be one of them.
        assertEquals("invalid.required",
                errorOf(400, api.postJson("/people", "{\"names\": {\"ja\": {\"name\": \"X\"}}}")));
        HttpResponse<String> notAKey = api.postJson("/people", "{\"primaryLanguage\": \"en\", \"names\": {\"ja\": "
                + "{\"name\": \"X\"}}}");
        assertEquals("invalid.primary_language", errorOf(400, notAKey));
        assertTrue(Api.jsonBody(notAKey).get("message").asText().contains("\"en\""), notAKey.body());
        HttpResponse<String> blank = api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \" \"}}}");
        assertEquals("invalid.blank", errorOf(400, blank));
        assertTrue(Api.jsonBody(blank).get("message").asText().contains("names.ja.name"), blank.body());
        HttpResponse<String> phonetic = api.putWithVersion("/people/" + other, "{\"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"Other\", \"phoneticName\": \"\"}}}");
        assertEquals("invalid.blank", errorOf(400, phonetic));
        assertEquals("names.ja.phoneticName", Api.jsonBody(phonetic).get("params").get("field").asText());
        assertEquals("invalid.blank", errorOf(400, api.postJson("/people", "{\"userId\": \" \"}")));
        assertEquals("invalid.required", errorOf(400, api.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"X\"}}, \"externalId\": \"P-8\"}")));
        assertEquals("person.not_found", errorOf(404, otherRealm.api.sendGet("/people/" + id)));
        assertEquals("person.not_found", errorOf(404, otherRealm.api.putWithVersion("/people/" + id, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"X\"}}}")));
        assertEquals("person.not_found", errorOf(404, otherRealm.api.deleteWithVersion("/people/" + id)));
    }

    @Test
    void anEmptyListFailsInTheAttributesOfAPerson() throws Exception {
        realm.textList("PERSON", "languages");
        String person = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"空のリスト\"}}, "
                + "\"attributes\": {\"languages\": %s}}";
        HttpResponse<String> create = api.postJson("/people", person.formatted("[]"));
        assertEquals("invalid.blank", errorOf(400, create));
        assertEquals("attributes.languages", Api.jsonBody(create).get("params").get("field").asText());

        String id = createdBody(api.postJson("/people", person.formatted("[\"ja\"]"))).get("id").asText();
        HttpResponse<String> replace = api.putWithVersion("/people/" + id, person.formatted("[]"));
        assertEquals("invalid.blank", errorOf(400, replace));
        assertEquals("attributes.languages", Api.jsonBody(replace).get("params").get("field").asText());
        assertEquals("ja", okBody(api.sendGet("/people/" + id)).get("attributes").get("languages").get(0).asText());
    }

    @Test
    void findsPeopleByNameAndByStaffNumber() throws Exception {
        TestRealm scratch = TestRealm.withEmployer("people-search");
        Api scratchApi = scratch.api;
        String unit = createdBody(scratchApi.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2020-04-01\"}"))
                .get("id").asText();
        String hanako = createdBody(scratchApi.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"山田 花子\", \"phoneticName\": \"やまだ はなこ\"}, \"en\": {\"name\": \"Hanako Yamada\"}}}"))
                .get("id").asText();
        createdBody(scratchApi.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Other\"}}}"));
        // A person who takes the name of the Keycloak user.
        String user = scratch.createUser("tsuzuki", "Ichiro", "Tsuzuki");
        JsonNode staff = createdBody(scratchApi.postJson("/staff",
                "{\"userId\": \"" + user + "\", \"orgUnitId\": \"" + unit
                + "\", \"staffNumber\": \"S-77\", \"validFrom\": \"2020-04-01\"}"));
        String ichiro = staff.get("periodOfService").get("personId").asText();

        for (Map.Entry<String, String> found : Map.of("%E3%82%84%E3%81%BE%E3%81%A0", hanako, "HANAKO", hanako,
                "ichiro", ichiro, "TSUZUKI", ichiro).entrySet()) {
            assertEquals(List.of(found.getValue()), okBody(scratchApi.sendGet("/people?q=" + found.getKey()))
                    .findValuesAsText("id"), found.getKey());
        }
        assertEquals(List.of(ichiro), okBody(scratchApi.sendGet("/people?staffNumber=S-77")).findValuesAsText("id"));
        assertEquals(List.of(), okBody(scratchApi.sendGet("/people?q=hanako&staffNumber=S-77")).findValuesAsText("id"));
        assertEquals(1, scratchApi.readCount("/people/count?staffNumber=S-77"));
        assertEquals(1, scratchApi.readCount("/people/count?q=TSUZUKI"));
        assertEquals(0, scratchApi.readCount("/people/count?q=hanako&staffNumber=S-77"));
        // A text of only spaces fails as in a body. It used to count every person.
        HttpResponse<String> spaces = scratchApi.sendGet("/people/count?q=%20");
        assertEquals(400, spaces.statusCode(), spaces.body());
        assertEquals("invalid.blank", Api.jsonBody(spaces).get("error").asText());
        // The keys of the names in other languages are not names.
        assertEquals(List.of(), okBody(scratchApi.sendGet("/people?q=en")).findValuesAsText("id"));

        // A masked person has no name to find.
        assertEquals(200, scratchApi.postWithVersion("/people/" + hanako + "/mask", "").statusCode());
        assertEquals(List.of(), okBody(scratchApi.sendGet("/people?q=hanako")).findValuesAsText("id"));
    }

    // No read of a person has the username or the email of its user. A search by them would tell them to a caller
    // that Keycloak does not let view users, one letter at a time.
    @Test
    void theUsernameAndTheEmailOfTheUserAreNotSearched() throws Exception {
        TestRealm scratch = TestRealm.newRealm("people-search-user");
        Api scratchApi = scratch.api;
        String user = scratch.createUser("u4711", "Ichiro", "Tsuzuki", "nurse.ward3@example.com");
        String person = createdBody(scratchApi.postJson("/people", "{\"userId\": \"" + user + "\"}")).get("id")
                .asText();
        String countByUser = "/people/count?userId=" + user;

        for (String text : List.of("u4711", "u47", "nurse.ward3@example.com", "nurse", "example.com")) {
            assertEquals(List.of(), okBody(scratchApi.sendGet("/people?q=" + text)).findValuesAsText("id"), text);
            assertEquals(0, scratchApi.readCount("/people/count?q=" + text), text);
            assertEquals(0, scratchApi.readCount(countByUser + "&q=" + text), text);
        }
        for (String text : List.of("ichiro", "tsuz")) {
            assertEquals(List.of(person), okBody(scratchApi.sendGet("/people?q=" + text)).findValuesAsText("id"), text);
            assertEquals(1, scratchApi.readCount(countByUser + "&q=" + text), text);
        }
    }

    @Test
    void theUserIsOneMoreFilterOfThePeople() throws Exception {
        TestRealm scratch = TestRealm.withEmployer("people-user");
        Api scratchApi = scratch.api;
        String unit = createdBody(scratchApi.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2020-04-01\"}"))
                .get("id").asText();
        String user = scratch.createUser("sato", "Hanako", "Sato");
        String person = createdBody(scratchApi.postJson("/staff",
                "{\"userId\": \"" + user + "\", \"orgUnitId\": \"" + unit
                + "\", \"staffNumber\": \"N-1\", \"validFrom\": \"2020-04-01\"}")).get("periodOfService").get(
                "personId").asText();
        createdBody(scratchApi.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Sato Other\"}}}"));
        String byUser = "/people?userId=" + user;
        String countByUser = "/people/count?userId=" + user;

        assertEquals(List.of(person), okBody(scratchApi.sendGet(byUser)).findValuesAsText("id"));
        assertEquals(List.of(person), okBody(scratchApi.sendGet("/people?staffNumber=N-1")).findValuesAsText("id"));
        assertEquals(2, okBody(scratchApi.sendGet("/people?q=sato")).size());
        assertEquals(List.of(person),
                okBody(scratchApi.sendGet(byUser + "&q=sato&staffNumber=N-1")).findValuesAsText("id"));
        assertEquals(1, scratchApi.readCount(countByUser));
        assertEquals(1, scratchApi.readCount(countByUser + "&q=sato&staffNumber=N-1"));

        assertEquals(List.of(), okBody(scratchApi.sendGet(byUser + "&staffNumber=N-999")).findValuesAsText("id"));
        assertEquals(List.of(), okBody(scratchApi.sendGet(byUser + "&q=tanaka")).findValuesAsText("id"));
        assertEquals(0, scratchApi.readCount(countByUser + "&q=tanaka"));
        assertEquals(0, scratchApi.readCount(countByUser + "&staffNumber=N-999"));

        assertEquals(List.of(), okBody(scratchApi.sendGet(byUser + "&first=1")).findValuesAsText("id"));
        assertEquals(List.of(), okBody(scratchApi.sendGet(byUser + "&max=0")).findValuesAsText("id"));
        assertEquals(List.of(),
                okBody(scratchApi.sendGet(byUser + "&after=people.v1__" + person)).findValuesAsText("id"));
        assertEquals("invalid.cursor", errorOf(400, scratchApi.sendGet(byUser + "&after=" + person)));
        assertEquals("invalid.cursor_with_first",
                errorOf(400, scratchApi.sendGet(byUser + "&first=1&after=people.v1__" + person)));
        // The link of a full page leads to an empty page, not to the same person again.
        String link = scratchApi.sendGet(byUser + "&max=1").headers().firstValue("Link").orElseThrow();
        String prefix = "/admin/realms/" + scratch.name + "/fuhito";
        assertEquals(0,
                okBody(scratchApi.sendGet(link.substring(link.indexOf(prefix) + prefix.length(), link.indexOf('>'))))
                .size());
    }

    @Test
    void maskingAUserClearsThePersonAndErasingRemovesIt() throws Exception {
        TestRealm scratch = TestRealm.withEmployer("people-personal-data");
        Api scratchApi = scratch.api;
        String user = scratch.createUser("left");
        scratch.defineAttribute("PERSON", "住所", "STRING");
        String kept = createdBody(scratchApi.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Kept\"}}}")).get("id").asText();
        String id = createdBody(scratchApi.postJson("/people",
                "{\"userId\": \"" + user + "\", \"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"山田 太郎\", \"phoneticName\": \"やまだ\"}, \"en\": {\"name\": "
                + "\"Taro Yamada\"}}, \"attributes\": {\"住所\": \"東京都\"}, \"externalId\": \"P-1\", \"source\": \"hr\"}"))
                .get("id").asText();
        String log = "/change-log?resourceType=FUHITO_PERSON&resourceId=";

        assertEquals(200, scratchApi.postJson("/users/" + user + "/mask", "").statusCode());

        JsonNode masked = okBody(scratchApi.sendGet("/people/" + id));
        assertEquals(user, masked.get("userId").asText());
        assertEquals("hr", masked.get("source").asText());
        for (String field : List.of("name", "phoneticName", "primaryLanguage", "externalId")) {
            assertFalse(masked.has(field), field);
        }
        assertEquals(List.of(), Api.externalIds(masked));
        assertEquals(0, masked.get("names").size());
        assertEquals("0", KeycloakEnvironment.runSql("select count(*) from fuhito_person_name where person_id = '"
                + id + "'"));
        assertEquals(0, masked.get("attributes").size());
        HttpResponse<String> maskedLog = scratchApi.sendGet(log + id);
        assertEquals(1, Api.jsonBody(maskedLog).size());
        for (String secret : List.of("山田", "Taro", "やまだ", "東京都", "P-1")) {
            assertFalse(maskedLog.body().contains(secret), secret);
        }

        assertEquals(204, scratchApi.sendDelete("/users/" + user + "/data").statusCode());

        assertEquals("person.not_found", errorOf(404, scratchApi.sendGet("/people/" + id)));
        // The entries hold only IDs, so they stay.
        assertEquals(List.of("CREATE"), Api.jsonBody(scratchApi.sendGet(log + id)).findValuesAsText("operation"));
        assertEquals(List.of("UPDATE", "DELETE"), Api.jsonBody(scratchApi.sendGet(
                "/change-log?resourceType=FUHITO_PERSON_DATA&resourceId=" + id)).findValuesAsText("operation"));
        assertEquals("Kept", okBody(scratchApi.sendGet("/people/" + kept)).get("name").asText());
        assertEquals(1, Api.jsonBody(scratchApi.sendGet(log + kept)).size());
    }

    @Test
    void aPersonWithNoUserCanBeEmployedAndAssigned() throws Exception {
        TestRealm scratch = TestRealm.withEmployer("people-employed");
        Api scratchApi = scratch.api;
        String unit = createdBody(scratchApi.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"validFrom\": \"2020-04-01\"}"))
                .get("id").asText();
        String cleaner = createdBody(scratchApi.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"清掃 花子\"}}}")).get("id").asText();
        String nurse = scratch.createUser("nurse");

        JsonNode periodOfService = createdBody(scratchApi.postJson("/periods-of-service",
                "{\"personId\": \"" + cleaner + "\", \"validFrom\": \"2020-04-01\"}"));
        assertEquals(cleaner, periodOfService.get("personId").asText());
        assertFalse(periodOfService.has("userId"));
        JsonNode assignment = createdBody(scratchApi.postJson("/assignments", "{\"periodOfServiceId\": \""
                + periodOfService.get("id").asText() + "\", \"orgUnitId\": \"" + unit
                + "\", \"validFrom\": \"2020-04-01\", \"head\": true}"));
        assertFalse(assignment.has("userId"));
        // The staff shortcut takes a person too.
        String visitor = createdBody(scratchApi.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"応援 医師\"}}}")).get("id").asText();
        JsonNode staff = createdBody(scratchApi.postJson("/staff",
                "{\"personId\": \"" + visitor + "\", \"orgUnitId\": \""
                + unit + "\", \"validFrom\": \"2020-04-01\"}"));
        assertEquals(visitor, staff.get("periodOfService").get("personId").asText());
        createdBody(scratchApi.postJson("/staff", "{\"userId\": \"" + nurse + "\", \"orgUnitId\": \"" + unit
                + "\", \"validFrom\": \"2020-04-01\"}"));

        JsonNode members = okBody(scratchApi.sendGet("/org-units/" + unit + "/members"));
        assertEquals(3, members.size());
        assertEquals(List.of(nurse), members.findValuesAsText("userId"));
        assertTrue(members.findValuesAsText("personId").containsAll(List.of(cleaner, visitor)));
        // The head has no user, so the derived manager of the nurse has no user ID.
        JsonNode managers = okBody(scratchApi.sendGet("/users/" + nurse + "/managers"));
        assertEquals(1, managers.size());
        assertFalse(managers.get(0).has("userId"));
        assertTrue(managers.get(0).get("derived").asBoolean());

        // The person gets an account later. The period of service then shows the user.
        String account = scratch.createUser("cleaner");
        okBody(scratchApi.putWithVersion("/people/" + cleaner, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"清掃 花子\"}}, \"userId\": \"" + account + "\"}"));
        assertEquals(account, okBody(scratchApi.sendGet("/periods-of-service/"
                + periodOfService.get("id").asText())).get("userId").asText());
        assertEquals(List.of(unit), okBody(scratchApi.sendGet("/users/" + account + "/assignments")).findValuesAsText("orgUnitId"));
        assertEquals(List.of(account),
                okBody(scratchApi.sendGet("/users/" + nurse + "/managers")).findValuesAsText("userId"));

        assertEquals("person.in_use", errorOf(409, scratchApi.deleteWithVersion("/people/" + cleaner)));
    }

    @Test
    void aPersonWithNoUserCanHoldAQualificationAndBeAManager() throws Exception {
        TestRealm scratch = TestRealm.withEmployer("people-lines");
        Api scratchApi = scratch.api;
        scratch.refItem("QUALIFICATION", "license", "免許");
        String unit = createdBody(scratchApi.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"外科\"}}, \"validFrom\": \"2020-04-01\"}"))
                .get("id").asText();
        String visiting = createdBody(scratchApi.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"応援 医師\"}}}")).get("id").asText();
        String advisor = createdBody(scratchApi.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"顧問\"}}}")).get("id").asText();
        String resident = scratch.createUser("resident");

        JsonNode license = createdBody(scratchApi.postJson("/qualifications", "{\"personId\": \"" + visiting
                + "\", \"kind\": \"license\", \"validFrom\": \"2010-05-01\"}"));
        assertEquals(visiting, license.get("personId").asText());
        assertFalse(license.has("userId"));
        assertEquals("person.in_use", errorOf(409, scratchApi.deleteWithVersion("/people/" + visiting)));

        String assignment = createdBody(scratchApi.postJson("/staff",
                "{\"userId\": \"" + resident + "\", \"orgUnitId\": \""
                + unit + "\", \"validFrom\": \"2020-04-01\"}")).get("assignment").get("id").asText();
        JsonNode line = createdBody(scratchApi.postJson("/reporting-lines", "{\"assignmentId\": \"" + assignment
                + "\", \"managerPersonId\": \"" + advisor + "\", \"validFrom\": \"2020-04-01\"}"));
        assertEquals(advisor, line.get("managerPersonId").asText());
        assertFalse(line.has("managerUserId"));
        assertEquals("person.in_use", errorOf(409, scratchApi.deleteWithVersion("/people/" + advisor)));

        JsonNode managers = okBody(scratchApi.sendGet("/users/" + resident + "/managers"));
        assertEquals(List.of(advisor), managers.findValuesAsText("personId"));
        assertFalse(managers.get(0).has("userId"));
        assertFalse(managers.get(0).get("derived").asBoolean());

        assertEquals("reporting_line.manager_unknown", errorOf(400, scratchApi.postJson("/reporting-lines",
                "{\"assignmentId\": \"" + assignment + "\", \"managerPersonId\": \"" + uuidOf("nobody") + "\", "
                        + "\"validFrom\": \"2020-04-01\"}")));
        assertEquals("invalid.required", errorOf(400, scratchApi.postJson("/reporting-lines",
                "{\"assignmentId\": \"" + assignment + "\", \"validFrom\": \"2020-04-01\"}")));
        assertEquals("qualification.person_unknown", errorOf(400, scratchApi.postJson("/qualifications",
                "{\"personId\": \"" + uuidOf("nobody") + "\", \"kind\": \"license\", \"validFrom\": \"2010-05-01\"}")));
    }

    @Test
    void aPeriodOfServiceByUserIdUsesThePersonOfTheUserOrCreatesIt() throws Exception {
        TestRealm scratch = TestRealm.withEmployer("people-by-user");
        Api scratchApi = scratch.api;
        String user = scratch.createUser("taro", "Taro", "Yamada");
        String start = "{\"userId\": \"" + user + "\", \"validFrom\": \"";

        JsonNode first = createdBody(scratchApi.postJson("/periods-of-service", start
                + "2020-04-01\", \"validTo\": \"2021-04-01\"}"));
        JsonNode second = createdBody(scratchApi.postJson("/periods-of-service", start + "2022-04-01\"}"));

        String personId = first.get("personId").asText();
        assertEquals(user, first.get("userId").asText());
        assertEquals(personId, second.get("personId").asText());
        JsonNode people = okBody(scratchApi.sendGet("/people"));
        assertEquals(List.of(personId), people.findValuesAsText("id"));
        assertEquals("Taro Yamada", people.get(0).get("name").asText());
        assertEquals(List.of("CREATE"),
                Api.jsonBody(scratchApi.sendGet("/change-log?resourceType=FUHITO_PERSON&resourceId="
                + personId)).findValuesAsText("operation"));

        assertEquals("period_of_service.person_unknown", errorOf(400, scratchApi.postJson("/periods-of-service",
                "{\"personId\": \"" + uuidOf("nobody") + "\", \"validFrom\": \"2020-04-01\"}")));
        assertEquals("invalid.required", errorOf(400, scratchApi.postJson("/periods-of-service",
                "{\"validFrom\": \"2020-04-01\"}")));
        assertEquals("period_of_service.person_unknown", errorOf(400, otherRealm.api.postJson("/periods-of-service",
                "{\"personId\": \"" + personId + "\", \"validFrom\": \"2020-04-01\"}")));

        // A new person of an import cannot take the user.
        HttpResponse<String> taken = scratchApi.postJson("/imports", "{\"effectiveDate\": \"2026-04-01\", "
                + "\"people\": [{\"externalId\": \"P-taro\", \"userId\": \"" + user + "\"}]}");
        assertEquals(400, taken.statusCode(), taken.body());
        JsonNode error = Api.jsonBody(taken).get("errors").get(0);
        assertEquals("import.user_taken", error.get("error").asText());
        assertEquals(personId, error.get("params").get("personId").asText());
    }

    @Test
    void aPersonWithNoUserIsReadMaskedAndErasedByPersonId() throws Exception {
        TestRealm scratch = TestRealm.withEmployer("people-reads");
        Api scratchApi = scratch.api;
        scratch.refItem("QUALIFICATION", "license", "免許");
        String unit = createdBody(scratchApi.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"外科\"}}, \"validFrom\": \"2020-04-01\"}"))
                .get("id").asText();
        String chief = createdBody(scratchApi.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"部長\", \"phoneticName\": \"ぶちょう\"}}}"))
                .get("id").asText();
        String member = createdBody(scratchApi.postJson("/people", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"応援 医師\"}}, \"externalId\": \"X-1\", "
                + "\"source\": \"hr\"}")).get("id").asText();
        String start = "\", \"orgUnitId\": \"" + unit + "\", \"validFrom\": \"2020-04-01\", \"validTo\": \"2024-04-01\"";
        createdBody(scratchApi.postJson("/staff", "{\"personId\": \"" + chief + start + ", \"head\": true}"));
        JsonNode staff = createdBody(scratchApi.postJson("/staff", "{\"personId\": \"" + member + start
                + ", \"staffNumber\": \"D-1\"}"));
        createdBody(scratchApi.postJson("/qualifications", "{\"personId\": \"" + member
                + "\", \"kind\": \"license\", \"number\": \"第1号\", \"validFrom\": \"2010-05-01\"}"));
        String people = "/people/" + member;

        assertEquals(List.of(unit),
                okBody(scratchApi.sendGet(people + "/assignments?asOf=2021-04-01&includePath=true")).findValuesAsText("orgUnitId"));
        assertEquals(0, okBody(scratchApi.sendGet(people + "/assignments")).size());
        assertEquals(List.of(chief), okBody(scratchApi.sendGet(people + "/managers?asOf=2021-04-01")).findValuesAsText("personId"));
        assertEquals(List.of(member),
                okBody(scratchApi.sendGet("/people/" + chief + "/reports?asOf=2021-04-01"))
                        .findValuesAsText("personId"));
        assertEquals(1, scratchApi.readCount("/people/" + chief + "/reports/count?asOf=2021-04-01"));
        assertEquals(0, scratchApi.readCount("/people/" + chief + "/reports/count?asOf=2024-04-01"));
        assertEquals(List.of("license"),
                okBody(scratchApi.sendGet(people + "/qualifications")).findValuesAsText("kind"));
        assertEquals(1, okBody(scratchApi.sendGet(people + "/qualifications?all=true")).size());
        JsonNode history = okBody(scratchApi.sendGet(people + "/history"));
        assertEquals(member, history.get("personId").asText());
        assertFalse(history.has("userId"));
        assertFalse(history.has("maskedAt"));
        assertEquals(List.of(staff.get("periodOfService").get("id").asText()), history.get("periodsOfService")
                .findValuesAsText("id"));
        assertEquals(1, history.get("assignments").size());

        JsonNode mask = okBody(scratchApi.postWithVersion(people + "/mask", ""));
        assertEquals(member, mask.get("personId").asText());
        assertFalse(mask.has("userId"));
        JsonNode masked = okBody(scratchApi.sendGet(people));
        assertFalse(masked.has("name"));
        assertEquals(List.of(), Api.externalIds(masked));
        JsonNode maskedHistory = okBody(scratchApi.sendGet(people + "/history"));
        assertEquals(mask.get("maskedAt").asText(), maskedHistory.get("maskedAt").asText());
        assertFalse(maskedHistory.get("periodsOfService").get(0).has("staffNumber"));
        assertFalse(okBody(scratchApi.sendGet(people + "/qualifications?all=true")).get(0).has("number"));
        assertEquals(mask.get("maskedAt").asText(), okBody(scratchApi.postWithVersion(people + "/mask", "")).get("maskedAt").asText());

        assertEquals(204, scratchApi.deleteWithVersion(people + "/data").statusCode());
        assertEquals(0, KeycloakEnvironment.versionRows(staff.get("assignment").get("id").asText()));
        assertEquals("person.not_found", errorOf(404, scratchApi.sendGet(people)));
        assertEquals("person.not_found", errorOf(404, scratchApi.deleteWithVersion(people + "/data")));
        assertEquals(404, scratchApi.sendGet("/periods-of-service/" + staff.get("periodOfService").get("id").asText())
                .statusCode());
        // The entries of the masks and of the erase stay.
        assertEquals(List.of("UPDATE", "UPDATE", "DELETE"), Api.jsonBody(scratchApi.sendGet(
                "/change-log?resourceType=FUHITO_PERSON_DATA&resourceId=" + member)).findValuesAsText("operation"));
        assertEquals(List.of("CREATE"),
                Api.jsonBody(scratchApi.sendGet("/change-log?resourceType=FUHITO_PERSON&resourceId="
                + member)).findValuesAsText("operation"));
        // The other person is untouched.
        assertEquals("部長", okBody(scratchApi.sendGet("/people/" + chief)).get("name").asText());
        assertEquals(1, okBody(scratchApi.sendGet("/people/" + chief + "/history")).get("periodsOfService").size());

        for (String path : List.of("/assignments", "/history", "/managers", "/reports", "/qualifications",
                "/reports/count", "/unit-roles/count")) {
            assertEquals("person.not_found", errorOf(404, otherRealm.api.sendGet("/people/" + chief + path)));
        }
        assertEquals("person.not_found", errorOf(404, scratchApi.postWithVersion("/people/nobody/mask", "")));
        assertEquals("person.still_employed", errorOf(409, scratchApi.postWithVersion("/people/" + createdBody(scratchApi.postJson("/staff",
                "{\"personId\": \"" + chief + "\", \"orgUnitId\": \"" + unit + "\", \"validFrom\": \"2025-04-01\"}"))
                .get("periodOfService").get("personId").asText() + "/mask", "")));
        assertEquals("invalid.date", errorOf(400, scratchApi.sendGet("/people/" + chief + "/managers?asOf=x")));
    }
}
