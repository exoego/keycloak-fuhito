package net.exoego.keycloak.fuhito.service;

import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.NAMES;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.changeAt;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.uuidOf;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Each key that a restore checks, by a document with two rows that have it. The restore runs with no realm, so a
 * case that passed a check and went on to write would fail.
 */
class RestoreKeyCasesTest {

    /**
     * A change of the document and the error that it gives.
     *
     * @param at the JSON pointer of a list, which gets the row, or of a row, which gets its fields
     * @param row the row or the fields
     * @param list the list of the error
     * @param id the name of the ID of the row of the error
     * @param field the field of the error
     * @param other the name of the ID of the other row of the error
     */
    private record Case(String at, String row, String list, String id, String field, String other) {
    }

    private static void assertEachFails(String code, List<Case> cases) {
        assertAll(cases.stream().map(change -> (Executable) () -> {
            FuhitoException e = RestoreDocument.failureOf(List.of(changeAt(change.at(), change.row())));
            assertEquals(FuhitoException.Reason.INVALID, e.reason(), change.toString());
            assertEquals(code, e.code(), change.toString());
            assertEquals(Map.of("list", change.list(), "id", uuidOf(change.id()), "field", change.field(), "other",
                    uuidOf(change.other())), e.params(), change.toString());
        }));
    }

    @Test
    void twoRowsWithTheSameKeyFailTheRestoreAndNothingIsWritten() {
        assertEachFails("restore.duplicate", List.of(
                new Case("/people", "{\"id\": \"p-1\", " + NAMES + ", \"attributes\": {}}",
                        "people", "p-1", "id", "p-1"),
                new Case("/orgUnits/1/versions", "{\"id\": \"v-1\", \"validFrom\": \"2021-04-01\", " + NAMES
                        + ", \"attributes\": {}}", "org-unit-versions", "v-1", "id", "v-1"),
                new Case("/hierarchies", "{\"id\": \"h-2\", \"code\": \"project\", \"name\": \"Other\"}",
                        "hierarchies", "h-2", "code", "h-1"),
                new Case("/changeOrders", "{\"id\": \"o-2\", \"number\": \"N-1\", \"title\": \"X\", "
                        + "\"effectiveDate\": \"2024-04-01\", \"createdAt\": \"2024-03-01T00:00:00Z\"}",
                        "change-orders", "o-2", "number", "o-1"),
                new Case("/refKinds", "{\"id\": \"k-2\", \"code\": \"site\", " + NAMES + "}",
                        "ref-kinds", "k-2", "code", "k-1"),
                new Case("/refItems", "{\"id\": \"role-2\", \"kind\": \"UNIT_ROLE\", \"code\": \"approver\", "
                        + "\"attributes\": {}, \"versions\": [{\"id\": \"n-2\", " + NAMES + "}]}",
                        "ref-items", "role-2", "code", "role-1"),
                new Case("/attributeDefinitions", "{\"id\": \"d-2\", \"target\": \"PERSON\", \"name\": \"note\", "
                        + "\"type\": \"STRING\"}", "attribute-definitions", "d-2", "name", "d-1"),
                new Case("/orgUnits/2/successors", "{\"id\": \"s-2\", \"successorId\": \"u-2\", "
                        + "\"effectiveDate\": \"2022-04-01\"}", "org-unit-successions", "s-2", "successorId", "s-1"),
                new Case("/externalIds", "{\"id\": \"x-2\", \"resourceType\": \"ORG_UNIT\", \"resourceId\": \"u-2\", "
                        + "\"source\": \"hr\", \"externalId\": \"U-1\"}", "external-ids", "x-2", "externalId", "x-1"),
                new Case("/externalIds", "{\"id\": \"x-2\", \"resourceType\": \"ORG_UNIT\", \"resourceId\": \"u-1\", "
                        + "\"source\": \"hr\", \"externalId\": \"U-9\"}", "external-ids", "x-2", "source", "x-1"),
                new Case("/erasures", "{\"personId\": \"p-9\", \"erasedAt\": \"2024-05-01T00:00:00Z\"}",
                        "erasures", "p-9", "personId", "p-9")));
    }
}
