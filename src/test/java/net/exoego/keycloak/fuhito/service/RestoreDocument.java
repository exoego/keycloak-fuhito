package net.exoego.keycloak.fuhito.service;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.store.LongWrite;
import net.exoego.keycloak.fuhito.store.RealmExportStore;
import org.junit.jupiter.api.function.Executable;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * An export written by hand, and the restore of a changed copy of it into a realm with no data. A restore takes only
 * the form of a UUID as an ID. A short name such as {@code u-1} says which row a test means, so the tests keep the
 * names.
 */
final class RestoreDocument {

    static final String NAMES = "\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"X\"}}";

    /** The time of the restore. */
    static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule());

    // Every list with one row, and rows that the cases add to or change.
    private static final String DOCUMENT = """
            {"format": "fuhito.export.v1",
             "refKinds": [{"id": "k-1", "code": "site", "primaryLanguage": "ja", "names": {"ja": {"name": "拠点"}}}],
             "refItems": [{"id": "role-1", "kind": "UNIT_ROLE", "code": "approver", "attributes": {},
                           "versions": [{"id": "n-1", "primaryLanguage": "ja", "names": {"ja": {"name": "承認者"}}}]},
                          {"id": "corp", "kind": "UNIT_TYPE", "code": "corp", "unitCategory": "LEGAL_ENTITY",
                          "attributes": {},
                           "versions": [{"id": "n-c", "primaryLanguage": "ja", "names": {"ja": {"name": "法人"}}}]}],
             "attributeDefinitions": [{"id": "d-1", "target": "PERSON", "name": "note", "type": "STRING"}],
             "hierarchies": [{"id": "h-1", "code": "project", "name": "Project"}],
             "orgUnits": [
               {"id": "u-1", "organizationAlias": "x-hospital", "parents": [], "successors": [],
                "versions": [{"id": "v-1", "validFrom": "2020-04-01", "code": "U1", "unitTypeId": "corp",
                              "primaryLanguage": "ja", "names": {"ja": {"name": "本社"}}, "attributes": {}}]},
               {"id": "u-2", "successors": [],
                "versions": [{"id": "v-2", "validFrom": "2020-04-01", "code": "U2", "primaryLanguage": "ja",
                              "names": {"ja": {"name": "病棟"}}, "attributes": {}}],
                "parents": [{"id": "l-1", "hierarchy": "default", "parentId": "u-1", "validFrom": "2020-04-01"}]},
               {"id": "u-3", "parents": [],
                "versions": [{"id": "v-9", "validFrom": "2020-04-01", "validTo": "2021-04-01", "primaryLanguage": "ja",
                              "names": {"ja": {"name": "旧病棟"}}, "attributes": {}}],
                "successors": [{"id": "s-1", "successorId": "u-2", "effectiveDate": "2021-04-01"}]}],
             "people": [{"id": "p-1", "username": "nurse", "attributes": {},
                         "versions": [{"id": "pn-1", "primaryLanguage": "ja", "names": {"ja": {"name": "山田"}}}]}],
             "periodsOfService": [{"id": "e-1", "employmentId": "m-1", "personId": "p-1", "employerId": "u-1",
                                   "validFrom": "2020-04-01",
                                   "terms": [{"id": "t-1", "validFrom": "2020-04-01", "status": "ACTIVE",
                                              "attributes": {}}]}],
             "assignments": [{"assignmentId": "a-1", "periods": [{"rowId": "r-1", "periodOfServiceId": "e-1",
                              "orgUnitId": "u-1", "validFrom": "2020-04-01", "primary": true, "attributes": {}}]}],
             "unitRoles": [{"id": "ur-1", "periodOfServiceId": "e-1", "orgUnitId": "u-1", "roleId": "role-1",
                            "validFrom": "2020-04-01"}],
             "externalIds": [{"id": "x-1", "resourceType": "ORG_UNIT", "resourceId": "u-1", "source": "hr",
                              "externalId": "U-1"}],
             "changeOrders": [{"id": "o-1", "number": "N-1", "title": "異動", "effectiveDate": "2024-04-01",
                               "createdAt": "2024-03-01T00:00:00Z"}],
             "erasures": [{"personId": "p-9", "erasedAt": "2024-03-01T00:00:00Z"}]}
            """;

    // Any other text stays as it is, such as an empty ID or a long one.
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9-]{0,11}");

    // The checks ask the realm only whether it has data and how long each column is. Any other call would read or
    // write for a document that must fail first.
    private static final RealmExportStore EMPTY_REALM = (RealmExportStore) Proxy.newProxyInstance(
            RestoreDocument.class.getClassLoader(), new Class<?>[] {RealmExportStore.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "isEmpty" -> true;
                case "fieldLengths" -> Map.of();
                default -> throw new AssertionError("The restore called " + method.getName());
            });

    private static final RealmExportService SERVICE = new RealmExportService(new RealmExportService.Stores(
            EMPTY_REALM, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null),
            LongWrite.NONE, Clock.fixed(NOW, ZoneOffset.UTC));

    private RestoreDocument() {
    }

    /**
     * A change of the document at a JSON pointer.
     *
     * @param at the JSON pointer of a list, which gets the row, or of a row, which gets its fields
     * @param row the row or the fields. An ID that is a name becomes the UUID of the name.
     */
    record Change(String at, String row) {
    }

    static Change changeAt(String at, String row) {
        return new Change(at, row);
    }

    /** Gives the UUID of a name. A name always has the same UUID. */
    static String uuidOf(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString();
    }

    /** Gives the ID of the UUID of a name, or null for no name. */
    static <T extends ExtensionId> T idNamed(String name, Function<String, T> kind) {
        return name == null ? null : kind.apply(uuidOf(name));
    }

    static String refItem(String id, String kind, String marks) {
        return "{\"id\": \"" + id + "\", \"kind\": \"" + kind + "\", \"code\": \"" + id + "\", " + marks
                + "\"attributes\": {}, \"versions\": [{\"id\": \"n-" + id + "\", " + NAMES + "}]}";
    }

    /**
     * Changes of the document and the row of the error that they give.
     *
     * @param list the list of the error
     * @param id the name of the ID of the row of the error
     * @param field the field of the error
     * @param rule the error of a write for the rule, or null when a write has none
     * @param changes the changes
     */
    record Case(String list, String id, String field, String rule, List<Change> changes) {

        Map<String, String> errorParams() {
            Map<String, String> params = new HashMap<>(Map.of("list", list, "id", uuidOf(id),
                    "field", field));
            if (rule != null) {
                params.put("rule", rule);
            }
            return params;
        }
    }

    static Case brokenBy(String list, String id, String field, String rule, Change... changes) {
        return new Case(list, id, field, rule, List.of(changes));
    }

    static void assertEachBreaks(List<Case> cases) {
        assertAll(cases.stream().map(broken -> (Executable) () -> {
            FuhitoException e = failureOf(broken.changes());
            assertEquals(FuhitoException.Reason.INVALID, e.failureReason(), broken.toString());
            assertEquals("restore.bad_value", e.errorCode(), broken.toString());
            assertEquals(broken.errorParams(), e.messageParams(), broken.toString());
        }));
    }

    /**
     * Restores the changed document into a realm with no data, and gives the error. The test fails when the restore
     * reads or writes anything of the realm before the error.
     */
    static FuhitoException failureOf(List<Change> changes) throws JsonProcessingException {
        ObjectNode document = (ObjectNode) JSON.readTree(DOCUMENT);
        for (Change change : changes) {
            JsonNode at = document.at(change.at());
            JsonNode changed = JSON.readTree(change.row());
            if (at.isArray()) {
                ((ArrayNode) at).add(changed);
            } else {
                ((ObjectNode) at).setAll((ObjectNode) changed);
            }
        }
        RealmExport export = JSON.treeToValue(namesAsUuids(document), RealmExport.class);
        return assertThrows(FuhitoException.class, () -> SERVICE.restoreRealm(export, false, organization -> {
            throw new AssertionError("The restore checked the organization " + organization);
        }), changes.toString());
    }

    private static JsonNode namesAsUuids(JsonNode node) {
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
        node.forEach(RestoreDocument::namesAsUuids);
        return node;
    }
}
