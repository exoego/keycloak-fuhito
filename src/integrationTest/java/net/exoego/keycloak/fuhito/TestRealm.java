package net.exoego.keycloak.fuhito;

import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.UUID;

import jakarta.ws.rs.core.Response;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.common.util.MultivaluedHashMap;
import org.keycloak.representations.idm.ComponentExportRepresentation;
import org.keycloak.representations.idm.RealmRepresentation;
import org.keycloak.representations.idm.UserRepresentation;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A new realm for one test class, with helpers to fill it.
 */
final class TestRealm {

    // Keycloak makes two new RSA keys for each new realm, which is slow. So the run makes one key,
    // and every realm gets it.
    private static final String PRIVATE_KEY = privateKey();

    // The run starts at about noon in this zone, so the date of a realm in it does not change while the run lasts.
    private static final ZoneOffset TIME_ZONE = ZoneOffset.ofHours(12 - OffsetDateTime.now(ZoneOffset.UTC).getHour());

    final String name;
    final Api api;
    private final Keycloak admin;

    private TestRealm(String name, Keycloak admin) {
        this.name = name;
        this.admin = admin;
        this.api = Api.withTokensOf(name, admin);
    }

    static TestRealm newRealm(String prefix) {
        return newRealm(prefix, Map.of());
    }

    static TestRealm newRealm(String prefix, Map<String, String> attributes) {
        return newRealm(prefix, null, attributes);
    }

    /** Creates a realm with an ID that an administrator chose. Keycloak makes the ID of any other realm. */
    static TestRealm withId(String prefix, String id) {
        return newRealm(prefix, id, Map.of());
    }

    private static TestRealm newRealm(String prefix, String id, Map<String, String> attributes) {
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        var realm = new RealmRepresentation();
        realm.setId(id);
        realm.setRealm(prefix + "-" + UUID.randomUUID());
        realm.setEnabled(true);
        realm.setAttributes(new HashMap<>(attributes));
        withTimeZone(realm);
        createRealm(admin, realm);
        return new TestRealm(realm.getRealm(), admin);
    }

