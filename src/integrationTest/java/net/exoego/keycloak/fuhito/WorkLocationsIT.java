package net.exoego.keycloak.fuhito;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A company whose units give their members a work location and a cost center.
 */
class WorkLocationsIT {

    private static TestRealm realm;
    private static Api api;

    @BeforeAll
    static void createTheItems() throws Exception {
        realm = TestRealm.withEmployer("work-locations");
        api = realm.api;
        realm.refItem("WORK_LOCATION", "tokyo", "東京本社");
        realm.refItem("WORK_LOCATION", "osaka", "大阪支社");
        realm.refItem("WORK_LOCATION", "nagoya", "名古屋支社");
        realm.refItem("WORK_LOCATION", "home", "在宅");
        realm.refItem("COST_CENTER", "cc-hq", "本社");
        realm.refItem("COST_CENTER", "cc-sales", "営業");
    }

    private static String createUnit(String name, String parentId, String more) throws Exception {
        String parent = parentId == null ? "" : ", \"parentId\": \"" + parentId + "\"";
        HttpResponse<String> response = api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name + "\"}}" + parent + more
                + ", \"validFrom\": \"2020-04-01\"}");
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static JsonNode okBody(HttpResponse<String> response) throws Exception {
        assertTrue(response.statusCode() < 300, response.statusCode() + " " + response.body());
        return Api.jsonBody(response);
    }

    private static JsonNode readBody(String path) throws Exception {
        return okBody(api.sendGet(path));
    }

    private static String errorOf(HttpResponse<String> response) throws Exception {
        assertEquals(400, response.statusCode(), response.body());
        return Api.jsonBody(response).get("error").asText();
    }

    private static String textOf(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static String placesOf(JsonNode node) {
        return textOf(node, "workLocation") + " " + textOf(node, "costCenter") + " "
                + textOf(node, "effectiveWorkLocation")
                + " " + textOf(node, "effectiveCostCenter");
    }

    private static List<String> placesOfEach(JsonNode nodes) {
        List<String> result = new ArrayList<>();
        nodes.forEach(node -> result.add(placesOf(node)));
        return result;
    }

    @Test
    void aUnitTakesEachValueFromTheNearestUnitAboveOnTheDate() throws Exception {
        String company = createUnit("会社", null, ", \"workLocation\": \"tokyo\", \"costCenter\": \"cc-hq\"");
        String sales = createUnit("営業部", company, ", \"costCenter\": \"cc-sales\"");
        String team = createUnit("営業第1課", sales, "");
        String other = createUnit("別会社", null, "");
        okBody(api.putWithVersion("/org-units/" + company, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"会社\"}}, \"workLocation\": \"osaka\", "
                + "\"costCenter\": \"cc-hq\", \"validFrom\": \"2021-04-01\"}"));
        okBody(api.putWithVersion("/org-units/" + team + "/parent", "{\"parentId\": \"" + other + "\", \"validFrom\": "
                + "\"2022-04-01\"}"));

        assertEquals("tokyo cc-hq tokyo cc-hq", placesOf(readBody("/org-units/" + company + "?asOf=2020-04-01")));
        assertEquals("null null tokyo cc-sales", placesOf(readBody("/org-units/" + team + "?asOf=2021-03-31")));
        assertEquals("null null osaka cc-sales", placesOf(readBody("/org-units/" + team + "?asOf=2021-04-01")));
        assertEquals("null null null null", placesOf(readBody("/org-units/" + team + "?asOf=2022-04-01")));
        // The reads of many units give the values that apply too.
        assertEquals(List.of("null cc-sales osaka cc-sales"),
                placesOfEach(readBody("/org-units/" + company + "/children?asOf=2021-04-01")));
        assertEquals(List.of("osaka cc-hq osaka cc-hq", "null cc-sales osaka cc-sales", "null null osaka cc-sales"),
                placesOfEach(readBody("/org-units/" + team + "/path?asOf=2021-04-01")));
        assertEquals(List.of("osaka cc-hq osaka cc-hq", "null cc-sales osaka cc-sales", "null null osaka cc-sales"),
                placesOfEach(readBody("/org-units/" + company + "/subtree?asOf=2021-04-01")));
        assertEquals(List.of("null null osaka cc-sales"), placesOfEach(readBody("/org-units?q="
                + URLEncoder.encode("営業第1課", StandardCharsets.UTF_8) + "&asOf=2021-04-01")));
        // A history has the values of each version only.
        assertEquals(List.of("tokyo cc-hq null null", "osaka cc-hq null null"),
                placesOfEach(readBody("/org-units/" + company + "/history").get("versions")));

        // A step of a reorganization gives a unit its values.
        okBody(api.postWithVersion("/reorganizations", "{\"effectiveDate\": \"2023-04-01\", \"steps\": [{\"op\": \"change\", "
                + "\"id\": \"" + other + "\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"別会社\"}}, \"workLocation\": \"nagoya\"}]}"));
        assertEquals("null null nagoya null", placesOf(readBody("/org-units/" + team + "?asOf=2023-04-01")));
        // A unit with a work location of its own takes only the cost center from above.
        String branch = createUnit("大阪営業所", sales, ", \"workLocation\": \"osaka\"");
        assertEquals("osaka null osaka cc-sales", placesOf(readBody("/org-units/" + branch + "?asOf=2020-04-01")));

        assertEquals("ref_item.unknown", errorOf(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"X\"}}, \"costCenter\": \"nope\", "
                + "\"validFrom\": \"2020-04-01\"}")));
        assertEquals("ref_item.unknown", errorOf(api.putWithVersion("/org-units/" + team, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"営業第1課\"}}, "
                + "\"workLocation\": \"cc-hq\", \"validFrom\": \"2024-04-01\"}")));
    }

