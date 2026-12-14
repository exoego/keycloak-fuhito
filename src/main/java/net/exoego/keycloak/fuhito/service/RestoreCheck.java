package net.exoego.keycloak.fuhito.service;

import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.domain.ReportingLine;

/**
 * Checks an export before a restore writes it. A row may name only rows of the same export, so that a restore
 * never links to the rows of another realm, and fails with a clear error and not in the database. A row has no empty
 * value and no text that cannot be stored, as a row of an import, each of its texts fits its column, each of its
 * choices and names is one that a write takes, and its period ends after it starts. A write stores some values in one
 * form, and a restore stores a value as the export has it. So such a value must be in that form already. A time
 * must be in the form that an export gives, because a restore stores the moment and not the text. It must not be in
 * the future, because each time is of something that happened. An ID must be in the form that the extension gives to
 * a new resource, also where a row names another row by it.
 */
final class RestoreCheck {

    // Any rule will do for the check of the time settings of a unit.
    private static final BusinessDay.Rule ANY_DAY = new BusinessDay.Rule(ZoneOffset.UTC, LocalTime.MIDNIGHT);

    private static final Set<String> DATES = Set.of("validFrom", "validTo", "effectiveDate", "orderDate",
            "contractEndDate");

    // A time must be on a date that a write takes, in UTC.
    private static final Set<String> TIMES = Set.of("createdAt", "announcedAt", "maskedAt", "erasedAt");

    private final Set<String> refItems;
    private final Set<String> orgUnits;
    private final Set<String> people;
    private final Set<String> periodsOfService;
    private final Set<String> assignments;
    private final Set<String> qualifications;
    private final Set<String> lines;
    private final Set<String> roles;
    private final Set<String> orders;
    private final Set<String> refKinds;
    private final Set<String> hierarchies;
    private final Set<String> hierarchyCodes;
    private final Set<String> definitions;

    private RestoreCheck(RealmExport document) {
        refItems = ids(document.refItems(), RealmExport.Item::id);
        orgUnits = ids(document.orgUnits(), RealmExport.Unit::id);
        people = ids(document.people(), RealmExport.PersonRow::id);
        periodsOfService = ids(document.periodsOfService(), RealmExport.PeriodOfServiceRow::id);
        assignments = ids(document.assignments(), RealmExport.AssignmentRows::assignmentId);
        qualifications = ids(document.qualifications(), RealmExport.QualificationRow::id);
        lines = ids(document.reportingLines(), RealmExport.Line::id);
        roles = ids(document.unitRoles(), RealmExport.Role::id);
        orders = ids(document.changeOrders(), RealmExport.Order::id);
        refKinds = ids(document.refKinds(), RealmExport.Kind::id);
        hierarchies = ids(document.hierarchies(), RealmExport.HierarchyRow::id);
        // Every realm has the default hierarchy, so a link may name it with no row.
        hierarchyCodes = ids(document.hierarchies(), RealmExport.HierarchyRow::code);
        hierarchyCodes.add(Hierarchy.DEFAULT_CODE);
        definitions = ids(document.attributeDefinitions(), RealmExport.Definition::id);
    }

