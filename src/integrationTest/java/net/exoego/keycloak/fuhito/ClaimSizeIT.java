package net.exoego.keycloak.fuhito;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.ProtocolMapperRepresentation;
import org.keycloak.representations.idm.RoleRepresentation;
import org.keycloak.representations.idm.UserRepresentation;

import static net.exoego.keycloak.fuhito.ExampleTokens.FIELDS;
import static net.exoego.keycloak.fuhito.ExampleTokens.MOST_FIELDS;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Measures the numbers of "The size of the claim" in docs/keycloak-integration.md, and compares them with the
 * document. An entry of the claim grows when it gets a field, and the document must then change too.
 */
class ClaimSizeIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PASSWORD = "claim-size-password";
    private static final String EVERY_FIELD = "every-field";
    private static final String ONLY_THE_ORG_UNIT = "only-the-org-unit";
    private static final String NO_CLAIM = "no-claim";

    // The units from the root down. A unit at depth 4 is below the first three, and one at depth 8 below all seven.
    private static final List<String> UNITS_ABOVE =
            List.of("青葉会", "東京事業本部", "営業統括部", "第一営業部", "法人営業課", "第一グループ", "東日本チーム");

    // The lengths of the document are of one realm. The name of the realm and the port of the server are in each
    // token, so another run differs by some characters.
    private static final double NEAR = 0.03;

    private static Keycloak admin;
    private static TestRealm realm;
    private static List<String> unitsAbove;

    private record Fit(int assignments, int tokenLength) {
    }

    @BeforeAll
    static void createARealmWithTheClientsAndTheUnitsAbove() throws Exception {
        admin = KEYCLOAK.getKeycloakAdminClient();
        realm = TestRealm.newRealm("claim-size");
        createClient(EVERY_FIELD, MOST_FIELDS + "##staffNumber##status");
        createClient(ONLY_THE_ORG_UNIT, "orgUnitId##orgUnitName##orgUnitPath");
        createClient(NO_CLAIM, null);
        realm.refItem("UNIT_TYPE", "section", "係");
        realm.refItem("JOB_TITLE", "manager", "課長");
        realm.refItem("OCCUPATION", "sales", "営業");
        realm.refItem("ASSIGNMENT_KIND", "regular", "本務");
        realm.refItem("WORK_LOCATION", "tokyo-hq", "東京本社");
        realm.refItem("COST_CENTER", "cc-1001", "営業費");
        unitsAbove = new ArrayList<>();
        unitsAbove.add(realm.legalEntity(UNITS_ABOVE.get(0)));
        String organization = realm.createOrganization("aoba");
        assertTrue(realm.api.putWithVersion("/org-units/" + unitsAbove.get(0) + "/organization",
                "{\"organizationId\": \"" + organization + "\"}").statusCode() < 300);
        for (String name : UNITS_ABOVE.subList(1, UNITS_ABOVE.size())) {
            // The work location and the cost center of the second unit apply to every unit below it.
            unitsAbove.add(createdId("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \""
                    + name + "\"}}, \"parentId\": \"" + unitsAbove.get(unitsAbove.size() - 1) + "\""
                    + (unitsAbove.size() == 1 ? ", \"workLocation\": \"tokyo-hq\", \"costCenter\": \"cc-1001\"" : "")
                    + ", \"validFrom\": \"2020-04-01\"}"));
        }
    }

    private static void createClient(String clientId, String fields) {
        var client = new ClientRepresentation();
        client.setClientId(clientId);
        client.setPublicClient(true);
        client.setDirectAccessGrantsEnabled(true);
        if (fields != null) {
            var mapper = new ProtocolMapperRepresentation();
            mapper.setName("org assignments");
            mapper.setProtocol("openid-connect");
            mapper.setProtocolMapper("fuhito-assignments-mapper");
            mapper.setConfig(Map.of("access.token.claim", "true", FIELDS, fields));
            client.setProtocolMappers(List.of(mapper));
        }
        try (Response response = admin.realm(realm.name).clients().create(client)) {
            assertEquals(201, response.getStatus());
        }
    }

    private static String createUser(String username) {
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
        try (Response response = admin.realm(realm.name).users().create(user)) {
            assertEquals(201, response.getStatus());
            return CreatedResponseUtil.getCreatedId(response);
        }
    }

    private static String createdId(String path, String body) throws Exception {
        HttpResponse<String> response = realm.api.postJson(path, body);
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static String accessTokenOf(String client, String username) throws Exception {
        String form = "grant_type=password&client_id=" + client + "&scope=openid&username=" + username + "&password="
                + PASSWORD;
        HttpResponse<String> response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(
                        KEYCLOAK.getAuthServerUrl() + "/realms/" + realm.name + "/protocol/openid-connect/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response.body());
        return JSON.readTree(response.body()).get("access_token").asText();
    }

    private static boolean hasTheClaim(String accessToken) throws Exception {
        String payload = new String(Base64.getUrlDecoder().decode(accessToken.split("\\.", -1)[1]),
                StandardCharsets.UTF_8);
        return JSON.readTree(payload).has("assignments");
    }

    // Gives a new user one more assignment at the depth until no client gets the claim. The answer has, for each
    // client, the most assignments with which its token still had the claim.
    private static Map<String, Fit> mostAssignmentsAt(int depth) throws Exception {
        String username = "depth-" + depth;
        String periodOfService = createdId("/periods-of-service", "{\"userId\": \"" + createUser(username)
                + "\", \"validFrom\": \"2020-04-01\", \"staffNumber\": \"S-00012" + depth + "\"}");
        Map<String, Fit> most = new LinkedHashMap<>();
        List<String> open = new ArrayList<>(List.of(EVERY_FIELD, ONLY_THE_ORG_UNIT));
        for (int count = 1; !open.isEmpty(); count++) {
            String unit = createdId("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"第"
                    + count + "係\"}}, \"code\": \"sales-" + depth + "-" + count + "\", \"unitType\": \"section\", "
                    + "\"parentId\": \"" + unitsAbove.get(depth - 2) + "\", \"validFrom\": \"2020-04-01\"}");
            createdId("/assignments", "{\"periodOfServiceId\": \"" + periodOfService + "\", \"orgUnitId\": \"" + unit
                    + "\", \"jobTitle\": \"manager\", \"occupation\": \"sales\", \"kind\": \"regular\", "
                    + "\"primary\": " + (count == 1) + ", \"validFrom\": \"2020-04-01\"}");
            for (String client : List.copyOf(open)) {
                String token = accessTokenOf(client, username);
                if (hasTheClaim(token)) {
                    most.put(client, new Fit(count, token.length()));
                } else {
                    open.remove(client);
                }
            }
        }
        return most;
    }

    private static String sizeOfTheClaimInTheDocument() throws Exception {
        String document = Files.readString(Path.of("docs/keycloak-integration.md"));
        int start = document.indexOf("### The size of the claim");
        return document.substring(start, document.indexOf("\n## ", start));
    }

    // A row of the table, as "fields | depth" to its assignments and the length of its token.
    private static Map<String, Fit> rowsOfTheDocument(String section) {
        Map<String, Fit> rows = new LinkedHashMap<>();
        Matcher row = Pattern.compile("(?m)^\\| ([^|]+) \\| (\\d+) \\| (\\d+) \\| ([\\d,]+) \\|$").matcher(section);
        while (row.find()) {
            rows.put(row.group(1) + " | " + row.group(2),
                    new Fit(Integer.parseInt(row.group(3)), numberOf(row.group(4))));
        }
        return rows;
    }

    private static int numberOf(String text) {
        return Integer.parseInt(text.replace(",", ""));
    }

    private static int numberAfter(String section, String sentence) {
        Matcher found = Pattern.compile(Pattern.quote(sentence) + " ([\\d,]+)").matcher(section);
        assertTrue(found.find(), sentence);
        return numberOf(found.group(1));
    }

    private static void assertNear(int measured, int documented, String what) {
        assertTrue(Math.abs(measured - documented) <= measured * NEAR,
                what + " is " + measured + ", and the document says " + documented);
    }

    @Test
    void theDocumentSaysHowManyAssignmentsFitIntoTheDefaultLimit() throws Exception {
        Map<String, Fit> measured = new LinkedHashMap<>();
        for (int depth : List.of(4, 8)) {
            Map<String, Fit> most = mostAssignmentsAt(depth);
            measured.put("Every field | " + depth, most.get(EVERY_FIELD));
            measured.put("`orgUnitId`, `orgUnitName`, `orgUnitPath` | " + depth, most.get(ONLY_THE_ORG_UNIT));
        }

        Map<String, Fit> documented = rowsOfTheDocument(sizeOfTheClaimInTheDocument());
        assertEquals(measured.keySet(), documented.keySet(), "measured " + measured);
        for (Map.Entry<String, Fit> row : measured.entrySet()) {
            Fit ofDocument = documented.get(row.getKey());
            assertEquals(row.getValue().assignments(), ofDocument.assignments(), "measured " + measured);
            assertNear(row.getValue().tokenLength(), ofDocument.tokenLength(), "The token of " + row.getKey());
        }
    }

    @Test
    void theDocumentSaysHowLongATokenIsWithoutTheClaim() throws Exception {
        String section = sizeOfTheClaimInTheDocument();
        createUser("no-assignment");
        int plain = accessTokenOf(NO_CLAIM, "no-assignment").length();
        assertNear(plain, numberAfter(section, "The token without the claim has about"), "The token with no claim");

        String userId = createUser("with-roles");
        int before = accessTokenOf(NO_CLAIM, "with-roles").length();
        List<RoleRepresentation> roles = new ArrayList<>();
        // Each name has 20 letters.
        for (String name : List.of("department-manager-a", "department-manager-b", "department-manager-c")) {
            admin.realm(realm.name).roles().create(new RoleRepresentation(name, null, false));
            roles.add(admin.realm(realm.name).roles().get(name).toRepresentation());
        }
        admin.realm(realm.name).users().get(userId).roles().realmLevel().add(roles);
        long forEachRole = Math.round((accessTokenOf(NO_CLAIM, "with-roles").length() - before) / 3.0);
        assertEquals(forEachRole, numberAfter(section, "with a name of 20 letters adds about"),
                "The characters that one realm role adds");
    }
}
