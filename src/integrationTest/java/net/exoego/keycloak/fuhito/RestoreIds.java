package net.exoego.keycloak.fuhito;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * The IDs of the documents that the tests of the restore write by hand. A restore takes only the form of a UUID as an
 * ID. A short name such as {@code u-1} says which row a test means, so the tests keep the names.
 */
final class RestoreIds {

    private static final ObjectMapper JSON = new ObjectMapper();

    // Any other text stays as it is, such as an empty ID, a long one, or the ID of an export.
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9-]{0,11}");

    private RestoreIds() {
    }

    /** Gives the UUID of a name. A name always has the same UUID. */
    static String uuidOf(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString();
    }

    /** Gives a document in which each ID that is a name is the UUID of the name. */
    static String withUuids(String json) {
        try {
            return JSON.writeValueAsString(withUuids(JSON.readTree(json)));
        } catch (JsonProcessingException e) {
            throw new AssertionError(e);
        }
    }

    /** Changes each ID of a document that is a name to the UUID of the name, and gives the document back. */
    static <T extends JsonNode> T withUuids(T node) {
        if (node instanceof ObjectNode row) {
            for (Map.Entry<String, JsonNode> field : row.properties()) {
                String name = field.getKey();
                JsonNode value = field.getValue();
                boolean id = name.equals("id") || (name.endsWith("Id") && !name.equals("externalId"));
                if (id && value.isTextual() && NAME.matcher(value.asText()).matches()) {
                    field.setValue(row.textNode(uuidOf(value.asText())));
                }
            }
        }
        node.forEach(RestoreIds::withUuids);
        return node;
    }
}
