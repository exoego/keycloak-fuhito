package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.charset.UnmappableCharacterException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.Csv;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.JsonNumbers;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.NumberText;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.service.ImportDocument.AssignmentRow;
import net.exoego.keycloak.fuhito.service.ImportDocument.AttributeDefinitionRow;
import net.exoego.keycloak.fuhito.service.ImportDocument.ChangeOrderRow;
import net.exoego.keycloak.fuhito.service.ImportDocument.PeriodOfServiceRow;
import net.exoego.keycloak.fuhito.service.ImportDocument.ExternalIdRow;
import net.exoego.keycloak.fuhito.service.ImportDocument.HierarchyRow;
import net.exoego.keycloak.fuhito.service.ImportDocument.OrgUnitParentRow;
import net.exoego.keycloak.fuhito.service.ImportDocument.OrgUnitRow;
import net.exoego.keycloak.fuhito.service.ImportDocument.PersonRow;
import net.exoego.keycloak.fuhito.service.ImportDocument.QualificationRow;
import net.exoego.keycloak.fuhito.service.ImportDocument.RefItemRow;
import net.exoego.keycloak.fuhito.service.ImportDocument.ReportingLineRow;
import net.exoego.keycloak.fuhito.service.ImportDocument.UnitRoleRow;
import net.exoego.keycloak.fuhito.service.ImportDocument.RefKindRow;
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
            Map.entry("employerExternalId", "雇用主の外部ID"), Map.entry("legalEntity", "法人"), Map.entry("actingHead", "代行"),
            Map.entry("lateral", "横断"), Map.entry("rollup", "集計"), Map.entry("personExternalId", "人の外部ID"),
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
    private enum Kind {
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
        PERIODS_OF_SERVICE("periodsOfService", AttributeDefinition.Target.EMPLOYMENT_TERMS),
        ASSIGNMENTS("assignments", AttributeDefinition.Target.ASSIGNMENT),
        PEOPLE("people", AttributeDefinition.Target.PERSON);

        private final String list;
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

    private static final Map<Kind, Set<String>> FIELDS = Map.ofEntries(
            Map.entry(Kind.REF_KINDS, Set.of("id", "externalId", "source", "code", "primaryLanguage", "name")),
            Map.entry(Kind.ATTRIBUTE_DEFINITIONS, Set.of("id", "externalId", "source", "target", "name", "type",
                    "refKind", "multiple", "required", "fillValue")),
            Map.entry(Kind.HIERARCHIES, Set.of("id", "externalId", "source", "code", "name")),
            Map.entry(Kind.ORG_UNIT_PARENTS, Set.of("hierarchy", "source", "orgUnitExternalId", "orgUnitId",
                    "parentExternalId", "parentId")),
            Map.entry(Kind.EXTERNAL_IDS, Set.of("resourceType", "resourceId", "source", "externalId")),
            Map.entry(Kind.CHANGE_ORDERS, Set.of("id", "externalId", "source", "number", "kind", "title", "note",
                    "orderDate", "effectiveDate", "approverUserId", "approverUsername", "requesterUserId",
                    "requesterUsername", "externalReference")),
            Map.entry(Kind.QUALIFICATIONS, Set.of("id", "source", "externalId", "personExternalId", "personId",
                    "username", "kind", "number", "validFrom", "validTo")),
            Map.entry(Kind.UNIT_ROLES, Set.of("id", "externalId", "source", "periodOfServiceExternalId",
            "periodOfServiceId",
                    "orgUnitExternalId", "orgUnitId", "role", "includesDescendants", "validFrom", "validTo")),
            Map.entry(Kind.REPORTING_LINES, Set.of("id", "externalId", "source", "assignmentExternalId",
                    "assignmentId", "managerPersonExternalId", "managerPersonId", "managerUsername", "kind",
                    "validFrom", "validTo")),
            Map.entry(Kind.REF_ITEMS, Set.of("id", "externalId", "source", "kind", "code", "primaryLanguage", "name",
                    "displayOrder", "active", "legalEntity", "actingHead", "lateral", "rollup", "validFrom")),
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
                    "name", "phoneticName")),
            Map.entry(Kind.ASSIGNMENTS, Set.of("id", "externalId", "source", "periodOfServiceExternalId",
            "periodOfServiceId",
                    "orgUnitExternalId", "orgUnitId", "jobTitle", "occupation", "assignmentKind", "workLocation",
                    "costCenter", "head", "primary", "allocationPercent", "displayOrder", "validFrom", "validTo")));

    private static final Set<String> LOCALIZED = Set.of("name");
    private static final List<String> UNIT_NAMES = List.of("name", "shortName", "phoneticName");
    private static final List<String> PERSON_NAMES = List.of("name", "phoneticName");
    private static final List<String> NAME_ONLY = List.of("name");
    static final String ATTRIBUTE_COLUMN = "attributes.";
    private static final Set<String> TRUE = Set.of("true", "1", "yes", "y", "はい", "○", "〇");
    private static final Set<String> FALSE = Set.of("false", "0", "no", "n", "いいえ", "×");
    private static final Pattern LINE_BREAK = Pattern.compile("\r\n?|\n");
    private static final HexFormat HEX = HexFormat.ofDelimiter(" ").withUpperCase();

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
     * Reads the bytes of a file as text in its charset. fuhito does not guess the encoding.
     * A byte order mark of UTF-8 stays at the start of the text.
     *
     * @param file the bytes of the file
     * @param charset the name of the charset of the file, or null for UTF-8
     * @return the text
     * @throws FuhitoException with {@code csv.bad_charset} when the charset is unknown, and with
     *         {@code csv.bad_encoding} when the bytes are not valid in the charset
     */
    public static String decodeFile(byte[] file, String charset) {
        Charset decoding = charset == null ? StandardCharsets.UTF_8 : charsetNamed(charset);
        if (asciiCompatible(decoding)) {
            rejectUtf16(file, decoding);
        }
        ByteBuffer in = ByteBuffer.wrap(file);
        try {
            return decoding.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(in)
                    .toString();
        } catch (CharacterCodingException e) {
            int length = switch (e) {
                case MalformedInputException malformed -> malformed.getInputLength();
                case UnmappableCharacterException unmappable -> unmappable.getInputLength();
                default -> 1;
            };
            throw badEncoding(file, decoding, in.position(), length).causedBy(e);
        }
    }

    private static Charset charsetNamed(String name) {
        try {
            return Charset.forName(name);
        } catch (IllegalArgumentException e) {
            throw FuhitoException.invalidValue("csv.bad_charset", Map.of("charset", name)).causedBy(e);
        }
    }

    private static boolean asciiCompatible(Charset charset) {
        return charset.canEncode() && Arrays.equals(",\n".getBytes(charset), new byte[] {',', '\n'});
    }

    // A UTF-16 file of ASCII text has 00 bytes, which such a charset reads as NUL with no error.
    private static void rejectUtf16(byte[] file, Charset charset) {
        int start = file.length < 2 ? 0 : ((file[0] & 0xFF) << 8) | (file[1] & 0xFF);
        if (start == 0xFEFF || start == 0xFFFE) {
            throw badEncoding(file, charset, 0, 2);
        }
        for (int i = 0; i < file.length && file[i] != '\n'; i++) {
            if (file[i] == 0) {
                throw badEncoding(file, charset, i, 1);
            }
        }
    }

    private static FuhitoException badEncoding(byte[] file, Charset charset, int offset, int length) {
        String before = new String(file, 0, offset, charset);
        return FuhitoException.invalidValue("csv.bad_encoding", Map.of(
                "charset", charset.name(),
                "line", Integer.toString(LINE_BREAK.split(before, -1).length),
                "offset", Integer.toString(offset),
                "bytes", HEX.formatHex(file, offset, Math.min(file.length, offset + length))));
    }

    /**
     * Applies one CSV file.
     *
     * @param list the list that the file holds, such as {@code refKinds}, {@code refItems}, or {@code orgUnits}
     * @param csv the text of the file
     * @param effectiveDate the date of the state, as {@code YYYY-MM-DD}
     * @param dryRun true to do all checks and write nothing
     * @param source the name of the system that the rows come from, or null for "import"
     * @return the counts, the writes, and the bad rows with their lines
     * @throws FuhitoException when the file as a whole is bad, for example with an unknown column
     */
    public Result applyCsv(String list, String csv, String effectiveDate, boolean dryRun, String source) {
        Kind kind = Kind.ofList(Checks.requiredValue("list", list));
        LocalDate date = Checks.requiredDate("effectiveDate", effectiveDate);
        String defaultSource = Checks.optionalCode("source", source) == null ? ImportService.DEFAULT_SOURCE : source;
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
        Function<List<?>, ImportDocument> document = typed -> ImportDocument.ofList(effectiveDate, dryRun,
                defaultSource, kind.list, typed);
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
            case PEOPLE -> applyData(data, columns, defined, cells -> toPersonRow(cells, defaultSource), document);
        };
    }

    private <R> Result applyData(List<Csv.Row> data, Map<String, String> columns, List<AttributeDefinition> defined,
            Function<Cells, R> parse, Function<List<?>, ImportDocument> document) {
        Map<Integer, FuhitoException> conversionErrors = new HashMap<>();
        List<R> converted = new ArrayList<>();
        for (int i = 0; i < data.size(); i++) {
            try {
                converted.add(parse.apply(Cells.ofCsvRow(columns, data.get(i).cells(), defined)));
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
    private Optional<String> storedId(ExternalId.ResourceKind kind, Cells cells, String defaultSource) {
        String id = cells.textOf("id");
        String externalId = cells.textOf("externalId");
        if (id != null || externalId == null) {
            return Optional.ofNullable(id);
        }
        return resourceOf(kind, Checks.optionalCode("source", cells.textOf("source")),
                ExternalIdService.checkedValue(externalId), defaultSource);
    }

    private RefKindRow toRefKindRow(Cells cells, String defaultSource) {
        RealmKindService kinds = importService.setupServices().kinds();
        String primaryLanguage = cells.primaryLanguage(() -> storedId(ExternalId.ResourceKind.REF_KIND, cells,
                defaultSource)
                .flatMap(kinds::codeOf)
                .flatMap(kinds::findKind)
                .map(view -> view.names().primaryLanguage()));
        return new RefKindRow(cells.textOf("id"), cells.textOf("source"), cells.textOf("externalId"),
                cells.textOf("code"), cells.textOf("primaryLanguage"), cells.readNames(primaryLanguage, NAME_ONLY,
                        (name, field, text) -> new RefKindName(text)), cells.nullKeys());
    }

    private ChangeOrderRow toChangeOrderRow(Cells cells) {
        return new ChangeOrderRow(cells.textOf("id"), cells.textOf("source"), cells.textOf("externalId"),
                cells.textOf("number"), cells.textOf("kind"), cells.textOf("title"), cells.textOf("note"),
                cells.textOf("orderDate"), cells.textOf("effectiveDate"), cells.textOf("approverUserId"),
                cells.textOf("approverUsername"), cells.textOf("requesterUserId"), cells.textOf("requesterUsername"),
                cells.textOf("externalReference"), cells.nullKeys());
    }

    private ExternalIdRow toExternalIdRow(Cells cells) {
        return new ExternalIdRow(cells.textOf("resourceType"), cells.textOf("resourceId"), cells.textOf("source"),
                cells.textOf("externalId"), cells.nullKeys());
    }

    private QualificationRow toQualificationRow(Cells cells) {
        return new QualificationRow(cells.textOf("id"), cells.textOf("source"), cells.textOf("externalId"),
                cells.textOf("personExternalId"), cells.textOf("personId"), cells.textOf("username"),
                cells.textOf("kind"), cells.textOf("number"), cells.textOf("validFrom"), cells.textOf("validTo"),
                cells.readAttributes(), cells.nullKeys());
    }

    private UnitRoleRow toUnitRoleRow(Cells cells) {
        return new UnitRoleRow(cells.textOf("id"), cells.textOf("source"), cells.textOf("externalId"),
                cells.textOf("periodOfServiceExternalId"), cells.textOf("periodOfServiceId"), cells.textOf(
                "orgUnitExternalId"), cells.textOf("orgUnitId"), cells.textOf("role"),
                cells.booleanOf("includesDescendants"), cells.textOf("validFrom"), cells.textOf("validTo"),
                cells.nullKeys());
    }

    private ReportingLineRow toReportingLineRow(Cells cells) {
        return new ReportingLineRow(cells.textOf("id"), cells.textOf("source"), cells.textOf("externalId"),
                cells.textOf("assignmentExternalId"), cells.textOf("assignmentId"),
                cells.textOf("managerPersonExternalId"), cells.textOf("managerPersonId"),
                cells.textOf("managerUsername"), cells.textOf("kind"),
                cells.textOf("validFrom"), cells.textOf("validTo"), cells.nullKeys());
    }

    private OrgUnitParentRow toOrgUnitParentRow(Cells cells) {
        return new OrgUnitParentRow(cells.textOf("hierarchy"), cells.textOf("source"),
                cells.textOf("orgUnitExternalId"), cells.textOf("orgUnitId"), cells.textOf("parentExternalId"),
                cells.textOf("parentId"), cells.nullKeys());
    }

    private HierarchyRow toHierarchyRow(Cells cells) {
        return new HierarchyRow(cells.textOf("id"), cells.textOf("source"), cells.textOf("externalId"),
                cells.textOf("code"), cells.textOf("name"), cells.nullKeys());
    }

    // The cell of the value to fill is read by the type of the definition. A row of a stored definition that leaves
    // out the type or multiple has the stored one.
    private AttributeDefinitionRow toAttributeDefinitionRow(Cells cells, String defaultSource) {
        String type = cells.textOf("type");
        Boolean multiple = cells.booleanOf("multiple");
        Object fillValue = null;
        if (cells.textOf("fillValue") != null) {
            Optional<AttributeDefinition> stored = storedId(ExternalId.ResourceKind.ATTRIBUTE_DEFINITION, cells,
                    defaultSource)
                    .flatMap(id -> importService.setupServices().definitions().findDefinition(id));
            fillValue = cells.valueOfType("fillValue",
                    type == null ? stored.map(d -> d.type().name()).orElse(null) : type,
                    multiple == null ? stored.map(AttributeDefinition::multiple).orElse(false) : multiple);
        }
        return new AttributeDefinitionRow(cells.textOf("id"), cells.textOf("source"), cells.textOf("externalId"),
                cells.textOf("target"), cells.textOf("name"), type, cells.textOf("refKind"), multiple,
                cells.booleanOf("required"), fillValue, cells.nullKeys());
    }

    // The cells of the primary names need the primary language of the names of the date of the row.
    private RefItemRow toRefItemRow(Cells cells, LocalDate effectiveDate, String defaultSource) {
        String validFrom = cells.textOf("validFrom");
        String primaryLanguage = cells.primaryLanguage(() -> {
            LocalDate date = validFrom == null ? effectiveDate : Checks.requiredDate("validFrom", validFrom);
            return storedId(ExternalId.ResourceKind.REF_ITEM, cells, defaultSource)
                    .flatMap(id -> refItems.findById(id, date))
                    .map(item -> item.names().primaryLanguage());
        });
        return new RefItemRow(cells.textOf("id"), cells.textOf("source"), cells.textOf("externalId"),
                cells.textOf("kind"), cells.textOf("code"), cells.textOf("primaryLanguage"),
                cells.readNames(primaryLanguage, NAME_ONLY,
                        (name, field, text) -> new RefItemName(text)), cells.integerOf("displayOrder"),
                cells.readAttributes(), cells.booleanOf("active"), cells.booleanOf("legalEntity"),
                cells.booleanOf("actingHead"), cells.booleanOf("lateral"), cells.booleanOf("rollup"), validFrom,
                cells.nullKeys());
    }

    private OrgUnitRow toOrgUnitRow(Cells cells, LocalDate date, String defaultSource) {
        String primaryLanguage = cells.primaryLanguage(() -> storedId(ExternalId.ResourceKind.ORG_UNIT, cells,
                defaultSource)
                .flatMap(unit -> readQuietly(() -> orgUnitService.getOrgUnit(unit, date.toString())))
                .map(state -> state.version().names().primaryLanguage()));
        return new OrgUnitRow(cells.textOf("source"), cells.textOf("externalId"), cells.textOf("code"),
                cells.textOf("primaryLanguage"),
                cells.readNames(primaryLanguage, UNIT_NAMES, CsvImportService::withUnitName),
                cells.textOf("unitType"), cells.textOf("parentExternalId"), cells.textOf("parentId"),
                cells.integerOf("displayOrder"), cells.readAttributes(), cells.textOf("validFrom"),
                cells.textOf("validTo"), cells.textOf("id"), cells.listOf("successorExternalIds"),
                cells.listOf("successorIds"), cells.textOf("organizationAlias"), cells.textOf("timeZone"),
                cells.textOf("dayStart"), cells.textOf("workLocation"), cells.textOf("costCenter"), null,
                cells.nullKeys());
    }

    private PersonRow toPersonRow(Cells cells, String defaultSource) {
        String primaryLanguage = cells.primaryLanguage(() -> storedId(ExternalId.ResourceKind.PERSON, cells,
                defaultSource)
                .flatMap(people.personService()::findPerson)
                .map(Person::names)
                .map(Localized::primaryLanguage));
        return new PersonRow(cells.textOf("source"), cells.textOf("externalId"), cells.textOf("username"),
                cells.textOf("userId"), cells.textOf("primaryLanguage"), cells.readNames(primaryLanguage, PERSON_NAMES,
                        CsvImportService::withPersonName), cells.readAttributes(), cells.textOf("id"),
                        cells.nullKeys());
    }

    private PeriodOfServiceRow toPeriodOfServiceRow(Cells cells) {
        return new PeriodOfServiceRow(cells.textOf("source"), cells.textOf("externalId"), cells.textOf("username"),
                cells.textOf("userId"), cells.textOf("staffNumber"), cells.textOf("employmentType"),
                cells.textOf("grade"), cells.textOf("status"), cells.textOf("leaveReason"),
                cells.decimalOf("workPercent"), cells.textOf("contractEndDate"), cells.readAttributes(),
                cells.textOf("validFrom"), cells.textOf("validTo"),
                cells.textOf("endReason"), cells.textOf("employerExternalId"), cells.textOf("personExternalId"),
                cells.textOf("personId"), cells.textOf("employerId"), cells.textOf("id"),
                cells.textOf("continuesPeriodOfServiceExternalId"), cells.textOf("continuesPeriodOfServiceId"),
                cells.textOf("externalEmployer"), cells.nullKeys());
    }

    private AssignmentRow toAssignmentRow(Cells cells) {
        return new AssignmentRow(cells.textOf("source"), cells.textOf("externalId"), cells.textOf(
                "periodOfServiceExternalId"),
                cells.textOf("orgUnitExternalId"), cells.textOf("jobTitle"), cells.textOf("occupation"),
                cells.textOf("assignmentKind"), cells.booleanOf("head"), cells.booleanOf("primary"),
                cells.decimalOf("allocationPercent"), cells.integerOf("displayOrder"), cells.readAttributes(),
                cells.textOf("validFrom"), cells.textOf("validTo"), cells.textOf("periodOfServiceId"), cells.textOf(
                "orgUnitId"), cells.textOf("id"), cells.textOf("workLocation"), cells.textOf("costCenter"),
                cells.nullKeys());
    }

    // A row matches a stored record by the ID of any system, so the row of a second system finds it too.
    private Optional<String> resourceOf(ExternalId.ResourceKind kind, String source, String externalId,
            String defaultSource) {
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

    // The names of one language with one field set. Null names stand for names with no field set.
    @FunctionalInterface
    private interface NameSetter<T> {
        T withField(T names, String field, String text);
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

    /**
     * The cells of one row by column. An empty cell is a key that the row leaves out, and {@code #CLEAR} is a key
     * with null, as in a JSON row. A cell of only spaces fails, as such a text in a JSON row does.
     */
    private record Cells(Map<String, String> values, Map<String, String> headers, List<AttributeDefinition> defined,
            Set<String> cleared, Set<String> clears) {

        // The key of the row for a column with another name.
        private static final Map<String, String> KEYS = Map.of("assignmentKind", "kind");

        static Cells ofCsvRow(Map<String, String> columns, List<String> cells, List<AttributeDefinition> defined) {
            // A comma that should have been in quotes moves every later value one column to the right.
            if (cells.subList(Math.min(columns.size(), cells.size()), cells.size()).stream()
                    .anyMatch(cell -> !cell.isEmpty())) {
                throw FuhitoException.invalidValue("csv.too_many_cells",
                        Map.of("columns", Integer.toString(columns.size()), "cells", Integer.toString(cells.size())));
            }
            Map<String, String> values = new LinkedHashMap<>();
            Set<String> cleared = new HashSet<>();
            Set<String> clears = new HashSet<>();
            int i = 0;
            for (String column : columns.keySet()) {
                // A row reads stored data by its cells, before the import checks the row.
                String cell = Checks.storableText(column, i < cells.size() ? cells.get(i) : "");
                String value = CsvCell.fromCellText(cell);
                i++;
                if (!value.isEmpty()) {
                    Checks.optionalText(column, value);
                }
                values.put(column, value);
                if (cell.equals(CLEAR)) {
                    clears.add(column);
                    if (column.indexOf(':') < 0 && !column.startsWith(ATTRIBUTE_COLUMN)) {
                        cleared.add(KEYS.getOrDefault(column, column));
                    }
                }
            }
            return new Cells(values, columns, defined, cleared, clears);
        }

        Set<String> nullKeys() {
            return Set.copyOf(cleared);
        }

        // A column of a defined attribute sets it, and #CLEAR removes it. A row with no such column keeps every
        // stored attribute.
        Map<String, Object> readAttributes() {
            if (defined.stream().noneMatch(definition -> values.containsKey(ATTRIBUTE_COLUMN + definition.name()))) {
                return null;
            }
            Map<String, Object> result = new LinkedHashMap<>();
            for (AttributeDefinition definition : defined) {
                String column = ATTRIBUTE_COLUMN + definition.name();
                if (isClear(column)) {
                    result.put(definition.name(), null);
                } else if (definition.multiple()) {
                    List<String> items = listOf(column);
                    if (items != null) {
                        result.put(definition.name(), items.stream().map(item -> toTypedValue(definition, column, item))
                                .toList());
                    }
                } else {
                    String text = textOf(column);
                    if (text != null) {
                        result.put(definition.name(), toTypedValue(definition, column, text));
                    }
                }
            }
            return result;
        }

        // A stored attribute reads back from JSON as Integer, Long, BigInteger, or Double. A value of the same
        // type compares equal to it, so a row that matches what is stored changes nothing. A number must be one
        // that a double gives back the same, as in a JSON row. So a cell such as 1e999999999 fails before its
        // digits are made.
        private static Object asJson(String column, String text) {
            BigDecimal value = parseNumber(column, text);
            if (!JsonNumbers.fitsDouble(value)) {
                throw badNumber(column, text);
            }
            BigDecimal stripped = value.stripTrailingZeros();
            if (stripped.scale() > 0) {
                return value.doubleValue();
            }
            BigInteger whole = stripped.toBigIntegerExact();
            if (whole.bitLength() < Integer.SIZE) {
                return whole.intValue();
            }
            return whole.bitLength() < Long.SIZE ? (Object) whole.longValue() : whole;
        }

        // A cell of a value of a type that a row names, such as the value to fill of a definition. A type that is
        // not one of the types keeps the text, and the import rejects the type.
        Object valueOfType(String column, String type, boolean multiple) {
            AttributeDefinition.Type of = Arrays.stream(AttributeDefinition.Type.values())
                    .filter(each -> each.name().equals(type))
                    .findFirst()
                    .orElse(AttributeDefinition.Type.STRING);
            if (multiple) {
                List<String> items = listOf(column);
                return items == null ? null : items.stream().map(item -> toTypedValue(of, column, item)).toList();
            }
            String text = textOf(column);
            return text == null ? null : toTypedValue(of, column, text);
        }

        private static Object toTypedValue(AttributeDefinition definition, String column, String text) {
            return toTypedValue(definition.type(), column, text);
        }

        // The definition checks a text later, as it does for a JSON import.
        private static Object toTypedValue(AttributeDefinition.Type type, String column, String text) {
            return switch (type) {
                case NUMBER -> asJson(column, text);
                case BOOLEAN -> parseBoolean(column, text);
                case STRING, DATE, REF_ITEM -> text;
            };
        }

        List<String> listOf(String field) {
            return isClear(field) ? null : ListCell.readItems(field, values.getOrDefault(field, ""));
        }

        boolean isBlank(String field) {
            return values.getOrDefault(field, "").isEmpty();
        }

        private boolean isClear(String field) {
            return clears.contains(field);
        }

        String textOf(String field) {
            String value = values.getOrDefault(field, "");
            return value.isEmpty() || isClear(field) ? null : value;
        }

        // A number has the form of a number of JSON, as in a JSON row. Java would also read ５ and +5.
        Integer integerOf(String field) {
            return parseField(field, value -> (int) NumberText.wholeNumber(value, Integer.MIN_VALUE, Integer.MAX_VALUE)
                    .orElseThrow(() -> badNumber(field, value)));
        }

        BigDecimal decimalOf(String field) {
            return parseField(field, value -> parseNumber(field, value));
        }

        private static BigDecimal parseNumber(String field, String value) {
            return NumberText.decimalNumber(value).orElseThrow(() -> badNumber(field, value));
        }

        private static FuhitoException badNumber(String field, String value) {
            return FuhitoException.invalidValue("csv.bad_number", Map.of("field", field, "value", value));
        }

        Boolean booleanOf(String field) {
            return parseField(field, value -> parseBoolean(field, value));
        }

        private static Boolean parseBoolean(String field, String value) {
            String lower = value.toLowerCase(Locale.ROOT);
            if (TRUE.contains(lower)) {
                return true;
            }
            if (FALSE.contains(lower)) {
                return false;
            }
            throw FuhitoException.invalidValue("csv.bad_boolean", Map.of("field", field, "value", value));
        }

        private <T> T parseField(String field, Function<String, T> parse) {
            String value = textOf(field);
            return value == null ? null : parse.apply(value);
        }

        // The primary language of the cell, or else the stored one, which places the cells of the primary names.
        String primaryLanguage(Supplier<Optional<String>> stored) {
            String language = textOf("primaryLanguage");
            if (language == null && UNIT_NAMES.stream().anyMatch(field -> !isBlank(field))) {
                language = stored.get().orElse(null);
            }
            return language == null ? null : Checks.languageTag("primaryLanguage", language);
        }

        // The columns with no language set the primary names. A column like "name:en" sets the names of one
        // language, and "name:en" with #CLEAR removes them, so the other names of that language stay blank. The
        // import keeps the other names that are stored. The cells of a row give each language in one text.
        <T> Map<String, T> readNames(String primaryLanguage, List<String> fields, NameSetter<T> set) {
            List<String> given = fields.stream().filter(field -> !isBlank(field)).toList();
            Map<String, T> result = new LinkedHashMap<>();
            Set<String> removed = new HashSet<>();
            Map<String, String> others = new LinkedHashMap<>();
            Map<String, String> texts = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            if (!given.isEmpty() && primaryLanguage != null) {
                texts.put(primaryLanguage, primaryLanguage);
            }
            values.forEach((column, value) -> {
                int colon = column.indexOf(':');
                if (colon < 0 || value.isEmpty() || column.startsWith(ATTRIBUTE_COLUMN)) {
                    return;
                }
                String field = column.substring(0, colon);
                String language = Checks.languageTag(column, column.substring(colon + 1));
                if (!texts.computeIfAbsent(language, text -> language).equals(language)
                        || (language.equals(primaryLanguage) && given.contains(field))) {
                    throw FuhitoException.invalidValue("invalid.duplicate_language",
                            Map.of("field", headers.get(column), "value", language));
                }
                if (field.equals("name") && isClear(column)) {
                    removed.add(language);
                    result.put(language, null);
                } else {
                    others.put(column, language);
                    result.put(language, setName(result.get(language), language, field, column, set));
                }
            });
            given.forEach(field -> others.put(field, primaryLanguage));
            others.forEach((column, language) -> {
                if (removed.contains(language)) {
                    throw FuhitoException.invalidValue("csv.clear_conflict",
                            Map.of("field", headers.get(column), "value", language));
                }
            });
            if (given.isEmpty()) {
                return result.isEmpty() ? null : result;
            }
            if (primaryLanguage == null) {
                throw FuhitoException.invalidValue("invalid.required", Map.of("field", "primaryLanguage"));
            }
            T primary = result.get(primaryLanguage);
            for (String field : given) {
                primary = setName(primary, primaryLanguage, field, field, set);
            }
            result.put(primaryLanguage, primary);
            return result;
        }

        private <T> T setName(T names, String language, String field, String column, NameSetter<T> set) {
            if (isClear(column)) {
                cleared.add("names." + language + "." + field);
            }
            return set.withField(names, field, textOf(column));
        }
    }
}
