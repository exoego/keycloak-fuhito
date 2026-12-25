package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Two companies whose people differ in each value that a list of members can keep. The members of an org unit and the
 * assignments across the realm take the same filters and keep the same people.
 */
class MemberFiltersIT {

    private static final String ON = "asOf=2026-10-01";

    private static TestRealm realm;
    private static Api api;
    private static String companyA;
    private static String divisionA;
    private static String teamA;
    private static String companyB;
    private static String teamB;
    private static String chiefInTeamA;
    private static String guestInTeamB;
    private static String onLeaveInTeamB;
    private static String remoteInDivisionA;

    @BeforeAll
    static void createTheCompanies() throws Exception {
        realm = TestRealm.newRealm("member-filters");
        api = realm.api;
        bodyOfCreated(api.postJson("/ref-items", "{\"kind\": \"UNIT_TYPE\", \"code\": \"company\", \"unitCategory\": "
                + "\"LEGAL_ENTITY\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"会社\"}}}"));
        realm.refItem("OCCUPATION", "nurse", "看護師");
        realm.refItem("JOB_TITLE", "chief", "主任");
        realm.refItem("ASSIGNMENT_KIND", "regular", "本務");
        realm.refItem("ASSIGNMENT_KIND", "concurrent", "兼務");
        realm.refItem("WORK_LOCATION", "tokyo", "東京");
        realm.refItem("WORK_LOCATION", "osaka", "大阪");
        realm.refItem("COST_CENTER", "cc-a", "A");
        realm.refItem("COST_CENTER", "cc-b", "B");
        // Company A is in Tokyo and company B is in Osaka. The division of company A has its own cost center.
        companyA = createUnit("会社A", null, ", \"unitType\": \"company\", \"workLocation\": \"tokyo\", "
                + "\"costCenter\": \"cc-a\"");
        divisionA = createUnit("A事業部", companyA, ", \"costCenter\": \"cc-b\"");
        teamA = createUnit("A課", divisionA, "");
        companyB = createUnit("会社B", null, ", \"unitType\": \"company\", \"workLocation\": \"osaka\"");
        teamB = createUnit("B課", companyB, "");

        String chief = employUser("chief", companyA);
        chiefInTeamA = assignToUnit(chief, teamA, ", \"primary\": true, \"kind\": \"regular\", \"occupation\": "
                + "\"nurse\", \"jobTitle\": \"chief\"");
        // The chief of company A also works in company B.
        guestInTeamB = assignToUnit(chief, teamB, ", \"primary\": false, \"kind\": \"concurrent\"");
        String onLeave = employUser("on-leave", companyB);
        onLeaveInTeamB = assignToUnit(onLeave, teamB, ", \"primary\": true, \"kind\": \"regular\"");
        assertEquals(200, api.putWithVersion("/periods-of-service/" + onLeave + "/terms",
                "{\"validFrom\": \"2026-10-01\", \"status\": \"ON_LEAVE\"}").statusCode());
        remoteInDivisionA = assignToUnit(employUser("remote", companyA), divisionA,
                ", \"primary\": true, \"kind\": \"regular\", \"workLocation\": \"osaka\"");
    }

