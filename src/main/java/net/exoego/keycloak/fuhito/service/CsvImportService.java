package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.AttributeDefinitionId;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.Csv;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.AnyResourceId;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * Turns one CSV file into an import document and applies it. A cell is read as it is, with the spaces around it.
 * An empty cell is a key that a JSON row leaves out, so it keeps the stored value. The cell {@code #CLEAR} is null,
 * which removes it.
 */
public class CsvImportService {

    /**
     * The cell that removes a stored value.
     */
    public static final String CLEAR = "#CLEAR";

    /**
     * What a CSV import did, with the line of each bad row.
     *
     * @param report the counts and the writes
     * @param errors the rows that could not be applied
     */
    public record Result(ImportReport report, List<LineError> errors) {
    }

    /**
     * A row that could not be applied.
     *
     * @param list the name of the list
     * @param row the position of the row among the data rows, counted from 0
     * @param line the line number in the file, counted from 1
     * @param error the cause
     */
    public record LineError(String list, int row, int line, FuhitoException error) {
    }

    // Header names in English and Japanese, by the field they fill.
    static final Map<String, String> HEADERS = Map.ofEntries(
            Map.entry("kind", "種類"), Map.entry("code", "コード"), Map.entry("name", "名称"),
            Map.entry("displayOrder", "表示順"), Map.entry("active", "有効"), Map.entry("externalId", "外部ID"),
            Map.entry("source", "ソース"), Map.entry("shortName", "略称"), Map.entry("phoneticName", "よみがな"),
            Map.entry("unitType", "組織種別"), Map.entry("parentExternalId", "親の外部ID"),
            Map.entry("validFrom", "開始日"), Map.entry("validTo", "終了日"), Map.entry("username", "ユーザー名"),
            Map.entry("userId", "ユーザーID"), Map.entry("staffNumber", "職員番号"),
            Map.entry("employmentType", "雇用形態"), Map.entry("grade", "等級"), Map.entry("status", "状態"),
            Map.entry("leaveReason", "休職理由"), Map.entry("workPercent", "勤務割合"),
            Map.entry("contractEndDate", "契約期間満了日"), Map.entry("endReason", "終了理由"),
            Map.entry("periodOfServiceExternalId", "在籍期間の外部ID"), Map.entry("orgUnitExternalId", "組織の外部ID"),
            Map.entry("jobTitle", "役職"), Map.entry("occupation", "職種"), Map.entry("assignmentKind", "所属区分"),
            Map.entry("employerExternalId", "雇用主の外部ID"), Map.entry("unitCategory", "組織分類"),
            Map.entry("actingHead", "代行"),
            Map.entry("personExternalId", "人の外部ID"),
            Map.entry("head", "長"), Map.entry("primary", "主務"), Map.entry("allocationPercent", "配分割合"),
            Map.entry("id", "ID"), Map.entry("parentId", "親のID"), Map.entry("personId", "人のID"),
            Map.entry("employerId", "雇用主のID"), Map.entry("periodOfServiceId", "在籍期間のID"),
            Map.entry("orgUnitId", "組織のID"), Map.entry("target", "対象"), Map.entry("type", "型"),
            Map.entry("refKind", "参照の種類"), Map.entry("multiple", "複数"), Map.entry("required", "必須"),
            Map.entry("fillValue", "値のない行に入れる値"),
            Map.entry("hierarchy", "階層"), Map.entry("workLocation", "勤務地"), Map.entry("costCenter", "コストセンター"),
            Map.entry("successorExternalIds", "後継の外部ID"), Map.entry("successorIds", "後継のID"),
            Map.entry("organizationAlias", "Organizationの別名"), Map.entry("assignmentExternalId", "所属の外部ID"),
            Map.entry("assignmentId", "所属のID"), Map.entry("managerPersonExternalId", "上司の人の外部ID"),
            Map.entry("managerPersonId", "上司の人のID"), Map.entry("managerUsername", "上司のユーザー名"),
            Map.entry("role", "ロール"), Map.entry("includesDescendants", "下位の組織も含む"),
            Map.entry("number", "番号"), Map.entry("resourceType", "リソースの種類"),
            Map.entry("resourceId", "リソースのID"), Map.entry("title", "件名"), Map.entry("note", "備考"),
            Map.entry("orderDate", "発令日"), Map.entry("effectiveDate", "発効日"),
            Map.entry("approverUserId", "承認者のユーザーID"), Map.entry("approverUsername", "承認者のユーザー名"),
            Map.entry("requesterUserId", "申請者のユーザーID"), Map.entry("requesterUsername", "申請者のユーザー名"),
            Map.entry("externalReference", "外部の参照"), Map.entry("timeZone", "タイムゾーン"),
            Map.entry("dayStart", "日の始まり"), Map.entry("primaryLanguage", "主言語"),
            Map.entry("continuesPeriodOfServiceExternalId", "引き継ぎ元の在籍期間の外部ID"),
            Map.entry("continuesPeriodOfServiceId", "引き継ぎ元の在籍期間のID"), Map.entry("externalEmployer", "外部の雇用主"));

    // The lists that a file can hold, each with the resource whose attributes it sets.
    enum Kind {
        REF_KINDS("refKinds", null),
        ATTRIBUTE_DEFINITIONS("attributeDefinitions", null),
        HIERARCHIES("hierarchies", null),
        ORG_UNIT_PARENTS("orgUnitParents", null),
        REPORTING_LINES("reportingLines", null),
        UNIT_ROLES("unitRoles", null),
        QUALIFICATIONS("qualifications", AttributeDefinition.Target.QUALIFICATION),
        EXTERNAL_IDS("externalIds", null),
        CHANGE_ORDERS("changeOrders", null),
        REF_ITEMS("refItems", AttributeDefinition.Target.REF_ITEM),
        ORG_UNITS("orgUnits", AttributeDefinition.Target.ORG_UNIT),
        PERIODS_OF_SERVICE("periodsOfService", AttributeDefinition.Target.PERIOD_OF_SERVICE_TERMS),
        ASSIGNMENTS("assignments", AttributeDefinition.Target.ASSIGNMENT),
        PEOPLE("people", AttributeDefinition.Target.PERSON);

        final String list;
        private final AttributeDefinition.Target target;

        Kind(String list, AttributeDefinition.Target target) {
            this.list = list;
            this.target = target;
        }

        static Kind ofList(String list) {
            return Arrays.stream(values())
                    .filter(kind -> kind.list.equals(list))
                    .findFirst()
                    .orElseThrow(() -> FuhitoException.invalidValue("invalid.choice",
                            Map.of("field", "list", "value", list)));
        }
    }

    static final Map<Kind, Set<String>> FIELDS = Map.ofEntries(
            Map.entry(Kind.REF_KINDS, Set.of("id", "externalId", "source", "code", "primaryLanguage", "name")),
            Map.entry(Kind.ATTRIBUTE_DEFINITIONS, Set.of("id", "externalId", "source", "target", "name", "type",
                    "refKind", "multiple", "required", "fillValue")),
            Map.entry(Kind.HIERARCHIES, Set.of("id", "externalId", "source", "code", "name")),
            Map.entry(Kind.ORG_UNIT_PARENTS, Set.of("hierarchy", "source", "orgUnitExternalId", "orgUnitId",
                    "parentExternalId", "parentId")),
            Map.entry(Kind.EXTERNAL_IDS, Set.of("resourceType", "resourceId", "source", "externalId")),
            Map.entry(Kind.CHANGE_ORDERS, Set.of("id", "externalId", "source", "number", "kind", "title", "note",
                    "orderDate", "effectiveDate", "approverUserId", "approverUsername", "requesterUserId",
                    "requesterUsername", "externalReference", "orgUnitId", "orgUnitExternalId")),
            Map.entry(Kind.QUALIFICATIONS, Set.of("id", "source", "externalId", "personExternalId", "personId",
                    "username", "kind", "number", "validFrom", "validTo")),
            Map.entry(Kind.UNIT_ROLES, Set.of("id", "externalId", "source", "periodOfServiceExternalId",
            "periodOfServiceId",
                    "orgUnitExternalId", "orgUnitId", "role", "includesDescendants", "validFrom", "validTo")),
            Map.entry(Kind.REPORTING_LINES, Set.of("id", "externalId", "source", "assignmentExternalId",
                    "assignmentId", "managerPersonExternalId", "managerPersonId", "managerUsername", "kind",
                    "validFrom", "validTo")),
            Map.entry(Kind.REF_ITEMS, Set.of("id", "externalId", "source", "kind", "code", "primaryLanguage", "name",
                    "displayOrder", "active", "unitCategory", "actingHead", "validFrom")),
            Map.entry(Kind.ORG_UNITS, Set.of("id", "externalId", "source", "code", "primaryLanguage", "name",
                    "shortName", "phoneticName", "unitType", "workLocation", "costCenter", "parentExternalId",
                    "parentId", "displayOrder", "validFrom", "validTo", "successorExternalIds", "successorIds",
                    "organizationAlias", "timeZone", "dayStart")),
            Map.entry(Kind.PERIODS_OF_SERVICE, Set.of("id", "externalId", "source", "username", "userId", "staffNumber",
                    "employmentType", "grade", "status", "leaveReason", "workPercent", "contractEndDate", "validFrom",
                    "validTo", "endReason", "employerExternalId", "employerId", "externalEmployer",
                    "personExternalId", "personId", "continuesPeriodOfServiceExternalId",
                    "continuesPeriodOfServiceId")),
            Map.entry(Kind.PEOPLE, Set.of("id", "externalId", "source", "username", "userId", "primaryLanguage",
                    "name", "phoneticName", "validFrom")),
            Map.entry(Kind.ASSIGNMENTS, Set.of("id", "externalId", "source", "periodOfServiceExternalId",
            "periodOfServiceId",
                    "orgUnitExternalId", "orgUnitId", "jobTitle", "occupation", "assignmentKind", "workLocation",
                    "costCenter", "head", "primary", "allocationPercent", "displayOrder", "validFrom", "validTo")));

    private static final Set<String> LOCALIZED = Set.of("name");
    static final List<String> UNIT_NAMES = List.of("name", "shortName", "phoneticName");
    private static final List<String> PERSON_NAMES = List.of("name", "phoneticName");
    private static final List<String> NAME_ONLY = List.of("name");
    static final String ATTRIBUTE_COLUMN = "attributes.";

    private final Function<AttributeDefinition.Target, List<AttributeDefinition>> definitions;
    private final ImportService importService;
    private final RefItemStore refItems;
    private final OrgUnitService orgUnitService;
    private final ImportService.People people;

    /**
     * Creates the service. A file can set the defined attributes of the realm in columns of their own.
     *
     * @param importService the import that writes the rows
     * @param refItems the reference items of the realm
     * @param orgUnitService the operations on org units of the realm
     * @param people the stores and services of people of the realm
     * @param definitions the definitions of attributes, by kind of resource
     */
    public CsvImportService(ImportService importService, RefItemStore refItems, OrgUnitService orgUnitService,
            ImportService.People people,
            Function<AttributeDefinition.Target, List<AttributeDefinition>> definitions) {
        this.definitions = definitions;
        this.importService = importService;
        this.refItems = refItems;
        this.orgUnitService = orgUnitService;
        this.people = people;
    }

    /**
     * Applies one CSV file.
     *
     * @param list the list that the file holds, such as {@code refKinds}, {@code refItems}, or {@code orgUnits}
     * @param csv the text of the file
     * @param effectiveDate the date of the state
     * @param dryRun true to do all checks and write nothing
     * @param source the name of the system that the rows come from, or null for "import"
     * @return the counts, the writes, and the bad rows with their lines
     * @throws FuhitoException when the file as a whole is bad, for example with an unknown column
     */
    public Result applyCsv(String list, String csv, LocalDate effectiveDate, boolean dryRun, SourceSystem source) {
        Kind kind = Kind.ofList(Checks.requiredValue("list", list));
        LocalDate date = Checks.requiredValue("effectiveDate", effectiveDate);
        SourceSystem defaultSource = source == null ? ImportService.DEFAULT_SOURCE : source;
        List<Csv.Row> rows = Csv.parseRows(Checks.requiredValue("body", csv));
        if (rows.isEmpty()) {
            throw FuhitoException.invalidValue("csv.no_header", Map.of());
        }
        List<AttributeDefinition> defined = kind.target == null ? List.of() : definitions.apply(kind.target);
        Set<String> localized = switch (kind) {
            case ORG_UNITS -> Set.copyOf(UNIT_NAMES);
            case PEOPLE -> Set.copyOf(PERSON_NAMES);
            case REF_KINDS, ATTRIBUTE_DEFINITIONS, HIERARCHIES, ORG_UNIT_PARENTS, REPORTING_LINES, UNIT_ROLES,
                    QUALIFICATIONS, EXTERNAL_IDS, CHANGE_ORDERS, REF_ITEMS, PERIODS_OF_SERVICE, ASSIGNMENTS ->
                    LOCALIZED;
        };
        Map<String, String> columns = headersByColumn(rows.getFirst().cells(), FIELDS.get(kind), localized, defined);
        List<Csv.Row> data = rows.subList(1, rows.size());

        // Each list has its own type of row, so the rows keep that type from the cells to the import.
        Function<List<?>, ImportDocument> document = typed -> ImportDocument.ofList(date, dryRun,
                SourceSystem.textOf(defaultSource), kind.list, typed);
        return switch (kind) {
            case REF_KINDS -> applyData(data, columns, defined, cells -> toRefKindRow(cells, defaultSource), document);
            case ATTRIBUTE_DEFINITIONS -> applyData(data, columns, defined,
                    cells -> toAttributeDefinitionRow(cells, defaultSource), document);
            case HIERARCHIES -> applyData(data, columns, defined, this::toHierarchyRow, document);
            case ORG_UNIT_PARENTS -> applyData(data, columns, defined, this::toOrgUnitParentRow, document);
            case REPORTING_LINES -> applyData(data, columns, defined, this::toReportingLineRow, document);
            case UNIT_ROLES -> applyData(data, columns, defined, this::toUnitRoleRow, document);
            case QUALIFICATIONS -> applyData(data, columns, defined, this::toQualificationRow, document);
            case EXTERNAL_IDS -> applyData(data, columns, defined, this::toExternalIdRow, document);
            case CHANGE_ORDERS -> applyData(data, columns, defined, this::toChangeOrderRow, document);
            case REF_ITEMS -> applyData(data, columns, defined, cells -> toRefItemRow(cells, date, defaultSource),
                    document);
            case ORG_UNITS -> applyData(data, columns, defined, cells -> toOrgUnitRow(cells, date, defaultSource),
                    document);
            case PERIODS_OF_SERVICE -> applyData(data, columns, defined, this::toPeriodOfServiceRow, document);
            case ASSIGNMENTS -> applyData(data, columns, defined, this::toAssignmentRow, document);
            case PEOPLE -> applyData(data, columns, defined, cells -> toPersonRow(cells, date, defaultSource),
                    document);
        };
    }

    private <R> Result applyData(List<Csv.Row> data, Map<String, String> columns, List<AttributeDefinition> defined,
            Function<CsvRowCells, R> parse, Function<List<?>, ImportDocument> document) {
        Map<Integer, FuhitoException> conversionErrors = new HashMap<>();
        List<R> converted = new ArrayList<>();
        for (int i = 0; i < data.size(); i++) {
            try {
                converted.add(parse.apply(CsvRowCells.ofCsvRow(columns, data.get(i).cells(), defined)));
            } catch (FuhitoException e) {
                // The row keeps its place as null. The import reports a missing row there, and the cause
                // from here replaces that error below.
                conversionErrors.put(i, e);
                converted.add(null);
            }
        }
        ImportReport report = importService.applyDocument(document.apply(converted));
        List<LineError> errors = report.rowErrors().stream()
                .map(e -> new LineError(e.list(), e.row(), data.get(e.row()).line(),
                        conversionErrors.getOrDefault(e.row(), e.error())))
                .toList();
        return new Result(report, errors);
    }

    // The header of each column, as the file writes it, by the column.
    private static Map<String, String> headersByColumn(List<String> header, Set<String> fields,
            Set<String> localizedFields, List<AttributeDefinition> defined) {
        Map<String, String> byName = new HashMap<>();
        HEADERS.forEach((field, japanese) -> {
            byName.put(field.toLowerCase(Locale.ROOT), field);
            byName.put(japanese, field);
        });
        Map<String, String> columns = new LinkedHashMap<>();
        for (String name : header) {
            if (name.strip().length() != name.length()) {
                throw FuhitoException.invalidValue("csv.bad_column", Map.of("column", name));
            }
            if (name.startsWith(ATTRIBUTE_COLUMN)) {
                String attribute = name.substring(ATTRIBUTE_COLUMN.length());
                if (defined.stream().noneMatch(definition -> definition.name().equals(attribute))
                        || columns.containsKey(name)) {
                    throw FuhitoException.invalidValue("csv.bad_column", Map.of("column", name));
                }
                columns.put(name, name);
                continue;
            }
            int colon = name.indexOf(':');
            String base = colon < 0 ? name : name.substring(0, colon);
            String field = byName.get(base);
            if (field == null) {
                field = byName.get(base.toLowerCase(Locale.ROOT));
            }
            boolean localized = colon >= 0;
            String column = localized ? field + name.substring(colon) : field;
            if (field == null || !fields.contains(field) || (localized && !localizedFields.contains(field))
                    || columns.containsKey(column)) {
                throw FuhitoException.invalidValue("csv.bad_column", Map.of("column", name));
            }
            columns.put(column, name);
        }
        return columns;
    }

    // The stored thing that a row names, as the import finds it. The import reports a row that names nothing. A key
    // that a write never stores fails here with its own error, and not with an error about what the row lacks.
    private <T extends ResourceId<T>> Optional<T> storedId(IdKind<T> kind, CsvRowCells cells,
            SourceSystem defaultSource) {
        T id = cells.idOf("id", kind::idOf);
        String externalId = cells.textOf("externalId");
        if (id != null || externalId == null) {
            return Optional.ofNullable(id);
        }
        return resourceOf(kind, SourceSystem.ofOptionalField("source", cells.textOf("source")),
                ExternalId.ofOptionalField("externalId", externalId), defaultSource);
    }

    private ImportRefKindRow toRefKindRow(CsvRowCells cells, SourceSystem defaultSource) {
        RealmKindService kinds = importService.setupServices().kinds();
        String primaryLanguage = cells.primaryLanguage(() -> storedId(IdKind.REF_KIND, cells, defaultSource)
                .flatMap(kinds::codeOf)
                .flatMap(kinds::findKind)
                .map(view -> view.names().primaryLanguage()));
        return new ImportRefKindRow(cells.idOf("id", RefKindId::new), cells.textOf("source"),
                cells.textOf("externalId"), cells.textOf("code"), cells.textOf("primaryLanguage"),
                cells.readNames(primaryLanguage, NAME_ONLY, (name, field, text) -> new RefKindName(text)),
                cells.nullKeys());
    }

    private ImportChangeOrderRow toChangeOrderRow(CsvRowCells cells) {
        return new ImportChangeOrderRow(cells.idOf("id", ChangeOrderId::new), cells.textOf("source"),
                cells.textOf("externalId"), cells.textOf("number"), cells.textOf("kind"), cells.textOf("title"),
                cells.textOf("note"), cells.dateOf("orderDate"), cells.dateOf("effectiveDate"),
                cells.textOf("approverUserId"), cells.textOf("approverUsername"), cells.textOf("requesterUserId"),
                cells.textOf("requesterUsername"), cells.textOf("externalReference"),
                cells.idOf("orgUnitId", OrgUnitId::new), cells.textOf("orgUnitExternalId"), cells.nullKeys());
    }

    private ImportExternalIdRow toExternalIdRow(CsvRowCells cells) {
        return new ImportExternalIdRow(cells.textOf("resourceType"), cells.idOf("resourceId", AnyResourceId::new),
                cells.textOf("source"), cells.textOf("externalId"), cells.nullKeys());
    }

    private ImportQualificationRow toQualificationRow(CsvRowCells cells) {
        return new ImportQualificationRow(cells.idOf("id", QualificationId::new), cells.textOf("source"),
                cells.textOf("externalId"), cells.textOf("personExternalId"), cells.idOf("personId", PersonId::new),
                cells.textOf("username"), cells.textOf("kind"), cells.textOf("number"), cells.dateOf("validFrom"),
                cells.dateOf("validTo"), cells.readAttributes(), cells.nullKeys());
    }

    private ImportUnitRoleRow toUnitRoleRow(CsvRowCells cells) {
        return new ImportUnitRoleRow(cells.idOf("id", UnitRoleId::new), cells.textOf("source"),
                cells.textOf("externalId"), cells.textOf("periodOfServiceExternalId"),
                cells.idOf("periodOfServiceId", PeriodOfServiceId::new), cells.textOf("orgUnitExternalId"),
                cells.idOf("orgUnitId", OrgUnitId::new), cells.textOf("role"), cells.booleanOf("includesDescendants"),
                cells.dateOf("validFrom"), cells.dateOf("validTo"), cells.nullKeys());
    }

    private ImportReportingLineRow toReportingLineRow(CsvRowCells cells) {
        return new ImportReportingLineRow(cells.idOf("id", ReportingLineId::new), cells.textOf("source"),
                cells.textOf("externalId"), cells.textOf("assignmentExternalId"),
                cells.idOf("assignmentId", AssignmentId::new), cells.textOf("managerPersonExternalId"),
                cells.idOf("managerPersonId", PersonId::new), cells.textOf("managerUsername"), cells.textOf("kind"),
                cells.dateOf("validFrom"), cells.dateOf("validTo"), cells.nullKeys());
    }

    private ImportOrgUnitParentRow toOrgUnitParentRow(CsvRowCells cells) {
        return new ImportOrgUnitParentRow(cells.textOf("hierarchy"), cells.textOf("source"),
                cells.textOf("orgUnitExternalId"), cells.idOf("orgUnitId", OrgUnitId::new),
                cells.textOf("parentExternalId"), cells.idOf("parentId", OrgUnitId::new), cells.nullKeys());
    }

    private ImportHierarchyRow toHierarchyRow(CsvRowCells cells) {
        return new ImportHierarchyRow(cells.idOf("id", HierarchyId::new), cells.textOf("source"),
                cells.textOf("externalId"), cells.textOf("code"), cells.textOf("name"), cells.nullKeys());
    }

    // The cell of the value to fill is read by the type of the definition. A row of a stored definition that leaves
    // out the type or multiple has the stored one.
    private ImportAttributeDefinitionRow toAttributeDefinitionRow(CsvRowCells cells, SourceSystem defaultSource) {
        String type = cells.textOf("type");
        Boolean multiple = cells.booleanOf("multiple");
        Object fillValue = null;
        if (cells.textOf("fillValue") != null) {
            Optional<AttributeDefinition> stored = storedId(IdKind.ATTRIBUTE_DEFINITION, cells, defaultSource)
                    .flatMap(importService.setupServices().definitions()::findDefinition);
            fillValue = cells.valueOfType("fillValue",
                    type == null ? stored.map(d -> d.type().name()).orElse(null) : type,
                    multiple == null ? stored.map(AttributeDefinition::multiple).orElse(false) : multiple);
        }
        return new ImportAttributeDefinitionRow(cells.idOf("id", AttributeDefinitionId::new), cells.textOf("source"),
                cells.textOf("externalId"), cells.textOf("target"), cells.textOf("name"), type, cells.textOf("refKind"),
                multiple, cells.booleanOf("required"), fillValue, cells.nullKeys());
    }

    // The cells of the primary names need the primary language of the names of the date of the row.
    private ImportRefItemRow toRefItemRow(CsvRowCells cells, LocalDate effectiveDate, SourceSystem defaultSource) {
        LocalDate validFrom = cells.dateOf("validFrom");
        String primaryLanguage = cells.primaryLanguage(() -> {
            LocalDate date = validFrom == null ? effectiveDate : validFrom;
            return storedId(IdKind.REF_ITEM, cells, defaultSource)
                    .flatMap(id -> refItems.findById(id, date))
                    .map(item -> item.names().primaryLanguage());
        });
        return new ImportRefItemRow(cells.idOf("id", RefItemId::new), cells.textOf("source"),
                cells.textOf("externalId"), cells.textOf("kind"), cells.textOf("code"), cells.textOf("primaryLanguage"),
                cells.readNames(primaryLanguage, NAME_ONLY, (name, field, text) -> new RefItemName(text)),
                cells.integerOf("displayOrder"), cells.readAttributes(), cells.booleanOf("active"),
                cells.textOf("unitCategory"), cells.booleanOf("actingHead"), validFrom, cells.nullKeys());
    }

    private ImportOrgUnitRow toOrgUnitRow(CsvRowCells cells, LocalDate date, SourceSystem defaultSource) {
        String primaryLanguage = cells.primaryLanguage(() -> storedId(IdKind.ORG_UNIT, cells, defaultSource)
                .flatMap(unit -> readQuietly(() -> orgUnitService.readService().getOrgUnit(unit, date)))
                .map(state -> state.version().names().primaryLanguage()));
        return new ImportOrgUnitRow(cells.textOf("source"), cells.textOf("externalId"), cells.textOf("code"),
                cells.textOf("primaryLanguage"),
                cells.readNames(primaryLanguage, UNIT_NAMES, CsvImportService::withUnitName),
                cells.textOf("unitType"), cells.textOf("parentExternalId"),
                cells.idOf("parentId", OrgUnitId::new), cells.integerOf("displayOrder"), cells.readAttributes(),
                cells.dateOf("validFrom"), cells.dateOf("validTo"), cells.idOf("id", OrgUnitId::new),
                cells.listOf("successorExternalIds"), cells.idsOf("successorIds", OrgUnitId::new),
                cells.textOf("organizationAlias"), cells.textOf("timeZone"), cells.textOf("dayStart"),
                cells.textOf("workLocation"), cells.textOf("costCenter"), null, cells.nullKeys());
    }

    private ImportPersonRow toPersonRow(CsvRowCells cells, LocalDate effectiveDate, SourceSystem defaultSource) {
        LocalDate validFrom = cells.dateOf("validFrom");
        String primaryLanguage = cells.primaryLanguage(() -> {
            LocalDate date = validFrom == null ? effectiveDate : validFrom;
            return storedId(IdKind.PERSON, cells, defaultSource)
                    .flatMap(id -> people.personService().findPerson(id, date))
                    .map(Person::names)
                    .map(Localized::primaryLanguage);
        });
        return new ImportPersonRow(cells.textOf("source"), cells.textOf("externalId"), cells.textOf("username"),
                cells.textOf("userId"), cells.textOf("primaryLanguage"), cells.readNames(primaryLanguage, PERSON_NAMES,
                        CsvImportService::withPersonName), cells.readAttributes(), cells.idOf("id", PersonId::new),
                        validFrom, cells.nullKeys());
    }

    private ImportPeriodOfServiceRow toPeriodOfServiceRow(CsvRowCells cells) {
        return new ImportPeriodOfServiceRow(cells.textOf("source"), cells.textOf("externalId"),
                cells.textOf("username"), cells.textOf("userId"), cells.textOf("staffNumber"),
                cells.textOf("employmentType"), cells.textOf("grade"), cells.textOf("status"),
                cells.textOf("leaveReason"), cells.decimalOf("workPercent"), cells.dateOf("contractEndDate"),
                cells.readAttributes(), cells.dateOf("validFrom"), cells.dateOf("validTo"), cells.textOf("endReason"),
                cells.textOf("employerExternalId"), cells.textOf("personExternalId"),
                cells.idOf("personId", PersonId::new), cells.idOf("employerId", OrgUnitId::new),
                cells.idOf("id", PeriodOfServiceId::new), cells.textOf("continuesPeriodOfServiceExternalId"),
                cells.idOf("continuesPeriodOfServiceId", PeriodOfServiceId::new), cells.textOf("externalEmployer"),
                cells.nullKeys());
    }

    private ImportAssignmentRow toAssignmentRow(CsvRowCells cells) {
        return new ImportAssignmentRow(cells.textOf("source"), cells.textOf("externalId"),
                cells.textOf("periodOfServiceExternalId"), cells.textOf("orgUnitExternalId"), cells.textOf("jobTitle"),
                cells.textOf("occupation"), cells.textOf("assignmentKind"), cells.booleanOf("head"),
                cells.booleanOf("primary"), cells.decimalOf("allocationPercent"), cells.integerOf("displayOrder"),
                cells.readAttributes(), cells.dateOf("validFrom"), cells.dateOf("validTo"),
                cells.idOf("periodOfServiceId", PeriodOfServiceId::new), cells.idOf("orgUnitId", OrgUnitId::new),
                cells.idOf("id", AssignmentId::new), cells.textOf("workLocation"), cells.textOf("costCenter"),
                cells.nullKeys());
    }

    // A row matches a stored record by the ID of any system, so the row of a second system finds it too.
    private <T extends ResourceId<T>> Optional<T> resourceOf(IdKind<T> kind, SourceSystem source, ExternalId externalId,
            SourceSystem defaultSource) {
        return importService.recordServices().externalIds().resourceForWrite(kind,
                source == null ? defaultSource : source, externalId);
    }

    private static <T> Optional<T> readQuietly(Supplier<T> read) {
        try {
            return Optional.of(read.get());
        } catch (FuhitoException e) {
            // The import reports why the stored row cannot be read on the date.
            return Optional.empty();
        }
    }

    private static OrgUnitName withUnitName(OrgUnitName names, String field, String text) {
        OrgUnitName base = names == null ? new OrgUnitName(null, null, null) : names;
        return switch (field) {
            case "name" -> new OrgUnitName(text, base.shortName(), base.phoneticName());
            case "shortName" -> new OrgUnitName(base.name(), text, base.phoneticName());
            default -> new OrgUnitName(base.name(), base.shortName(), text);
        };
    }

    private static PersonName withPersonName(PersonName names, String field, String text) {
        PersonName base = names == null ? new PersonName(null, null) : names;
        return field.equals("name") ? new PersonName(text, base.phoneticName()) : new PersonName(base.name(), text);
    }
}
