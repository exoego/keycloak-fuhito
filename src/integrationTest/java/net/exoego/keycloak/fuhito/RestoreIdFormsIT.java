package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static net.exoego.keycloak.fuhito.RestoreIds.uuid;
import static net.exoego.keycloak.fuhito.RestoreMissingValuesIT.assertBadValue;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

class RestoreIdFormsIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String UPPER_CASE = "9B2F4E0A-6C1D-4F3B-8A7E-5D2C1B0A9F8E";

    /**
     * An ID of the document of {@link RestoreKeysIT} in another form than the extension makes.
     *
     * @param at the JSON pointer of the row
     * @param field the field of the ID
     * @param value the ID
     * @param list the list of the error
     * @param id the ID of the row of the error
     */
    private record Case(String at, String field, String value, String list, String id) {
    }

    // The pages of a list would end at the ID a__b, and count is a path of its own.
    @Test
    void anIdInAnotherFormThanTheExtensionMakesFailsTheRestoreAndNothingIsWritten() throws Exception {
        TestRealm target = RestoreKeysIT.target("restore-id-forms");
        try {
            List<Case> cases = List.of(
                    new Case("/hierarchies/0", "id", "a__b", "hierarchies", "a__b"),
                    new Case("/hierarchies/0", "id", "count", "hierarchies", "count"),
                    new Case("/people/0", "id", UPPER_CASE, "people", UPPER_CASE),
                    new Case("/orgUnits/0/versions/0", "id", "v-1", "org-unit-versions", "v-1"),
                    new Case("/orgUnits/1/parents/0", "parentId", "count", "org-unit-parents", uuid("l-1")),
                    new Case("/assignments/0", "assignmentId", "a__b", "assignments", "a__b"),
                    new Case("/assignments/0/periods/0", "rowId", "1-2-3-4-5", "assignments", "1-2-3-4-5"),
                    new Case("/externalIds/0", "resourceId", "u-1", "external-ids", uuid("x-1")),
                    new Case("/erasures/0", "personId", "p-9", "erasures", "p-9"));
            assertAll(cases.stream().map(bad -> (Executable) () -> {
                ObjectNode document = RestoreKeysIT.document();
                ((ObjectNode) document.at(bad.at())).put(bad.field(), bad.value());
                assertBadValue(target.api, document, Map.of("list", bad.list(), "id", bad.id(), "field",
                        bad.field()));
            }));

            // Each case wrote nothing, so the document restores. The ID of another system keeps any form.
            ObjectNode document = RestoreKeysIT.document();
            ((ObjectNode) document.at("/externalIds/0")).put("externalId", "a__b");
            HttpResponse<String> restored = target.api.post("/restore", JSON.writeValueAsString(document));
            assertEquals(200, restored.statusCode(), restored.body());
            assertEquals(List.of("a__b"),
                    Api.json(target.api.get("/export/external-ids")).findValuesAsText("externalId"));
        } finally {
            target.remove();
        }
    }
}
