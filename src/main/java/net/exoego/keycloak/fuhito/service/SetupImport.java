package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

import net.exoego.keycloak.fuhito.domain.AnyRefItemCode;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition.Target;
import net.exoego.keycloak.fuhito.domain.AttributeDefinitionId;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.RefKindCode;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import net.exoego.keycloak.fuhito.service.ImportReport.Outcome;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * The kinds of reference data, the definitions of attributes, the reference items, and the hierarchies of one
 * document. A row names its stored thing by ID or by its ID in the system of the row. A code is a value, which never
 * changes.
 */
final class SetupImport {

    private static final String REF_ITEMS = "refItems";
    private static final String REF_KINDS = "refKinds";
    private static final String ATTRIBUTE_DEFINITIONS = "attributeDefinitions";
    private static final String HIERARCHIES = "hierarchies";

    private final ImportService.Setup setup;
    private final RefItemService refItemService;
    private final RefItemStore refItems;
    private final ExternalIdService externalIds;
    private final LocalDate effectiveDate;
    private final SourceSystem defaultSource;
    private final ImportReport report;
    private final Runnable rowDone;

    SetupImport(ImportService.Setup setup, RefItemService refItemService, RefItemStore refItems, ImportRun run) {
        this.rowDone = run.rowDone();
        this.setup = setup;
        this.refItemService = refItemService;
        this.refItems = refItems;
        this.externalIds = run.externalIds();
        this.effectiveDate = run.effectiveDate();
        this.defaultSource = run.defaultSource();
        this.report = run.report();
    }

    void applyRefKinds(List<ImportRefKindRow> rows) {
        ImportMatch<RefKindId> match = new ImportMatch<>(externalIds, IdKind.REF_KIND);
        applyEach(REF_KINDS, rows, row -> applyRefKind(row, match));
    }

    void applyAttributeDefinitions(List<ImportAttributeDefinitionRow> rows) {
        ImportMatch<AttributeDefinitionId> match = new ImportMatch<>(externalIds, IdKind.ATTRIBUTE_DEFINITION);
        applyEach(ATTRIBUTE_DEFINITIONS, rows, row -> applyAttributeDefinition(row, match));
    }

    void applyRefItems(List<ImportRefItemRow> rows) {
        ImportMatch<RefItemId> match = new ImportMatch<>(externalIds, IdKind.REF_ITEM);
        AttributeRules rules = refItemService.attributeRules().rememberingReads();
        applyEach(REF_ITEMS, rows, row -> applyRefItem(row, match, rules));
    }

    void applyHierarchies(List<ImportHierarchyRow> rows) {
        ImportMatch<HierarchyId> match = new ImportMatch<>(externalIds, IdKind.HIERARCHY);
        applyEach(HIERARCHIES, rows, row -> applyHierarchy(row, match));
    }

    private <R extends Record> void applyEach(String list, List<R> rows, Function<R, Outcome> apply) {
        report.startList(list);
        for (int i = 0; i < rows.size(); i++) {
            try {
                report.countRow(list, apply.apply(EmptyValues.checkedRow(rows.get(i))));
            } catch (FuhitoException e) {
                report.addError(list, i, e);
            }
            rowDone.run();
        }
    }

    private SourceSystem checkedSource(String source) {
        return source == null ? defaultSource : SourceSystem.ofField("source", source);
    }

    private Outcome applyRefKind(ImportRefKindRow row, ImportMatch<RefKindId> match) {
        RealmKindService kinds = setup.kinds();
        SourceSystem source = checkedSource(row.source());
        Optional<RefKindId> stored = match.findStored(source, row.id(),
                ExternalId.ofOptionalField("externalId", row.externalId()), id -> kinds.codeOf(id).isPresent());
        if (stored.isEmpty()) {
            Map<Locale, RefKindName> names = Merged.mergeNames(row, row.names(), null, Merged.KIND_NAMES);
            report.addWrite(new RefKindWrite(true,
                    match.createWithId(source, ExternalId.ofOptionalField("externalId", row.externalId()),
                    () -> kinds.createKind(RefKindCode.ofField("code", row.code()),
                            LanguageTags.ofOptionalField("primaryLanguage", row.primaryLanguage()), names),
                    view -> view.id())));
            return Outcome.CREATED;
        }
        RefKindId id = stored.get();
        ImportMatch.checkSource(id, null, row.source(), row.externalId());
        RefKindCode code = ImportMatch.checkFixed(row, id, "code", kinds.codeOf(stored.get()).orElseThrow(),
                RefKindCode.ofOptionalField("code", row.code()));
        Localized<RefKindName> before = kinds.getKind(code).names();
        Locale primaryLanguage = row.givenOr("primaryLanguage",
                LanguageTags.ofOptionalField("primaryLanguage", row.primaryLanguage()), before.primaryLanguage());
        Map<Locale, RefKindName> names = Merged.mergeNames(row, row.names(), before.byLanguage(), Merged.KIND_NAMES);
        if (RefKindName.checkedNames(primaryLanguage, names).equals(before)) {
            return Outcome.UNCHANGED;
        }
        report.addWrite(new RefKindWrite(false, kinds.renameKind(code, primaryLanguage, names)));
        return Outcome.CHANGED;
    }

