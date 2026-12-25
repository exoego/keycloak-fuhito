package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.AttributeDefinitionId;
import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.EndReasonCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.AnyResourceId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.service.ImportReport.Counts;
import net.exoego.keycloak.fuhito.store.LongWrite;
import net.exoego.keycloak.fuhito.store.OrganizationDirectory;
import net.exoego.keycloak.fuhito.store.UserDirectory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.assignmentId;
import static net.exoego.keycloak.fuhito.service.TestIds.externalId;
import static net.exoego.keycloak.fuhito.service.TestIds.externalIdRowId;
import static net.exoego.keycloak.fuhito.service.TestIds.hierarchyId;
import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.PeopleNames.japaneseNames;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.idNamed;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.uuidOf;
import static net.exoego.keycloak.fuhito.service.TestIds.lineId;
import static net.exoego.keycloak.fuhito.service.TestIds.periodOfServiceId;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static net.exoego.keycloak.fuhito.service.TestIds.qualificationId;
import static net.exoego.keycloak.fuhito.service.TestIds.sourceSystem;
import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static net.exoego.keycloak.fuhito.service.TestIds.unitRoleId;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportServiceTest {

    private final MemoryExternalIdStore externalIdStore = new MemoryExternalIdStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final MemoryOrgUnitStore orgUnitStore = new MemoryOrgUnitStore();
    private final MemoryAssignmentStore assignmentStore = new MemoryAssignmentStore();
    private final MemoryPlaceStore places = new MemoryPlaceStore(orgUnitStore, assignmentStore);
    private final OrgUnitService orgUnits = new OrgUnitService(
            new OrgUnitStores(orgUnitStore, externalIdStore, assignmentStore, refItems),
            Today.ofClock(Clock.systemUTC()), AttributeRules.NONE, places);
    private final OrgUnitReadService orgUnitReads = orgUnits.readService();
    private final MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
    private final Map<String, String> usernames = Map.of("nurse", "user-nurse", "doctor", "user-doctor");
    private final UserDirectory users = new UserDirectory() {
        @Override
        public boolean userExists(UserId userId) {
            return usernames.containsValue(userId.value());
        }

        @Override
        public Optional<UserId> findIdByUsername(String username) {
            return Optional.ofNullable(usernames.get(username)).map(UserId::new);
        }
    };
    private final MemoryPersonStore personStore = new MemoryPersonStore();
    private final MemoryReportingLineStore lineStore = new MemoryReportingLineStore();
    private final MemoryUnitRoleStore roleStore = new MemoryUnitRoleStore();
    private final MemoryQualificationStore qualificationStore = new MemoryQualificationStore();
    private final MemoryChangeOrderStore orderStore = new MemoryChangeOrderStore();
    private final QualificationService qualifications = new QualificationService(
            new QualificationStores(qualificationStore, externalIdStore, refItems, personStore),
            users, Clock.systemUTC());
    private final UnitRoleService roles = new UnitRoleService(roleStore,
            new UnitRoleService.Sources(periodOfServiceStore, orgUnitStore, refItems),
            Today.ofClock(Clock.systemUTC()), OrgUnitAccess.ANY);
    private final ReportingLineService lines = new ReportingLineService(lineStore, new ReportingLineService.Sources(
            assignmentStore, periodOfServiceStore, orgUnitStore, refItems, users, personStore), Clock.systemUTC(),
            OrgUnitAccess.ANY);
    private final EmploymentService periodsOfService =
            new EmploymentService(
                    new EmploymentStores(periodOfServiceStore, externalIdStore, assignmentStore, refItems, personStore,
                            new MemoryReportingLineStore(), new MemoryUnitRoleStore()),
                    new AnyEmployer(refItems));
    private final AssignmentService assignments =
            new AssignmentService(
                    new AssignmentStores(assignmentStore, externalIdStore, periodOfServiceStore, orgUnitStore, refItems,
                            new MemoryReportingLineStore()));
    private final MemoryAttributeDefinitionStore definitionStore = new MemoryAttributeDefinitionStore();
    private final RealmKindService kinds = new RealmKindService(new MemoryRealmKindStore(), refItems, definitionStore,
            OrgUnitAccess.ANY);
    private final MemoryAttributeValueStore values = new MemoryAttributeValueStore();
    private final HierarchyService hierarchies = new HierarchyService(new MemoryHierarchyStore(), OrgUnitAccess.ANY);
    private final List<OrganizationId> managed = new ArrayList<>();
    private final OrganizationDirectory organizations = new OrganizationDirectory() {
        @Override
        public boolean organizationExists(OrganizationId organizationId) {
            return organizationId.value().startsWith("org-");
        }

        @Override
        public Optional<OrganizationId> idOfAlias(String alias) {
            return alias.startsWith("x-") ? Optional.of(new OrganizationId("org-" + alias)) : Optional.empty();
        }
    };
    private final AttributeDefinitionService definitions =
            new AttributeDefinitionService(definitionStore, values, refItems, kinds::isKnown, OrgUnitAccess.ANY);
    // The systems that the import asked the caller for, and the ones that the caller may not write for.
    private final List<String> askedSources = new ArrayList<>();
    private final Set<String> deniedSources = new HashSet<>();
    // Whether the import runs, and how many of its rows are done.
    private boolean running;
    private int rowsDone;
    private final ImportService service = new ImportService(new RefItemService(refItems), refItems, orgUnits,
            orgUnitStore, new ImportService.People(periodsOfService, periodOfServiceStore, assignments, assignmentStore,
            users,
                    new PersonService(personStore, externalIdStore, users, id -> false)),
            new ImportService.Setup(kinds, definitions, hierarchies),
            new ImportService.Organizations(new OrganizationLinkService(orgUnitStore, organizations,
            OrgUnitAccess.ANY), organizations,
                    managed::add),
            new ImportService.Records(lines, roles, qualifications,
                    new ExternalIdService(externalIdStore, this::askForSource),
                    new ChangeOrderService(orderStore, new MemoryChangeLogStore(), users, orgUnitStore,
                            Clock.systemUTC(), OrgUnitAccess.ANY)),
            new LongWrite() {
                @Override
                public <T> T runWrite(Supplier<T> work) {
                    running = true;
                    try {
                        return work.get();
                    } finally {
                        running = false;
                    }
                }

                @Override
                public void rowDone() {
                    assertTrue(running);
                    rowsDone++;
                }
            });

    @BeforeEach
    void shareTheRecords() {
        externalIdStore.setRecords(ExternalIdRow.ResourceKind.ORG_UNIT,
                id -> orgUnitStore.findUnit(new OrgUnitId(id)).map(unit -> new ExternalIdRow.Origin(unit.source())));
        externalIdStore.setRecords(ExternalIdRow.ResourceKind.PERSON,
                id -> personStore.findById(new PersonId(id)).map(person -> new ExternalIdRow.Origin(person.source())));
        externalIdStore.setRecords(ExternalIdRow.ResourceKind.PERIOD_OF_SERVICE,
                id -> periodOfServiceStore.findById(new PeriodOfServiceId(id))
                        .map(periodOfService -> new ExternalIdRow.Origin(periodOfService.source())));
    }

    private void askForSource(SourceSystem source) {
        if (deniedSources.contains(source.value())) {
            throw new IllegalStateException(source.value());
        }
        askedSources.add(source.value());
    }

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

    private QualificationId storedQualificationId(String source, String externalId) {
        return new QualificationId(storedId(ExternalIdRow.ResourceKind.QUALIFICATION, source, externalId));
    }

    private static ImportDocument documentOf(LocalDate effectiveDate, boolean dryRun, String source,
            List<ImportRefItemRow> refItems, List<ImportOrgUnitRow> orgUnits) {
        return ImportRows.documentOn(effectiveDate).withDryRun(dryRun).withSource(source).withRefItems(refItems)
                .withOrgUnits(orgUnits).toDocument();
    }

    private static ImportOrgUnitRow unitRow(String externalId, String name, String parentExternalId) {
        return ImportRows.orgUnitRow().withExternalId(externalId).withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(jaNames(name))).withParentExternalId(parentExternalId).toRow();
    }

    private ImportReport importUnits(LocalDate effectiveDate, ImportOrgUnitRow... rows) {
        return service.applyDocument(documentOf(effectiveDate, false, null, null, List.of(rows)));
    }

    private List<String> treeOn(LocalDate asOf) {
        return Trees.allUnits(orgUnits, asOf, null).stream()
                .map(s -> s.version().names().primaryValue().name() + (s.parentId() == null ? "" : " < "
                        + orgUnitReads.getOrgUnit(s.parentId(), asOf).version().names().primaryValue().name()))
                .toList();
    }

    private static List<String> errorsOf(ImportReport report) {
        return report.rowErrors().stream().map(e -> e.list() + "[" + e.row() + "] " + e.error().errorCode()).toList();
    }

    @Test
    void importsReferenceItemsAndIsIdempotent() {
        List<ImportRefItemRow> rows = List.of(
                ImportRows.refItemRow().withExternalId("hospital").withKind("UNIT_TYPE").withCode("hospital")
                        .withPrimaryLanguage("ja")
                        .withNames(Map.of("ja", new RefItemName("病院"), "en", new RefItemName("Hospital")))
                        .withDisplayOrder(1).withAttributes(Map.of("k", "v")).toRow(),
                ImportRows.refItemRow().withExternalId("nurse").withKind("OCCUPATION").withCode("nurse")
                        .withPrimaryLanguage("ja").withNames(LanguageTags.keysAsText(ItemNames.japaneseNames("看護師")))
                        .withActive(false).toRow());

        ImportReport first = service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null, rows, null));
        ImportReport second = service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null, rows, null));

        assertEquals(Map.of("refItems", new Counts(2, 0, 0)), first.countsByList());
        assertEquals(Map.of("refItems", new Counts(0, 0, 2)), second.countsByList());
        assertEquals(List.of(), first.rowErrors());
        assertEquals(2, first.allWrites().size());
        assertTrue(first.allWrites().getFirst().isCreation());
        assertEquals(ResourceType.FUHITO_REF_ITEM, first.allWrites().getFirst().resourceType());
        assertEquals("fuhito/ref-items/" + first.allWrites().getFirst().resourceId(),
                first.allWrites().getFirst().resourcePath());
        assertEquals(List.of(), second.allWrites());
        RefItem hospital = refItems.findByCode(TestCodes.unitTypeCode("hospital")).orElseThrow();
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new RefItemName("病院"),
                TestIds.languageOf("en"), new RefItemName("Hospital"))), hospital.names());
        assertEquals(new RefItemWrite(true, hospital), first.allWrites().getFirst());
        assertEquals(hospital.id().value(), storedId(ExternalIdRow.ResourceKind.REF_ITEM, "import", "hospital"));
        assertFalse(refItems.findByCode(TestCodes.occupationCode("nurse")).orElseThrow().active());
    }

    @Test
    void importsTheKindsOfTheRealmAndRenamesAStoredOne() {
        List<ImportRefKindRow> rows = List.of(ImportRows.refKindRow().withExternalId("SITE").withCode("site")
                .withPrimaryLanguage("ja").withNames(Map.of("ja", new RefKindName("拠点"), "en", new RefKindName("Site")))
                .toRow());

        ImportReport first = service.applyDocument(kindsDocument(rows));
        ImportReport second = service.applyDocument(kindsDocument(rows));
        ImportReport renamed = service.applyDocument(kindsDocument(List.of(
                ImportRows.refKindRow().withExternalId("SITE").withPrimaryLanguage("ja")
                        .withNames(Map.of("ja", new RefKindName("勤務地"))).toRow(),
                ImportRows.refKindRow().withExternalId("UT").withCode("UNIT_TYPE").withPrimaryLanguage("ja")
                        .withNames(Map.of("ja", new RefKindName("組織種別"))).toRow())));

        assertEquals(Map.of("refKinds", new Counts(1, 0, 0)), first.countsByList());
        assertEquals("fuhito/ref-kinds/site", first.allWrites().getFirst().resourcePath());
        assertEquals(Map.of("refKinds", new Counts(0, 0, 1)), second.countsByList());
        assertEquals(Map.of("refKinds", new Counts(0, 1, 0)), renamed.countsByList());
        // A fixed kind is in every realm, so a row cannot add it.
        assertEquals(List.of("refKinds[1] ref_kind.code_taken"), errorsOf(renamed));
        // The names merge by language, so the English name stays.
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new RefKindName("勤務地"),
                TestIds.languageOf("en"), new RefKindName("Site"))),
                kinds.getKind(TestIds.refKindCode("site")).names());
        assertEquals(kinds.getKind(TestIds.refKindCode("site")).id().value(),
                storedId(ExternalIdRow.ResourceKind.REF_KIND, "import", "SITE"));
    }

    @Test
    void aRowWithATagInAnotherFormFailsAndKeepsTheStoredNames() {
        Localized<RefKindName> stored = new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"),
                new RefKindName("拠点"), TestIds.languageOf("en"), new RefKindName("Site")));
        service.applyDocument(kindsDocument(List.of(ImportRows.refKindRow().withExternalId("SITE").withCode("site")
                .withPrimaryLanguage("ja").withNames(LanguageTags.keysAsText(stored.byLanguage())).toRow())));
        Map<String, RefKindName> removing = new LinkedHashMap<>();
        removing.put("ja", new RefKindName("勤務地"));
        removing.put("EN", null);

        ImportReport report = service.applyDocument(kindsDocument(List.of(ImportRows.refKindRow().withExternalId("SITE")
                .withPrimaryLanguage("ja").withNames(removing).toRow(),
                ImportRows.refKindRow().withExternalId("ROOM").withCode("room").withPrimaryLanguage("en-us")
                        .withNames(Map.of("en-us", new RefKindName("Room"))).toRow())));

        assertEquals(List.of("refKinds[0] invalid.language_tag", "refKinds[1] invalid.language_tag"),
                errorsOf(report));
        assertEquals(Map.of("field", "names", "value", "EN"), report.rowErrors().getFirst().error().messageParams());
        assertEquals(stored, kinds.getKind(TestIds.refKindCode("site")).names());
        assertEquals(Optional.empty(), kinds.findKind(TestIds.refKindCode("room")));
    }

    @Test
    void aRowMergesItsNamesWithTheStoredOnesByLanguage() {
        Localized<RefKindName> stored = new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"),
                new RefKindName("拠点"), TestIds.languageOf("en"), new RefKindName("Site")));
        service.applyDocument(kindsDocument(List.of(ImportRows.refKindRow().withExternalId("SITE").withCode("site")
                .withPrimaryLanguage("ja").withNames(LanguageTags.keysAsText(stored.byLanguage())).toRow())));

        // The stored primary language is ja, and the row leaves no key ja.
        ImportReport kept = service.applyDocument(kindsDocument(List.of(ImportRows.refKindRow().withExternalId("SITE")
                .withNames(Map.of("en", new RefKindName("Place"))).toRow())));
        assertEquals(List.of(), errorsOf(kept));
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new RefKindName("拠点"),
                TestIds.languageOf("en"), new RefKindName("Place"))),
                kinds.getKind(TestIds.refKindCode("site")).names());

        ImportReport changed = service.applyDocument(kindsDocument(List.of(ImportRows.refKindRow()
                .withExternalId("SITE").withPrimaryLanguage("ja").withNames(Map.of("ja", new RefKindName("勤務地")))
                .toRow())));
        assertEquals(List.of(), errorsOf(changed));
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new RefKindName("勤務地"),
                TestIds.languageOf("en"), new RefKindName("Place"))),
                kinds.getKind(TestIds.refKindCode("site")).names());

        Map<String, RefKindName> removing = new LinkedHashMap<>();
        removing.put("en", null);
        assertEquals(List.of(), errorsOf(service.applyDocument(kindsDocument(List.of(ImportRows.refKindRow()
                .withExternalId("SITE").withNames(removing).toRow())))));
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new RefKindName("勤務地")),
                kinds.getKind(TestIds.refKindCode("site")).names());
    }

    @Test
    void aRowNamesAStoredKindByItsIdOrExternalIdAndNeverByItsCode() {
        Map<String, RefKindName> names = Map.of("ja", new RefKindName("拠点"));
        service.applyDocument(kindsDocument(List.of(ImportRows.refKindRow().withExternalId("SITE").withCode("site")
                .withPrimaryLanguage("ja").withNames(names).toRow(),
                ImportRows.refKindRow().withExternalId("AREA").withCode("area").withPrimaryLanguage("ja")
                        .withNames(names).toRow())));
        RefKindId site = kinds.getKind(TestIds.refKindCode("site")).id();
        RefKindId area = kinds.getKind(TestIds.refKindCode("area")).id();

        ImportReport report = service.applyDocument(kindsDocument(List.of(
                ImportRows.refKindRow().withCode("room").withPrimaryLanguage("ja").withNames(names).toRow(),
                ImportRows.refKindRow().withSource("hr").withExternalId("S-1").withCode("site")
                        .withPrimaryLanguage("ja").withNames(names).toRow(),
                ImportRows.refKindRow().withId(site).withCode("place").withPrimaryLanguage("ja").withNames(names)
                        .toRow(),
                ImportRows.refKindRow().withId(area).withExternalId("SITE").withPrimaryLanguage("ja").withNames(names)
                        .toRow(),
                ImportRows.refKindRow().withId(new RefKindId(uuidOf("nope"))).withCode("room").withPrimaryLanguage("ja")
                        .withNames(names).toRow(),
                ImportRows.refKindRow().withExternalId("SITE").withPrimaryLanguage("ja").withNames(names).toRow(),
                ImportRows.refKindRow().withExternalId("SITE").withPrimaryLanguage("ja").withNames(names).toRow())));

        assertEquals(List.of("refKinds[0] invalid.required", "refKinds[1] ref_kind.code_taken",
                "refKinds[2] import.value_fixed", "refKinds[3] import.id_mismatch", "refKinds[4] import.id_unknown",
                "refKinds[6] import.duplicate_row"), errorsOf(report));
        assertEquals("code", report.rowErrors().get(2).error().messageParams().get("field"));
        assertEquals(Map.of("refKinds", new Counts(0, 0, 1)), report.countsByList());
        // An ID of another system names the kind once the kind has it.
        externalIdStore.insertNew(new ExternalIdRow(externalIdRowId("row-s"),
                site, sourceSystem("hr"), externalId("S-1"), 1));
        assertEquals(Map.of("refKinds", new Counts(0, 0, 1)), service.applyDocument(kindsDocument(List.of(
                ImportRows.refKindRow().withSource("hr").withExternalId("S-1").withPrimaryLanguage("ja")
                        .withNames(names).toRow()))).countsByList());
    }

    private static ImportDocument kindsDocument(List<ImportRefKindRow> rows) {
        return ImportDocument.ofList(LocalDate.parse("2026-04-01"), false, null, "refKinds", rows);
    }

    @Test
    void importsTheDefinitionsOfAttributesAndChangesTheRuleOfAStoredOne() {
        List<ImportAttributeDefinitionRow> rows = List.of(
                ImportRows.attributeDefinitionRow().withExternalId("NOTE").withTarget("PERSON").withName("note")
                        .withType("STRING").toRow(),
                ImportRows.attributeDefinitionRow().withExternalId("TYPE").withTarget("ORG_UNIT").withName("type")
                        .withType("REF_ITEM").withRefKind("UNIT_TYPE").withRequired(true).toRow());

        ImportReport first = service.applyDocument(definitionsDocument(rows));
        ImportReport second = service.applyDocument(definitionsDocument(rows));
        String type = storedId(ExternalIdRow.ResourceKind.ATTRIBUTE_DEFINITION, "import", "TYPE");
        ImportReport changed = service.applyDocument(definitionsDocument(List.of(
                ImportRows.attributeDefinitionRow().withExternalId("NOTE").withType("STRING").withRequired(true)
                        .toRow(),
                ImportRows.attributeDefinitionRow().withExternalId("BAD").withTarget("PERSON").withName("bad")
                        .withType("STRING").withRefKind("UNIT_TYPE").toRow(),
                ImportRows.attributeDefinitionRow().withExternalId("NOTE-2").withTarget("PERSON").withName("note")
                        .withType("STRING").toRow(),
                ImportRows.attributeDefinitionRow().withId(new AttributeDefinitionId(type)).withTarget("PERSON")
                        .withName("type").withType("REF_ITEM").withRefKind("UNIT_TYPE").withRequired(true).toRow(),
                ImportRows.attributeDefinitionRow().withTarget("PERSON").withName("memo").withType("STRING").toRow())));

        assertEquals(Map.of("attributeDefinitions", new Counts(2, 0, 0)), first.countsByList());
        assertEquals("fuhito/attribute-definitions/" + first.allWrites().getFirst().resourceId(),
                first.allWrites().getFirst().resourcePath());
        assertEquals(Map.of("attributeDefinitions", new Counts(0, 0, 2)), second.countsByList());
        assertEquals(Map.of("attributeDefinitions", new Counts(0, 1, 0)), changed.countsByList());
        assertEquals(List.of("attributeDefinitions[1] attribute.ref_kind",
                "attributeDefinitions[2] attribute.name_taken", "attributeDefinitions[3] import.value_fixed",
                "attributeDefinitions[4] invalid.required"),
                errorsOf(changed));
        assertEquals("target", changed.rowErrors().get(2).error().messageParams().get("field"));
        assertTrue(definitions.listDefinitions(AttributeDefinition.Target.PERSON).getFirst().required());
    }

    private static ImportDocument definitionsDocument(List<ImportAttributeDefinitionRow> rows) {
        return ImportDocument.ofList(LocalDate.parse("2026-04-01"), false, null, "attributeDefinitions", rows);
    }

    @Test
    void importsTheHierarchiesAndRenamesTheDefaultOneByItsId() {
        HierarchyId defaultId = hierarchies.findByCode(TestIds.hierarchyCode("default")).orElseThrow().id();
        List<ImportHierarchyRow> rows = List.of(ImportRows.hierarchyRow().withExternalId("P").withCode("project")
                .withName("プロジェクト").toRow(),
                ImportRows.hierarchyRow().withId(defaultId).withName("組織図").toRow());

        ImportReport first = service.applyDocument(hierarchiesDocument(rows));
        ImportReport second = service.applyDocument(hierarchiesDocument(rows));
        ImportReport bad = service.applyDocument(hierarchiesDocument(List.of(ImportRows.hierarchyRow()
                .withExternalId("D").withCode("default").withName("組織図")
                .toRow(), ImportRows.hierarchyRow().withId(defaultId).withCode("project").withName("組織図").toRow(),
                ImportRows.hierarchyRow().withCode("finance").withName("管理会計").toRow())));

        assertEquals(Map.of("hierarchies", new Counts(1, 1, 0)), first.countsByList());
        assertEquals(Map.of("hierarchies", new Counts(0, 0, 2)), second.countsByList());
        assertEquals("組織図", hierarchies.findByCode(TestIds.hierarchyCode("default")).orElseThrow().name());
        assertEquals("fuhito/hierarchies/"
                + hierarchies.findByCode(TestIds.hierarchyCode("project")).orElseThrow().id(),
                first.allWrites().getFirst().resourcePath());
        assertEquals(hierarchies.findByCode(TestIds.hierarchyCode("project")).orElseThrow().id().value(),
                storedId(ExternalIdRow.ResourceKind.HIERARCHY, "import", "P"));
        // The code "default" is a value too, so it does not name the default hierarchy.
        assertEquals(List.of("hierarchies[0] hierarchy.code_taken", "hierarchies[1] import.value_fixed",
                "hierarchies[2] invalid.required"), errorsOf(bad));
    }

    private static ImportOrgUnitRow endingUnit(String externalId, LocalDate validTo, List<String> successorExternalIds,
            List<OrgUnitId> successorIds) {
        return ImportRows.orgUnitRow().withExternalId(externalId).withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(jaNames(externalId))).withValidFrom(LocalDate.parse("2020-04-01"))
                .withValidTo(validTo).withSuccessorExternalIds(successorExternalIds).withSuccessorIds(successorIds)
                .toRow();
    }

    private static ImportOrgUnitRow startingUnit(String externalId, LocalDate validFrom) {
        return ImportRows.orgUnitRow().withExternalId(externalId).withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(jaNames(externalId))).withValidFrom(validFrom).toRow();
    }

    @Test
    void tellsTheStorageWhenEachRowIsDone() {
        List<ImportOrgUnitRow> units = List.of(endingUnit("OLD", LocalDate.parse("2026-04-01"), List.of("NEW"), null),
                startingUnit("NEW", LocalDate.parse("2026-04-01")), unitRow("BAD", "部", "NONE"));

        ImportReport report = service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null, null,
                units));

        assertEquals(List.of("orgUnits[2] import.parent_unknown"), errorsOf(report));
        // One for each row, one for the new units, and one for the end of the unit with successors.
        assertEquals(5, rowsDone);
        assertFalse(running);
    }

    @Test
    void endsAUnitWithSuccessorsThatComeLaterInTheDocument() {
        List<ImportOrgUnitRow> rows = List.of(endingUnit("OLD", LocalDate.parse("2026-04-01"), List.of("NEW"), null),
                startingUnit("NEW", LocalDate.parse("2026-04-01")));

        ImportReport first = service.applyDocument(documentOf(LocalDate.parse("2020-04-01"), false, null, null, rows));
        ImportReport again = service.applyDocument(documentOf(LocalDate.parse("2020-04-01"), false, null, null, rows));

        assertEquals(List.of(), errorsOf(first));
        assertEquals(Map.of("orgUnits", new Counts(2, 0, 0)), first.countsByList());
        assertEquals(Map.of("orgUnits", new Counts(0, 0, 2)), again.countsByList());
        OrgUnitId old = storedUnitId("import", "OLD");
        OrgUnitId successor = storedUnitId("import", "NEW");
        assertEquals(successor, orgUnitReads.successionsOf(old).successors().getFirst().successorId());
        assertEquals("fuhito/org-units/" + old + "/succession", first.allWrites().getLast().resourcePath());

        ImportReport bad = service.applyDocument(documentOf(LocalDate.parse("2020-04-01"), false, null, null, List.of(
                endingUnit("OLD", LocalDate.parse("2026-04-01"), null, List.of(old)),
                endingUnit("A", null, List.of("NEW"), null),
                endingUnit("B", LocalDate.parse("2026-04-01"), List.of("NOPE"), null),
                endingUnit("C", LocalDate.parse("2026-04-01"), null, List.of(new OrgUnitId(uuidOf("nope")))))));

        assertEquals(List.of("orgUnits[1] invalid.required", "orgUnits[0] import.successors_differ",
                "orgUnits[2] import.successor_unknown", "orgUnits[3] import.id_unknown"), errorsOf(bad));
    }

    private static ImportOrgUnitRow linkedUnit(String externalId, String organizationAlias) {
        return ImportRows.orgUnitRow().withExternalId(externalId).withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(jaNames(externalId))).withOrganizationAlias(organizationAlias)
                .toRow();
    }

    private static ImportOrgUnitRow timedUnit(String externalId, String timeZone, String dayStart) {
        return ImportRows.orgUnitRow().withExternalId(externalId).withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(jaNames(externalId))).withTimeZone(timeZone).withDayStart(dayStart)
                .toRow();
    }

    @Test
    void setsTheTimeOfAUnitAndKeepsWhatARowLeavesOut() {
        ImportReport first = importUnits(LocalDate.parse("2026-04-01"), timedUnit("H", "Asia/Tokyo", "05:00"));
        ImportReport again = importUnits(LocalDate.parse("2026-04-01"), timedUnit("H", null, null));
        ImportReport same = importUnits(LocalDate.parse("2026-04-01"), timedUnit("H", "Asia/Tokyo", null));
        ImportReport cleared = importUnits(LocalDate.parse("2026-04-01"),
                ImportRows.clearingKeys(timedUnit("H", null, null), "dayStart"));

        OrgUnitId h = storedUnitId("import", "H");
        assertEquals(List.of(), errorsOf(first));
        assertEquals("fuhito/org-units/" + h + "/time-settings", first.allWrites().getLast().resourcePath());
        assertEquals(Map.of("orgUnits", new Counts(0, 0, 1)), again.countsByList());
        assertEquals(Map.of("orgUnits", new Counts(0, 0, 1)), same.countsByList());
        assertEquals(Map.of("orgUnits", new Counts(0, 1, 0)), cleared.countsByList());
        assertEquals(ZoneId.of("Asia/Tokyo"), orgUnitStore.findUnit(h).orElseThrow().timeZone());
        assertEquals(null, orgUnitStore.findUnit(h).orElseThrow().dayStart());
        assertEquals(1, errorsOf(importUnits(LocalDate.parse("2026-04-01"), timedUnit("H", "Nowhere/City",
                null))).size());
        assertEquals(List.of("orgUnits[0] invalid.blank"),
                errorsOf(importUnits(LocalDate.parse("2026-04-01"), timedUnit("H", "", null))));
    }

    @Test
    void linksAUnitToAnOrganizationByItsAliasAndAsksToManageIt() {
        ImportReport first = importUnits(LocalDate.parse("2026-04-01"), linkedUnit("H", "x-hospital"), linkedUnit("K",
                null));
        ImportReport again = importUnits(LocalDate.parse("2026-04-01"), linkedUnit("H", "x-hospital"), linkedUnit("K",
                null));
        ImportReport moved = importUnits(LocalDate.parse("2026-04-01"),
                ImportRows.clearingKeys(linkedUnit("H", null), "organizationAlias"), linkedUnit("K", "x-hospital"),
                linkedUnit("N", "nope"));

        OrgUnitId h = storedUnitId("import", "H");
        OrgUnitId k = storedUnitId("import", "K");
        assertEquals(List.of(), errorsOf(first));
        assertEquals(Map.of("orgUnits", new Counts(0, 0, 2)), again.countsByList());
        assertEquals("fuhito/org-units/" + h + "/organization", first.allWrites().get(1).resourcePath());
        assertEquals(List.of("orgUnits[2] import.organization_unknown"), errorsOf(moved));
        assertEquals(null, orgUnitStore.findUnit(h).orElseThrow().keycloakOrganizationId());
        OrganizationId hospital = new OrganizationId("org-x-hospital");
        assertEquals(hospital, orgUnitStore.findUnit(k).orElseThrow().keycloakOrganizationId());
        // The first link, then the old organization of the unlink, then the new one of the second link.
        assertEquals(List.of(hospital, hospital, hospital), managed);
    }

    @Test
    void movesAUnitInAHierarchyAndReportsEveryBadRowOfParents() {
        importUnits(LocalDate.parse("2026-04-01"), unitRow("P", "P", null), unitRow("C", "C", null), unitRow("D", "D",
                null),
                unitRow("E", "E", null), unitRow("F", "F", null));
        OrgUnitId p = storedUnitId("import", "P");
        OrgUnitId c = storedUnitId("import", "C");
        List<ImportOrgUnitParentRow> rows = List.of(
                ImportRows.orgUnitParentRow().withHierarchy("default").withOrgUnitExternalId("C")
                        .withParentExternalId("P").toRow(),
                ImportRows.orgUnitParentRow().withHierarchy("default").withOrgUnitId(p).toRow(),
                ImportRows.orgUnitParentRow().withHierarchy("default").withOrgUnitExternalId("C").withOrgUnitId(c)
                        .toRow(),
                ImportRows.orgUnitParentRow().withHierarchy("default").toRow(),
                ImportRows.orgUnitParentRow().withHierarchy("default").withOrgUnitId(new OrgUnitId(uuidOf("nope")))
                        .toRow(),
                ImportRows.orgUnitParentRow().withHierarchy("default").withOrgUnitExternalId("NOPE").toRow(),
                ImportRows.orgUnitParentRow().withHierarchy("default").withOrgUnitExternalId("C").toRow(),
                ImportRows.orgUnitParentRow().withHierarchy("default").withOrgUnitExternalId("D")
                        .withParentExternalId("P").withParentId(p).toRow(),
                ImportRows.orgUnitParentRow().withHierarchy("default").withOrgUnitExternalId("E")
                        .withParentId(new OrgUnitId(uuidOf("nope"))).toRow(),
                ImportRows.orgUnitParentRow().withHierarchy("default").withOrgUnitExternalId("F")
                        .withParentExternalId("NOPE").toRow());

        ImportReport report = service.applyDocument(ImportDocument.ofList(LocalDate.parse("2026-04-01"), false, null,
                "orgUnitParents",
                rows));

        assertEquals(Map.of("orgUnitParents", new Counts(0, 1, 1)), report.countsByList());
        assertEquals(List.of("orgUnitParents[2] import.org_unit_twice", "orgUnitParents[3] invalid.required",
                "orgUnitParents[4] import.id_unknown", "orgUnitParents[5] import.org_unit_unknown",
                "orgUnitParents[6] import.duplicate_row", "orgUnitParents[7] import.parent_twice",
                "orgUnitParents[8] import.parent_id_unknown", "orgUnitParents[9] import.parent_unknown"),
                errorsOf(report));
        assertEquals(p, orgUnitReads.getOrgUnit(c, LocalDate.parse("2026-04-01")).parentId());
        assertEquals("fuhito/org-units/" + c + "/parent", report.allWrites().getFirst().resourcePath());
    }

    private static ImportOrgUnitRow inHierarchy(ImportOrgUnitRow row, String hierarchy) {
        return new ImportOrgUnitRow(row.source(), row.externalId(), row.code(), row.primaryLanguage(), row.names(),
                row.unitType(), row.parentExternalId(), row.parentId(), row.displayOrder(), row.attributes(),
                row.validFrom(), row.validTo(), row.id(), row.successorExternalIds(), row.successorIds(),
                row.organizationAlias(), row.timeZone(), row.dayStart(), row.workLocation(), row.costCenter(),
                hierarchy, row.nullKeys());
    }

    @Test
    void aRowOfAnOrgUnitTakesOnlyTheDefaultHierarchy() {
        orgUnitStore.hierarchyCodes.put(hierarchyId("region-id"), TestIds.hierarchyCode("region"));
        importUnits(LocalDate.parse("2026-04-01"), unitRow("P", "P", null), unitRow("K", "K", null), unitRow("C", "C",
                "P"));
        OrgUnitId p = storedUnitId("import", "P");
        OrgUnitId c = storedUnitId("import", "C");

        // The list orgUnitParents gives a parent in another hierarchy, for a stored unit and a new one alike.
        ImportReport bad = importUnits(LocalDate.parse("2026-04-01"), inHierarchy(unitRow("C", "C", "K"), "region"),
                inHierarchy(unitRow("N", "N", null), "region"), inHierarchy(unitRow("P", "P", null), "nope"));
        assertEquals(List.of("orgUnits[0] invalid.value_fixed", "orgUnits[1] invalid.value_fixed",
                "orgUnits[2] invalid.value_fixed"), errorsOf(bad));
        assertEquals(Map.of("field", "hierarchy"), bad.rowErrors().getFirst().error().messageParams());
        ImportReport report = importUnits(LocalDate.parse("2026-04-01"), inHierarchy(unitRow("C", "C", "P"), "default"),
                inHierarchy(unitRow("O", "O", null), "default"));

        assertEquals(List.of(), errorsOf(report));
        assertEquals(Map.of("orgUnits", new Counts(1, 0, 1)), report.countsByList());
        assertEquals(p, orgUnitReads.getOrgUnit(c, LocalDate.parse("2026-04-01")).parentId());
        assertNull(orgUnitReads.getOrgUnit(c, LocalDate.parse("2026-04-01"),
                TestIds.hierarchyCode("region")).parentId());
    }

    private static ImportDocument hierarchiesDocument(List<ImportHierarchyRow> rows) {
        return ImportDocument.ofList(LocalDate.parse("2026-04-01"), false, null, "hierarchies", rows);
    }

    @Test
    void importsTheNamesOfAReferenceItemFromTheirDates() {
        List<ImportRefItemRow> rows = List.of(
                ImportRows.refItemRow().withExternalId("M1").withKind("JOB_TITLE").withCode("m1")
                        .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames("Manager")))
                        .withValidFrom(LocalDate.parse("2020-04-01")).toRow(),
                ImportRows.refItemRow().withExternalId("M1").withKind("JOB_TITLE").withCode("m1")
                        .withPrimaryLanguage("en")
                        .withNames(LanguageTags.keysAsText(ItemNames.englishNames("Senior Manager")))
                        .withValidFrom(LocalDate.parse("2023-04-01")).toRow());

        ImportReport first = service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null, rows, null));
        ImportReport again = service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null, rows, null));

        assertEquals(Map.of("refItems", new Counts(1, 1, 0)), first.countsByList());
        assertEquals(Map.of("refItems", new Counts(0, 0, 2)), again.countsByList());
        RefItem item = refItems.findByCode(TestCodes.jobTitleCode("m1")).orElseThrow();
        assertEquals(List.of("2020-04-01..2023-04-01 Manager", "2023-04-01..null Senior Manager"),
                refItems.namesOf(item.id()).stream()
                        .map(n -> n.validFrom() + ".." + n.validTo() + " " + n.names().primaryValue().name())
                        .toList());

        // A row without a date changes the names from the effective date.
        service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null,
                List.of(ImportRows.refItemRow().withExternalId("M1").withPrimaryLanguage("en")
                        .withNames(LanguageTags.keysAsText(ItemNames.englishNames("Head"))).toRow()),
                null));

        assertEquals(List.of("Manager", "Senior Manager", "Head"),
                refItems.namesOf(item.id()).stream().map(n -> n.names().primaryValue().name()).toList());
        assertEquals(LocalDate.of(2026, 4, 1), refItems.namesOf(item.id()).getLast().validFrom());
        // Two rows of the same names of an item would hide one of them.
        assertEquals(List.of("refItems[1] import.duplicate_row"),
                errorsOf(service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null,
                        List.of(rows.getFirst(), rows.getFirst()), null))));
    }

    @Test
    void changesAReferenceItemThatDiffers() {
        service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null,
                List.of(ImportRows.refItemRow().withExternalId("H").withKind("UNIT_TYPE").withCode("hospital")
                        .withPrimaryLanguage("ja").withNames(LanguageTags.keysAsText(ItemNames.japaneseNames("病院")))
                        .toRow()), null));

        ImportReport report = service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null,
                List.of(ImportRows.refItemRow().withExternalId("H").withKind("UNIT_TYPE").withCode("hospital")
                        .withPrimaryLanguage("ja").withNames(LanguageTags.keysAsText(ItemNames.japaneseNames("総合病院")))
                        .withDisplayOrder(3).withActive(false).toRow()), null));

        assertEquals(Map.of("refItems", new Counts(0, 1, 0)), report.countsByList());
        assertFalse(report.allWrites().getFirst().isCreation());
        RefItem item = refItems.findByCode(TestCodes.unitTypeCode("hospital")).orElseThrow();
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new RefItemName("総合病院")), item.names());
        assertEquals(3, item.displayOrder());
        assertFalse(item.active());
    }

    @Test
    void reportsEveryBadReferenceItemAndStillAppliesTheGoodOnes() {
        List<ImportRefItemRow> rows = new ArrayList<>();
        rows.add(ImportRows.refItemRow().withExternalId("OK").withKind("UNIT_TYPE").withCode("ok")
                .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames("OK"))).toRow());
        rows.add(ImportRows.refItemRow().withExternalId("X1").withKind("NOPE").withCode("x").withPrimaryLanguage("en")
                .withNames(LanguageTags.keysAsText(ItemNames.englishNames("x"))).toRow());
        rows.add(null);
        rows.add(ImportRows.refItemRow().withExternalId("X2").withCode("x").withPrimaryLanguage("en")
                .withNames(LanguageTags.keysAsText(ItemNames.englishNames("x"))).toRow());
        rows.add(ImportRows.refItemRow().withExternalId("X3").withKind("UNIT_TYPE").withCode("bad code")
                .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames("x"))).toRow());
        rows.add(ImportRows.refItemRow().withExternalId("X4").withKind("UNIT_TYPE").withCode("blank")
                .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames(" "))).toRow());

        ImportReport report = service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null, rows, null));

        assertEquals(List.of("refItems[1] invalid.kind", "refItems[2] invalid.required",
                "refItems[3] invalid.required", "refItems[4] invalid.code", "refItems[5] invalid.blank"),
                errorsOf(report));
        assertEquals(Map.of("refItems", new Counts(1, 0, 0)), report.countsByList());
    }

    @Test
    void aRowNamesAStoredReferenceItemByItsIdOrExternalIdAndNeverByItsCode() {
        service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null,
                List.of(ImportRows.refItemRow().withExternalId("W").withKind("UNIT_TYPE").withCode("ward")
                        .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames("Ward")))
                        .toRow()),
                null));
        String ward = storedId(ExternalIdRow.ResourceKind.REF_ITEM, "import", "W");

        ImportReport report = service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null, List.of(
                ImportRows.refItemRow().withKind("UNIT_TYPE").withCode("room").withPrimaryLanguage("en")
                        .withNames(LanguageTags.keysAsText(ItemNames.englishNames("Room"))).toRow(),
                ImportRows.refItemRow().withExternalId("W2").withKind("UNIT_TYPE").withCode("ward")
                        .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames("Ward")))
                        .toRow(),
                ImportRows.refItemRow().withId(new RefItemId(ward)).withPrimaryLanguage("en")
                        .withNames(LanguageTags.keysAsText(ItemNames.englishNames("Ward"))).toRow(),
                ImportRows.refItemRow().withExternalId("W").withKind("OCCUPATION").withCode("ward")
                        .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames("Ward")))
                        .toRow(),
                ImportRows.refItemRow().withId(new RefItemId(uuidOf("nope"))).withKind("UNIT_TYPE").withCode("x")
                        .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames("x")))
                        .toRow()), null));

        assertEquals(List.of("refItems[0] invalid.required", "refItems[1] ref_item.code_taken",
                "refItems[3] import.value_fixed", "refItems[4] import.id_unknown"), errorsOf(report));
        assertEquals("kind", report.rowErrors().get(2).error().messageParams().get("field"));
        assertEquals(Map.of("refItems", new Counts(0, 0, 1)), report.countsByList());
    }

    @Test
    void importsOrgUnitsInAnyOrder() {
        ImportReport report = importUnits(LocalDate.parse("2026-04-01"),
                unitRow("W1", "Ward", "N"),
                unitRow("N", "Nursing", "H"),
                unitRow("H", "Hospital", null));

        assertEquals(List.of(), errorsOf(report));
        assertEquals(Map.of("orgUnits", new Counts(3, 0, 0)), report.countsByList());
        assertEquals(List.of("Hospital", "Nursing < Hospital", "Ward < Nursing"),
                treeOn(LocalDate.parse("2026-04-01")));
        assertEquals(List.of("Hospital", "Nursing", "Ward"), report.allWrites().stream()
                .map(w -> ((OrgUnitWrite) w).state().version().names().primaryValue().name()).toList());
        assertEquals(sourceSystem("import"),
                orgUnitStore.findUnit(storedUnitId("import", "H")).orElseThrow()
                        .source());
    }

    @Test
    void theSameDocumentTwiceChangesNothing() {
        ImportOrgUnitRow[] rows = {
            ImportRows.orgUnitRow().withSource("hr").withExternalId("H").withCode("hq").withPrimaryLanguage("en")
                    .withNames(Map.of("en", new OrgUnitName("Hospital", "H", null), "ja",
                            new OrgUnitName("病院", "病", "びょういん")))
                    .withDisplayOrder(2).withAttributes(Map.of("beds", 100)).toRow(),
            ImportRows.orgUnitRow().withSource("hr").withExternalId("N").withPrimaryLanguage("ja")
                    .withNames(LanguageTags.keysAsText(jaNames("Nursing"))).withParentExternalId("H").toRow()};
        importUnits(LocalDate.parse("2026-04-01"), rows);

        ImportReport again = importUnits(LocalDate.parse("2026-04-01"), rows);
        ImportReport later = importUnits(LocalDate.parse("2027-04-01"), rows);

        assertEquals(Map.of("orgUnits", new Counts(0, 0, 2)), again.countsByList());
        assertEquals(Map.of("orgUnits", new Counts(0, 0, 2)), later.countsByList());
        assertEquals(List.of(), later.allWrites());
        assertEquals(1, orgUnitStore.versionsOf(storedUnitId("hr", "H")).size());
    }

    @Test
    void aChangedDocumentRenamesMovesAndEndsFromTheEffectiveDate() {
        importUnits(LocalDate.parse("2026-04-01"), unitRow("H", "Hospital", null), unitRow("A", "A", "H"), unitRow("B",
                "B", "H"),
                unitRow("C", "C", "A"));

        ImportReport report = importUnits(LocalDate.parse("2027-04-01"),
                unitRow("H", "General Hospital", null),
                unitRow("C", "C", "B"),
                ImportRows.orgUnitRow().withExternalId("A").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(jaNames("A"))).withParentExternalId("H")
                        .withValidTo(LocalDate.parse("2027-04-01")).toRow(),
                unitRow("B", "B", "H"),
                unitRow("D", "D", "B"));

        assertEquals(List.of(), errorsOf(report));
        assertEquals(Map.of("orgUnits", new Counts(1, 3, 1)), report.countsByList());
        assertEquals(List.of("Hospital", "A < Hospital", "C < A", "B < Hospital"),
                treeOn(LocalDate.parse("2027-03-31")));
        assertEquals(List.of("General Hospital", "B < General Hospital", "C < B", "D < B"),
                treeOn(LocalDate.parse("2027-04-01")));
        assertEquals(List.of("", "/parent", "/end", ""), report.allWrites().stream()
                .map(w -> w.resourcePath().substring("fuhito/org-units/".length() + 36)).toList());
        // The same document again finds nothing to do, the ended unit included.
        assertEquals(new Counts(0, 0, 4), importUnits(LocalDate.parse("2027-03-31"),
                unitRow("H", "Hospital", null), unitRow("B", "B", "H"), unitRow("C", "C", "A"),
                ImportRows.orgUnitRow().withExternalId("A").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(jaNames("A"))).withParentExternalId("H")
                        .withValidTo(LocalDate.parse("2027-04-01")).toRow()).countsByList().get("orgUnits"));
    }

    @Test
    void aNewUnitMayHaveItsOwnStartDateAndAnEndDate() {
        ImportReport report = importUnits(LocalDate.parse("2026-04-01"),
                ImportRows.orgUnitRow().withExternalId("OLD").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(jaNames("Old"))).withValidFrom(LocalDate.parse("2001-04-01"))
                        .withValidTo(LocalDate.parse("2027-04-01")).toRow());

        assertEquals(List.of(), errorsOf(report));
        var versions = orgUnitStore.versionsOf(storedUnitId("import", "OLD"));
        assertEquals(LocalDate.of(2001, 4, 1), versions.getFirst().period().from());
        assertEquals(LocalDate.of(2027, 4, 1), versions.getFirst().period().to());
        assertEquals(2, report.allWrites().size());
    }

    @Test
    void theSourceSeparatesExternalIds() {
        ImportReport report = service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, "hr-a", null,
                List.of(
                unitRow("1", "From A", null),
                ImportRows.orgUnitRow().withSource("hr-b").withExternalId("1").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(jaNames("From B"))).toRow(),
                ImportRows.orgUnitRow().withSource("hr-b").withExternalId("2").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(jaNames("Child of B"))).withParentExternalId("1").toRow())));

        assertEquals(List.of(), errorsOf(report));
        assertEquals(List.of("From A", "From B", "Child of B < From B"), treeOn(LocalDate.parse("2026-04-01")));
        assertEquals(sourceSystem("hr-a"),
                orgUnitStore.findUnit(storedUnitId("hr-a", "1")).orElseThrow().source());
    }

    @Test
    void aParentMayBeStoredAlready() {
        importUnits(LocalDate.parse("2026-04-01"), unitRow("H", "Hospital", null));

        assertEquals(List.of(), errorsOf(importUnits(LocalDate.parse("2026-10-01"), unitRow("N", "Nursing", "H"))));
        assertEquals(List.of("Hospital", "Nursing < Hospital"), treeOn(LocalDate.parse("2026-10-01")));
    }

    private static ImportOrgUnitRow typedUnit(String externalId, String name, String unitType,
            String parentExternalId) {
        return ImportRows.orgUnitRow().withExternalId(externalId).withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(jaNames(name))).withUnitType(unitType)
                .withParentExternalId(parentExternalId).toRow();
    }

    @Test
    void importsTheMarkOfRollupUnitsAndKeepsTheirUnitsOutOfTheDefaultHierarchy() {
        orgUnitStore.refItems = refItems;
        ImportReport items = service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null, List.of(
                ImportRows.refItemRow().withExternalId("R").withKind("UNIT_TYPE").withCode("region")
                        .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames("Region")))
                        .withUnitCategory("ROLLUP_UNIT").toRow(),
                ImportRows.refItemRow().withExternalId("X").withKind("UNIT_TYPE").withCode("x")
                        .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames("X")))
                        .withUnitCategory("ROLLUP").toRow(),
                ImportRows.refItemRow().withExternalId("Y").withKind("JOB_TITLE").withCode("y")
                        .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames("Y")))
                        .withUnitCategory("ROLLUP_UNIT").toRow()),
                null));
        assertEquals(List.of("refItems[1] invalid.choice", "refItems[2] ref_item.unit_category_kind"),
                errorsOf(items));
        assertEquals(UnitCategory.ROLLUP_UNIT,
                refItems.findByCode(TestCodes.unitTypeCode("region")).orElseThrow().unitCategory());
        // A row that leaves the mark out keeps it.
        assertEquals(List.of(), errorsOf(service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null,
                List.of(ImportRows.refItemRow().withExternalId("R").withKind("UNIT_TYPE").withCode("region")
                        .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames("Region")))
                        .withDisplayOrder(1).toRow()), null))));
        assertEquals(UnitCategory.ROLLUP_UNIT,
                refItems.findByCode(TestCodes.unitTypeCode("region")).orElseThrow().unitCategory());

        ImportReport units = importUnits(LocalDate.parse("2026-04-01"), unitRow("H", "Hospital", null), unitRow("W",
                "Ward", "H"),
                typedUnit("K", "Kanto", "region", null), typedUnit("B", "Bad", "region", "H"),
                unitRow("C", "Child", "K"));

        assertEquals(List.of("orgUnits[3] org_unit.rollup_has_parent", "orgUnits[4] org_unit.rollup_has_child"),
                errorsOf(units));
        assertEquals(List.of("Hospital", "Ward < Hospital"), treeOn(LocalDate.parse("2026-04-01")));
        OrgUnitId ward = storedUnitId("import", "W");
        // A row that makes a unit a rollup unit and clears the parent takes the parent away first.
        assertEquals(List.of("orgUnits[0] org_unit.rollup_has_parent"),
                errorsOf(importUnits(LocalDate.parse("2026-06-01"), typedUnit("W", "Ward", "region", null))));
        assertEquals(List.of(), errorsOf(importUnits(LocalDate.parse("2026-06-01"),
                ImportRows.clearingKeys(typedUnit("W", "Ward", "region", null), "parentExternalId"))));
        assertEquals(UnitCategory.ROLLUP_UNIT,
                orgUnitReads.getOrgUnit(ward, LocalDate.parse("2026-06-01")).unitCategory());
        assertEquals(List.of("Hospital"), treeOn(LocalDate.parse("2026-06-01")));
        assertEquals(List.of("orgUnits[0] org_unit.rollup_has_parent"),
                errorsOf(importUnits(LocalDate.parse("2026-07-01"), typedUnit("W", "Ward", "region", "H"))));
        // A row that clears the rollup type can give the unit a parent at once.
        assertEquals(List.of(), errorsOf(importUnits(LocalDate.parse("2026-08-01"),
                ImportRows.clearingKeys(unitRow("W", "Ward", "H"), "unitType"))));
        assertEquals(List.of("Hospital", "Ward < Hospital"), treeOn(LocalDate.parse("2026-08-01")));
        assertEquals(List.of("Hospital"), treeOn(LocalDate.parse("2026-07-31")));
    }

    private static ImportOrgUnitRow codedUnit(String externalId, String code, String parentExternalId) {
        return ImportRows.orgUnitRow().withExternalId(externalId).withCode(code).withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(jaNames(externalId))).withParentExternalId(parentExternalId).toRow();
    }

    // The reads of one unit, of the units of a list, of the work locations and cost centers that apply, and of one
    // ID of another system.
    private List<Integer> countReads(Supplier<ImportReport> run) {
        int one = orgUnitStore.oneReads;
        int many = orgUnitStore.manyReads;
        int defaults = orgUnitStore.defaultsReads;
        int single = externalIdStore.singleFinds;
        assertEquals(List.of(), errorsOf(run.get()));
        return List.of(orgUnitStore.oneReads - one, orgUnitStore.manyReads - many,
                orgUnitStore.defaultsReads - defaults, externalIdStore.singleFinds - single);
    }

    @Test
    void readsWhatTheRowsOfAListOfUnitsNameWithOneReadForEachKind() {
        ImportOrgUnitRow[] rows = {codedUnit("H", "h", null), codedUnit("N", "n", "H"), codedUnit("W", "w", "N")};

        // The new units read the codes of the list, and then what applies to them on their first date.
        assertEquals(List.of(0, 1, 1, 0), countReads(() -> importUnits(LocalDate.parse("2026-04-01"), rows)));
        // The same units again read the units, their versions, their parents, and the codes.
        assertEquals(List.of(0, 4, 0, 0), countReads(() -> importUnits(LocalDate.parse("2026-04-01"), rows)));
        assertEquals(List.of("H", "N < H", "W < N"), treeOn(LocalDate.parse("2026-04-01")));
        assertEquals(new Counts(0, 0, 3), importUnits(LocalDate.parse("2026-04-01"),
                rows).countsByList().get("orgUnits"));
    }

    @Test
    void aRowOfUnitsSeesTheCodesOfTheRowsBeforeIt() {
        importUnits(LocalDate.parse("2026-04-01"), codedUnit("S", "s", null), codedUnit("R", "r", null));

        ImportReport report = importUnits(LocalDate.parse("2027-04-01"), codedUnit("A", "a", null), codedUnit("B", "a",
                null),
                codedUnit("S", "t", null), codedUnit("D", "s", null), codedUnit("E", "t", null),
                codedUnit("F", "u", null), codedUnit("R", "u", null));

        // A new unit cannot take the code of a new one before it or the code that a stored one took before it. It
        // can take the code that a stored one gave up before it. A stored unit cannot take the code of a new one
        // before it.
        assertEquals(List.of("orgUnits[1] org_unit.code_taken", "orgUnits[4] org_unit.code_taken",
                "orgUnits[6] org_unit.code_taken"), errorsOf(report));
        assertEquals(new Counts(3, 1, 0), report.countsByList().get("orgUnits"));
    }

    @Test
    void reportsEveryBadOrgUnitRow() {
        List<ImportOrgUnitRow> rows = new ArrayList<>();
        rows.add(unitRow("OK", "OK", null));
        rows.add(unitRow(null, "No ID", null));
        rows.add(null);
        rows.add(unitRow("OK", "Duplicate", null));
        rows.add(unitRow("ORPHAN", "Orphan", "NOPE"));
        rows.add(unitRow("BLANK", " ", null));
        rows.add(unitRow("CHILD", "Child of blank", "BLANK"));
        rows.add(unitRow("X", "X", "Y"));
        rows.add(unitRow("Y", "Y", "X"));
        rows.add(ImportRows.orgUnitRow().withSource("bad source").withExternalId("S").withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(jaNames("S"))).toRow());
        rows.add(ImportRows.orgUnitRow().withExternalId("TYPE").withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(jaNames("T"))).withUnitType("nope").toRow());
        rows.add(ImportRows.orgUnitRow().withExternalId("TWICE").withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(jaNames("T"))).withParentExternalId("OK")
                .withParentId(new OrgUnitId(uuidOf("id"))).toRow());
        rows.add(ImportRows.orgUnitRow().withExternalId("NO-ID").withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(jaNames("T"))).withParentId(new OrgUnitId(uuidOf("nope"))).toRow());

        ImportReport report = service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null, null, rows));

        assertEquals(List.of(
                "orgUnits[1] invalid.required",
                "orgUnits[2] invalid.required",
                "orgUnits[3] import.duplicate_row",
                "orgUnits[5] invalid.blank",
                "orgUnits[9] invalid.code",
                "orgUnits[4] import.parent_unknown",
                "orgUnits[6] import.parent_failed",
                "orgUnits[8] import.parent_cycle",
                "orgUnits[7] import.parent_failed",
                "orgUnits[10] org_unit.unit_type_unknown",
                "orgUnits[11] import.parent_twice",
                "orgUnits[12] import.parent_id_unknown"), errorsOf(report));
        assertEquals(new Counts(1, 0, 0), report.countsByList().get("orgUnits"));
        assertEquals(Map.of("field", "names.ja.name"), report.rowErrors().get(3).error().messageParams());
        assertEquals(Map.of("field", "source"), report.rowErrors().get(4).error().messageParams());
        assertEquals(Map.of("parentExternalId", "NOPE"), report.rowErrors().get(5).error().messageParams());
    }

    @Test
    void aRowCanNameAStoredUnitByItsId() {
        importUnits(LocalDate.parse("2026-04-01"), unitRow("H", "Hospital", null));
        OrgUnitId id = storedUnitId("import", "H");

        ImportReport renamed = importUnits(LocalDate.parse("2026-05-01"), ImportRows.orgUnitRow()
                .withPrimaryLanguage("ja").withNames(LanguageTags.keysAsText(jaNames("Main hospital"))).withId(id)
                .toRow());

        assertEquals(List.of(), errorsOf(renamed));
        assertEquals(new Counts(0, 1, 0), renamed.countsByList().get("orgUnits"));
        assertEquals("Main hospital",
                orgUnitReads.getOrgUnit(id, LocalDate.parse("2026-05-01")).version().names().primaryValue().name());
        assertEquals(List.of("orgUnits[0] import.id_unknown", "orgUnits[1] import.id_mismatch"),
                errorsOf(importUnits(LocalDate.parse("2026-05-01"),
                        ImportRows.orgUnitRow().withPrimaryLanguage("ja")
                                .withNames(LanguageTags.keysAsText(jaNames("X"))).withId(new OrgUnitId(uuidOf("nope")))
                                .toRow(),
                        ImportRows.orgUnitRow().withExternalId("OTHER").withPrimaryLanguage("ja")
                                .withNames(LanguageTags.keysAsText(jaNames("X"))).withId(id).toRow())));
    }

    @Test
    void theSameDocumentAgainChangesNothingForRowsThatDoNotHoldOnItsDate() {
        importTwoUnits();
        ImportOrgUnitRow ending = ImportRows.orgUnitRow().withExternalId("W").withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(jaNames("Ward"))).withParentExternalId("H")
                .withValidTo(LocalDate.parse("2027-04-01")).toRow();
        ImportOrgUnitRow later = ImportRows.orgUnitRow().withExternalId("L").withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(jaNames("Lab"))).withParentExternalId("H")
                .withValidFrom(LocalDate.parse("2027-05-01")).toRow();
        ImportPeriodOfServiceRow hired = ImportRows.periodOfServiceRow().withExternalId("E9").withUsername("doctor")
                .withValidFrom(LocalDate.parse("2027-05-01")).toRow();
        ImportAssignmentRow placed = ImportRows.assignmentRow().withExternalId("A9").withPeriodOfServiceExternalId("E9")
                .withOrgUnitExternalId("L").withPrimary(true).withValidFrom(LocalDate.parse("2027-05-01")).toRow();
        ImportDocument document = ImportRows.documentOn(LocalDate.parse("2027-04-01"))
                .withOrgUnits(List.of(ending, later)).withPeriodsOfService(List.of(hired))
                .withAssignments(List.of(placed)).toDocument();
        assertEquals(List.of(), errorsOf(service.applyDocument(document)));

        ImportReport again = service.applyDocument(document);

        assertEquals(List.of(), errorsOf(again));
        assertEquals(List.of(), again.allWrites());

        // A change of a unit that starts later still needs a date on which the unit exists.
        ImportReport renamed = service.applyDocument(ImportRows.documentOn(LocalDate.parse("2027-04-01"))
                .withOrgUnits(List.of(ImportRows.orgUnitRow().withExternalId("L").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(jaNames("Laboratory"))).withParentExternalId("H").toRow()))
                .toDocument());
        assertEquals(List.of("orgUnits[0] org_unit.not_valid_on"), errorsOf(renamed));
    }

    @Test
    void anExistingUnitMustExistOnTheEffectiveDate() {
        importUnits(LocalDate.parse("2026-04-01"), unitRow("H", "Hospital", null));

        assertEquals(List.of("orgUnits[0] org_unit.not_valid_on"),
                errorsOf(importUnits(LocalDate.parse("2026-03-01"), unitRow("H", "Renamed", null))));
    }

    private static ImportPeriodOfServiceRow periodOfService(String externalId, String username, String status,
            LocalDate validTo, String endReason) {
        return ImportRows.periodOfServiceRow().withExternalId(externalId).withUsername(username).withStatus(status)
                .withValidTo(validTo).withEndReason(endReason).toRow();
    }

    private static ImportAssignmentRow assignmentRow(String externalId, String periodOfService, String orgUnit,
            boolean primary, LocalDate validTo) {
        return ImportRows.assignmentRow().withExternalId(externalId).withPeriodOfServiceExternalId(periodOfService)
                .withOrgUnitExternalId(orgUnit).withPrimary(primary).withValidTo(validTo).toRow();
    }

    private ImportReport importPeople(LocalDate effectiveDate, List<ImportPeriodOfServiceRow> periodOfServiceRows,
            List<ImportAssignmentRow> assignmentRows) {
        return service.applyDocument(ImportRows.documentOn(effectiveDate).withPeriodsOfService(periodOfServiceRows)
                .withAssignments(assignmentRows).toDocument());
    }

    @Test
    void importsPeopleAlsoWithNoUserAndNamesThemFromPeriodsOfService() {
        importTwoUnits();
        // The nurse has a person already, made for the user by an earlier period of service.
        importPeople(LocalDate.parse("2026-04-01"), List.of(periodOfService("E0", "nurse", null, null, null)), null);
        PersonId nurse = personStore.findByUser(userId("user-nurse")).orElseThrow().id();
        List<ImportPersonRow> rows = List.of(
                ImportRows.personRow().withExternalId("P1").withPrimaryLanguage("ja")
                        .withNames(Map.of("ja", new PersonName("山田 花子", "やまだ はなこ"), "en",
                                new PersonName("Hanako Yamada", null)))
                        .withAttributes(Map.of("note", "retired")).toRow(),
                ImportRows.personRow().withUsername("nurse").withId(nurse).toRow());

        ImportReport first = service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01")).withPeople(rows)
                .toDocument());

        assertEquals(new Counts(1, 0, 1), first.countsByList().get("people"));
        Person retired = personStore.findById(storedPersonId("import", "P1")).orElseThrow();
        assertEquals(null, retired.userId());
        assertEquals("やまだ はなこ", retired.names().primaryValue().phoneticName());
        assertEquals(new Counts(0, 0, 2), service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withPeople(rows).toDocument()).countsByList().get("people"));

        // A period of service row names the person with no user.
        ImportPeriodOfServiceRow old = ImportRows.periodOfServiceRow().withExternalId("E9")
                .withValidFrom(LocalDate.parse("1990-04-01")).withValidTo(LocalDate.parse("2000-04-01"))
                .withPersonExternalId("P1").toRow();
        assertEquals(List.of(), service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withPeriodsOfService(List.of(old)).toDocument()).rowErrors());
        assertEquals(retired.id(),
                periodOfServiceStore.findById(storedPeriodOfServiceId("import", "E9"))
                        .orElseThrow().personId());
        // A row for that stored period of service may name nobody.
        ImportPeriodOfServiceRow again = ImportRows.periodOfServiceRow().withExternalId("E9")
                .withValidTo(LocalDate.parse("2000-04-01")).toRow();
        assertEquals(new Counts(0, 0, 1), service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withPeriodsOfService(List.of(again)).toDocument()).countsByList().get("periodsOfService"));

        ImportPeriodOfServiceRow unknown = ImportRows.periodOfServiceRow().withExternalId("E8")
                .withValidFrom(LocalDate.parse("1990-04-01")).withPersonExternalId("P7").toRow();
        assertEquals("import.person_unknown", service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withPeriodsOfService(List.of(unknown)).toDocument()).rowErrors().getFirst().error().errorCode());
        ImportPeriodOfServiceRow mismatch = ImportRows.periodOfServiceRow().withExternalId("E7").withUsername("nurse")
                .withValidFrom(LocalDate.parse("1990-04-01")).withPersonExternalId("P1").toRow();
        assertEquals("import.user_mismatch", service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withPeriodsOfService(List.of(mismatch)).toDocument()).rowErrors().getFirst().error().errorCode());
        ImportPersonRow renamed = ImportRows.personRow().withExternalId("P1").withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(japaneseNames("山田 華子"))).toRow();
        assertEquals(new Counts(0, 1, 0), service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withPeople(List.of(renamed)).toDocument()).countsByList().get("people"));
    }

    private ImportReport importPersons(ImportPersonRow... rows) {
        return service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01")).withPeople(List.of(rows))
                .toDocument());
    }

    private static ImportPersonRow ofUser(String externalId, String username, PersonId id) {
        return ImportRows.personRow().withExternalId(externalId).withUsername(username).withId(id).toRow();
    }

    private static ImportPersonRow namedFrom(String externalId, String name, String validFrom) {
        return ImportRows.personRow().withExternalId(externalId).withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(japaneseNames(name)))
                .withValidFrom(validFrom == null ? null : LocalDate.parse(validFrom)).toRow();
    }

    private ImportReport importPersonsOn(String effectiveDate, ImportPersonRow... rows) {
        return service.applyDocument(ImportRows.documentOn(LocalDate.parse(effectiveDate)).withPeople(List.of(rows))
                .toDocument());
    }

    private List<String> namePeriodsOf(String externalId) {
        return personStore.namesOf(storedPersonId("import", externalId)).stream()
                .map(period -> period.validFrom() + ".." + period.validTo() + " "
                        + period.names().primaryValue().name())
                .toList();
    }

    @Test
    void aRowOfAStoredPersonGivesNamesFromTheEffectiveDateAndKeepsTheOldNames() {
        assertEquals(new Counts(1, 0, 0),
                importPersonsOn("2026-04-01", namedFrom("P1", "山田 花子", null)).countsByList().get("people"));
        assertEquals(List.of("null..null 山田 花子"), namePeriodsOf("P1"));

        ImportReport renamed = importPersonsOn("2027-04-01", namedFrom("P1", "佐藤 花子", null));

        assertEquals(new Counts(0, 1, 0), renamed.countsByList().get("people"));
        assertEquals(List.of("null..2027-04-01 山田 花子", "2027-04-01..null 佐藤 花子"), namePeriodsOf("P1"));
        // A row compares with the names of its date, so the same row changes nothing the second time.
        assertEquals(new Counts(0, 0, 1),
                importPersonsOn("2027-04-01", namedFrom("P1", "佐藤 花子", null)).countsByList().get("people"));
        assertEquals(new Counts(0, 0, 1),
                importPersonsOn("2026-10-01", namedFrom("P1", "山田 花子", null)).countsByList().get("people"));
        // The effective date that starts stored names corrects them.
        assertEquals(new Counts(0, 1, 0),
                importPersonsOn("2027-04-01", namedFrom("P1", "佐藤 華子", null)).countsByList().get("people"));
        assertEquals(List.of("null..2027-04-01 山田 花子", "2027-04-01..null 佐藤 華子"), namePeriodsOf("P1"));
    }

    @Test
    void aRowWithADateGivesNamesFromThatDate() {
        assertEquals(List.of(), errorsOf(importPersonsOn("2026-04-01", namedFrom("P1", "山田 花子", "2015-04-01"),
                namedFrom("P2", "鈴木 一郎", null))));
        assertEquals(List.of("2015-04-01..null 山田 花子"), namePeriodsOf("P1"));

        ImportReport dated = importPersonsOn("2026-04-01", namedFrom("P1", "佐藤 花子", "2021-04-01"),
                namedFrom("P2", "鈴木 太郎", "2010-04-01"));

        assertEquals(new Counts(0, 2, 0), dated.countsByList().get("people"));
        assertEquals(List.of("2015-04-01..2021-04-01 山田 花子", "2021-04-01..null 佐藤 花子"), namePeriodsOf("P1"));
        assertEquals(List.of("null..2010-04-01 鈴木 一郎", "2010-04-01..null 鈴木 太郎"), namePeriodsOf("P2"));
        // The names of a date before the first names hold until them.
        assertEquals(new Counts(0, 1, 0), importPersonsOn("2026-04-01", namedFrom("P1", "旧姓 花子", "2012-04-01"))
                .countsByList().get("people"));
        assertEquals(List.of("2012-04-01..2015-04-01 旧姓 花子", "2015-04-01..2021-04-01 山田 花子",
                "2021-04-01..null 佐藤 花子"), namePeriodsOf("P1"));
        assertEquals(new Counts(0, 0, 1), importPersonsOn("2026-04-01", namedFrom("P1", "山田 花子", "2018-04-01"))
                .countsByList().get("people"));
    }

    @Test
    void twoRowsOfOnePersonWithTwoDatesLoadTwoPeriodsOfNames() {
        ImportReport loaded = importPersonsOn("2026-04-01", namedFrom("P1", "山田 花子", null),
                namedFrom("P1", "佐藤 花子", "2021-04-01"), namedFrom("P2", "鈴木 一郎", null));

        assertEquals(List.of(), errorsOf(loaded));
        assertEquals(new Counts(2, 1, 0), loaded.countsByList().get("people"));
        assertEquals(List.of("null..2021-04-01 山田 花子", "2021-04-01..null 佐藤 花子"), namePeriodsOf("P1"));
        assertEquals(List.of("null..null 鈴木 一郎"), namePeriodsOf("P2"));
        // The same file changes nothing the second time.
        assertEquals(new Counts(0, 0, 3), importPersonsOn("2026-04-01", namedFrom("P1", "山田 花子", "2020-04-01"),
                namedFrom("P1", "佐藤 花子", "2021-04-01"), namedFrom("P2", "鈴木 一郎", null))
                .countsByList().get("people"));

        ImportReport twice = importPersonsOn("2026-04-01", namedFrom("P1", "佐藤 花子", "2021-04-01"),
                namedFrom("P1", "佐藤 華子", "2021-04-01"));
        assertEquals(List.of("people[1] import.duplicate_row"), errorsOf(twice));
        // A row with no date has the effective date.
        assertEquals(List.of("people[1] import.duplicate_row"), errorsOf(importPersonsOn("2026-04-01",
                namedFrom("P1", "佐藤 花子", null), namedFrom("P1", "佐藤 華子", "2026-04-01"))));
    }

    @Test
    void aRowWithADateNeedsNames() {
        ImportReport unnamed = importPersonsOn("2026-04-01", ImportRows.personRow().withExternalId("P1")
                .withUsername("nurse").withValidFrom(LocalDate.parse("2021-04-01")).toRow());

        assertEquals(List.of("people[0] person.valid_from_needs_names"), errorsOf(unnamed));
        assertTrue(personStore.findByUser(userId("user-nurse")).isEmpty());

        assertEquals(List.of(), errorsOf(importPersonsOn("2026-04-01", ImportRows.personRow().withExternalId("P1")
                .withUsername("nurse").withPrimaryLanguage("ja")
                .withNames(LanguageTags.keysAsText(japaneseNames("山田 花子"))).toRow())));
        // A row that leaves out the names keeps them, so it has names for its date.
        assertEquals(new Counts(0, 0, 1), importPersonsOn("2026-04-01", ImportRows.personRow().withExternalId("P1")
                .withValidFrom(LocalDate.parse("2021-04-01")).toRow()).countsByList().get("people"));
        assertEquals(List.of("null..null 山田 花子"), namePeriodsOf("P1"));
    }

    @Test
    void aNewPersonCannotTakeAUserWhoHasAPerson() {
        assertEquals(List.of(), errorsOf(importPersons(ofUser("P1", "nurse", null))));
        PersonId nurse = storedPersonId("import", "P1");

        ImportReport taken = importPersons(ofUser("P2", "nurse", null));
        assertEquals(List.of("people[0] import.user_taken"), errorsOf(taken));
        assertEquals(Map.of("userId", "user-nurse", "personId", nurse.value()),
                taken.rowErrors().getFirst().error().messageParams());
        assertTrue(externalIdStore.idOf(ExternalIdRow.ResourceKind.PERSON, "import", "P2").isEmpty());

        // The file names the person of the user by its ID or by an external ID that it has.
        assertEquals(new Counts(0, 0, 1), importPersons(ofUser(null, "nurse", nurse)).countsByList().get("people"));
        assertEquals(new Counts(0, 0, 1), importPersons(ofUser("P1", "nurse", null)).countsByList().get("people"));
        // A row of a stored person that names another user links the person to that user.
        assertEquals(new Counts(0, 1, 0), importPersons(ofUser("P1", "doctor", null)).countsByList().get("people"));
        assertEquals(userId("user-doctor"), personStore.findById(nurse).orElseThrow().userId());
        assertEquals(new Counts(1, 0, 0), importPersons(ofUser("P3", "nurse", null)).countsByList().get("people"));
        assertEquals(List.of("people[0] person.user_taken"), errorsOf(importPersons(ofUser(null, "nurse", nurse))));
    }

    @Test
    void aRowThatNamesTheUserByIdAndByUsernameFails() {
        importTwoUnits();

        ImportReport person = importPersons(ImportRows.personRow().withExternalId("P1").withUsername("nurse")
                .withUserId("user-doctor").toRow());
        assertEquals(List.of("people[0] import.user_twice"), errorsOf(person));
        assertEquals(Map.of("field", "userId"), person.rowErrors().getFirst().error().messageParams());
        assertEquals(List.of("periodsOfService[0] import.user_twice"), errorsOf(importPeriodsOfService(
                ImportRows.periodOfServiceRow().withExternalId("E1").withUsername("nurse").withUserId("user-doctor")
                        .withValidFrom(LocalDate.parse("2020-04-01")).toRow())));
        assertTrue(personStore.findByUser(userId("user-nurse")).isEmpty());
        assertTrue(personStore.findByUser(userId("user-doctor")).isEmpty());
    }

    private static ImportPeriodOfServiceRow byIds(String externalId, PersonId personId, OrgUnitId employerId,
            String grade, PeriodOfServiceId id) {
        return ImportRows.periodOfServiceRow().withExternalId(externalId).withGrade(grade)
                .withValidFrom(LocalDate.parse("2020-04-01")).withPersonId(personId).withEmployerId(employerId)
                .withId(id).toRow();
    }

    private ImportReport importPeriodsOfService(ImportPeriodOfServiceRow... rows) {
        return service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withPeriodsOfService(List.of(rows)).toDocument());
    }

    @Test
    void aRowNamesAStoredPeriodOfServiceItsPersonAndItsEmployerByTheirIds() {
        importTwoUnits();
        refItems.insertItem(RefItem
                .ofKind(itemId("g"), RefKind.GRADE, TestIds.anyRefItemCode("g2"), ItemNames.localizedEnglish("x")));
        OrgUnitId hospital = storedUnitId("import", "H");
        PersonService personService = new PersonService(personStore, externalIdStore, users, id -> false);
        PersonId taro = personService.createPerson(new PersonValues(null, TestIds.languageOf("ja"),
                japaneseNames("Taro"), null, null, null)).person().id();

        assertEquals(List.of(), errorsOf(importPeriodsOfService(byIds("E1", taro, hospital, null, null))));
        PeriodOfService stored = periodOfServiceStore
                .findById(storedPeriodOfServiceId("import", "E1")).orElseThrow();
        assertEquals(taro, stored.personId());
        assertEquals(Employer.legalEntity(hospital), stored.employer());

        ImportReport changed = importPeriodsOfService(byIds(null, taro, hospital, "g2", stored.id()));
        assertEquals(List.of(), errorsOf(changed));
        assertEquals(new Counts(0, 1, 0), changed.countsByList().get("periodsOfService"));
        assertEquals(new Counts(0, 0, 1),
                importPeriodsOfService(byIds("E1", null, null, "g2", stored.id())).countsByList()
                .get("periodsOfService"));

        PersonId hanako = personService.createPerson(new PersonValues(null, TestIds.languageOf("ja"),
                japaneseNames("Hanako"), null, null, null)).person().id();
        ImportPeriodOfServiceRow twice = ImportRows.periodOfServiceRow().withExternalId("E2")
                .withEmployerExternalId("H").withPersonExternalId("P1").withPersonId(taro).withEmployerId(hospital)
                .toRow();
        assertEquals(List.of("periodsOfService[0] import.user_mismatch"),
                errorsOf(importPeriodsOfService(byIds(null, hanako, null, null, stored.id()))));
        assertEquals(List.of("periodsOfService[0] import.id_unknown", "periodsOfService[1] import.id_mismatch",
                "periodsOfService[2] import.id_unknown", "periodsOfService[3] import.id_unknown",
                "periodsOfService[4] import.person_twice", "periodsOfService[5] import.duplicate_row"),
                errorsOf(importPeriodsOfService(byIds(null, null, null, null, periodOfServiceId("nope")),
                        byIds("OTHER", null, null, null, stored.id()),
                        byIds("E3", personId("nope"), hospital, null, null),
                        byIds("E4", taro, unitId("nope"), null, null),
                        twice,
                        byIds(null, null, null, null, periodOfServiceId("nope")))));
        ImportPeriodOfServiceRow employerTwice = ImportRows.periodOfServiceRow().withExternalId("E2")
                .withEmployerExternalId("H").withPersonId(taro).withEmployerId(hospital).toRow();
        assertEquals(List.of("periodsOfService[0] import.employer_twice"), errorsOf(importPeriodsOfService(
                employerTwice)));
    }

    private static ImportPeriodOfServiceRow atAgency(String externalId, PersonId personId, String agency,
            LocalDate validFrom, OrgUnitId employerId) {
        return ImportRows.periodOfServiceRow().withExternalId(externalId).withStaffNumber("1001")
                .withValidFrom(validFrom).withPersonId(personId).withEmployerId(employerId).withExternalEmployer(agency)
                .toRow();
    }

    @Test
    void aRowNamesAnExternalEmployerByItsCodeAndCannotChangeIt() {
        importTwoUnits();
        OrgUnitId hospital = storedUnitId("import", "H");
        refItems.insertItem(RefItem
                .ofKind(itemId("agency"), RefKind.EXTERNAL_EMPLOYER, TestIds.anyRefItemCode("staffing"),
                        ItemNames.localizedEnglish("Staffing")));
        refItems.insertItem(RefItem
                .ofKind(itemId("other"), RefKind.EXTERNAL_EMPLOYER, TestIds.anyRefItemCode("contracting"),
                        ItemNames.localizedEnglish("Contracting")));
        PersonId taro = new PersonService(personStore, externalIdStore, users, id -> false)
                .createPerson(new PersonValues(null, TestIds.languageOf("ja"), japaneseNames("Taro"), null, null,
                null)).person().id();

        assertEquals(List.of(), errorsOf(importPeriodsOfService(atAgency("E1", taro, "staffing",
                LocalDate.parse("2020-04-01"), null))));
        PeriodOfService stored = periodOfServiceStore
                .findById(storedPeriodOfServiceId("import", "E1")).orElseThrow();
        assertEquals(Employer.externalEmployer(itemId("agency")), stored.employer());
        assertEquals(TestIds.staffNumber("1001"), stored.staffNumber());

        // The same row changes nothing, also when the agency takes no new periods of service.
        refItems.updateExisting(RefItem
                .ofKind(itemId("agency"), RefKind.EXTERNAL_EMPLOYER, TestIds.anyRefItemCode("staffing"),
                        ItemNames.localizedEnglish("Staffing"))
                .withActive(false));
        assertEquals(new Counts(0, 0, 1),
                importPeriodsOfService(atAgency("E1", taro, "staffing", null, null)).countsByList()
                .get("periodsOfService"));
        assertEquals(List.of("periodsOfService[0] import.employer_mismatch",
                "periodsOfService[1] period_of_service.external_employer_inactive",
                "periodsOfService[2] period_of_service.employer_twice",
                "periodsOfService[3] period_of_service.external_employer_unknown"),
                errorsOf(importPeriodsOfService(atAgency("E1", taro, "contracting", null, null),
                        atAgency("E3", taro, "staffing", LocalDate.parse("2027-04-01"), null),
                        atAgency("E4", taro, "contracting", LocalDate.parse("2027-04-01"), hospital),
                        atAgency("E5", taro, "nope", LocalDate.parse("2027-04-01"), null))));
        assertEquals(List.of("periodsOfService[0] import.employer_mismatch"),
                errorsOf(importPeriodsOfService(byIds(null, null, hospital, null, stored.id()))));
        assertEquals(1, periodOfServiceStore.periodsOfService.size());
    }

    private static ImportAssignmentRowBuilder placementRow() {
        return ImportRows.assignmentRow().withValidFrom(LocalDate.parse("2026-04-01"));
    }

    private ImportReport importAssignments(ImportAssignmentRow... rows) {
        return service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01")).withAssignments(List.of(rows))
                .toDocument());
    }

    @Test
    void aRowNamesAStoredAssignmentItsPeriodOfServiceAndItsOrgUnitByTheirIds() {
        importTwoUnits();
        OrgUnitId hospital = storedUnitId("import", "H");
        OrgUnitId ward = storedUnitId("import", "W");
        PersonId taro = new PersonService(personStore, externalIdStore, users, id -> false)
                .createPerson(new PersonValues(null, TestIds.languageOf("ja"), japaneseNames("Taro"), null, null,
                null)).person().id();
        importPeriodsOfService(byIds("E1", taro, null, null, null));
        PeriodOfServiceId periodOfService = storedPeriodOfServiceId("import", "E1");

        assertEquals(List.of(), errorsOf(importAssignments(placementRow().withExternalId("A1")
                .withPeriodOfServiceId(periodOfService).withOrgUnitId(ward).toRow())));
        AssignmentId assignment = storedAssignmentId("import", "A1");
        assertEquals(ward, assignmentStore.rowsOf(assignment).getFirst().orgUnitId());

        // A row with the ID alone keeps the period of service and the org unit.
        ImportReport changed = importAssignments(placementRow().withDisplayOrder(3).withId(assignment).toRow());
        assertEquals(List.of(), errorsOf(changed));
        assertEquals(new Counts(0, 1, 0), changed.countsByList().get("assignments"));
        assertEquals(3, assignmentStore.rowsOf(assignment).getLast().displayOrder());
        assertEquals(new Counts(0, 0, 1), importAssignments(placementRow().withExternalId("A1")
                .withPeriodOfServiceExternalId("E1").withOrgUnitId(ward).withDisplayOrder(3).withId(assignment).toRow())
                .countsByList().get("assignments"));

        assertEquals(List.of("assignments[0] import.id_unknown", "assignments[1] import.id_mismatch",
                "assignments[2] import.period_of_service_twice", "assignments[3] import.org_unit_twice",
                "assignments[4] import.id_unknown", "assignments[5] import.id_unknown",
                "assignments[6] invalid.required"),
                errorsOf(importAssignments(placementRow().withId(assignmentId("nope")).toRow(),
                        placementRow().withExternalId("OTHER").withId(assignment).toRow(),
                        placementRow().withExternalId("A2").withPeriodOfServiceExternalId("E1")
                                .withPeriodOfServiceId(periodOfService).withOrgUnitId(ward).toRow(),
                        placementRow().withExternalId("A3").withPeriodOfServiceId(periodOfService)
                                .withOrgUnitExternalId("W").withOrgUnitId(ward).toRow(),
                        placementRow().withExternalId("A4").withPeriodOfServiceId(periodOfServiceId("nope"))
                                .withOrgUnitId(ward).toRow(),
                        placementRow().withExternalId("A5").withPeriodOfServiceId(periodOfService)
                                .withOrgUnitId(unitId("nope")).toRow(),
                        placementRow().withExternalId("A6").withOrgUnitId(ward).toRow())));
        assertEquals(List.of("assignments[0] import.assignment_mismatch"),
                errorsOf(importAssignments(placementRow().withOrgUnitId(hospital).withId(assignment).toRow())));
    }

    private static ImportReportingLineRow lineRow(ReportingLineId id, String externalId, String assignment,
            String managerExternalId, String managerUsername, LocalDate validTo) {
        return ImportRows.reportingLineRow().withId(id).withExternalId(externalId).withAssignmentExternalId(assignment)
                .withManagerPersonExternalId(managerExternalId).withManagerUsername(managerUsername)
                .withValidTo(validTo).toRow();
    }

    private ImportReport importLines(LocalDate effectiveDate, ImportReportingLineRow... rows) {
        return service.applyDocument(ImportDocument.ofList(effectiveDate, false, null, "reportingLines",
                List.of(rows)));
    }

    @Test
    void importsReportingLinesAndRejectsASecondSolidLine() {
        importTwoUnits();
        importPeople(LocalDate.parse("2026-04-01"), List.of(periodOfService("E1", "nurse", null, null, null)),
                List.of(assignmentRow("A1", "E1", "W", true, null)));
        service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withPeople(List.of(ImportRows.personRow().withExternalId("P3").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(japaneseNames("Chief"))).toRow()))
                .toDocument());

        ImportReport first = importLines(LocalDate.parse("2026-04-01"), lineRow(null, "L1", "A1", null, "doctor",
                null));
        ImportReport again = importLines(LocalDate.parse("2026-04-01"), lineRow(null, "L1", "A1", null, "doctor",
                null));
        ImportReport second = importLines(LocalDate.parse("2026-05-01"), lineRow(null, "L2", "A1", "P3", null, null));

        assertEquals(List.of(), errorsOf(first));
        assertEquals(Map.of("reportingLines", new Counts(1, 0, 0)), first.countsByList());
        assertEquals(Map.of("reportingLines", new Counts(0, 0, 1)), again.countsByList());
        ReportingLineId doctor = lineStore.lines.getFirst().id();
        assertEquals(List.of("reportingLines[0] reporting_line.solid_exists"), errorsOf(second));
        assertEquals(doctor.value(), second.rowErrors().getFirst().error().messageParams().get("lineId"));
        assertEquals(List.of(), second.allWrites());

        // The row that ends the stored line can come after the new line, and the same file loads again.
        ImportReportingLineRow[] change = {lineRow(null, "L2", "A1", "P3", null, null),
            lineRow(null, "L1", null, null, null, LocalDate.parse("2026-05-01"))};
        ImportReport next = importLines(LocalDate.parse("2026-05-01"), change);
        ImportReport nextAgain = importLines(LocalDate.parse("2026-05-01"), change);

        assertEquals(List.of(), errorsOf(next));
        assertEquals(Map.of("reportingLines", new Counts(1, 1, 0)), next.countsByList());
        assertEquals(Map.of("reportingLines", new Counts(0, 0, 2)), nextAgain.countsByList());
        List<ReportingLine> stored = lineStore.lines.stream()
                .sorted(java.util.Comparator.comparing(l -> l.period().from()))
                .toList();
        assertEquals("2026-05-01", stored.getFirst().period().to().toString());
        ReportingLineId chiefLine = stored.getLast().id();
        assertEquals(chiefLine.value(), storedId(ExternalIdRow.ResourceKind.REPORTING_LINE, "import", "L2"));
        assertEquals(storedPersonId("import", "P3"), stored.getLast().managerPersonId());
        assertEquals("fuhito/reporting-lines/" + doctor + "/end", next.allWrites().getFirst().resourcePath());

        ImportReport back = importLines(LocalDate.parse("2026-06-01"), lineRow(chiefLine, null, null, null, null,
                LocalDate.parse("2026-06-01")),
                lineRow(null, "L3", "A1", null, "doctor", null));
        assertEquals(List.of(), errorsOf(back));
        assertEquals(Map.of("reportingLines", new Counts(1, 1, 0)), back.countsByList());
        assertEquals(3, lineStore.lines.size());
        assertEquals(List.of("reportingLines[0] import.assignment_unknown", "reportingLines[1] import.manager_twice",
                "reportingLines[2] import.username_unknown", "reportingLines[3] import.id_unknown",
                "reportingLines[4] import.person_unknown", "reportingLines[5] invalid.required",
                "reportingLines[6] invalid.required"),
                errorsOf(importLines(LocalDate.parse("2026-05-01"), lineRow(null, "X0", "NOPE", "P3", null, null),
                        lineRow(null, "X1", "A1", "P3", "doctor", null),
                        lineRow(null, "X2", "A1", null, "nobody", null),
                        lineRow(lineId("nope"), null, null, null, null, null),
                                lineRow(null, "X4", "A1", "NOPE", null, null),
                        lineRow(null, "X5", "A1", null, null, null), lineRow(null, null, "A1", "P3", null, null))));
        AssignmentId a1 = storedAssignmentId("import", "A1");
        // The assignment, the manager, and the kind of a stored line do not change. A different line has a
        // different external ID.
        ImportReport fixed = importLines(LocalDate.parse("2026-05-01"),
                ImportRows.reportingLineRow().withExternalId("X7").withAssignmentExternalId("A1").withAssignmentId(a1)
                        .withManagerPersonExternalId("P3").toRow(),
                lineRow(chiefLine, "L1", null, null, null, null),
                lineRow(null, "L2", null, null, "doctor", null),
                lineRow(null, "L2", null, null, null, null),
                ImportRows.reportingLineRow().withId(doctor).withKind("DOTTED").toRow());
        assertEquals(List.of("reportingLines[0] import.assignment_twice", "reportingLines[1] import.id_mismatch",
                "reportingLines[2] import.value_fixed", "reportingLines[3] import.duplicate_row",
                "reportingLines[4] import.value_fixed"), errorsOf(fixed));
        assertEquals("managerPersonId", fixed.rowErrors().get(2).error().messageParams().get("field"));
        assertEquals("kind", fixed.rowErrors().get(4).error().messageParams().get("field"));
    }

    private ImportReport importRoles(LocalDate effectiveDate, ImportUnitRoleRow... rows) {
        return service.applyDocument(ImportDocument.ofList(effectiveDate, false, null, "unitRoles", List.of(rows)));
    }

    @Test
    void importsRolesAndKeepsWhetherARoleCoversTheUnitsBelow() {
        importTwoUnits();
        importPeople(LocalDate.parse("2026-04-01"), List.of(periodOfService("E1", "nurse", null, null, null)), null);
        refItems.insertItem(new RefItem(itemId("approver-id"), TestIds.refKindCode(RefKind.UNIT_ROLE.name()),
                TestIds.anyRefItemCode("approver"), ItemNames.localizedEnglish("承認者"), 0, Map.of(), true, false, null,
                1,
                null, null));

        ImportReport first = importRoles(LocalDate.parse("2026-04-01"), ImportRows.unitRoleRow().withExternalId("R1")
                .withPeriodOfServiceExternalId("E1").withOrgUnitExternalId("H").withRole("approver").toRow());
        ImportReport again = importRoles(LocalDate.parse("2026-04-01"), ImportRows.unitRoleRow().withExternalId("R1")
                .withPeriodOfServiceExternalId("E1").withOrgUnitExternalId("H").withRole("approver")
                .withIncludesDescendants(false).toRow());
        ImportReport wider = importRoles(LocalDate.parse("2026-05-01"), ImportRows.unitRoleRow().withExternalId("R2")
                .withPeriodOfServiceExternalId("E1").withOrgUnitExternalId("H").withRole("approver")
                .withIncludesDescendants(true).toRow());

        assertEquals(List.of(), errorsOf(first));
        assertEquals(Map.of("unitRoles", new Counts(1, 0, 0)), first.countsByList());
        assertEquals(Map.of("unitRoles", new Counts(0, 0, 1)), again.countsByList());
        UnitRoleId narrow = roleStore.roles.getFirst().id();
        assertEquals(List.of("unitRoles[0] unit_role.overlap"), errorsOf(wider));
        assertEquals(narrow.value(), wider.rowErrors().getFirst().error().messageParams().get("id"));
        assertEquals(List.of(), wider.allWrites());
        assertEquals(List.of("unitRoles[0] import.value_fixed", "unitRoles[1] import.value_fixed"),
                errorsOf(importRoles(LocalDate.parse("2026-05-01"), ImportRows.unitRoleRow().withId(narrow)
                        .withIncludesDescendants(true).toRow(),
                        ImportRows.unitRoleRow().withExternalId("R1").withPeriodOfServiceExternalId("E1")
                                .withOrgUnitExternalId("H").withRole("approver").withIncludesDescendants(true)
                                .toRow())));

        // The row that ends the stored role can come after the new role, and the same file loads again.
        ImportUnitRoleRow[] change = {ImportRows.unitRoleRow().withExternalId("R2").withPeriodOfServiceExternalId("E1")
                .withOrgUnitExternalId("H").withRole("approver").withIncludesDescendants(true).toRow(),
            ImportRows.unitRoleRow().withExternalId("R1").withValidTo(LocalDate.parse("2026-05-01")).toRow()};
        ImportReport changed = importRoles(LocalDate.parse("2026-05-01"), change);
        ImportReport changedAgain = importRoles(LocalDate.parse("2026-05-01"), change);

        assertEquals(List.of(), errorsOf(changed));
        assertEquals(Map.of("unitRoles", new Counts(1, 1, 0)), changed.countsByList());
        assertEquals(Map.of("unitRoles", new Counts(0, 0, 2)), changedAgain.countsByList());
        List<UnitRole> stored = roleStore.roles.stream()
                .sorted(java.util.Comparator.comparing(r -> r.period().from()))
                .toList();
        assertEquals("2026-05-01", stored.getFirst().period().to().toString());
        assertTrue(stored.getLast().includesDescendants());
        UnitRoleId wide = stored.getLast().id();
        assertEquals(wide.value(), storedId(ExternalIdRow.ResourceKind.UNIT_ROLE, "import", "R2"));
        assertEquals("fuhito/unit-roles/" + narrow + "/end", changed.allWrites().getFirst().resourcePath());

        ImportReport back = importRoles(LocalDate.parse("2026-06-01"), ImportRows.unitRoleRow().withId(wide)
                .withValidTo(LocalDate.parse("2026-06-01")).toRow(),
                ImportRows.unitRoleRow().withExternalId("R3").withPeriodOfServiceExternalId("E1")
                        .withOrgUnitExternalId("H").withRole("approver").withIncludesDescendants(false).toRow());
        assertEquals(List.of(), errorsOf(back));
        assertEquals(Map.of("unitRoles", new Counts(1, 1, 0)), back.countsByList());
        assertEquals(3, roleStore.roles.size());
        ImportReport bad = importRoles(LocalDate.parse("2026-05-01"), ImportRows.unitRoleRow().withExternalId("X0")
                .withPeriodOfServiceExternalId("NOPE").withOrgUnitExternalId("H").withRole("approver").toRow(),
                ImportRows.unitRoleRow().withExternalId("X1").withPeriodOfServiceExternalId("E1")
                        .withOrgUnitExternalId("NOPE").withRole("approver").toRow(),
                ImportRows.unitRoleRow().withId(unitRoleId("nope")).toRow(),
                ImportRows.unitRoleRow().withExternalId("X3").withPeriodOfServiceExternalId("E1")
                        .withOrgUnitExternalId("W").toRow(),
                ImportRows.unitRoleRow().withId(wide).withOrgUnitExternalId("W").withIncludesDescendants(true).toRow(),
                ImportRows.unitRoleRow().withExternalId("R2").withRole("other").toRow(),
                ImportRows.unitRoleRow().withExternalId("R2").toRow(),
                ImportRows.unitRoleRow().withPeriodOfServiceExternalId("E1").withOrgUnitExternalId("H")
                        .withRole("approver").withIncludesDescendants(true).toRow());
        assertEquals(List.of("unitRoles[0] import.period_of_service_unknown", "unitRoles[1] import.org_unit_unknown",
                "unitRoles[2] import.id_unknown", "unitRoles[3] invalid.required",
                "unitRoles[4] import.value_fixed", "unitRoles[5] import.value_fixed",
                "unitRoles[6] import.duplicate_row", "unitRoles[7] invalid.required"), errorsOf(bad));
        assertEquals("orgUnitId", bad.rowErrors().get(4).error().messageParams().get("field"));
        assertEquals("role", bad.rowErrors().get(5).error().messageParams().get("field"));
        PeriodOfServiceId e1 = storedPeriodOfServiceId("import", "E1");
        OrgUnitId h = storedUnitId("import", "H");
        assertEquals(List.of("unitRoles[0] import.period_of_service_twice", "unitRoles[1] import.org_unit_twice"),
                errorsOf(importRoles(LocalDate.parse("2026-05-01"),
                        ImportRows.unitRoleRow().withExternalId("X8").withPeriodOfServiceExternalId("E1")
                                .withPeriodOfServiceId(e1).withOrgUnitId(h).withRole("approver")
                                .withIncludesDescendants(true).toRow(),
                        ImportRows.unitRoleRow().withExternalId("X9").withPeriodOfServiceId(e1)
                                .withOrgUnitExternalId("H").withOrgUnitId(h).withRole("approver")
                                .withIncludesDescendants(true).toRow())));
    }

    private ImportReport unitAndStaff(LocalDate effectiveDate, String name, BigDecimal workPercent,
            Integer displayOrder, LocalDate validFrom) {
        return service.applyDocument(ImportRows.documentOn(effectiveDate)
                .withOrgUnits(List.of(ImportRows.orgUnitRow().withExternalId("H").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(jaNames(name))).withValidFrom(validFrom).toRow()))
                .withPeriodsOfService(List.of(ImportRows.periodOfServiceRow().withExternalId("E1").withUsername("nurse")
                        .withWorkPercent(workPercent).withValidFrom(validFrom).toRow()))
                .withAssignments(List.of(ImportRows.assignmentRow().withExternalId("A1")
                        .withPeriodOfServiceExternalId("E1").withOrgUnitExternalId("H").withPrimary(true)
                        .withDisplayOrder(displayOrder).withValidFrom(validFrom).toRow()))
                .toDocument());
    }

    private static ImportReportingLineRow lineFrom(LocalDate validFrom) {
        return ImportRows.reportingLineRow().withExternalId("L1").withAssignmentExternalId("A1")
                .withManagerUsername("doctor").withValidFrom(validFrom).toRow();
    }

    private static ImportUnitRoleRow roleFrom(LocalDate validFrom) {
        return ImportRows.unitRoleRow().withExternalId("R1").withPeriodOfServiceExternalId("E1")
                .withOrgUnitExternalId("H").withRole("approver").withValidFrom(validFrom).toRow();
    }

    @Test
    void aRowOfAStoredThingLeavesOutItsStartOrGivesTheStoredOne() {
        refItems.insertItem(new RefItem(itemId("approver-id"), TestIds.refKindCode(RefKind.UNIT_ROLE.name()),
                TestIds.anyRefItemCode("approver"), ItemNames.localizedEnglish("承認者"), 0, Map.of(), true, false, null,
                1,
                null, null));
        assertEquals(List.of(), errorsOf(unitAndStaff(LocalDate.parse("2026-04-01"), "Hospital", null, null,
                LocalDate.parse("2020-04-01"))));
        assertEquals(List.of(), errorsOf(importLines(LocalDate.parse("2026-04-01"),
                lineFrom(LocalDate.parse("2021-04-01")))));
        assertEquals(List.of(), errorsOf(importRoles(LocalDate.parse("2026-04-01"),
                roleFrom(LocalDate.parse("2021-04-01")))));
        // The details of the unit and of the assignment and the terms of the period of service of a later date start
        // later than the things themselves.
        ImportReport changed = unitAndStaff(LocalDate.parse("2026-05-01"), "General Hospital", BigDecimal.valueOf(80),
                2, null);
        assertEquals(List.of(), errorsOf(changed));
        assertEquals(Map.of("orgUnits", new Counts(0, 1, 0), "periodsOfService", new Counts(0, 1, 0),
                "assignments", new Counts(0, 1, 0)), changed.countsByList());

        ImportReport same = unitAndStaff(LocalDate.parse("2026-06-01"), "General Hospital", BigDecimal.valueOf(80), 2,
                LocalDate.parse("2020-04-01"));
        ImportReport other = unitAndStaff(LocalDate.parse("2026-06-01"), "General Hospital", BigDecimal.valueOf(80), 2,
                LocalDate.parse("2026-05-01"));

        assertEquals(List.of(), errorsOf(same));
        assertEquals(List.of(), same.allWrites());
        assertEquals(List.of("orgUnits[0] import.value_fixed", "periodsOfService[0] import.value_fixed",
                "assignments[0] import.value_fixed"), errorsOf(other));
        assertEquals(List.of(Map.of("id", storedUnitId("import", "H").value(), "field", "validFrom"),
                Map.of("id", storedPeriodOfServiceId("import", "E1").value(), "field", "validFrom"),
                Map.of("id", storedAssignmentId("import", "A1").value(), "field", "validFrom")),
                other.rowErrors().stream().map(e -> e.error().messageParams()).toList());
        assertEquals(new Counts(0, 0, 1), importLines(LocalDate.parse("2026-06-01"),
                lineFrom(LocalDate.parse("2021-04-01"))).countsByList()
                .get("reportingLines"));
        assertEquals(List.of("reportingLines[0] import.value_fixed"),
                errorsOf(importLines(LocalDate.parse("2026-06-01"), lineFrom(LocalDate.parse("2026-04-01")))));
        assertEquals(new Counts(0, 0, 1), importRoles(LocalDate.parse("2026-06-01"),
                roleFrom(LocalDate.parse("2021-04-01"))).countsByList()
                .get("unitRoles"));
        assertEquals(List.of("unitRoles[0] import.value_fixed"),
                errorsOf(importRoles(LocalDate.parse("2026-06-01"), roleFrom(LocalDate.parse("2026-04-01")))));
    }

    private static ImportQualificationRow qualificationRow(QualificationId id, String externalId, String person,
            String username, String number, LocalDate validTo) {
        return ImportRows.qualificationRow().withId(id).withExternalId(externalId).withPersonExternalId(person)
                .withUsername(username).withKind("license").withNumber(number)
                .withValidFrom(LocalDate.parse("2020-04-01")).withValidTo(validTo).toRow();
    }

    private ImportReport importQualifications(ImportQualificationRow... rows) {
        return service.applyDocument(ImportDocument.ofList(LocalDate.parse("2026-04-01"), false, null,
                "qualifications", List.of(rows)));
    }

    @Test
    void importsQualificationsAndReplacesAStoredOne() {
        refItems.insertItem(new RefItem(itemId("license-id"), TestIds.refKindCode(RefKind.QUALIFICATION.name()),
                TestIds.anyRefItemCode("license"), ItemNames.localizedEnglish("免許"), 0, Map.of(), true, false, null, 1,
                null, null));
        service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withPeople(List.of(
                        ImportRows.personRow().withExternalId("P1").withPrimaryLanguage("ja")
                                .withNames(LanguageTags.keysAsText(japaneseNames("Ann"))).toRow(),
                        ImportRows.personRow().withExternalId("P2").withPrimaryLanguage("ja")
                                .withNames(LanguageTags.keysAsText(japaneseNames("Ben"))).toRow()))
                .toDocument());

        ImportReport first = importQualifications(qualificationRow(null, "Q1", "P1", null, "123", null),
                qualificationRow(null, "Q2", null, "nurse", null, null));
        ImportReport again = importQualifications(qualificationRow(null, "Q1", "P1", null, "123", null));
        ImportReport changed = importQualifications(qualificationRow(null, "Q1", null, null, "456",
                LocalDate.parse("2030-04-01")));

        assertEquals(List.of(), errorsOf(first));
        assertEquals(Map.of("qualifications", new Counts(2, 0, 0)), first.countsByList());
        assertEquals(Map.of("qualifications", new Counts(0, 0, 1)), again.countsByList());
        assertEquals(Map.of("qualifications", new Counts(0, 1, 0)), changed.countsByList());
        Qualification q1 = qualificationStore.findById(storedQualificationId("import", "Q1"))
                .orElseThrow();
        assertEquals("456", q1.number());
        assertEquals("2030-04-01", q1.period().to().toString());
        assertEquals("fuhito/qualifications/" + q1.id(), changed.allWrites().getFirst().resourcePath());
        assertEquals(personStore.findByUser(userId("user-nurse")).orElseThrow().id(),
                qualificationStore.findById(storedQualificationId("import", "Q2"))
                        .orElseThrow()
                        .personId());

        assertEquals(List.of("qualifications[0] invalid.required", "qualifications[1] import.id_unknown",
                "qualifications[2] import.person_unknown", "qualifications[3] import.person_ways",
                "qualifications[4] import.id_mismatch", "qualifications[5] import.id_mismatch",
                "qualifications[6] import.duplicate_row", "qualifications[7] import.username_unknown",
                "qualifications[8] import.id_unknown"),
                errorsOf(importQualifications(qualificationRow(null, null, "P1", null, null, null),
                        qualificationRow(qualificationId("nope"), null, null, null, null, null),
                        qualificationRow(null, "Q3", "NOPE", null, null, null),
                        qualificationRow(null, "Q4", "P1", "nurse", null, null),
                        qualificationRow(null, "Q1", "P2", null, null, null),
                        qualificationRow(q1.id(), "Q2", null, null, null, null),
                        qualificationRow(null, "Q1", null, null, null, null),
                        qualificationRow(null, "Q5", null, "nobody", null, null),
                        ImportRows.qualificationRow().withExternalId("Q6").withPersonId(new PersonId(uuidOf("nope")))
                                .withKind("license").toRow())));
    }

    @Test
    void aQualificationRowWithNoStartKeepsTheStoredStart() {
        refItems.insertItem(new RefItem(itemId("license-id"), TestIds.refKindCode(RefKind.QUALIFICATION.name()),
                TestIds.anyRefItemCode("license"), ItemNames.localizedEnglish("免許"), 0, Map.of(), true, false, null, 1,
                null, null));
        service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withPeople(List.of(ImportRows.personRow().withExternalId("P1").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(japaneseNames("Ann"))).toRow()))
                .toDocument());
        importQualifications(qualificationRow(null, "Q1", "P1", null, "123", null));
        QualificationId q1 = storedQualificationId("import", "Q1");

        ImportQualificationRow same = ImportRows.qualificationRow().withExternalId("Q1").withKind("license")
                .withNumber("123").toRow();
        ImportQualificationRow renewed = ImportRows.qualificationRow().withId(q1).withKind("license").withNumber("456")
                .withValidTo(LocalDate.parse("2030-04-01")).toRow();
        ImportReport unchanged = importQualifications(same);
        ImportReport changed = importQualifications(renewed);
        ImportReport again = importQualifications(renewed);
        ImportReport added = importQualifications(ImportRows.qualificationRow().withExternalId("Q2")
                .withPersonExternalId("P1").withKind("license").toRow());

        assertEquals(Map.of("qualifications", new Counts(0, 0, 1)), unchanged.countsByList());
        assertEquals(List.of(), unchanged.allWrites());
        assertEquals(Map.of("qualifications", new Counts(0, 1, 0)), changed.countsByList());
        assertEquals(Map.of("qualifications", new Counts(0, 0, 1)), again.countsByList());
        assertEquals(List.of(), again.allWrites());
        Qualification renewal = qualificationStore.findById(q1).orElseThrow();
        assertEquals("2020-04-01", renewal.period().from().toString());
        assertEquals("456", renewal.number());
        assertEquals("2030-04-01", renewal.period().to().toString());
        assertEquals(Map.of("qualifications", new Counts(1, 0, 0)), added.countsByList());
        assertEquals("2026-04-01",
                qualificationStore.findById(storedQualificationId("import", "Q2"))
                .orElseThrow().period().from().toString());
    }

    private ImportReport importExternalIds(ImportExternalIdRow... rows) {
        return service.applyDocument(ImportDocument.ofList(LocalDate.parse("2026-04-01"), false, null, "externalIds",
                List.of(rows)));
    }

    // Each write of IDs with its resource, its path, and the IDs that the resource has after it.
    private static List<String> idWrites(ImportReport report) {
        return report.allWrites().stream()
                .map(write -> (write.isRemoval() ? "DELETE " : write.isCreation() ? "CREATE " : "UPDATE ")
                        + write.resourceType() + " " + write.resourceId() + " " + write.resourcePath() + " "
                        + ((ExternalIdsWrite) write).state().stream()
                                .map(id -> id.source() + "=" + id.externalId()).toList())
                .toList();
    }

    @Test
    void importsTheIdsOfOtherSystemsAndRemovesOneWithNull() {
        String unit = uuidOf("u-1");
        externalIdStore.addResource(ExternalIdRow.ResourceKind.ORG_UNIT, unit, "hr");
        externalIdStore.insertNew(new ExternalIdRow(externalIdRowId("row-h"),
                new OrgUnitId(unit), sourceSystem("hr"), externalId("H"), 1));

        ImportReport first = importExternalIds(ImportRows.externalIdRow().withResourceType("ORG_UNIT")
                .withResourceId(new AnyResourceId(unit)).withSource("payroll").withExternalId("P-1").toRow());
        ImportReport again = importExternalIds(ImportRows.externalIdRow().withResourceType("ORG_UNIT")
                .withResourceId(new AnyResourceId(unit)).withSource("payroll").withExternalId("P-1").toRow());
        ImportReport changed = importExternalIds(ImportRows.externalIdRow().withResourceType("ORG_UNIT")
                .withResourceId(new AnyResourceId(unit)).withSource("payroll").withExternalId("P-2").toRow());
        ImportReport removed = importExternalIds(
                ImportRows.clearingKeys(ImportRows.externalIdRow().withResourceType("ORG_UNIT")
                        .withResourceId(new AnyResourceId(unit)).withSource("payroll").toRow(),
                        "externalId"),
                ImportRows.clearingKeys(ImportRows.externalIdRow().withResourceType("ORG_UNIT")
                        .withResourceId(new AnyResourceId(unit)).withSource("ledger").toRow(),
                        "externalId"));

        assertEquals(Map.of("externalIds", new Counts(1, 0, 0)), first.countsByList());
        // A write of an ID is an update of its resource.
        assertEquals(List.of("UPDATE FUHITO_ORG_UNIT " + unit + " fuhito/org-units/" + unit + " [hr=H, payroll=P-1]"),
                idWrites(first));
        assertEquals(Map.of("externalIds", new Counts(0, 0, 1)), again.countsByList());
        assertEquals(List.of(), again.allWrites());
        assertEquals(Map.of("externalIds", new Counts(0, 1, 0)), changed.countsByList());
        assertEquals(List.of("UPDATE FUHITO_ORG_UNIT " + unit + " fuhito/org-units/" + unit + " [hr=H, payroll=P-2]"),
                idWrites(changed));
        assertEquals(Map.of("externalIds", new Counts(0, 1, 1)), removed.countsByList());
        assertEquals(List.of("UPDATE FUHITO_ORG_UNIT " + unit + " fuhito/org-units/" + unit + " [hr=H]"),
                idWrites(removed));
        assertEquals(List.of("H"), externalIdStore.rows.stream().map(row -> row.externalId().value()).toList());
        // A row of the system that made the resource replaces its ID too. A row that leaves out the ID keeps it.
        assertEquals(List.of("externalIds[1] import.duplicate_row", "externalIds[3] external_id.resource_unknown",
                "externalIds[5] invalid.blank"),
                errorsOf(importExternalIds(
                        ImportRows.externalIdRow().withResourceType("ORG_UNIT").withResourceId(new AnyResourceId(unit))
                                .withSource("payroll").withExternalId("P-3").toRow(),
                        ImportRows.externalIdRow().withResourceType("ORG_UNIT").withResourceId(new AnyResourceId(unit))
                                .withSource("payroll").withExternalId("P-4").toRow(),
                        ImportRows.externalIdRow().withResourceType("ORG_UNIT").withResourceId(new AnyResourceId(unit))
                                .withSource("hr").withExternalId("X").toRow(),
                        ImportRows.externalIdRow().withResourceType("ORG_UNIT")
                                .withResourceId(new AnyResourceId(uuidOf("nope"))).withSource("payroll")
                                .withExternalId("P-5").toRow(),
                        ImportRows.externalIdRow().withResourceType("ORG_UNIT").withResourceId(new AnyResourceId(unit))
                                .withSource("ledger").toRow(),
                        ImportRows.externalIdRow().withResourceType("ORG_UNIT").withResourceId(new AnyResourceId(unit))
                                .withSource("audit").withExternalId(" ").toRow())));
    }

    @Test
    void aTextWithSpacesAroundItFailsItsRow() {
        externalIdStore.addResource(ExternalIdRow.ResourceKind.ORG_UNIT, "u-1", "hr");

        ImportReport units = importUnits(LocalDate.parse("2026-04-01"), unitRow("A", "内科 ", null), unitRow("B\n", "外科",
                null),
                timedUnit("C", "　Asia/Tokyo", null), timedUnit("D", null, "05:00\t"));
        ImportReport orders = importOrders(orderRow(null, "O-1", null, " April", null, null),
                ImportRows.changeOrderRow().withExternalId("O-2").withTitle("April").withExternalReference("DOC-9 ")
                        .toRow());
        ImportReport ids = importExternalIds(ImportRows.externalIdRow().withResourceType("ORG_UNIT")
                .withResourceId(new AnyResourceId(uuidOf("u-1"))).withSource("payroll").withExternalId("P-1 ").toRow());

        // A bad key fails before the import reads stored data, so its row comes first.
        assertEquals(List.of("orgUnits[1] invalid.surrounding_space", "orgUnits[0] invalid.surrounding_space",
                "orgUnits[2] invalid.surrounding_space", "orgUnits[3] invalid.surrounding_space"), errorsOf(units));
        assertEquals(List.of("invalid.surrounding_space externalId", "invalid.surrounding_space names.ja.name",
                "invalid.surrounding_space timeZone", "invalid.surrounding_space dayStart"), errorFields(units));
        assertEquals(List.of("invalid.surrounding_space title", "invalid.surrounding_space externalReference"),
                errorFields(orders));
        assertEquals(List.of("invalid.surrounding_space externalId"), errorFields(ids));
    }

    // A row names stored things by these keys. A key in a form that a write never stores would find nothing.
    @Test
    void aKeyWithSpacesAroundItFailsBeforeTheImportLooksItUp() {
        importUnits(LocalDate.parse("2026-04-01"), unitRow("H", "Hospital", null));
        OrgUnitId h = storedUnitId("import", "H");
        importOrders(orderRow(null, "O-1", null, "April", null, null));
        String o = storedId(ExternalIdRow.ResourceKind.CHANGE_ORDER, "import", "O-1");
        service.applyDocument(ImportDocument.ofList(LocalDate.parse("2026-04-01"), false, null, "people",
                List.of(ImportRows.personRow().withExternalId("P1").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(japaneseNames("山田"))).toRow())));
        PersonId p = storedPersonId("import", "P1");

        ImportReport units = importUnits(LocalDate.parse("2026-05-01"),
                ImportRows.orgUnitRow().withExternalId("H ").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(jaNames("Hospital"))).withId(h).toRow(),
                unitRow("W", "Ward", "\tH"),
                ImportRows.orgUnitRow().withExternalId("K").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(jaNames("Clinic"))).withSuccessorExternalIds(List.of("H\n"))
                        .toRow(),
                ImportRows.orgUnitRow().withSource("h r").withExternalId("H").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(jaNames("Hospital"))).withId(h).toRow());
        ImportReport orders = importOrders(orderRow(new ChangeOrderId(o), "O-1　", null, "April", null, null));
        ImportReport people = service.applyDocument(ImportDocument.ofList(LocalDate.parse("2026-05-01"), false, null,
                "people",
                List.of(ImportRows.personRow().withExternalId(" P1").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(japaneseNames("山田"))).withId(p).toRow())));

        assertEquals(List.of("invalid.surrounding_space externalId", "invalid.surrounding_space parentExternalId",
                "invalid.surrounding_space successorExternalIds", "invalid.code source"), errorFields(units));
        assertEquals(List.of("invalid.surrounding_space externalId"), errorFields(orders));
        assertEquals(List.of("invalid.surrounding_space externalId"), errorFields(people));
        assertEquals("Hospital", orgUnitReads.getOrgUnit(h,
                LocalDate.parse("2026-05-01")).version().names().primaryValue().name());
    }

    @Test
    void aKeyInAnotherFormFailsBeforeTheImportLooksItUp() {
        importUnits(LocalDate.parse("2026-04-01"), unitRow("\u30D6", "Club", null));

        ImportReport units = importUnits(LocalDate.parse("2026-05-01"), unitRow("\u30D5\u3099", "Club", null),
                unitRow("W", "Ward", "\u30D5\u3099"),
                ImportRows.orgUnitRow().withExternalId("K").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(jaNames("Clinic")))
                        .withSuccessorExternalIds(List.of("H\u200B")).toRow());

        assertEquals(List.of("invalid.not_nfc externalId", "invalid.not_nfc parentExternalId",
                "invalid.hidden_character successorExternalIds"), errorFields(units));
    }

    @Test
    void aRowOfAnIdWritesAKindOfReferenceDataByItsCodeAndTheLastRemovalLeavesNoIds() {
        service.applyDocument(kindsDocument(List.of(ImportRows.refKindRow().withExternalId("SITE").withCode("site")
                .withPrimaryLanguage("ja").withNames(Map.of("ja", new RefKindName("拠点"))).toRow())));
        String site = kinds.getKind(TestIds.refKindCode("site")).id().value();
        externalIdStore.addResource(ExternalIdRow.ResourceKind.REF_KIND, site, null);

        ImportReport added =
                importExternalIds(ImportRows.externalIdRow().withResourceType("REF_KIND")
                        .withResourceId(new AnyResourceId(site)).withSource("hr").withExternalId("S-1").toRow());
        ImportReport removed = importExternalIds(
                ImportRows.clearingKeys(ImportRows.externalIdRow().withResourceType("REF_KIND")
                        .withResourceId(new AnyResourceId(site)).withSource("hr").toRow(),
                        "externalId"),
                ImportRows.clearingKeys(ImportRows.externalIdRow().withResourceType("REF_KIND")
                        .withResourceId(new AnyResourceId(site)).withSource("import").toRow(),
                        "externalId"));

        assertEquals(List.of("UPDATE FUHITO_REF_KIND site fuhito/ref-kinds/site [hr=S-1, import=SITE]"),
                idWrites(added));
        assertEquals(List.of("UPDATE FUHITO_REF_KIND site fuhito/ref-kinds/site [import=SITE]",
                "UPDATE FUHITO_REF_KIND site fuhito/ref-kinds/site []"), idWrites(removed));
    }

    private static ImportChangeOrderRow orderRow(ChangeOrderId id, String externalId, String number, String title,
            String approverUserId, String approverUsername) {
        return ImportRows.changeOrderRow().withId(id).withExternalId(externalId).withNumber(number).withTitle(title)
                .withApproverUserId(approverUserId).withApproverUsername(approverUsername).toRow();
    }

    private ImportReport importOrders(ImportChangeOrderRow... rows) {
        return importOrders(LocalDate.parse("2026-04-01"), rows);
    }

    private ImportReport importOrders(LocalDate effectiveDate, ImportChangeOrderRow... rows) {
        return service.applyDocument(ImportDocument.ofList(effectiveDate, false, null, "changeOrders", List.of(rows)));
    }

    @Test
    void keepsTheEffectiveDateOfAStoredChangeOrderWhenARowHasNone() {
        importOrders(orderRow(null, "O1", "2026-01", "異動", null, null));
        ChangeOrderId id = orderStore.findByNumber("2026-01").orElseThrow().id();

        ImportReport changed = importOrders(LocalDate.parse("2026-05-01"), orderRow(null, "O1", "2026-01", "人事異動",
                null, null));
        ImportReport again = importOrders(LocalDate.parse("2026-05-01"), orderRow(null, "O1", "2026-01", "人事異動", null,
                null));
        ImportReport byId = importOrders(LocalDate.parse("2026-06-01"), orderRow(id, null, "2026-01", "人事異動", null,
                null));
        ImportReport created = importOrders(LocalDate.parse("2026-05-01"), orderRow(null, "O2", "2026-02", "異動", null,
                null));

        assertEquals(List.of(), errorsOf(changed));
        assertEquals(Map.of("changeOrders", new Counts(0, 1, 0)), changed.countsByList());
        assertEquals(Map.of("changeOrders", new Counts(0, 0, 1)), again.countsByList());
        assertEquals(List.of(), again.allWrites());
        assertEquals(Map.of("changeOrders", new Counts(0, 0, 1)), byId.countsByList());
        ChangeOrder stored = orderStore.findByNumber("2026-01").orElseThrow();
        assertEquals("人事異動", stored.title());
        assertEquals("2026-04-01", stored.effectiveDate().toString());
        assertEquals(Map.of("changeOrders", new Counts(1, 0, 0)), created.countsByList());
        assertEquals("2026-05-01", orderStore.findByNumber("2026-02").orElseThrow().effectiveDate().toString());
    }

    @Test
    void aStoredChangeOrderWhoseRowClearsItsEffectiveDateTakesTheOneOfTheImport() {
        importOrders(orderRow(null, "O1", "2026-01", "異動", null, null));

        ImportReport cleared = importOrders(LocalDate.parse("2026-05-01"),
                ImportRows.clearingKeys(orderRow(null, "O1", "2026-01", "異動", null, null), "effectiveDate"));

        assertEquals(List.of(), errorsOf(cleared));
        assertEquals(Map.of("changeOrders", new Counts(0, 1, 0)), cleared.countsByList());
        assertEquals(LocalDate.parse("2026-05-01"), orderStore.findByNumber("2026-01").orElseThrow().effectiveDate());
    }

    @Test
    void importsChangeOrdersByExternalIdAndReplacesAStoredOne() {
        ImportReport first = importOrders(orderRow(null, "O1", "2026-01", "異動", null, "doctor"));
        ImportReport again = importOrders(orderRow(null, "O1", "2026-01", "異動", null, "doctor"));
        ImportReport changed = importOrders(orderRow(null, "O1", "2026-01", "人事異動", "user-doctor", null));

        assertEquals(List.of(), errorsOf(first));
        assertEquals(Map.of("changeOrders", new Counts(1, 0, 0)), first.countsByList());
        assertEquals(Map.of("changeOrders", new Counts(0, 0, 1)), again.countsByList());
        assertEquals(Map.of("changeOrders", new Counts(0, 1, 0)), changed.countsByList());
        ChangeOrder stored = orderStore.findByNumber("2026-01").orElseThrow();
        assertEquals("人事異動", stored.title());
        assertEquals(userId("user-doctor"), stored.approverUserId());
        assertEquals("2026-04-01", stored.effectiveDate().toString());
        assertEquals("fuhito/change-orders/" + stored.id(), changed.allWrites().getFirst().resourcePath());
        assertEquals(stored.id().value(), storedId(ExternalIdRow.ResourceKind.CHANGE_ORDER, "import", "O1"));
        // The number is a value. A new order with a taken number fails, and a stored order can take another one.
        assertEquals(List.of("changeOrders[0] invalid.required", "changeOrders[1] import.id_unknown",
                "changeOrders[2] import.user_twice", "changeOrders[3] import.username_unknown",
                "changeOrders[5] import.duplicate_row", "changeOrders[6] change_order.number_taken"),
                errorsOf(importOrders(orderRow(null, null, "2026-09", "X", null, null),
                        orderRow(idNamed("nope", ChangeOrderId::new), null, null, "X", null, null),
                        orderRow(null, "O2", "2026-02", "X", "user-doctor", "doctor"),
                        orderRow(null, "O3", "2026-03", "X", null, "nobody"),
                        orderRow(stored.id(), null, "2026-01", "人事異動", "user-doctor", null),
                        orderRow(stored.id(), "O1", "2026-01", "人事異動", "user-doctor", null),
                        orderRow(null, "O4", "2026-01", "X", null, null))));
        assertEquals(Map.of("changeOrders", new Counts(0, 1, 0)),
                importOrders(orderRow(null, "O1", "2026-11", "人事異動", "user-doctor", null)).countsByList());
        assertEquals("2026-11", orderStore.findById(stored.id()).orElseThrow().number());
    }

    private static ImportPeriodOfServiceRow continuingRow(String externalId, String continuesExternalId,
            PeriodOfServiceId continuesId) {
        return ImportRows.periodOfServiceRow().withExternalId(externalId).withUsername("nurse")
                .withValidFrom(LocalDate.parse("2026-04-01"))
                .withContinuesPeriodOfServiceExternalId(continuesExternalId).withContinuesPeriodOfServiceId(continuesId)
                .toRow();
    }

    @Test
    void linksANewPeriodOfServiceToTheOneItContinues() {
        importUnits(LocalDate.parse("2020-04-01"), unitRow("H", "Hospital", null), unitRow("W", "Ward", "H"));
        assertEquals(List.of(), errorsOf(importPeople(LocalDate.parse("2020-04-01"),
                List.of(periodOfService("E1", "nurse", null, LocalDate.parse("2026-04-01"), null)),
                List.of(assignmentRow("A1", "E1", "W", true, null)))));

        ImportReport first = importPeople(LocalDate.parse("2026-04-01"), List.of(continuingRow("E2", "E1", null)),
                List.of(assignmentRow("A2", "E2", "W", true, null)));
        ImportReport again = importPeople(LocalDate.parse("2026-04-01"), List.of(continuingRow("E2", "E1", null)),
                List.of(assignmentRow("A2", "E2", "W", true, null)));

        assertEquals(List.of(), errorsOf(first));
        PeriodOfService e1 = periodOfServiceStore.findById(storedPeriodOfServiceId("import",
                "E1"))
                .orElseThrow();
        assertEquals(e1.id(),
                periodOfServiceStore.findById(storedPeriodOfServiceId("import", "E2"))
                .orElseThrow()
                .continuesPeriodOfServiceId());
        assertEquals(new Counts(0, 0, 1), again.countsByList().get("periodsOfService"));
        assertEquals(new Counts(0, 0, 1), again.countsByList().get("assignments"));
        assertEquals(List.of("periodsOfService[0] import.continues_twice",
                "periodsOfService[1] import.continues_mismatch", "periodsOfService[2] import.period_of_service_unknown",
                "periodsOfService[3] period_of_service.continues_unknown"),
                errorsOf(importPeople(LocalDate.parse("2026-04-01"), List.of(continuingRow("E3", "E1", e1.id()),
                        continuingRow("E2", null, periodOfServiceId("other")), continuingRow("E4", "NOPE", null),
                        continuingRow("E5", null, periodOfServiceId("nope"))), null)));

        // Another person cannot be continued.
        importPeople(LocalDate.parse("2020-04-01"), List.of(periodOfService("D1", "doctor", null, null, null)),
                List.of(assignmentRow("DA", "D1", "W", true, null)));
        PeriodOfServiceId doctor = storedPeriodOfServiceId("import", "D1");
        assertEquals(List.of("periodsOfService[0] period_of_service.continues_other"),
                errorsOf(importPeople(LocalDate.parse("2026-04-01"), List.of(continuingRow("E6", null, doctor)),
                null)));
    }

    private static ImportPeriodOfServiceRow periodOfServiceAfter(String externalId, String username,
            LocalDate validFrom, String continuesExternalId) {
        return ImportRows.periodOfServiceRow().withExternalId(externalId).withUsername(username)
                .withValidFrom(validFrom).withContinuesPeriodOfServiceExternalId(continuesExternalId).toRow();
    }

    private static ImportAssignmentRow assignmentAfter(String externalId, String periodOfService, String orgUnit,
            LocalDate validFrom) {
        return ImportRows.assignmentRow().withExternalId(externalId).withPeriodOfServiceExternalId(periodOfService)
                .withOrgUnitExternalId(orgUnit).withPrimary(false).withValidFrom(validFrom).toRow();
    }

    // The nurse and the doctor work from 2020. The nurse has assignments to the ward and to the hospital.
    private void staffOf2020() {
        importUnits(LocalDate.parse("2020-04-01"), unitRow("H", "Hospital", null), unitRow("W", "Ward", "H"));
        assertEquals(List.of(), errorsOf(importPeople(LocalDate.parse("2020-04-01"),
                List.of(periodOfService("E1", "nurse", null, null, null), periodOfService("D1", "doctor", null, null,
                null)), List.of(assignmentRow("A1", "E1", "W", false, null),
                assignmentRow("C1", "E1", "H", false, null),
                        assignmentRow("B1", "D1", "W", false, null)))));
    }

    @Test
    void aFileEndsThePeriodOfServiceThatANewOneContinuesInAnyOrder() {
        staffOf2020();

        // The doctor starts at the new employer a month after the old period of service ends. The assignments of the
        // old periods of service end with them.
        ImportReport report = importPeople(LocalDate.parse("2026-04-01"),
                List.of(periodOfService("E1", "nurse", null, LocalDate.parse("2026-04-01"), null),
                        periodOfServiceAfter("E2", "nurse", LocalDate.parse("2026-04-01"), "E1"),
                        periodOfServiceAfter("D2", "doctor", LocalDate.parse("2026-05-01"), "D1"),
                        periodOfService("D1", "doctor", null, LocalDate.parse("2026-04-01"), null)),
                List.of(assignmentAfter("A2", "E2", "W", LocalDate.parse("2026-04-01")),
                        assignmentAfter("B2", "D2", "W", LocalDate.parse("2026-05-01"))));

        assertEquals(List.of(), errorsOf(report));
        assertEquals(new Counts(2, 2, 0), report.countsByList().get("periodsOfService"));
        assertEquals(new Counts(2, 0, 0), report.countsByList().get("assignments"));
        assertEquals(storedPeriodOfServiceId("import", "D1"), periodOfServiceStore
                .findById(storedPeriodOfServiceId("import", "D2")).orElseThrow()
                .continuesPeriodOfServiceId());
    }

    @Test
    void aNewRowFailsWhileTheOneItContinuesHasNotEnded() {
        staffOf2020();
        PeriodOfServiceId e1 = storedPeriodOfServiceId("import", "E1");
        PeriodOfServiceId d1 = storedPeriodOfServiceId("import", "D1");

        // The file does not end the period of service of the nurse, and ends the one of the doctor after the new one
        // starts.
        ImportReport report = importPeople(LocalDate.parse("2026-04-01"),
                List.of(periodOfServiceAfter("E2", "nurse", LocalDate.parse("2026-04-01"), "E1"),
                        periodOfService("D1", "doctor", null, LocalDate.parse("2026-05-01"), null),
                        periodOfServiceAfter("D2", "doctor", LocalDate.parse("2026-04-01"), "D1")), null);

        assertEquals(List.of("periodsOfService[0] period_of_service.continues_holds",
                "periodsOfService[2] period_of_service.continues_holds"), errorsOf(report));
        assertEquals(List.of(Map.of("id", e1.value(), "date", "2026-04-01"),
                Map.of("id", d1.value(), "date", "2026-04-01")),
                report.rowErrors().stream().map(e -> e.error().messageParams()).toList());
        assertEquals(new Counts(0, 1, 0), report.countsByList().get("periodsOfService"));
    }

    @Test
    void aLaterFileCannotOpenAgainWhatAnotherOneContinues() {
        staffOf2020();
        assertEquals(List.of(), errorsOf(importPeople(LocalDate.parse("2026-04-01"),
                List.of(periodOfService("E1", "nurse", null, LocalDate.parse("2026-04-01"), null),
                        periodOfServiceAfter("E2", "nurse", LocalDate.parse("2026-04-01"), "E1")), null)));

        // An earlier end leaves a gap, which is fine.
        assertEquals(List.of(), errorsOf(importPeople(LocalDate.parse("2026-04-01"),
                List.of(periodOfService("E1", "nurse", null, LocalDate.parse("2026-03-01"), null)), null)));
        ImportReport reopened = importPeople(LocalDate.parse("2026-04-01"),
                List.of(periodOfService("E1", "nurse", null, LocalDate.parse("2026-10-01"), null)), null);

        assertEquals(List.of("periodsOfService[0] period_of_service.continues_holds"), errorsOf(reopened));
        assertEquals(List.of(storedPeriodOfServiceId("import", "E1").value()),
                reopened.rowErrors().stream().map(e -> e.error().messageParams().get("id")).toList());
    }

    private void importTwoUnits() {
        importUnits(LocalDate.parse("2026-04-01"), unitRow("H", "Hospital", null), unitRow("W", "Ward", "H"));
    }

    @Test
    void aRowThatGivesAStoredUnitAnotherWorkLocationOrParentGivesTheReadsBelowItThatChanged() {
        refItems.insertItem(RefItem
                .ofKind(itemId("l"), RefKind.WORK_LOCATION, TestIds.anyRefItemCode("tokyo"),
                        ItemNames.localizedEnglish("x")));
        importUnits(LocalDate.parse("2026-04-01"), unitRow("H", "Hospital", null), unitRow("W", "Ward", "H"),
                unitRow("T", "Team", "W"),
                unitRow("C", "Clinic", null));
        OrgUnitId team = storedUnitId("import", "T");

        ImportReport placed = applyRows("2026-05-01", "orgUnits", """
                {"externalId": "H", "workLocation": "tokyo"}
                """);
        ImportReport moved = applyRows("2026-06-01", "orgUnitParents", """
                {"hierarchy": "default", "orgUnitExternalId": "W", "parentExternalId": "C"}
                """);

        assertEquals(1, placed.allWrites().size());
        assertEquals(Set.of(new PropagatedChange(DerivedValue.ORG_UNIT_EFFECTIVE_WORK_LOCATION,
                storedUnitId("import", "W").value()),
                new PropagatedChange(DerivedValue.ORG_UNIT_EFFECTIVE_WORK_LOCATION, team.value())),
                Set.copyOf(placed.allWrites().getFirst().propagatedChanges()));
        assertEquals(List.of(List.of(new PropagatedChange(DerivedValue.ORG_UNIT_EFFECTIVE_WORK_LOCATION,
                team.value()))), moved.allWrites().stream().map(ImportReport.Write::propagatedChanges).toList());
    }

    private List<String> assignmentsOf(String periodOfServiceExternalId) {
        PeriodOfServiceId id = storedPeriodOfServiceId("import", periodOfServiceExternalId);
        return assignmentStore.rowsOfPeriodOfService(id).stream()
                .map(r -> externalIdStore.ofResource(r.assignmentId())
                        .getFirst().externalId() + " " + r.period().from() + " " + r.period().to() + " " + r.primary())
                .sorted()
                .toList();
    }

    @Test
    void importsStaffInOneDocumentAndIsIdempotent() {
        refItems.insertItem(RefItem
                .ofKind(itemId("t"), RefKind.EMPLOYMENT_TYPE, TestIds.anyRefItemCode("part-time"),
                        ItemNames.localizedEnglish("x")));
        refItems.insertItem(RefItem
                .ofKind(itemId("o"), RefKind.OCCUPATION, TestIds.anyRefItemCode("nurse"),
                        ItemNames.localizedEnglish("x")));
        ImportDocument document = ImportRows.documentOn(LocalDate.parse("2026-04-01")).withSource("hr")
                .withOrgUnits(List.of(unitRow("H", "Hospital", null), unitRow("W", "Ward", "H")))
                .withPeriodsOfService(List.of(
                        ImportRows.periodOfServiceRow().withExternalId("E1").withUsername("nurse")
                                .withStaffNumber("N-1").withEmploymentType("part-time")
                                .withWorkPercent(new BigDecimal("50")).withAttributes(Map.of("k", "v"))
                                .withValidFrom(LocalDate.parse("2020-04-01")).toRow(),
                        ImportRows.periodOfServiceRow().withExternalId("E2").withUserId("user-doctor").toRow()))
                .withAssignments(List.of(ImportRows.assignmentRow().withExternalId("A1")
                        .withPeriodOfServiceExternalId("E1").withOrgUnitExternalId("W").withOccupation("nurse")
                        .withHead(true).withPrimary(true).withAllocationPercent(new BigDecimal("100"))
                        .withDisplayOrder(2).withAttributes(Map.of("a", 1)).withValidFrom(LocalDate.parse("2026-04-01"))
                        .toRow(), ImportRows.assignmentRow().withExternalId("A2").withPeriodOfServiceExternalId("E2")
                                .withOrgUnitExternalId("H").toRow()))
                .toDocument();

        ImportReport first = service.applyDocument(document);
        ImportReport second = service.applyDocument(document);

        assertEquals(List.of(), errorsOf(first));
        assertEquals(new Counts(2, 0, 0), first.countsByList().get("periodsOfService"));
        assertEquals(new Counts(2, 0, 0), first.countsByList().get("assignments"));
        assertEquals(List.of(), errorsOf(second));
        assertEquals(new Counts(0, 0, 2), second.countsByList().get("periodsOfService"));
        assertEquals(new Counts(0, 0, 2), second.countsByList().get("assignments"));
        assertEquals(List.of(), second.allWrites());
        var nurse = periodOfServiceStore.findById(storedPeriodOfServiceId("hr", "E1"))
                .orElseThrow();
        assertEquals(userId("user-nurse"), nurse.userId());
        assertEquals(TestIds.staffNumber("N-1"), nurse.staffNumber());
        assertEquals(LocalDate.of(2020, 4, 1), nurse.period().from());
        assertEquals(List.of("FUHITO_ORG_UNIT", "FUHITO_ORG_UNIT", "FUHITO_PERSON", "FUHITO_PERIOD_OF_SERVICE",
                "FUHITO_PERSON", "FUHITO_PERIOD_OF_SERVICE", "FUHITO_ASSIGNMENT", "FUHITO_ASSIGNMENT"),
                first.allWrites().stream().map(write -> write.resourceType().name()).toList());
        assertTrue(first.allWrites().get(2) instanceof PersonWrite);
        assertEquals("fuhito/people/" + nurse.personId(), first.allWrites().get(2).resourcePath());
        assertTrue(first.allWrites().get(2).isCreation());
        assertTrue(first.allWrites().get(3) instanceof PeriodOfServiceWrite);
        assertTrue(first.allWrites().get(6) instanceof AssignmentWrite);
    }

    @Test
    void readsWhatTheRowsOfAListNameWithOneReadForEachKind() {
        importTwoUnits();
        List<ImportPersonRow> people = new ArrayList<>();
        List<ImportPeriodOfServiceRow> periodsOfService = new ArrayList<>();
        List<ImportAssignmentRow> assignments = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            people.add(ImportRows.personRow().withExternalId("P" + i).withPrimaryLanguage("ja")
                    .withNames(LanguageTags.keysAsText(japaneseNames("人 " + i))).toRow());
            periodsOfService.add(ImportRows.periodOfServiceRow().withExternalId("E" + i).withPersonExternalId("P" + i)
                    .toRow());
            assignments.add(assignmentRow("A" + i, "E" + i, "W", true, null));
        }
        int single = externalIdStore.singleFinds;
        int many = externalIdStore.manyFinds;

        ImportReport report = service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withPeriodsOfService(periodsOfService).withAssignments(assignments).withPeople(people).toDocument());

        assertEquals(List.of(), errorsOf(report));
        // A new resource finds its own ID free among the IDs that its list read. The lists read the people, then the
        // periods of service and the people, then the assignments, the periods of service, and the org units.
        assertEquals(0, externalIdStore.singleFinds - single);
        assertEquals(6, externalIdStore.manyFinds - many);
        // A period of service that continues one of an earlier row of its list finds it.
        assertEquals(List.of(), errorsOf(importPeople(LocalDate.parse("2027-04-01"), List.of(
                ImportRows.periodOfServiceRow().withExternalId("E4").withUsername("nurse")
                        .withValidFrom(LocalDate.parse("2025-04-01")).withValidTo(LocalDate.parse("2026-04-01"))
                        .toRow(),
                continuingRow("E5", "E4", null)), null)));
    }

    @Test
    void aSecondDocumentTransfersOnePersonAndEndsAnother() {
        importTwoUnits();
        refItems.insertItem(RefItem
                .ofKind(itemId("r"), RefKind.END_REASON, TestIds.anyRefItemCode("resignation"),
                        ItemNames.localizedEnglish("x")));
        importPeople(LocalDate.parse("2026-04-01"),
                List.of(periodOfService("E1", "nurse", null, null, null), periodOfService("E2", "doctor", null, null,
                null)), List.of(assignmentRow("A1", "E1", "W", true, null),
                assignmentRow("A2", "E2", "H", true, null)));

        // The new primary assignment comes first in the list. The ending one is still applied before it.
        ImportReport report = importPeople(LocalDate.parse("2027-04-01"),
                List.of(periodOfService("E1", "nurse", "ON_LEAVE", null, null),
                        periodOfService("E2", "doctor", null, LocalDate.parse("2027-04-01"), "resignation")),
                List.of(assignmentRow("A3", "E1", "H", true, null),
                        assignmentRow("A1", "E1", "W", true, LocalDate.parse("2027-04-01"))));

        assertEquals(List.of(), errorsOf(report));
        assertEquals(new Counts(0, 2, 0), report.countsByList().get("periodsOfService"));
        assertEquals(new Counts(1, 1, 0), report.countsByList().get("assignments"));
        assertEquals(List.of("A1 2026-04-01 2027-04-01 true", "A3 2027-04-01 null true"), assignmentsOf("E1"));
        assertEquals(List.of("A2 2026-04-01 2027-04-01 true"), assignmentsOf("E2"));
        var doctor = periodsOfService.getPeriodOfService(storedPeriodOfServiceId("import",
                "E2"));
        assertEquals(TestCodes.endReasonCode("resignation"), doctor.endReason());
        var nurse = periodsOfService.getPeriodOfService(storedPeriodOfServiceId("import",
                "E1"));
        assertEquals(List.of("ACTIVE", "ON_LEAVE"),
                nurse.terms().stream().map(t -> t.terms().status().name()).toList());
        // The end of the doctor ends the assignment of the doctor too.
        assertEquals(List.of("FUHITO_PERIOD_OF_SERVICE /terms", "FUHITO_PERIOD_OF_SERVICE /end",
                "FUHITO_ASSIGNMENT /end", "FUHITO_ASSIGNMENT /end", "FUHITO_ASSIGNMENT "), report.allWrites().stream()
                .map(w -> w.resourceType() + " " + w.resourcePath().substring(w.resourcePath().indexOf('/', 7) + 37))
                        .toList());
        assertEquals(storedAssignmentId("import", "A2").value(),
                report.allWrites().get(2).resourceId());

        // The same second document again changes nothing, the ended rows included.
        ImportReport again = importPeople(LocalDate.parse("2027-04-01"),
                List.of(periodOfService("E1", "nurse", "ON_LEAVE", null, null),
                        periodOfService("E2", "doctor", null, LocalDate.parse("2027-04-01"), "resignation")),
                List.of(assignmentRow("A3", "E1", "H", true, null),
                        assignmentRow("A1", "E1", "W", true, LocalDate.parse("2027-04-01"))));
        assertEquals(List.of(), errorsOf(again));
        assertEquals(List.of(), again.allWrites());
    }

    @Test
    void aChangeOfAssignmentDetailsTakesEffectOnTheDate() {
        importTwoUnits();
        refItems.insertItem(RefItem
                .ofKind(itemId("j"), RefKind.JOB_TITLE, TestIds.anyRefItemCode("chief"),
                        ItemNames.localizedEnglish("x")));
        importPeople(LocalDate.parse("2026-04-01"), List.of(periodOfService("E1", "nurse", null, null, null)),
                List.of(assignmentRow("A1", "E1", "W", false, null)));

        ImportReport report = importPeople(LocalDate.parse("2027-04-01"), List.of(),
                List.of(ImportRows.assignmentRow().withExternalId("A1").withPeriodOfServiceExternalId("E1")
                        .withOrgUnitExternalId("W").withJobTitle("chief").withHead(true).withPrimary(false).toRow()));

        assertEquals(new Counts(0, 1, 0), report.countsByList().get("assignments"));
        AssignmentId id = storedAssignmentId("import", "A1");
        assertEquals(List.of("null", "chief"),
                assignments.getAssignment(id).rows().stream().map(r -> String.valueOf(r.jobTitle())).toList());
    }

    @Test
    void reportsEveryBadPeopleRow() {
        importTwoUnits();
        importPeople(LocalDate.parse("2026-04-01"), List.of(periodOfService("E1", "nurse", null, null, null)),
                List.of(assignmentRow("A1", "E1", "W", false, null)));
        List<ImportPeriodOfServiceRow> periodOfServiceRows = new ArrayList<>();
        periodOfServiceRows.add(periodOfService("E1", "doctor", null, null, null));
        periodOfServiceRows.add(periodOfService("E9", "nobody", null, null, null));
        periodOfServiceRows.add(periodOfService("E8", null, null, null, null));
        periodOfServiceRows.add(periodOfService(null, "nurse", null, null, null));
        periodOfServiceRows.add(null);
        periodOfServiceRows.add(periodOfService("E7", "doctor", "GONE", null, null));
        periodOfServiceRows.add(periodOfService("E7", "doctor", null, null, null));
        List<ImportAssignmentRow> assignmentRows = new ArrayList<>();
        assignmentRows.add(assignmentRow("A1", "E1", "H", false, null));
        assignmentRows.add(assignmentRow("A9", "NOPE", "W", false, null));
        assignmentRows.add(assignmentRow("A8", "E1", "NOPE", false, null));
        assignmentRows.add(assignmentRow("A7", null, "W", false, null));
        assignmentRows.add(assignmentRow("A6", "E1", null, false, null));
        assignmentRows.add(assignmentRow(null, "E1", "W", false, null));
        assignmentRows.add(null);
        assignmentRows.add(assignmentRow("A5", "E1", "W", false, null));
        assignmentRows.add(assignmentRow("A5", "E1", "W", false, null));

        ImportReport report = importPeople(LocalDate.parse("2026-04-01"), periodOfServiceRows, assignmentRows);

        assertEquals(List.of(
                "periodsOfService[0] import.user_mismatch",
                "periodsOfService[1] import.username_unknown", "periodsOfService[2] invalid.required",
                "periodsOfService[3] invalid.required", "periodsOfService[4] invalid.required",
                "periodsOfService[5] invalid.choice", "periodsOfService[6] import.duplicate_row",
                "assignments[0] import.assignment_mismatch",
                "assignments[1] import.period_of_service_unknown",
                "assignments[2] import.org_unit_unknown",
                "assignments[3] invalid.required",
                "assignments[4] invalid.required",
                "assignments[5] invalid.required",
                "assignments[6] invalid.required",
                "assignments[8] import.duplicate_row"), errorsOf(report));
        assertEquals(new Counts(1, 0, 0), report.countsByList().get("assignments"));
    }

    @Test
    void anExistingRowMustExistOnTheEffectiveDate() {
        importTwoUnits();
        importPeople(LocalDate.parse("2026-04-01"), List.of(periodOfService("E1", "nurse", null, null, null)),
                List.of(assignmentRow("A1", "E1", "W", false, null)));

        ImportReport report = importPeople(LocalDate.parse("2026-03-01"), List.of(periodOfService("E1", "nurse",
                "ON_LEAVE", null,
                null)), List.of(assignmentRow("A1", "E1", "W", true, null)));

        assertEquals(List.of("periodsOfService[0] period_of_service.not_valid_on",
                "assignments[0] assignment.not_valid_on"), errorsOf(report));
    }

    @Test
    void rejectsABadDocument() {
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.applyDocument(null)).errorCode());
        assertEquals("invalid.required", assertThrows(FuhitoException.class,
                () -> service.applyDocument(documentOf(null, false, null, null, null))).errorCode());
        assertEquals("invalid.code", assertThrows(FuhitoException.class,
                () -> service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, "bad source", null,
                null))).errorCode());
        ImportReport empty = service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), true, null, null, null));
        assertEquals(Map.of(), empty.countsByList());
        assertNull(empty.countsByList().get("orgUnits"));
        assertEquals(Map.of("refItems", new Counts(0, 0, 0), "orgUnits", new Counts(0, 0, 0)),
                service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null, List.of(),
                List.of())).countsByList());
    }

    @Test
    void aNewPeriodOfServiceWithAnEndAndAReasonIsCreatedAndEnded() {
        refItems.insertItem(RefItem
                .ofKind(itemId("r"), RefKind.END_REASON, TestIds.anyRefItemCode("resignation"),
                        ItemNames.localizedEnglish("x")));
        ImportDocument document = ImportRows.documentOn(LocalDate.parse("2026-04-01")).withSource("hr")
                .withPeriodsOfService(List.of(ImportRows.periodOfServiceRow().withExternalId("E9").withUsername("nurse")
                        .withValidFrom(LocalDate.parse("2020-04-01")).withValidTo(LocalDate.parse("2026-04-01"))
                        .withEndReason("resignation").toRow()))
                .toDocument();

        ImportReport report = service.applyDocument(document);

        assertEquals(List.of(), errorsOf(report));
        assertEquals(new Counts(1, 0, 0), report.countsByList().get("periodsOfService"));
        assertEquals(List.of("FUHITO_PERSON", "FUHITO_PERIOD_OF_SERVICE", "FUHITO_PERIOD_OF_SERVICE/end"), report
                .allWrites().stream()
                .map(w -> w.resourceType() + (w.resourcePath().endsWith("/end") ? "/end" : "")).toList());
        // The write of the new period of service shows it before the end gives it the reason.
        assertNull(((PeriodOfServiceWrite) report.allWrites().get(1)).state().endReason());
        assertEquals(TestCodes.endReasonCode("resignation"), ((PeriodOfServiceWrite) report.allWrites()
                .get(2)).state().endReason(
                ));
        var stored = periodOfServiceStore.findById(storedPeriodOfServiceId("hr", "E9"))
                .orElseThrow();
        assertEquals(LocalDate.of(2026, 4, 1), stored.period().to());
        assertEquals(itemId("r"), stored.endReasonId());
        assertEquals(new Counts(0, 0, 1), service.applyDocument(document).countsByList().get("periodsOfService"));
    }

    @Test
    void aRowThatChangesAStoredPersonSeesTheNewPeopleBeforeIt() {
        assertEquals(List.of(), errorsOf(importPersons(ofUser("P1", "nurse", null))));

        ImportReport report = importPersons(ofUser("P2", "doctor", null), ofUser("P1", "doctor", null));

        assertEquals(List.of("people[1] person.user_taken"), errorsOf(report));
    }

    @Test
    void aRowOfAssignmentsSeesTheWritesOfTheRowsBeforeIt() {
        importTwoUnits();
        importPeople(LocalDate.parse("2026-04-01"),
                List.of(periodOfService("E1", "nurse", null, null, null), periodOfService("E2", "doctor", null, null,
                null)), List.of(assignmentRow("A1", "E1", "W", false, null),
                assignmentRow("A2", "E2", "W", false, null)));

        ImportReport report = importPeople(LocalDate.parse("2027-04-01"), List.of(), List.of(
                assignmentRow("A3", "E1", "H", true, null), assignmentRow("A1", "E1", "W", true, null),
                assignmentRow("A2", "E2", "W", true, null), assignmentRow("A4", "E2", "H", true, null)));

        // A stored assignment cannot take the flag that a new one took before it, and a new one cannot take the
        // flag that a stored one took before it.
        assertEquals(List.of("assignments[1] assignment.primary_exists", "assignments[3] assignment.primary_exists"),
                errorsOf(report));
    }

    private static Counts changedCounts(ImportReport report, String list) {
        assertEquals(List.of(), errorsOf(report));
        return report.countsByList().get(list);
    }

    // Each step changes one more field. So every field is the one that differs in one step.
    @Test
    void eachDetailOfAnOrgUnitAloneMakesTheRowAChange() {
        refItems.insertItem(RefItem
                .ofKind(itemId("w"), RefKind.UNIT_TYPE, TestIds.anyRefItemCode("ward"),
                        ItemNames.localizedEnglish("x")));
        refItems.insertItem(RefItem
                .ofKind(itemId("l"), RefKind.WORK_LOCATION, TestIds.anyRefItemCode("tokyo"),
                        ItemNames.localizedEnglish("x")));
        refItems.insertItem(RefItem
                .ofKind(itemId("c"), RefKind.COST_CENTER, TestIds.anyRefItemCode("cc"),
                        ItemNames.localizedEnglish("x")));
        Map<String, OrgUnitName> shortName = Map.of("ja", new OrgUnitName("Unit", "U1", null));
        Map<String, OrgUnitName> english = Map.of("ja", new OrgUnitName("Unit", "U1", null),
                "en", new OrgUnitName("U-1", null, null));
        Map<String, OrgUnitName> names = Map.of("ja", new OrgUnitName("Unit", "U1", "ゆにっと"),
                "en", new OrgUnitName("U-1", null, null));
        List<ImportOrgUnitRow> steps = List.of(
                ImportRows.orgUnitRow().withExternalId("U").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(jaNames("Unit"))).toRow(),
                ImportRows.orgUnitRow().withExternalId("U").withPrimaryLanguage("ja").withNames(shortName).toRow(),
                ImportRows.orgUnitRow().withExternalId("U").withPrimaryLanguage("ja").withNames(english).toRow(),
                ImportRows.orgUnitRow().withExternalId("U").withPrimaryLanguage("ja").withNames(names).toRow(),
                ImportRows.orgUnitRow().withExternalId("U").withPrimaryLanguage("en").withNames(names).toRow(),
                ImportRows.orgUnitRow().withExternalId("U").withPrimaryLanguage("en").withNames(names)
                        .withUnitType("ward").toRow(),
                ImportRows.orgUnitRow().withExternalId("U").withPrimaryLanguage("en").withNames(names)
                        .withUnitType("ward").withDisplayOrder(7).toRow(),
                ImportRows.orgUnitRow().withExternalId("U").withPrimaryLanguage("en").withNames(names)
                        .withUnitType("ward").withDisplayOrder(7).withAttributes(Map.of("beds", 40)).toRow(),
                ImportRows.orgUnitRow().withExternalId("U").withPrimaryLanguage("en").withNames(names)
                        .withUnitType("ward").withDisplayOrder(7).withAttributes(Map.of("beds", 40))
                        .withWorkLocation("tokyo").toRow(),
                ImportRows.orgUnitRow().withExternalId("U").withPrimaryLanguage("en").withNames(names)
                        .withUnitType("ward").withDisplayOrder(7).withAttributes(Map.of("beds", 40))
                        .withWorkLocation("tokyo").withCostCenter("cc").toRow());

        assertEquals(new Counts(1, 0, 0), changedCounts(importUnits(LocalDate.parse("2026-04-01"), steps.getFirst()),
                "orgUnits"));
        for (ImportOrgUnitRow step : steps.subList(1, steps.size())) {
            assertEquals(new Counts(0, 1, 0), changedCounts(importUnits(LocalDate.parse("2026-04-01"), step),
                    "orgUnits"),
                    step.toString());
            assertEquals(new Counts(0, 0, 1), changedCounts(importUnits(LocalDate.parse("2026-04-01"), step),
                    "orgUnits"),
                    step.toString());
        }
    }

    @Test
    void eachTermOfAPeriodOfServiceAloneMakesTheRowAChange() {
        refItems.insertItem(RefItem
                .ofKind(itemId("t"), RefKind.EMPLOYMENT_TYPE, TestIds.anyRefItemCode("part-time"),
                        ItemNames.localizedEnglish("x")));
        refItems.insertItem(RefItem
                .ofKind(itemId("g"), RefKind.GRADE, TestIds.anyRefItemCode("g2"), ItemNames.localizedEnglish("x")));
        BigDecimal half = new BigDecimal("50");
        List<ImportPeriodOfServiceRow> steps = List.of(
                ImportRows.periodOfServiceRow().withExternalId("E").withUsername("nurse")
                        .withValidFrom(LocalDate.parse("2020-04-01")).toRow(),
                ImportRows.periodOfServiceRow().withExternalId("E").withUsername("nurse")
                        .withEmploymentType("part-time").toRow(),
                ImportRows.periodOfServiceRow().withExternalId("E").withUsername("nurse")
                        .withEmploymentType("part-time").withGrade("g2").toRow(),
                ImportRows.periodOfServiceRow().withExternalId("E").withUsername("nurse")
                        .withEmploymentType("part-time").withGrade("g2").withStatus("ON_LEAVE").toRow(),
                ImportRows.periodOfServiceRow().withExternalId("E").withUsername("nurse")
                        .withEmploymentType("part-time").withGrade("g2").withStatus("ON_LEAVE").withWorkPercent(half)
                        .toRow(),
                ImportRows.periodOfServiceRow().withExternalId("E").withUsername("nurse")
                        .withEmploymentType("part-time").withGrade("g2").withStatus("ON_LEAVE")
                        .withWorkPercent(new BigDecimal("60")).toRow(),
                ImportRows.periodOfServiceRow().withExternalId("E").withUsername("nurse")
                        .withEmploymentType("part-time").withGrade("g2").withStatus("ON_LEAVE")
                        .withWorkPercent(new BigDecimal("60")).withAttributes(Map.of("shift", "night")).toRow(),
                // A row with null for the work percent removes the stored one.
                ImportRows.clearingKeys(ImportRows.periodOfServiceRow().withExternalId("E").withUsername("nurse")
                        .withEmploymentType("part-time").withGrade("g2").withStatus("ON_LEAVE")
                        .withAttributes(Map.of("shift", "night")).toRow(), "workPercent"),
                ImportRows.periodOfServiceRow().withExternalId("E").withUsername("nurse")
                        .withEmploymentType("part-time").withGrade("g2").withStatus("ON_LEAVE")
                        .withContractEndDate(LocalDate.parse("2027-03-31")).withAttributes(Map.of("shift", "night"))
                        .toRow(),
                ImportRows.periodOfServiceRow().withExternalId("E").withUsername("nurse")
                        .withEmploymentType("part-time").withGrade("g2").withStatus("ON_LEAVE")
                        .withContractEndDate(LocalDate.parse("2028-03-31")).withAttributes(Map.of("shift", "night"))
                        .toRow());

        assertEquals(new Counts(1, 0, 0),
                changedCounts(importPeople(LocalDate.parse("2026-04-01"), List.of(steps.getFirst()), null),
                "periodsOfService"));
        for (ImportPeriodOfServiceRow step : steps.subList(1, steps.size())) {
            assertEquals(new Counts(0, 1, 0),
                    changedCounts(importPeople(LocalDate.parse("2026-04-01"), List.of(step), null), "periodsOfService"),
                    step.toString());
            assertEquals(new Counts(0, 0, 1),
                    changedCounts(importPeople(LocalDate.parse("2026-04-01"), List.of(step), null), "periodsOfService"),
                    step.toString());
        }
    }

    @Test
    void eachDetailOfAnAssignmentAloneMakesTheRowAChange() {
        importTwoUnits();
        refItems.insertItem(RefItem
                .ofKind(itemId("j"), RefKind.JOB_TITLE, TestIds.anyRefItemCode("director"),
                        ItemNames.localizedEnglish("x")));
        refItems.insertItem(RefItem
                .ofKind(itemId("o"), RefKind.OCCUPATION, TestIds.anyRefItemCode("nurse"),
                        ItemNames.localizedEnglish("x")));
        refItems.insertItem(RefItem
                .ofKind(itemId("k"), RefKind.ASSIGNMENT_KIND, TestIds.anyRefItemCode("support"),
                        ItemNames.localizedEnglish("x")));
        refItems.insertItem(RefItem
                .ofKind(itemId("l"), RefKind.WORK_LOCATION, TestIds.anyRefItemCode("home"),
                        ItemNames.localizedEnglish("x")));
        refItems.insertItem(RefItem
                .ofKind(itemId("c"), RefKind.COST_CENTER, TestIds.anyRefItemCode("cc"),
                        ItemNames.localizedEnglish("x")));
        importPeople(LocalDate.parse("2026-04-01"), List.of(periodOfService("E", "nurse", null, null, null)), null);
        BigDecimal all = new BigDecimal("100");
        List<ImportAssignmentRow> steps = List.of(
                ImportRows.assignmentRow().withExternalId("A").withPeriodOfServiceExternalId("E")
                        .withOrgUnitExternalId("W").toRow(),
                ImportRows.assignmentRow().withExternalId("A").withPeriodOfServiceExternalId("E")
                        .withOrgUnitExternalId("W").withJobTitle("director").toRow(),
                ImportRows.assignmentRow().withExternalId("A").withPeriodOfServiceExternalId("E")
                        .withOrgUnitExternalId("W").withJobTitle("director").withOccupation("nurse").toRow(),
                ImportRows.assignmentRow().withExternalId("A").withPeriodOfServiceExternalId("E")
                        .withOrgUnitExternalId("W").withJobTitle("director").withOccupation("nurse").withKind("support")
                        .toRow(),
                ImportRows.assignmentRow().withExternalId("A").withPeriodOfServiceExternalId("E")
                        .withOrgUnitExternalId("W").withJobTitle("director").withOccupation("nurse").withKind("support")
                        .withHead(true).toRow(),
                ImportRows.assignmentRow().withExternalId("A").withPeriodOfServiceExternalId("E")
                        .withOrgUnitExternalId("W").withJobTitle("director").withOccupation("nurse").withKind("support")
                        .withHead(true).withPrimary(true).toRow(),
                ImportRows.assignmentRow().withExternalId("A").withPeriodOfServiceExternalId("E")
                        .withOrgUnitExternalId("W").withJobTitle("director").withOccupation("nurse").withKind("support")
                        .withHead(true).withPrimary(true).withAllocationPercent(all).toRow(),
                ImportRows.assignmentRow().withExternalId("A").withPeriodOfServiceExternalId("E")
                        .withOrgUnitExternalId("W").withJobTitle("director").withOccupation("nurse").withKind("support")
                        .withHead(true).withPrimary(true).withAllocationPercent(all).withDisplayOrder(4).toRow(),
                ImportRows.assignmentRow().withExternalId("A").withPeriodOfServiceExternalId("E")
                        .withOrgUnitExternalId("W").withJobTitle("director").withOccupation("nurse").withKind("support")
                        .withHead(true).withPrimary(true).withAllocationPercent(all).withDisplayOrder(4)
                        .withAttributes(Map.of("room", "3")).toRow(),
                ImportRows.assignmentRow().withExternalId("A").withPeriodOfServiceExternalId("E")
                        .withOrgUnitExternalId("W").withJobTitle("director").withOccupation("nurse").withKind("support")
                        .withHead(true).withPrimary(true).withAllocationPercent(all).withDisplayOrder(4)
                        .withAttributes(Map.of("room", "3")).withWorkLocation("home").toRow(),
                ImportRows.assignmentRow().withExternalId("A").withPeriodOfServiceExternalId("E")
                        .withOrgUnitExternalId("W").withJobTitle("director").withOccupation("nurse").withKind("support")
                        .withHead(true).withPrimary(true).withAllocationPercent(all).withDisplayOrder(4)
                        .withAttributes(Map.of("room", "3")).withWorkLocation("home").withCostCenter("cc").toRow());

        assertEquals(new Counts(1, 0, 0),
                changedCounts(importPeople(LocalDate.parse("2026-04-01"), null, List.of(steps.getFirst())),
                "assignments"));
        for (ImportAssignmentRow step : steps.subList(1, steps.size())) {
            assertEquals(new Counts(0, 1, 0),
                    changedCounts(importPeople(LocalDate.parse("2026-04-01"), null, List.of(step)), "assignments"),
                    step.toString());
            assertEquals(new Counts(0, 0, 1),
                    changedCounts(importPeople(LocalDate.parse("2026-04-01"), null, List.of(step)), "assignments"),
                    step.toString());
        }
    }

    @Test
    void aRowCanNameItsOwnSource() {
        ImportDocument document = ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withOrgUnits(List.of(ImportRows.orgUnitRow().withSource("hr-2").withExternalId("U")
                        .withPrimaryLanguage("ja").withNames(LanguageTags.keysAsText(jaNames("Unit"))).toRow()))
                .withPeriodsOfService(List.of(
                        ImportRows.periodOfServiceRow().withSource("hr-2").withExternalId("E").withUsername("nurse")
                                .toRow(),
                        ImportRows.periodOfServiceRow().withSource("hr-2").withExternalId("E").withUsername("nurse")
                                .toRow()))
                .withAssignments(List.of(ImportRows.assignmentRow().withSource("hr-2").withExternalId("A")
                        .withPeriodOfServiceExternalId("E").withOrgUnitExternalId("U").toRow()))
                .toDocument();

        ImportReport report = service.applyDocument(document);

        // The second period of service row repeats the first one of the same source.
        assertEquals(List.of("periodsOfService[1] import.duplicate_row"), errorsOf(report));
        assertTrue(externalIdStore.idOf(ExternalIdRow.ResourceKind.PERIOD_OF_SERVICE, "hr-2", "E").isPresent());
        assertTrue(externalIdStore.idOf(ExternalIdRow.ResourceKind.ASSIGNMENT, "hr-2", "A").isPresent());
        assertTrue(externalIdStore.idOf(ExternalIdRow.ResourceKind.PERIOD_OF_SERVICE, "import", "E").isEmpty());
    }

    @Test
    void aRowOfAnotherSystemFindsTheRecordByTheIdThatSystemHasForIt() {
        // The HR system makes the unit, the person, and the period of service.
        ImportReport fromHr = service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withSource("hr").withOrgUnits(List.of(unitRow("H", "Hospital", null)))
                .withPeriodsOfService(List.of(ImportRows.periodOfServiceRow().withExternalId("E1")
                        .withValidFrom(LocalDate.parse("2020-04-01")).withPersonExternalId("P1").toRow()))
                .withPeople(List.of(ImportRows.personRow().withExternalId("P1").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(japaneseNames("Hanako"))).toRow()))
                .toDocument());
        assertEquals(List.of(), errorsOf(fromHr));
        OrgUnitId unit = storedUnitId("hr", "H");
        PersonId person = storedPersonId("hr", "P1");
        PeriodOfServiceId periodOfService = storedPeriodOfServiceId("hr", "E1");
        // The payroll system has its own IDs for them.
        assertEquals(List.of(), errorsOf(service.applyDocument(ImportDocument.ofList(LocalDate.parse("2026-04-01"),
                false, "payroll",
                "externalIds", List.of(
                        ImportRows.externalIdRow().withResourceType("ORG_UNIT")
                                .withResourceId(new AnyResourceId(unit.value())).withExternalId("PAY-H").toRow(),
                        ImportRows.externalIdRow().withResourceType("PERSON")
                                .withResourceId(new AnyResourceId(person.value())).withExternalId("PAY-1").toRow(),
                        ImportRows.externalIdRow().withResourceType("PERIOD_OF_SERVICE")
                                .withResourceId(new AnyResourceId(periodOfService.value())).withExternalId("PAY-E1")
                                .toRow())))));

        ImportReport fromPayroll = service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withSource("payroll")
                .withPeriodsOfService(List.of(ImportRows.periodOfServiceRow().withExternalId("PAY-E1")
                        .withValidFrom(LocalDate.parse("2020-04-01")).withPersonExternalId("PAY-1").toRow()))
                .withAssignments(List.of(ImportRows.assignmentRow().withExternalId("PAY-A1")
                        .withPeriodOfServiceExternalId("PAY-E1").withOrgUnitExternalId("PAY-H").withPrimary(true)
                        .toRow()))
                .withPeople(List.of(
                        ImportRows.personRow().withExternalId("PAY-1").withPrimaryLanguage("ja")
                                .withNames(LanguageTags.keysAsText(japaneseNames("Hanako"))).toRow(),
                        ImportRows.personRow().withExternalId("PAY-2").withPrimaryLanguage("ja")
                                .withNames(LanguageTags.keysAsText(japaneseNames("Taro"))).toRow()))
                .toDocument());

        assertEquals(List.of(), errorsOf(fromPayroll));
        assertEquals(new Counts(1, 0, 1), fromPayroll.countsByList().get("people"));
        assertEquals(new Counts(0, 0, 1), fromPayroll.countsByList().get("periodsOfService"));
        assertEquals(new Counts(1, 0, 0), fromPayroll.countsByList().get("assignments"));
        // The records of HR keep their source. A new record has the system of its row as its source.
        assertEquals(sourceSystem("hr"), personStore.findById(person).orElseThrow().source());
        assertEquals(sourceSystem("payroll"),
                personStore.findById(storedPersonId("payroll", "PAY-2")).orElseThrow()
                .source());
        AssignmentId assignment = storedAssignmentId("payroll", "PAY-A1");
        assertEquals(periodOfService, assignmentStore.rowsOf(assignment).getFirst().periodOfServiceId());
        assertEquals(unit, assignmentStore.rowsOf(assignment).getFirst().orgUnitId());
        assertEquals(sourceSystem("payroll"), assignmentStore.rowsOf(assignment).getFirst().source());
        // A row with the ID of the record and an ID of a system names the record only when the system has that ID.
        assertEquals(List.of("people[0] import.id_mismatch"),
                errorsOf(service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                        .withSource("payroll")
                        .withPeople(List.of(ImportRows.personRow().withExternalId("PAY-9").withPrimaryLanguage("ja")
                                .withNames(LanguageTags.keysAsText(japaneseNames("Hanako"))).withId(person).toRow()))
                        .toDocument())));
        assertEquals(new Counts(0, 0, 1), service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withSource("payroll")
                .withPeople(List.of(ImportRows.personRow().withExternalId("PAY-1").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(japaneseNames("Hanako"))).withId(person).toRow()))
                .toDocument()).countsByList().get("people"));
    }

    @Test
    void theEndOfAPeriodOfServiceIsComparedByDateAndByReason() {
        refItems.insertItem(RefItem
                .ofKind(itemId("r1"), RefKind.END_REASON, TestIds.anyRefItemCode("resignation"),
                        ItemNames.localizedEnglish("x")));
        refItems.insertItem(RefItem
                .ofKind(itemId("r2"), RefKind.END_REASON, TestIds.anyRefItemCode("retirement"),
                        ItemNames.localizedEnglish("x")));
        ImportPeriodOfServiceRow open = ImportRows.periodOfServiceRow().withExternalId("E").withUsername("nurse")
                .withValidFrom(LocalDate.parse("2020-04-01")).withValidTo(LocalDate.parse("2027-04-01")).toRow();

        // A new row with an end date and no reason is created with that end. Nothing ends it a second time.
        ImportReport created = importPeople(LocalDate.parse("2026-04-01"), List.of(open), null);
        assertEquals(List.of("FUHITO_PERSON", "FUHITO_PERIOD_OF_SERVICE"),
                created.allWrites().stream().map(write -> write.resourceType().name()).toList());
        // The period of service still runs on the effective date, so its terms are compared.
        assertEquals(new Counts(0, 0, 1),
                changedCounts(importPeople(LocalDate.parse("2026-04-01"), List.of(open), null), "periodsOfService"));

        ImportPeriodOfServiceRow resigned = periodOfService("E", "nurse", null, LocalDate.parse("2027-04-01"),
                "resignation");
        assertEquals(new Counts(0, 1, 0),
                changedCounts(importPeople(LocalDate.parse("2026-04-01"), List.of(resigned), null),
                "periodsOfService"));
        assertEquals(new Counts(0, 0, 1),
                changedCounts(importPeople(LocalDate.parse("2026-04-01"), List.of(resigned), null),
                "periodsOfService"));
        ImportPeriodOfServiceRow retired = periodOfService("E", "nurse", null, LocalDate.parse("2027-04-01"),
                "retirement");
        assertEquals(new Counts(0, 1, 0), changedCounts(importPeople(LocalDate.parse("2026-04-01"), List.of(retired),
                null),
                "periodsOfService"));
        // After the end, there are no terms to compare.
        assertEquals(new Counts(0, 0, 1), changedCounts(importPeople(LocalDate.parse("2028-04-01"), List.of(retired),
                null),
                "periodsOfService"));
    }

    @Test
    void anAssignmentCannotGoToAnotherOrgUnit() {
        importTwoUnits();
        importPeople(LocalDate.parse("2026-04-01"), List.of(periodOfService("E", "nurse", null, null, null)),
                List.of(assignmentRow("A", "E", "W", true, null)));

        ImportReport report = importPeople(LocalDate.parse("2026-04-01"), null, List.of(assignmentRow("A", "E", "H",
                true, null)));

        assertEquals(List.of("assignments[0] import.assignment_mismatch"), errorsOf(report));
    }

    @Test
    void aReferenceItemIsComparedByItsAttributesAndByWhetherItIsActive() {
        ImportRefItemRow base = ImportRows.refItemRow().withExternalId("W").withKind("UNIT_TYPE").withCode("ward")
                .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames("Ward")))
                .withAttributes(Map.of("k", "v")).withActive(true).toRow();
        service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null, List.of(base), null));

        assertEquals(new Counts(0, 0, 1),
                service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null, List.of(base),
                null)).countsByList()
                        .get("refItems"));
        assertEquals(new Counts(0, 1, 0), service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null,
                List.of(ImportRows.refItemRow().withExternalId("W").withKind("UNIT_TYPE").withCode("ward")
                        .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames("Ward")))
                        .withAttributes(Map.of("k", "w")).withActive(true).toRow()), null))
                .countsByList().get("refItems"));
        assertEquals(new Counts(0, 1, 0), service.applyDocument(documentOf(LocalDate.parse("2026-04-01"), false, null,
                List.of(ImportRows.refItemRow().withExternalId("W").withKind("UNIT_TYPE").withCode("ward")
                        .withPrimaryLanguage("en").withNames(LanguageTags.keysAsText(ItemNames.englishNames("Ward")))
                        .withAttributes(Map.of("k", "w")).withActive(false).toRow()), null))
                .countsByList().get("refItems"));
    }

    @Test
    void anAssignmentCannotGoToAnotherPeriodOfService() {
        importTwoUnits();
        importPeople(LocalDate.parse("2026-04-01"), List.of(periodOfService("E1", "nurse", null, null, null),
                        periodOfService("E2", "doctor", null, null, null)),
                List.of(assignmentRow("A", "E1", "W", true, null)));

        ImportReport report = importPeople(LocalDate.parse("2026-04-01"), null, List.of(assignmentRow("A", "E2", "W",
                true, null)));

        assertEquals(List.of("assignments[0] import.assignment_mismatch"), errorsOf(report));
    }

    // One list of a document as the JSON import reads it.
    private ImportReport applyRows(String effectiveDate, String list, String rows) {
        return service.applyDocument(ImportRows.readJson(ImportDocument.class,
                "{\"effectiveDate\": \"" + effectiveDate + "\", \"" + list + "\": [" + rows + "]}"));
    }

    private static List<String> errorFields(ImportReport report) {
        return report.rowErrors().stream()
                .map(e -> e.error().errorCode() + " " + e.error().messageParams().getOrDefault("field", ""))
                .toList();
    }

    private void createItem(RefKind kind, String code) {
        refItems.insertItem(RefItem
                .ofKind(itemId(code + "-id"), kind, TestIds.anyRefItemCode(code), ItemNames.localizedEnglish(code)));
    }

    @Test
    void aRowOfAStoredUnitKeepsWhatItLeavesOutAndClearsWhatIsNull() {
        createItem(RefKind.UNIT_TYPE, "ward");
        applyRows("2026-04-01", "orgUnits", """
                {"externalId": "H", "primaryLanguage": "ja", "names": {"ja": {"name": "病院"}}},
                {"externalId": "W", "primaryLanguage": "ja", "parentExternalId": "H", "code": "w1", "unitType": "ward",
                 "displayOrder": 2, "timeZone": "Asia/Tokyo", "attributes": {"beds": 10, "floor": 3},
                 "names": {"ja": {"name": "病棟", "shortName": "病"}, "en": {"name": "Ward"}}}
                """);
        OrgUnitId hospital = storedUnitId("import", "H");
        OrgUnitId ward = storedUnitId("import", "W");

        ImportReport kept = applyRows("2026-05-01", "orgUnits", """
                {"externalId": "W"}
                """);
        ImportReport cleared = applyRows("2026-06-01", "orgUnits", """
                {"externalId": "W", "code": null, "displayOrder": null, "timeZone": null,
                 "names": {"ja": {"shortName": null}, "en": null}, "attributes": {"floor": null, "beds": 12}}
                """);
        ImportReport root = applyRows("2026-07-01", "orgUnits", """
                {"externalId": "W", "parentExternalId": null, "unitType": null, "attributes": null}
                """);

        assertEquals(new Counts(0, 0, 1), kept.countsByList().get("orgUnits"));
        assertEquals(new Counts(0, 1, 0), cleared.countsByList().get("orgUnits"));
        OrgUnitState june = orgUnitReads.getOrgUnit(ward, LocalDate.parse("2026-06-01"));
        assertNull(june.version().code());
        assertEquals(0, june.version().displayOrder());
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new OrgUnitName("病棟",
                "病", null), TestIds.languageOf("en"), new OrgUnitName("Ward", null, null))),
                orgUnitReads.getOrgUnit(ward, LocalDate.parse("2026-05-01")).version().names());
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new OrgUnitName("病棟", null, null)),
                june.version().names());
        assertEquals(Map.of("beds", 12), june.version().attributes());
        assertEquals(TestCodes.unitTypeCode("ward"), june.unitType());
        assertEquals(hospital, june.parentId());
        assertNull(orgUnitStore.findUnit(ward).orElseThrow().timeZone());
        assertEquals(List.of(), errorsOf(root));
        OrgUnitState july = orgUnitReads.getOrgUnit(ward, LocalDate.parse("2026-07-01"));
        assertNull(july.parentId());
        assertNull(july.unitType());
        assertEquals(Map.of(), july.version().attributes());
    }

    @Test
    void aRowOfAUnitFailsForAnEmptyValueAndForNullOfAValueThatTheUnitMustHave() {
        importUnits(LocalDate.parse("2026-04-01"), unitRow("A", "A", null), unitRow("B", "B", null), unitRow("C", "C",
                null),
                unitRow("D", "D", null), unitRow("E", "E", null), unitRow("F", "F", null), unitRow("G", "G", null),
                unitRow("I", "I", null), unitRow("J", "J", null));

        ImportReport report = applyRows("2026-05-01", "orgUnits", """
                {"externalId": "A", "code": " "},
                {"externalId": "B", "names": {"ja": {"shortName": ""}}},
                {"externalId": "C", "attributes": {"note": ""}},
                {"externalId": "D", "attributes": {"tags": []}},
                {"externalId": "E", "validTo": "2027-04-01", "successorExternalIds": []},
                {"externalId": "F", "primaryLanguage": null},
                {"externalId": "G", "validFrom": null},
                {"externalId": "I", "names": {"ja": null}},
                {"externalId": "J", "names": null}
                """);

        assertEquals(List.of("invalid.blank code", "invalid.blank names.ja.shortName", "invalid.blank attributes.note",
                "invalid.blank attributes.tags", "invalid.blank successorExternalIds", "invalid.required primaryLanguage",
                "invalid.required validFrom", "invalid.primary_language ", "invalid.required names"),
                errorFields(report));
    }

    @Test
    void aTextThatCannotBeStoredFailsItsRowInEveryList() {
        ImportReport report = service.applyDocument(ImportRows.readJson(ImportDocument.class, """
                {"effectiveDate": "2026-04-01",
                 "orgUnits": [{"externalId": "A", "code": "a\\u0000b", "primaryLanguage": "ja",
                   "names": {"ja": {"name": "A"}}}],
                 "people": [{"externalId": "P", "primaryLanguage": "ja", "names": {"ja": {"name": "\\ud800"}}}],
                 "periodsOfService": [{"externalId": "E", "personExternalId": "P", "staffNumber": "a\\udc00"}],
                 "assignments": [{"externalId": "S", "periodOfServiceExternalId": "E", "orgUnitExternalId": "A",
                   "attributes": {"a\\u0000": "x"}}]}
                """));

        assertEquals(List.of("invalid.character code", "invalid.character names.ja.name",
                "invalid.character staffNumber", "invalid.character attributes.a" + (char) 0), errorFields(report));
    }

    @Test
    void aNewUnitTakesNullAsNoValue() {
        ImportReport report = applyRows("2026-04-01", "orgUnits", """
                {"externalId": "N", "primaryLanguage": "ja", "names": {"ja": {"name": "新", "shortName": null},
                 "en": null}, "unitType": null, "parentExternalId": null, "attributes": {"beds": null},
                 "timeZone": null, "organizationAlias": null, "validFrom": null, "validTo": null,
                 "successorIds": null}
                """);

        assertEquals(List.of(), errorsOf(report));
        OrgUnitState state = orgUnitReads.getOrgUnit(storedUnitId("import", "N"),
                LocalDate.parse("2026-04-01"));
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new OrgUnitName("新", null, null)),
                state.version().names());
        assertEquals(Map.of(), state.version().attributes());
        assertNull(state.parentId());
        assertEquals("2026-04-01", state.version().period().from().toString());
    }

    @Test
    void aRowOfAStoredUnitRemovesItsEndWithNull() {
        applyRows("2026-04-01", "orgUnits", """
                {"externalId": "H", "primaryLanguage": "ja", "names": {"ja": {"name": "病院"}}, "validTo": "2027-04-01"}
                """);
        OrgUnitId hospital = storedUnitId("import", "H");

        ImportReport kept = applyRows("2026-05-01", "orgUnits", """
                {"externalId": "H"}
                """);
        ImportReport removed = applyRows("2026-05-01", "orgUnits", """
                {"externalId": "H", "validTo": null}
                """);
        ImportReport again = applyRows("2026-05-01", "orgUnits", """
                {"externalId": "H", "validTo": null}
                """);

        assertEquals(new Counts(0, 0, 1), kept.countsByList().get("orgUnits"));
        assertEquals(new Counts(0, 1, 0), removed.countsByList().get("orgUnits"));
        assertEquals(new Counts(0, 0, 1), again.countsByList().get("orgUnits"));
        assertNull(orgUnitStore.versionsOf(hospital).getLast().period().to());
    }

    @Test
    void aRowOfAUnitWithSuccessorsCannotClearThem() {
        importUnits(LocalDate.parse("2020-04-01"), endingUnit("OLD", LocalDate.parse("2026-04-01"), List.of("NEW"),
                null),
                startingUnit("NEW", LocalDate.parse("2026-04-01")));

        ImportReport kept = applyRows("2020-04-01", "orgUnits", """
                {"externalId": "OLD", "successorExternalIds": ["NEW"]}
                """);
        ImportReport cleared = applyRows("2020-04-01", "orgUnits", """
                {"externalId": "OLD", "successorExternalIds": null}
                """);

        assertEquals(List.of(), errorsOf(kept));
        assertEquals(new Counts(0, 0, 1), kept.countsByList().get("orgUnits"));
        assertEquals(List.of("orgUnits[0] import.successors_differ"), errorsOf(cleared));
    }

    @Test
    void aRowOfAParentKeepsTheParentThatItLeavesOutAndTakesTheUnitOutWithNull() {
        importUnits(LocalDate.parse("2026-04-01"), unitRow("P", "P", null), unitRow("C", "C", null));
        orgUnitStore.hierarchyCodes.put(hierarchyId("project-id"), TestIds.hierarchyCode("project"));
        OrgUnitId child = storedUnitId("import", "C");

        ImportReport placed = applyRows("2026-04-01", "orgUnitParents", """
                {"hierarchy": "project", "orgUnitExternalId": "C", "parentExternalId": "P"}
                """);
        ImportReport kept = applyRows("2026-05-01", "orgUnitParents", """
                {"hierarchy": "project", "orgUnitExternalId": "C"}
                """);
        ImportReport out = applyRows("2026-06-01", "orgUnitParents", """
                {"hierarchy": "project", "orgUnitExternalId": "C", "parentExternalId": null}
                """);

        assertEquals(new Counts(0, 1, 0), placed.countsByList().get("orgUnitParents"));
        assertEquals(new Counts(0, 0, 1), kept.countsByList().get("orgUnitParents"));
        assertEquals(new Counts(0, 1, 0), out.countsByList().get("orgUnitParents"));
        assertEquals(storedUnitId("import", "P"),
                orgUnitReads.getOrgUnit(child, LocalDate.parse("2026-05-01"),
                TestIds.hierarchyCode("project")).parentId());
        assertNull(orgUnitReads.getOrgUnit(child, LocalDate.parse("2026-06-01"),
                TestIds.hierarchyCode("project")).parentId());
    }

    @Test
    void aRowOfAStoredKindKeepsItsNamesAndNullRemovesALanguage() {
        ImportReport created = applyRows("2026-04-01", "refKinds", """
                {"externalId": "SITE", "code": "site", "primaryLanguage": "ja",
                 "names": {"ja": {"name": "拠点"}, "en": {"name": "Site"}, "zh": null}}
                """);
        ImportReport kept = applyRows("2026-04-01", "refKinds", """
                {"externalId": "SITE"}
                """);
        ImportReport cleared = applyRows("2026-04-01", "refKinds", """
                {"externalId": "SITE", "names": {"en": null}}
                """);

        assertEquals(new Counts(1, 0, 0), created.countsByList().get("refKinds"));
        assertEquals(new Counts(0, 0, 1), kept.countsByList().get("refKinds"));
        assertEquals(new Counts(0, 1, 0), cleared.countsByList().get("refKinds"));
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new RefKindName("拠点")),
                kinds.getKind(TestIds.refKindCode("site")).names());
        assertEquals(List.of("invalid.required code"), errorFields(applyRows("2026-04-01", "refKinds", """
                {"externalId": "SITE", "code": null}
                """)));
        assertEquals(List.of("invalid.blank names.ja.name"), errorFields(applyRows("2026-04-01", "refKinds", """
                {"externalId": "SITE", "names": {"ja": {"name": " "}}}
                """)));
        assertEquals(List.of("invalid.required primaryLanguage"), errorFields(applyRows("2026-04-01", "refKinds", """
                {"externalId": "SITE", "primaryLanguage": null}
                """)));
    }

    @Test
    void aRowOfAStoredDefinitionKeepsWhatItLeavesOut() {
        applyRows("2026-04-01", "attributeDefinitions", """
                {"externalId": "D", "target": "ORG_UNIT", "name": "tags", "type": "STRING", "multiple": true,
                 "required": null, "refKind": null}
                """);
        AttributeDefinitionId id = new AttributeDefinitionId(storedId(ExternalIdRow.ResourceKind.ATTRIBUTE_DEFINITION,
                "import", "D"));

        ImportReport kept = applyRows("2026-04-01", "attributeDefinitions", """
                {"externalId": "D"}
                """);
        ImportReport cleared = applyRows("2026-04-01", "attributeDefinitions", """
                {"externalId": "D", "multiple": null}
                """);

        assertEquals(new Counts(0, 0, 1), kept.countsByList().get("attributeDefinitions"));
        assertEquals(List.of("import.value_fixed multiple"), errorFields(cleared));
        assertTrue(definitions.getDefinition(id).multiple());
        assertEquals("STRING", definitions.getDefinition(id).type().name());
        assertEquals(List.of("invalid.required name"), errorFields(applyRows("2026-04-01", "attributeDefinitions", """
                {"externalId": "D", "name": null}
                """)));
        assertEquals(List.of("invalid.required type"), errorFields(applyRows("2026-04-01", "attributeDefinitions", """
                {"externalId": "D", "type": null}
                """)));
        assertEquals(List.of("invalid.blank refKind"), errorFields(applyRows("2026-04-01", "attributeDefinitions", """
                {"externalId": "D", "refKind": ""}
                """)));
    }

    @Test
    void aRowOfARequiredDefinitionFillsTheRowsWithNoValue() {
        values.addRow(AttributeDefinition.Target.PERSON, "p-2", Map.of());
        values.addRow(AttributeDefinition.Target.PERSON, "p-1", Map.of("beds", 1));
        values.addRow(AttributeDefinition.Target.PERSON, "p-3", Map.of());
        String row = """
                {"externalId": "D", "target": "PERSON", "name": "beds", "type": "NUMBER", "required": true%s}""";

        assertEquals(List.of("attribute.fill_value_required "), errorFields(applyRows("2026-04-01",
                "attributeDefinitions", row.formatted(""))));
        assertEquals(List.of("invalid.not_together fillValue"), errorFields(applyRows("2026-04-01",
                "attributeDefinitions",
                row.formatted(", \"fillValue\": 3").replace("\"required\": true", "\"required\": false"))));
        assertEquals(List.of("attribute.bad_value "), errorFields(applyRows("2026-04-01", "attributeDefinitions",
                row.formatted(", \"fillValue\": \"3\""))));
        ImportReport filled = applyRows("2026-04-01", "attributeDefinitions", row.formatted(", \"fillValue\": 3"));

        String id = storedId(ExternalIdRow.ResourceKind.ATTRIBUTE_DEFINITION, "import", "D");
        assertEquals(List.of("fuhito/attribute-definitions/" + id, "fuhito/people/p-2", "fuhito/people/p-3"),
                filled.allWrites().stream().map(ImportReport.Write::resourcePath).toList());
        assertEquals(List.of(Map.of("beds", 3), Map.of("beds", 1), Map.of("beds", 3)),
                values.rows.stream().map(MemoryAttributeValueStore.Row::attributes).toList());
        assertEquals(Map.of("p-1", 1L, "p-2", 2L, "p-3", 2L), values.versions);

        // A row that changes nothing still gives a value to fill that fits.
        assertEquals(List.of("attribute.bad_value "), errorFields(applyRows("2026-04-01", "attributeDefinitions", """
                {"externalId": "D", "fillValue": [3]}""")));
        assertEquals(new Counts(0, 0, 1), applyRows("2026-04-01", "attributeDefinitions", """
                {"externalId": "D", "fillValue": 4}""").countsByList().get("attributeDefinitions"));
        for (String fixed : List.of("type", "multiple", "refKind")) {
            String value = Map.of("type", "\"STRING\"", "multiple", "true", "refKind", "\"GRADE\"").get(fixed);
            assertEquals(List.of("import.value_fixed " + fixed), errorFields(applyRows("2026-04-01",
                    "attributeDefinitions", "{\"externalId\": \"D\", \"" + fixed + "\": " + value + "}")), fixed);
        }
        assertEquals(Map.of("p-1", 1L, "p-2", 2L, "p-3", 2L), values.versions);
    }

    @Test
    void aRowOfAStoredItemKeepsWhatItLeavesOutAndMergesItsNamesAndAttributes() {
        applyRows("2026-04-01", "refItems", """
                {"externalId": "T", "kind": "UNIT_TYPE", "code": "company", "primaryLanguage": "ja",
                 "names": {"ja": {"name": "会社"}, "en": {"name": "Company"}}, "displayOrder": 3,
                 "attributes": {"a": 1, "b": 2}, "active": false, "unitCategory": "LEGAL_ENTITY"}
                """);

        ImportReport kept = applyRows("2026-04-01", "refItems", """
                {"externalId": "T"}
                """);
        ImportReport cleared = applyRows("2026-04-01", "refItems", """
                {"externalId": "T", "names": {"en": null}, "attributes": {"a": null}, "displayOrder": null,
                 "active": null, "unitCategory": null}
                """);

        assertEquals(new Counts(0, 0, 1), kept.countsByList().get("refItems"));
        assertEquals(new Counts(0, 1, 0), cleared.countsByList().get("refItems"));
        RefItem item = refItems.findByCode(TestCodes.unitTypeCode("company")).orElseThrow();
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new RefItemName("会社")), item.names());
        assertEquals(0, item.displayOrder());
        assertEquals(Map.of("b", 2), item.attributes());
        assertTrue(item.active());
        assertEquals(UnitCategory.ORDINARY_UNIT, item.unitCategory());
        assertEquals(List.of("invalid.required kind"), errorFields(applyRows("2026-04-01", "refItems", """
                {"externalId": "T", "kind": null}
                """)));
        assertEquals(List.of("invalid.blank code"), errorFields(applyRows("2026-04-01", "refItems", """
                {"externalId": "T", "code": " "}
                """)));
        assertEquals(List.of("invalid.required names.ja.name"), errorFields(applyRows("2026-04-01", "refItems", """
                {"externalId": "T", "names": {"ja": {"name": null}}}
                """)));
    }

    @Test
    void aRowOfAStoredHierarchyKeepsItsName() {
        applyRows("2026-04-01", "hierarchies", """
                {"externalId": "P", "code": "project", "name": "Project"}
                """);

        assertEquals(new Counts(0, 0, 1), applyRows("2026-04-01", "hierarchies", """
                {"externalId": "P"}
                """).countsByList().get("hierarchies"));
        assertEquals(List.of("invalid.required name"), errorFields(applyRows("2026-04-01", "hierarchies", """
                {"externalId": "P", "name": null}
                """)));
        assertEquals(List.of("invalid.blank name"), errorFields(applyRows("2026-04-01", "hierarchies", """
                {"externalId": "P", "name": ""}
                """)));
        assertEquals(List.of("invalid.required code"), errorFields(applyRows("2026-04-01", "hierarchies", """
                {"externalId": "P", "code": null}
                """)));
    }

    @Test
    void aRowOfAStoredPersonKeepsWhatItLeavesOutAndMergesItsNamesAndAttributes() {
        applyRows("2026-04-01", "people", """
                {"externalId": "P", "username": "nurse", "primaryLanguage": "ja",
                 "names": {"ja": {"name": "山田", "phoneticName": "やまだ"}, "en": {"name": "Yamada"}},
                 "attributes": {"a": 1, "b": 2}}
                """);
        PersonId id = storedPersonId("import", "P");

        ImportReport kept = applyRows("2026-04-01", "people", """
                {"externalId": "P"}
                """);
        ImportReport cleared = applyRows("2026-04-01", "people", """
                {"externalId": "P", "names": {"ja": {"phoneticName": null}, "en": null}, "attributes": {"a": null}}
                """);
        Person afterClear = personStore.findById(id).orElseThrow();
        ImportReport unlinked = applyRows("2026-04-01", "people", """
                {"externalId": "P", "username": null}
                """);

        assertEquals(new Counts(0, 0, 1), kept.countsByList().get("people"));
        assertEquals(new Counts(0, 1, 0), cleared.countsByList().get("people"));
        assertEquals(Localized.ofLanguage(TestIds.languageOf("ja"), new PersonName("山田", null)), afterClear.names());
        assertEquals(Map.of("b", 2), afterClear.attributes());
        assertEquals(userId("user-nurse"), afterClear.userId());
        assertEquals(new Counts(0, 1, 0), unlinked.countsByList().get("people"));
        assertNull(personStore.findById(id).orElseThrow().userId());
        assertEquals(List.of("invalid.blank primaryLanguage"), errorFields(applyRows("2026-04-01", "people", """
                {"externalId": "P", "primaryLanguage": ""}
                """)));
    }

    @Test
    void aRowThatChangesTheUserOfAStoredPersonGivesTheRecordsWhoseReadChanged() {
        applyRows("2026-04-01", "people", """
                {"externalId": "P", "username": "nurse", "primaryLanguage": "ja", "names": {"ja": {"name": "山田"}}}
                """);
        PersonId id = storedPersonId("import", "P");
        List<PropagatedChange> records = List.of(new PropagatedChange(DerivedValue.PERIOD_OF_SERVICE_USER_ID, "e1"));
        personStore.readsOfUser.put(id, records);

        ImportReport renamed = applyRows("2026-04-01", "people", """
                {"externalId": "P", "names": {"ja": {"name": "山田 花子"}}}
                """);
        ImportReport unlinked = applyRows("2026-04-01", "people", """
                {"externalId": "P", "username": null}
                """);

        assertEquals(List.of(List.of()),
                renamed.allWrites().stream().map(ImportReport.Write::propagatedChanges).toList());
        assertEquals(List.of(records),
                unlinked.allWrites().stream().map(ImportReport.Write::propagatedChanges).toList());
    }

    // A person has at most one period of service at one employer on a date. The row that ends the old one may come
    // after the row of the next one.
    @Test
    void aFileEndsTheOldPeriodOfServiceAndStartsTheNextAtTheSameEmployerInAnyOrder() {
        importTwoUnits();
        applyRows("2020-04-01", "periodsOfService", """
                {"externalId": "E1", "username": "nurse"}, {"externalId": "D1", "username": "doctor"}
                """);

        assertEquals(List.of(), errorsOf(applyRows("2026-04-01", "periodsOfService", """
                {"externalId": "E2", "username": "nurse", "validFrom": "2026-04-01"},
                {"externalId": "E1", "validTo": "2026-04-01"}
                """)));
        assertEquals(List.of(), errorsOf(applyRows("2026-04-01", "periodsOfService", """
                {"externalId": "D1", "validTo": "2026-04-01"},
                {"externalId": "D2", "username": "doctor", "validFrom": "2026-04-01"}
                """)));
        ImportReport overlap = applyRows("2027-04-01", "periodsOfService", """
                {"externalId": "E3", "username": "nurse", "validFrom": "2027-04-01"}
                """);
        assertEquals(List.of("periodsOfService[0] period_of_service.overlap"), errorsOf(overlap));
        assertEquals(Map.of("id", storedPeriodOfServiceId("import", "E2").value()),
                overlap.rowErrors().getFirst().error().messageParams());
    }

    // The staff number belongs to the employment, and a stored period of service keeps its employment.
    @Test
    void aRowOfAStoredPeriodOfServiceGivesItsStaffNumberOrNone() {
        importTwoUnits();
        applyRows("2026-04-01", "periodsOfService", """
                {"externalId": "E", "username": "nurse", "staffNumber": "N-1"}
                """);

        assertEquals(new Counts(0, 0, 1), applyRows("2026-05-01", "periodsOfService", """
                {"externalId": "E", "staffNumber": "N-1"}
                """).countsByList().get("periodsOfService"));
        assertEquals(new Counts(0, 0, 1), applyRows("2026-05-01", "periodsOfService", """
                {"externalId": "E"}
                """).countsByList().get("periodsOfService"));
        assertEquals(List.of("periodsOfService[0] import.staff_number_mismatch"), errorsOf(applyRows("2026-05-01",
                "periodsOfService", """
                {"externalId": "E", "staffNumber": "N-2"}
                """)));
        assertEquals(List.of("periodsOfService[0] import.staff_number_mismatch"), errorsOf(applyRows("2026-05-01",
                "periodsOfService", """
                {"externalId": "E", "staffNumber": null}
                """)));
    }

    @Test
    void aRowOfAStoredPeriodOfServiceKeepsWhatItLeavesOutAndClearsWhatIsNull() {
        importTwoUnits();
        createItem(RefKind.EMPLOYMENT_TYPE, "full-time");
        createItem(RefKind.GRADE, "g1");
        createItem(RefKind.LEAVE_REASON, "sick");
        applyRows("2026-04-01", "periodsOfService", """
                {"externalId": "E", "username": "nurse", "employmentType": "full-time", "grade": "g1",
                 "status": "ON_LEAVE", "leaveReason": "sick", "workPercent": 80, "contractEndDate": "2027-03-31",
                 "attributes": {"a": 1, "b": 2}}
                """);
        PeriodOfServiceId id = storedPeriodOfServiceId("import", "E");

        ImportReport kept = applyRows("2026-05-01", "periodsOfService", """
                {"externalId": "E"}
                """);
        ImportReport cleared = applyRows("2026-06-01", "periodsOfService", """
                {"externalId": "E", "grade": null, "workPercent": null, "contractEndDate": null,
                 "attributes": {"a": null}}
                """);
        ImportReport back = applyRows("2026-07-01", "periodsOfService", """
                {"externalId": "E", "status": "ACTIVE"}
                """);

        assertEquals(new Counts(0, 0, 1), kept.countsByList().get("periodsOfService"));
        assertEquals(new Counts(0, 1, 0), cleared.countsByList().get("periodsOfService"));
        PeriodOfServiceView.TermsView june = termsOn(id, "2026-06-01");
        assertEquals(TestCodes.employmentTypeCode("full-time"), june.employmentType());
        assertNull(june.grade());
        assertEquals(TestCodes.leaveReasonCode("sick"), june.leaveReason());
        assertEquals(EmploymentStatus.ON_LEAVE, june.terms().status());
        assertNull(june.terms().workPercent());
        assertNull(june.terms().contractEndDate());
        assertEquals(Map.of("b", 2), june.terms().attributes());
        // A status that is not a leave drops the reason that the row leaves out.
        assertEquals(List.of(), errorsOf(back));
        assertNull(termsOn(id, "2026-07-01").leaveReason());
        assertEquals(List.of("invalid.required validFrom"), errorFields(applyRows("2026-07-01", "periodsOfService", """
                {"externalId": "E", "validFrom": null}
                """)));
        assertEquals(List.of("invalid.required username"), errorFields(applyRows("2026-07-01", "periodsOfService", """
                {"externalId": "E", "username": null}
                """)));
        assertEquals(List.of("invalid.blank grade"), errorFields(applyRows("2026-07-01", "periodsOfService", """
                {"externalId": "E", "grade": ""}
                """)));
        assertEquals(new Counts(0, 0, 1), applyRows("2026-07-01", "periodsOfService", """
                {"externalId": "E", "externalEmployer": null, "continuesPeriodOfServiceId": null}
                """).countsByList().get("periodsOfService"));
    }

    private PeriodOfServiceView.TermsView termsOn(PeriodOfServiceId periodOfServiceId, String date) {
        return periodsOfService.getPeriodOfService(periodOfServiceId).terms().stream()
                .filter(t -> t.terms().period().containsDate(LocalDate.parse(date)))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void aLaterEndKeepsTheEndReasonAndNullRemovesTheEndWithItsReason() {
        importTwoUnits();
        createItem(RefKind.END_REASON, "moved");
        createItem(RefKind.END_REASON, "retired");
        applyRows("2026-04-01", "periodsOfService", """
                {"externalId": "E", "username": "nurse", "validTo": "2027-04-01", "endReason": "moved"}
                """);
        PeriodOfServiceId id = storedPeriodOfServiceId("import", "E");

        ImportReport later = applyRows("2026-04-01", "periodsOfService", """
                {"externalId": "E", "validTo": "2027-05-01"}
                """);
        EndReasonCode reason = periodsOfService.getPeriodOfService(id).endReason();
        ImportReport other = applyRows("2026-04-01", "periodsOfService", """
                {"externalId": "E", "endReason": "retired"}
                """);
        ImportReport removed = applyRows("2026-04-01", "periodsOfService", """
                {"externalId": "E", "validTo": null}
                """);

        assertEquals(new Counts(0, 1, 0), later.countsByList().get("periodsOfService"));
        assertEquals(TestCodes.endReasonCode("moved"), reason);
        assertEquals(new Counts(0, 1, 0), other.countsByList().get("periodsOfService"));
        assertEquals(new Counts(0, 1, 0), removed.countsByList().get("periodsOfService"));
        assertNull(periodOfServiceStore.findById(id).orElseThrow().period().to());
        assertNull(periodsOfService.getPeriodOfService(id).endReason());
    }

    @Test
    void aRowWithAnEndReasonAndNoEndFails() {
        importTwoUnits();
        createItem(RefKind.END_REASON, "moved");
        applyRows("2026-04-01", "periodsOfService", """
                {"externalId": "E", "username": "nurse", "validTo": "2027-04-01", "endReason": "moved"},
                {"externalId": "F", "username": "doctor"}
                """);
        PeriodOfServiceId ended = storedPeriodOfServiceId("import", "E");
        PeriodOfServiceId open = storedPeriodOfServiceId("import", "F");

        ImportReport report = applyRows("2026-04-01", "periodsOfService", """
                {"externalId": "G", "username": "doctor", "validFrom": "2028-04-01", "endReason": "moved"},
                {"externalId": "E", "validTo": null, "endReason": "moved"},
                {"externalId": "F", "endReason": "moved"}
                """);

        assertEquals(List.of("periodsOfService[0] period_of_service.end_reason_without_end",
                "periodsOfService[1] period_of_service.end_reason_without_end",
                "periodsOfService[2] period_of_service.end_reason_without_end"), errorsOf(report));
        assertEquals(Map.of("endReason", "moved"), report.rowErrors().getFirst().error().messageParams());
        assertTrue(externalIdStore.idOf(ExternalIdRow.ResourceKind.PERIOD_OF_SERVICE, "import", "G").isEmpty());
        assertEquals(LocalDate.parse("2027-04-01"), periodOfServiceStore.findById(ended).orElseThrow().period().to());
        assertEquals(TestCodes.endReasonCode("moved"), periodsOfService.getPeriodOfService(ended).endReason());
        assertNull(periodsOfService.getPeriodOfService(open).endReason());
    }

    @Test
    void aRowOfAStoredAssignmentKeepsWhatItLeavesOutAndClearsWhatIsNull() {
        importTwoUnits();
        createItem(RefKind.JOB_TITLE, "chief");
        importPeople(LocalDate.parse("2026-04-01"), List.of(periodOfService("E1", "nurse", null, null, null)), null);
        applyRows("2026-04-01", "assignments", """
                {"externalId": "A", "periodOfServiceExternalId": "E1", "orgUnitExternalId": "W", "jobTitle": "chief",
                 "head": true, "primary": true, "allocationPercent": 50, "displayOrder": 2,
                 "attributes": {"a": 1, "b": 2}}
                """);
        AssignmentId id = storedAssignmentId("import", "A");

        ImportReport kept = applyRows("2026-05-01", "assignments", """
                {"externalId": "A"}
                """);
        ImportReport cleared = applyRows("2026-06-01", "assignments", """
                {"externalId": "A", "jobTitle": null, "head": null, "allocationPercent": null, "displayOrder": null,
                 "attributes": {"a": null}}
                """);
        ImportReport ended = applyRows("2026-06-01", "assignments", """
                {"externalId": "A", "validTo": "2026-09-01"}
                """);
        ImportReport open = applyRows("2026-06-01", "assignments", """
                {"externalId": "A", "validTo": null}
                """);
        ImportReport again = applyRows("2026-06-01", "assignments", """
                {"externalId": "A", "validTo": null}
                """);

        assertEquals(new Counts(0, 0, 1), kept.countsByList().get("assignments"));
        assertEquals(new Counts(0, 1, 0), cleared.countsByList().get("assignments"));
        AssignmentView.Row june = assignments.getAssignment(id).rows().getLast();
        assertNull(june.jobTitle());
        assertFalse(june.row().head());
        assertTrue(june.row().primary());
        assertNull(june.row().allocationPercent());
        assertEquals(0, june.row().displayOrder());
        assertEquals(Map.of("b", 2), june.row().attributes());
        assertEquals(new Counts(0, 1, 0), ended.countsByList().get("assignments"));
        assertEquals(new Counts(0, 1, 0), open.countsByList().get("assignments"));
        assertEquals(new Counts(0, 0, 1), again.countsByList().get("assignments"));
        assertNull(assignments.getAssignment(id).period().to());
        assertEquals(List.of("invalid.required orgUnitExternalId"),
                errorFields(applyRows("2026-06-01", "assignments", """
                {"externalId": "A", "orgUnitExternalId": null}
                """)));
        assertEquals(List.of("invalid.required validFrom"), errorFields(applyRows("2026-06-01", "assignments", """
                {"externalId": "A", "validFrom": null}
                """)));
        assertEquals(List.of("invalid.blank occupation"), errorFields(applyRows("2026-06-01", "assignments", """
                {"externalId": "A", "occupation": ""}
                """)));
    }

    @Test
    void aRowOfAStoredLineKeepsItsEndUnlessItGivesNull() {
        importTwoUnits();
        importPeople(LocalDate.parse("2026-04-01"), List.of(periodOfService("E1", "nurse", null, null, null)),
                List.of(assignmentRow("A1", "E1", "W", true, null)));
        service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withPeople(List.of(ImportRows.personRow().withExternalId("P3").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(japaneseNames("Chief"))).toRow()))
                .toDocument());
        applyRows("2026-04-01", "reportingLines", """
                {"externalId": "L1", "assignmentExternalId": "A1", "managerPersonExternalId": "P3", "kind": "DOTTED",
                 "validTo": "2026-10-01"},
                {"externalId": "L2", "assignmentExternalId": "A1", "managerUsername": "doctor"}
                """);

        assertEquals(new Counts(0, 0, 2), applyRows("2026-05-01", "reportingLines", """
                {"externalId": "L1"},
                {"externalId": "L2", "validTo": null}
                """).countsByList().get("reportingLines"));
        assertEquals(new Counts(0, 1, 0), applyRows("2026-05-01", "reportingLines", """
                {"externalId": "L1", "validTo": null}
                """).countsByList().get("reportingLines"));
        assertEquals(List.of("DOTTED null", "SOLID null"), lineStore.lines.stream()
                .map(line -> line.kind() + " " + line.period().to()).sorted().toList());
        assertEquals(List.of("import.value_fixed kind"), errorFields(applyRows("2026-05-01", "reportingLines", """
                {"externalId": "L1", "kind": null}
                """)));
        assertEquals(List.of("invalid.required managerPersonExternalId"), errorFields(applyRows("2026-05-01",
                "reportingLines", """
                {"externalId": "L1", "managerPersonExternalId": null}
                """)));
        assertEquals(List.of("invalid.required assignmentExternalId"), errorFields(applyRows("2026-05-01",
                "reportingLines", """
                {"externalId": "L1", "assignmentId": null}
                """)));
        assertEquals(List.of("invalid.blank kind"), errorFields(applyRows("2026-05-01", "reportingLines", """
                {"externalId": "L2", "kind": ""}
                """)));
    }

    @Test
    void aRowOfAStoredRoleKeepsItsEndUnlessItGivesNull() {
        importTwoUnits();
        importPeople(LocalDate.parse("2026-04-01"), List.of(periodOfService("E1", "nurse", null, null, null)), null);
        createItem(RefKind.UNIT_ROLE, "approver");
        applyRows("2026-04-01", "unitRoles", """
                {"externalId": "R1", "periodOfServiceExternalId": "E1", "orgUnitExternalId": "H", "role": "approver",
                 "includesDescendants": true, "validTo": "2026-10-01"},
                {"externalId": "R2", "periodOfServiceExternalId": "E1", "orgUnitExternalId": "W", "role": "approver"}
                """);

        assertEquals(new Counts(0, 0, 2), applyRows("2026-05-01", "unitRoles", """
                {"externalId": "R1"},
                {"externalId": "R2", "validTo": null}
                """).countsByList().get("unitRoles"));
        assertEquals(new Counts(0, 1, 0), applyRows("2026-05-01", "unitRoles", """
                {"externalId": "R1", "validTo": null}
                """).countsByList().get("unitRoles"));
        assertEquals(List.of("false null", "true null"), roleStore.roles.stream()
                .map(role -> role.includesDescendants() + " " + role.period().to()).sorted().toList());
        assertEquals(List.of("import.value_fixed includesDescendants"),
                errorFields(applyRows("2026-05-01", "unitRoles", """
                {"externalId": "R1", "includesDescendants": null}
                """)));
        assertEquals(List.of("invalid.required role"), errorFields(applyRows("2026-05-01", "unitRoles", """
                {"externalId": "R1", "role": null}
                """)));
        assertEquals(List.of("invalid.required periodOfServiceExternalId"),
                errorFields(applyRows("2026-05-01", "unitRoles", """
                {"externalId": "R1", "periodOfServiceExternalId": null}
                """)));
        assertEquals(List.of("invalid.required orgUnitExternalId"), errorFields(applyRows("2026-05-01", "unitRoles", """
                {"externalId": "R1", "orgUnitId": null}
                """)));
        assertEquals(List.of("invalid.blank role"), errorFields(applyRows("2026-05-01", "unitRoles", """
                {"externalId": "R2", "role": ""}
                """)));
    }

    @Test
    void aRowOfAStoredQualificationKeepsWhatItLeavesOutAndClearsWhatIsNull() {
        createItem(RefKind.QUALIFICATION, "license");
        service.applyDocument(ImportRows.documentOn(LocalDate.parse("2026-04-01"))
                .withPeople(List.of(ImportRows.personRow().withExternalId("P1").withPrimaryLanguage("ja")
                        .withNames(LanguageTags.keysAsText(japaneseNames("Ann"))).toRow()))
                .toDocument());
        applyRows("2026-04-01", "qualifications", """
                {"externalId": "Q1", "personExternalId": "P1", "kind": "license", "number": "123",
                 "validFrom": "2020-04-01", "validTo": "2030-04-01", "attributes": {"a": 1, "b": 2}}
                """);
        QualificationId id = storedQualificationId("import", "Q1");

        ImportReport kept = applyRows("2026-04-01", "qualifications", """
                {"externalId": "Q1"}
                """);
        ImportReport cleared = applyRows("2026-04-01", "qualifications", """
                {"externalId": "Q1", "number": null, "validTo": null, "attributes": {"a": null}}
                """);

        assertEquals(new Counts(0, 0, 1), kept.countsByList().get("qualifications"));
        assertEquals(new Counts(0, 1, 0), cleared.countsByList().get("qualifications"));
        Qualification q = qualificationStore.findById(id).orElseThrow();
        assertNull(q.number());
        assertNull(q.period().to());
        assertEquals("2020-04-01", q.period().from().toString());
        assertEquals(Map.of("b", 2), q.attributes());
        assertEquals(List.of("invalid.required validFrom"), errorFields(applyRows("2026-04-01", "qualifications", """
                {"externalId": "Q1", "validFrom": null}
                """)));
        assertEquals(List.of("invalid.required personExternalId"),
                errorFields(applyRows("2026-04-01", "qualifications", """
                {"externalId": "Q1", "personExternalId": null}
                """)));
        assertEquals(List.of("invalid.blank number"), errorFields(applyRows("2026-04-01", "qualifications", """
                {"externalId": "Q1", "number": ""}
                """)));
    }

    @Test
    void aRowOfAStoredChangeOrderKeepsWhatItLeavesOutAndClearsWhatIsNull() {
        applyRows("2026-04-01", "changeOrders", """
                {"externalId": "O1", "number": "2026-01", "title": "異動", "note": "memo", "orderDate": "2026-03-01",
                 "effectiveDate": "2026-04-01", "approverUsername": "doctor", "externalReference": "wf-1"}
                """);

        ImportReport kept = applyRows("2026-05-01", "changeOrders", """
                {"externalId": "O1"}
                """);
        ImportReport cleared = applyRows("2026-05-01", "changeOrders", """
                {"externalId": "O1", "note": null, "approverUsername": null, "effectiveDate": null}
                """);

        assertEquals(new Counts(0, 0, 1), kept.countsByList().get("changeOrders"));
        assertEquals(new Counts(0, 1, 0), cleared.countsByList().get("changeOrders"));
        ChangeOrder order = orderStore.findByNumber("2026-01").orElseThrow();
        assertNull(order.note());
        assertNull(order.approverUserId());
        assertEquals("2026-05-01", order.effectiveDate().toString());
        assertEquals("2026-03-01", order.orderDate().toString());
        assertEquals("wf-1", order.externalReference());
        assertEquals(List.of("invalid.required title"), errorFields(applyRows("2026-05-01", "changeOrders", """
                {"externalId": "O1", "title": null}
                """)));
        assertEquals(List.of("invalid.blank note"), errorFields(applyRows("2026-05-01", "changeOrders", """
                {"externalId": "O1", "note": " "}
                """)));
    }

    @Test
    void aChangeOrderCanBeForAnOrgUnitOfTheSameDocument() {
        ImportReport created = service.applyDocument(ImportRows.readJson(ImportDocument.class, """
                {"effectiveDate": "2026-04-01",
                 "changeOrders": [{"externalId": "O1", "number": "2026-01", "title": "異動", "orgUnitExternalId": "U1"}],
                 "orgUnits": [{"externalId": "U1", "primaryLanguage": "ja", "names": {"ja": {"name": "本院"}}}]}
                """));
        assertEquals(List.of(), errorsOf(created));
        OrgUnitId unit = new OrgUnitId(storedId(ExternalIdRow.ResourceKind.ORG_UNIT, "import", "U1"));
        assertEquals(unit, orderStore.findByNumber("2026-01").orElseThrow().orgUnitId());

        assertEquals(new Counts(0, 0, 1), orderCounts("{\"externalId\": \"O1\"}"));
        assertEquals(new Counts(0, 0, 1), orderCounts("{\"externalId\": \"O1\", \"orgUnitId\": \"" + unit + "\"}"));
        assertEquals(new Counts(0, 1, 0), orderCounts("{\"externalId\": \"O1\", \"orgUnitId\": null}"));
        assertNull(orderStore.findByNumber("2026-01").orElseThrow().orgUnitId());
        assertEquals(new Counts(0, 1, 0), orderCounts("{\"externalId\": \"O1\", \"orgUnitExternalId\": \"U1\"}"));
        assertEquals(new Counts(0, 1, 0), orderCounts("{\"externalId\": \"O1\", \"orgUnitExternalId\": null}"));

        assertEquals(List.of("changeOrders[0] import.org_unit_unknown", "changeOrders[1] import.org_unit_twice",
                "changeOrders[2] change_order.org_unit_unknown"), errorsOf(applyRows("2026-04-01", "changeOrders", """
                {"externalId": "O2", "title": "X", "orgUnitExternalId": "U9"},
                {"externalId": "O3", "title": "X", "orgUnitExternalId": "U1", "orgUnitId": "%s"},
                {"externalId": "O4", "title": "X", "orgUnitId": "%s"}
                """.formatted(unit, idNamed("nowhere", OrgUnitId::new)))));
    }

    private Counts orderCounts(String row) {
        return applyRows("2026-04-01", "changeOrders", row).countsByList().get("changeOrders");
    }

    // A document of the system "hr".
    private ImportReport fromHr(String lists) {
        return service.applyDocument(ImportRows.readJson(ImportDocument.class,
                "{\"effectiveDate\": \"2026-04-01\", \"source\": \"hr\", " + lists + "}"));
    }

    private void importRecordsOfHr() {
        refItems.insertItem(new RefItem(itemId("approver-id"), TestIds.refKindCode(RefKind.UNIT_ROLE.name()),
                TestIds.anyRefItemCode("approver"), ItemNames.localizedEnglish("承認者"), 0, Map.of(), true, false, null,
                1,
                null, null));
        refItems.insertItem(new RefItem(itemId("license-id"), TestIds.refKindCode(RefKind.QUALIFICATION.name()),
                TestIds.anyRefItemCode("license"), ItemNames.localizedEnglish("免許"), 0, Map.of(), true, false, null, 1,
                null, null));
        assertEquals(List.of(), errorsOf(fromHr("""
                "hierarchies": [{"externalId": "X", "code": "project", "name": "Project"}],
                "orgUnits": [{"externalId": "H", "primaryLanguage": "ja", "names": {"ja": {"name": "病院"}}},
                  {"externalId": "W", "parentExternalId": "H", "primaryLanguage": "ja",
                   "names": {"ja": {"name": "病棟"}}},
                  {"externalId": "O", "primaryLanguage": "ja", "names": {"ja": {"name": "旧病棟"}}}],
                "people": [{"externalId": "P1", "primaryLanguage": "ja", "names": {"ja": {"name": "山田"}}},
                  {"externalId": "P2", "primaryLanguage": "ja", "names": {"ja": {"name": "佐藤"}}}],
                "periodsOfService": [{"externalId": "E1", "personExternalId": "P1"}],
                "assignments": [{"externalId": "A1", "periodOfServiceExternalId": "E1", "orgUnitExternalId": "W",
                  "primary": true}],
                "qualifications": [{"externalId": "Q1", "personExternalId": "P1", "kind": "license"}],
                "unitRoles": [{"externalId": "R1", "periodOfServiceExternalId": "E1", "orgUnitExternalId": "H",
                  "role": "approver"}],
                "reportingLines": [{"externalId": "L1", "assignmentExternalId": "A1",
                  "managerPersonExternalId": "P2"}]
                """)));
    }

    // The systems that one row asks the caller for.
    private List<String> sourcesAskedFor(String list, String row) {
        askedSources.clear();
        assertEquals(List.of(), errorsOf(fromHr("\"" + list + "\": [" + row + "]")), list);
        return List.copyOf(askedSources);
    }

    @Test
    void aRowThatFindsItsThingByAnIdOfASystemAsksForTheSystem() {
        importRecordsOfHr();

        assertEquals(Set.of("hr"), Set.copyOf(askedSources));
        for (String list : List.of("hierarchies", "orgUnits", "people", "periodsOfService", "assignments",
                "qualifications", "unitRoles", "reportingLines")) {
            String externalId = Map.of("hierarchies", "X", "orgUnits", "W", "people", "P1", "periodsOfService", "E1",
                    "assignments", "A1", "qualifications", "Q1", "unitRoles", "R1", "reportingLines", "L1").get(list);
            assertEquals(List.of("hr"), sourcesAskedFor(list, "{\"externalId\": \"" + externalId + "\"}"), list);
        }
        // A row takes the system of the document unless it gives one.
        assertEquals(List.of("sheet", "sheet"), sourcesAskedFor("hierarchies",
                "{\"source\": \"sheet\", \"externalId\": \"Y\", \"code\": \"matrix\", \"name\": \"Matrix\"}"));
    }

    @Test
    void aRowWithTheIdOfItsThingAsksForNoSystem() {
        importRecordsOfHr();
        OrgUnitId hospital = storedUnitId("hr", "H");
        OrgUnitId ward = storedUnitId("hr", "W");
        PersonId taro = storedPersonId("hr", "P1");
        PersonId hanako = storedPersonId("hr", "P2");
        PeriodOfServiceId periodOfService = storedPeriodOfServiceId("hr", "E1");
        AssignmentId assignment = storedAssignmentId("hr", "A1");
        askedSources.clear();

        // The document names no system, so a row has "import" unless it gives the stored one.
        ImportReport report = service.applyDocument(ImportRows.readJson(ImportDocument.class, """
                {"effectiveDate": "2026-04-01",
                 "hierarchies": [{"id": "%s", "source": "hr", "externalId": "X", "name": "Projects"}],
                 "orgUnits": [{"id": "%s", "source": "hr", "externalId": "W", "parentId": "%s",
                   "names": {"ja": {"name": "新病棟"}}}],
                 "orgUnitParents": [{"hierarchy": "default", "orgUnitId": "%s", "parentId": "%s"}],
                 "people": [{"id": "%s", "names": {"ja": {"name": "山田 太郎"}}},
                   {"id": "%s", "source": "hr", "externalId": "P2", "names": {"ja": {"name": "佐藤 花子"}}}],
                 "periodsOfService": [{"id": "%s", "source": "hr", "externalId": "E1", "personId": "%s"}],
                 "assignments": [{"id": "%s", "periodOfServiceId": "%s", "orgUnitId": "%s"}],
                 "qualifications": [{"id": "%s", "source": "hr", "externalId": "Q1", "personId": "%s"}],
                 "unitRoles": [{"id": "%s", "source": "hr", "externalId": "R1", "periodOfServiceId": "%s",
                   "orgUnitId": "%s"}],
                 "reportingLines": [{"id": "%s", "assignmentId": "%s", "managerPersonId": "%s"}],
                 "externalIds": [{"resourceType": "PERSON", "resourceId": "%s", "source": "hr",
                   "externalId": "P1"},
                   {"resourceType": "PERSON", "resourceId": "%s", "source": "payroll", "externalId": null},
                   {"resourceType": "PERSON", "resourceId": "%s", "source": "sheet"}]}
                """.formatted(storedId(ExternalIdRow.ResourceKind.HIERARCHY, "hr", "X"), ward, hospital, ward, hospital,
                taro, hanako, periodOfService, taro, assignment, periodOfService, ward,
                storedId(ExternalIdRow.ResourceKind.QUALIFICATION, "hr", "Q1"), taro,
                storedId(ExternalIdRow.ResourceKind.UNIT_ROLE, "hr", "R1"), periodOfService, hospital,
                storedId(ExternalIdRow.ResourceKind.REPORTING_LINE, "hr", "L1"), assignment, hanako, taro, taro,
                taro)));

        assertEquals(List.of(), errorsOf(report));
        assertEquals(new Counts(0, 2, 0), report.countsByList().get("people"));
        assertEquals(List.of(), askedSources);
    }

    @Test
    void aRowThatNamesAnotherThingByAnIdOfASystemAsksForTheSystem() {
        importRecordsOfHr();
        OrgUnitId hospital = storedUnitId("hr", "H");
        OrgUnitId ward = storedUnitId("hr", "W");

        assertEquals(List.of("hr"),
                sourcesAskedFor("orgUnits", "{\"id\": \"" + ward + "\", \"parentExternalId\": \"H\"}"));
        assertEquals(Set.of("hr"), Set.copyOf(sourcesAskedFor("orgUnits", "{\"id\": \""
                + storedUnitId("hr", "O")
                + "\", \"validTo\": \"2026-10-01\", \"successorExternalIds\": [\"W\"]}")));
        assertEquals(List.of("hr"), sourcesAskedFor("orgUnitParents",
                "{\"hierarchy\": \"default\", \"orgUnitId\": \"" + ward + "\", \"parentExternalId\": \"H\"}"));
        assertEquals(List.of("hr"), sourcesAskedFor("orgUnitParents",
                "{\"hierarchy\": \"default\", \"orgUnitExternalId\": \"W\", \"parentId\": \"" + hospital + "\"}"));
        assertEquals(List.of("hr"), sourcesAskedFor("periodsOfService", "{\"id\": \""
                + storedPeriodOfServiceId("hr", "E1")
                + "\", \"personExternalId\": \"P1\"}"));
        assertEquals(List.of("hr", "hr", "hr"), sourcesAskedFor("periodsOfService",
                "{\"externalId\": \"E2\", \"personExternalId\": \"P2\", \"employerExternalId\": \"H\"}"));
        assertEquals(List.of("hr", "hr"), sourcesAskedFor("assignments", "{\"id\": \""
                + storedAssignmentId("hr", "A1")
                + "\", \"periodOfServiceExternalId\": \"E1\", \"orgUnitExternalId\": \"W\"}"));
        assertEquals(List.of("hr"), sourcesAskedFor("qualifications", "{\"id\": \""
                + storedId(ExternalIdRow.ResourceKind.QUALIFICATION, "hr", "Q1")
                + "\", \"personExternalId\": \"P1\"}"));
        assertEquals(List.of("hr", "hr"), sourcesAskedFor("unitRoles", "{\"id\": \""
                + storedId(ExternalIdRow.ResourceKind.UNIT_ROLE, "hr", "R1")
                + "\", \"periodOfServiceExternalId\": \"E1\", \"orgUnitExternalId\": \"H\"}"));
        assertEquals(List.of("hr", "hr"), sourcesAskedFor("reportingLines", "{\"id\": \""
                + storedId(ExternalIdRow.ResourceKind.REPORTING_LINE, "hr", "L1")
                + "\", \"assignmentExternalId\": \"A1\", \"managerPersonExternalId\": \"P2\"}"));
    }

    @Test
    void aRowOfTheIdsOfOtherSystemsAsksForTheSystemWhoseIdItGivesChangesOrRemoves() {
        importRecordsOfHr();
        String taro = "{\"resourceType\": \"PERSON\", \"resourceId\": \""
                + storedPersonId("hr", "P1")
                + "\", \"source\": \"payroll\", \"externalId\": ";

        assertEquals(List.of("payroll"), sourcesAskedFor("externalIds", taro + "\"X-1\"}"));
        assertEquals(List.of(), sourcesAskedFor("externalIds", taro + "\"X-1\"}"));
        assertEquals(List.of("payroll"), sourcesAskedFor("externalIds", taro + "\"X-2\"}"));
        assertEquals(List.of("payroll"), sourcesAskedFor("externalIds", taro + "null}"));
        assertEquals(List.of(), sourcesAskedFor("externalIds", taro + "null}"));
    }

    @Test
    void aSystemThatTheCallerMayNotWriteForStopsTheImportAndIsNoErrorOfARow() {
        importRecordsOfHr();
        deniedSources.add("hr");

        assertEquals("hr", assertThrows(IllegalStateException.class, () -> fromHr("""
                "people": [{"source": "sheet", "externalId": "P8", "primaryLanguage": "ja",
                  "names": {"ja": {"name": "高橋"}}},
                  {"externalId": "P9", "primaryLanguage": "ja", "names": {"ja": {"name": "田中"}}}]
                """)).getMessage());
        assertEquals("hr", assertThrows(IllegalStateException.class, () -> fromHr("""
                "orgUnits": [{"id": "%s", "parentExternalId": "H"}]
                """.formatted(storedUnitId("hr", "W")))).getMessage());
        assertEquals("hr", assertThrows(IllegalStateException.class, () -> fromHr("""
                "externalIds": [{"resourceType": "PERSON", "resourceId": "%s", "externalId": "P-NEW"}]
                """.formatted(storedPersonId("hr", "P1")))).getMessage());
    }

    @Test
    void aRowNamesAStoredIdOnlyInTheFormThatAWriteTakes() {
        LocalDate day = LocalDate.of(2026, 4, 1);
        importUnits(day, unitRow("P-1", "親", null));

        ImportReport tooLong = importUnits(day, unitRow("C-1", "子", "x".repeat(256)));

        assertEquals(List.of("orgUnits[0] external_id.bad_value"), errorsOf(tooLong));
        assertEquals("parentExternalId", tooLong.rowErrors().getFirst().error().messageParams().get("field"));
    }
}
