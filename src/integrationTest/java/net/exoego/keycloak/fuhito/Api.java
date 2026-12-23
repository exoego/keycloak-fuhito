package net.exoego.keycloak.fuhito;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.keycloak.admin.client.Keycloak;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Calls the admin REST API of the extension for one realm, with one token or with the tokens of an admin client.
 */
final class Api {

    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final ObjectMapper MAPPER = new ObjectMapper();
    // A body with a version added keeps its numbers as they were written.
    private static final ObjectMapper BODIES = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
            .build();
    // The first part of the path of each resource with a version.
    private static final Set<String> VERSIONED = Set.of("org-units", "periods-of-service", "assignments", "people",
            "qualifications", "reporting-lines", "unit-roles", "ref-items", "ref-kinds", "hierarchies",
            "attribute-definitions", "change-orders");

    private final String serverUrl;
    private final String realm;
    private final Supplier<String> token;
    private final String acceptLanguage;
    private final Api versions;

    Api(String realm, String token) {
        this(KEYCLOAK.getAuthServerUrl(), realm, token);
    }

    /** Calls another Keycloak than the shared one. */
    Api(String serverUrl, String realm, String token) {
        this(serverUrl, realm, () -> token, null, null);
    }

    /**
     * Asks the admin client for a token at each call. A token lasts a minute, and the client renews it before it
     * ends. So a test that waits longer can still call.
     */
    static Api withTokensOf(String realm, Keycloak admin) {
        return new Api(KEYCLOAK.getAuthServerUrl(), realm, () -> admin.tokenManager().getAccessTokenString(), null,
                null);
    }

    private Api(String serverUrl, String realm, Supplier<String> token, String acceptLanguage, Api versions) {
        this.serverUrl = serverUrl;
        this.realm = realm;
        this.token = token;
        this.acceptLanguage = acceptLanguage;
        this.versions = versions;
    }

    Api withAcceptLanguage(String value) {
        return new Api(serverUrl, realm, token, value, versions);
    }

    /** Takes the versions for the writes from the reads of another caller, for a caller that may not read them. */
    Api withVersionsOf(Api reader) {
        return new Api(serverUrl, realm, token, acceptLanguage, reader);
    }

    HttpResponse<String> sendGet(String path) throws Exception {
        return sendRequest("GET", path, null);
    }

    HttpResponse<String> postJson(String path, String json) throws Exception {
        return sendRequest("POST", path, json);
    }

    /** Reads the number of a count read, for example {@code /people/count?q=sato}. */
    long readCount(String path) throws Exception {
        HttpResponse<String> response = sendGet(path);
        assertEquals(200, response.statusCode(), path + " " + response.body());
        return jsonBody(response).get("count").asLong();
    }

    HttpResponse<String> putJson(String path, String json) throws Exception {
        return sendRequest("PUT", path, json);
    }

    HttpResponse<String> sendDelete(String path) throws Exception {
        return sendRequest("DELETE", path, null);
    }

    /**
     * Reads the version of a resource, for example {@code /periods-of-service/{id}}. It is null when the read fails.
     * An org unit is read with its history, which has every date.
     */
    Long readVersion(String resource) throws Exception {
        String[] parts = resource.split("/", -1);
        HttpResponse<String> response = sendGet(switch (parts[1]) {
            case "org-units" -> resource + "/history";
            case "ref-kinds" -> "/ref-kinds";
            default -> resource;
        });
        if (response.statusCode() != 200) {
            return null;
        }
        JsonNode read = jsonBody(response);
        if (read.isArray()) {
            for (JsonNode kind : read) {
                if (kind.get("code").asText().equals(parts[2]) && kind.has("version")) {
                    return kind.get("version").asLong();
                }
            }
            return null;
        }
        return read.get("version").asLong();
    }

    /**
     * Sends a write of a stored resource with the version that a read of the resource gives now, as a caller that
     * reads before it writes does. A body without {@code version} gets it. A write of a resource that cannot be
     * read is sent as it is.
     */
    HttpResponse<String> putWithVersion(String path, String json) throws Exception {
        return sendRequest("PUT", path, withVersion(path, json));
    }

    HttpResponse<String> postWithVersion(String path, String json) throws Exception {
        return sendRequest("POST", path, withVersion(path, json));
    }

    /** Sends a {@code DELETE} with the version of the resource in the query, as {@link #putWithVersion} does. */
    HttpResponse<String> deleteWithVersion(String path) throws Exception {
        Long version = versionOf(path, queryFieldsOf(path));
        return sendDelete(version == null ? path : path + (path.contains("?") ? "&" : "?") + "version=" + version);
    }

