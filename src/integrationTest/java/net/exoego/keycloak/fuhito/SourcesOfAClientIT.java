package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.OAuth2Constants;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.KeycloakBuilder;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.ClientScopeRepresentation;
import org.keycloak.representations.idm.RealmRepresentation;
import org.keycloak.representations.idm.UserRepresentation;
import org.keycloak.representations.userprofile.config.UPConfig;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The systems that a client may write for. Each caller is a service account of a client of its own, with the role
 * to write.
 */
class SourcesOfAClientIT {

    private static final String MASTER = "master";
    private static final String MANAGEMENT = "realm-management";
    private static final String SECRET = "secret-of-the-client";
    private static final ObjectMapper JSON = new ObjectMapper();
    // A client of the master realm and a client of the realm with the same client ID.
    private static final String SHARED = "central-" + UUID.randomUUID();
    private static final List<Keycloak> LOGINS = new ArrayList<>();
    private static final List<String> MASTER_CLIENTS = new ArrayList<>();

    private static TestRealm realm;
    private static Api admin;
    private static Api hr;
    private static Api payroll;
    private static Api unset;
    private static Api bad;
    private static Api central;
    private static Api local;

    @BeforeAll
    static void createClients() {
        realm = TestRealm.create("sources", Map.of(
                "fuhito.sources.hr-system", "hr",
                "fuhito.sources.payroll-system", " payroll\timport ",
                "fuhito.sources.bad-setting", "hr,payroll",
                "fuhito.sources." + SHARED, "hr",
                "fuhito.masterSources." + SHARED, "sheet"));
        admin = realm.api;
        hr = caller(realm.name, realm.name, "hr-system", MANAGEMENT, "fuhito-manage");
        payroll = caller(realm.name, realm.name, "payroll-system", MANAGEMENT, "fuhito-manage");
        unset = caller(realm.name, realm.name, "no-setting", MANAGEMENT, "fuhito-manage");
        bad = caller(realm.name, realm.name, "bad-setting", MANAGEMENT, "fuhito-manage");
        local = caller(realm.name, realm.name, SHARED, MANAGEMENT, "fuhito-manage");
        central = caller(realm.name, MASTER, SHARED, realm.name + "-realm", "fuhito-manage");
    }

    @AfterAll
    static void removeClients() {
        LOGINS.forEach(Keycloak::close);
        Keycloak keycloak = KEYCLOAK.getKeycloakAdminClient();
        MASTER_CLIENTS.forEach(id -> keycloak.realm(MASTER).clients().get(id).remove());
        realm.remove();
    }

    /** Creates a client whose service account holds a role of an admin client, and logs it in. */
    private static Api caller(String target, String realmOfClient, String clientId, String adminClient,
            String role) {
        var ofRealm = KEYCLOAK.getKeycloakAdminClient().realm(realmOfClient);
        var client = new ClientRepresentation();
        client.setClientId(clientId);
        client.setSecret(SECRET);
        client.setPublicClient(false);
        client.setServiceAccountsEnabled(true);
        client.setStandardFlowEnabled(false);
        String id;
        try (Response response = ofRealm.clients().create(client)) {
            assertEquals(201, response.getStatus());
            id = CreatedResponseUtil.getCreatedId(response);
        }
        if (realmOfClient.equals(MASTER)) {
            MASTER_CLIENTS.add(id);
        }
        adminApiScope(realmOfClient).ifPresent(scope -> ofRealm.clients().get(id).addDefaultClientScope(scope));
        String account = ofRealm.clients().get(id).getServiceAccountUser().getId();
        String roles = ofRealm.clients().findByClientId(adminClient).getFirst().getId();
        ofRealm.users().get(account).roles().clientLevel(roles)
                .add(List.of(ofRealm.clients().get(roles).roles().get(role).toRepresentation()));
        return Api.withTokensOf(target, login(realmOfClient, clientId));
    }

    // Keycloak 26.8.2 takes only a token with this scope at its admin API, and a new client does not have it.
    // Keycloak 26.8.0 has no such scope.
    private static Optional<String> adminApiScope(String realmOfClient) {
        return KEYCLOAK.getKeycloakAdminClient().realm(realmOfClient).clientScopes().findAll().stream()
                .filter(scope -> scope.getName().equals("kc-admin-api"))
                .map(ClientScopeRepresentation::getId)
                .findFirst();
    }

