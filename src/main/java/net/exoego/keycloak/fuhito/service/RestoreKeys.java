package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;

/**
 * Checks that the rows of an export keep the unique keys and the rules of the periods of the database. A restore
 * checks them before it writes, so that a row that breaks one fails with an error that names it. An export never
 * has such rows, because every write keeps the rules.
 */
final class RestoreKeys {

    /**
     * The IDs of the rows of a list, in the order of the export.
     *
     * @param list the list of an export, or a part of one such as {@code org-unit-versions}
     * @param field the field of a row that has its ID
     * @param ids the IDs
     */
    record Ids(String list, String field, List<String> ids) {
    }

    private record Child<T>(ExtensionId parentId, T row) {
    }

    private record Dated(ExtensionId id, Object group, ValidPeriod period) {
    }

    private RestoreKeys() {
    }

    /**
     * Returns the IDs of every list that a restore writes. An assignment has its own ID and one for each row.
     *
     * @param document the export
     * @return the IDs of each list
     */
    static List<Ids> idsOfLists(RealmExport document) {
        List<RealmExport.Unit> units = orEmpty(document.orgUnits());
        List<RealmExport.AssignmentRows> assignments = orEmpty(document.assignments());
        return List.of(
                idsOf("ref-kinds", "id", document.refKinds(), RealmExport.ExportRefKind::id),
                idsOf("ref-items", "id", document.refItems(), RealmExport.Item::id),
                idsOf("ref-item-names", "id", flatRows(document.refItems(), RealmExport.Item::versions),
                        RealmExport.ItemNames::id),
                idsOf("attribute-definitions", "id", document.attributeDefinitions(), RealmExport.Definition::id),
                idsOf("hierarchies", "id", document.hierarchies(), RealmExport.HierarchyRow::id),
                idsOf("org-units", "id", units, RealmExport.Unit::id),
                idsOf("org-unit-versions", "id", flatRows(units, RealmExport.Unit::versions), RealmExport.Version::id),
                idsOf("org-unit-parents", "id", flatRows(units, RealmExport.Unit::parents), RealmExport.Parent::id),
                idsOf("org-unit-successions", "id", flatRows(units, RealmExport.Unit::successors),
                        RealmExport.Succession::id),
                idsOf("people", "id", document.people(), RealmExport.PersonRow::id),
                idsOf("person-names", "id", flatRows(document.people(), RealmExport.PersonRow::versions),
                        RealmExport.PersonRowNames::id),
                idsOf("periods-of-service", "id", document.periodsOfService(), RealmExport.PeriodOfServiceRow::id),
                // Several periods of service share an employment, so its ID counts once.
                new Ids("periods-of-service", "employmentId", orEmpty(document.periodsOfService()).stream()
                        .map(RealmExport.PeriodOfServiceRow::employmentId).map(ExtensionId::textOf).distinct()
                        .toList()),
                idsOf("period-of-service-terms", "id",
                        flatRows(document.periodsOfService(), RealmExport.PeriodOfServiceRow::terms),
                        RealmExport.Terms::id),
                idsOf("assignments", "assignmentId", assignments, RealmExport.AssignmentRows::assignmentId),
                idsOf("assignments", "rowId", flatRows(assignments, RealmExport.AssignmentRows::periods),
                        RealmExport.Period::rowId),
                idsOf("reporting-lines", "id", document.reportingLines(), RealmExport.Line::id),
                idsOf("unit-roles", "id", document.unitRoles(), RealmExport.Role::id),
                idsOf("qualifications", "id", document.qualifications(), RealmExport.QualificationRow::id),
                idsOf("external-ids", "id", document.externalIds(), RealmExport.ExternalIdRow::id),
                idsOf("change-orders", "id", document.changeOrders(), RealmExport.Order::id));
    }