    private String withVersion(String path, String json) throws Exception {
        if (json == null) {
            return null;
        }
        JsonNode body;
        try {
            body = json.isBlank() ? BODIES.createObjectNode() : BODIES.readTree(json);
        } catch (JsonProcessingException e) {
            return json;
        }
        if (!(body instanceof ObjectNode object) || object.has("version")) {
            return json;
        }
        if (path.split("\\?", -1)[0].equals("/reorganizations")) {
            // Each step of a stored unit names the version of that unit.
            for (JsonNode step : object.path("steps")) {
                if (step instanceof ObjectNode change && change.has("id") && !change.has("unitRef")
                        && !change.has("version") && !"create".equals(change.path("op").asText())) {
                    Long unit = (versions == null ? this : versions).readVersion("/org-units/" + change.get("id").asText());
                    if (unit != null) {
                        change.put("version", unit);
                    }
                }
            }
            return BODIES.writeValueAsString(object);
        }
        Long version = versionOf(path, object);
        if (version != null) {
            object.put("version", version);
        }
        return BODIES.writeValueAsString(object);
    }

    // The resource is the first two parts of the path, for example /periods-of-service/{id} of
    // /periods-of-service/{id}/terms. An ID of another system is named by the fields of the body, or of the query of a
    // DELETE.
    private Long versionOf(String path, JsonNode fields) throws Exception {
        if (versions != null) {
            return versions.versionOf(path, fields);
        }
        String[] parts = path.split("\\?", -1)[0].split("/", -1);
        if (parts.length == 2 && parts[1].equals("external-ids")) {
            HttpResponse<String> ids = sendGet("/external-ids?resourceType=" + fields.path("resourceType").asText()
                    + "&resourceId=" + fields.path("resourceId").asText());
            if (ids.statusCode() == 200) {
                for (JsonNode id : jsonBody(ids)) {
                    if (id.get("source").asText().equals(fields.path("source").asText())) {
                        return id.get("version").asLong();
                    }
                }
            }
            return null;
        }
        if (parts.length < 3 || !VERSIONED.contains(parts[1])) {
            return null;
        }
        return readVersion("/" + parts[1] + "/" + parts[2]);
    }

    private static JsonNode queryFieldsOf(String path) {
        ObjectNode fields = BODIES.createObjectNode();
        int start = path.indexOf('?');
        if (start >= 0) {
            for (String pair : path.substring(start + 1).split("&", -1)) {
                String[] nameAndValue = pair.split("=", 2);
                fields.put(nameAndValue[0], nameAndValue.length > 1 ? nameAndValue[1] : "");
            }
        }
        return fields;
    }

    HttpResponse<String> postBytes(String path, String contentType, byte[] body) throws Exception {
        return postBody(path, contentType, BodyPublishers.ofByteArray(body));
    }

    /** Sends a body without {@code Content-Length}. */
    HttpResponse<String> postChunked(String path, String contentType, byte[] body) throws Exception {
        return postBody(path, contentType, BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body)));
    }

    private HttpResponse<String> postBody(String path, String contentType, HttpRequest.BodyPublisher body)
            throws Exception {
        var request = HttpRequest.newBuilder(
                        URI.create(serverUrl + "/admin/realms/" + realm + "/fuhito" + path))
                .POST(body)
                .header("Content-Type", contentType)
                .header("Authorization", "Bearer " + token.get());
        if (acceptLanguage != null) {
            request.header("Accept-Language", acceptLanguage);
        }
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /**
     * Reads every org unit of a date in tree order, root by root. The list of every unit is not in tree order.
     * The query is for example {@code asOf=2026-04-01}, or an empty text.
     */
    JsonNode unitsInTreeOrder(String query) throws Exception {
        var all = MAPPER.createArrayNode();
        for (JsonNode root : jsonBody(sendGet("/org-units?roots=true&max=1000&" + query))) {
            all.addAll((com.fasterxml.jackson.databind.node.ArrayNode) jsonBody(
                    sendGet("/org-units/" + root.get("id").asText() + "/subtree?max=1000&" + query)));
        }
        return all;
    }

    static JsonNode jsonBody(HttpResponse<String> response) throws Exception {
        return MAPPER.readTree(response.body());
    }

    // The name of each record of a list. An org unit also has a name in each of its languages, which this leaves out.
    static List<String> namesOf(JsonNode records) {
        List<String> names = new ArrayList<>();
        records.forEach(record -> names.add(record.get("name").asText()));
        return names;
    }

    // The IDs that systems have for a record, as "source=externalId", in the order of the response. A record with no
    // IDs has no field, as an empty list would fail as a body.
    static List<String> externalIds(JsonNode record) {
        assertFalse(record.has("externalIds") && record.get("externalIds").isEmpty(), record.toString());
        List<String> ids = new ArrayList<>();
        record.path("externalIds").forEach(id -> ids.add(id.get("source").asText() + "=" + id.get("externalId").asText()));
        return ids;
    }

    private HttpResponse<String> sendRequest(String method, String path, String json) throws Exception {
        var request = HttpRequest.newBuilder(
                        URI.create(serverUrl + "/admin/realms/" + realm + "/fuhito" + path))
                .method(method, json == null ? BodyPublishers.noBody() : BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        if (json != null) {
            request.header("Content-Type", "application/json");
        }
        if (acceptLanguage != null) {
            request.header("Accept-Language", acceptLanguage);
        }
        String bearer = token.get();
        if (bearer != null) {
            request.header("Authorization", "Bearer " + bearer);
        }
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
