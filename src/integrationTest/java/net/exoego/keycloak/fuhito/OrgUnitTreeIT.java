package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.RealmRepresentation;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * One corporation with two hospitals, and a reorganization on 2027-04-01.
 */
class OrgUnitTreeIT {

    private static Api api;
    private static Api emptyRealmApi;
    private static String xHospital;
    private static String yHospital;
    private static String nursing;
    private static String ward1;
    private static String surgery;

    @BeforeAll
    static void createTheOrganization() throws Exception {
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        String token = admin.tokenManager().getAccessTokenString();
        api = new Api(createRealm(admin), token);
        emptyRealmApi = new Api(createRealm(admin), token);
        assertEquals(201, api.postJson("/ref-items",
                "{\"kind\": \"UNIT_TYPE\", \"code\": \"hospital\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"病院\"}}}").statusCode());

        xHospital = createUnit("X病院", "えっくすびょういん", null, 1, "hospital");
        yHospital = createUnit("Y病院", "わいびょういん", null, 2, "hospital");
        nursing = createUnit("看護部", "かんごぶ", xHospital, 2, null);
        createUnit("診療部", "しんりょうぶ", xHospital, 1, null);
        ward1 = createUnit("1病棟", "いちびょうとう", nursing, 0, null);
        createUnit("2病棟", "にびょうとう", nursing, 0, null);
        surgery = createUnit("外科", "げか", yHospital, 0, null);

        // On 2027-04-01 ward 1 moves to the other hospital with a new name, and surgery ends.
        assertEquals(200, api.putWithVersion("/org-units/" + ward1 + "/parent",
                "{\"parentId\": \"" + yHospital + "\", \"validFrom\": \"2027-04-01\"}").statusCode());
        assertEquals(200, api.putWithVersion("/org-units/" + ward1,
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"東病棟\", \"phoneticName\": \"ひがしびょうとう\"}}, \"validFrom\": \"2027-04-01\"}").statusCode());
        assertEquals(200, api.putWithVersion("/org-units/" + surgery + "/end", "{\"validTo\": \"2027-04-01\"}").statusCode());
    }

    private static String createRealm(Keycloak admin) {
        var realm = new RealmRepresentation();
        realm.setRealm("org-tree-" + UUID.randomUUID());
        realm.setEnabled(true);
        TestRealm.withTimeZone(realm);
        TestRealm.createRealm(admin, realm);
        return realm.getRealm();
    }

    private static String createUnit(String name, String phoneticName, String parentId, int displayOrder,
            String unitType) throws Exception {
        String parent = parentId == null ? "" : ", \"parentId\": \"" + parentId + "\"";
        String type = unitType == null ? "" : ", \"unitType\": \"" + unitType + "\"";
        HttpResponse<String> response = api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"" + name + "\", \"phoneticName\": \"" + phoneticName + "\"}}, \"displayOrder\": "
                + displayOrder + parent + type
                + ", \"validFrom\": \"2026-04-01\"}");
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static List<String> namesOf(HttpResponse<String> response) throws Exception {
        assertEquals(200, response.statusCode(), response.body());
        return Api.namesOf(Api.jsonBody(response));
    }

    @Test
    void listsTheWholeTreeOnTwoDates() throws Exception {
        assertEquals(List.of("X病院", "診療部", "看護部", "1病棟", "2病棟", "Y病院", "外科"),
                Api.namesOf(api.unitsInTreeOrder("asOf=2027-03-31")));
        assertEquals(List.of("X病院", "診療部", "看護部", "2病棟", "Y病院", "東病棟"),
                Api.namesOf(api.unitsInTreeOrder("asOf=2027-04-01")));
        assertEquals(List.of("看護部", "1病棟"), namesOf(api.sendGet("/org-units/" + xHospital + "/subtree?asOf=2027-03-31&first=2&max=2")));
        assertEquals(List.of("Y病院"), namesOf(api.sendGet("/org-units?roots=true&asOf=2027-03-31&first=1")));
        assertEquals(List.of("X病院", "Y病院"), namesOf(api.sendGet("/org-units?roots=true&asOf=2027-03-31")));
        assertEquals(List.of(), namesOf(api.sendGet("/org-units?asOf=2026-03-31")));
        assertEquals(List.of(), namesOf(emptyRealmApi.sendGet("/org-units?asOf=2027-04-01")));
    }