    private Outcome applyAttributeDefinition(ImportAttributeDefinitionRow row,
            ImportMatch<AttributeDefinitionId> match) {
        AttributeDefinitionService definitions = setup.definitions();
        SourceSystem source = checkedSource(row.source());
        Optional<AttributeDefinitionId> stored = match.findStored(source, row.id(),
                ExternalId.ofOptionalField("externalId", row.externalId()),
                id -> definitions.findDefinition(id).isPresent());
        if (stored.isEmpty()) {
            AttributeDefinitionService.Written written = match.createWithId(source,
                    ExternalId.ofOptionalField("externalId", row.externalId()),
                    () -> definitions.createDefinition(NewAttributeDefinition
                            .ofTarget(AttributeDefinition.targetOf(row.target()), row.name(),
                                    AttributeDefinition.typeOf(row.type()))
                            .withRefKind(RefKindCode.ofOptionalField("refKind", row.refKind()))
                            .withMultiple(row.multiple())
                            .withRequired(row.required())
                            .withFillValue(row.fillValue())),
                    each -> each.definition().id());
            report.addWrite(new AttributeDefinitionWrite(true, written.definition()));
            written.values().forEach(report::addWrite);
            return Outcome.CREATED;
        }
        AttributeDefinition before = definitions.getDefinition(stored.get());
        AttributeDefinitionId id = before.id();
        ImportMatch.checkSource(id, null, row.source(), row.externalId());
        ImportMatch.checkFixed(row, id, "target", before.target().name(), row.target());
        ImportMatch.checkFixed(row, id, "name", before.name(), row.name());
        ImportMatch.checkFixed(row, id, "type", before.type().name(), row.type());
        // A definition with no kind or with no list has null, so a row that clears one of these may give the stored
        // value.
        checkFixed(id, "refKind", before.refKind(),
                row.givenOr("refKind", RefKindCode.ofOptionalField("refKind", row.refKind()), before.refKind()));
        checkFixed(id, "multiple", before.multiple(),
                Boolean.TRUE.equals(row.givenOr("multiple", row.multiple(), before.multiple())));
        boolean required = Boolean.TRUE.equals(row.givenOr("required", row.required(), before.required()));
        if (before.required() == required) {
            definitions.fillValue(before, row.fillValue());
            return Outcome.UNCHANGED;
        }
        AttributeDefinitionService.Written written = definitions.replaceDefinition(before.id(), null, null, null,
                required, row.fillValue());
        report.addWrite(new AttributeDefinitionWrite(false, written.definition()));
        written.values().forEach(report::addWrite);
        return Outcome.CHANGED;
    }

    private static void checkFixed(ExtensionId id, String field, Object stored, Object given) {
        if (!Objects.equals(stored, given)) {
            throw FuhitoException.dataConflict("import.value_fixed", Map.of("id", id, "field", field));
        }
    }

    private Outcome applyHierarchy(ImportHierarchyRow row, ImportMatch<HierarchyId> match) {
        HierarchyService hierarchies = setup.hierarchies();
        SourceSystem source = checkedSource(row.source());
        Optional<HierarchyId> stored = match.findStored(source, row.id(),
                ExternalId.ofOptionalField("externalId", row.externalId()), id -> hierarchies.findById(id).isPresent());
        if (stored.isEmpty()) {
            report.addWrite(new HierarchyWrite(true,
                    match.createWithId(source, ExternalId.ofOptionalField("externalId", row.externalId()),
                    () -> hierarchies.createHierarchy(HierarchyCode.ofField("code", row.code()), row.name()),
                    created -> created.id())));
            return Outcome.CREATED;
        }
        Hierarchy before = hierarchies.getHierarchy(stored.get());
        ImportMatch.checkSource(before.id(), null, row.source(), row.externalId());
        ImportMatch.checkFixed(row, before.id(), "code", before.code(),
                HierarchyCode.ofOptionalField("code", row.code()));
        String name = row.givenOr("name", row.name(), before.name());
        if (Checks.requiredName("name", name).equals(before.name())) {
            return Outcome.UNCHANGED;
        }
        report.addWrite(new HierarchyWrite(false, hierarchies.renameHierarchy(before.id(), name)));
        return Outcome.CHANGED;
    }

