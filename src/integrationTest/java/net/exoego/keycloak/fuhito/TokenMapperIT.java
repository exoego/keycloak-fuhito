package net.exoego.keycloak.fuhito;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.OrganizationDomainRepresentation;
import org.keycloak.representations.idm.OrganizationRepresentation;
import org.keycloak.representations.idm.ProtocolMapperRepresentation;
import org.keycloak.representations.idm.RealmRepresentation;
import org.keycloak.representations.idm.UserRepresentation;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.runSql;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waiterOf;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.waitingFor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenMapperIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PASSWORD = "token-mapper-password";

    private static Keycloak admin;
    private static String realm;
    private static Api api;

    @BeforeAll
    static void createARealmWithAClientThatHasTheMapper() {
        admin = KEYCLOAK.getKeycloakAdminClient();
        var realmRepresentation = new RealmRepresentation();
        realm = "token-mapper-" + UUID.randomUUID();
        realmRepresentation.setRealm(realm);
        realmRepresentation.setEnabled(true);
        // A token gives the names of units in the language of the user, else of the realm.
        realmRepresentation.setInternationalizationEnabled(true);
        realmRepresentation.setSupportedLocales(Set.of("ja", "en"));
        realmRepresentation.setDefaultLocale("ja");
        realmRepresentation.setOrganizationsEnabled(true);
        TestRealm.withTimeZone(realmRepresentation);
        TestRealm.createRealm(admin, realmRepresentation);
        api = new Api(realm, admin.tokenManager().getAccessTokenString());
        TestRealm.legalEntity(api, "法人");

        var mapper = new ProtocolMapperRepresentation();
        mapper.setName("org assignments");
        mapper.setProtocol("openid-connect");
        mapper.setProtocolMapper("fuhito-assignments-mapper");
        mapper.setConfig(Map.of("claim.name", "org", "access.token.claim", "true", "id.token.claim", "true",
                "userinfo.token.claim", "true", "fuhito.include.staffNumber", "true", "fuhito.include.status",
                "true"));
        // A mapper with no claim name uses the default name.
        var unnamed = new ProtocolMapperRepresentation();
        unnamed.setName("org assignments with the default name");
        unnamed.setProtocol("openid-connect");
        unnamed.setProtocolMapper("fuhito-assignments-mapper");
        unnamed.setConfig(Map.of("access.token.claim", "true"));
        // A claim name of only spaces counts as none.
        var blank = new ProtocolMapperRepresentation();
        blank.setName("org assignments with a blank name");
        blank.setProtocol("openid-connect");
        blank.setProtocolMapper("fuhito-assignments-mapper");
        blank.setConfig(Map.of("claim.name", "  ", "id.token.claim", "true"));
        var client = new ClientRepresentation();
        client.setClientId("app");
        client.setPublicClient(true);
        client.setDirectAccessGrantsEnabled(true);
        client.setProtocolMappers(List.of(mapper, unnamed, blank));
        admin.realm(realm).clients().create(client).close();
        // This client reads the assignments once for each login.
        client.setClientId("one-read");
        client.setProtocolMappers(List.of(unnamed));
        admin.realm(realm).clients().create(client).close();
    }

    private static String createUser(String username) {
        return createUser(username, null);
    }

    private static String createUser(String username, String locale) {
        var credential = new CredentialRepresentation();
        credential.setType(CredentialRepresentation.PASSWORD);
        credential.setValue(PASSWORD);
        credential.setTemporary(false);
        var user = new UserRepresentation();
        user.setUsername(username);
        user.setEmail(username + "@example.com");
        user.setEmailVerified(true);
        user.setFirstName("Test");
        user.setLastName("User");
        user.setEnabled(true);
        user.setCredentials(List.of(credential));
        if (locale != null) {
            user.setAttributes(Map.of("locale", List.of(locale)));
        }
        try (Response response = admin.realm(realm).users().create(user)) {
            assertEquals(201, response.getStatus());
            return CreatedResponseUtil.getCreatedId(response);
        }
    }

    private static JsonNode tokensOf(String username) throws Exception {
        return tokensOf("app", username);
    }

    private static JsonNode tokensOf(String client, String username) throws Exception {
        String form = "grant_type=password&client_id=" + client + "&scope=openid&username=" + username + "&password="
                + PASSWORD;
        HttpResponse<String> response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                        URI.create(KEYCLOAK.getAuthServerUrl() + "/realms/" + realm + "/protocol/openid-connect/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response.body());
        return JSON.readTree(response.body());
    }

    private static JsonNode claimsOf(String jwt) throws Exception {
        return JSON.readTree(new String(Base64.getUrlDecoder().decode(jwt.split("\\.", -1)[1]), StandardCharsets.UTF_8));
    }

    private static JsonNode userInfo(String token) throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(
                        KEYCLOAK.getAuthServerUrl() + "/realms/" + realm + "/protocol/openid-connect/userinfo"))
                .header("Authorization", "Bearer " + token)
                .build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response.body());
        return JSON.readTree(response.body());
    }

    private static ProtocolMapperRepresentation mapperEverywhere(String maxBytes) {
        var mapper = new ProtocolMapperRepresentation();
        mapper.setName("org assignments everywhere");
        mapper.setProtocol("openid-connect");
        mapper.setProtocolMapper("fuhito-assignments-mapper");
        var config = new HashMap<>(Map.of("access.token.claim", "true", "id.token.claim", "true",
                "userinfo.token.claim", "true"));
        if (maxBytes != null) {
            config.put("fuhito.max.bytes", maxBytes);
        }
        mapper.setConfig(config);
        return mapper;
    }

    private static String createClient(String clientId, ProtocolMapperRepresentation... mappers) {
        var client = new ClientRepresentation();
        client.setClientId(clientId);
        client.setPublicClient(true);
        client.setDirectAccessGrantsEnabled(true);
        client.setProtocolMappers(List.of(mappers));
        try (Response response = admin.realm(realm).clients().create(client)) {
            return CreatedResponseUtil.getCreatedId(response);
        }
    }

    private static void assignToNewUnit(String periodOfService, String unitName) throws Exception {
        String unit = createAt("/org-units",
                "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + unitName
                + "\"}}, \"validFrom\": \"2020-04-01\"}");
        createAt("/assignments", "{\"periodOfServiceId\": \"" + periodOfService + "\", \"orgUnitId\": \"" + unit
                + "\", \"validFrom\": \"2020-04-01\"}");
    }

    private static String createAt(String path, String body) throws Exception {
        HttpResponse<String> response = api.postJson(path, body);
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    @Test
    void theTokenHasTheAssignmentsThatHoldToday() throws Exception {
        String physician = createUser("physician");
        String hospital = createAt("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"X病院\"}}, \"code\": \"x-hospital\", \"validFrom\": \"2020-04-01\"}");
        String medicine = createAt("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"内科\"}}, \"parentId\": \"" + hospital + "\", \"validFrom\": \"2020-04-01\"}");
        String committee = createAt("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"医療安全委員会\"}}, \"parentId\": \"" + hospital + "\", \"validFrom\": \"2020-04-01\"}");
        String ended = createAt("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"旧部署\"}}, \"parentId\": \"" + hospital + "\", \"validFrom\": \"2020-04-01\"}");
        assertEquals(201, api.postJson("/ref-items", "{\"kind\": \"OCCUPATION\", \"code\": \"physician\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"医師\"}}}").statusCode());
        assertEquals(201, api.postJson("/ref-items", "{\"kind\": \"JOB_TITLE\", \"code\": \"chair\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"委員長\"}}}").statusCode());
        String periodOfService = createAt("/periods-of-service", "{\"userId\": \"" + physician
                + "\", \"validFrom\": \"2020-04-01\", \"staffNumber\": \"D-1\"}");
        String start = "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"validFrom\": \"2020-04-01\", \"orgUnitId\": \"";
        createAt("/assignments", start + committee + "\", \"jobTitle\": \"chair\", \"head\": true}");
        createAt("/assignments", start + medicine + "\", \"occupation\": \"physician\", \"primary\": true}");
        createAt("/assignments", start + ended + "\", \"validTo\": \"2021-04-01\"}");

        JsonNode tokens = tokensOf("physician");

        JsonNode org = claimsOf(tokens.get("access_token").asText()).get("org");
        assertEquals(2, org.size());
        JsonNode primary = org.get(0);
        assertEquals(medicine, primary.get("orgUnitId").asText());
        assertEquals("内科", primary.get("orgUnitName").asText());
        assertEquals(List.of("X病院", "内科"), primary.get("orgUnitPath").findValuesAsText("name"));
        assertEquals(hospital, primary.get("orgUnitPath").get(0).get("id").asText());
        assertEquals("physician", primary.get("occupation").asText());
        assertTrue(primary.get("primary").asBoolean());
        assertFalse(primary.get("head").asBoolean());
        assertEquals("D-1", primary.get("staffNumber").asText());
        assertEquals("ACTIVE", primary.get("status").asText());
        assertFalse(primary.has("jobTitle"));
        assertFalse(primary.has("effectiveWorkLocation"));
        assertFalse(primary.has("effectiveCostCenter"));
        JsonNode chair = org.get(1);
        assertEquals(committee, chair.get("orgUnitId").asText());
        assertEquals("chair", chair.get("jobTitle").asText());
        assertTrue(chair.get("head").asBoolean());
        assertEquals(org, claimsOf(tokens.get("id_token").asText()).get("org"));
        // A mapper that does not ask for them leaves the staff number and the status out.
        JsonNode plain = claimsOf(tokens.get("access_token").asText()).get("assignments");
        assertEquals(org.findValuesAsText("assignmentId"), plain.findValuesAsText("assignmentId"));
        assertEquals(List.of(), plain.findValuesAsText("staffNumber"));
        assertEquals(List.of(), plain.findValuesAsText("status"));
        assertEquals("physician", plain.get(0).get("occupation").asText());
        assertEquals(plain, claimsOf(tokens.get("id_token").asText()).get("assignments"));
    }

    @Test
    void theNamesOfTheUnitsAreInTheLanguageOfTheUser() throws Exception {
        String hospital = createAt("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": "
                + "\"Y病院\"}, \"en\": {\"name\": \"Y Hospital\"}}, \"validFrom\": \"2020-04-01\"}");
        String ward = createAt("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"東病棟\"}, "
                + "\"en\": {\"name\": \"East Ward\"}}, \"parentId\": \"" + hospital
                + "\", \"validFrom\": \"2020-04-01\"}");
        for (String[] user : new String[][] {{"english-nurse", "en"}, {"japanese-nurse", null}}) {
            String periodOfService = createAt("/periods-of-service", "{\"userId\": \"" + createUser(user[0], user[1])
                    + "\", \"validFrom\": \"2020-04-01\"}");
            createAt("/assignments", "{\"periodOfServiceId\": \"" + periodOfService + "\", \"orgUnitId\": \"" + ward
                    + "\", \"primary\": true, \"validFrom\": \"2020-04-01\"}");
        }

        JsonNode english = claimsOf(tokensOf("english-nurse").get("access_token").asText()).get("org").get(0);
        JsonNode japanese = claimsOf(tokensOf("japanese-nurse").get("access_token").asText()).get("org").get(0);

        // The language of the user matches a key.
        assertEquals("East Ward", english.get("orgUnitName").asText());
        assertEquals(List.of("Y Hospital", "East Ward"), english.get("orgUnitPath").findValuesAsText("name"));
        // A user who picked no language gets the default language of the realm.
        assertEquals("東病棟", japanese.get("orgUnitName").asText());
        assertEquals(List.of("Y病院", "東病棟"), japanese.get("orgUnitPath").findValuesAsText("name"));
    }

    @Test
    void eachEntryHasTheWorkLocationAndTheCostCenterThatApply() throws Exception {
        String commuter = createUser("commuter");
        for (String[] item : new String[][] {{"WORK_LOCATION", "main-site"}, {"COST_CENTER", "cc-admin"},
                {"COST_CENTER", "cc-care"}}) {
            createAt("/ref-items", "{\"kind\": \"" + item[0] + "\", \"code\": \"" + item[1] + "\", "
                    + "\"primaryLanguage\": \"en\", \"names\": {\"en\": {\"name\": \"" + item[1] + "\"}}}");
        }
        String clinic = createAt("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Zクリニック\"}}, \"workLocation\": \"main-site\", "
                + "\"costCenter\": \"cc-admin\", \"validFrom\": \"2020-04-01\"}");
        String care = createAt("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"外来\"}}, \"parentId\": \"" + clinic + "\", "
                + "\"costCenter\": \"cc-care\", \"validFrom\": \"2020-04-01\"}");
        String elsewhere = createAt("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"別の組織\"}}, \"validFrom\": \"2020-04-01\"}");
        String periodOfService = createAt("/periods-of-service", "{\"userId\": \"" + commuter
                + "\", \"validFrom\": \"2020-04-01\"}");
        String start = "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"validFrom\": \"2020-04-01\", \"orgUnitId\": \"";
        String primary = createAt("/assignments", start + care + "\", \"primary\": true}");
        String other = createAt("/assignments", start + elsewhere + "\", \"costCenter\": \"cc-admin\"}");

        JsonNode entries = claimsOf(tokensOf("commuter").get("access_token").asText()).get("assignments");

        // The work location comes from the clinic above, and the cost center from the unit itself.
        assertEquals(List.of(primary, other), entries.findValuesAsText("assignmentId"));
        assertEquals("main-site", entries.get(0).get("effectiveWorkLocation").asText());
        assertEquals("cc-care", entries.get(0).get("effectiveCostCenter").asText());
        // A value of the assignment applies, and a field with no value is left out.
        assertEquals("cc-admin", entries.get(1).get("effectiveCostCenter").asText());
        assertFalse(entries.get(1).has("effectiveWorkLocation"));
        assertFalse(entries.get(1).has("workLocation"));
    }

    private static String linkedOrganization(String alias, String unit) throws Exception {
        var organization = new OrganizationRepresentation();
        organization.setName(alias);
        organization.setAlias(alias);
        organization.addDomain(new OrganizationDomainRepresentation(alias + ".example.com"));
        try (Response response = admin.realm(realm).organizations().create(organization)) {
            assertEquals(201, response.getStatus());
            String id = CreatedResponseUtil.getCreatedId(response);
            HttpResponse<String> linked = api.putWithVersion("/org-units/" + unit + "/organization",
                    "{\"organizationId\": \"" + id + "\"}");
            assertTrue(linked.statusCode() < 300, linked.body());
            return id;
        }
    }

    @Test
    void eachEntryHasTheOrganizationOfTheNearestUnitThatLinksOne() throws Exception {
        String unit = "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"%s\"}}, "
                + "\"validFrom\": \"2020-04-01\"%s}";
        String below = ", \"parentId\": \"%s\"";
        String hospital = createAt("/org-units", unit.formatted("Z病院", ""));
        String nursing = createAt("/org-units", unit.formatted("看護部", below.formatted(hospital)));
        String clinic = createAt("/org-units", unit.formatted("分院", below.formatted(hospital)));
        String alone = createAt("/org-units", unit.formatted("組合", ""));
        linkedOrganization("z-hospital", hospital);
        String ofClinic = linkedOrganization("z-clinic", clinic);
        String periodOfService = createAt("/periods-of-service", "{\"userId\": \"" + createUser("two-sites")
                + "\", \"validFrom\": \"2020-04-01\"}");
        for (String place : List.of(nursing, clinic, alone)) {
            createAt("/assignments", "{\"periodOfServiceId\": \"" + periodOfService + "\", \"orgUnitId\": \"" + place
                    + "\", \"validFrom\": \"2020-04-01\"}");
        }

        assertEquals(Map.of("看護部", "z-hospital", "分院", "z-clinic", "組合", "none"), organizationsOf("two-sites"));

        // The link goes with the organization, and the unit above still has one.
        admin.realm(realm).organizations().get(ofClinic).delete().close();
        assertEquals(Map.of("看護部", "z-hospital", "分院", "z-hospital", "組合", "none"), organizationsOf("two-sites"));
    }

    private static Map<String, String> organizationsOf(String username) throws Exception {
        Map<String, String> aliases = new HashMap<>();
        for (JsonNode entry : claimsOf(tokensOf(username).get("access_token").asText()).get("org")) {
            aliases.put(entry.get("orgUnitName").asText(), entry.path("organization").asText("none"));
        }
        return aliases;
    }

    @Test
    void aUserWithNoAssignmentGetsAnEmptyList() throws Exception {
        createUser("newcomer");

        JsonNode org = claimsOf(tokensOf("newcomer").get("access_token").asText()).get("org");

        assertTrue(org.isArray());
        assertEquals(0, org.size());
    }

    @Test
    void aLoginGoesOnWithoutTheClaimWhenTheReadFails() throws Exception {
        String user = createUser("unlucky");
        createAt("/periods-of-service", "{\"userId\": \"" + user + "\", \"validFrom\": \"2020-04-01\"}");

        JsonNode tokens;
        try (Connection holder = KeycloakEnvironment.openConnection()) {
            holder.setAutoCommit(false);
            try (Statement lock = holder.createStatement()) {
                lock.execute("lock table fuhito_assignment in access exclusive mode");
            }
            CompletableFuture<JsonNode> login = waitingFor(holder, () -> tokensOf("one-read", "unlucky"));
            assertEquals("true", runSql("select pg_cancel_backend(" + waiterOf(holder) + ")"));
            tokens = login.get(60, TimeUnit.SECONDS);
            holder.rollback();
        }

        String token = tokens.get("access_token").asText();
        assertFalse(claimsOf(token).has("assignments"));
        assertTrue(KEYCLOAK.getLogs().contains("A token of the user with the ID " + user
                + " has no claim assignments, because the read of the assignments failed."));
        // Keycloak takes the token only when it stored the session of the login.
        userInfo(token);
        assertTrue(claimsOf(tokensOf("one-read", "unlucky").get("access_token").asText()).has("assignments"));
    }

    @Test
    void aTokenHasNoClaimOverTheLimitAndTheUserInfoStillHasIt() throws Exception {
        String user = createUser("limited");
        assignToNewUnit(createAt("/periods-of-service",
                "{\"userId\": \"" + user + "\", \"validFrom\": \"2020-04-01\"}"), "上限の部署");
        JsonNode claim = claimsOf(tokensOf("one-read", "limited").get("access_token").asText()).get("assignments");
        assertEquals(1, claim.size());
        int bytes = JSON.writeValueAsBytes(claim).length;
        createClient("just-fits", mapperEverywhere(String.valueOf(bytes)));
        createClient("one-byte-over", mapperEverywhere(String.valueOf(bytes - 1)));

        JsonNode fits = tokensOf("just-fits", "limited");
        JsonNode over = tokensOf("one-byte-over", "limited");

        assertEquals(claim, claimsOf(fits.get("access_token").asText()).get("assignments"));
        assertEquals(claim, claimsOf(fits.get("id_token").asText()).get("assignments"));
        assertFalse(claimsOf(over.get("access_token").asText()).has("assignments"));
        assertFalse(claimsOf(over.get("id_token").asText()).has("assignments"));
        assertEquals(claim, userInfo(over.get("access_token").asText()).get("assignments"));
        assertTrue(KEYCLOAK.getLogs().contains("A token of the user with the ID " + user
                + " has no claim assignments, because it would have " + bytes + " bytes and the mapper allows "
                + (bytes - 1) + "."));
    }

    @Test
    void aMapperWithNoLimitOfItsOwnAllows4096Bytes() throws Exception {
        createClient("default-limit", mapperEverywhere(null));
        String periodOfService = createAt("/periods-of-service", "{\"userId\": \"" + createUser("collector")
                + "\", \"validFrom\": \"2020-04-01\"}");

        int bytes = 0;
        int withClaim = 0;
        for (int i = 1; bytes <= 4096; i++) {
            assignToNewUnit(periodOfService, "兼務先" + i);
            String token = tokensOf("default-limit", "collector").get("access_token").asText();
            JsonNode all = userInfo(token).get("assignments");
            assertEquals(i, all.size());
            bytes = JSON.writeValueAsBytes(all).length;
            boolean hasClaim = claimsOf(token).has("assignments");
            assertEquals(bytes <= 4096, hasClaim, bytes + " bytes");
            withClaim += hasClaim ? 1 : 0;
        }

        assertTrue(withClaim > 1, withClaim + " tokens with the claim");
    }

    @Test
    void theLimitIsAWholeNumberOfBytes() throws Exception {
        String user = createUser("misconfigured");
        var mappers = admin.realm(realm).clients().get(createClient("checked")).getProtocolMappers();
        for (String bad : List.of("0", "-1", "4k", "1.5", " 4096", "1000000000")) {
            try (Response response = mappers.createMapper(mapperEverywhere(bad))) {
                assertEquals(400, response.getStatus(), bad);
                assertEquals("The maximum size of the claim must be a whole number of bytes from 1 to 999999999.",
                        JSON.readTree(response.readEntity(String.class)).get("error_description").asText());
            }
        }
        try (Response response = mappers.createMapper(mapperEverywhere("999999999"))) {
            assertEquals(201, response.getStatus());
        }

        // Keycloak does not ask the mapper about its settings when the client comes with it.
        createClient("unchecked", mapperEverywhere("4k"));
        String token = tokensOf("unchecked", "misconfigured").get("access_token").asText();

        assertFalse(claimsOf(token).has("assignments"));
        assertTrue(KEYCLOAK.getLogs().contains("A token of the user with the ID " + user + " has no claim assignments."
                + " The maximum size of the claim must be a whole number of bytes from 1 to 999999999."));
    }

    // The admin console reads this to offer the mapper and to show its help.
    @Test
    void theServerInfoDescribesTheMapper() {
        var mapper = admin.serverInfo().getInfo().getProtocolMapperTypes().get("openid-connect").stream()
                .filter(type -> type.getId().equals("fuhito-assignments-mapper"))
                .findFirst()
                .orElseThrow();

        assertEquals("Org assignments", mapper.getName());
        assertEquals("Token mapper", mapper.getCategory());
        assertTrue(mapper.getHelpText().contains("org unit assignments"), mapper.getHelpText());
        assertTrue(mapper.getHelpText().contains("the work location and the cost center that apply"),
                mapper.getHelpText());
        var limit = mapper.getProperties().stream()
                .filter(property -> property.getName().equals("fuhito.max.bytes"))
                .findFirst()
                .orElseThrow();
        assertEquals("Integer", limit.getType());
        assertEquals("4096", limit.getDefaultValue());
    }
}
