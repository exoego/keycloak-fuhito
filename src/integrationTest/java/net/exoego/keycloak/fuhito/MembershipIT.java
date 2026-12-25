package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One hospital with a nursing department and a ward, and a second hospital.
 * A physician works in both hospitals. A nurse goes on leave in October 2026. A clerk leaves and comes back.
 */
class MembershipIT {

    private static TestRealm realm;
    private static TestRealm otherRealm;
    private static Api api;
    private static String xHospital;
    private static String nursing;
    private static String ward;
    private static String yHospital;
    private static String physician;
    private static String nurse;
    private static String clerk;
    private static String idle;

    @BeforeAll
    static void createTheOrganization() throws Exception {
        realm = TestRealm.withEmployer("membership");
        otherRealm = TestRealm.withEmployer("membership");
        api = realm.api;
        realm.refItem("OCCUPATION", "physician", "医師");
        realm.refItem("OCCUPATION", "nurse", "看護師");
        realm.refItem("JOB_TITLE", "director", "部長");
        realm.refItem("EMPLOYMENT_TYPE", "part-time", "非常勤");
        xHospital = createUnit("X病院", null);
        nursing = createUnit("看護部", xHospital);
        ward = createUnit("1病棟", nursing);
        yHospital = createUnit("Y病院", null);
        physician = realm.createUser("physician");
        nurse = realm.createUser("nurse");
        clerk = realm.createUser("clerk");
        idle = realm.createUser("idle");

        String physicianPeriodOfService = createStaff(physician, xHospital,
                ", \"staffNumber\": \"D-1\", \"occupation\": \"physician\", \"jobTitle\": \"director\","
                        + " \"head\": true");
        createAt("/assignments", "{\"periodOfServiceId\": \"" + physicianPeriodOfService + "\", \"orgUnitId\": \""
                + yHospital
                + "\", \"validFrom\": \"2026-04-01\", \"occupation\": \"physician\", \"allocationPercent\": 20}");
        String nursePeriodOfService = createStaff(nurse, ward,
                ", \"occupation\": \"nurse\", \"employmentType\": \"part-time\", \"workPercent\": 50");
        assertEquals(200, api.putWithVersion("/periods-of-service/" + nursePeriodOfService + "/terms",
                "{\"validFrom\": \"2026-10-01\", \"employmentType\": \"part-time\", \"status\": \"ON_LEAVE\"}").statusCode());
        String clerkPeriodOfService = createStaff(clerk, nursing, "");
        assertEquals(200, api.putWithVersion("/periods-of-service/" + clerkPeriodOfService + "/end",
                "{\"validTo\": \"2027-04-01\"}").statusCode());
        createAt("/staff", "{\"userId\": \"" + clerk + "\", \"orgUnitId\": \"" + ward + "\", \"validFrom\": \"2028-04-01\"}");
    }

