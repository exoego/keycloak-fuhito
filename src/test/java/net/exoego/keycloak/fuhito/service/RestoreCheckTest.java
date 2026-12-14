package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RestoreCheckTest {

    private static final Map<String, Integer> LENGTHS = Map.of("id", 36, "code", 64, "name", 255, "source", 64);
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    // A restore takes only the form of a UUID as an ID.
    private static final String ASSIGNMENT = id("a-1");
    private static final String CHILD = id("u-2");
    private static final String DEFINITION = id("d-1");
    private static final String PERIOD_OF_SERVICE = id("e-1");
    private static final String EXTERNAL_ID = id("x-1");
    private static final String HIERARCHY = id("h-1");
    private static final String ITEM = id("i-1");
    private static final String ITEM_NAMES = id("n-1");
    private static final String LINK = id("l-1");
    private static final String ORDER = id("o-1");
    private static final String PERSON = id("p-1");
    private static final String ROW = id("r-1");
    private static final String TERMS = id("t-1");
    private static final String UNIT = id("u-1");

    private static String id(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static RealmExport of(List<RealmExport.HierarchyRow> hierarchies, List<RealmExport.Unit> units,
            List<RealmExport.PeriodOfServiceRow> periodsOfService, List<RealmExport.ExternalIdRow> externalIds,
            List<RealmExport.Definition> definitions) {
        return new RealmExport(RealmExport.FORMAT, null, null, definitions, hierarchies, units, null, periodsOfService,
                null, null, null, null, externalIds, null, null);
    }

    private static RealmExport hierarchy(String code, String name) {
        return of(List.of(new RealmExport.HierarchyRow(HIERARCHY, 1L, code, name)), null, null, null, null);
    }

    private static RealmExport hierarchy(String id) {
        return of(List.of(new RealmExport.HierarchyRow(id, 1L, "project", "Project")), null, null, null, null);
    }

    private static RealmExport link(String id, String parentId) {
        return of(null, List.of(new RealmExport.Unit(CHILD, 1L, null, null, null, List.of(),
                List.of(new RealmExport.Parent(id, "default", parentId, "2020-04-01", null)), List.of(), null)), null,
                null, null);
    }

    private static RealmExport termsOf(String id, String periodOfServiceId) {
        RealmExport.Terms terms = new RealmExport.Terms(id, "2020-04-01", null, null, null, "ACTIVE", null, null,
                null, Map.of());
        return of(null, null, List.of(new RealmExport.PeriodOfServiceRow(periodOfServiceId, 1L, periodOfServiceId,
                PERSON, UNIT, null,
                "2020-04-01", null, null, null, null, null, List.of(terms))), null, null);
    }

    private static RealmExport resource(String resourceId) {
        return of(null, null, null,
                List.of(new RealmExport.ExternalIdRow(EXTERNAL_ID, 1L, "PERSON", resourceId, "hr", "P-1")), null);
    }

    private static RealmExport unit(String source, String timeZone, String dayStart) {
        return of(null, List.of(new RealmExport.Unit(UNIT, 1L, source, timeZone, dayStart, List.of(), List.of(),
                List.of(), null)), null, null, null);
    }

    private static RealmExport workPercent(String percent) {
        RealmExport.Terms terms = new RealmExport.Terms(TERMS, "2020-04-01", null, null, null, "ACTIVE", null,
                new BigDecimal(percent), null, Map.of());
        return of(null, null, List.of(new RealmExport.PeriodOfServiceRow(PERIOD_OF_SERVICE, 1L, PERIOD_OF_SERVICE,
                PERSON, UNIT, null,
                "2020-04-01", null, null, null, null, null, List.of(terms))), null, null);
    }

    private static RealmExport terms(String validFrom, String contractEndDate) {
        return terms(validFrom, null, contractEndDate);
    }

    private static RealmExport terms(String validFrom, String validTo, String contractEndDate) {
        return terms(validFrom, validTo, contractEndDate, "ACTIVE");
    }

    private static RealmExport terms(String validFrom, String validTo, String contractEndDate, String status) {
        RealmExport.Terms terms = new RealmExport.Terms(TERMS, validFrom, validTo, null, null, status, null, null,
                contractEndDate, Map.of());
        return of(null, null, List.of(new RealmExport.PeriodOfServiceRow(PERIOD_OF_SERVICE, 1L, PERIOD_OF_SERVICE,
                PERSON, UNIT, null,
                "2020-04-01", null, null, null, null, null, List.of(terms))), null, null);
    }

    private static RealmExport names(String validFrom, String validTo) {
        return names(validFrom, validTo, "ja");
    }

    private static RealmExport names(String validFrom, String validTo, String primaryLanguage) {
        return new RealmExport(RealmExport.FORMAT, null, List.of(new RealmExport.Item(ITEM, 1L, "JOB_TITLE", "chief",
                0, Map.of(), true, false, false, false, false, List.of(new RealmExport.ItemNames(ITEM_NAMES, validFrom,
                        validTo, primaryLanguage, Map.of("ja", new RefItemName("Chief")))))), null, null, null, null,
                null, null, null, null, null, null, null, null);
    }

    private static RealmExport person(String primaryLanguage, Map<String, PersonName> names) {
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, List.of(new RealmExport.PersonRow(
                PERSON, 1L, null, primaryLanguage, names, Map.of(), null, null)), null, null, null, null, null, null,
                null, null);
    }

    private static RealmExport person(String id) {
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, List.of(new RealmExport.PersonRow(
                id, 1L, null, null, null, Map.of(), null, null)), null, null, null, null, null, null, null, null);
    }

    private static RealmExport unitVersion(String id) {
        return of(null, List.of(new RealmExport.Unit(UNIT, 1L, null, null, null, List.of(new RealmExport.Version(id,
                "2020-04-01", null, null, null, null, null, null, null, 0, Map.of())), List.of(), List.of(), null)),
                null, null, null);
    }

    private static RealmExport assignment(String assignmentId, String rowId) {
        RealmExport.Period period = new RealmExport.Period(rowId, PERIOD_OF_SERVICE, UNIT, "2020-04-01", null, null,
                null, null, null, null, false, true, null, 0, Map.of(), null);
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, null, null,
                List.of(new RealmExport.AssignmentRows(assignmentId, 1L, List.of(period))), null, null, null, null,
                null, null);
    }

    private static RealmExport erasure(String erasedAt) {
        return erasure(PERSON, erasedAt);
    }

    private static RealmExport erasure(String personId, String erasedAt) {
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, null, null, null, null, null, null,
                null, null, List.of(new RealmExport.Erasure(personId, erasedAt)));
    }

    private static RealmExport externalId(String value) {
        return of(null, null, null,
                List.of(new RealmExport.ExternalIdRow(EXTERNAL_ID, 1L, "PERSON", PERSON, "hr", value)), null);
    }

    private static RealmExport order(String externalReference) {
        return order(externalReference, "2024-03-01T00:00:00Z", null);
    }

    private static RealmExport order(String externalReference, String createdAt, String announcedAt) {
        return order(null, externalReference, createdAt, announcedAt);
    }

    private static RealmExport noted(String note) {
        return order(note, null, "2024-03-01T00:00:00Z", null);
    }

    private static RealmExport order(String note, String externalReference, String createdAt, String announcedAt) {
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, null, null, null, null, null, null,
                null, List.of(new RealmExport.Order(ORDER, 1L, null, null, "April", note, null, "2024-04-01", null,
                        null, externalReference, createdAt, announcedAt, null)), null);
    }

    private static RealmExport masked(String maskedAt) {
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, List.of(new RealmExport.PersonRow(
                PERSON, 1L, null, null, null, Map.of(), null, maskedAt)), null, null, null, null, null, null, null,
                null);
    }

    private static RealmExport attribute(String name) {
        return of(null, null, null, null, List.of(new RealmExport.Definition(DEFINITION, 1L, "PERSON", name, "STRING",
                null, false, false)));
    }

    private static RealmExport link(String hierarchy) {
        return of(List.of(new RealmExport.HierarchyRow(HIERARCHY, 1L, "project", "Project")), List.of(
                new RealmExport.Unit(UNIT, 1L, null, null, null, List.of(), List.of(), List.of(), null),
                new RealmExport.Unit(CHILD, 1L, null, null, null, List.of(), List.of(new RealmExport.Parent(LINK,
                        hierarchy, UNIT, "2020-04-01", null)), List.of(), null)), null, null, null);
    }

    private static void check(RealmExport document) {
        RestoreCheck.requireValues(document, list -> LENGTHS, NOW);
    }

    private static void assertBadValue(RealmExport document, String list, String id, String field) {
        FuhitoException e = assertThrows(FuhitoException.class, () -> check(document));
        assertEquals("restore.bad_value", e.errorCode());
        assertEquals(Map.of("list", list, "id", id, "field", field), e.messageParams());
    }

    private static void assertBroken(RealmExport document, String list, String id, String field, String rule) {
        FuhitoException e = assertThrows(FuhitoException.class, () -> check(document));
        assertEquals("restore.bad_value", e.errorCode());
        assertEquals(Map.of("list", list, "id", id, "field", field, "rule", rule), e.messageParams());
    }

    @Test
    void aTextFitsItsColumnByCharacters() {
        assertDoesNotThrow(() -> check(hierarchy("c".repeat(64), "𠮷".repeat(255))));
        assertBadValue(hierarchy("c".repeat(65), "Project"), "hierarchies", HIERARCHY, "code");
        assertBadValue(hierarchy("project", "𠮷".repeat(256)), "hierarchies", HIERARCHY, "name");
        assertBadValue(unit("s".repeat(65), null, null), "org-units", UNIT, "source");
    }

    @Test
    void aValueBreaksTheRuleOfItsWrite() {
        assertBadValue(hierarchy("a b", "Project"), "hierarchies", HIERARCHY, "code");
        assertBadValue(unit("h r", null, null), "org-units", UNIT, "source");
        assertBadValue(unit(null, "Mars/Base", null), "org-units", UNIT, "timeZone");
        assertBadValue(unit(null, null, "9am"), "org-units", UNIT, "dayStart");
        assertBadValue(workPercent("1000"), "employment-terms", TERMS, "workPercent");
        assertBadValue(externalId("x".repeat(256)), "external-ids", EXTERNAL_ID, "externalId");
        assertBadValue(attribute(" beds"), "attribute-definitions", DEFINITION, "name");
        assertDoesNotThrow(() -> check(unit("hr", "Asia/Tokyo", "04:00")));
        assertDoesNotThrow(() -> check(workPercent("100.00")));
        assertDoesNotThrow(() -> check(externalId("x".repeat(255))));
        assertDoesNotThrow(() -> check(externalId("😀".repeat(255))));
        assertBadValue(externalId("😀".repeat(256)), "external-ids", EXTERNAL_ID, "externalId");
        assertDoesNotThrow(() -> check(noted("😀".repeat(4000))));
        assertBadValue(noted("😀".repeat(4001)), "change-orders", ORDER, "note");
    }

    @Test
    void aDateOrATimeIsOneThatAWriteTakes() {
        for (String date : List.of("-5000-01-01", "+10000-01-01", "0000-12-31", "someday")) {
            assertBadValue(terms(date, null), "employment-terms", TERMS, "validFrom");
            assertBadValue(terms("2020-04-01", date), "employment-terms", TERMS, "contractEndDate");
            assertBadValue(erasure(date + "T00:00:00Z"), "erasures", PERSON, "erasedAt");
        }
        assertDoesNotThrow(() -> check(terms("0001-01-01", "9999-12-31")));
        assertDoesNotThrow(() -> check(erasure("0001-01-01T00:00:00Z")));
        assertDoesNotThrow(() -> RestoreCheck.requireValues(erasure("9999-12-31T23:59:59.999999Z"),
                list -> LENGTHS, Instant.MAX));
    }

    // Each time is of something that happened. The server writes it from its clock, so no export has one after the
    // time of the restore.
    @Test
    void aTimeIsNotAfterTheTimeOfTheRestore() {
        String now = NOW.toString();
        String later = "2026-01-01T00:00:00.000001Z";
        assertDoesNotThrow(() -> check(erasure(now)));
        assertDoesNotThrow(() -> check(masked(now)));
        assertDoesNotThrow(() -> check(order(null, now, now)));
        assertBadValue(erasure(later), "erasures", PERSON, "erasedAt");
        assertBadValue(masked(later), "people", PERSON, "maskedAt");
        assertBadValue(order(null, later, null), "change-orders", ORDER, "createdAt");
        assertBadValue(order(null, now, later), "change-orders", ORDER, "announcedAt");
        assertBadValue(order(null, now, "2099-01-01T00:00:00Z"), "change-orders", ORDER, "announcedAt");
    }

    // An export gives a time in UTC with Z, and with 3 or 6 digits of a second when it has a fraction.
    @Test
    void aTimeIsInTheFormThatAnExportGives() {
        for (String time : List.of("2024-03-01T00:00:00Z", "2024-03-01T00:00:00.120Z", "2024-03-01T00:00:00.000100Z",
                "2024-03-01T00:00:00.123456Z")) {
            assertDoesNotThrow(() -> check(erasure(time)), time);
        }
        for (String time : List.of("2024-03-01T09:00:00+09:00", "2024-03-01T00:00:00+00:00",
                "2024-03-01T00:00:00.123456789Z", "2024-03-01T00:00:00.1234567Z", "2024-03-01T00:00:00.12Z",
                "2024-03-01T00:00:00.000Z", "2024-03-01T00:00:00.123000Z", "2024-03-01t00:00:00z",
                "2024-02-29T24:00:00Z", "2024-03-01T23:59:60Z")) {
            assertBadValue(erasure(time), "erasures", PERSON, "erasedAt");
        }
    }

    @Test
    void aPeriodEndsAfterItStarts() {
        assertBadValue(terms("2021-04-01", "2020-04-01", null), "employment-terms", TERMS, "validTo");
        assertBadValue(terms("2020-04-01", "2020-04-01", null), "employment-terms", TERMS, "validTo");
        assertDoesNotThrow(() -> check(terms("2020-04-01", "2020-04-02", null)));
        assertBadValue(names("2020-04-01", "2020-04-01"), "ref-item-names", ITEM_NAMES, "validTo");
        assertDoesNotThrow(() -> check(names(null, "0001-01-01")));
    }

    @Test
    void aChoiceIsOneThatAWriteTakes() {
        assertBroken(terms("2020-04-01", null, null, "RETIRED"), "employment-terms", TERMS, "status",
                "invalid.choice");
        assertDoesNotThrow(() -> check(terms("2020-04-01", null, null, "ON_LEAVE")));
    }

    @Test
    void theNamesOfARowAreOnesThatAWriteTakes() {
        assertBroken(names(null, null, "en"), "ref-item-names", ITEM_NAMES, "primaryLanguage",
                "invalid.primary_language");
        assertBroken(person(null, Map.of("ja", new PersonName("Hanako", null))), "people", PERSON, "primaryLanguage",
                "invalid.required");
        assertDoesNotThrow(() -> check(person(null, null)));
    }

    @Test
    void aNameAndAnExternalIdHaveTheFormOfAWrite() {
        assertBadValue(hierarchy("project", "My\nProject"), "hierarchies", HIERARCHY, "name");
        assertBadValue(externalId("P\u200B1"), "external-ids", EXTERNAL_ID, "externalId");
        assertBadValue(externalId("\u30D5\u3099"), "external-ids", EXTERNAL_ID, "externalId");
        assertBroken(person("ja", Map.of("ja", new PersonName("Ha\tnako", null))), "people", PERSON, "names.ja.name",
                "invalid.hidden_character");
        assertDoesNotThrow(() -> check(externalId("\u30D6")));
    }

    @Test
    void aTextHasNoSpacesAroundItAsInAWrite() {
        assertBadValue(hierarchy("project", "Project "), "hierarchies", HIERARCHY, "name");
        assertBadValue(unit(null, " Asia/Tokyo", null), "org-units", UNIT, "timeZone");
        assertBadValue(unit(null, null, "04:00 "), "org-units", UNIT, "dayStart");
        assertBadValue(externalId("P-1\n"), "external-ids", EXTERNAL_ID, "externalId");
        assertBadValue(order("　DOC-9"), "change-orders", ORDER, "externalReference");
        assertBroken(person("ja", Map.of("ja", new PersonName(" Hanako", null))), "people", PERSON, "names.ja.name",
                "invalid.surrounding_space");
        assertBroken(person("ja", Map.of("ja", new PersonName("Hanako", "はなこ　"))), "people", PERSON,
                "names.ja.phoneticName", "invalid.surrounding_space");
        assertDoesNotThrow(() -> check(hierarchy("project", "My Project")));
        assertDoesNotThrow(() -> check(externalId("P 1")));
        assertDoesNotThrow(() -> check(order("DOC 9")));
    }

    @Test
    void aLanguageTagIsStoredAsTheDocumentHasIt() {
        assertDoesNotThrow(() -> check(person("JA", Map.of("JA", new PersonName("Hanako", null)))));
        assertDoesNotThrow(() -> check(person("en-us", Map.of("en-us", new PersonName("Hanako Yamada", null)))));
        assertDoesNotThrow(() -> check(person("iw", Map.of("iw", new PersonName("Hanako", null)))));
        assertBroken(names(null, null, "JA"), "ref-item-names", ITEM_NAMES, "primaryLanguage",
                "invalid.primary_language");
        assertBroken(person("ja", Map.of("JA", new PersonName("Hanako", null))), "people", PERSON, "primaryLanguage",
                "invalid.primary_language");
        Map<String, PersonName> twice = new LinkedHashMap<>();
        twice.put("ja", new PersonName("花子", null));
        twice.put("JA", new PersonName("Hanako", null));
        assertBroken(person("ja", twice), "people", PERSON, "names.JA", "invalid.duplicate_language");
    }

    // A cursor joins its values with "__", a path names a resource by its ID, and "count" is a path of its own.
    @ParameterizedTest
    @ValueSource(strings = {"a__b", "count", "a/b", "x?y", "h-1", "1-2-3-4-5",
            "9B2F4E0A-6C1D-4F3B-8A7E-5D2C1B0A9F8E", "9b2f4e0a6c1d4f3b8a7e5d2c1b0a9f8e",
            "{9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8e}", "9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8g"})
    void anIdHasTheFormThatTheExtensionGivesToANewResource(String id) {
        assertBadValue(hierarchy(id), "hierarchies", id, "id");
        assertBadValue(link(id, UNIT), "org-unit-parents", id, "id");
        assertBadValue(link(LINK, id), "org-unit-parents", LINK, "parentId");
        assertBadValue(unitVersion(id), "org-unit-versions", id, "id");
        assertBadValue(person(id), "people", id, "id");
        assertBadValue(termsOf(id, PERIOD_OF_SERVICE), "employment-terms", id, "id");
        assertBadValue(termsOf(TERMS, id), "periods-of-service", id, "id");
        assertBadValue(assignment(id, ROW), "assignments", id, "assignmentId");
        assertBadValue(assignment(ASSIGNMENT, id), "assignments", id, "rowId");
        assertBadValue(erasure(id, "2024-03-01T00:00:00Z"), "erasures", id, "personId");
        assertBadValue(resource(id), "external-ids", EXTERNAL_ID, "resourceId");
    }

    @Test
    void anIdOfAnotherSystemHasAnyForm() {
        assertDoesNotThrow(() -> check(externalId("a__b")));
        assertDoesNotThrow(() -> check(externalId("count")));
    }

    @Test
    void aPeriodOfServiceHasOneEmployer() {
        RealmExport document = new RealmExport(RealmExport.FORMAT, null, null, null, null, null, List.of(
                new RealmExport.PersonRow(PERSON, 1L, null, null, null, Map.of(), null, null)), List.of(
                new RealmExport.PeriodOfServiceRow(PERIOD_OF_SERVICE, 1L, PERIOD_OF_SERVICE, PERSON, UNIT, "agency",
                "2020-04-01", null,
                null, null,
                        null, null, List.of())), null, null, null, null, null, null, null);

        FuhitoException e = assertThrows(FuhitoException.class, () -> RestoreCheck.requireReferences(document));
        assertEquals("restore.bad_value", e.errorCode());
        assertEquals(Map.of("list", "periods-of-service", "id", PERIOD_OF_SERVICE, "field", "externalEmployerId",
                "rule", "period_of_service.employer_twice"), e.messageParams());
    }

    @Test
    void aUnitGivesTheListsOfItsParentsAndSuccessors() {
        assertBadValue(of(null, List.of(new RealmExport.Unit(UNIT, 1L, null, null, null, List.of(), null, List.of(),
                null)), null, null, null), "org-units", UNIT, "parents");
        assertBadValue(of(null, List.of(new RealmExport.Unit(UNIT, 1L, null, null, null, List.of(), List.of(), null,
                null)), null, null, null), "org-units", UNIT, "successors");
    }

    @Test
    void aParentLinkNamesAHierarchyOfTheExportOrTheDefaultOne() {
        assertDoesNotThrow(() -> RestoreCheck.requireReferences(link("project")));
        assertDoesNotThrow(() -> RestoreCheck.requireReferences(link("default")));
        for (String code : List.of("race", "Project")) {
            FuhitoException e = assertThrows(FuhitoException.class, () -> RestoreCheck.requireReferences(link(code)));
            assertEquals("restore.reference_unknown", e.errorCode());
            assertEquals(Map.of("list", "org-units", "field", "hierarchy", "value", code), e.messageParams());
        }
    }
}