    /**
     * Requires every row of an export and every value that the table of a row needs, and requires that no value is an
     * empty text, a text of only spaces, an empty list, or a text that cannot be stored, as in a row of an import. A
     * text must fit its column, and a value that a write checks by a rule of its own, such as a code, a date, or a
     * name with no spaces around it, must pass the rule. A choice, such as the status of terms, and the names of a row
     * must be ones that a write takes. A time in another form than an export gives, such as a time with an offset,
     * fails too. So does a time in the future. So does an ID in another form than the extension gives to a new
     * resource, which is the text of a UUID in lower case. A version must be from 1 to
     * {@link RealmExport#LARGEST_VERSION}, so that a write can count it up.
     * The {@code validTo} of a row must be after its {@code validFrom}, as in a write. A row inside a row,
     * such as a version of an org unit, is named by its ID and by the list that {@code restore.id_taken} names for it.
     *
     * @param document the export
     * @param lengths gives the longest text of each field of a row of a list
     * @param now the time of the restore
     * @throws FuhitoException when a row or a needed value is missing, a value is empty, a text cannot be stored or
     *         is too long for its column, a value breaks its rule or is not in the form that a write stores, a time
     *         is not in the form that an export gives or is after {@code now}, a version is outside its range, a
     *         choice is unknown, the names
     *         break a rule of a write, or a period does not end after it starts. The error names the list, the ID of the row when it has one, and
     *         the field. For a choice and the names, {@code rule} names the error of the write.
     */
    static void requireValues(RealmExport document, Function<String, Map<String, Integer>> lengths, Instant now) {
        Values values = new Values(lengths, now);
        values.check("ref-kinds", document.refKinds(), "id", "code");
        values.check("ref-items", document.refItems(), "id", "kind", "code", "attributes");
        all(document.refItems()).forEach(i -> values.check("ref-item-names", i.versions(), "id"));
        values.check("attribute-definitions", document.attributeDefinitions(), "id", "target", "name", "type");
        values.check("hierarchies", document.hierarchies(), "id", "code", "name");
        values.check("org-units", document.orgUnits(), "id", "parents", "successors");
        for (RealmExport.Unit unit : all(document.orgUnits())) {
            values.check("org-unit-versions", unit.versions(), "id", "validFrom", "attributes");
            values.check("org-unit-parents", unit.parents(), "id", "hierarchy", "parentId", "validFrom");
            values.check("org-unit-successions", unit.successors(), "id", "successorId", "effectiveDate");
        }
        values.check("people", document.people(), "id", "attributes");
        values.check("periods-of-service", document.periodsOfService(), "id", "employmentId", "personId", "validFrom");
        all(document.periodsOfService()).forEach(e -> values.check("employment-terms", e.terms(), "id", "validFrom",
                "status", "attributes"));
        values.check("assignments", document.assignments(), "assignmentId");
        all(document.assignments()).forEach(a -> values.check("assignments", a.periods(), "rowId", "periodOfServiceId",
                "orgUnitId", "validFrom", "attributes"));
        values.check("reporting-lines", document.reportingLines(), "id", "assignmentId", "managerPersonId", "kind",
                "validFrom");
        values.check("unit-roles", document.unitRoles(), "id", "periodOfServiceId", "orgUnitId", "roleId", "validFrom");
        values.check("qualifications", document.qualifications(), "id", "personId", "kindId", "validFrom",
                "attributes");
        values.check("external-ids", document.externalIds(), "id", "resourceType", "resourceId", "source",
                "externalId");
        values.check("change-orders", document.changeOrders(), "id", "title", "effectiveDate", "createdAt");
        values.check("erasures", document.erasures(), "personId", "erasedAt");
        requireNames(document);
    }

    private static void requireNames(RealmExport document) {
        all(document.refKinds()).forEach(k -> names("ref-kinds", k.id(), k.names(),
                () -> RefKindName.checkedNames(k.primaryLanguage(), k.names())));
        for (RealmExport.Item item : all(document.refItems())) {
            all(item.versions()).forEach(n -> names("ref-item-names", n.id(), n.names(),
                    () -> RefItemName.checkedNames(n.primaryLanguage(), n.names())));
        }
        for (RealmExport.Unit unit : all(document.orgUnits())) {
            all(unit.versions()).forEach(v -> names("org-unit-versions", v.id(), v.names(),
                    () -> Localized.checkedValues(v.primaryLanguage(), v.names(),
                            (field, name) -> name.checkedAt(field))));
        }
        all(document.people()).forEach(p -> names("people", p.id(), p.names(),
                () -> PersonName.checkedNames(p.primaryLanguage(), p.names())));
    }

    // Only invalid.primary_language names no field, and it is about primaryLanguage. A write stores the names that
    // the check gives back. A person may have none.
    private static <T extends Record> void names(String list, String id, Map<String, T> names,
            Supplier<Localized<T>> check) {
        Localized<T> stored;
        try {
            stored = check.get();
        } catch (FuhitoException e) {
            throw RestoreRules.broken(list, id, e.messageParams().getOrDefault("field", "primaryLanguage"),
                    e.errorCode()).causedBy(e);
        }
        if (stored == null) {
            return;
        }
        names.forEach((tag, name) -> {
            T same = stored.byLanguage().get(tag);
            for (RecordComponent component : name.getClass().getRecordComponents()) {
                if (!Objects.equals(EmptyValues.valueOf(component, name), EmptyValues.valueOf(component, same))) {
                    throw RestoreRules.broken(list, id, "names." + tag + "." + component.getName(), null);
                }
            }
        });
    }