    private static JsonNode createAt(String path, String body) throws Exception {
        HttpResponse<String> response = api.postJson(path, body);
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static String createUnit(String name, String parentId) throws Exception {
        String parent = parentId == null ? "" : ", \"parentId\": \"" + parentId + "\"";
        return createAt("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name + "\"}}" + parent + ", \"validFrom\": \"2026-04-01\"}").get("id").asText();
    }

    private static String createStaff(String userId, String orgUnitId, String more) throws Exception {
        return createAt("/staff", "{\"userId\": \"" + userId + "\", \"orgUnitId\": \"" + orgUnitId
                + "\", \"validFrom\": \"2026-04-01\"" + more + "}").get("periodOfService").get("id").asText();
    }

    private static List<String> userIdsOf(HttpResponse<String> response) throws Exception {
        assertEquals(200, response.statusCode(), response.body());
        return Api.jsonBody(response).findValuesAsText("userId");
    }

    @Test
    void listsTheMembersOfAUnitOnTwoDates() throws Exception {
        assertEquals(List.of(clerk), userIdsOf(api.sendGet("/org-units/" + nursing + "/members?asOf=2026-04-01")));
        assertEquals(List.of(), userIdsOf(api.sendGet("/org-units/" + nursing + "/members?asOf=2027-04-01")));
        assertEquals(List.of(nurse), userIdsOf(api.sendGet("/org-units/" + ward + "/members?asOf=2027-04-01")));
        assertEquals(List.of(nurse, clerk), userIdsOf(api.sendGet("/org-units/" + ward + "/members?asOf=2028-04-01")));
    }

    @Test
    void listsDescendantsInTreeOrderWithEveryField() throws Exception {
        HttpResponse<String> response = api.sendGet("/org-units/" + xHospital + "/members?includeDescendants=true&asOf=2026-04-01");

        assertEquals(List.of(physician, clerk, nurse), userIdsOf(response));
        JsonNode head = Api.jsonBody(response).get(0);
        assertEquals(xHospital, head.get("orgUnitId").asText());
        assertEquals("X病院", head.get("orgUnitName").asText());
        assertEquals("D-1", head.get("staffNumber").asText());
        assertEquals("physician", head.get("occupation").asText());
        assertEquals("director", head.get("jobTitle").asText());
        assertTrue(head.get("head").asBoolean());
        assertTrue(head.get("primary").asBoolean());
        assertEquals("ACTIVE", head.get("status").asText());
        assertEquals("2026-04-01", head.get("validFrom").asText());
        assertFalse(head.has("validTo"));
        assertFalse(head.has("orgUnitPath"));
        JsonNode partTime = Api.jsonBody(response).get(2);
        assertEquals("part-time", partTime.get("employmentType").asText());
        assertEquals("50", partTime.get("workPercent").asText());
        assertEquals("1病棟", partTime.get("orgUnitName").asText());
    }

    @Test
    void filtersAndPagesTheMembers() throws Exception {
        String all = "/org-units/" + xHospital + "/members?includeDescendants=true";

        assertEquals(List.of(nurse), userIdsOf(api.sendGet(all + "&asOf=2026-04-01&occupation=nurse")));
        assertEquals(List.of(physician), userIdsOf(api.sendGet(all + "&asOf=2026-04-01&jobTitle=director")));
        assertEquals(List.of(physician, clerk), userIdsOf(api.sendGet(all + "&asOf=2026-10-01&status=ACTIVE")));
        assertEquals(List.of(nurse), userIdsOf(api.sendGet(all + "&asOf=2026-10-01&status=ON_LEAVE")));
        assertEquals(List.of(physician, clerk, nurse), userIdsOf(api.sendGet(all + "&asOf=2026-10-01")));
        assertEquals(List.of(clerk), userIdsOf(api.sendGet(all + "&asOf=2026-04-01&first=1&max=1")));
        assertEquals(List.of(nurse), userIdsOf(api.sendGet(all + "&asOf=2026-10-01&first=2&max=5")));
        assertEquals(List.of(), userIdsOf(api.sendGet(all + "&asOf=2026-10-01&status=ON_LEAVE&occupation=physician")));
        HttpResponse<String> badStatus = api.sendGet(all + "&asOf=2026-10-01&status=GONE");
        assertEquals(400, badStatus.statusCode(), badStatus.body());
        assertEquals("invalid.choice", Api.jsonBody(badStatus).get("error").asText());
        // X病院 belongs to no legal entity, so no member there is seconded.
        assertEquals(List.of(), userIdsOf(api.sendGet(all + "&asOf=2026-04-01&occupation=nurse&seconded=true")));
        assertEquals(List.of(physician),
                userIdsOf(api.sendGet(all + "&asOf=2026-04-01&jobTitle=director&seconded=false")));
        String direct = "/org-units/" + xHospital + "/members?asOf=2026-04-01";
        assertEquals(List.of(physician), userIdsOf(api.sendGet(direct + "&occupation=physician&jobTitle=director&status=ACTIVE")));
        assertEquals(List.of(), userIdsOf(api.sendGet(direct + "&occupation=nurse")));
        assertEquals(400, api.sendGet(all + "&occupation=director").statusCode());
        assertEquals(400, api.sendGet(all + "&status=GONE").statusCode());
        assertEquals(404, api.sendGet("/org-units/" + xHospital + "/members?asOf=2026-03-31").statusCode());
        assertEquals(404, otherRealm.api.sendGet("/org-units/" + xHospital + "/members?asOf=2026-04-01").statusCode());
    }

    @Test
    void listsTheAssignmentsOfAUserInTwoHospitals() throws Exception {
        HttpResponse<String> response = api.sendGet("/users/" + physician + "/assignments?asOf=2026-04-01&includePath=true");

        assertEquals(200, response.statusCode(), response.body());
        JsonNode assignments = Api.jsonBody(response);
        assertEquals(2, assignments.size());
        assertEquals(xHospital, assignments.get(0).get("orgUnitId").asText());
        assertTrue(assignments.get(0).get("primary").asBoolean());
        assertEquals(yHospital, assignments.get(1).get("orgUnitId").asText());
        assertEquals("20", assignments.get(1).get("allocationPercent").asText());
        assertEquals(List.of("Y病院"), assignments.get(1).get("orgUnitPath").findValuesAsText("name"));

        JsonNode ofNurse = Api.jsonBody(api.sendGet("/users/" + nurse
                + "/assignments?asOf=2026-10-01&includePath=true"));
        assertEquals(List.of("X病院", "看護部", "1病棟"), ofNurse.get(0).get("orgUnitPath").findValuesAsText("name"));
        assertEquals("ON_LEAVE", ofNurse.get(0).get("status").asText());
        assertEquals(0, Api.jsonBody(api.sendGet("/users/" + clerk + "/assignments?asOf=2027-04-01")).size());
        assertEquals(0, Api.jsonBody(api.sendGet("/users/" + idle + "/assignments")).size());
    }

    @Test
    void readsTheHistoryOfAUserWhoLeftAndCameBack() throws Exception {
        HttpResponse<String> response = api.sendGet("/users/" + clerk + "/history");

        assertEquals(200, response.statusCode(), response.body());
        JsonNode history = Api.jsonBody(response);
        assertEquals(clerk, history.get("userId").asText());
        assertEquals(2, history.get("periodsOfService").size());
        assertEquals("2027-04-01", history.get("periodsOfService").get(0).get("validTo").asText());
        assertEquals("2028-04-01", history.get("periodsOfService").get(1).get("validFrom").asText());
        assertEquals(List.of(nursing, ward), history.get("assignments").findValuesAsText("orgUnitId"));
        assertEquals("2027-04-01", history.get("assignments").get(0).get("validTo").asText());
        assertEquals(0, Api.jsonBody(api.sendGet("/users/" + idle + "/history")).get("periodsOfService").size());
    }

    @Test
    void rejectsAUserOfAnotherRealmAndABadDate() throws Exception {
        for (String sub : List.of("assignments", "history")) {
            assertEquals(404, otherRealm.api.sendGet("/users/" + physician + "/" + sub).statusCode());
        }
        assertEquals(400, api.sendGet("/users/" + physician + "/assignments?asOf=nope").statusCode());
    }

    @Test
    void theLinkHeaderLeadsThroughEveryMember() throws Exception {
        TestRealm scratch = TestRealm.withEmployer("membership-cursor");
        Api scratchApi = scratch.api;
        Map<String, String> units = new LinkedHashMap<>();
        for (String[] unit : new String[][] {{"病院", null, "0"}, {"B病棟", "病院", "2"}, {"A病棟", "病院", "1"}}) {
            String parent = unit[1] == null ? "" : ", \"parentId\": \"" + units.get(unit[1]) + "\"";
            HttpResponse<String> response = scratchApi.postJson("/org-units", "{\"primaryLanguage\": \"ja\", "
                    + "\"names\": {\"ja\": {\"name\": \"" + unit[0] + "\"}}, \"displayOrder\": " + unit[2] + parent + ", \"validFrom\": \"2026-04-01\"}");
            assertEquals(201, response.statusCode(), response.body());
            units.put(unit[0], Api.jsonBody(response).get("id").asText());
        }
        String hospital = units.get("病院");
        String wardA = units.get("A病棟");
        // Seven people. Two share a display order, so the cursor must tell them apart by the assignment.
        int n = 0;
        for (String[] place : new String[][] {{"病院", "1"}, {"A病棟", "2"}, {"A病棟", "1"}, {"A病棟", "1"}, {"B病棟", "3"},
                {"B病棟", "1"}, {"B病棟", "2"}}) {
            HttpResponse<String> periodOfService = scratchApi.postJson("/periods-of-service", "{\"userId\": \""
                    + scratch.createUser("member-" + n++) + "\", \"validFrom\": \"2026-04-01\"}");
            assertEquals(201, periodOfService.statusCode(), periodOfService.body());
            HttpResponse<String> response = scratchApi.postJson("/assignments", "{\"periodOfServiceId\": \""
                    + Api.jsonBody(periodOfService).get("id").asText() + "\", \"orgUnitId\": \"" + units.get(place[0])
                    + "\", \"displayOrder\": " + place[1] + ", \"primary\": true, \"validFrom\": \"2026-04-01\"}");
            assertEquals(201, response.statusCode(), response.body());
        }
        String prefix = "/admin/realms/" + scratch.name + "/fuhito";

        for (String list : List.of("/org-units/" + hospital + "/members?includeDescendants=true&asOf=2026-04-01",
                "/org-units/" + wardA + "/members?asOf=2026-04-01")) {
            List<String> all = Api.jsonBody(scratchApi.sendGet(list)).findValuesAsText("assignmentId");
            assertEquals(all, followLinks(scratch, list + "&max=2"), list);
        }
        assertEquals(7, Api.jsonBody(scratchApi.sendGet("/org-units/" + hospital
                + "/members?includeDescendants=true&asOf=2026-04-01")).size());

        HttpResponse<String> bad = scratchApi.sendGet("/org-units/" + hospital + "/members?after=people.v1__x");
        assertEquals(400, bad.statusCode(), bad.body());
        assertEquals("invalid.cursor", Api.jsonBody(bad).get("error").asText());

        // The ward of the cursor is no longer under the hospital on the date of the next page.
        String link = scratchApi.sendGet("/org-units/" + hospital + "/members?includeDescendants=true&max=2&asOf=2026-04-01")
                .headers().firstValue("Link").orElseThrow();
        String next = link.substring(link.indexOf(prefix) + prefix.length(), link.indexOf('>'));
        assertTrue(next.contains("after=members.v1__" + wardA), next);
        assertEquals(200, scratchApi.putWithVersion("/org-units/" + wardA + "/parent",
                "{\"parentId\": null, \"validFrom\": \"2026-06-01\"}").statusCode());
        HttpResponse<String> gone = scratchApi.sendGet(next.replace("asOf=2026-04-01", "asOf=2026-06-01"));
        assertEquals(400, gone.statusCode(), gone.body());
        assertEquals("invalid.cursor_unit", Api.jsonBody(gone).get("error").asText());
    }

    // The assignments of every page, from the first page to the last by the Link header.
    private static List<String> followLinks(TestRealm realm, String list) throws Exception {
        String prefix = "/admin/realms/" + realm.name + "/fuhito";
        List<String> followed = new ArrayList<>();
        for (String path = list; path != null;) {
            HttpResponse<String> response = realm.api.sendGet(path);
            assertEquals(200, response.statusCode(), response.body());
            followed.addAll(Api.jsonBody(response).findValuesAsText("assignmentId"));
            String link = response.headers().firstValue("Link").orElse(null);
            path = link == null ? null : link.substring(link.indexOf(prefix) + prefix.length(), link.indexOf('>'));
        }
        return followed;
    }

    @Test
    void anAssignmentIsASecondmentWhenItsUnitBelongsToAnotherLegalEntity() throws Exception {
        TestRealm scratch = TestRealm.newRealm("membership-secondment");
        Api s = scratch.api;
        for (String marks : List.of("company\", \"unitCategory\": \"LEGAL_ENTITY\"", "branch\"",
                "lateral\", \"unitCategory\": \"LATERAL_UNIT\"", "region\", \"unitCategory\": \"ROLLUP_UNIT\"")) {
            createdBody(s.postJson("/ref-items", "{\"kind\": \"UNIT_TYPE\", \"code\": \"" + marks
                    + ", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"種別\"}}}"));
        }
        // A holding company above company A, and company B beside them, below a group that is no legal entity.
        String group = typedUnit(s, "グループ", null, null, 0);
        String holding = typedUnit(s, "持株会社H", "company", group, 1);
        String companyA = typedUnit(s, "会社A", "company", holding, 0);
        String branchA = typedUnit(s, "A支店", "branch", companyA, 0);
        String companyB = typedUnit(s, "会社B", "company", group, 2);
        String branchB = typedUnit(s, "B支店", "branch", companyB, 0);
        String union = typedUnit(s, "労働組合", "lateral", null, 0);
        String kanto = typedUnit(s, "関東", "region", null, 0);
        // A committee is a lateral unit below a hospital of a medical corporation.
        String corporation = typedUnit(s, "医療法人M", "company", null, 0);
        String committee = typedUnit(s, "感染対策委員会", "lateral", typedUnit(s, "M病院", null, corporation, 0), 0);
        assertEquals(201, s.postJson("/hierarchies", "{\"code\": \"region\", \"name\": \"地域\"}").statusCode());
        for (String branch : List.of(branchA, branchB)) {
            assertEquals(200, s.putWithVersion("/org-units/" + branch + "/parent?hierarchy=region",
                    "{\"parentId\": \"" + kanto + "\", \"validFrom\": \"2026-04-01\"}").statusCode());
        }
        String staffA = scratch.createUser("staff-a");
        String staffH = scratch.createUser("staff-h");
        String staffM = scratch.createUser("staff-m");
        String ofA = employUser(s, staffA, companyA);
        String inGroup = assignToUnit(s, ofA, group, true, 0);
        String inBranchB = assignToUnit(s, ofA, branchB, false, 0);
        String inBranchA = assignToUnit(s, ofA, branchA, false, 1);
        String holdingInBranchA = assignToUnit(s, employUser(s, staffH, holding), branchA, true, 2);
        String inUnion = assignToUnit(s, ofA, union, false, 0);
        String inKanto = assignToUnit(s, ofA, kanto, false, 0);
        String ownInCommittee = assignToUnit(s, employUser(s, staffM, corporation), committee, true, 1);
        String guestInCommittee = assignToUnit(s, ofA, committee, false, 2);
        String on = "asOf=2026-04-01";

        // A rollup unit, a lateral root, and a unit above every legal entity belong to no legal entity.
        assertEquals(Map.of(group, false, branchB, true, branchA, false, union, false, kanto, false, committee, true),
                secondedByUnit(s, staffA, on));
        // Company A is a legal entity below the holding company, so its branch belongs to company A.
        assertEquals(Map.of(branchA, true), secondedByUnit(s, staffH, on));
        // The committee belongs to the medical corporation, like the hospital above it.
        JsonNode inCommittee = Api.jsonBody(s.sendGet("/org-units/" + committee + "/members?" + on));
        assertEquals(List.of(staffM, staffA), inCommittee.findValuesAsText("userId"));
        assertEquals(List.of("false", "true"), inCommittee.findValuesAsText("seconded"));

        // Both sides of the filter, on every page.
        String below = "/org-units/" + group + "/members?includeDescendants=true&" + on;
        assertEquals(List.of(holdingInBranchA, inBranchB), followLinks(scratch, below + "&seconded=true&max=1"));
        assertEquals(List.of(inGroup, inBranchA), followLinks(scratch, below + "&seconded=false&max=1"));
        assertEquals(List.of(inBranchB), Api.jsonBody(s.sendGet(below + "&seconded=true&first=1&max=1"))
                .findValuesAsText("assignmentId"));
        String count = "/org-units/" + group + "/members/count?includeDescendants=true&" + on;
        assertEquals(2, s.readCount(count + "&seconded=true"));
        assertEquals(2, s.readCount(count + "&seconded=false"));
        String inA = "/org-units/" + branchA + "/members?";
        assertEquals(List.of(holdingInBranchA), followLinks(scratch, inA + on + "&seconded=true&max=1"));
        assertEquals(List.of(inBranchA), followLinks(scratch, inA + on + "&seconded=false&max=1"));
        assertEquals(List.of(), followLinks(scratch, "/org-units/" + union + "/members?seconded=true&" + on));
        assertEquals(List.of(inUnion), followLinks(scratch, "/org-units/" + union + "/members?seconded=false&" + on));
        // The list across the realm keeps the same sides, on every page.
        assertEquals(Set.of(holdingInBranchA, inBranchB, guestInCommittee),
                Set.copyOf(followLinks(scratch, "/assignments?seconded=true&max=1&" + on)));
        assertEquals(Set.of(inGroup, inBranchA, inUnion, inKanto, ownInCommittee),
                Set.copyOf(followLinks(scratch, "/assignments?seconded=false&max=2&" + on)));
        assertEquals(3, s.readCount("/assignments/count?seconded=true&" + on));
        assertEquals(5, s.readCount("/assignments/count?seconded=false&" + on));
        assertEquals(List.of(holdingInBranchA),
                followLinks(scratch, "/assignments?seconded=true&orgUnitId=" + branchA + "&" + on));
        // In the hierarchy of the regions, the branches still belong to their companies.
        String region = "/org-units/" + kanto + "/members?includeDescendants=true&hierarchy=region&" + on;
        assertEquals(List.of(holdingInBranchA, inBranchB), followLinks(scratch, region + "&seconded=true&max=1"));
        assertEquals(List.of(inKanto, inBranchA), followLinks(scratch, region + "&seconded=false&max=1"));
        assertEquals(2, s.readCount("/org-units/" + kanto + "/members/count?includeDescendants=true&hierarchy=region&"
                + on + "&seconded=true"));

        // The branch is a company of its own for one year. The unit type of the date decides.
        for (String[] change : new String[][] {{"company", "2027-04-01"}, {"branch", "2028-04-01"}}) {
            assertEquals(200, s.putWithVersion("/org-units/" + branchA, "{\"validFrom\": \"" + change[1]
                    + "\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"A支店\"}}, \"unitType\": \""
                    + change[0] + "\"}").statusCode());
        }
        List<Boolean> byDate = new ArrayList<>();
        for (String date : List.of("2027-03-31", "2027-04-01", "2028-04-01")) {
            byDate.add(secondedByUnit(s, staffA, "asOf=" + date).get(branchA));
        }
        assertEquals(List.of(false, true, false), byDate);
        assertEquals(List.of(holdingInBranchA), followLinks(scratch, inA + "asOf=2027-03-31&seconded=true"));
        assertEquals(List.of(inBranchA, holdingInBranchA), followLinks(scratch, inA + "asOf=2027-04-01&seconded=true"));
        assertEquals(List.of(holdingInBranchA), followLinks(scratch, inA + "asOf=2028-04-01&seconded=true"));
        assertEquals(List.of(inBranchA, holdingInBranchA, inBranchB), followLinks(scratch,
                "/org-units/" + group + "/members?includeDescendants=true&asOf=2027-04-01&seconded=true&max=2"));
    }

    @Test
    void aPersonOfAnAgencyIsNeverSeconded() throws Exception {
        TestRealm scratch = TestRealm.newRealm("membership-agency");
        Api s = scratch.api;
        String companyA = scratch.legalEntity("会社A");
        String companyB = scratch.legalEntity("会社B");
        String branchB = typedUnit(s, "B支店", null, companyB, 0);
        scratch.refItem("EXTERNAL_EMPLOYER", "staffing", "Yスタッフ");
        String worker = scratch.createUser("worker");
        String guest = scratch.createUser("guest");
        // The realm has two legal entities, and the request names the agency.
        String dispatched = createdBody(s.postJson("/staff", "{\"userId\": \"" + worker + "\", \"externalEmployer\": "
                + "\"staffing\", \"orgUnitId\": \"" + branchB + "\", \"validFrom\": \"2026-04-01\"}"))
                .get("assignment").get("id").asText();
        String seconded = assignToUnit(s, employUser(s, guest, companyA), branchB, true, 1);
        String on = "asOf=2026-04-01";

        JsonNode members = Api.jsonBody(s.sendGet("/org-units/" + branchB + "/members?" + on));
        assertEquals(List.of(worker, guest), members.findValuesAsText("userId"));
        assertEquals(List.of("staffing"), members.findValuesAsText("externalEmployer"));
        assertEquals(List.of(companyA), members.findValuesAsText("employerId"));
        assertEquals(List.of("false", "true"), members.findValuesAsText("seconded"));
        JsonNode ofWorker = Api.jsonBody(s.sendGet("/users/" + worker + "/assignments?" + on)).get(0);
        assertEquals("staffing", ofWorker.get("externalEmployer").asText());
        assertFalse(ofWorker.has("employerId"));
        assertFalse(ofWorker.get("seconded").asBoolean());
        assertEquals(List.of("staffing"), Api.jsonBody(s.sendGet("/assignments?orgUnitId=" + branchB + "&" + on))
                .findValuesAsText("externalEmployer"));

        // The filter keeps the person of the agency on the side of the people who are not seconded.
        String inB = "/org-units/" + branchB + "/members?" + on;
        assertEquals(List.of(seconded), followLinks(scratch, inB + "&seconded=true&max=1"));
        assertEquals(List.of(dispatched), followLinks(scratch, inB + "&seconded=false&max=1"));
        String belowB = "/org-units/" + companyB + "/members?includeDescendants=true&" + on;
        assertEquals(List.of(seconded), followLinks(scratch, belowB + "&seconded=true&max=1"));
        assertEquals(List.of(dispatched), followLinks(scratch, belowB + "&seconded=false&max=1"));
        String count = "/org-units/" + companyB + "/members/count?includeDescendants=true&" + on;
        assertEquals(1, s.readCount(count + "&seconded=true"));
        assertEquals(1, s.readCount(count + "&seconded=false"));
    }

    private static JsonNode createdBody(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static String typedUnit(Api api, String name, String unitType, String parentId, int displayOrder)
            throws Exception {
        return createdBody(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \""
                + name + "\"}}" + (unitType == null ? "" : ", \"unitType\": \"" + unitType + "\"")
                + (parentId == null ? "" : ", \"parentId\": \"" + parentId + "\"") + ", \"displayOrder\": "
                + displayOrder + ", \"validFrom\": \"2026-04-01\"}")).get("id").asText();
    }

    private static String employUser(Api api, String userId, String employerId) throws Exception {
        return createdBody(api.postJson("/periods-of-service", "{\"userId\": \"" + userId + "\", \"employerId\": \""
                + employerId + "\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();
    }

    private static String assignToUnit(Api api, String periodOfServiceId, String orgUnitId, boolean primary,
            int displayOrder) throws Exception {
        return createdBody(api.postJson("/assignments", "{\"periodOfServiceId\": \"" + periodOfServiceId
                + "\", \"orgUnitId\": \""
                + orgUnitId + "\", \"primary\": " + primary + ", \"displayOrder\": " + displayOrder
                + ", \"validFrom\": \"2026-04-01\"}")).get("id").asText();
    }

    private static Map<String, Boolean> secondedByUnit(Api api, String userId, String query) throws Exception {
        Map<String, Boolean> byUnit = new LinkedHashMap<>();
        for (JsonNode assignment : Api.jsonBody(api.sendGet("/users/" + userId + "/assignments?" + query))) {
            byUnit.put(assignment.get("orgUnitId").asText(), assignment.get("seconded").asBoolean());
        }
        return byUnit;
    }
}