    @Test
    void theDatabaseOrdersSiblingsAndPagesTheTree() throws Exception {
        TestRealm realm = TestRealm.newRealm("org-tree-order");
        String root = createUnitIn(realm, "Root", null, null, 0);
        createUnitIn(realm, "外科", "げか", root, 1);
        String internal = createUnitIn(realm, "内科", "ないか", root, 1);
        createUnitIn(realm, "眼科", "がんか", root, 1);
        createUnitIn(realm, "Zebra", null, root, 1);
        createUnitIn(realm, "Alpha", null, root, 1);
        createUnitIn(realm, "総務", "そうむ", root, 0);
        createUnitIn(realm, "第二内科", "だいにないか", internal, 2);
        createUnitIn(realm, "第一内科", "だいいちないか", internal, 1);
        createUnitIn(realm, "Other", null, null, 1);
        String on = "asOf=2026-04-01";

        List<String> children = List.of("総務", "眼科", "外科", "内科", "Alpha", "Zebra");
        assertEquals(children, namesOf(realm.api.sendGet("/org-units/" + root + "/children?" + on)));
        assertEquals(children.subList(2, 5), namesOf(realm.api.sendGet("/org-units/" + root + "/children?first=2&max=3&" + on)));
        assertEquals(List.of("Root", "Other"), namesOf(realm.api.sendGet("/org-units?roots=true&" + on)));
        // The list of every unit has the same order as siblings, at any depth.
        assertEquals(List.of("総務", "Root", "眼科", "外科", "第一内科", "内科", "Alpha", "Other", "Zebra", "第二内科"),
                namesOf(realm.api.sendGet("/org-units?" + on)));

        List<String> tree = List.of("Root", "総務", "眼科", "外科", "内科", "第一内科", "第二内科", "Alpha", "Zebra", "Other");
        assertEquals(tree, Api.namesOf(realm.api.unitsInTreeOrder(on)));
        List<String> paged = new ArrayList<>();
        for (int first = 0; first < 9; first += 3) {
            paged.addAll(namesOf(realm.api.sendGet("/org-units/" + root + "/subtree?first=" + first + "&max=3&" + on)));
        }
        assertEquals(tree.subList(0, 9), paged);
        assertEquals(tree.subList(0, 9), namesOf(realm.api.sendGet("/org-units/" + root + "/subtree?" + on)));
        assertEquals(tree.subList(4, 7), namesOf(realm.api.sendGet("/org-units/" + internal + "/subtree?" + on)));
        assertEquals(tree.subList(5, 7),
                namesOf(realm.api.sendGet("/org-units/" + root + "/subtree?first=5&max=2&" + on)));
        JsonNode second = Api.jsonBody(realm.api.sendGet("/org-units/" + root + "/subtree?first=5&max=1&" + on)).get(0);
        assertEquals(internal, second.get("parentId").asText());
        assertFalse(Api.jsonBody(realm.api.sendGet("/org-units/" + root + "/subtree?max=1&" + on)).get(0)
                .has("parentId"));
    }

    private static String createUnitIn(TestRealm realm, String name, String phoneticName, String parentId,
            int displayOrder) throws Exception {
        String phonetic = phoneticName == null ? "" : ", \"phoneticName\": \"" + phoneticName + "\"";
        String parent = parentId == null ? "" : ", \"parentId\": \"" + parentId + "\"";
        HttpResponse<String> response = realm.api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", "
                + "\"names\": {\"ja\": {\"name\": \"" + name + "\"" + phonetic + "}}" + parent
                + ", \"displayOrder\": " + displayOrder + ", \"validFrom\": \"2026-04-01\"}");
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    @Test
    void listsRootsWithTheirUnitType() throws Exception {
        JsonNode roots = Api.jsonBody(api.sendGet("/org-units?roots=true&asOf=2026-04-01"));

        assertEquals(List.of("X病院", "Y病院"), Api.namesOf(roots));
        assertEquals(List.of("hospital", "hospital"), roots.findValuesAsText("unitType"));
        assertFalse(roots.get(0).has("parentId"));
    }

    @Test
    void listsChildrenSubtreeAndPath() throws Exception {
        assertEquals(List.of("診療部", "看護部"),
                namesOf(api.sendGet("/org-units/" + xHospital + "/children?asOf=2026-04-01")));
        assertEquals(List.of("看護部", "1病棟", "2病棟"), namesOf(api.sendGet("/org-units/" + nursing + "/subtree?asOf=2027-03-31")));
        assertEquals(List.of("看護部", "2病棟"), namesOf(api.sendGet("/org-units/" + nursing + "/subtree?asOf=2027-04-01")));
        assertEquals(List.of("看護部"), namesOf(api.sendGet("/org-units/" + xHospital + "/children?asOf=2026-04-01&first=1&max=1")));
        assertEquals(List.of("1病棟"), namesOf(api.sendGet("/org-units/" + nursing + "/subtree?asOf=2027-03-31&first=1&max=1")));
        assertEquals(List.of("X病院", "看護部", "1病棟"),
                namesOf(api.sendGet("/org-units/" + ward1 + "/path?asOf=2027-03-31")));
        assertEquals(List.of("Y病院", "東病棟"), namesOf(api.sendGet("/org-units/" + ward1 + "/path?asOf=2027-04-01")));
        assertEquals(nursing, Api.jsonBody(api.sendGet("/org-units/" + nursing + "/subtree?asOf=2027-03-31")).get(1).get("parentId").asText());
    }

    @Test
    void readsTheHistoryOfAUnit() throws Exception {
        HttpResponse<String> response = api.sendGet("/org-units/" + ward1 + "/history");

        assertEquals(200, response.statusCode(), response.body());
        JsonNode history = Api.jsonBody(response);
        assertEquals(ward1, history.get("id").asText());
        assertEquals(List.of("1病棟", "東病棟"), Api.namesOf(history.get("versions")));
        assertEquals("2027-04-01", history.get("versions").get(0).get("validTo").asText());
        assertFalse(history.get("versions").get(1).has("validTo"));
        assertEquals(List.of(nursing, yHospital), history.get("parents").findValuesAsText("parentId"));
        assertEquals("2027-04-01", history.get("parents").get(0).get("validTo").asText());
        assertEquals("2027-04-01", history.get("parents").get(1).get("validFrom").asText());
    }

    @Test
    void rejectsReadsOfAUnitThatIsNotThere() throws Exception {
        for (String sub : List.of("children", "subtree", "path")) {
            assertEquals(404, api.sendGet("/org-units/" + surgery + "/" + sub + "?asOf=2027-04-01").statusCode());
            assertEquals(404, emptyRealmApi.sendGet("/org-units/" + xHospital + "/" + sub + "?asOf=2026-04-01").statusCode());
            assertEquals(400, api.sendGet("/org-units/" + xHospital + "/" + sub + "?asOf=nope").statusCode());
        }
        assertEquals(404, emptyRealmApi.sendGet("/org-units/" + xHospital + "/history").statusCode());
        assertEquals(400, api.sendGet("/org-units?asOf=nope").statusCode());
    }
}
