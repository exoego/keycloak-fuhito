package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.ItemNames.englishNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefItemServiceTest {

    private final MemoryRefItemStore store = new MemoryRefItemStore();
    private final RefItemService service = new RefItemService(store);

    private RefItem createItem(String code, Integer displayOrder) {
        return service.createItem(RefKind.UNIT_TYPE, TestIds.anyRefItemCode(code),
                new RefItemValues(TestIds.languageOf("en"), englishNames(code + " name"), displayOrder, null));
    }

    private static String nameOf(RefItem item) {
        return item.names().primaryValue().name();
    }

    @Test
    void createsAnActiveItemWithDefaults() {
        RefItem item = createItem("hospital", null);

        assertEquals(36, item.id().value().length());
        assertEquals(RefKind.UNIT_TYPE.kindCode(), item.kind());
        assertTrue(item.kind().isCodeOf(RefKind.UNIT_TYPE));
        assertEquals(TestIds.anyRefItemCode("hospital"), item.code());
        assertEquals(ItemNames.localizedEnglish("hospital name"), item.names());
        assertEquals(0, item.displayOrder());
        assertEquals(Map.of(), item.attributes());
        assertTrue(item.active());
        assertEquals(item, service.getItem(item.id()));
    }

    @Test
    void keepsTheNamesOfEachLanguageAndAttributes() {
        RefItem item = service.createItem(RefKind.UNIT_TYPE, TestIds.anyRefItemCode("ward"),
                new RefItemValues(TestIds.languageOf("ja"),
                        Map.of(TestIds.languageOf("ja"), new RefItemName("病棟"), TestIds.languageOf("en-US"),
                                new RefItemName("Ward")),
                        3, Map.of("beds", true)));

        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new RefItemName("病棟"),
                TestIds.languageOf("en-US"), new RefItemName("Ward"))), item.names());
        assertEquals("Ward", item.names().valueIn(TestIds.languageOf("en-US")).name());
        assertEquals("病棟", item.names().valueIn(TestIds.languageOf("fr")).name());
        assertEquals(3, item.displayOrder());
        assertEquals(Map.of("beds", true), item.attributes());
    }

    @Test
    void rejectsACodeThatIsTaken() {
        createItem("hospital", null);

        FuhitoException e = assertThrows(FuhitoException.class, () -> createItem("hospital", null));

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("ref_item.code_taken", e.errorCode());
        assertEquals(Map.of("kind", "UNIT_TYPE", "code", "hospital"), e.messageParams());
    }

    @Test
    void rejectsBadValues() {
        assertEquals("invalid.required", assertThrows(FuhitoException.class,
                () -> service.createItem(null, TestIds.anyRefItemCode("a"),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("A"), null, null))).errorCode());
        assertEquals("invalid.name", assertThrows(FuhitoException.class,
                () -> service.createItem(RefKind.UNIT_TYPE, TestIds.anyRefItemCode("a"),
                        new RefItemValues(TestIds.languageOf("en"), englishNames(" "), null, null))).errorCode());
        assertEquals("invalid.required", assertThrows(FuhitoException.class,
                () -> service.createItem(RefKind.UNIT_TYPE, TestIds.anyRefItemCode("a"),
                        new RefItemValues(TestIds.languageOf("en"), null, null, null))).errorCode());
        FuhitoException primary = assertThrows(FuhitoException.class,
                () -> service.createItem(RefKind.UNIT_TYPE, TestIds.anyRefItemCode("a"),
                        new RefItemValues(TestIds.languageOf("ja"), englishNames("A"), null, null)));
        assertEquals("invalid.primary_language", primary.errorCode());
        assertEquals("invalid.required", assertThrows(FuhitoException.class,
                () -> service.listItems(TestIds.refKindCode((String) null), false, null,
                Page.ofRequest(null, null))).errorCode());
    }

    @Test
    void listsByDisplayOrderThenCodeWithoutInactiveItems() {
        RefItem b = createItem("b", 1);
        RefItem a = createItem("a", 1);
        RefItem first = createItem("z", 0);
        RefItem inactive = createItem("off", 0);
        service.updateItem(inactive.id(), new RefItemValues(TestIds.languageOf("en"), englishNames("off"), 0, null),
                false);

        assertEquals(List.of(first, a, b), service.listItems(RefKind.UNIT_TYPE, false, Page.ofRequest(null, null)));
        assertEquals(4, service.listItems(RefKind.UNIT_TYPE, true, Page.ofRequest(null, null)).size());
        assertEquals(List.of(a), service.listItems(RefKind.UNIT_TYPE, false, Page.ofRequest(1, 1)));
    }

    @Test
    void updatesEverythingButKindAndCode() {
        RefItem item = createItem("dept", 5);
        Map<Locale, RefItemName> names = Map.of(TestIds.languageOf("ja"), new RefItemName("部"),
                TestIds.languageOf("en"), new RefItemName("Department"));

        RefItem changed = service.updateItem(item.id(),
                new RefItemValues(TestIds.languageOf("ja"), names, 7, Map.of("k", "v")), false);

        assertEquals(item.id(), changed.id());
        assertEquals(TestIds.anyRefItemCode("dept"), changed.code());
        assertEquals(new Localized<>(TestIds.languageOf("ja"), names), changed.names());
        assertEquals(7, changed.displayOrder());
        assertEquals(Map.of("k", "v"), changed.attributes());
        assertFalse(changed.active());
        assertEquals(changed, service.getItem(item.id()));
    }

    @Test
    void updateFallsBackToDefaults() {
        RefItem item = service.createItem(RefKind.UNIT_TYPE, TestIds.anyRefItemCode("dept"),
                new RefItemValues(TestIds.languageOf("ja"),
                        Map.of(TestIds.languageOf("ja"), new RefItemName("部"), TestIds.languageOf("en"),
                                new RefItemName("Dept")),
                        5, Map.of("k", "v")));

        RefItem changed = service.updateItem(item.id(),
                new RefItemValues(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new RefItemName("部")),
                        null, null),
                null);

        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new RefItemName("部")), changed.names());
        assertEquals(0, changed.displayOrder());
        assertEquals(Map.of(), changed.attributes());
        assertTrue(changed.active());
    }

    @Test
    void onlyAUnitTypeHasACategory() {
        RefItem company = service.createItem(RefKind.UNIT_TYPE, TestIds.anyRefItemCode("company"),
                new RefItemValues(TestIds.languageOf("en"), englishNames("Company"), null, null),
                new RefItemService.Marks(UnitCategory.LEGAL_ENTITY, null));
        RefItem ward = service.createItem(RefKind.UNIT_TYPE, TestIds.anyRefItemCode("ward"),
                new RefItemValues(TestIds.languageOf("en"), englishNames("Ward"), null, null),
                RefItemService.Marks.NONE);

        assertEquals(UnitCategory.LEGAL_ENTITY, company.unitCategory());
        assertEquals(UnitCategory.ORDINARY_UNIT, ward.unitCategory());
        assertEquals(UnitCategory.LEGAL_ENTITY, service.getItem(company.id()).unitCategory());

        // A change that does not speak about the mark keeps it. A change that does can take it away.
        assertEquals(UnitCategory.LEGAL_ENTITY,
                service.updateItem(company.id(),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("Corporation"), null, null),
                        null).unitCategory());
        assertEquals(UnitCategory.ORDINARY_UNIT,
                service.updateItem(company.id(),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("Corporation"), null, null), null,
                        RefItemService.Marks.NONE, null).unitCategory());
        assertEquals(UnitCategory.LEGAL_ENTITY,
                service.updateItem(ward.id(),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("Ward"), null, null), null,
                        new RefItemService.Marks(UnitCategory.LEGAL_ENTITY, null), null).unitCategory());

        FuhitoException wrongKind = assertThrows(FuhitoException.class,
                () -> service.createItem(RefKind.OCCUPATION, TestIds.anyRefItemCode("nurse"),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("Nurse"), null, null),
                        new RefItemService.Marks(UnitCategory.LEGAL_ENTITY, null)));
        assertEquals(FuhitoException.Reason.INVALID, wrongKind.failureReason());
        assertEquals("ref_item.unit_category_kind", wrongKind.errorCode());
        RefItem grade = service.createItem(RefKind.GRADE, TestIds.anyRefItemCode("g1"),
                new RefItemValues(TestIds.languageOf("en"), englishNames("G1"), null, null), RefItemService.Marks.NONE);
        assertEquals("ref_item.unit_category_kind", assertThrows(FuhitoException.class,
                () -> service.updateItem(grade.id(),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("G1"), null, null), null,
                        new RefItemService.Marks(UnitCategory.LEGAL_ENTITY, null), null)).errorCode());
    }

    @Test
    void aUnitTypeKeepsItsMarkWhileItMakesAnEmployerALegalEntity() {
        RefItem company = service.createItem(RefKind.UNIT_TYPE, TestIds.anyRefItemCode("company"),
                new RefItemValues(TestIds.languageOf("en"), englishNames("Company"), null, null),
                new RefItemService.Marks(UnitCategory.LEGAL_ENTITY, null));
        store.typesOfEmployers.add(company.id());

        FuhitoException e = assertThrows(FuhitoException.class,
                () -> service.updateItem(company.id(),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("Company"), null, null), null,
                        RefItemService.Marks.NONE, null));
        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("ref_item.legal_entity_in_use", e.errorCode());
        assertEquals("ref_item.legal_entity_in_use", assertThrows(FuhitoException.class,
                () -> service.updateItem(company.id(),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("Company"), null, null), null,
                        RefItemService.Marks.NONE, null)).errorCode());
        // Every other change still works.
        assertEquals(UnitCategory.LEGAL_ENTITY,
                service.updateItem(company.id(),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("Corporation"), 5, null), null,
                        new RefItemService.Marks(UnitCategory.LEGAL_ENTITY, null), null).unitCategory());
        assertEquals(UnitCategory.LEGAL_ENTITY,
                service.updateItem(company.id(),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("Corporation"), null, null),
                        null).unitCategory());

        store.typesOfEmployers.clear();
        assertEquals(UnitCategory.ORDINARY_UNIT,
                service.updateItem(company.id(),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("Company"), null, null), null,
                        RefItemService.Marks.NONE, null).unitCategory());
    }

    @Test
    void deletesAnItem() {
        RefItem item = createItem("dept", null);

        service.deleteItem(item.id());

        FuhitoException e = assertThrows(FuhitoException.class, () -> service.getItem(item.id()));
        assertEquals(FuhitoException.Reason.NOT_FOUND, e.failureReason());
        assertEquals("ref_item.not_found", e.errorCode());
    }

    @Test
    void doesNotDeleteAnItemInUse() {
        RefItem item = createItem("dept", null);
        store.inUse.add(item.id());

        FuhitoException e = assertThrows(FuhitoException.class, () -> service.deleteItem(item.id()));

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("ref_item.in_use", e.errorCode());
        assertEquals(item, service.getItem(item.id()));
    }

    @Test
    void rejectsAnUnknownId() {
        assertEquals("ref_item.not_found",
                assertThrows(FuhitoException.class,
                () -> service.updateItem(itemId("nope"),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("x"), null, null), null)).errorCode());
        assertEquals("ref_item.not_found",
                assertThrows(FuhitoException.class, () -> service.deleteItem(itemId("nope"))).errorCode());
    }

    @Test
    void anUpdateCanSayThatTheItemStaysActive() {
        RefItem item = createItem("dept", 5);

        assertTrue(service.updateItem(item.id(),
                new RefItemValues(TestIds.languageOf("en"), englishNames("Department"), null, Map.of("k", "v")), true)
                .active());
    }

    @Test
    void onlyAnAssignmentKindMarksActingHeads() {
        RefItem acting = service.createItem(RefKind.ASSIGNMENT_KIND, TestIds.anyRefItemCode("acting"),
                new RefItemValues(TestIds.languageOf("en"), englishNames("Acting"), null, null),
                new RefItemService.Marks(null, true));

        assertTrue(acting.actingHead());
        assertTrue(service.updateItem(acting.id(),
                new RefItemValues(TestIds.languageOf("en"), englishNames("Acting"), null, null), null).actingHead());
        assertFalse(service.updateItem(acting.id(),
                new RefItemValues(TestIds.languageOf("en"), englishNames("Acting"), null, null), null,
                RefItemService.Marks.NONE, null).actingHead());
        assertEquals("ref_item.acting_head_kind", assertThrows(FuhitoException.class,
                () -> service.createItem(RefKind.JOB_TITLE, TestIds.anyRefItemCode("chief"),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("Chief"), null, null),
                        new RefItemService.Marks(null, true))).errorCode());
    }

    @Test
    void aUnitTypeInUseCannotGetOrLoseACategoryThatPlacesUnits() {
        for (UnitCategory placing : List.of(UnitCategory.LATERAL_UNIT, UnitCategory.ROLLUP_UNIT)) {
            RefItem type = service.createItem(RefKind.UNIT_TYPE, TestIds.anyRefItemCode(placing.name()),
                    new RefItemValues(TestIds.languageOf("en"), englishNames("Type"), null, null),
                    new RefItemService.Marks(placing, null));
            assertEquals(placing, type.unitCategory());
            assertEquals("ref_item.unit_category_kind", assertThrows(FuhitoException.class,
                    () -> service.createItem(RefKind.JOB_TITLE, TestIds.anyRefItemCode("chair"),
                            new RefItemValues(TestIds.languageOf("en"), englishNames("Chair"), null, null),
                            new RefItemService.Marks(placing, null))).errorCode());
            // A change that names no marks keeps them. A change with no category gives ordinary units.
            assertEquals(placing, changedTo(type, null).unitCategory());
            assertEquals(UnitCategory.ORDINARY_UNIT, changedTo(type, RefItemService.Marks.NONE).unitCategory());

            store.inUse.add(type.id());
            assertEquals("ref_item.unit_category_in_use", assertThrows(FuhitoException.class,
                    () -> changedTo(type, new RefItemService.Marks(placing, null))).errorCode());
            assertEquals(UnitCategory.LEGAL_ENTITY,
                    changedTo(type, new RefItemService.Marks(UnitCategory.LEGAL_ENTITY, null)).unitCategory());
            store.inUse.clear();
            changedTo(type, new RefItemService.Marks(placing, null));
            store.inUse.add(type.id());
            assertEquals("ref_item.unit_category_in_use", assertThrows(FuhitoException.class,
                    () -> changedTo(type, RefItemService.Marks.NONE)).errorCode());
            assertEquals(placing, changedTo(type, null).unitCategory());
        }
    }

    private RefItem changedTo(RefItem type, RefItemService.Marks marks) {
        return marks == null
                ? service.updateItem(type.id(),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("Type"), null, null), null)
                : service.updateItem(type.id(),
                        new RefItemValues(TestIds.languageOf("en"), englishNames("Type"), null, null), null, marks,
                        null);
    }

    // Today is 2026-06-15 for the tests of dated names.
    private final RefItemService dated = new RefItemService(store, AttributeRules.NONE, kind -> true,
            Today.ofClock(Clock.fixed(Instant.parse("2026-06-15T03:00:00Z"), ZoneOffset.UTC)), OrgUnitAccess.ANY);

    private RefItem createTitle(LocalDate validFrom) {
        return dated.createItem(TestIds.refKindCode("JOB_TITLE"), TestIds.anyRefItemCode("chief"),
                new RefItemValues(TestIds.languageOf("en"),
                        Map.of(TestIds.languageOf("en"), new RefItemName("Chief"), TestIds.languageOf("ja"),
                                new RefItemName("主任")),
                        null, null),
                RefItemService.Marks.NONE, true, validFrom);
    }

    private RefItem renameItem(RefItem item, String name, LocalDate validFrom) {
        return dated.updateItem(item.id(), new RefItemValues(TestIds.languageOf("en"), englishNames(name), null, null),
                null, RefItemService.Marks.NONE, validFrom);
    }

    private List<String> periodsOf(RefItem item) {
        return dated.historyOf(item.id()).names().stream()
                .map(n -> n.validFrom() + ".." + n.validTo() + " " + n.names().primaryValue().name())
                .toList();
    }

    @Test
    void anItemWithoutADateHasItsNamesOnEveryDate() {
        RefItem item = createTitle(null);

        assertNull(item.validFrom());
        assertNull(item.validTo());
        assertEquals("Chief", nameOf(dated.getItem(item.id(), LocalDate.parse("1900-01-01"))));
        assertEquals(List.of("null..null Chief"), periodsOf(item));
    }

    @Test
    void aRenameFromADateKeepsTheOldNameForTheDatesBefore() {
        RefItem item = createTitle(null);

        RefItem renamed = renameItem(item, "Senior Chief", LocalDate.parse("2027-04-01"));

        assertEquals("Senior Chief", nameOf(renamed));
        assertEquals(LocalDate.of(2027, 4, 1), renamed.validFrom());
        assertEquals("Chief", nameOf(dated.getItem(item.id(), LocalDate.parse("2027-03-31"))));
        assertEquals("主任",
                dated.getItem(item.id(),
                LocalDate.parse("2027-03-31")).names().valueIn(TestIds.languageOf("ja")).name());
        assertEquals("Senior Chief", nameOf(dated.getItem(item.id(), LocalDate.parse("2027-04-01"))));
        assertEquals(ItemNames.localizedEnglish("Senior Chief"), dated.getItem(item.id(),
                LocalDate.parse("2027-04-01")).names());
        assertEquals("Chief", nameOf(dated.getItem(item.id())));
        assertEquals(LocalDate.of(2027, 4, 1), dated.getItem(item.id()).validTo());
        assertEquals(List.of("Chief"),
                dated.listItems(TestIds.refKindCode("JOB_TITLE"), false, LocalDate.parse("2027-03-31"),
                Page.ofRequest(null, null))
                .stream().map(RefItemServiceTest::nameOf).toList());
        assertEquals(List.of("Senior Chief"),
                dated.listItems(TestIds.refKindCode("JOB_TITLE"), false, LocalDate.parse("2027-04-01"),
                Page.ofRequest(null, null))
                .stream().map(RefItemServiceTest::nameOf).toList());
        assertEquals(List.of("null..2027-04-01 Chief", "2027-04-01..null Senior Chief"), periodsOf(item));
    }

    @Test
    void aRenameInsideAPastPeriodLastsUntilTheNextStoredNames() {
        RefItem item = createTitle(null);
        renameItem(item, "C", LocalDate.parse("2027-04-01"));

        renameItem(item, "B", LocalDate.parse("2026-10-01"));

        assertEquals(List.of("null..2026-10-01 Chief", "2026-10-01..2027-04-01 B", "2027-04-01..null C"),
                periodsOf(item));
    }

    @Test
    void aRenameOnTheFirstDateOfStoredNamesCorrectsThem() {
        RefItem item = createTitle(null);
        renameItem(item, "C", LocalDate.parse("2027-04-01"));

        renameItem(item, "D", LocalDate.parse("2027-04-01"));

        assertEquals(List.of("null..2027-04-01 Chief", "2027-04-01..null D"), periodsOf(item));
    }

    @Test
    void aRenameWithoutADateChangesTheNamesOfToday() {
        RefItem item = createTitle(null);
        renameItem(item, "C", LocalDate.parse("2027-04-01"));

        RefItem renamed = renameItem(item, "Head", null);

        assertEquals("Head", nameOf(renamed));
        assertEquals(List.of("null..2027-04-01 Head", "2027-04-01..null C"), periodsOf(item));
    }

    @Test
    void namesFromADateStartThere() {
        RefItem item = createTitle(LocalDate.parse("2026-04-01"));

        assertEquals(LocalDate.of(2026, 4, 1), item.validFrom());
        // The item has no dates of its own, so an earlier date gets the first names.
        assertEquals("Chief", nameOf(dated.getItem(item.id(), LocalDate.parse("2020-01-01"))));
        assertEquals(List.of("2026-04-01..null Chief"), periodsOf(item));
    }

    @Test
    void aRenameBeforeTheFirstNamesLastsUntilThem() {
        RefItem item = createTitle(LocalDate.parse("2026-04-01"));

        renameItem(item, "Assistant", LocalDate.parse("2020-04-01"));

        assertEquals(List.of("2020-04-01..2026-04-01 Assistant", "2026-04-01..null Chief"), periodsOf(item));
        assertEquals("Assistant", nameOf(dated.getItem(item.id(), LocalDate.parse("2019-01-01"))));
    }

    @Test
    void theSameNamesMakeNoNewPeriod() {
        RefItem item = createTitle(null);

        dated.updateItem(item.id(),
                new RefItemValues(TestIds.languageOf("en"),
                        Map.of(TestIds.languageOf("ja"), new RefItemName("主任"), TestIds.languageOf("en"),
                                new RefItemName("Chief")),
                        3, null),
                null, RefItemService.Marks.NONE, LocalDate.parse("2027-04-01"));

        assertEquals(List.of("null..null Chief"), periodsOf(item));
        assertEquals(3, dated.getItem(item.id()).displayOrder());
    }

    @Test
    void anotherPrimaryLanguageIsANewName() {
        RefItem item = createTitle(null);

        dated.updateItem(item.id(),
                new RefItemValues(TestIds.languageOf("ja"),
                        Map.of(TestIds.languageOf("ja"), new RefItemName("主任"), TestIds.languageOf("en"),
                                new RefItemName("Chief")),
                        null, null),
                null, RefItemService.Marks.NONE, LocalDate.parse("2027-04-01"));

        assertEquals(List.of("null..2027-04-01 Chief", "2027-04-01..null 主任"), periodsOf(item));
    }

    @Test
    void readsTheVersionAndTheHistoryOfAStoredItemOnly() {
        RefItem item = createTitle(null);

        assertEquals(1, dated.versionOf(item.id()));
        assertEquals(item.id(), dated.historyOf(item.id()).item().id());
        assertEquals("ref_item.not_found",
                assertThrows(FuhitoException.class, () -> dated.versionOf(itemId("nope"))).errorCode());
        assertEquals("ref_item.not_found",
                assertThrows(FuhitoException.class, () -> dated.historyOf(itemId("nope"))).errorCode());
    }
}
