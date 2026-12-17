package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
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
    private static final String ASSIGNMENT = idOf("a-1");
    private static final String CHILD = idOf("u-2");
    private static final String DEFINITION = idOf("d-1");
    private static final String PERIOD_OF_SERVICE = idOf("e-1");
    private static final String EXTERNAL_ID = idOf("x-1");
    private static final String HIERARCHY = idOf("h-1");
    private static final String ITEM = idOf("i-1");
    private static final String ITEM_NAMES = idOf("n-1");
    private static final String LINK = idOf("l-1");
    private static final String ORDER = idOf("o-1");
    private static final String PERSON = idOf("p-1");
    private static final String ROW = idOf("r-1");
    private static final String TERMS = idOf("t-1");
    private static final String UNIT = idOf("u-1");

    private static String idOf(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static RealmExport exportOf(List<RealmExport.HierarchyRow> hierarchies, List<RealmExport.Unit> units,
            List<RealmExport.PeriodOfServiceRow> periodsOfService, List<RealmExport.ExternalIdRow> externalIds,
            List<RealmExport.Definition> definitions) {
        return new RealmExport(RealmExport.FORMAT, null, null, definitions, hierarchies, units, null, periodsOfService,
                null, null, null, null, externalIds, null, null);
    }

    private static RealmExport hierarchyExport(String code, String name) {
        return exportOf(List.of(new RealmExport.HierarchyRow(HIERARCHY, 1L, code, name)), null, null, null, null);
    }

    private static RealmExport hierarchyExport(String id) {
        return exportOf(List.of(new RealmExport.HierarchyRow(id, 1L, "project", "Project")), null, null, null, null);
    }

    private static RealmExport linkExport(String id, String parentId) {
        return exportOf(null, List.of(new RealmExport.Unit(CHILD, 1L, null, null, null, List.of(),
                List.of(new RealmExport.Parent(id, "default", parentId, LocalDate.parse("2020-04-01"), null)),
                List.of(), null)), null,
                null, null);
    }

    private static RealmExport termsOf(String id, String periodOfServiceId) {
        RealmExport.Terms terms = new RealmExport.Terms(id, LocalDate.parse("2020-04-01"), null, null, null, "ACTIVE",
                null, null,
                null, Map.of());
        return exportOf(null, null, List.of(new RealmExport.PeriodOfServiceRow(periodOfServiceId, 1L, periodOfServiceId,
                PERSON, UNIT, null,
                LocalDate.parse("2020-04-01"), null, null, null, null, null, List.of(terms))), null, null);
    }

    private static RealmExport resourceExport(String resourceId) {
        return exportOf(null, null, null,
                List.of(new RealmExport.ExternalIdRow(EXTERNAL_ID, 1L, "PERSON", resourceId, "hr", "P-1")), null);
    }

    private static RealmExport unitExport(String source, String timeZone, String dayStart) {
        return exportOf(null, List.of(new RealmExport.Unit(UNIT, 1L, source, timeZone, dayStart, List.of(), List.of(),
                List.of(), null)), null, null, null);
    }

    private static RealmExport workPercent(String percent) {
        RealmExport.Terms terms = new RealmExport.Terms(TERMS, LocalDate.parse("2020-04-01"), null, null, null,
                "ACTIVE", null,
                new BigDecimal(percent), null, Map.of());
        return exportOf(null, null, List.of(new RealmExport.PeriodOfServiceRow(PERIOD_OF_SERVICE, 1L, PERIOD_OF_SERVICE,
                PERSON, UNIT, null,
                LocalDate.parse("2020-04-01"), null, null, null, null, null, List.of(terms))), null, null);
    }

    private static RealmExport termsExport(LocalDate validFrom, LocalDate contractEndDate) {
        return termsExport(validFrom, null, contractEndDate);
    }

    private static RealmExport termsExport(LocalDate validFrom, LocalDate validTo, LocalDate contractEndDate) {
        return termsExport(validFrom, validTo, contractEndDate, "ACTIVE");
    }

    private static RealmExport termsExport(LocalDate validFrom, LocalDate validTo, LocalDate contractEndDate,
            String status) {
        RealmExport.Terms terms = new RealmExport.Terms(TERMS, validFrom, validTo, null, null, status, null, null,
                contractEndDate, Map.of());
        return exportOf(null, null, List.of(new RealmExport.PeriodOfServiceRow(PERIOD_OF_SERVICE, 1L, PERIOD_OF_SERVICE,
                PERSON, UNIT, null,
                LocalDate.parse("2020-04-01"), null, null, null, null, null, List.of(terms))), null, null);
    }

    private static RealmExport namesExport(LocalDate validFrom, LocalDate validTo) {
        return namesExport(validFrom, validTo, "ja");
    }

    private static RealmExport namesExport(LocalDate validFrom, LocalDate validTo, String primaryLanguage) {
        return new RealmExport(RealmExport.FORMAT, null, List.of(new RealmExport.Item(ITEM, 1L, "JOB_TITLE", "chief",
                0, Map.of(), true, false, false, false, false, List.of(new RealmExport.ItemNames(ITEM_NAMES, validFrom,
                        validTo, primaryLanguage, Map.of("ja", new RefItemName("Chief")))))), null, null, null, null,
                null, null, null, null, null, null, null, null);
    }

    private static RealmExport personExport(String primaryLanguage, Map<String, PersonName> names) {
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, List.of(new RealmExport.PersonRow(
                PERSON, 1L, null, primaryLanguage, names, Map.of(), null, null)), null, null, null, null, null, null,
                null, null);
    }

    private static RealmExport personExport(String id) {
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, List.of(new RealmExport.PersonRow(
                id, 1L, null, null, null, Map.of(), null, null)), null, null, null, null, null, null, null, null);
    }

    private static RealmExport unitVersion(String id) {
        return exportOf(null, List.of(new RealmExport.Unit(UNIT, 1L, null, null, null,
                List.of(new RealmExport.Version(id, LocalDate.parse("2020-04-01"), null, null, null, null, null, null,
                null, 0,
                        Map.of())), List.of(), List.of(), null)),
                null, null, null);
    }

    private static RealmExport assignmentExport(String assignmentId, String rowId) {
        RealmExport.Period period = new RealmExport.Period(rowId, PERIOD_OF_SERVICE, UNIT,
                LocalDate.parse("2020-04-01"), null, null,
                null, null, null, null, false, true, null, 0, Map.of(), null);
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, null, null,
                List.of(new RealmExport.AssignmentRows(assignmentId, 1L, List.of(period))), null, null, null, null,
                null, null);
    }

    private static RealmExport erasureExport(String erasedAt) {
        return erasureExport(PERSON, erasedAt);
    }

    private static RealmExport erasureExport(String personId, String erasedAt) {
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, null, null, null, null, null, null,
                null, null, List.of(new RealmExport.Erasure(personId, erasedAt)));
    }

    private static RealmExport externalId(String value) {
        return exportOf(null, null, null,
                List.of(new RealmExport.ExternalIdRow(EXTERNAL_ID, 1L, "PERSON", PERSON, "hr", value)), null);
    }

    private static RealmExport orderExport(String externalReference) {
        return orderExport(externalReference, "2024-03-01T00:00:00Z", null);
    }

    private static RealmExport orderExport(String externalReference, String createdAt, String announcedAt) {
        return orderExport(null, externalReference, createdAt, announcedAt);
    }

    private static RealmExport notedOrderExport(String note) {
        return orderExport(note, null, "2024-03-01T00:00:00Z", null);
    }

    private static RealmExport orderExport(String note, String externalReference, String createdAt,
            String announcedAt) {
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, null, null, null, null, null, null,
                null, List.of(new RealmExport.Order(ORDER, 1L, null, null, "April", note, null,
                LocalDate.parse("2024-04-01"), null,
                        null, externalReference, createdAt, announcedAt, null)), null);
    }

    private static RealmExport maskedExport(String maskedAt) {
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, List.of(new RealmExport.PersonRow(
                PERSON, 1L, null, null, null, Map.of(), null, maskedAt)), null, null, null, null, null, null, null,
                null);
    }

    private static RealmExport attributeExport(String name) {
        return exportOf(null, null, null, null, List.of(new RealmExport.Definition(DEFINITION, 1L, "PERSON", name,
                "STRING", null, false, false)));
    }

    private static RealmExport linkExport(String hierarchy) {
        return exportOf(List.of(new RealmExport.HierarchyRow(HIERARCHY, 1L, "project", "Project")), List.of(
                new RealmExport.Unit(UNIT, 1L, null, null, null, List.of(), List.of(), List.of(), null),
                new RealmExport.Unit(CHILD, 1L, null, null, null, List.of(), List.of(new RealmExport.Parent(LINK,
                        hierarchy, UNIT, LocalDate.parse("2020-04-01"), null)), List.of(), null)), null, null, null);
    }

    private static void checkDocument(RealmExport document) {
        RestoreCheck.requireValues(document, list -> LENGTHS, NOW);
    }

    private static void assertBadValue(RealmExport document, String list, String id, String field) {
        FuhitoException e = assertThrows(FuhitoException.class, () -> checkDocument(document));
        assertEquals("restore.bad_value", e.errorCode());
        assertEquals(Map.of("list", list, "id", id, "field", field), e.messageParams());
    }

    private static void assertBroken(RealmExport document, String list, String id, String field, String rule) {
        FuhitoException e = assertThrows(FuhitoException.class, () -> checkDocument(document));
        assertEquals("restore.bad_value", e.errorCode());
        assertEquals(Map.of("list", list, "id", id, "field", field, "rule", rule), e.messageParams());
    }

    @Test
    void aTextFitsItsColumnByCharacters() {
        assertDoesNotThrow(() -> checkDocument(hierarchyExport("c".repeat(64), "𠮷".repeat(255))));
        assertBadValue(hierarchyExport("c".repeat(65), "Project"), "hierarchies", HIERARCHY, "code");
        assertBadValue(hierarchyExport("project", "𠮷".repeat(256)), "hierarchies", HIERARCHY, "name");
        assertBadValue(unitExport("s".repeat(65), null, null), "org-units", UNIT, "source");
    }

    @Test
    void aValueBreaksTheRuleOfItsWrite() {
        assertBadValue(hierarchyExport("a b", "Project"), "hierarchies", HIERARCHY, "code");
        assertBadValue(unitExport("h r", null, null), "org-units", UNIT, "source");
        assertBadValue(unitExport(null, "Mars/Base", null), "org-units", UNIT, "timeZone");
        assertBadValue(unitExport(null, null, "9am"), "org-units", UNIT, "dayStart");
        assertBadValue(workPercent("1000"), "employment-terms", TERMS, "workPercent");
        assertBadValue(externalId("x".repeat(256)), "external-ids", EXTERNAL_ID, "externalId");
        assertBadValue(attributeExport(" beds"), "attribute-definitions", DEFINITION, "name");
        assertDoesNotThrow(() -> checkDocument(unitExport("hr", "Asia/Tokyo", "04:00")));
        assertDoesNotThrow(() -> checkDocument(workPercent("100.00")));
        assertDoesNotThrow(() -> checkDocument(externalId("x".repeat(255))));
        assertDoesNotThrow(() -> checkDocument(externalId("😀".repeat(255))));
        assertBadValue(externalId("😀".repeat(256)), "external-ids", EXTERNAL_ID, "externalId");
        assertDoesNotThrow(() -> checkDocument(notedOrderExport("😀".repeat(4000))));
        assertBadValue(notedOrderExport("😀".repeat(4001)), "change-orders", ORDER, "note");
    }

    // The reader of the document takes only a date that a write takes.
    @Test
    void aTimeIsOneThatAWriteTakes() {
        for (String date : List.of("-5000-01-01", "+10000-01-01", "0000-12-31", "someday")) {
            assertBadValue(erasureExport(date + "T00:00:00Z"), "erasures", PERSON, "erasedAt");
        }
        assertDoesNotThrow(() -> checkDocument(termsExport(LocalDate.parse("0001-01-01"),
                LocalDate.parse("9999-12-31"))));
        assertDoesNotThrow(() -> checkDocument(erasureExport("0001-01-01T00:00:00Z")));
        assertDoesNotThrow(() -> RestoreCheck.requireValues(erasureExport("9999-12-31T23:59:59.999999Z"),
                list -> LENGTHS, Instant.MAX));
    }

    // Each time is of something that happened. The server writes it from its clock, so no export has one after the
    // time of the restore.
    @Test
    void aTimeIsNotAfterTheTimeOfTheRestore() {
        String now = NOW.toString();
        String later = "2026-01-01T00:00:00.000001Z";
        assertDoesNotThrow(() -> checkDocument(erasureExport(now)));
        assertDoesNotThrow(() -> checkDocument(maskedExport(now)));
        assertDoesNotThrow(() -> checkDocument(orderExport(null, now, now)));
        assertBadValue(erasureExport(later), "erasures", PERSON, "erasedAt");
        assertBadValue(maskedExport(later), "people", PERSON, "maskedAt");
        assertBadValue(orderExport(null, later, null), "change-orders", ORDER, "createdAt");
        assertBadValue(orderExport(null, now, later), "change-orders", ORDER, "announcedAt");
        assertBadValue(orderExport(null, now, "2099-01-01T00:00:00Z"), "change-orders", ORDER, "announcedAt");
    }

    // An export gives a time in UTC with Z, and with 3 or 6 digits of a second when it has a fraction.
    @Test
    void aTimeIsInTheFormThatAnExportGives() {
        for (String time : List.of("2024-03-01T00:00:00Z", "2024-03-01T00:00:00.120Z", "2024-03-01T00:00:00.000100Z",
                "2024-03-01T00:00:00.123456Z")) {
            assertDoesNotThrow(() -> checkDocument(erasureExport(time)), time);
        }
        for (String time : List.of("2024-03-01T09:00:00+09:00", "2024-03-01T00:00:00+00:00",
                "2024-03-01T00:00:00.123456789Z", "2024-03-01T00:00:00.1234567Z", "2024-03-01T00:00:00.12Z",
                "2024-03-01T00:00:00.000Z", "2024-03-01T00:00:00.123000Z", "2024-03-01t00:00:00z",
                "2024-02-29T24:00:00Z", "2024-03-01T23:59:60Z")) {
            assertBadValue(erasureExport(time), "erasures", PERSON, "erasedAt");
        }
    }

    @Test
    void aPeriodEndsAfterItStarts() {
        assertBadValue(termsExport(LocalDate.parse("2021-04-01"), LocalDate.parse("2020-04-01"), null),
                "employment-terms", TERMS, "validTo");
        assertBadValue(termsExport(LocalDate.parse("2020-04-01"), LocalDate.parse("2020-04-01"), null),
                "employment-terms", TERMS, "validTo");
        assertDoesNotThrow(() -> checkDocument(termsExport(LocalDate.parse("2020-04-01"),
                LocalDate.parse("2020-04-02"), null)));
        assertBadValue(namesExport(LocalDate.parse("2020-04-01"), LocalDate.parse("2020-04-01")), "ref-item-names",
                ITEM_NAMES, "validTo");
        assertDoesNotThrow(() -> checkDocument(namesExport(null, LocalDate.parse("0001-01-01"))));
    }

    @Test
    void aChoiceIsOneThatAWriteTakes() {
        assertBroken(termsExport(LocalDate.parse("2020-04-01"), null, null, "RETIRED"), "employment-terms", TERMS,
                "status",
                "invalid.choice");
        assertDoesNotThrow(() -> checkDocument(termsExport(LocalDate.parse("2020-04-01"), null, null, "ON_LEAVE")));
    }

    @Test
    void theNamesOfARowAreOnesThatAWriteTakes() {
        assertBroken(namesExport(null, null, "en"), "ref-item-names", ITEM_NAMES, "primaryLanguage",
                "invalid.primary_language");
        assertBroken(personExport(null, Map.of("ja", new PersonName("Hanako", null))), "people", PERSON,
                "primaryLanguage", "invalid.required");
        assertDoesNotThrow(() -> checkDocument(personExport(null, null)));
    }

    @Test
    void aNameAndAnExternalIdHaveTheFormOfAWrite() {
        assertBadValue(hierarchyExport("project", "My\nProject"), "hierarchies", HIERARCHY, "name");
        assertBadValue(externalId("P\u200B1"), "external-ids", EXTERNAL_ID, "externalId");
        assertBadValue(externalId("\u30D5\u3099"), "external-ids", EXTERNAL_ID, "externalId");
        assertBroken(personExport("ja", Map.of("ja", new PersonName("Ha\tnako", null))), "people", PERSON,
                "names.ja.name", "invalid.hidden_character");
        assertDoesNotThrow(() -> checkDocument(externalId("\u30D6")));
    }

    @Test
    void aTextHasNoSpacesAroundItAsInAWrite() {
        assertBadValue(hierarchyExport("project", "Project "), "hierarchies", HIERARCHY, "name");
        assertBadValue(unitExport(null, " Asia/Tokyo", null), "org-units", UNIT, "timeZone");
        assertBadValue(unitExport(null, null, "04:00 "), "org-units", UNIT, "dayStart");
        assertBadValue(externalId("P-1\n"), "external-ids", EXTERNAL_ID, "externalId");
        assertBadValue(orderExport("　DOC-9"), "change-orders", ORDER, "externalReference");
        assertBroken(personExport("ja", Map.of("ja", new PersonName(" Hanako", null))), "people", PERSON,
                "names.ja.name", "invalid.surrounding_space");
        assertBroken(personExport("ja", Map.of("ja", new PersonName("Hanako", "はなこ　"))), "people", PERSON,
                "names.ja.phoneticName", "invalid.surrounding_space");
        assertDoesNotThrow(() -> checkDocument(hierarchyExport("project", "My Project")));
        assertDoesNotThrow(() -> checkDocument(externalId("P 1")));
        assertDoesNotThrow(() -> checkDocument(orderExport("DOC 9")));
    }

    @Test
    void aLanguageTagIsStoredAsTheDocumentHasIt() {
        assertDoesNotThrow(() -> checkDocument(personExport("JA", Map.of("JA", new PersonName("Hanako", null)))));
        assertDoesNotThrow(() -> checkDocument(personExport("en-us",
                Map.of("en-us", new PersonName("Hanako Yamada", null)))));
        assertDoesNotThrow(() -> checkDocument(personExport("iw", Map.of("iw", new PersonName("Hanako", null)))));
        assertBroken(namesExport(null, null, "JA"), "ref-item-names", ITEM_NAMES, "primaryLanguage",
                "invalid.primary_language");
        assertBroken(personExport("ja", Map.of("JA", new PersonName("Hanako", null))), "people", PERSON,
                "primaryLanguage", "invalid.primary_language");
        Map<String, PersonName> twice = new LinkedHashMap<>();
        twice.put("ja", new PersonName("花子", null));
        twice.put("JA", new PersonName("Hanako", null));
        assertBroken(personExport("ja", twice), "people", PERSON, "names.JA", "invalid.duplicate_language");
    }

    // A cursor joins its values with "__", a path names a resource by its ID, and "count" is a path of its own.
    @ParameterizedTest
    @ValueSource(strings = {"a__b", "count", "a/b", "x?y", "h-1", "1-2-3-4-5",
            "9B2F4E0A-6C1D-4F3B-8A7E-5D2C1B0A9F8E", "9b2f4e0a6c1d4f3b8a7e5d2c1b0a9f8e",
            "{9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8e}", "9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8g"})
    void anIdHasTheFormThatTheExtensionGivesToANewResource(String id) {
        assertBadValue(hierarchyExport(id), "hierarchies", id, "id");
        assertBadValue(linkExport(id, UNIT), "org-unit-parents", id, "id");
        assertBadValue(linkExport(LINK, id), "org-unit-parents", LINK, "parentId");
        assertBadValue(unitVersion(id), "org-unit-versions", id, "id");
        assertBadValue(personExport(id), "people", id, "id");
        assertBadValue(termsOf(id, PERIOD_OF_SERVICE), "employment-terms", id, "id");
        assertBadValue(termsOf(TERMS, id), "periods-of-service", id, "id");
        assertBadValue(assignmentExport(id, ROW), "assignments", id, "assignmentId");
        assertBadValue(assignmentExport(ASSIGNMENT, id), "assignments", id, "rowId");
        assertBadValue(erasureExport(id, "2024-03-01T00:00:00Z"), "erasures", id, "personId");
        assertBadValue(resourceExport(id), "external-ids", EXTERNAL_ID, "resourceId");
    }

    @Test
    void anIdOfAnotherSystemHasAnyForm() {
        assertDoesNotThrow(() -> checkDocument(externalId("a__b")));
        assertDoesNotThrow(() -> checkDocument(externalId("count")));
    }

    @Test
    void aPeriodOfServiceHasOneEmployer() {
        RealmExport document = new RealmExport(RealmExport.FORMAT, null, null, null, null, null, List.of(
                new RealmExport.PersonRow(PERSON, 1L, null, null, null, Map.of(), null, null)), List.of(
                new RealmExport.PeriodOfServiceRow(PERIOD_OF_SERVICE, 1L, PERIOD_OF_SERVICE, PERSON, UNIT, "agency",
                LocalDate.parse("2020-04-01"), null,
                null, null,
                        null, null, List.of())), null, null, null, null, null, null, null);

        FuhitoException e = assertThrows(FuhitoException.class, () -> RestoreCheck.requireReferences(document));
        assertEquals("restore.bad_value", e.errorCode());
        assertEquals(Map.of("list", "periods-of-service", "id", PERIOD_OF_SERVICE, "field", "externalEmployerId",
                "rule", "period_of_service.employer_twice"), e.messageParams());
    }

    @Test
    void aUnitGivesTheListsOfItsParentsAndSuccessors() {
        assertBadValue(exportOf(null, List.of(new RealmExport.Unit(UNIT, 1L, null, null, null, List.of(), null,
                List.of(), null)), null, null, null), "org-units", UNIT, "parents");
        assertBadValue(exportOf(null, List.of(new RealmExport.Unit(UNIT, 1L, null, null, null, List.of(), List.of(),
                null, null)), null, null, null), "org-units", UNIT, "successors");
    }

    @Test
    void aParentLinkNamesAHierarchyOfTheExportOrTheDefaultOne() {
        assertDoesNotThrow(() -> RestoreCheck.requireReferences(linkExport("project")));
        assertDoesNotThrow(() -> RestoreCheck.requireReferences(linkExport("default")));
        for (String code : List.of("race", "Project")) {
            FuhitoException e = assertThrows(FuhitoException.class,
                    () -> RestoreCheck.requireReferences(linkExport(code)));
            assertEquals("restore.reference_unknown", e.errorCode());
            assertEquals(Map.of("list", "org-units", "field", "hierarchy", "value", code), e.messageParams());
        }
    }
}