    private static Keycloak login(String realmOfClient, String clientId) {
        Keycloak login = KeycloakBuilder.builder()
                .serverUrl(KEYCLOAK.getAuthServerUrl())
                .realm(realmOfClient)
                .clientId(clientId)
                .clientSecret(SECRET)
                .grantType(OAuth2Constants.CLIENT_CREDENTIALS)
                .build();
        LOGINS.add(login);
        return login;
    }

    private static String person(String name, String more) {
        return "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name + "\"}}" + more + "}";
    }

    private static String of(String source, String externalId) {
        return ", \"source\": \"" + source + "\""
                + (externalId == null ? "" : ", \"externalId\": \"" + externalId + "\"");
    }

    private static String created(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.json(response).get("id").asText();
    }

    private static JsonNode ok(HttpResponse<String> response) throws Exception {
        assertEquals(200, response.statusCode(), response.body());
        return Api.json(response);
    }

    // The system, the client, and the setting that a refused write names.
    private static List<String> refused(HttpResponse<String> response) throws Exception {
        assertEquals(403, response.statusCode(), response.body());
        JsonNode error = Api.json(response);
        assertEquals("source.not_allowed", error.get("error").asText(), response.body());
        JsonNode params = error.get("params");
        return List.of(params.get("source").asText(), params.get("client").asText(), params.get("setting").asText());
    }

    private static int lookup(String type, String source, String externalId) throws Exception {
        return admin.get("/external-ids/lookup?resourceType=" + type + "&source=" + source + "&externalId="
                + externalId).statusCode();
    }

    private static String externalId(String type, String id, String source, String externalId) {
        return "{\"resourceType\": \"" + type + "\", \"resourceId\": \"" + id + "\", \"source\": \"" + source
                + "\", \"externalId\": " + (externalId == null ? "null" : "\"" + externalId + "\"") + "}";
    }

    private static HttpResponse<String> load(Api api, String lists) throws Exception {
        return api.post("/imports", "{\"effectiveDate\": \"2026-04-01\", " + lists + "}");
    }

