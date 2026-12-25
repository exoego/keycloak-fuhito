package net.exoego.keycloak.fuhito;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Today is after 2021 for every test.
class PersonNamePeriodsIT {

    private static final String YAMADA = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"山田 花子\", "
            + "\"phoneticName\": \"やまだ はなこ\"}, \"en\": {\"name\": \"Hanako Yamada\"}}";
    private static final String SATO = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"佐藤 花子\", "
            + "\"phoneticName\": \"さとう はなこ\"}}";

    private static TestRealm realm;
    private static Api api;

    @BeforeAll
    static void createRealm() {
        realm = TestRealm.newRealm("person-names");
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

    private static String japaneseName(String name, String validFrom) {
        return "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name + "\"}}"
                + (validFrom == null ? "" : ", \"validFrom\": \"" + validFrom + "\"") + "}";
    }

    private static String periodsOf(String personId) throws Exception {
        return KeycloakEnvironment.runSql("select string_agg(coalesce(valid_from::text, '-') || '..' "
                + "|| coalesce(valid_to::text, '-') || ' ' || name, ', ' order by valid_from nulls first) "
                + "from fuhito_person_name where is_primary and person_id = '" + personId + "'");
    }

    private static List<String> namesOnPage(JsonNode people) {
        List<String> names = new ArrayList<>();
        people.forEach(person -> names.add(person.get("name").asText()));
        return names;
    }

    private static List<String> foundBy(Api of, String text, String asOf) throws Exception {
        String query = "q=" + URLEncoder.encode(text, StandardCharsets.UTF_8) + (asOf == null ? "" : "&asOf=" + asOf);
        List<String> found = okBody(of.sendGet("/people?" + query)).findValuesAsText("id");
        assertEquals(found.size(), of.readCount("/people/count?" + query));
        return found;
    }

    @Test
    void aRenameFromADateKeepsTheOldNameForEarlierDates() throws Exception {
        TestRealm scratch = TestRealm.newRealm("person-names-rename");
        Api scratchApi = scratch.api;
        JsonNode created = createdBody(scratchApi.postJson("/people", YAMADA + "}"));
        String id = created.get("id").asText();
        assertFalse(created.has("validFrom"));
        assertFalse(created.has("validTo"));

        JsonNode renamed = okBody(scratchApi.putWithVersion("/people/" + id,
                SATO + ", \"validFrom\": \"2021-04-01\"}"));

        assertEquals("佐藤 花子", renamed.get("name").asText());
        assertEquals("2021-04-01", renamed.get("validFrom").asText());
        assertFalse(renamed.has("validTo"));
        assertEquals(2, renamed.get("version").asLong());
        JsonNode before = okBody(scratchApi.sendGet("/people/" + id + "?asOf=2021-03-31"));
        assertEquals("山田 花子", before.get("name").asText());
        assertEquals("やまだ はなこ", before.get("phoneticName").asText());
        assertEquals("Hanako Yamada", before.get("names").get("en").get("name").asText());
        assertEquals("Hanako Yamada",
                okBody(scratchApi.withAcceptLanguage("en").sendGet("/people/" + id + "?asOf=2021-03-31"))
                        .get("name").asText());
        assertFalse(before.has("validFrom"));
        assertEquals("2021-04-01", before.get("validTo").asText());
        assertEquals(renamed, okBody(scratchApi.sendGet("/people/" + id + "?asOf=2021-04-01")));
        assertEquals(renamed, okBody(scratchApi.sendGet("/people/" + id)));
        assertEquals(List.of("山田 花子"), namesOnPage(okBody(scratchApi.sendGet("/people?asOf=2021-03-31"))));
        assertEquals(List.of("佐藤 花子"), namesOnPage(okBody(scratchApi.sendGet("/people"))));

        // A search reads the names of its date, and of no other period.
        assertEquals(List.of(), foundBy(scratchApi, "山田", null));
        assertEquals(List.of(id), foundBy(scratchApi, "佐藤", null));
        assertEquals(List.of(id), foundBy(scratchApi, "やまだ", "2021-03-31"));
        assertEquals(List.of(), foundBy(scratchApi, "佐藤", "2021-03-31"));

        // A rename on the first date of the new names corrects them, and a write without a date renames today.
        okBody(scratchApi.putWithVersion("/people/" + id,
                japaneseName("佐藤 華子", "2021-04-01")));
        assertEquals("-..2021-04-01 山田 花子, 2021-04-01..- 佐藤 華子", periodsOf(id));
        JsonNode today = okBody(scratchApi.putWithVersion("/people/" + id,
                japaneseName("佐藤 はな子", null)));
        assertEquals("2021-04-01", today.get("validFrom").asText());
        assertEquals("-..2021-04-01 山田 花子, 2021-04-01..- 佐藤 はな子", periodsOf(id));
        // New names inside a past period hold until the next stored names.
        okBody(scratchApi.putWithVersion("/people/" + id,
                japaneseName("山田 華子", "2018-10-01")));
        assertEquals("-..2018-10-01 山田 花子, 2018-10-01..2021-04-01 山田 華子, 2021-04-01..- 佐藤 はな子", periodsOf(id));
        // The same names make no new period.
        okBody(scratchApi.putWithVersion("/people/" + id,
                japaneseName("山田 華子", "2020-01-01")));
        assertEquals("-..2018-10-01 山田 花子, 2018-10-01..2021-04-01 山田 華子, 2021-04-01..- 佐藤 はな子", periodsOf(id));
        assertEquals(6, okBody(scratchApi.sendGet("/people/" + id)).get("version").asLong());

        assertEquals(List.of("CREATE", "UPDATE", "UPDATE", "UPDATE", "UPDATE", "UPDATE"),
                Api.jsonBody(scratchApi.sendGet("/change-log?resourceType=FUHITO_PERSON&resourceId=" + id))
                        .findValuesAsText("operation"));
        assertEquals("invalid.date", errorOf(400, scratchApi.sendGet("/people/" + id + "?asOf=soon")));
        assertEquals("invalid.date", errorOf(400, scratchApi.sendGet("/people?asOf=soon")));
        assertEquals("invalid.date", errorOf(400, scratchApi.sendGet("/people/count?asOf=soon")));
    }

    @Test
    void namesFromADateStartThereAndAnEarlierDateGetsThem() throws Exception {
        Api scratchApi = TestRealm.newRealm("person-names-start").api;
        JsonNode created = createdBody(scratchApi.postJson("/people", YAMADA + ", \"validFrom\": \"2015-04-01\"}"));
        String id = created.get("id").asText();

        assertEquals("2015-04-01", created.get("validFrom").asText());
        assertFalse(created.has("validTo"));
        // A person has no dates of its own, so an earlier date gets the first names.
        assertEquals(created, okBody(scratchApi.sendGet("/people/" + id + "?asOf=2010-01-01")));
        assertEquals(List.of(id), foundBy(scratchApi, "山田 花子", "2010-01-01"));
        assertEquals(List.of(id), foundBy(scratchApi, "山田 花子", null));

        // Names before the first names hold until them.
        JsonNode earlier = okBody(scratchApi.putWithVersion("/people/" + id,
                japaneseName("旧姓 花子", "2010-04-01")));
        assertEquals("旧姓 花子", earlier.get("name").asText());
        assertEquals("2010-04-01", earlier.get("validFrom").asText());
        assertEquals("2015-04-01", earlier.get("validTo").asText());
        assertEquals("2010-04-01..2015-04-01 旧姓 花子, 2015-04-01..- 山田 花子", periodsOf(id));
        assertEquals("旧姓 花子", okBody(scratchApi.sendGet("/people/" + id + "?asOf=2009-01-01")).get("name").asText());
        assertEquals(List.of(), foundBy(scratchApi, "山田 花子", "2010-01-01"));
        assertEquals(List.of(id), foundBy(scratchApi, "旧姓", "2009-01-01"));
    }

    @Test
    void aWriteWithNoNamesRemovesEveryPeriodOfAPersonWithAUser() throws Exception {
        String user = realm.createUser("hanako", "Hanako", "Keycloak");
        String link = ", \"userId\": \"" + user + "\"";
        String id = createdBody(api.postJson("/people", YAMADA + link + "}")).get("id").asText();
        okBody(api.putWithVersion("/people/" + id, SATO + link + ", \"validFrom\": \"2021-04-01\"}"));

        // A first date is the first date of names, so a write with it needs names.
        assertEquals("person.valid_from_needs_names", errorOf(400, api.putWithVersion("/people/" + id,
                "{\"userId\": \"" + user + "\", \"validFrom\": \"2021-04-01\"}")));
        assertEquals("-..2021-04-01 山田 花子, 2021-04-01..- 佐藤 花子", periodsOf(id));

        JsonNode unnamed = okBody(api.putWithVersion("/people/" + id, "{\"userId\": \"" + user + "\"}"));

        assertEquals("Hanako Keycloak", unnamed.get("name").asText());
        assertEquals("KEYCLOAK", unnamed.get("nameSource").asText());
        assertEquals(0, unnamed.get("names").size());
        assertFalse(unnamed.has("validFrom"));
        assertEquals(3, unnamed.get("version").asLong());
        assertEquals("0", KeycloakEnvironment.runSql("select count(*) from fuhito_person_name where person_id = '"
                + id + "'"));
        // Keycloak keeps no old names, so every date gets the name of today.
        assertEquals(unnamed, okBody(api.sendGet("/people/" + id + "?asOf=2020-01-01")));

        // The first names of a person with none can start on a date.
        JsonNode named = okBody(api.putWithVersion("/people/" + id, SATO + link + ", \"validFrom\": \"2021-04-01\"}"));
        assertEquals("RECORD", named.get("nameSource").asText());
        assertEquals("2021-04-01..- 佐藤 花子", periodsOf(id));

        String other = realm.createUser("jiro", "Jiro", "Keycloak");
        assertEquals("person.valid_from_needs_names", errorOf(400, api.postJson("/people",
                "{\"userId\": \"" + other + "\", \"validFrom\": \"2021-04-01\"}")));
    }

    @Test
    void aPersonWithNoUserKeepsItsNamesWhenAWriteHasNone() throws Exception {
        String id = createdBody(api.postJson("/people", YAMADA + "}")).get("id").asText();
        okBody(api.putWithVersion("/people/" + id, SATO + ", \"validFrom\": \"2021-04-01\"}"));

        assertEquals("person.name_required", errorOf(400, api.putWithVersion("/people/" + id, "{}")));

        assertEquals("-..2021-04-01 山田 花子, 2021-04-01..- 佐藤 花子", periodsOf(id));
    }

    @Test
    void aWriteGivesTheEndOfTheNamesThatItChangesOrNone() throws Exception {
        String id = createdBody(api.postJson("/people", YAMADA + "}")).get("id").asText();
        okBody(api.putWithVersion("/people/" + id, SATO + ", \"validFrom\": \"2021-04-01\"}"));
        String from2019 = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"やまだ 花子\"}}, "
                + "\"validFrom\": \"2019-04-01\"";

        assertEquals("invalid.value_fixed", errorOf(400, api.putWithVersion("/people/" + id,
                from2019 + ", \"validTo\": \"2030-01-01\"}")));
        assertEquals("-..2021-04-01 山田 花子, 2021-04-01..- 佐藤 花子", periodsOf(id));

        okBody(api.putWithVersion("/people/" + id, from2019 + ", \"validTo\": \"2021-04-01\"}"));
        assertEquals("-..2019-04-01 山田 花子, 2019-04-01..2021-04-01 やまだ 花子, 2021-04-01..- 佐藤 花子",
                periodsOf(id));

        // A read of an old date with no first date is not a write of today.
        JsonNode old = okBody(api.sendGet("/people/" + id + "?asOf=2019-01-01"));
        assertEquals("invalid.value_fixed", errorOf(400, api.putJson("/people/" + id, old.toString())));
        // A read of today is the body of a write.
        JsonNode read = okBody(api.sendGet("/people/" + id));
        assertEquals("佐藤 花子", okBody(api.putJson("/people/" + id, read.toString())).get("name").asText());
        assertEquals("-..2019-04-01 山田 花子, 2019-04-01..2021-04-01 やまだ 花子, 2021-04-01..- 佐藤 花子",
                periodsOf(id));
    }

    @Test
    void anImportRowGivesNamesFromItsDateOrFromTheEffectiveDate() throws Exception {
        TestRealm scratch = TestRealm.newRealm("person-names-import");
        Api scratchApi = scratch.api;
        JsonNode loaded = okBody(scratchApi.postJson("/imports", """
                {"effectiveDate": "2026-04-01", "people": [
                  {"externalId": "P1", "primaryLanguage": "ja", "names": {"ja": {"name": "山田 花子"}}},
                  {"externalId": "P1", "names": {"ja": {"name": "佐藤 花子"}}, "validFrom": "2021-04-01"}]}
                """));
        assertEquals(0, loaded.get("errors").size(), loaded.toString());
        String id = okBody(scratchApi.sendGet("/external-ids/lookup?resourceType=PERSON&source=import&externalId=P1"))
                .get("resourceId").asText();
        assertEquals("-..2021-04-01 山田 花子, 2021-04-01..- 佐藤 花子", periodsOf(id));

        // A row with no date gives the names from the effective date, and the same row changes nothing again.
        String renamed = """
                {"effectiveDate": "2027-04-01", "people": [{"externalId": "P1", "names": {"ja": {"name": "佐藤 華子"}}}]}
                """;
        assertEquals(1, okBody(scratchApi.postJson("/imports", renamed)).at("/counts/people/changed").asInt());
        assertEquals(1, okBody(scratchApi.postJson("/imports", renamed)).at("/counts/people/unchanged").asInt());
        assertEquals("-..2021-04-01 山田 花子, 2021-04-01..2027-04-01 佐藤 花子, 2027-04-01..- 佐藤 華子", periodsOf(id));

        // A file can have the column of the date.
        HttpResponse<String> csv = scratchApi.postBytes("/imports/csv/people?effectiveDate=2027-04-01",
                "text/csv; charset=UTF-8",
                "externalId,name,validFrom\nP1,旧姓 花子,2010-04-01\n".getBytes(StandardCharsets.UTF_8));
        assertEquals(0, okBody(csv).get("errors").size(), csv.body());
        assertEquals("-..2010-04-01 山田 花子, 2010-04-01..2021-04-01 旧姓 花子, 2021-04-01..2027-04-01 佐藤 花子, "
                + "2027-04-01..- 佐藤 華子", periodsOf(id));
        assertEquals("旧姓 花子", okBody(scratchApi.sendGet("/people/" + id + "?asOf=2015-01-01")).get("name").asText());

        scratch.createUser("nameless");
        JsonNode unnamed = Api.jsonBody(scratchApi.postJson("/imports", """
                {"effectiveDate": "2027-04-01",
                 "people": [{"externalId": "P2", "username": "nameless", "validFrom": "2021-04-01"}]}
                """));
        assertEquals("person.valid_from_needs_names", unnamed.at("/errors/0/error").asText(), unnamed.toString());
    }

    @Test
    void theCsvFileOfPeopleHasTheNamesOfItsDateAndLoadsAgainOnThatDateWithNoChange() throws Exception {
        Api scratchApi = TestRealm.newRealm("person-names-csv").api;
        String id = createdBody(scratchApi.postJson("/people", YAMADA + "}")).get("id").asText();
        okBody(scratchApi.putWithVersion("/people/" + id, SATO + ", \"validFrom\": \"2021-04-01\"}"));

        String before = scratchApi.sendGet("/imports/csv/people?asOf=2021-03-31").body();
        String after = scratchApi.sendGet("/imports/csv/people?asOf=2021-04-01").body();

        assertTrue(before.contains("山田 花子") && before.contains("Hanako Yamada") && !before.contains("佐藤"), before);
        assertTrue(after.contains("佐藤 花子") && !after.contains("山田"), after);
        assertEquals(after, scratchApi.sendGet("/imports/csv/people").body());
        for (Map.Entry<String, String> file : Map.of("2021-03-31", before, "2021-04-01", after).entrySet()) {
            HttpResponse<String> loaded = scratchApi.postBytes("/imports/csv/people?effectiveDate=" + file.getKey(),
                    "text/csv; charset=UTF-8", file.getValue().getBytes(StandardCharsets.UTF_8));
            assertEquals(1, okBody(loaded).at("/counts/people/unchanged").asInt(), loaded.body());
        }
        assertEquals("-..2021-04-01 山田 花子, 2021-04-01..- 佐藤 花子", periodsOf(id));
    }

    @Test
    void theHistoryOfAPersonListsTheNamesOfEveryPeriod() throws Exception {
        String user = realm.createUser("historic", "Hanako", "Keycloak");
        String link = ", \"userId\": \"" + user + "\"";
        String id = createdBody(api.postJson("/people", YAMADA + link + "}")).get("id").asText();
        okBody(api.putWithVersion("/people/" + id, SATO + link + ", \"validFrom\": \"2021-04-01\"}"));

        JsonNode versions = okBody(api.sendGet("/people/" + id + "/history")).get("versions");

        assertEquals(2, versions.size(), versions.toString());
        JsonNode first = versions.get(0);
        assertFalse(first.has("validFrom"));
        assertEquals("2021-04-01", first.get("validTo").asText());
        assertEquals("山田 花子", first.get("name").asText());
        assertEquals("やまだ はなこ", first.get("phoneticName").asText());
        assertEquals("ja", first.get("primaryLanguage").asText());
        assertEquals("Hanako Yamada", first.get("names").get("en").get("name").asText());
        assertEquals("2021-04-01", versions.get(1).get("validFrom").asText());
        assertFalse(versions.get(1).has("validTo"));
        assertEquals("佐藤 花子", versions.get(1).get("name").asText());
        assertEquals("Hanako Yamada", okBody(api.withAcceptLanguage("en").sendGet("/people/" + id + "/history"))
                .get("versions").get(0).get("name").asText());
        assertEquals(versions, okBody(api.sendGet("/users/" + user + "/history")).get("versions"));

        // A person with no names of its own has no versions. Keycloak keeps no old names.
        okBody(api.putWithVersion("/people/" + id, "{\"userId\": \"" + user + "\"}"));
        assertEquals(0, okBody(api.sendGet("/people/" + id + "/history")).get("versions").size());
        // A user with no person has none either.
        String stranger = realm.createUser("stranger");
        assertEquals(0, okBody(api.sendGet("/users/" + stranger + "/history")).get("versions").size());
    }

    @Test
    void aMaskRemovesTheNamesOfEveryPeriod() throws Exception {
        String id = createdBody(api.postJson("/people", YAMADA + "}")).get("id").asText();
        okBody(api.putWithVersion("/people/" + id, SATO + ", \"validFrom\": \"2021-04-01\"}"));

        okBody(api.postWithVersion("/people/" + id + "/mask", ""));

        assertEquals("0", KeycloakEnvironment.runSql("select count(*) from fuhito_person_name where person_id = '"
                + id + "'"));
        assertFalse(okBody(api.sendGet("/people/" + id + "?asOf=2020-01-01")).has("name"));
        assertEquals(0, okBody(api.sendGet("/people/" + id + "/history")).get("versions").size());
        assertFalse(foundBy(api, "山田 花子", "2020-01-01").contains(id));
        assertEquals("person.masked", errorOf(409, api.putWithVersion("/people/" + id,
                YAMADA + ", \"validFrom\": \"2015-04-01\"}")));
    }
}
