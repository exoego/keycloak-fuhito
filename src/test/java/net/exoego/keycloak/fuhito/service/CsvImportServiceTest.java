package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccession;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.service.ImportReport.Counts;
import net.exoego.keycloak.fuhito.store.LongWrite;
import net.exoego.keycloak.fuhito.store.UserDirectory;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.externalId;
import static net.exoego.keycloak.fuhito.service.TestIds.externalIdRowId;
import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.uuidOf;
import static net.exoego.keycloak.fuhito.service.TestIds.sourceSystem;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvImportServiceTest {

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private final MemoryExternalIdStore externalIdStore = externalIds;
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final MemoryOrgUnitStore orgUnitStore = new MemoryOrgUnitStore();
    private final MemoryAssignmentStore assignmentStore = new MemoryAssignmentStore();
    private final MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
    private final UserDirectory users = new UserDirectory() {
        @Override
        public boolean userExists(UserId userId) {
            return userId.value().startsWith("user-");
        }

        @Override
        public Optional<UserId> findIdByUsername(String username) {
            return username.equals("nobody") ? Optional.empty() : Optional.of(new UserId("user-" + username));
        }
    };
    private final OrgUnitService orgUnits = new OrgUnitService(
            new OrgUnitStores(orgUnitStore, externalIdStore, assignmentStore, refItems), Clock.systemUTC());
    private final OrgUnitReadService orgUnitReads = orgUnits.readService();
    private final MemoryPersonStore personStore = new MemoryPersonStore();
    private final EmploymentService periodsOfService =
            new EmploymentService(
                    new EmploymentStores(periodOfServiceStore, externalIdStore, assignmentStore, refItems, personStore,
                            new MemoryReportingLineStore(), new MemoryUnitRoleStore()),
                    new AnyEmployer());
    private final AssignmentService assignments =
            new AssignmentService(
                    new AssignmentStores(assignmentStore, externalIdStore, periodOfServiceStore, orgUnitStore, refItems,
                            new MemoryReportingLineStore()));
    private final ImportService.People people =
            new ImportService.People(periodsOfService, periodOfServiceStore, assignments, assignmentStore, users,
                    new PersonService(personStore, externalIdStore, users, id -> false));
    private final MemoryAttributeDefinitionStore definitions = new MemoryAttributeDefinitionStore();
    private final MemoryAttributeValueStore values = new MemoryAttributeValueStore();
    private final CsvImportService service = new CsvImportService(
            new ImportService(new RefItemService(refItems), refItems, orgUnits, orgUnitStore, people,
                    new ImportService.Setup(new RealmKindService(new MemoryRealmKindStore(), refItems, definitions,
                    OrgUnitAccess.ANY),
                            FixedKindDefinitions.newService(definitions, values, refItems),
                            new HierarchyService(new MemoryHierarchyStore(), OrgUnitAccess.ANY)),
                    new ImportService.Organizations(new OrganizationLinkService(orgUnitStore, id -> false,
                    OrgUnitAccess.ANY),
                            id -> false, id -> { }), new ImportService.Records(null, null, null,
                            new ExternalIdService(externalIdStore, SourceAccess.ANY), null), LongWrite.NONE),
                    refItems, orgUnits,
            people,
            definitions::listByTarget);

    // The record that an ID of a system names, as an import finds it.
    private String storedId(ExternalIdRow.ResourceKind kind, String source, String externalId) {
        return externalIdStore.idOf(kind, source, externalId).orElseThrow();
    }

    private OrgUnitId storedUnitId(String source, String externalId) {
        return new OrgUnitId(storedId(ExternalIdRow.ResourceKind.ORG_UNIT, source, externalId));
    }

    private PersonId storedPersonId(String source, String externalId) {
        return new PersonId(storedId(ExternalIdRow.ResourceKind.PERSON, source, externalId));
    }

    private PeriodOfServiceId storedPeriodOfServiceId(String source, String externalId) {
        return new PeriodOfServiceId(storedId(ExternalIdRow.ResourceKind.PERIOD_OF_SERVICE, source, externalId));
    }

    private AssignmentId storedAssignmentId(String source, String externalId) {
        return new AssignmentId(storedId(ExternalIdRow.ResourceKind.ASSIGNMENT, source, externalId));
    }

    private CsvImportService.Result loadCsv(String list, LocalDate effectiveDate, String csv) {
        return service.applyCsv(list, csv, effectiveDate, false, null);
    }

    private static List<String> errorsOf(CsvImportService.Result result) {
        return result.errors().stream().map(e -> "line " + e.line() + " row " + e.row() + " " + e.error().errorCode())
                .toList();
    }

    private OrgUnitState unitOn(String externalId, LocalDate asOf) {
        return orgUnitReads.getOrgUnit(storedUnitId("import", externalId), asOf);
    }

    private void createItem(RefKind kind, String code) {
        refItems.insertItem(RefItem
                .ofKind(itemId(kind + "-" + code), kind, TestIds.anyRefItemCode(code),
                        ItemNames.localizedEnglish(code)));
    }

    @Test
    void loadsReferenceItemsWithJapaneseHeaders() {
        CsvImportService.Result result = loadCsv("refItems", LocalDate.parse("2026-04-01"), """
                ﻿外部ID,種類,コード,主言語,名称,名称:en,表示順,有効
                N,OCCUPATION,nurse,ja,看護師,Nurse,2,はい
                O,OCCUPATION,old,ja,旧職種,,,いいえ
                """);

        assertEquals(List.of(), errorsOf(result));
        assertEquals(new Counts(2, 0, 0), result.report().countsByList().get("refItems"));
        RefItem nurse = refItems.findByCode(TestCodes.occupationCode("nurse")).orElseThrow();
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new RefItemName("看護師"),
                TestIds.languageOf("en"), new RefItemName("Nurse"))), nurse.names());
        assertEquals(2, nurse.displayOrder());
        assertFalse(refItems.findByCode(TestCodes.occupationCode("old")).orElseThrow().active());
    }

    @Test
    void loadsTheCategoryOfAUnitTypeAndABlankCellKeepsIt() {
        CsvImportService.Result result = loadCsv("refItems", LocalDate.parse("2026-04-01"), """
                ﻿外部ID,種類,コード,主言語,名称,組織分類
                R,UNIT_TYPE,region,ja,地域,ROLLUP_UNIT
                C,UNIT_TYPE,committee,ja,委員会,
                """);

        assertEquals(List.of(), errorsOf(result));
        assertEquals(UnitCategory.ROLLUP_UNIT,
                refItems.findByCode(TestCodes.unitTypeCode("region")).orElseThrow().unitCategory());
        assertEquals(UnitCategory.ORDINARY_UNIT,
                refItems.findByCode(TestCodes.unitTypeCode("committee")).orElseThrow().unitCategory());
        loadCsv("refItems", LocalDate.parse("2026-04-01"), "externalId,name,unitCategory\nR,地方,\n");
        assertEquals(UnitCategory.ROLLUP_UNIT,
                refItems.findByCode(TestCodes.unitTypeCode("region")).orElseThrow().unitCategory());
    }

    @Test
    void loadsTheNamesOfAReferenceItemFromTheDateOfTheRow() {
        loadCsv("refItems", LocalDate.parse("2026-04-01"),
                "externalId,kind,code,primaryLanguage,name,name:en\nC,JOB_TITLE,chief,ja,主任,Chief\n");

        // A blank name keeps the names of the date of the row.
        CsvImportService.Result result = loadCsv("refItems", LocalDate.parse("2026-04-01"), """
                外部ID,名称,名称:en,開始日
                C,,Senior Chief,2027-04-01
                C,,,2027-13-01
                C,,,\s
                """);

        assertEquals(List.of("line 3 row 1 invalid.date", "line 4 row 2 invalid.blank"), errorsOf(result));
        RefItem item = refItems.findByCode(TestCodes.jobTitleCode("chief")).orElseThrow();
        assertEquals(List.of("null 主任 Chief", "2027-04-01 主任 Senior Chief"), refItems.namesOf(item.id()).stream()
                .map(n -> n.validFrom() + " " + n.names().primaryValue().name() + " "
                        + n.names().byLanguage().get(TestIds.languageOf("en")).name())
                .toList());
    }

    @Test
    void aNewReferenceItemNeedsAPrimaryLanguageAndClearRemovesALanguage() {
        assertEquals(List.of("line 2 row 0 invalid.required"),
                errorsOf(loadCsv("refItems", LocalDate.parse("2026-04-01"),
                "externalId,kind,code,name\nC,JOB_TITLE,chief,主任\n")));
        loadCsv("refItems", LocalDate.parse("2026-04-01"),
                "externalId,kind,code,primaryLanguage,name,name:en\nC,JOB_TITLE,chief,ja,主任,Chief\n");

        CsvImportService.Result result = loadCsv("refItems", LocalDate.parse("2026-04-01"),
                "externalId,name,name:en\nC,主任,#CLEAR\n");

        assertEquals(List.of(), errorsOf(result));
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new RefItemName("主任")),
                refItems.findByCode(TestCodes.jobTitleCode("chief")).orElseThrow().names());
    }

    @Test
    void aBlankCellKeepsTheStoredValueAndClearRemovesIt() {
        createItem(RefKind.UNIT_TYPE, "ward");
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), """
                外部ID,主言語,名称,略称,よみがな,名称:en,略称:en,組織種別,親の外部ID,表示順
                H,ja,X病院,X,えっくす,X Hospital,,,,1
                W,ja,1病棟,1病,いちびょうとう,Ward 1,W1,ward,H,5
                """);

        CsvImportService.Result result = loadCsv("orgUnits", LocalDate.parse("2027-04-01"), """
                externalId,name,name:en,name:zh-Hant,shortName,phoneticName:en,unitType,parentExternalId,displayOrder
                W,東病棟,,東病房,#CLEAR,ward one,#CLEAR,,
                H,,,,,,,,
                """);

        assertEquals(List.of(), errorsOf(result));
        assertEquals(new Counts(0, 1, 1), result.report().countsByList().get("orgUnits"));
        OrgUnitState ward = unitOn("W", LocalDate.parse("2027-04-01"));
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new OrgUnitName("東病棟",
                null, "いちびょうとう"), TestIds.languageOf("en"), new OrgUnitName("Ward 1", "W1", "ward one"),
                TestIds.languageOf("zh-Hant"), new OrgUnitName("東病房", null, null))), ward.version().names());
        assertNull(ward.unitType());
        assertEquals(unitOn("H", LocalDate.parse("2027-04-01")).unit().id(), ward.parentId());
        assertEquals(5, ward.version().displayOrder());
        assertEquals("1病棟", unitOn("W", LocalDate.parse("2027-03-31")).version().names().primaryValue().name());

        // Clearing the parent makes the unit a root. Clearing the name of a language removes that language.
        loadCsv("orgUnits", LocalDate.parse("2028-04-01"), "外部ID,親の外部ID,名称:en,よみがな:zh-Hant\nW,#CLEAR,#CLEAR,#CLEAR\n");
        assertNull(unitOn("W", LocalDate.parse("2028-04-01")).parentId());
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new OrgUnitName("東病棟",
                null, "いちびょうとう"), TestIds.languageOf("zh-Hant"), new OrgUnitName("東病房", null, null))),
                unitOn("W", LocalDate.parse("2028-04-01")).version().names());

        // The columns with no language set the names of the primary language.
        loadCsv("orgUnits", LocalDate.parse("2029-04-01"), "外部ID,主言語,名称\nW,zh-Hant,東翼病房\n");
        assertEquals(new Localized<>(TestIds.languageOf("zh-Hant"), Map.of(TestIds.languageOf("ja"),
                new OrgUnitName("東病棟", null, "いちびょうとう"), TestIds.languageOf("zh-Hant"), new OrgUnitName("東翼病房", null,
                null))), unitOn("W", LocalDate.parse("2029-04-01")).version().names());

        assertEquals(List.of("line 2 row 0 invalid.language_tag", "line 3 row 1 invalid.language_tag"),
                errorsOf(loadCsv("orgUnits", LocalDate.parse("2030-04-01"), "外部ID,主言語,名称:x_y\nW,ja,West\nH,x_y,\n")));
    }

    @Test
    void aRowGivesANameOfThePrimaryLanguageInOneOfItsTwoColumns() {
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), """
                externalId,primaryLanguage,name,shortName,phoneticName
                U,ja,営業部,営業,えいぎょう
                V,ja,経理部,経理,けいり
                """);
        Localized<OrgUnitName> stored = unitOn("U", LocalDate.parse("2026-04-01")).version().names();

        // A stored unit keeps its primary language when the cell is blank.
        CsvImportService.Result twice = loadCsv("orgUnits", LocalDate.parse("2027-04-01"), """
                外部ID,主言語,名称,略称,よみがな,名称:ja,略称:ja,よみがな:ja
                U,,販売部,,,営業部,,
                V,,,経理,,,経理課,
                N1,ja,人事部,#CLEAR,,,人事,
                N2,ja,総務部,,#CLEAR,,,#CLEAR
                """);
        CsvImportService.Result inTheRow = loadCsv("orgUnits", LocalDate.parse("2027-04-01"),
                "externalId,primaryLanguage,name,name:en\nU,en,Sales,Sales Division\n");

        assertEquals(List.of("line 2 row 0 invalid.duplicate_language", "line 3 row 1 invalid.duplicate_language",
                "line 4 row 2 invalid.duplicate_language", "line 5 row 3 invalid.duplicate_language"), errorsOf(twice));
        assertEquals(List.of(Map.of("field", "名称:ja", "value", "ja"), Map.of("field", "略称:ja", "value", "ja"),
                Map.of("field", "略称:ja", "value", "ja"), Map.of("field", "よみがな:ja", "value", "ja")),
                twice.errors().stream().map(e -> e.error().messageParams()).toList());
        assertEquals(List.of("line 2 row 0 invalid.duplicate_language"), errorsOf(inTheRow));
        assertEquals(Map.of("field", "name:en", "value", "en"), inTheRow.errors().getFirst().error().messageParams());
        assertEquals(stored, unitOn("U", LocalDate.parse("2027-04-01")).version().names());
        assertTrue(externalIdStore.idOf(ExternalIdRow.ResourceKind.ORG_UNIT, "import", "N1").isEmpty());

        // A blank cell in one of the two columns leaves the name to the other. #CLEAR there removes it.
        assertEquals(List.of(), errorsOf(loadCsv("orgUnits", LocalDate.parse("2027-04-01"), """
                外部ID,名称,略称,よみがな,名称:ja,略称:ja,よみがな:ja
                U,,#CLEAR,,販売部,,#CLEAR
                V,経理部,,,,経理課,
                """)));
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new OrgUnitName("販売部", null, null)),
                unitOn("U", LocalDate.parse("2027-04-01")).version().names());
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new OrgUnitName("経理部", "経理課", "けいり")),
                unitOn("V", LocalDate.parse("2027-04-01")).version().names());
        assertEquals(stored, unitOn("U", LocalDate.parse("2026-04-01")).version().names());
    }

    @Test
    void aRowThatRemovesALanguageWithClearLeavesTheOtherNamesOfThatLanguageBlank() {
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), """
                externalId,primaryLanguage,name,shortName,name:en,shortName:en,phoneticName:en,name:zh-Hant
                U,ja,営業部,営業,Sales,Sales Dept,sales,營業部
                """);
        loadCsv("people", LocalDate.parse("2026-04-01"), """
                externalId,primaryLanguage,name,phoneticName,name:en,phoneticName:en
                P,ja,山田,やまだ,Yamada,yamada
                """);
        Localized<OrgUnitName> unitNames = unitOn("U", LocalDate.parse("2027-04-01")).version().names();
        PersonId person = storedPersonId("import", "P");
        Localized<PersonName> personNames = personStore.findById(person).orElseThrow().names();

        // The order of the columns does not matter, and #CLEAR counts as a cell.
        assertEquals("csv.clear_conflict shortName:en en",
                rowError("orgUnits", "externalId,name:en,shortName:en\nU,#CLEAR,Sales Division\n"));
        assertEquals("csv.clear_conflict shortName:en en",
                rowError("orgUnits", "externalId,shortName:en,name:en\nU,Sales Division,#CLEAR\n"));
        assertEquals("csv.clear_conflict よみがな:en en", rowError("orgUnits", "外部ID,よみがな:en,名称:en\nU,#CLEAR,#CLEAR\n"));
        // The columns with no language hold names of the primary language, also the stored one.
        assertEquals("csv.clear_conflict 略称 ja", rowError("orgUnits", "外部ID,名称:ja,略称\nU,#CLEAR,営業課\n"));
        assertEquals("csv.clear_conflict よみがな ja",
                rowError("orgUnits", "外部ID,よみがな,主言語,名称:ja\nU,えいぎょうぶ,ja,#CLEAR\n"));
        assertEquals("csv.clear_conflict phoneticName:en en",
                rowError("people", "externalId,name:en,phoneticName:en\nP,#CLEAR,Yamada\n"));
        assertEquals("csv.clear_conflict phoneticName:en en",
                rowError("people", "externalId,phoneticName:en,name:en\nP,Yamada,#CLEAR\n"));
        assertEquals("csv.clear_conflict よみがな ja", rowError("people", "外部ID,よみがな,名称:ja\nP,やまだ,#CLEAR\n"));
        assertEquals(unitNames, unitOn("U", LocalDate.parse("2027-04-01")).version().names());
        assertEquals(personNames, personStore.findById(person).orElseThrow().names());

        // #CLEAR of a language alone removes it, and a name alone sets it. Other languages may do either.
        assertEquals(List.of(), errorsOf(loadCsv("orgUnits", LocalDate.parse("2027-04-01"), """
                externalId,shortName,name:en,shortName:en,phoneticName:en,name:zh-Hant,shortName:zh-Hant
                U,営業課,#CLEAR,,,,營業
                """)));
        assertEquals(List.of(), errorsOf(loadCsv("people", LocalDate.parse("2027-04-01"), """
                externalId,phoneticName,name:en,phoneticName:en
                P,やまだ たろう,#CLEAR,
                """)));
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new OrgUnitName("営業部",
                "営業課", null), TestIds.languageOf("zh-Hant"), new OrgUnitName("營業部", "營業", null))),
                unitOn("U", LocalDate.parse("2027-04-01")).version().names());
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new PersonName("山田", "やまだ たろう")),
                personStore.findById(person).orElseThrow().names());
    }

    // The columns with no language have the text of primaryLanguage, which may be the stored one.
    @Test
    void aTagInAnotherFormThanTheOneThatJavaGivesBackFails() {
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), "externalId,primaryLanguage,name\nU,ja,営業部\n");

        assertEquals("invalid.language_tag name:JA JA", rowError("orgUnits", "外部ID,名称:ja,name:JA\nU,営業,販売\n"));
        assertEquals("invalid.language_tag shortName:EN EN", rowError("orgUnits", "外部ID,主言語,名称,略称:EN\nU,en,Sales,S\n"));
        assertEquals("invalid.language_tag phoneticName:en-us en-us",
                rowError("people", "externalId,primaryLanguage,name,phoneticName:en-us\nP,ja,山田,x\n"));
        assertEquals("invalid.language_tag primaryLanguage JA",
                rowError("orgUnits", "externalId,primaryLanguage,name\nU,JA,販売部\n"));
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new OrgUnitName("営業部", null, null)), unitOn("U",
                LocalDate.parse("2027-04-01")).version().names());

        // Each row fills the columns of one text.
        assertEquals(List.of(), errorsOf(loadCsv("orgUnits", LocalDate.parse("2027-04-01"), """
                externalId,primaryLanguage,name,name:ja,shortName:ja
                U,,,,営業
                V,en,Planning,企画部,
                """)));
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new OrgUnitName("営業部", "営業", null)), unitOn("U",
                LocalDate.parse("2027-04-01")).version().names());
        assertEquals(new Localized<>(TestIds.languageOf("en"), Map.of(TestIds.languageOf("en"),
                new OrgUnitName("Planning", null, null), TestIds.languageOf("ja"), new OrgUnitName("企画部", null, null))),
                unitOn("V", LocalDate.parse("2027-04-01")).version().names());
    }

    // The error of the only row of a file on 2027-04-01, with its field and value.
    private String rowError(String list, String csv) {
        CsvImportService.Result result = loadCsv(list, LocalDate.parse("2027-04-01"), csv);
        assertEquals(1, result.errors().size(), list + " " + csv + " " + result.errors());
        FuhitoException error = result.errors().getFirst().error();
        return error.errorCode() + " " + error.messageParams().get("field") + " " + error.messageParams().get("value");
    }

    @Test
    void loadsStaffAndATransferFromCsv() {
        createItem(RefKind.OCCUPATION, "nurse");
        createItem(RefKind.EMPLOYMENT_TYPE, "part-time");
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), "外部ID,主言語,名称\nH,ja,X病院\nW,ja,1病棟\n");
        loadCsv("periodsOfService", LocalDate.parse("2026-04-01"), """
                外部ID,ユーザー名,職員番号,雇用形態,勤務割合,契約期間満了日,開始日
                E1,nurse,N-001,part-time,50,2028-03-31,2020-04-01
                """);
        CsvImportService.Result first = loadCsv("assignments", LocalDate.parse("2026-04-01"), """
                外部ID,在籍期間の外部ID,組織の外部ID,職種,長,主務,配分割合,表示順
                A1,E1,W,nurse,○,はい,100,3
                """);
        assertEquals(List.of(), errorsOf(first));

        // A leave keeps everything else. The assignment ends, and a new one starts in the hospital.
        CsvImportService.Result leave = loadCsv("periodsOfService", LocalDate.parse("2027-04-01"),
                "外部ID,状態\nE1,ON_LEAVE\n");
        CsvImportService.Result moved = loadCsv("assignments", LocalDate.parse("2027-04-01"), """
                外部ID,在籍期間の外部ID,組織の外部ID,主務,終了日
                A2,E1,H,true,
                A1,,,,2027-04-01
                """);

        assertEquals(List.of(), errorsOf(leave));
        assertEquals(List.of(), errorsOf(moved));
        var periodOfService = periodsOfService.getPeriodOfService(storedPeriodOfServiceId("import", "E1"));
        assertEquals(userId("user-nurse"), periodOfService.periodOfService().userId());
        assertEquals(TestIds.staffNumber("N-001"), periodOfService.periodOfService().staffNumber());
        var terms = periodOfService.terms().get(1);
        assertEquals("ON_LEAVE", terms.terms().status().name());
        assertEquals(TestCodes.employmentTypeCode("part-time"), terms.employmentType());
        assertEquals(0, new BigDecimal("50").compareTo(terms.terms().workPercent()));
        assertEquals("2028-03-31", terms.terms().contractEndDate().toString());
        var old = assignments.getAssignment(storedAssignmentId("import", "A1"));
        assertEquals("2027-04-01", old.period().to().toString());
        assertTrue(old.rows().getFirst().row().head());
        assertEquals(TestCodes.occupationCode("nurse"), old.rows().getFirst().occupation());
        assertEquals(3, old.rows().getFirst().row().displayOrder());
        assertEquals(new Counts(1, 1, 0), moved.report().countsByList().get("assignments"));
    }

    @Test
    void aFileOfATransferEndsTheOldPeriodOfServiceInAnyOrder() {
        loadCsv("periodsOfService", LocalDate.parse("2020-04-01"), "外部ID,ユーザー名\nE1,nurse\nD1,doctor\n");

        // The nurse moves, and the file ends the old period of service after the row of the new one. The doctor moves
        // with no end of the old period of service.
        CsvImportService.Result transfer = loadCsv("periodsOfService", LocalDate.parse("2026-04-01"), """
                外部ID,ユーザー名,開始日,終了日,引き継ぎ元の在籍期間の外部ID
                E2,nurse,2026-04-01,,E1
                E1,nurse,,2026-04-01,
                D2,doctor,2026-04-01,,D1
                """);

        assertEquals(List.of("line 4 row 2 period_of_service.continues_holds"), errorsOf(transfer));
        assertEquals(storedPeriodOfServiceId("import", "D1").value(),
                transfer.errors().getFirst().error().messageParams().get("id"));
    }

    @Test
    void aBlankParentKeepsAParentThatHasNoExternalIdOfTheSource() {
        OrgUnitId hospital = orgUnits.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Hospital"))).unit().id();
        // A parent with an ID of another system, which a unit of the source has too.
        OrgUnitId clinic = orgUnits.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Clinic"))
                .withExternalId(externalId("X")).withSource(sourceSystem("hr"))).unit().id();
        orgUnits.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("Not the parent"))
                .withExternalId(externalId("X")).withSource(sourceSystem("sheet")));
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), "外部ID,主言語,名称,ソース\nW1,ja,1病棟,sheet\nW2,ja,2病棟,sheet\n");
        OrgUnitId first = storedUnitId("sheet", "W1");
        OrgUnitId second = storedUnitId("sheet", "W2");
        orgUnits.moveOrgUnit(first, hospital, LocalDate.parse("2026-04-01"));
        orgUnits.moveOrgUnit(second, clinic, LocalDate.parse("2026-04-01"));

        CsvImportService.Result renamed = loadCsv("orgUnits", LocalDate.parse("2026-10-01"),
                "外部ID,名称,ソース\nW1,第1病棟,sheet\nW2,第2病棟,sheet\n");

        assertEquals(List.of(), errorsOf(renamed));
        assertEquals(hospital, orgUnitReads.getOrgUnit(first, LocalDate.parse("2026-10-01")).parentId());
        assertEquals("第1病棟", orgUnitReads.getOrgUnit(first,
                LocalDate.parse("2026-10-01")).version().names().primaryValue().name());
        assertEquals(clinic, orgUnitReads.getOrgUnit(second, LocalDate.parse("2026-10-01")).parentId());
        // The cell #CLEAR still makes it a root.
        loadCsv("orgUnits", LocalDate.parse("2027-04-01"), "外部ID,親の外部ID,ソース\nW1,#CLEAR,sheet\n");
        assertNull(orgUnitReads.getOrgUnit(first, LocalDate.parse("2027-04-01")).parentId());
    }

    @Test
    void aRowWithMoreCellsThanTheHeaderIsReported() {
        CsvImportService.Result result = loadCsv("orgUnits", LocalDate.parse("2026-04-01"), """
                外部ID,主言語,名称,よみがな
                W1,ja,1病棟, 東館,いちびょうとう
                W2,ja,2病棟,にびょうとう,
                """);

        assertEquals(List.of("line 2 row 0 csv.too_many_cells"), errorsOf(result));
        assertEquals(Map.of("columns", "4", "cells", "5"), result.errors().getFirst().error().messageParams());
        // An empty cell at the end is fine.
        assertEquals("にびょうとう", unitOn("W2",
                LocalDate.parse("2026-04-01")).version().names().primaryValue().phoneticName());
    }

    @Test
    void aCellWithNulIsReportedByItsColumn() {
        String nul = Character.toString(0);
        CsvImportService.Result result = loadCsv("orgUnits", LocalDate.parse("2026-04-01"),
                "外部ID,主言語,名称\nW1,ja,a" + nul + "b\nW" + nul + ",,1病棟\nW3,ja,3病棟\n");

        assertEquals(List.of("line 2 row 0 invalid.character", "line 3 row 1 invalid.character"), errorsOf(result));
        assertEquals(Map.of("field", "name", "codePoint", "U+0000"),
                result.errors().getFirst().error().messageParams());
        assertEquals("externalId", result.errors().getLast().error().messageParams().get("field"));
        assertEquals(new Counts(1, 0, 0), result.report().countsByList().get("orgUnits"));
    }

    // A text block drops the spaces at the end of a line, so \s keeps one there.
    @Test
    void aCellIsReadWithTheSpacesAroundIt() {
        CsvImportService.Result result = loadCsv("orgUnits", LocalDate.parse("2026-04-01"), """
                externalId,primaryLanguage,name,timeZone
                A,ja,内科 ,
                B,ja,　外科,
                C,ja,  ,
                D,ja,眼科,Asia/Tokyo\t
                E ,ja,皮膚科,
                F,ja,歯科,,\s
                 ,\t, ,
                G,ja,"耳鼻科
                ",
                H,ja,"line 1
                line 2",
                """);

        // The rows that fail before the import reads stored data come first.
        assertEquals(List.of("line 4 row 2 invalid.blank", "line 6 row 4 invalid.surrounding_space",
                "line 7 row 5 csv.too_many_cells", "line 8 row 6 invalid.blank",
                "line 2 row 0 invalid.surrounding_space", "line 3 row 1 invalid.surrounding_space",
                "line 5 row 3 invalid.surrounding_space", "line 9 row 7 invalid.surrounding_space",
                "line 11 row 8 invalid.hidden_character"), errorsOf(result));
        assertEquals(List.of(Map.of("field", "name"), Map.of("field", "externalId"),
                Map.of("columns", "4", "cells", "5"), Map.of("field", "externalId"), Map.of("field", "names.ja.name"),
                Map.of("field", "names.ja.name"), Map.of("field", "timeZone"), Map.of("field", "names.ja.name"),
                Map.of("field", "names.ja.name", "codePoint", "U+000A")),
                result.errors().stream().map(e -> e.error().messageParams()).toList());
    }

    // The import and the cells of the primary names find a stored unit by these keys.
    @Test
    void aKeyWithSpacesAroundItFailsBeforeTheImportLooksItUp() {
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), "externalId,primaryLanguage,name\nH,ja,病院\n");
        OrgUnitId h = storedUnitId("import", "H");

        CsvImportService.Result result = loadCsv("orgUnits", LocalDate.parse("2026-05-01"), """
                id,externalId,primaryLanguage,name,parentExternalId,source
                %s,H ,ja,本院,,
                ,　H,,本院,,
                ,W,ja,病棟,H\t,
                %s,H,ja,本院,,h r
                """.formatted(h, h));

        assertEquals(List.of("line 2 row 0 invalid.surrounding_space", "line 3 row 1 invalid.surrounding_space",
                "line 4 row 2 invalid.surrounding_space", "line 5 row 3 invalid.code"), errorsOf(result));
        assertEquals(List.of(Map.of("field", "externalId"), Map.of("field", "externalId"),
                Map.of("field", "parentExternalId"), Map.of("field", "source")),
                result.errors().stream().map(e -> e.error().messageParams()).toList());
        assertEquals("病院", unitOn("H", LocalDate.parse("2026-05-01")).version().names().primaryValue().name());
    }

    @Test
    void aReasonStaysWithTheLeaveAndGoesWithTheReturn() {
        createItem(RefKind.LEAVE_REASON, "parental");
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), "外部ID,主言語,名称\nH,ja,X病院\n");
        loadCsv("periodsOfService", LocalDate.parse("2026-04-01"), "外部ID,ユーザー名,開始日\nE1,nurse,2020-04-01\n");

        assertEquals(List.of(),
                errorsOf(loadCsv("periodsOfService", LocalDate.parse("2027-04-01"),
                "外部ID,状態,休職理由\nE1,ON_LEAVE,parental\n")));
        // A row that leaves out the reason keeps it while the person stays on leave.
        assertEquals(new Counts(0, 0, 1), loadCsv("periodsOfService", LocalDate.parse("2027-06-01"),
                "外部ID,状態\nE1,ON_LEAVE\n").report()
                .countsByList().get("periodsOfService"));
        assertEquals(List.of(), errorsOf(loadCsv("periodsOfService", LocalDate.parse("2028-04-01"),
                "外部ID,状態\nE1,ACTIVE\n")));

        var terms = periodsOfService.getPeriodOfService(storedPeriodOfServiceId("import",
                "E1"))
                .terms();
        assertEquals(Arrays.asList(null, "parental", null),
                terms.stream().map(t -> t.leaveReason()).map(RefItemCode::textOf).toList());
    }

    @Test
    void aColumnSetsADefinedAttributeAndKeepsTheOthers() {
        FixedKindDefinitions.newService(definitions, values, refItems)
                .createDefinition(NewAttributeDefinition
                        .ofTarget(AttributeDefinition.Target.ORG_UNIT, "beds", AttributeDefinition.Type.NUMBER));
        FixedKindDefinitions.newService(definitions, values,
                refItems).createDefinition(NewAttributeDefinition
                        .ofTarget(AttributeDefinition.Target.ORG_UNIT, "open", AttributeDefinition.Type.BOOLEAN));
        orgUnits.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames("1病棟"))
                .withAttributes(Map.of("note", "kept")).withExternalId(externalId("W"))
                .withSource(sourceSystem("import")));

        assertEquals(List.of(), errorsOf(loadCsv("orgUnits", LocalDate.parse("2026-05-01"), """
                外部ID,attributes.beds,attributes.open
                W,30,はい
                """)));
        // The value has the type that it gets when it is read back from JSON.
        assertEquals(Map.of("note", "kept", "beds", 30, "open", true),
                unitOn("W", LocalDate.parse("2026-05-01")).version().attributes());
        assertEquals(List.of(), errorsOf(loadCsv("orgUnits", LocalDate.parse("2026-05-15"), """
                外部ID,attributes.open
                W,#CLEAR
                """)));
        assertEquals(Map.of("note", "kept", "beds", 30), unitOn("W", LocalDate.parse("2026-05-15")).version()
                .attributes());
        loadCsv("orgUnits", LocalDate.parse("2026-05-20"), """
                外部ID,attributes.beds
                W,30.50
                """);
        assertEquals(30.5, unitOn("W", LocalDate.parse("2026-05-20")).version().attributes().get("beds"));
        loadCsv("orgUnits", LocalDate.parse("2026-05-25"), """
                外部ID,attributes.beds
                W,99999999999
                """);
        assertEquals(99_999_999_999L, unitOn("W", LocalDate.parse("2026-05-25")).version().attributes().get("beds"));
        loadCsv("orgUnits", LocalDate.parse("2026-05-26"), """
                外部ID,attributes.beds
                W,1e20
                """);
        assertEquals(new BigInteger("100000000000000000000"),
                unitOn("W", LocalDate.parse("2026-05-26")).version().attributes().get("beds"));
        // A double gives back another number for each of these, as a client in JavaScript reads it.
        for (String cell : List.of("many", "99999999999999999999", "50.000000000000001", "1e400", "1e-400",
                "1e999999999")) {
            assertEquals(List.of("line 2 row 0 csv.bad_number"), errorsOf(loadCsv("orgUnits",
                    LocalDate.parse("2026-06-01"), """
                    外部ID,attributes.beds
                    W,%s
                    """.formatted(cell))), cell);
        }
        assertEquals("csv.bad_column", assertThrows(FuhitoException.class, () -> loadCsv("orgUnits",
                LocalDate.parse("2026-06-01"), """
                外部ID,attributes.rooms
                W,3
                """)).errorCode());
    }

    @Test
    void aCellOfAValueToFillIsReadByTheTypeOfTheDefinition() {
        values.addRow(AttributeDefinition.Target.ORG_UNIT, "u-1", Map.of());

        assertEquals(List.of(), errorsOf(loadCsv("attributeDefinitions", LocalDate.parse("2026-04-01"), """
                externalId,target,name,type,multiple,required,fillValue
                S,ORG_UNIT,sizes,NUMBER,true,true,30|2.50
                O,ORG_UNIT,open,BOOLEAN,,,
                """)));
        // A row of a stored definition that leaves out the type has the stored one.
        assertEquals(List.of(), errorsOf(loadCsv("attributeDefinitions", LocalDate.parse("2026-04-01"), """
                外部ID,必須,値のない行に入れる値
                O,はい,はい
                """)));
        assertEquals(Map.of("sizes", List.of(30, 2.5), "open", true), values.rows.getFirst().attributes());
        assertEquals(List.of("line 2 row 0 csv.bad_number"), errorsOf(loadCsv("attributeDefinitions",
                LocalDate.parse("2026-04-01"), """
                externalId,target,name,type,required,fillValue
                B,ORG_UNIT,beds,NUMBER,true,５
                """)));
    }

    @Test
    void aColumnOfAListAttributeTakesItemsBetweenVerticalBars() {
        AttributeDefinitionService service = FixedKindDefinitions.newService(definitions, values, refItems);
        service.createDefinition(NewAttributeDefinition
                .ofTarget(AttributeDefinition.Target.ORG_UNIT, "tags", AttributeDefinition.Type.STRING)
                .withMultiple(true));
        service.createDefinition(NewAttributeDefinition
                .ofTarget(AttributeDefinition.Target.ORG_UNIT, "sizes", AttributeDefinition.Type.NUMBER)
                .withMultiple(true));
        service.createDefinition(NewAttributeDefinition
                .ofTarget(AttributeDefinition.Target.ORG_UNIT, "flags", AttributeDefinition.Type.BOOLEAN)
                .withMultiple(true));
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), "外部ID,主言語,名称\nW,ja,1病棟\n");

        assertEquals(List.of(), errorsOf(loadCsv("orgUnits", LocalDate.parse("2026-05-01"), """
                外部ID,attributes.tags,attributes.sizes,attributes.flags
                W,night\\|day|C:\\\\ward,30|2.50,はい|false
                """)));
        // Each item has the type of the definition, as a single value has.
        assertEquals(Map.of("tags", List.of("night|day", "C:\\ward"), "sizes", List.of(30, 2.5),
                "flags", List.of(true, false)), unitOn("W", LocalDate.parse("2026-05-01")).version().attributes());
        assertEquals(List.of(), errorsOf(loadCsv("orgUnits", LocalDate.parse("2026-05-15"),
                "外部ID,attributes.tags\nW,icu\n")));
        assertEquals(List.of("icu"), unitOn("W", LocalDate.parse("2026-05-15")).version().attributes().get("tags"));

        CsvImportService.Result bad = loadCsv("orgUnits", LocalDate.parse("2026-06-01"), """
                外部ID,attributes.tags,attributes.sizes,attributes.flags
                W,night||icu,,
                W,C:\\ward,,
                W,,30|many,
                W,,,はい|maybe
                W,night| ,,
                W,  ,,
                W,,30| 2,
                """);
        assertEquals(List.of("line 2 row 0 csv.empty_item", "line 3 row 1 csv.bad_escape",
                "line 4 row 2 csv.bad_number", "line 5 row 3 csv.bad_boolean", "line 6 row 4 invalid.blank",
                "line 7 row 5 invalid.blank", "line 8 row 6 csv.bad_number"), errorsOf(bad));
        assertEquals(Map.of("field", "attributes.tags", "value", "night||icu"),
                bad.errors().getFirst().error().messageParams());
        assertEquals(Map.of("field", "attributes.sizes", "value", "many"), bad.errors().get(2).error().messageParams());
        assertEquals(Map.of("field", "attributes.tags"), bad.errors().get(4).error().messageParams());
        assertEquals(Map.of("field", "attributes.tags"), bad.errors().get(5).error().messageParams());
        assertEquals(Map.of("field", "attributes.sizes", "value", " 2"), bad.errors().get(6).error().messageParams());

        loadCsv("orgUnits", LocalDate.parse("2026-07-01"), """
                外部ID,attributes.tags,attributes.sizes,attributes.flags
                W,#CLEAR,#CLEAR,
                """);
        assertEquals(Map.of("flags", List.of(true, false)), unitOn("W",
                LocalDate.parse("2026-07-01")).version().attributes());
    }

    @Test
    void aCellOfSuccessorsNamesExternalIdsWithAVerticalBarOrABackslash() {
        assertEquals(List.of(), errorsOf(loadCsv("orgUnits", LocalDate.parse("2026-04-01"), """
                外部ID,主言語,名称
                OLD,ja,旧病棟
                100|2024,ja,1病棟
                C:\\200,ja,2病棟
                """)));

        assertEquals(List.of("line 2 row 0 csv.empty_item"), errorsOf(loadCsv("orgUnits",
                LocalDate.parse("2026-05-01"), """
                外部ID,終了日,後継の外部ID
                OLD,2027-04-01,100\\|2024||C:\\\\200
                """)));
        // An item keeps the spaces around it, and an ID of a system has none.
        CsvImportService.Result padded = loadCsv("orgUnits", LocalDate.parse("2026-05-01"), """
                外部ID,終了日,後継の外部ID
                OLD,2027-04-01,100\\|2024 |C:\\\\200
                """);
        assertEquals(List.of("line 2 row 0 invalid.surrounding_space"), errorsOf(padded));
        assertEquals(Map.of("field", "successorExternalIds"), padded.errors().getFirst().error().messageParams());
        assertEquals(List.of(), errorsOf(loadCsv("orgUnits", LocalDate.parse("2026-05-01"), """
                外部ID,終了日,後継の外部ID
                OLD,2027-04-01,100\\|2024|C:\\\\200
                """)));

        assertEquals(Set.of(storedUnitId("import", "100|2024"), storedUnitId("import", "C:\\200")),
                orgUnitReads.successionsOf(storedUnitId("import", "OLD")).successors().stream()
                        .map(OrgUnitSuccession::successorId).collect(Collectors.toSet()));
    }

    @Test
    void loadsPeopleWithNoUserFromCsv() {
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), "外部ID,主言語,名称\nH,ja,X病院\n");

        assertEquals(List.of(), errorsOf(loadCsv("people", LocalDate.parse("2026-04-01"), """
                外部ID,主言語,名称,名称:en,よみがな
                P1,ja,山田 花子,Hanako Yamada,やまだ はなこ
                """)));
        assertEquals(List.of(), errorsOf(loadCsv("periodsOfService", LocalDate.parse("2026-04-01"), """
                外部ID,人の外部ID,開始日,終了日
                E1,P1,1990-04-01,2000-04-01
                """)));
        // A blank cell keeps the stored name.
        assertEquals(List.of(), errorsOf(loadCsv("people", LocalDate.parse("2026-04-01"), "外部ID,よみがな\nP1,やまだ\n")));

        var person = personStore.findById(storedPersonId("import", "P1")).orElseThrow();
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new PersonName("山田 花子",
                "やまだ"), TestIds.languageOf("en"), new PersonName("Hanako Yamada", null))), person.names());
        assertEquals(person.id(),
                periodOfServiceStore.findById(storedPeriodOfServiceId("import", "E1"))
                        .orElseThrow().personId());
        assertEquals(new Counts(0, 0, 1), loadCsv("periodsOfService", LocalDate.parse("2026-04-01"),
                "外部ID,終了日\nE1,2000-04-01\n")
                .report().countsByList().get("periodsOfService"));

        // A column of a language sets the names of that language. #CLEAR in its name removes the language.
        assertEquals(List.of(), errorsOf(loadCsv("people", LocalDate.parse("2026-04-01"),
                "外部ID,名称:en,名称:zh-Hant,よみがな:zh-Hant\nP1,#CLEAR,山田花子,shān tián\n")));
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new PersonName("山田 花子",
                "やまだ"), TestIds.languageOf("zh-Hant"), new PersonName("山田花子", "shān tián"))),
                personStore.findById(person.id()).orElseThrow().names());
        // The names of a new person need the primary language.
        assertEquals(List.of("line 2 row 0 invalid.required"), errorsOf(loadCsv("people", LocalDate.parse("2026-04-01"),
                "外部ID,名称\nP2,山田 太郎\n")));
    }

    @Test
    void aFileOfAnotherSystemFindsAPersonByTheIdThatSystemHasForIt() {
        assertEquals(List.of(), errorsOf(loadCsv("people", LocalDate.parse("2026-04-01"),
                "外部ID,主言語,名称,よみがな\nP1,ja,山田 花子,やまだ\n")));
        PersonId person = storedPersonId("import", "P1");
        externalIdStore.insertNew(new ExternalIdRow(externalIdRowId("row-pay"),
                person, sourceSystem("payroll"), externalId("PAY-1"), 1));

        CsvImportService.Result result = service.applyCsv("people", "externalId,name\nPAY-1,山田 華子\n",
                LocalDate.parse("2026-04-01"),
                false, sourceSystem("payroll"));

        assertEquals(new Counts(0, 1, 0), result.report().countsByList().get("people"));
        var renamed = personStore.findById(person).orElseThrow();
        // A blank cell keeps what is stored, also for a row of another system.
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new PersonName("山田 華子", "やまだ")), renamed.names());
        assertEquals(sourceSystem("import"), renamed.source());
    }

    @Test
    void aNewPersonOfAFileCannotTakeAUserWhoHasAPerson() {
        assertEquals(List.of(), errorsOf(loadCsv("people", LocalDate.parse("2026-04-01"),
                "externalId,username\nP1,nurse\n")));

        CsvImportService.Result taken = loadCsv("people", LocalDate.parse("2026-04-01"),
                "externalId,username\nP2,nurse\n");

        assertEquals(List.of("line 2 row 0 import.user_taken"), errorsOf(taken));
        assertEquals(Map.of("userId", "user-nurse", "personId", storedPersonId("import", "P1").value()),
                taken.errors().getFirst().error().messageParams());
        assertEquals(new Counts(0, 0, 1), loadCsv("people", LocalDate.parse("2026-04-01"),
                "externalId,username\nP1,nurse\n")
                .report().countsByList().get("people"));
    }

    @Test
    void reportsBadRowsWithTheirLines() {
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), "外部ID,主言語,名称\nH,ja,X病院\n");

        CsvImportService.Result result = loadCsv("orgUnits", LocalDate.parse("2026-04-01"), """
                外部ID,主言語,名称,表示順,親の外部ID

                A,ja,A課,x,H
                "B",ja,"two
                lines",1,NOPE
                C,ja,,,H
                D,ja,D課,2,H
                """);

        assertEquals(List.of("line 3 row 0 csv.bad_number", "line 4 row 1 import.parent_unknown",
                "line 6 row 2 invalid.required"), errorsOf(result));
        assertEquals(Map.of("field", "displayOrder", "value", "x"), result.errors().getFirst().error().messageParams());
        assertEquals(new Counts(1, 0, 0), result.report().countsByList().get("orgUnits"));

        CsvImportService.Result flags = loadCsv("assignments", LocalDate.parse("2026-04-01"),
                "外部ID,在籍期間の外部ID,組織の外部ID,主務,配分割合\nA1,E1,H,たぶん,\nA2,E1,H,,half\n");
        assertEquals(List.of("line 2 row 0 csv.bad_boolean", "line 3 row 1 csv.bad_number"), errorsOf(flags));
    }

    // A number has the form of a number of JSON, as in a JSON row. Java would read the full-width 5, +5, .5, and 05.
    @Test
    void aNumberCellHasTheFormOfJson() {
        FixedKindDefinitions.newService(definitions, values, refItems)
                .createDefinition(NewAttributeDefinition
                        .ofTarget(AttributeDefinition.Target.ORG_UNIT, "beds", AttributeDefinition.Type.NUMBER));
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), "外部ID,主言語,名称\nH,ja,X病院\n");

        for (String cell : List.of("\uFF15", "\u0665", "+5", "05", "-", "1.0", "1e2", "0x10", "1,000", "5.")) {
            CsvImportService.Result order = loadCsv("orgUnits", LocalDate.parse("2026-05-01"),
                    "外部ID,表示順\nH,\"" + cell + "\"\n");
            assertEquals(List.of("line 2 row 0 csv.bad_number"), errorsOf(order), cell);
            assertEquals(Map.of("field", "displayOrder", "value", cell),
                    order.errors().getFirst().error().messageParams());
        }
        for (String cell : List.of("\uFF15\uFF10", "+50", ".5", "50.", "050", "5e", "0x10", "Infinity")) {
            CsvImportService.Result beds = loadCsv("orgUnits", LocalDate.parse("2026-05-01"),
                    "外部ID,attributes.beds\nH,\"" + cell
                    + "\"\n");
            assertEquals(List.of("line 2 row 0 csv.bad_number"), errorsOf(beds), cell);
            assertEquals(Map.of("field", "attributes.beds", "value", cell),
                    beds.errors().getFirst().error().messageParams());
            CsvImportService.Result work = loadCsv("periodsOfService", LocalDate.parse("2026-05-01"),
                    "外部ID,勤務割合\nE1,\"" + cell + "\"\n");
            assertEquals(Map.of("field", "workPercent", "value", cell),
                    work.errors().getFirst().error().messageParams());
            CsvImportService.Result share = loadCsv("assignments", LocalDate.parse("2026-05-01"),
                    "外部ID,在籍期間の外部ID,組織の外部ID,配分割合\nA1,E1,H,\"" + cell + "\"\n");
            assertEquals(Map.of("field", "allocationPercent", "value", cell),
                    share.errors().getFirst().error().messageParams());
        }

        assertEquals(List.of(), errorsOf(loadCsv("orgUnits", LocalDate.parse("2026-05-01"),
                "外部ID,表示順,attributes.beds\nH,-0,5E1\n")));
        assertEquals(0, unitOn("H", LocalDate.parse("2026-05-01")).version().displayOrder());
        assertEquals(50, unitOn("H", LocalDate.parse("2026-05-01")).version().attributes().get("beds"));
        assertEquals(List.of(), errorsOf(loadCsv("orgUnits", LocalDate.parse("2026-05-02"),
                "外部ID,表示順\nH,-2147483648\n")));
        assertEquals(Integer.MIN_VALUE, unitOn("H", LocalDate.parse("2026-05-02")).version().displayOrder());
        assertEquals(List.of("line 2 row 0 csv.bad_number"),
                errorsOf(loadCsv("orgUnits", LocalDate.parse("2026-05-03"), "外部ID,表示順\nH,2147483648\n")));
    }

    @Test
    void rejectsABadFile() {
        assertEquals("csv.no_header", failureOf("orgUnits", "\n\n").errorCode());
        FuhitoException unknown = failureOf("orgUnits", "外部ID,名前\nH,x\n");
        assertEquals("csv.bad_column", unknown.errorCode());
        assertEquals(Map.of("column", "名前"), unknown.messageParams());
        assertEquals("csv.bad_column", failureOf("orgUnits", "外部ID,名称,name\nH,x,y\n").errorCode());
        assertEquals("csv.bad_column", failureOf("orgUnits", "外部ID,名称,ユーザー名\nH,x,y\n").errorCode());
        assertEquals("csv.bad_column", failureOf("orgUnits", "外部ID,名称,表示順:en\nH,x,1\n").errorCode());
        // A column name is read as it is, with the spaces around it.
        Map.of(" 外部ID,名称", " 外部ID", "外部ID,名称 ", "名称 ", "外部ID,名称:en\t", "名称:en\t", "外部ID,　名称", "　名称")
                .forEach((header, column) -> {
                    FuhitoException padded = failureOf("orgUnits", header + "\nH,x\n");
                    assertEquals("csv.bad_column", padded.errorCode());
                    assertEquals(Map.of("column", column), padded.messageParams());
                });
        assertEquals("csv.bad_column", failureOf("orgUnits", "外部ID,名称:ja,name:ja\nH,x,y\n").errorCode());
        assertEquals("csv.open_quote", failureOf("orgUnits", "外部ID,名称\nH,\"x\n").errorCode());
        assertEquals("invalid.choice", failureOf("rooms", "a\n1\n").errorCode());
        assertEquals("invalid.required", failureOf(null, "a\n1\n").errorCode());
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.applyCsv("orgUnits", null,
                LocalDate.parse("2026-04-01"), false, null))
                        .errorCode());
        assertEquals("invalid.required", assertThrows(FuhitoException.class,
                () -> service.applyCsv("orgUnits", "外部ID\nH\n", null, false, null)).errorCode());
    }

    private FuhitoException failureOf(String list, String csv) {
        return assertThrows(FuhitoException.class, () -> loadCsv(list, LocalDate.parse("2026-04-01"), csv));
    }

    @Test
    void headersIgnoreCaseAndTheSourceCanBeSet() {
        CsvImportService.Result result = service.applyCsv("orgUnits",
                "EXTERNALID,PrimaryLanguage,Name,SOURCE\nH,ja,X,\nK,ja,Y,other\n", LocalDate.parse("2026-04-01"),
                false, sourceSystem("sheet"));

        assertEquals(List.of(), errorsOf(result));
        assertEquals("X", orgUnitReads.getOrgUnit(storedUnitId("sheet", "H"),
                LocalDate.parse("2026-04-01")).version().names().primaryValue().name());
        assertTrue(externalIdStore.idOf(ExternalIdRow.ResourceKind.ORG_UNIT, "other", "K").isPresent());
    }

    @Test
    void aRowForAUnitThatDoesNotExistOnTheDateIsReported() {
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), """
                externalId,primaryLanguage,name,shortName
                H,en,Hospital,Hosp
                """);

        // The unit starts in 2026. A row on a date in 2025 matches it only when it gives no other value.
        CsvImportService.Result blank = loadCsv("orgUnits", LocalDate.parse("2025-04-01"), """
                externalId,name,shortName
                H,,
                """);
        CsvImportService.Result result = loadCsv("orgUnits", LocalDate.parse("2025-04-01"), """
                externalId,primaryLanguage,name,shortName
                H,en,,#CLEAR
                """);

        assertEquals(List.of(), errorsOf(blank));
        assertEquals(List.of("line 2 row 0 org_unit.not_valid_on"), errorsOf(result));
    }

    @Test
    void aRowWithNoKeyIsReportedForEveryKindOfList() {
        assertEquals(List.of("line 2 row 0 invalid.required"),
                errorsOf(loadCsv("refItems", LocalDate.parse("2026-04-01"),
                        "kind,code,primaryLanguage,name\nUNIT_TYPE,ward,en,Ward\n")));
        assertEquals(List.of("line 2 row 0 invalid.required"),
                errorsOf(loadCsv("refKinds", LocalDate.parse("2026-04-01"),
                "code,primaryLanguage,name\nsite,ja,拠点\n")));
        assertEquals(List.of("line 2 row 0 invalid.required"),
                errorsOf(loadCsv("hierarchies", LocalDate.parse("2026-04-01"), "code,name\nproject,Project\n")));
        assertEquals(List.of("line 2 row 0 invalid.required"),
                errorsOf(loadCsv("attributeDefinitions", LocalDate.parse("2026-04-01"),
                "target,name,type\nPERSON,note,STRING\n")));
        assertEquals(List.of("line 2 row 0 invalid.required"),
                errorsOf(loadCsv("orgUnits", LocalDate.parse("2026-04-01"), "externalId,name\n,Ward\n")));
        assertEquals(List.of("line 2 row 0 invalid.required"),
                errorsOf(loadCsv("periodsOfService", LocalDate.parse("2026-04-01"), "externalId,username\n,nurse\n")));
        assertEquals(List.of("line 2 row 0 invalid.required"),
                errorsOf(loadCsv("assignments", LocalDate.parse("2026-04-01"),
                "externalId,periodOfServiceExternalId\n,E1\n")));
    }

    @Test
    void aRowCanNameItsSourceAndAUserById() {
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), "source,externalId,primaryLanguage,name\nhr-2,W,en,Ward\n");
        CsvImportService.Result people = loadCsv("periodsOfService", LocalDate.parse("2026-04-01"), """
                source,externalId,userId
                hr-2,E1,user-nurse
                """);
        CsvImportService.Result placed = loadCsv("assignments", LocalDate.parse("2026-04-01"), """
                source,externalId,periodOfServiceExternalId,orgUnitExternalId
                hr-2,A1,E1,W
                """);

        assertEquals(List.of(), errorsOf(people));
        assertEquals(List.of(), errorsOf(placed));
        // The same rows again find what is stored under that source.
        assertEquals(new Counts(0, 0, 1), loadCsv("periodsOfService", LocalDate.parse("2026-04-01"),
                "source,externalId\nhr-2,E1\n")
                .report().countsByList().get("periodsOfService"));
        assertEquals(new Counts(0, 0, 1), loadCsv("assignments", LocalDate.parse("2026-04-01"),
                "source,externalId\nhr-2,A1\n")
                .report().countsByList().get("assignments"));
        assertTrue(externalIdStore.idOf(ExternalIdRow.ResourceKind.PERIOD_OF_SERVICE, "import", "E1").isEmpty());
    }

    // As in a JSON row, an ID is the text of a UUID in lower case. A well-formed ID that names nothing is unknown.
    @Test
    void aCellOfAnIdInAnotherFormFailsItsRow() {
        CsvImportService.Result result = loadCsv("orgUnits", LocalDate.parse("2026-04-01"), """
                externalId,primaryLanguage,name,parentId,successorIds
                A,ja,甲,nope,
                B,ja,乙,,%s|NOPE
                C,ja,丙,%s,
                """.formatted(uuidOf("x"), uuidOf("y")));

        assertEquals(List.of("line 2 row 0 invalid.id", "line 3 row 1 invalid.id",
                "line 4 row 2 import.parent_id_unknown"), errorsOf(result));
        assertEquals(List.of(Map.of("field", "parentId", "value", "nope"), Map.of("field", "successorIds", "value",
                "NOPE")), result.errors().subList(0, 2).stream().map(e -> e.error().messageParams()).toList());
    }

    @Test
    void aShortRowHasEmptyCellsAndClearWorksOnNumbersAndFlags() {
        createItem(RefKind.UNIT_TYPE, "ward");
        String ward = uuidOf("UNIT_TYPE-ward");
        loadCsv("refItems", LocalDate.parse("2026-04-01"), "id,name,displayOrder,active\n" + ward + ",Ward,5,no\n");
        var stored = refItems.findByCode(TestCodes.unitTypeCode("ward")).orElseThrow();
        assertEquals(5, stored.displayOrder());
        assertFalse(stored.active());

        // The second row stops after its name. The cells that are missing keep what is stored.
        CsvImportService.Result result = loadCsv("refItems", LocalDate.parse("2026-04-01"), """
                id,kind,code,name,displayOrder,active
                %s,UNIT_TYPE,ward,Ward,#CLEAR,#CLEAR
                """.formatted(ward));
        CsvImportService.Result kept = loadCsv("refItems", LocalDate.parse("2026-04-01"), """
                id,kind,code,name,displayOrder,active
                %s,UNIT_TYPE,ward,East ward
                """.formatted(ward));

        assertEquals(List.of(), errorsOf(result));
        assertEquals(List.of(), errorsOf(kept));
        var changed = refItems.findByCode(TestCodes.unitTypeCode("ward")).orElseThrow();
        assertEquals(ItemNames.localizedEnglish("East ward"), changed.names());
        assertEquals(0, changed.displayOrder());
        assertTrue(changed.active());
    }

    @Test
    void aBlankCellLeavesTheKeyOutAndClearGivesNull() {
        createItem(RefKind.ASSIGNMENT_KIND, "concurrent");
        loadCsv("orgUnits", LocalDate.parse("2026-04-01"), "外部ID,主言語,名称,タイムゾーン,日の始まり\nW,ja,1病棟,Asia/Tokyo,05:00\n");
        loadCsv("periodsOfService", LocalDate.parse("2026-04-01"), "外部ID,ユーザー名\nE1,nurse\n");
        loadCsv("assignments", LocalDate.parse("2026-04-01"), "外部ID,在籍期間の外部ID,組織の外部ID,所属区分\nA1,E1,W,concurrent\n");
        AssignmentId assignment = storedAssignmentId("import", "A1");

        CsvImportService.Result kept = loadCsv("assignments", LocalDate.parse("2026-05-01"),
                "externalId,assignmentKind\nA1,\n");
        CsvImportService.Result cleared = loadCsv("assignments", LocalDate.parse("2026-05-01"),
                "externalId,assignmentKind\nA1,#CLEAR\n");
        CsvImportService.Result times = loadCsv("orgUnits", LocalDate.parse("2026-05-01"), """
                externalId,timeZone,dayStart,successorIds
                W,#CLEAR,,#CLEAR
                """);

        assertEquals(new Counts(0, 0, 1), kept.report().countsByList().get("assignments"));
        assertEquals(new Counts(0, 1, 0), cleared.report().countsByList().get("assignments"));
        assertNull(assignments.getAssignment(assignment).rows().getLast().kind());
        assertEquals(List.of(), errorsOf(times));
        OrgUnit unit = orgUnitStore.findUnit(storedUnitId("import", "W")).orElseThrow();
        assertNull(unit.timeZone());
        assertEquals("05:00", unit.dayStart());
    }
}
