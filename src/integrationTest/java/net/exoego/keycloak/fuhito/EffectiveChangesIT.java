package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A ward that opens in April 2030, gets a new name in October, and loses its nurse in April 2031. The license of the
 * nurse gets a new name in August 2030.
 * Everything is stored long before those dates.
 */
class EffectiveChangesIT {

    private static TestRealm realm;
    private static Api api;
    private static String hospital;
    private static String ward;
    private static String periodOfService;
    private static String assignment;
    private static String qualification;
    private static String license;

    @BeforeAll
    static void storeTheFuture() throws Exception {
        realm = TestRealm.withEmployer("effective");
        api = realm.api;
        license = realm.refItem("QUALIFICATION", "license", "免許");
        assertEquals(200, api.putWithVersion("/ref-items/" + license, "{\"primaryLanguage\": \"ja\", \"names\": "
                + "{\"ja\": {\"name\": \"看護師免許\"}, \"en\": {\"name\": \"Nursing license\"}}, "
                + "\"validFrom\": \"2030-08-01\"}").statusCode());
        String nurse = realm.createUser("nurse");
        hospital = createdId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病院\"}}, \"validFrom\": \"2030-04-01\"}"));
        ward = createdId(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}, \"parentId\": \"" + hospital
                + "\", \"validFrom\": \"2030-04-01\"}"));
        assertEquals(200, api.putWithVersion("/org-units/" + ward, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"東病棟\"}}, \"validFrom\": \"2030-10-01\"}").statusCode());
        JsonNode added = Api.jsonBody(api.postJson("/staff", "{\"userId\": \"" + nurse + "\", \"orgUnitId\": \"" + ward
                + "\", \"validFrom\": \"2030-04-01\"}"));
        periodOfService = added.get("periodOfService").get("id").asText();
        assignment = added.get("assignment").get("id").asText();
        assertEquals(200, api.putWithVersion("/assignments/" + assignment + "/end", "{\"validTo\": \"2031-04-01\"}").statusCode());
        qualification = createdId(api.postJson("/qualifications", "{\"userId\": \"" + nurse
                + "\", \"kind\": \"license\", \"validFrom\": \"2030-05-01\", \"validTo\": \"2035-05-01\"}"));
    }

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static List<String> entriesOf(HttpResponse<String> response) throws Exception {
        assertEquals(200, response.statusCode(), response.body());
        List<String> entries = new ArrayList<>();
        Api.jsonBody(response).forEach(entry -> entries.add(entry.get("effectiveDate").asText() + " "
                + entry.get("resourceType").asText() + " " + entry.get("resourceId").asText()));
        return entries;
    }

    @Test
    void listsWhatStartsOnOneDate() throws Exception {
        List<String> units = new ArrayList<>(List.of(hospital, ward));
        units.sort(null);

        HttpResponse<String> response = api.sendGet("/effective-changes?from=2030-04-01");

        assertEquals(List.of("2030-04-01 FUHITO_ASSIGNMENT " + assignment, "2030-04-01 FUHITO_ORG_UNIT " + units.get(0),
                "2030-04-01 FUHITO_ORG_UNIT " + units.get(1), "2030-04-01 FUHITO_PERIOD_OF_SERVICE " + periodOfService),
                entriesOf(response));
        assertEquals("fuhito/assignments/" + assignment, Api.jsonBody(response).get(0).get("resourcePath").asText());
    }

    @Test
    void aChangeAnEndAndAnExpiryEachComeOnceOnTheirDate() throws Exception {
        assertEquals(List.of("2030-10-01 FUHITO_ORG_UNIT " + ward),
                entriesOf(api.sendGet("/effective-changes?from=2030-10-01&to=2030-10-02")));
        assertEquals(List.of("2030-05-01 FUHITO_QUALIFICATION " + qualification, "2030-08-01 FUHITO_REF_ITEM " + license,
                "2030-10-01 FUHITO_ORG_UNIT " + ward, "2031-04-01 FUHITO_ASSIGNMENT " + assignment,
                "2035-05-01 FUHITO_QUALIFICATION " + qualification),
                entriesOf(api.sendGet("/effective-changes?from=2030-04-02&to=2040-01-01")));
        assertEquals(List.of(), entriesOf(api.sendGet("/effective-changes?from=2030-04-02&to=2030-05-01")));
        // The end of one version and the start of the next count once, as in the list.
        assertEquals(1, api.readCount("/effective-changes/count?from=2030-10-01&to=2030-10-02"));
        assertEquals(5, api.readCount("/effective-changes/count?from=2030-04-02&to=2040-01-01"));
    }

    @Test
    void theNewNamesOfAReferenceItemComeOnceOnTheirDate() throws Exception {
        HttpResponse<String> response = api.sendGet("/effective-changes?from=2030-08-01");

        // The names of two languages start on the date, and the names of before end on it.
        assertEquals(List.of("2030-08-01 FUHITO_REF_ITEM " + license), entriesOf(response));
        assertEquals("fuhito/ref-items/" + license, Api.jsonBody(response).get(0).get("resourcePath").asText());
        assertEquals(1, api.readCount("/effective-changes/count?from=2030-08-01"));
        assertEquals("看護師免許", Api.jsonBody(api.sendGet("/ref-items/" + license + "?asOf=2030-08-01")).get("name")
                .asText());
        assertEquals("免許", Api.jsonBody(api.sendGet("/ref-items/" + license + "?asOf=2030-07-31")).get("name")
                .asText());
    }

    @Test
    void thePersonComesOnceOnEachDateThatItsNamesStartOrChange() throws Exception {
        String names = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"%s\"}, "
                + "\"en\": {\"name\": \"%s\"}}, \"validFrom\": \"%s\"}";
        String person = createdId(api.postJson("/people", names.formatted("山田 花子", "Hanako Yamada", "2041-01-01")));
        assertEquals(200, api.putWithVersion("/people/" + person,
                names.formatted("佐藤 花子", "Hanako Sato", "2041-04-01")).statusCode());

        HttpResponse<String> response = api.sendGet("/effective-changes?from=2041-01-01&to=2042-01-01");

        // The names of two languages start on each date, and the names of before end on the second.
        assertEquals(List.of("2041-01-01 FUHITO_PERSON " + person, "2041-04-01 FUHITO_PERSON " + person),
                entriesOf(response));
        assertEquals("fuhito/people/" + person, Api.jsonBody(response).get(0).get("resourcePath").asText());
        assertEquals(2, api.readCount("/effective-changes/count?from=2041-01-01&to=2042-01-01"));
        assertEquals("佐藤 花子", Api.jsonBody(api.sendGet("/people/" + person + "?asOf=2041-04-01")).get("name")
                .asText());
        assertEquals("山田 花子", Api.jsonBody(api.sendGet("/people/" + person + "?asOf=2041-03-31")).get("name")
                .asText());
    }

    @Test
    void pagesTheEntries() throws Exception {
        List<String> all = entriesOf(api.sendGet("/effective-changes?from=2030-01-01&to=2040-01-01"));

        assertEquals(9, all.size());
        assertEquals(9, api.readCount("/effective-changes/count?from=2030-01-01&to=2040-01-01"));
        assertEquals(4, api.readCount("/effective-changes/count?from=2030-04-01"));
        assertEquals(all.subList(3, 5), entriesOf(api.sendGet("/effective-changes?from=2030-01-01&to=2040-01-01&first=3&max=2")));
    }

    @Test
    void theDefaultRangeIsTodayAndBadRangesAreRejected() throws Exception {
        assertEquals(List.of(), entriesOf(api.sendGet("/effective-changes")));
        assertEquals(List.of(), entriesOf(TestRealm.withEmployer("effective").api.sendGet("/effective-changes?from=2030-04-01")));
        assertEquals(400, api.sendGet("/effective-changes?from=nope").statusCode());
        assertEquals(400, api.sendGet("/effective-changes?from=2030-04-02&to=2030-04-02").statusCode());
        assertEquals(400, api.sendGet("/effective-changes/count?from=2030-04-02&to=2030-04-02").statusCode());
        assertEquals(0, api.readCount("/effective-changes/count"));
    }
}
