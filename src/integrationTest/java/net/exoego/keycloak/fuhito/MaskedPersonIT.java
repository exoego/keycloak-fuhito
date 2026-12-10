package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.UserMaskIT.created;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// A masked person takes no value that a mask clears, until the mask is taken away.
class MaskedPersonIT {

    private static final String FROM = "\", \"validFrom\": \"2020-04-01\"";

    private static TestRealm realm;
    private static Api api;
    private static String unit;
    private static String left;
    private static String person;
    private static String otherPerson;
    // The records of the masked person and of another person, each as a kind and an ID, in the same order.
    private static final List<String[]> RECORDS = new ArrayList<>();
    private static final List<String[]> OTHER_RECORDS = new ArrayList<>();

    @BeforeAll
    static void maskOneOfTwoPeople() throws Exception {
        realm = UserMaskIT.realm();
        realm.refItem("UNIT_ROLE", "approver", "承認者");
        realm.refItem("UNIT_ROLE", "reviewer", "確認者");
        realm.refItem("UNIT_ROLE", "auditor", "監査者");
        realm.attribute("PERSON", "趣味", "STRING");
        api = realm.api;
        unit = created(api.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"1病棟\"}}"
                + ", \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        left = realm.user("left");
        String other = realm.user("other");
        String boss = realm.user("boss");
        List<String> ids = UserMaskIT.hire(realm, left, unit, "N-001");
        List<String> otherIds = UserMaskIT.hire(realm, other, unit, "N-002");
        records(RECORDS, ids, role(ids.get(0), "approver", ""), line(ids.get(1), boss));
        records(OTHER_RECORDS, otherIds, role(otherIds.get(0), "approver", ""), line(otherIds.get(1), left));
        // The line of the other person names the masked person as the manager, so it is a record of both.
        RECORDS.add(OTHER_RECORDS.removeLast());
        // A second record of each kind. A list of writes reads the records of a kind once from the second one on.
        String secondQualification = created(api.post("/qualifications", "{\"userId\": \"" + left
                + "\", \"kind\": \"license\", \"validFrom\": \"2012-05-01\"}")).get("id").asText();
        String secondAssignment = created(api.post("/assignments", "{\"periodOfServiceId\": \"" + ids.get(0)
                + "\", \"orgUnitId\": \"" + unit + "\", \"validFrom\": \"2021-04-01\"}")).get("id").asText();
        String secondPeriodOfService = created(api.post("/periods-of-service", "{\"userId\": \"" + left
                + "\", \"validFrom\": \"2018-04-01\", \"validTo\": \"2019-04-01\"}")).get("id").asText();
        records(RECORDS, List.of(secondPeriodOfService, secondAssignment, secondQualification),
                role(ids.get(0), "reviewer", ""), null);

        person = Api.json(api.post("/users/" + left + "/mask", "")).get("personId").asText();
        otherPerson = Api.json(api.get("/people?userId=" + other)).get(0).get("id").asText();
    }

    private static void records(List<String[]> records, List<String> ids, String role, String line) {
        records.add(new String[] {"PERIOD_OF_SERVICE", ids.get(0)});
        records.add(new String[] {"ASSIGNMENT", ids.get(1)});
        records.add(new String[] {"QUALIFICATION", ids.get(2)});
        records.add(new String[] {"UNIT_ROLE", role});
        if (line != null) {
            records.add(new String[] {"REPORTING_LINE", line});
        }
    }

    private static String role(String periodOfService, String role, String more) throws Exception {
        return created(roleOf(periodOfService, role, more)).get("id").asText();
    }

    private static HttpResponse<String> roleOf(String periodOfService, String role, String more) throws Exception {
        return api.post("/unit-roles", "{\"periodOfServiceId\": \"" + periodOfService + "\", \"orgUnitId\": \"" + unit
                + "\", \"role\": \"" + role + FROM + more + "}");
    }

    private static String line(String assignment, String manager) throws Exception {
        return created(api.post("/reporting-lines", "{\"assignmentId\": \"" + assignment
                + "\", \"managerUserId\": \"" + manager + FROM + "}")).get("id").asText();
    }

    private static String id(String[] record, String source, String externalId) {
        return "{\"resourceType\": \"" + record[0] + "\", \"resourceId\": \"" + record[1] + "\", \"source\": \""
                + source + "\", \"externalId\": \"" + externalId + "\"}";
    }

    private static void refused(String field, HttpResponse<String> response) throws Exception {
        assertEquals(409, response.statusCode(), response.body());
        JsonNode error = Api.json(response);
        assertEquals("person.masked", error.get("error").asText(), response.body());
        assertEquals(person, error.get("params").get("id").asText(), response.body());
        assertEquals(field, error.get("params").get("field").asText(), response.body());
        assertTrue(error.get("message").asText().contains("DELETE /people/" + person + "/mask"), response.body());
    }

    private static ObjectNode read(String path) throws Exception {
        return (ObjectNode) Api.json(api.get(path));
    }

    private static ObjectNode named(String id, String name) throws Exception {
        ObjectNode body = read("/people/" + id);
        body.put("primaryLanguage", "ja").putObject("names").putObject("ja").put("name", name);
        return body;
    }

    // A row of an import that names the person by its ID. Such a row takes no version.
    private static ObjectNode row(String id, String name) throws Exception {
        ObjectNode row = named(id, name);
        row.retain("id", "userId", "primaryLanguage", "names");
        return row;
    }

    @Test
    void aMaskedPersonAndItsRecordsTakeNoValueThatAMaskClears() throws Exception {
        String periodOfService = RECORDS.get(0)[1];
        String assignment = RECORDS.get(1)[1];
        String qualification = RECORDS.get(2)[1];

        refused("names", api.put("/people/" + person, named(person, "山田 太郎").toString()));
        ObjectNode hobby = read("/people/" + person);
        hobby.putObject("attributes").put("趣味", "釣り");
        refused("attributes", api.put("/people/" + person, hobby.toString()));
        refused("staffNumber", api.post("/periods-of-service", "{\"userId\": \"" + left
                + "\", \"validFrom\": \"2030-04-01\", \"staffNumber\": \"N-009\"}"));
        String terms = "{\"validFrom\": \"2022-04-01\", \"employmentType\": \"full-time\", \"status\": \"ON_LEAVE\"";
        refused("leaveReason", api.putWithVersion("/periods-of-service/" + periodOfService + "/terms",
                terms + ", \"leaveReason\": \"sick-leave\"}"));
        refused("attributes", api.putWithVersion("/periods-of-service/" + periodOfService + "/terms",
                terms + ", \"attributes\": {\"理由\": \"育休\"}}"));
        String end = "{\"validTo\": \"2024-04-01\"";
        refused("endReason", api.putWithVersion("/periods-of-service/" + periodOfService + "/end",
                end + ", \"endReason\": \"dismissal\"}"));
        String details = "{\"validFrom\": \"2020-04-01\", \"jobTitle\": \"chief\", \"occupation\": \"nurse\", "
                + "\"primary\": true";
        refused("attributes", api.putWithVersion("/assignments/" + assignment + "/details",
                details + ", \"attributes\": {\"内線\": \"ext-1\"}}"));
        refused("attributes", api.post("/assignments", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \""
                + unit + "\", \"validFrom\": \"2023-04-01\", \"attributes\": {\"内線\": \"ext-2\"}}"));
        ObjectNode numbered = read("/qualifications/" + qualification);
        numbered.put("number", "第9号");
        refused("number", api.put("/qualifications/" + qualification, numbered.toString()));
        ObjectNode issued = read("/qualifications/" + qualification);
        issued.putObject("attributes").put("発行", "東京都");
        refused("attributes", api.put("/qualifications/" + qualification, issued.toString()));

        // A write that gives none of them passes, also the start of a new period of service.
        assertEquals(200, api.putWithVersion("/periods-of-service/" + periodOfService + "/terms", terms + "}")
                .statusCode());
        assertEquals(200, api.putWithVersion("/periods-of-service/" + periodOfService + "/end", end + "}").statusCode(
                ));
        assertEquals(200, api.putWithVersion("/assignments/" + assignment + "/details", details + "}").statusCode());
        assertEquals(200, api.put("/qualifications/" + qualification,
                read("/qualifications/" + qualification).toString()).statusCode());
        JsonNode history = Api.json(api.get("/people/" + person + "/history"));
        assertTrue(history.has("maskedAt"));
        assertFalse(history.toString().contains("staffNumber"), history.toString());
        assertFalse(history.toString().contains("endReason"), history.toString());
    }

    @Test
    void aRecordOfAMaskedPersonTakesNoIdOfAnotherSystem() throws Exception {
        refused("externalId", api.putWithVersion("/external-ids", id(new String[] {"PERSON", person}, "hr", "P-1")));
        for (String[] record : RECORDS) {
            refused("externalId", api.putWithVersion("/external-ids", id(record, "hr", "X-" + record[1])));
        }
        refused("externalId", roleOf(RECORDS.get(0)[1], "auditor", ", \"source\": \"hr\", \"externalId\": \"R-9\""));

        // A record of another person takes one, and so does a resource that is no record of a person.
        for (String[] record : OTHER_RECORDS) {
            assertEquals(200, api.putWithVersion("/external-ids", id(record, "payroll", "Y-" + record[1])).statusCode());
        }
        assertEquals(200, api.putWithVersion("/external-ids",
                id(new String[] {"ORG_UNIT", unit}, "hr", "U-1")).statusCode());
    }

    @Test
    void anImportGetsAnErrorForEachRowThatGivesAMaskedPersonAValue() throws Exception {
        List<String> ids = new ArrayList<>(List.of(id(new String[] {"PERSON", person}, "hr", "P-1")));
        RECORDS.forEach(record -> ids.add(id(record, "hr", "X-" + record[1])));
        // The rows of another person come last and get no error.
        List<String> rows = new ArrayList<>(ids);
        OTHER_RECORDS.forEach(record -> rows.add(id(record, "hr", "W-" + record[1])));
        String people = "\"people\": [" + row(person, "山田 太郎") + ", " + row(otherPerson, "佐藤 花子") + "]";

        HttpResponse<String> response = api.post("/imports", "{\"effectiveDate\": \"2030-04-01\", " + people
                + ", \"externalIds\": [" + String.join(", ", rows) + "]}");

        assertEquals(400, response.statusCode(), response.body());
        assertTrue(Api.json(response).has("errors"), response.body());
        JsonNode errors = Api.json(response).get("errors");
        assertEquals(1 + ids.size(), errors.size(), response.body());
        errors.forEach(error -> {
            assertEquals("person.masked", error.get("error").asText(), response.body());
            assertEquals(person, error.get("params").get("id").asText(), response.body());
        });
        assertEquals("people names", errors.get(0).get("list").asText() + " "
                + errors.get(0).get("params").get("field").asText());
        assertEquals(List.of("externalId"), errors.findValuesAsText("field").stream().skip(1).distinct().toList());

        // The rows of another person pass, in a realm with a masked person.
        List<String> others = new ArrayList<>(List.of(id(new String[] {"PERSON", otherPerson}, "sheet", "P-2")));
        OTHER_RECORDS.forEach(record -> others.add(id(record, "sheet", "Z-" + record[1])));
        HttpResponse<String> passed = api.post("/imports", "{\"effectiveDate\": \"2030-04-01\", \"people\": ["
                + row(otherPerson, "佐藤 花子") + "], \"externalIds\": [" + String.join(", ", others) + "]}");
        assertEquals(200, passed.statusCode(), passed.body());
        assertEquals(others.size(), Api.json(passed).get("counts").get("externalIds").get("created").asInt());
    }

    @Test
    void anImportGivesAPeriodOfServiceOfAMaskedPersonNoEndReason() throws Exception {
        String row = "{\"effectiveDate\": \"2030-04-01\", \"source\": \"hr\", \"periodsOfService\": [{\"id\": \"%s\", "
                + "\"endReason\": \"dismissal\"}]}";

        HttpResponse<String> response = api.post("/imports", row.formatted(RECORDS.get(0)[1]));

        assertEquals(400, response.statusCode(), response.body());
        JsonNode errors = Api.json(response).get("errors");
        assertEquals(1, errors.size(), response.body());
        assertEquals("person.masked", errors.get(0).get("error").asText(), response.body());
        assertEquals(person, errors.get(0).get("params").get("id").asText(), response.body());
        assertEquals("endReason", errors.get(0).get("params").get("field").asText(), response.body());
        assertEquals(200, api.post("/imports", row.formatted(OTHER_RECORDS.get(0)[1])).statusCode());
    }

    @Test
    void aMaskedPersonComesBackWithNoStaffNumberAndStaysMasked() throws Exception {
        String back = realm.user("back");
        String id = Api.json(api.post("/users/" + back + "/mask", "")).get("personId").asText();
        String hire = "{\"userId\": \"" + back + "\", \"orgUnitId\": \"" + unit + "\", \"validFrom\": \"2030-04-01\"";

        HttpResponse<String> numbered = api.post("/staff", hire + ", \"staffNumber\": \"N-8\"}");

        assertEquals(409, numbered.statusCode(), numbered.body());
        assertEquals("person.masked", Api.json(numbered).get("error").asText(), numbered.body());
        assertEquals(id, Api.json(numbered).get("params").get("id").asText());
        assertEquals("staffNumber", Api.json(numbered).get("params").get("field").asText());
        assertEquals(0, Api.json(api.get("/users/" + back + "/history")).get("periodsOfService").size());
        created(api.post("/staff", hire + "}"));
        JsonNode history = Api.json(api.get("/users/" + back + "/history"));
        assertTrue(history.has("maskedAt"));
        assertEquals(1, history.get("periodsOfService").size());
    }
}