    // A row compares with the names of its date, so the same row on the same date changes nothing. Rows of one item
    // with other dates give the names of each date. A mark that the row clears is off.
    private Outcome applyRefItem(ImportRefItemRow row, ImportMatch<RefItemId> match, AttributeRules rules) {
        SourceSystem source = checkedSource(row.source());
        LocalDate date = row.validFrom() == null ? effectiveDate : row.validFrom();
        Optional<RefItemId> stored = match.findStored(source, row.id(),
                ExternalId.ofOptionalField("externalId", row.externalId()), date.toString(),
                id -> refItems.findById(id).isPresent());
        if (stored.isEmpty()) {
            RefItemService.Marks marks = new RefItemService.Marks(
                    Checks.optionalEnum("unitCategory", UnitCategory.class, row.unitCategory(), null),
                    row.actingHead());
            Map<Locale, RefItemName> names = Merged.mergeNames(row, row.names(), null, Merged.ITEM_NAMES);
            RefItem item = match.createWithId(source, ExternalId.ofOptionalField("externalId", row.externalId()),
                    () -> refItemService.createItem(RefKindCode.ofField("kind", row.kind()),
                            AnyRefItemCode.ofOptionalField("code", row.code()),
                            new RefItemValues(
                                    LanguageTags.ofOptionalField("primaryLanguage", row.primaryLanguage()), names,
                                    row.displayOrder(),
                                    Merged.mergeAttributes(row, row.attributes(), null, rules, Target.REF_ITEM)),
                            marks, !Boolean.FALSE.equals(row.active()), row.validFrom()),
                    created -> created.id());
            report.addWrite(new RefItemWrite(true, item));
            return Outcome.CREATED;
        }
        RefItem before = refItems.findById(stored.get(), date).orElseThrow();
        ImportMatch.checkSource(before.id(), null, row.source(), row.externalId());
        ImportMatch.checkFixed(row, before.id(), "kind", before.kind(),
                RefKindCode.ofOptionalField("kind", row.kind()));
        ImportMatch.checkFixed(row, before.id(), "code", before.code(),
                AnyRefItemCode.ofOptionalField("code", row.code()));
        Locale primaryLanguage = row.givenOr("primaryLanguage",
                LanguageTags.ofOptionalField("primaryLanguage", row.primaryLanguage()),
                before.names().primaryLanguage());
        Map<Locale, RefItemName> names = Merged.mergeNames(row, row.names(), before.names().byLanguage(),
                Merged.ITEM_NAMES);
        Integer displayOrder = row.givenOr("displayOrder", row.displayOrder(), before.displayOrder());
        Map<String, Object> attributes = Merged.mergeAttributes(row, row.attributes(), before.attributes(), rules,
                Target.REF_ITEM);
        Boolean active = row.givenOr("active", row.active(), before.active());
        UnitCategory unitCategory = row.givenOr("unitCategory",
                Checks.optionalEnum("unitCategory", UnitCategory.class, row.unitCategory(), null),
                before.unitCategory());
        if (unitCategory == null && before.kind().isCodeOf(RefKind.UNIT_TYPE)) {
            unitCategory = UnitCategory.ORDINARY_UNIT;
        }
        RefItem wanted = new RefItem(before.id(), before.kind(), before.code(),
                RefItemName.checkedNames(primaryLanguage, names), displayOrder == null ? 0 : displayOrder, attributes,
                active == null || active,
                Boolean.TRUE.equals(row.givenOr("actingHead", row.actingHead(), before.actingHead())),
                unitCategory, before.version(),
                before.validFrom(), before.validTo());
        if (wanted.equals(before)) {
            return Outcome.UNCHANGED;
        }
        RefItem item = refItemService.updateItem(before.id(),
                new RefItemValues(primaryLanguage, names, displayOrder, attributes), active,
                new RefItemService.Marks(unitCategory, wanted.actingHead()), date);
        report.addWrite(new RefItemWrite(false, item));
        return Outcome.CHANGED;
    }
}