    private static HttpResponse<String> loadCsv(Api api, String query, String csv) throws Exception {
        return api.postBytes("/imports/csv/people?effectiveDate=2026-04-01" + query, "text/csv; charset=UTF-8",
                csv.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void aClientWritesForTheSystemsThatItsSettingLists() throws Exception {
        created(hr.post("/people", person("山田", of("hr", "S-1"))));
        created(hr.post("/people", person("佐藤", of("hr", null))));
        created(payroll.post("/people", person("鈴木", of("payroll", "S-1"))));
        created(payroll.post("/people", person("高橋", of("import", "S-1"))));

        assertEquals(List.of("payroll", "hr-system", "fuhito.sources.hr-system"),
                refused(hr.post("/people", person("田中", of("payroll", "S-2")))));
        assertEquals(List.of("payroll", "hr-system", "fuhito.sources.hr-system"),
                refused(hr.post("/people", person("田中", of("payroll", null)))));
        assertEquals(List.of("hr", "payroll-system", "fuhito.sources.payroll-system"),
                refused(payroll.post("/people", person("田中", of("hr", "S-2")))));
        assertEquals(404, lookup("PERSON", "payroll", "S-2"));
        assertEquals(404, lookup("PERSON", "hr", "S-2"));

        // The kinds that keep no system take one only with an ID.
        created(hr.post("/hierarchies", "{\"code\": \"project\", \"name\": \"Project\"" + of("hr", "H-1") + "}"));
        assertEquals(List.of("payroll", "hr-system", "fuhito.sources.hr-system"), refused(hr.post("/hierarchies",
                "{\"code\": \"matrix\", \"name\": \"Matrix\"" + of("payroll", "H-2") + "}")));
        assertEquals(List.of("payroll", "hr-system", "fuhito.sources.hr-system"), refused(hr.post("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"経理部\"}}, "
                        + "\"validFrom\": \"2026-04-01\"" + of("payroll", "U-1") + "}")));
    }

    @Test
    void aClientWithNoSettingWritesForNoSystem() throws Exception {
        assertEquals(List.of("hr", "no-setting", "fuhito.sources.no-setting"),
                refused(unset.post("/people", person("山田", of("hr", "N-1")))));
        // A document that names no system has "import".
        assertEquals(List.of("import", "no-setting", "fuhito.sources.no-setting"), refused(load(unset,
                "\"people\": [" + person("山田", ", \"externalId\": \"N-1\"") + "]")));
        assertEquals(List.of("import", "no-setting", "fuhito.sources.no-setting"),
                refused(loadCsv(unset, "", "externalId,primaryLanguage,name\nN-1,ja,山田\n")));
        assertEquals(404, lookup("PERSON", "import", "N-1"));

        // A write that names no system needs none.
        String id = created(unset.post("/people", person("佐藤", "")));
        ok(unset.putWithVersion("/people/" + id, person("佐藤 花子", "")));
        ok(load(unset, "\"people\": [{\"id\": \"" + id + "\", \"names\": {\"ja\": {\"name\": \"佐藤 はな\"}}}]"));

        // The removal of a person takes the IDs of the person with it.
        String gone = created(admin.post("/people", person("鈴木", of("hr", "N-2"))));
        assertEquals(204, unset.deleteWithVersion("/people/" + gone).statusCode());
        assertEquals(404, lookup("PERSON", "hr", "N-2"));
    }

    @Test
    void theAdminApiTakesNoTokenOfAClientWithoutItsScope() throws Exception {
        Optional<String> scope = adminApiScope(realm.name);
        assumeTrue(scope.isPresent(), "this Keycloak has no client scope for its admin API");
        Api scoped = caller(realm.name, realm.name, "with-scope", MANAGEMENT, "fuhito-manage");
        var ofRealm = KEYCLOAK.getKeycloakAdminClient().realm(realm.name);
        String id = ofRealm.clients().findByClientId("with-scope").getFirst().getId();
        assertEquals(200, scoped.get("/people").statusCode());

        ofRealm.clients().get(id).removeDefaultClientScope(scope.get());
        Keycloak login = login(realm.name, "with-scope");

        assertEquals(401, Api.withTokensOf(realm.name, login).get("/people").statusCode());
    }

    @Test
    void noClientMovesOrRemovesAnIdOfASystemThatItMayNotWriteFor() throws Exception {
        String taro = created(admin.post("/people", person("山田", of("hr", "M-1"))));
        String jiro = created(admin.post("/people", person("佐藤", "")));
        List<String> hrOfPayroll = List.of("hr", "payroll-system", "fuhito.sources.payroll-system");

        assertEquals(hrOfPayroll, refused(payroll.putWithVersion("/external-ids",
                externalId("PERSON", taro, "hr", "M-2"))));
        assertEquals(hrOfPayroll, refused(payroll.putWithVersion("/external-ids",
                externalId("PERSON", jiro, "hr", "M-9"))));
        // The caller learns that it may not write before it learns that the ID names another person.
        assertEquals(hrOfPayroll, refused(payroll.putWithVersion("/external-ids",
                externalId("PERSON", jiro, "hr", "M-1"))));
        assertEquals(hrOfPayroll, refused(payroll.deleteWithVersion(
                "/external-ids?resourceType=PERSON&resourceId=" + taro + "&source=hr")));
        assertEquals(hrOfPayroll, refused(payroll.putWithVersion("/people/" + taro,
                person("山田", of("hr", "M-2")))));
        assertEquals(hrOfPayroll, refused(payroll.putWithVersion("/people/" + jiro,
                person("佐藤", of("hr", "M-9")))));
        assertEquals(hrOfPayroll, refused(load(payroll, "\"externalIds\": ["
                + externalId("PERSON", taro, "hr", null) + "]")));
        assertEquals(hrOfPayroll, refused(load(payroll, "\"externalIds\": ["
                + externalId("PERSON", jiro, "hr", "M-9") + "]")));
        assertEquals(hrOfPayroll, refused(load(payroll, "\"source\": \"hr\", \"people\": ["
                + "{\"externalId\": \"M-1\", \"names\": {\"ja\": {\"name\": \"山田 太郎\"}}}]")));
        assertEquals(taro, ok(admin.get("/external-ids/lookup?resourceType=PERSON&source=hr&externalId=M-1"))
                .get("resourceId").asText());
        assertEquals(404, lookup("PERSON", "hr", "M-2"));
        assertEquals(404, lookup("PERSON", "hr", "M-9"));
        assertEquals("山田", ok(admin.get("/people/" + taro)).get("names").get("ja").get("name").asText());

        // Each client gives and removes the ID of its own system.
        ok(payroll.putWithVersion("/external-ids", externalId("PERSON", taro, "payroll", "PAY-1")));
        assertEquals(List.of("payroll", "hr-system", "fuhito.sources.hr-system"), refused(hr.deleteWithVersion(
                "/external-ids?resourceType=PERSON&resourceId=" + taro + "&source=payroll")));
        assertEquals(204, payroll.deleteWithVersion("/external-ids?resourceType=PERSON&resourceId=" + taro
                + "&source=payroll").statusCode());
        ok(hr.putWithVersion("/external-ids", externalId("PERSON", taro, "hr", "M-3")));
        assertEquals(204, hr.deleteWithVersion("/external-ids?resourceType=PERSON&resourceId=" + taro
                + "&source=hr").statusCode());
    }

    @Test
    void aWriteThatGivesWhatIsStoredUsesNoSystem() throws Exception {
        String id = created(admin.post("/people", person("山田", of("hr", "R-1"))));

        // The body of a read, with another name.
        ObjectNode read = (ObjectNode) ok(unset.get("/people/" + id));
        ((ObjectNode) read.get("names").get("ja")).put("name", "山田 太郎");
        assertEquals("山田 太郎", ok(unset.put("/people/" + id, JSON.writeValueAsString(read))).get("names").get("ja")
                .get("name").asText());
        ok(unset.putWithVersion("/people/" + id, person("山田 次郎", of("hr", "R-1"))));
        ok(unset.putWithVersion("/people/" + id, person("山田 三郎", of("hr", null))));
        ok(unset.putWithVersion("/external-ids", externalId("PERSON", id, "hr", "R-1")));

        // A row with the ID of its person, with and without the stored system and ID.
        JsonNode byId = ok(load(unset, "\"people\": [{\"id\": \"" + id + "\", \"source\": \"hr\", "
                + "\"externalId\": \"R-1\", \"names\": {\"ja\": {\"name\": \"山田 四郎\"}}}], \"externalIds\": ["
                + externalId("PERSON", id, "hr", "R-1") + ", " + externalId("PERSON", id, "payroll", null) + "]"));
        assertEquals(1, byId.get("counts").get("people").get("changed").asInt(), byId.toString());
        assertEquals(2, byId.get("counts").get("externalIds").get("unchanged").asInt(), byId.toString());
        ok(load(unset, "\"people\": [{\"id\": \"" + id + "\", \"names\": {\"ja\": {\"name\": \"山田 五郎\"}}}]"));

        // The file of an export, as it is and with another name.
        String csv = unset.get("/imports/csv/people").body();
        ok(loadCsv(unset, "", csv));
        JsonNode renamed = ok(loadCsv(unset, "", csv.replace("山田 五郎", "山田 六郎")));
        assertEquals(1, renamed.get("counts").get("people").get("changed").asInt(), renamed.toString());
        assertEquals("山田 六郎", ok(admin.get("/people/" + id)).get("names").get("ja").get("name").asText());
    }

    @Test
    void anImportAsksForTheSystemOfEachRowThatUsesIt() throws Exception {
        ok(load(hr, "\"source\": \"hr\", \"people\": [" + person("山田", ", \"externalId\": \"I-1\"") + "]"));
        ok(loadCsv(hr, "&source=hr", "externalId,primaryLanguage,name\nI-2,ja,佐藤\n"));
        List<String> payrollOfHr = List.of("payroll", "hr-system", "fuhito.sources.hr-system");

        // One row that the client may not write stops the document, and nothing of it is stored.
        assertEquals(payrollOfHr, refused(load(hr, "\"source\": \"hr\", \"people\": ["
                + person("鈴木", ", \"externalId\": \"I-3\"") + ", "
                + person("高橋", ", \"externalId\": \"I-4\", \"source\": \"payroll\"") + "]")));
        assertEquals(404, lookup("PERSON", "hr", "I-3"));
        assertEquals(payrollOfHr, refused(load(hr, "\"dryRun\": true, \"source\": \"payroll\", \"people\": ["
                + person("鈴木", ", \"externalId\": \"I-3\"") + "]")));
        assertEquals(payrollOfHr, refused(loadCsv(hr, "&source=payroll",
                "externalId,primaryLanguage,name\nI-3,ja,鈴木\n")));
        assertEquals(payrollOfHr, refused(loadCsv(hr, "&source=hr",
                "externalId,source,primaryLanguage,name\nI-3,payroll,ja,鈴木\n")));

        // A row with the ID of its unit that names the parent by an ID of a system.
        String parent = created(admin.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"本部\"}}, \"validFrom\": \"2026-04-01\"" + of("payroll", "I-P") + "}"));
        String child = created(admin.post("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"経理部\"}}, \"validFrom\": \"2026-04-01\"}"));
        assertEquals(payrollOfHr, refused(load(hr, "\"orgUnits\": [{\"id\": \"" + child
                + "\", \"source\": \"payroll\", \"parentExternalId\": \"I-P\"}]")));
        JsonNode moved = ok(load(hr, "\"orgUnits\": [{\"id\": \"" + child + "\", \"parentId\": \"" + parent
                + "\"}]"));
        assertEquals(1, moved.get("counts").get("orgUnits").get("changed").asInt(), moved.toString());
    }

    @Test
    void aClientOfTheMasterRealmHasASettingOfItsOwn() throws Exception {
        created(central.post("/people", person("山田", of("sheet", "C-1"))));
        created(local.post("/people", person("佐藤", of("hr", "C-1"))));

        assertEquals(List.of("hr", SHARED, "fuhito.masterSources." + SHARED),
                refused(central.post("/people", person("鈴木", of("hr", "C-2")))));
        assertEquals(List.of("sheet", SHARED, "fuhito.sources." + SHARED),
                refused(local.post("/people", person("鈴木", of("sheet", "C-2")))));
    }

    @Test
    void aBadSettingFailsOnlyAWriteThatUsesASystem() throws Exception {
        HttpResponse<String> response = bad.post("/people", person("山田", of("hr", "B-1")));

        assertEquals(409, response.statusCode(), response.body());
        JsonNode error = Api.json(response);
        assertEquals("source.setting_invalid", error.get("error").asText());
        assertEquals("fuhito.sources.bad-setting", error.get("params").get("setting").asText());
        assertEquals("hr,payroll", error.get("params").get("value").asText());
        assertEquals(404, lookup("PERSON", "hr", "B-1"));
        created(bad.post("/people", person("佐藤", "")));
        assertEquals(200, bad.get("/people").statusCode());
    }

    @Test
    void aChangeOfTheSettingHoldsFromTheNextRequest() throws Exception {
        Api late = caller(realm.name, realm.name, "late-setting", MANAGEMENT, "fuhito-manage");
        assertEquals(List.of("hr", "late-setting", "fuhito.sources.late-setting"),
                refused(late.post("/people", person("山田", of("hr", "L-1")))));

        var ofRealm = KEYCLOAK.getKeycloakAdminClient().realm(realm.name);
        RealmRepresentation settings = ofRealm.toRepresentation();
        Map<String, String> attributes = new HashMap<>(settings.getAttributes());
        attributes.put("fuhito.sources.late-setting", "hr");
        settings.setAttributes(attributes);
        ofRealm.update(settings);

        created(late.post("/people", person("山田", of("hr", "L-1"))));
    }

    @Test
    void aRestoreAndTheSyncFromUserAttributesAskForNoSystem() throws Exception {
        TestRealm other = TestRealm.withEmployer("sources-other", Map.of("fuhito.sync.enabled", "true"));
        try {
            var ofRealm = KEYCLOAK.getKeycloakAdminClient().realm(other.name);
            // Without this, the user profile of Keycloak drops attributes that it does not know.
            UPConfig profile = ofRealm.users().userProfile().getConfiguration();
            profile.setUnmanagedAttributePolicy(UPConfig.UnmanagedAttributePolicy.ADMIN_EDIT);
            ofRealm.users().userProfile().update(profile);
            created(other.api.post("/org-units", "{\"code\": \"naika\", \"primaryLanguage\": \"ja\", \"names\": "
                    + "{\"ja\": {\"name\": \"内科\"}}, \"validFrom\": \"2020-04-01\"" + of("hr", "U-1") + "}"));
            var user = new UserRepresentation();
            user.setUsername("alice");
            user.setEnabled(true);
            user.singleAttribute("department", "naika");
            String alice;
            try (Response response = ofRealm.users().create(user)) {
                alice = CreatedResponseUtil.getCreatedId(response);
            }
            Api restorer = caller(other.name, other.name, "restorer", MANAGEMENT, "fuhito-restore");

            JsonNode run = ok(restorer.post("/attribute-sync/run", ""));
            assertEquals(1, run.get("periodsOfServiceStarted").asInt(), run.toString());
            String assignment = ok(restorer.get("/users/" + alice + "/assignments")).get(0).get("assignmentId")
                    .asText();
            assertEquals("scim", ok(restorer.get("/assignments/" + assignment)).get("source").asText());
            assertEquals(List.of("scim", "restorer", "fuhito.sources.restorer"),
                    refused(restorer.post("/people", person("山田", of("scim", null)))));

            ObjectNode export = RealmExportIT.export(other.api);
            HttpResponse<String> restored = restorer.post("/restore?replace=true", JSON.writeValueAsString(export));
            assertEquals(200, restored.statusCode(), restored.body());
            assertEquals(200, other.api.get("/external-ids/lookup?resourceType=ORG_UNIT&source=hr&externalId=U-1")
                    .statusCode());
        } finally {
            other.remove();
        }
    }
}