    private static String assignUser(String user, String orgUnitId, String more) throws Exception {
        String periodOfService = okBody(api.postJson("/periods-of-service", "{\"userId\": \"" + realm.createUser(user)
                + "\", \"validFrom\": \"2020-04-01\"}")).get("id").asText();
        return okBody(api.postJson("/assignments",
                "{\"periodOfServiceId\": \"" + periodOfService + "\", \"orgUnitId\": \""
                + orgUnitId + "\", \"validFrom\": \"2020-04-01\", \"primary\": true" + more + "}")).get("id")
                .asText();
    }

    private static List<String> membersOf(String orgUnitId, String query) throws Exception {
        return readBody("/org-units/" + orgUnitId + "/members?" + query).findValuesAsText("assignmentId");
    }

    // The assignments of the list across the realm that are among the given ones. The other tests add their own.
    private static Set<String> acrossRealm(String query, List<String> among) throws Exception {
        List<String> listed = readBody("/assignments?max=1000&" + query).findValuesAsText("assignmentId");
        assertEquals(listed.size(), api.readCount("/assignments/count?" + query), query);
        Set<String> found = new TreeSet<>(listed);
        found.retainAll(among);
        return found;
    }

    @Test
    void theMembersAreKeptByTheValuesThatApplyOnTheDate() throws Exception {
        // The head office moves from Tokyo to Osaka in 2021. The sales division has its own cost center.
        String office = createUnit("本部", null, ", \"workLocation\": \"tokyo\", \"costCenter\": \"cc-hq\"");
        String sales = createUnit("営業本部", office, ", \"costCenter\": \"cc-sales\"");
        String branch = createUnit("名古屋営業所", sales, ", \"workLocation\": \"nagoya\", \"displayOrder\": 1");
        String team = createUnit("営業課", sales, ", \"displayOrder\": 2");
        okBody(api.putWithVersion("/org-units/" + office, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"本部\"}}, \"workLocation\": \"osaka\", "
                + "\"costCenter\": \"cc-hq\", \"validFrom\": \"2021-04-01\"}"));
        String atTop = assignUser("at-top", office, ", \"displayOrder\": 0");
        String inTeam = assignUser("in-team", team, ", \"displayOrder\": 1");
        String atHome = assignUser("at-home", team, ", \"displayOrder\": 2, \"workLocation\": \"home\"");
        String ownTokyo = assignUser("own-tokyo", team, ", \"displayOrder\": 3, \"workLocation\": \"tokyo\"");
        String ownCostCenter = assignUser("own-cost-center", branch, ", \"costCenter\": \"cc-hq\"");
        String below = "includeDescendants=true&asOf=2020-04-01&";

        // The value of the unit, of a unit above, or of the assignment itself.
        assertEquals(List.of(atTop, inTeam, ownTokyo), membersOf(office, below + "workLocation=tokyo"));
        assertEquals(List.of(ownCostCenter), membersOf(office, below + "workLocation=nagoya"));
        assertEquals(List.of(atHome), membersOf(office, below + "workLocation=home"));
        // The cost center of the assignment wins over the one of the branch.
        assertEquals(List.of(inTeam, atHome, ownTokyo), membersOf(office, below + "costCenter=cc-sales"));
        assertEquals(List.of(atTop, ownCostCenter), membersOf(office, below + "costCenter=cc-hq"));
        assertEquals(List.of(inTeam, ownTokyo), membersOf(office, below + "workLocation=tokyo&costCenter=cc-sales"));
        assertEquals(List.of(inTeam, ownTokyo), membersOf(team, "asOf=2020-04-01&workLocation=tokyo"));
        assertEquals(List.of(), membersOf(sales, "asOf=2020-04-01&costCenter=cc-sales"));
        // The units belong to no legal entity, so none of these people are seconded.
        assertEquals(List.of(), membersOf(office, below + "workLocation=tokyo&seconded=true"));
        assertEquals(List.of(atTop, inTeam, ownTokyo), membersOf(office, below + "workLocation=tokyo&seconded=false"));
        assertEquals(List.of(inTeam, ownTokyo), membersOf(team, "asOf=2020-04-01&workLocation=tokyo&seconded=false"));
        // The values of the units are dated.
        String later = "includeDescendants=true&asOf=2021-04-01&";
        assertEquals(List.of(ownTokyo), membersOf(office, later + "workLocation=tokyo"));
        assertEquals(List.of(atTop, inTeam), membersOf(office, later + "workLocation=osaka"));
        assertEquals(List.of(atTop), membersOf(office, "asOf=2021-04-01&workLocation=osaka"));
        // The list across the realm keeps the same assignments on each date.
        List<String> ofOffice = List.of(atTop, inTeam, atHome, ownTokyo, ownCostCenter);
        assertEquals(Set.of(atTop, inTeam, ownTokyo), acrossRealm("asOf=2020-04-01&workLocation=tokyo", ofOffice));
        assertEquals(Set.of(ownCostCenter), acrossRealm("asOf=2020-04-01&workLocation=nagoya", ofOffice));
        assertEquals(Set.of(atHome), acrossRealm("asOf=2020-04-01&workLocation=home", ofOffice));
        assertEquals(Set.of(inTeam, atHome, ownTokyo), acrossRealm("asOf=2020-04-01&costCenter=cc-sales", ofOffice));
        assertEquals(Set.of(atTop, ownCostCenter), acrossRealm("asOf=2020-04-01&costCenter=cc-hq", ofOffice));
        assertEquals(Set.of(inTeam, ownTokyo),
                acrossRealm("asOf=2020-04-01&workLocation=tokyo&costCenter=cc-sales", ofOffice));
        assertEquals(Set.of(ownTokyo), acrossRealm("asOf=2021-04-01&workLocation=tokyo", ofOffice));
        assertEquals(Set.of(atTop, inTeam), acrossRealm("asOf=2021-04-01&workLocation=osaka", ofOffice));
        assertEquals(Set.of(inTeam, ownTokyo),
                acrossRealm("asOf=2020-04-01&workLocation=tokyo&orgUnitId=" + team, ofOffice));
        // The realm has no legal entity, so nobody is seconded.
        assertEquals(Set.copyOf(ofOffice), acrossRealm("asOf=2020-04-01&seconded=false", ofOffice));
        assertEquals(Set.of(), acrossRealm("asOf=2020-04-01&seconded=true", ofOffice));

        // Each member has the values of the assignment and the ones that apply.
        assertEquals(List.of(atTop, ownCostCenter, inTeam, atHome, ownTokyo), membersOf(office, below));
        assertEquals(List.of("null null tokyo cc-hq", "null cc-hq nagoya cc-hq", "null null tokyo cc-sales",
                "home null home cc-sales", "tokyo null tokyo cc-sales"),
                placesOfEach(readBody("/org-units/" + office + "/members?" + below)));
        // The other reads in the shape of members have them too.
        assertEquals(List.of("null cc-hq nagoya cc-hq"), placesOfEach(readBody("/assignments?orgUnitId=" + branch
                + "&asOf=2020-04-01")));
        String userId = readBody("/assignments/" + atHome).get("userId").asText();
        assertEquals(List.of("home null home cc-sales"),
                placesOfEach(readBody("/users/" + userId + "/assignments?asOf=2021-04-01")));

        // The filter applies before the page and the count, also when the Link header leads to the next page.
        HttpResponse<String> page = api.sendGet("/org-units/" + office + "/members?" + below
                + "costCenter=cc-sales&max=2");
        assertEquals(List.of(inTeam, atHome), okBody(page).findValuesAsText("assignmentId"));
        assertEquals(3, api.readCount("/org-units/" + office + "/members/count?" + below + "costCenter=cc-sales"));
        String link = page.headers().firstValue("Link").orElseThrow();
        String prefix = "/admin/realms/" + realm.name + "/fuhito";
        HttpResponse<String> next = api.sendGet(link.substring(link.indexOf(prefix) + prefix.length(),
                link.indexOf('>')));
        assertEquals(List.of(ownTokyo), okBody(next).findValuesAsText("assignmentId"));
        assertEquals(List.of(ownTokyo), membersOf(office, below + "costCenter=cc-sales&first=2&max=2"));
        assertEquals(1, api.readCount("/org-units/" + office + "/members/count?" + below
                + "workLocation=home&costCenter=cc-sales"));

        // In another hierarchy, the team is below a project. Its values still come from the default hierarchy.
        okBody(api.postJson("/hierarchies", "{\"code\": \"project\", \"name\": \"プロジェクト\"}"));
        String project = createUnit("新製品プロジェクト", null, ", \"workLocation\": \"osaka\"");
        String inProject = assignUser("in-project", project, "");
        okBody(api.putWithVersion("/org-units/" + team + "/parent?hierarchy=project", "{\"parentId\": \"" + project
                + "\", \"validFrom\": \"2020-04-01\"}"));
        String inProjectTree = "hierarchy=project&" + below;
        assertEquals(List.of(inProject, inTeam, atHome, ownTokyo), membersOf(project, inProjectTree));
        assertEquals(List.of(inTeam, ownTokyo), membersOf(project, inProjectTree + "workLocation=tokyo"));
        assertEquals(List.of(inProject), membersOf(project, inProjectTree + "workLocation=osaka"));
        assertEquals(List.of(inTeam, atHome, ownTokyo), membersOf(project, inProjectTree + "costCenter=cc-sales"));

        assertEquals("ref_item.unknown", errorOf(api.sendGet("/org-units/" + office + "/members?workLocation=nope")));
        // A code of the other kind is unknown too.
        assertEquals("ref_item.unknown", errorOf(api.sendGet("/org-units/" + office + "/members?costCenter=tokyo")));
        // A text that is no code fails as such, before any lookup.
        assertEquals("invalid.code", errorOf(api.sendGet("/org-units/" + office + "/members?workLocation=a%20b")));
        assertEquals("invalid.code", errorOf(api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": "
                + "{\"ja\": {\"name\": \"X\"}}, \"costCenter\": \"cc sales\", \"validFrom\": \"2020-04-01\"}")));
    }

    @Test
    void anAssignmentTakesTheValuesOfItsUnitUnlessItHasItsOwn() throws Exception {
        String company = createUnit("本社", null, ", \"workLocation\": \"tokyo\", \"costCenter\": \"cc-hq\"");
        String sales = createUnit("営業本部", company, ", \"costCenter\": \"cc-sales\"");
        String elsewhere = createUnit("子会社", null, "");
        JsonNode first = okBody(api.postJson("/staff",
                "{\"userId\": \"" + realm.createUser("first") + "\", \"orgUnitId\": \""
                + sales + "\", \"validFrom\": \"2020-04-01\", \"costCenter\": \"cc-hq\"}")).get("assignment");
        String firstId = first.get("id").asText();
        assertEquals(List.of("null cc-hq tokyo cc-hq"), placesOfEach(first.get("periods")));
        okBody(api.putWithVersion("/assignments/" + firstId + "/details", "{\"validFrom\": \"2021-01-01\", \"workLocation\": "
                + "\"home\", \"primary\": true}"));
        okBody(api.putWithVersion("/org-units/" + company, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"本社\"}}, \"workLocation\": \"osaka\", "
                + "\"costCenter\": \"cc-hq\", \"validFrom\": \"2021-04-01\"}"));
        String second = okBody(api.postJson("/staff",
                "{\"userId\": \"" + realm.createUser("second") + "\", \"orgUnitId\": \""
                + sales + "\", \"validFrom\": \"2020-04-01\"}")).get("assignment").get("id").asText();

        // A period that is over takes the values of its last date. The one of today takes those of today.
        assertEquals(List.of("null cc-hq tokyo cc-hq", "home null home cc-sales"),
                placesOfEach(readBody("/assignments/" + firstId).get("periods")));
        HttpResponse<String> read = api.sendGet("/assignments/" + second);
        assertEquals(List.of("null null osaka cc-sales"), placesOfEach(Api.jsonBody(read).get("periods")));

        // A correction of the unit changes what applies to the assignment, and counts up its version.
        okBody(api.putWithVersion("/org-units/" + company, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"本社\"}}, \"workLocation\": \"nagoya\", "
                + "\"costCenter\": \"cc-hq\", \"validFrom\": \"2021-04-01\"}"));
        HttpResponse<String> again = api.sendGet("/assignments/" + second);
        assertEquals(List.of("null null nagoya cc-sales"), placesOfEach(Api.jsonBody(again).get("periods")));
        assertEquals(Api.jsonBody(read).get("version").asLong() + 1, Api.jsonBody(again).get("version").asLong());

        // A move does not keep the values of the old assignment, and can give new ones.
        JsonNode move = okBody(api.postWithVersion("/assignments/" + second + "/move", "{\"orgUnitId\": \"" + elsewhere
                + "\", \"validFrom\": \"2022-04-01\", \"costCenter\": \"cc-hq\"}"));
        assertEquals(List.of("null null nagoya cc-sales"), placesOfEach(move.get("ended").get("periods")));
        assertEquals(List.of("null cc-hq null cc-hq"), placesOfEach(move.get("started").get("periods")));

        assertEquals("ref_item.unknown", errorOf(api.postJson("/assignments", "{\"periodOfServiceId\": \""
                + first.get("periodOfServiceId").asText() + "\", \"orgUnitId\": \"" + sales + "\", \"validFrom\": "
                + "\"2020-04-01\", \"workLocation\": \"cc-hq\"}")));
        assertEquals("ref_item.unknown", errorOf(api.putWithVersion("/assignments/" + firstId + "/details",
                "{\"validFrom\": \"2022-01-01\", \"costCenter\": \"tokyo\"}")));
    }
}