    private record Values(Function<String, Map<String, Integer>> lengths, Instant now) {

        // The needed fields have columns that are not null, or are lists that an export always gives, and the first
        // one is the ID of the row. A list in a row holds the rows of the row, maybe none. Each is checked as a row.
        <T extends Record> void check(String list, List<T> rows, String... needed) {
            Map<String, Integer> longest = lengths.apply(list);
            for (T row : all(rows)) {
                if (row == null) {
                    throw FuhitoException.invalidValue("restore.bad_value", Map.of("list", list));
                }
                Map<String, Object> fields = new LinkedHashMap<>();
                for (RecordComponent component : row.getClass().getRecordComponents()) {
                    fields.put(component.getName(), EmptyValues.valueOf(component, row));
                }
                Map<String, String> params = new HashMap<>(Map.of("list", list));
                Optional.ofNullable(fields.get(needed[0])).ifPresent(id -> params.put("id", id.toString()));
                for (String field : needed) {
                    if (fields.get(field) == null) {
                        params.put("field", field);
                        throw FuhitoException.invalidValue("restore.bad_value", params);
                    }
                }
                try {
                    EmptyValues.withoutEmptyValues(row, component -> component.getType() != List.class);
                } catch (FuhitoException e) {
                    Map<String, String> named = new HashMap<>(e.messageParams());
                    named.putAll(params);
                    throw new FuhitoException(e.failureReason(), e.errorCode(), named).causedBy(e);
                }
                fields.forEach((field, value) -> {
                    requireFit(params, field, value, longest.get(field), now);
                    if (value instanceof String text) {
                        RestoreRules.check(list, params.get("id"), field, () -> choice(list, field, text));
                    }
                });
                requireOrder(params, (String) fields.get("validFrom"), (String) fields.get("validTo"));
            }
        }
    }

    // Names with no start hold from the start, so any end fits them.
    private static void requireOrder(Map<String, String> params, String from, String to) {
        if (from == null || to == null) {
            return;
        }
        try {
            Checks.validPeriod(LocalDate.parse(from), LocalDate.parse(to));
        } catch (FuhitoException e) {
            Map<String, String> named = new HashMap<>(params);
            named.put("field", "validTo");
            throw FuhitoException.invalidValue("restore.bad_value", named).causedBy(e);
        }
    }

    // A text must fit its column, and a value that a write checks by a rule of its own must pass the rule. A write
    // stores the value that the rule gives back.
    private static void requireFit(Map<String, String> params, String field, Object value, Integer length,
            Instant now) {
        Map<String, String> named = new HashMap<>(params);
        named.put("field", field);
        if (value instanceof String text && length != null && !Checks.fitsColumn(text, length)) {
            throw FuhitoException.invalidValue("restore.bad_value", named);
        }
        Object stored;
        try {
            stored = rule(params.get("list"), field, value, now);
        } catch (FuhitoException | DateTimeException | IllegalArgumentException e) {
            throw FuhitoException.invalidValue("restore.bad_value", named).causedBy(e);
        }
        if (!Objects.equals(stored, value)) {
            throw FuhitoException.invalidValue("restore.bad_value", named);
        }
    }

