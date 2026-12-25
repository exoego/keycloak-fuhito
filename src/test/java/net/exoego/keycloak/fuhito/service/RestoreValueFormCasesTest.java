package net.exoego.keycloak.fuhito.service;

import java.time.temporal.ChronoUnit;
import java.util.List;

import net.exoego.keycloak.fuhito.service.RestoreDocument.Case;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.assertEachBreaks;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.brokenBy;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.changeAt;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.refItem;

/**
 * Each form of a value that a restore refuses, by a document that has it. The restore runs with no realm, so a case
 * that passed a check and went on to write would fail.
 */
class RestoreValueFormCasesTest {

    private static final String QUALIFICATION = "{\"qualifications\": [{\"id\": \"q-1\", \"personId\": \"p-1\", "
            + "\"kindId\": \"license\", \"number\": \" 12345\", \"validFrom\": \"2020-04-01\", \"attributes\": {}}]}";

    private static String withNames(String names) {
        return "{\"names\": " + names + "}";
    }

    private static Case brokenTime(String list, String id, String at, String field, String time) {
        return brokenBy(list, id, field, null, changeAt(at, "{\"" + field + "\": \"" + time + "\"}"));
    }

    // A write rejects the spaces around these values. U+3000 is the space of Japanese text.
    @Test
    void aValueWithSpacesAroundItFailsTheRestoreAndNothingIsWritten() {
        String space = "invalid.surrounding_space";
        assertEachBreaks(List.of(
                brokenBy("hierarchies", "h-1", "name", null, changeAt("/hierarchies/0", "{\"name\": \" Project \"}")),
                brokenBy("change-orders", "o-1", "title", null, changeAt("/changeOrders/0", "{\"title\": \"異動　\"}")),
                brokenBy("change-orders", "o-1", "externalReference", null,
                        changeAt("/changeOrders/0", "{\"externalReference\": \"DOC-9\\n\"}")),
                brokenBy("qualifications", "q-1", "number", null,
                        changeAt("/refItems", refItem("license", "QUALIFICATION", "")),
                        changeAt("", QUALIFICATION)),
                brokenBy("org-units", "u-1", "timeZone", null,
                        changeAt("/orgUnits/0", "{\"timeZone\": \" Asia/Tokyo \"}")),
                brokenBy("org-units", "u-1", "dayStart", null, changeAt("/orgUnits/0", "{\"dayStart\": \"04:00 \"}")),
                brokenBy("external-ids", "x-1", "externalId", null,
                        changeAt("/externalIds/0", "{\"externalId\": \"H-1 \"}")),
                brokenBy("person-names", "pn-1", "names.ja.name", space,
                        changeAt("/people/0/versions/0", withNames("{\"ja\": {\"name\": \"　山田\"}}"))),
                brokenBy("person-names", "pn-1", "names.ja.phoneticName", space,
                        changeAt("/people/0/versions/0",
                                withNames("{\"ja\": {\"name\": \"山田\", \"phoneticName\": \"やまだ \"}}"))),
                brokenBy("people", "p-1", "attributes.note", space,
                        changeAt("/people/0", "{\"attributes\": {\"note\": \"line 1\\nline 2\\n\"}}")),
                brokenBy("org-unit-versions", "v-1", "names.ja.shortName", space, changeAt("/orgUnits/0/versions/0",
                        withNames("{\"ja\": {\"name\": \"本社\", \"shortName\": \" 本社\"}}"))),
                brokenBy("ref-item-names", "n-1", "names.ja.name", space,
                        changeAt("/refItems/0/versions/0", withNames("{\"ja\": {\"name\": \"承認者\\t\"}}"))),
                brokenBy("ref-kinds", "k-1", "names.ja.name", space,
                        changeAt("/refKinds/0", withNames("{\"ja\": {\"name\": \" 拠点\"}}")))));
    }