    private static String privateKey() {
        try {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return "-----BEGIN PRIVATE KEY-----\n"
                    + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                            .encodeToString(generator.generateKeyPair().getPrivate().getEncoded())
                    + "\n-----END PRIVATE KEY-----\n";
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    /** The systems that the tests write for. */
    static final String SOURCES = "import hr sheet payroll scim ledger budget x-1 s";

    /**
     * Creates a realm with the keys of the tests. The client admin-cli of the realm and of the master realm may
     * write for the systems of the tests, unless the test set that.
     */
    static void createRealm(Keycloak admin, RealmRepresentation realm) {
        Map<String, String> attributes = new HashMap<>();
        if (realm.getAttributes() != null) {
            attributes.putAll(realm.getAttributes());
        }
        attributes.putIfAbsent("fuhito.sources.admin-cli", SOURCES);
        attributes.putIfAbsent("fuhito.masterSources.admin-cli", SOURCES);
        realm.setAttributes(attributes);
        allowEveryOrgUnit(realm);
        var keys = new MultivaluedHashMap<String, ComponentExportRepresentation>();
        keys.add("org.keycloak.keys.KeyProvider", keyComponent("rsa", "rsa", Map.of("privateKey", PRIVATE_KEY)));
        keys.add("org.keycloak.keys.KeyProvider", keyComponent("hmac", "hmac-generated", Map.of("algorithm", "HS512")));
        keys.add("org.keycloak.keys.KeyProvider", keyComponent("aes", "aes-generated", Map.of()));
        realm.setComponents(keys);
        admin.realms().create(realm);
    }

    /** Lets the client {@code admin-cli} write for the whole realm. */
    static void allowEveryOrgUnit(RealmRepresentation realm) {
        Map<String, String> attributes = new HashMap<>(realm.getAttributes());
        attributes.putIfAbsent("fuhito.allowedOrgUnits.admin-cli", "*");
        attributes.putIfAbsent("fuhito.masterAllowedOrgUnits.admin-cli", "*");
        realm.setAttributes(attributes);
    }

    private static ComponentExportRepresentation keyComponent(String name, String providerId,
            Map<String, String> values) {
        var config = new MultivaluedHashMap<String, String>();
        config.putSingle("priority", "100");
        values.forEach(config::putSingle);
        var key = new ComponentExportRepresentation();
        key.setName(name);
        key.setProviderId(providerId);
        key.setConfig(config);
        return key;
    }

    /** Gives a realm the time zone of the tests, unless the test set one. The extension requires a time zone. */
    static void withTimeZone(RealmRepresentation realm) {
        Map<String, String> attributes = new HashMap<>();
        if (realm.getAttributes() != null) {
            attributes.putAll(realm.getAttributes());
        }
        attributes.putIfAbsent("fuhito.timeZone", TIME_ZONE.getId());
        attributes.values().removeIf(String::isEmpty);
        realm.setAttributes(attributes);
    }

    /** Returns the date of a realm in the time zone of the tests. */
    static LocalDate realmToday() {
        return LocalDate.now(TIME_ZONE);
    }

    String realmId() {
        return admin.realm(name).toRepresentation().getId();
    }

    /** Creates a user and returns its ID. */
    String createUser(String username) {
        return createUser(username, null, null);
    }

    /** Creates a user with a name and returns its ID. */
    String createUser(String username, String firstName, String lastName) {
        return createUser(username, firstName, lastName, null);
    }

    /** Creates a user with a name and an email and returns its ID. */
    String createUser(String username, String firstName, String lastName, String email) {
        var user = new UserRepresentation();
        user.setFirstName(firstName);
        user.setLastName(lastName);
        user.setEmail(email);
        user.setUsername(username);
        user.setEnabled(true);
        try (Response response = admin.realm(name).users().create(user)) {
            assertEquals(201, response.getStatus());
            return CreatedResponseUtil.getCreatedId(response);
        }
    }

    /** Returns the first and the last name that Keycloak has for a user, with an empty text for a missing one. */
    List<String> nameOfUser(String userId) {
        var user = admin.realm(name).users().get(userId).toRepresentation();
        return List.of(Objects.toString(user.getFirstName(), ""), Objects.toString(user.getLastName(), ""));
    }

    /** Turns on Keycloak Organizations, creates an organization, and returns its ID. */
    String createOrganization(String alias) {
        var realm = new RealmRepresentation();
        realm.setOrganizationsEnabled(true);
        admin.realm(name).update(realm);
        return OrganizationLinkIT.createOrganization(admin, name, alias);
    }

    void removeUser(String userId) {
        admin.realm(name).users().delete(userId).close();
    }

    void removeRealm() {
        admin.realm(name).remove();
    }

    /**
     * Creates a realm that has one legal entity. Such a realm can store periods of service, and a request need not
     * name the employer.
     */
    static TestRealm withEmployer(String prefix) {
        return withEmployer(prefix, Map.of());
    }

    static TestRealm withEmployer(String prefix, Map<String, String> attributes) {
        TestRealm realm = newRealm(prefix, attributes);
        realm.legalEntity("法人");
        return realm;
    }

    /** Creates a legal entity that exists from 1990 and returns its ID. */
    String legalEntity(String entityName) {
        return legalEntity(api, entityName);
    }

    // The checked exceptions of the HTTP client become errors, so that a setup method need not declare them.
    static String legalEntity(Api api, String entityName) {
        try {
            var type = api.postJson("/ref-items", "{\"kind\": \"UNIT_TYPE\", \"code\": \"legal-entity\", "
                    + "\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"法人\"}}, "
                    + "\"unitCategory\": \"LEGAL_ENTITY\"}");
            // The type is there already when the realm has a legal entity.
            assertTrue(type.statusCode() == 201 || type.statusCode() == 409, type.body());
            var response = api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \""
                    + entityName + "\"}}, \"unitType\": \"legal-entity\", \"validFrom\": \"1990-01-01\"}");
            assertEquals(201, response.statusCode(), response.body());
            return Api.jsonBody(response).get("id").asText();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    /** Creates a reference item and returns its ID. */
    String refItem(String kind, String code, String itemName) throws Exception {
        var response = api.postJson("/ref-items",
                "{\"kind\": \"" + kind + "\", \"code\": \"" + code + "\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + itemName + "\"}}}");
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    /** Defines a free attribute, so that writes may give it. */
    void defineAttribute(String target, String name, String type) throws Exception {
        var response = api.postJson("/attribute-definitions",
                "{\"target\": \"" + target + "\", \"name\": \"" + name + "\", \"type\": \"" + type + "\"}");
        assertEquals(201, response.statusCode(), response.body());
    }

    /** Defines a free attribute that holds a list of texts. */
    void textList(String target, String name) throws Exception {
        var response = api.postJson("/attribute-definitions", "{\"target\": \"" + target + "\", \"name\": \"" + name
                + "\", \"type\": \"STRING\", \"multiple\": true}");
        assertEquals(201, response.statusCode(), response.body());
    }
}