    private static Object rule(String list, String field, Object value, Instant now) {
        if (value == null) {
            return null;
        }
        if (DATES.contains(field)) {
            Checks.optionalDate(field, (String) value);
        } else if (TIMES.contains(field)) {
            return time((String) value, now);
        } else if (field.equals("version")) {
            return version((Long) value);
        }
        return switch (list + "." + field) {
            case "ref-kinds.code", "ref-items.code", "hierarchies.code", "org-unit-versions.code", "org-units.source",
                    "people.source", "periods-of-service.source", "periods-of-service.staffNumber",
                    "assignments.source", "qualifications.source", "external-ids.source", "change-orders.number",
                    "change-orders.kind" ->
                    Checks.requiredCode(field, (String) value);
            case "hierarchies.name", "qualifications.number", "change-orders.title" ->
                    Checks.requiredName(field, (String) value);
            case "attribute-definitions.name" -> AttributeDefinitionService.name((String) value);
            case "external-ids.externalId" -> ExternalIdService.value((String) value);
            case "change-orders.externalReference" -> Checks.unpaddedText(field, (String) value);
            case "change-orders.note" -> ChangeOrderService.note((String) value);
            case "employment-terms.workPercent", "assignments.allocationPercent" ->
                    Checks.optionalPercent(field, (BigDecimal) value);
            case "org-units.timeZone" -> {
                ANY_DAY.withUnitSettings(Checks.unpaddedText(field, (String) value), null);
                yield value;
            }
            case "org-units.dayStart" -> {
                ANY_DAY.withUnitSettings(null, Checks.unpaddedText(field, (String) value));
                yield value;
            }
            default -> field.equals("id") || field.endsWith("Id") ? id((String) value) : value;
        };
    }

    // The extension makes every ID as a UUID, and other code relies on that form. A cursor joins its values with
    // "__", and a path names a resource by its ID. Java also reads 1-2-3-4-5 as a UUID, and gives it back in the one
    // form that the extension makes.
    private static String id(String value) {
        return UUID.fromString(value).toString();
    }

    // A write gives 1 to a new resource and counts it up by one.
    private static Long version(Long value) {
        if (value < 1 || value > RealmExport.LARGEST_VERSION) {
            throw FuhitoException.invalidValue("invalid.out_of_range", Map.of("field", "version", "min", "1",
                    "max", Long.toString(RealmExport.LARGEST_VERSION)));
        }
        return value;
    }

    // An export gives a time as Instant writes it, and PostgreSQL keeps microseconds. Each time is of something that
    // happened, such as an announcement, so no export has one in the future.
    private static String time(String value, Instant now) {
        Instant time = Instant.parse(value);
        Checks.inRange(LocalDate.ofInstant(time, ZoneOffset.UTC));
        if (time.isAfter(now)) {
            throw new DateTimeException(value + " is in the future");
        }
        return time.truncatedTo(ChronoUnit.MICROS).toString();
    }

    private static void choice(String list, String field, String value) {
        switch (list + "." + field) {
            case "attribute-definitions.target" ->
                    Checks.optionalEnum(field, AttributeDefinition.Target.class, value, null);
            case "attribute-definitions.type" ->
                    Checks.optionalEnum(field, AttributeDefinition.Type.class, value, null);
            case "employment-terms.status" -> Checks.optionalEnum(field, EmploymentStatus.class, value, null);
            case "reporting-lines.kind" -> Checks.optionalEnum(field, ReportingLine.Kind.class, value, null);
            case "external-ids.resourceType" -> Checks.optionalEnum(field, ExternalId.Kind.class, value, null);
            default -> {
            }
        }
    }

    /**
     * Requires that every reference of an export names a row of the same export. A parent link names its hierarchy by
     * code, and may name the default hierarchy with no row of it.
     *
     * @param document the export
     * @throws FuhitoException when a reference names a row that the export does not have
     */
    static void requireReferences(RealmExport document) {
        new RestoreCheck(document).check(document);
    }