    // A language tag is in the form that Java gives back, as in a write.
    @Test
    void aLanguageTagInAnotherFormFailsTheRestoreAndNothingIsWritten() {
        String tag = "invalid.language_tag";
        assertEachBreaks(List.of(
                brokenBy("ref-kinds", "k-1", "primaryLanguage", tag,
                        changeAt("/refKinds/0", "{\"primaryLanguage\": \"JA\"}")),
                brokenBy("person-names", "pn-1", "names", tag,
                        changeAt("/people/0/versions/0", withNames("{\"JA\": {\"name\": \"山田\"}}"))),
                brokenBy("org-unit-versions", "v-1", "names", tag, changeAt("/orgUnits/0/versions/0",
                        "{\"primaryLanguage\": \"en-US\", \"names\": {\"en-us\": {\"name\": \"Head office\"}}}"))));
    }

    // An export gives a time in UTC with Z, and with 3 or 6 digits of a second when it has a fraction. Java reads
    // 23:59:60 as 23:59:59, and PostgreSQL rounds a time to microseconds.
    @Test
    void aTimeInAnotherFormThanAnExportGivesFailsTheRestoreAndNothingIsWritten() {
        assertEachBreaks(List.of(
                brokenTime("change-orders", "o-1", "/changeOrders/0", "createdAt", "2024-03-01T09:00:00+09:00"),
                brokenTime("change-orders", "o-1", "/changeOrders/0", "createdAt", "2024-03-01T00:00:00.123456789Z"),
                brokenTime("change-orders", "o-1", "/changeOrders/0", "createdAt", "2024-03-01T00:00:00.12Z"),
                brokenTime("change-orders", "o-1", "/changeOrders/0", "createdAt", "2024-03-01T00:00:00.123000Z"),
                brokenTime("change-orders", "o-1", "/changeOrders/0", "announcedAt", "2024-03-01T00:00:00+00:00"),
                brokenTime("change-orders", "o-1", "/changeOrders/0", "announcedAt", "2024-02-29T24:00:00Z"),
                brokenTime("people", "p-1", "/people/0", "maskedAt", "2024-03-01t00:00:00z"),
                brokenTime("people", "p-1", "/people/0", "maskedAt", "2024-03-01T00:00:00.000Z"),
                brokenTime("erasures", "p-9", "/erasures/0", "erasedAt", "2024-03-01T23:59:60Z"),
                brokenTime("erasures", "p-9", "/erasures/0", "erasedAt", "2024-03-01T00:00:00.1234567Z")));
    }

    // The server writes each time from its clock when the thing happens. So no export has a time after the restore.
    @Test
    void aTimeInTheFutureFailsTheRestoreAndNothingIsWritten() {
        String later = RestoreDocument.NOW.plus(1, ChronoUnit.HOURS).toString();
        assertEachBreaks(List.of(
                brokenTime("change-orders", "o-1", "/changeOrders/0", "createdAt", later),
                brokenTime("change-orders", "o-1", "/changeOrders/0", "announcedAt", later),
                brokenTime("people", "p-1", "/people/0", "maskedAt", later),
                brokenTime("erasures", "p-9", "/erasures/0", "erasedAt", later)));
    }

    // A write stores the attributes without a name with null, so an export never gives one. The document defines only
    // the attribute note of a person. A name with no definition fails as in a write, also with null.
    @Test
    void aNameWithNullInTheAttributesFailsTheRestoreAndNothingIsWritten() {
        String note = "{\"attributes\": {\"note\": null}}";
        String unitNote = "{\"id\": \"d-2\", \"target\": \"ORG_UNIT\", \"name\": \"note\", \"type\": \"STRING\"}";
        assertEachBreaks(List.of(
                brokenBy("people", "p-1", "attributes.note", null, changeAt("/people/0", note)),
                brokenBy("org-unit-versions", "v-1", "attributes.note", null,
                        changeAt("/attributeDefinitions", unitNote),
                        changeAt("/orgUnits/0/versions/0", note)),
                brokenBy("ref-items", "role-1", "attributes.note", "attribute.unknown", changeAt("/refItems/0", note)),
                brokenBy("assignments", "r-1", "attributes.note", "attribute.unknown",
                        changeAt("/assignments/0/periods/0", note))));
    }
}