    /**
     * Requires that no two rows of an export have the same ID or the same unique key, and that no two rows that the
     * database keeps apart are valid on the same date.
     *
     * @param document the export, with every value that its tables need, only dates that can be read, and only
     *        periods that end after they start
     * @throws FuhitoException when two rows have the same ID or key, or overlap. The error names the list, the ID of
     *         the row, the field, and the other row.
     */
    static void checkDocument(RealmExport document) {
        for (Ids ids : idsOfLists(document)) {
            checkUnique(ids.list(), ids.field(), ids.ids(), Function.identity(), Function.identity());
        }
        checkUnique("erasures", "personId", orEmpty(document.erasures()), textOf(RealmExport.Erasure::personId),
                RealmExport.Erasure::personId);
        checkUnique("ref-kinds", "code", orEmpty(document.refKinds()), textOf(RealmExport.ExportRefKind::id),
                RealmExport.ExportRefKind::code);
        checkUnique("ref-items", "code", orEmpty(document.refItems()), textOf(RealmExport.Item::id),
                i -> List.of(i.kind(), i.code()));
        checkUnique("attribute-definitions", "name", orEmpty(document.attributeDefinitions()),
                textOf(RealmExport.Definition::id), d -> List.of(d.target(), d.name()));
        checkUnique("hierarchies", "code", orEmpty(document.hierarchies()), textOf(RealmExport.HierarchyRow::id),
                RealmExport.HierarchyRow::code);
        checkUnique("org-unit-successions", "successorId", childrenOf(document.orgUnits(), RealmExport.Unit::id,
                RealmExport.Unit::successors), c -> c.row().id().value(),
                c -> List.of(c.parentId(), c.row().successorId()));
        checkUnique("change-orders", "number", orEmpty(document.changeOrders()), textOf(RealmExport.Order::id),
                RealmExport.Order::number);
        List<RealmExport.ExternalIdRow> externalIds = orEmpty(document.externalIds());
        checkUnique("external-ids", "externalId", externalIds, textOf(RealmExport.ExternalIdRow::id),
                x -> List.of(x.resourceType(), x.source(), x.externalId()));
        checkUnique("external-ids", "source", externalIds, textOf(RealmExport.ExternalIdRow::id),
                x -> List.of(x.resourceType(), x.resourceId(), x.source()));
        requireApart(document);
    }

    private static void requireApart(RealmExport document) {
        checkApart("ref-item-names", "validFrom", childrenOf(document.refItems(), RealmExport.Item::id,
                RealmExport.Item::versions).stream()
                .map(c -> toDated(c.row().id(), c.parentId(), c.row().validFrom(), c.row().validTo())));
        checkApart("person-names", "validFrom", childrenOf(document.people(), RealmExport.PersonRow::id,
                RealmExport.PersonRow::versions).stream()
                .map(c -> toDated(c.row().id(), c.parentId(), c.row().validFrom(), c.row().validTo())));
        List<Child<RealmExport.Version>> versions = childrenOf(document.orgUnits(), RealmExport.Unit::id,
                RealmExport.Unit::versions);
        checkApart("org-unit-versions", "validFrom", versions.stream()
                .map(c -> toDated(c.row().id(), c.parentId(), c.row().validFrom(), c.row().validTo())));
        checkApart("org-unit-versions", "code", versions.stream()
                .map(c -> toDated(c.row().id(), c.row().code(), c.row().validFrom(), c.row().validTo())));
        checkApart("org-unit-parents", "hierarchy", childrenOf(document.orgUnits(), RealmExport.Unit::id,
                RealmExport.Unit::parents).stream().map(c -> toDated(c.row().id(),
                List.of(c.parentId(), c.row().hierarchy()), c.row().validFrom(), c.row().validTo())));
        checkApart("period-of-service-terms", "validFrom", childrenOf(document.periodsOfService(),
                RealmExport.PeriodOfServiceRow::id, RealmExport.PeriodOfServiceRow::terms).stream()
                .map(c -> toDated(c.row().id(), c.parentId(), c.row().validFrom(), c.row().validTo())));
        List<Child<RealmExport.Period>> rows = childrenOf(document.assignments(),
                RealmExport.AssignmentRows::assignmentId, RealmExport.AssignmentRows::periods);
        checkApart("assignments", "validFrom", rows.stream()
                .map(c -> toDated(c.row().rowId(), c.parentId(), c.row().validFrom(), c.row().validTo())));
        checkApart("assignments", "primary", rows.stream().filter(c -> c.row().primary())
                .map(c -> toDated(c.row().rowId(), c.row().periodOfServiceId(), c.row().validFrom(),
                        c.row().validTo())));
        checkApart("unit-roles", "roleId", orEmpty(document.unitRoles()).stream().map(r -> toDated(r.id(),
                List.of(r.periodOfServiceId(), r.orgUnitId(), r.roleId()), r.validFrom(), r.validTo())));
    }