    private void check(RealmExport document) {
        for (RealmExport.Unit unit : all(document.orgUnits())) {
            for (RealmExport.Version v : all(unit.versions())) {
                optional("org-units", "unitTypeId", v.unitTypeId(), refItems);
                optional("org-units", "workLocationId", v.workLocationId(), refItems);
                optional("org-units", "costCenterId", v.costCenterId(), refItems);
            }
            for (RealmExport.Parent p : all(unit.parents())) {
                required("org-units", "hierarchy", p.hierarchy(), hierarchyCodes);
                required("org-units", "parentId", p.parentId(), orgUnits);
            }
            all(unit.successors()).forEach(s -> required("org-units", "successorId", s.successorId(), orgUnits));
        }
        for (RealmExport.PeriodOfServiceRow e : all(document.periodsOfService())) {
            required("periods-of-service", "personId", e.personId(), people);
            if (e.externalEmployerId() == null) {
                required("periods-of-service", "employerId", e.employerId(), orgUnits);
            } else if (e.employerId() != null) {
                throw RestoreRules.broken("periods-of-service", e.id(), "externalEmployerId",
                        "period_of_service.employer_twice");
            } else {
                required("periods-of-service", "externalEmployerId", e.externalEmployerId(), refItems);
            }
            optional("periods-of-service", "endReasonId", e.endReasonId(), refItems);
            optional("periods-of-service", "continuesPeriodOfServiceId", e.continuesPeriodOfServiceId(),
                    periodsOfService);
            for (RealmExport.Terms t : all(e.terms())) {
                optional("periods-of-service", "employmentTypeId", t.employmentTypeId(), refItems);
                optional("periods-of-service", "gradeId", t.gradeId(), refItems);
                optional("periods-of-service", "leaveReasonId", t.leaveReasonId(), refItems);
            }
        }
        for (RealmExport.AssignmentRows a : all(document.assignments())) {
            for (RealmExport.Period p : all(a.periods())) {
                required("assignments", "periodOfServiceId", p.periodOfServiceId(), periodsOfService);
                required("assignments", "orgUnitId", p.orgUnitId(), orgUnits);
                optional("assignments", "jobTitleId", p.jobTitleId(), refItems);
                optional("assignments", "occupationId", p.occupationId(), refItems);
                optional("assignments", "kindId", p.kindId(), refItems);
                optional("assignments", "workLocationId", p.workLocationId(), refItems);
                optional("assignments", "costCenterId", p.costCenterId(), refItems);
            }
        }
        for (RealmExport.Line l : all(document.reportingLines())) {
            required("reporting-lines", "assignmentId", l.assignmentId(), assignments);
            required("reporting-lines", "managerPersonId", l.managerPersonId(), people);
        }
        for (RealmExport.Role r : all(document.unitRoles())) {
            required("unit-roles", "periodOfServiceId", r.periodOfServiceId(), periodsOfService);
            required("unit-roles", "orgUnitId", r.orgUnitId(), orgUnits);
            required("unit-roles", "roleId", r.roleId(), refItems);
        }
        for (RealmExport.QualificationRow q : all(document.qualifications())) {
            required("qualifications", "personId", q.personId(), people);
            required("qualifications", "kindId", q.kindId(), refItems);
        }
        for (RealmExport.ExternalIdRow x : all(document.externalIds())) {
            Set<String> named = switch (Optional.ofNullable(x.resourceType()).orElse("")) {
                case "ORG_UNIT" -> orgUnits;
                case "PERSON" -> people;
                case "PERIOD_OF_SERVICE" -> periodsOfService;
                case "ASSIGNMENT" -> assignments;
                case "QUALIFICATION" -> qualifications;
                case "REPORTING_LINE" -> lines;
                case "UNIT_ROLE" -> roles;
                case "CHANGE_ORDER" -> orders;
                case "REF_ITEM" -> refItems;
                case "REF_KIND" -> refKinds;
                case "HIERARCHY" -> hierarchies;
                case "ATTRIBUTE_DEFINITION" -> definitions;
                default -> Set.of();
            };
            required("external-ids", "resourceId", x.resourceId(), named);
        }
    }

    private static void optional(String list, String field, String value, Set<String> known) {
        if (value != null) {
            required(list, field, value, known);
        }
    }

    private static void required(String list, String field, String value, Set<String> known) {
        if (value == null || !known.contains(value)) {
            throw FuhitoException.invalidValue("restore.reference_unknown",
                    Map.of("list", list, "field", field, "value", String.valueOf(value)));
        }
    }

    private static <T> Set<String> ids(List<T> rows, Function<T, String> id) {
        Set<String> ids = new HashSet<>();
        all(rows).forEach(row -> ids.add(id.apply(row)));
        return ids;
    }

    private static <T> List<T> all(List<T> rows) {
        return rows == null ? List.of() : rows;
    }
}