    private static JsonNode bodyOfCreated(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response);
    }

    private static String createUnit(String name, String parentId, String more) throws Exception {
        return bodyOfCreated(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \""
                + name + "\"}}" + (parentId == null ? "" : ", \"parentId\": \"" + parentId + "\"") + more
                + ", \"validFrom\": \"2026-04-01\"}")).get("id").asText();
    }

    private static String employUser(String username, String employerId) throws Exception {
        return bodyOfCreated(api.postJson("/periods-of-service", "{\"userId\": \"" + realm.createUser(username)
                + "\", \"employerId\": \"" + employerId + "\", \"validFrom\": \"2026-04-01\"}")).get("id").asText();
    }

    private static String assignToUnit(String periodOfServiceId, String orgUnitId, String more) throws Exception {
        return bodyOfCreated(api.postJson("/assignments", "{\"periodOfServiceId\": \"" + periodOfServiceId
                + "\", \"orgUnitId\": \"" + orgUnitId + "\", \"validFrom\": \"2026-04-01\"" + more + "}"))
                .get("id").asText();
    }

    // The assignments of every page of one member at a time, by the Link header.
    private static Set<String> everyPageOf(String list) throws Exception {
        String prefix = "/admin/realms/" + realm.name + "/fuhito";
        List<String> followed = new ArrayList<>();
        for (String path = list + "&max=1"; path != null;) {
            HttpResponse<String> response = api.sendGet(path);
            assertEquals(200, response.statusCode(), response.body());
            followed.addAll(Api.jsonBody(response).findValuesAsText("assignmentId"));
            String link = response.headers().firstValue("Link").orElse(null);
            path = link == null ? null : link.substring(link.indexOf(prefix) + prefix.length(), link.indexOf('>'));
        }
        Set<String> assignments = new TreeSet<>(followed);
        assertEquals(followed.size(), assignments.size(), list);
        return assignments;
    }

    @Test
    void bothListsKeepTheSameMembersByEachFilter() throws Exception {
        Map<String, Set<String>> kept = Map.ofEntries(
                Map.entry("occupation=nurse", Set.of(chiefInTeamA)),
                Map.entry("jobTitle=chief", Set.of(chiefInTeamA)),
                Map.entry("kind=concurrent", Set.of(guestInTeamB)),
                Map.entry("kind=regular", Set.of(chiefInTeamA, onLeaveInTeamB, remoteInDivisionA)),
                Map.entry("status=ON_LEAVE", Set.of(onLeaveInTeamB)),
                Map.entry("status=ACTIVE", Set.of(chiefInTeamA, guestInTeamB, remoteInDivisionA)),
                Map.entry("seconded=true", Set.of(guestInTeamB)),
                Map.entry("seconded=false", Set.of(chiefInTeamA, onLeaveInTeamB, remoteInDivisionA)),
                Map.entry("workLocation=tokyo", Set.of(chiefInTeamA)),
                Map.entry("workLocation=osaka", Set.of(guestInTeamB, onLeaveInTeamB, remoteInDivisionA)),
                Map.entry("costCenter=cc-b", Set.of(chiefInTeamA, remoteInDivisionA)),
                Map.entry("costCenter=cc-a", Set.of()),
                Map.entry("workLocation=osaka&seconded=false&kind=regular&status=ACTIVE",
                        Set.of(remoteInDivisionA)));

        for (Map.Entry<String, Set<String>> filter : kept.entrySet()) {
            String query = "?" + ON + "&" + filter.getKey();
            Set<String> expected = new TreeSet<>(filter.getValue());

            assertEquals(expected, everyPageOf("/assignments" + query), query);
            assertEquals(expected.size(), api.readCount("/assignments/count" + query), query);
            // The members below the two companies are all the assignments of the realm.
            Set<String> belowCompanies = new TreeSet<>();
            long counted = 0;
            for (String company : List.of(companyA, companyB)) {
                String below = "/org-units/" + company + "/members";
                belowCompanies.addAll(everyPageOf(below + query + "&includeDescendants=true"));
                counted += api.readCount(below + "/count" + query + "&includeDescendants=true");
            }
            assertEquals(expected, belowCompanies, query);
            assertEquals(expected.size(), counted, query);
            // One org unit keeps the same members by both reads.
            for (String unit : List.of(companyA, divisionA, teamA, teamB)) {
                Set<String> ofUnit = everyPageOf("/org-units/" + unit + "/members" + query);
                assertEquals(ofUnit, everyPageOf("/assignments" + query + "&orgUnitId=" + unit), query + " " + unit);
                assertEquals(ofUnit.size(), api.readCount("/assignments/count" + query + "&orgUnitId=" + unit),
                        query + " " + unit);
            }
        }
    }

    @Test
    void theListAcrossTheRealmRejectsAFilterThatTheMembersOfAUnitReject() throws Exception {
        for (String bad : List.of("workLocation=nope", "costCenter=tokyo", "kind=nope")) {
            for (String list : List.of("/assignments?", "/assignments/count?",
                    "/org-units/" + companyA + "/members?", "/org-units/" + companyA + "/members/count?")) {
                HttpResponse<String> response = api.sendGet(list + bad);
                assertEquals(400, response.statusCode(), list + bad + " " + response.body());
                assertEquals("ref_item.unknown", Api.jsonBody(response).get("error").asText(), list + bad);
            }
        }
        for (String bad : List.of("status=GONE", "seconded=maybe")) {
            for (String list : List.of("/assignments?", "/org-units/" + companyA + "/members?")) {
                assertEquals(400, api.sendGet(list + bad).statusCode(), list + bad);
            }
        }
    }
}