    /**
     * Returns the error of a row that has the same key as another row.
     *
     * @param list the list
     * @param id the ID of the row
     * @param field the field of the key
     * @param other the ID of the other row
     * @return the error
     */
    static FuhitoException duplicateError(String list, String id, String field, String other) {
        return FuhitoException.invalidValue("restore.duplicate", Map.of("list", list, "id", id, "field", field,
                "other", other));
    }

    // A null is no key, as in the database.
    private static <T> void checkUnique(String list, String field, List<T> rows, Function<T, String> id,
            Function<T, ?> key) {
        Map<Object, String> first = new HashMap<>();
        for (T row : rows) {
            Object value = key.apply(row);
            String other = value == null ? null : first.putIfAbsent(value, id.apply(row));
            if (other != null) {
                throw duplicateError(list, id.apply(row), field, other);
            }
        }
    }

    // Two rows of a group must not share a date. Sorted by their starts, each row must end before the next starts.
    private static void checkApart(String list, String field, Stream<Dated> rows) {
        Map<Object, List<Dated>> groups = new LinkedHashMap<>();
        rows.filter(row -> row.group() != null)
                .forEach(row -> groups.computeIfAbsent(row.group(), group -> new ArrayList<>()).add(row));
        for (List<Dated> group : groups.values()) {
            group.sort(Comparator.comparing((Dated row) -> row.period().from()));
            for (int i = 1; i < group.size(); i++) {
                if (group.get(i - 1).period().overlapsPeriod(group.get(i).period())) {
                    throw FuhitoException.invalidValue("restore.overlap", Map.of("list", list,
                            "id", group.get(i).id(), "field", field, "other", group.get(i - 1).id()));
                }
            }
        }
    }

    // Names with no start hold from the start.
    private static Dated toDated(ExtensionId id, Object group, LocalDate from, LocalDate to) {
        return new Dated(id, group, new ValidPeriod(Objects.requireNonNullElse(from, LocalDate.MIN), to));
    }

    private static <T> Ids idsOf(String list, String field, List<T> rows, Function<T, ? extends ExtensionId> id) {
        return new Ids(list, field, orEmpty(rows).stream().map(textOf(id)).toList());
    }

    private static <T> Function<T, String> textOf(Function<T, ? extends ExtensionId> id) {
        return row -> ExtensionId.textOf(id.apply(row));
    }

    private static <P, T> List<T> flatRows(List<P> parents, Function<P, List<T>> rows) {
        return orEmpty(parents).stream().flatMap(p -> orEmpty(rows.apply(p)).stream()).toList();
    }

    private static <P, T> List<Child<T>> childrenOf(List<P> parents, Function<P, ? extends ExtensionId> id,
            Function<P, List<T>> rows) {
        return orEmpty(parents).stream()
                .flatMap(p -> orEmpty(rows.apply(p)).stream().map(row -> new Child<>(id.apply(p), row)))
                .toList();
    }

    private static <T> List<T> orEmpty(List<T> rows) {
        return rows == null ? List.of() : rows;
    }
}
