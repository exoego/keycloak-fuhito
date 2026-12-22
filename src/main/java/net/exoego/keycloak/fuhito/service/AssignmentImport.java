package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition.Target;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.service.ImportReport.Outcome;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * The list of assignments of one document. The writes of the list come into the report in the order in which its
 * rows are applied, once the new assignments are stored.
 */
final class AssignmentImport {

    private static final String ASSIGNMENTS = "assignments";

    private final PeopleImport document;
    private final ListIds ids;
    private final AssignmentService service;
    private final AttributeRules rules;
    private final AssignmentBatch batch;
    private final Map<AssignmentId, Optional<AssignmentView>> stored = new HashMap<>();
    private final Map<OrgUnitId, Boolean> units = new HashMap<>();
    private final List<Supplier<Write>> writes = new ArrayList<>();
    private final Map<AssignmentId, AssignmentView> views = new HashMap<>();
    // The other assignments whose read each assignment of the batch changed.
    private final Map<AssignmentId, List<PropagatedChange>> propagated = new HashMap<>();

    AssignmentImport(PeopleImport document) {
        this.document = document;
        this.ids = new ListIds(document.externalIds);
        this.service = document.people.assignmentService().rememberingReads();
        this.rules = service.attributeRules();
        this.batch = service.startBatch(
                (source, value) -> ids.resourceOf(IdKind.ASSIGNMENT, source, value));
    }

    void applyRows(List<ImportAssignmentRow> rows) {
        // A row that ends or gives up the primary flag is applied before a row that takes the flag.
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.comparing(i -> rows.get(i) != null && rows.get(i).validTo() == null
                && Boolean.TRUE.equals(rows.get(i).primary())));
        document.report.startList(ASSIGNMENTS);
        readAhead(rows);
        Set<String> seen = new HashSet<>();
        Map<Integer, Outcome> outcomes = new HashMap<>();
        for (int i : order) {
            try {
                ImportAssignmentRow row = EmptyValues.checkedRow(rows.get(i));
                document.requireFirst(seen, row.source(), ExternalId.ofOptionalField("externalId", row.externalId()),
                        ExtensionId.textOf(row.id()));
                outcomes.put(i, applyRow(row));
            } catch (FuhitoException e) {
                document.report.addError(ASSIGNMENTS, i, e);
            }
            document.rowDone.run();
        }
        batch.storePending();
        outcomes.values().forEach(outcome -> document.report.countRow(ASSIGNMENTS, outcome));
        views.putAll(batch.readViews());
        propagated.putAll(batch.changedBy());
        writes.forEach(write -> document.report.addWrite(write.get()));
        document.rowDone.run();
    }

    // The stored assignments that the rows name. The periods of service with the rows of their assignments, and the org
    // units, of the new ones.
    private void readAhead(List<ImportAssignmentRow> rows) {
        List<ImportAssignmentRow> given = rows.stream().filter(EmptyValues::rowPasses).toList();
        for (ImportAssignmentRow row : given) {
            SourceSystem source = document.sourceOf(row.source());
            ids.wantId(IdKind.ASSIGNMENT, source, ExternalId.ofOptionalField("externalId", row.externalId()))
                    .wantId(IdKind.PERIOD_OF_SERVICE, source,
                    ExternalId.ofOptionalField("periodOfServiceExternalId", row.periodOfServiceExternalId()))
                    .wantId(IdKind.ORG_UNIT, source,
                    ExternalId.ofOptionalField("orgUnitExternalId", row.orgUnitExternalId()));
        }
        ids.readWanted();
        List<Set<AssignmentId>> named = given.stream()
                .map(row -> document.namedRecords(ids, row.id(), IdKind.ASSIGNMENT, row.source(),
                        ExternalId.ofOptionalField("externalId", row.externalId())))
                .toList();
        Set<AssignmentId> assignmentIds = new HashSet<>();
        named.forEach(assignmentIds::addAll);
        Map<AssignmentId, AssignmentView> found = service.findAll(assignmentIds);
        assignmentIds.forEach(id -> stored.put(id, Optional.ofNullable(found.get(id))));
        Set<PeriodOfServiceId> periodOfServiceIds = new HashSet<>();
        Set<OrgUnitId> orgUnitIds = new HashSet<>();
        for (int i = 0; i < given.size(); i++) {
            ImportAssignmentRow row = given.get(i);
            if (row.periodOfServiceId() != null) {
                periodOfServiceIds.add(row.periodOfServiceId());
            }
            named.get(i).stream().filter(found::containsKey).forEach(id -> periodOfServiceIds.add(
                    found.get(id).rows().getFirst().row().periodOfServiceId()));
            if (named.get(i).stream().noneMatch(found::containsKey)) {
                document.namedRecords(ids, null, IdKind.PERIOD_OF_SERVICE, row.source(),
                                ExternalId.ofOptionalField("periodOfServiceExternalId",
                                row.periodOfServiceExternalId()))
                        .forEach(periodOfServiceIds::add);
                document.namedRecords(ids, row.orgUnitId(), IdKind.ORG_UNIT,
                        row.source(),
                        ExternalId.ofOptionalField("orgUnitExternalId",
                        row.orgUnitExternalId())).forEach(orgUnitIds::add);
            }
        }
        batch.readAhead(periodOfServiceIds, orgUnitIds);
    }

    private Optional<AssignmentView> findAssignment(AssignmentId id) {
        return stored.computeIfAbsent(id, key -> {
            batch.storePending();
            return Optional.ofNullable(service.findAll(List.of(key)).get(key));
        });
    }

    private Outcome applyRow(ImportAssignmentRow row) {
        SourceSystem source = document.sourceOf(row.source());
        String name = row.externalId() == null ? ExtensionId.textOf(row.id()) : row.externalId();
        Optional<AssignmentId> storedId = row.id() == null
                ? ids.resourceForWrite(IdKind.ASSIGNMENT, source,
                ExternalId.ofOptionalField("externalId", row.externalId()))
                : Optional.of(byId(row, source));
        Optional<Assignment> firstRow = storedId.map(id -> findAssignment(id).orElseThrow().rows().getFirst().row());
        PeriodOfServiceId periodOfServiceId = periodOfServiceId(row, source, firstRow);
        OrgUnitId orgUnitId = orgUnitId(row, source, firstRow);
        if (storedId.isEmpty()) {
            LocalDate from = row.validFrom() == null ? document.effectiveDate : row.validFrom();
            AssignmentValues values = new AssignmentValues(periodOfServiceId, orgUnitId, from, row.validTo(),
                    CodeKind.JOB_TITLE.ofOptionalField("jobTitle", row.jobTitle()),
                    CodeKind.OCCUPATION.ofOptionalField("occupation", row.occupation()),
                    CodeKind.ASSIGNMENT_KIND.ofOptionalField("kind", row.kind()),
                    CodeKind.WORK_LOCATION.ofOptionalField("workLocation", row.workLocation()),
                    CodeKind.COST_CENTER.ofOptionalField("costCenter", row.costCenter()), row.head(),
                    row.primary(), false, row.allocationPercent(), row.displayOrder(),
                    Merged.mergeAttributes(row, row.attributes(), null, rules, Target.ASSIGNMENT),
                    ExternalId.ofOptionalField("externalId", row.externalId()),
                    source);
            AssignmentId id = ids.createWithId(IdKind.ASSIGNMENT, source,
                    ExternalId.ofOptionalField("externalId", row.externalId()), () -> batch.addAssignment(values),
                    Function.identity());
            writes.add(() -> new AssignmentWrite(true, "", views.get(id),
                    propagated.getOrDefault(id, List.of())));
            return Outcome.CREATED;
        }
        AssignmentId id = storedId.get();
        AssignmentView before = findAssignment(id).orElseThrow();
        Assignment first = before.rows().getFirst().row();
        if (!first.periodOfServiceId().equals(periodOfServiceId) || !first.orgUnitId().equals(orgUnitId)) {
            throw FuhitoException.dataConflict("import.assignment_mismatch", Map.of("externalId", name));
        }
        ImportMatch.checkFixed(row, id, "validFrom", before.period().from(), row.validFrom());
        boolean changed = false;
        LocalDate storedEnd = before.period().to();
        LocalDate validTo = row.givenOr("validTo", row.validTo(), storedEnd);
        LocalDate date = document.effectiveDate;
        boolean endsBefore = !before.period().endsAfter(date);
        if (!endsBefore) {
            boolean later = before.period().from().isAfter(date);
            LocalDate on = later ? before.period().from() : date;
            AssignmentView.Row current = before.rows().stream()
                    .filter(r -> r.row().period().containsDate(on))
                    .findFirst()
                    .orElseThrow(() -> FuhitoException.notFound("assignment.not_valid_on",
                            Map.of("id", id, "date", date.toString())));
            AssignmentValues wanted = mergeDetails(row, current);
            if (!sameDetails(wanted, current)) {
                if (later) {
                    throw FuhitoException.notFound("assignment.not_valid_on",
                            Map.of("id", id, "date", date.toString()));
                }
                if (Objects.equals(validTo, storedEnd)) {
                    batch.changeDetails(before.rows().stream().map(AssignmentView.Row::row).toList(), wanted);
                    stored.remove(id);
                    writes.add(() -> new AssignmentWrite(false, "/details", views.get(id),
                            propagated.getOrDefault(id, List.of())));
                } else {
                    recordWrite("/details", first, () -> service.changeDetails(id, wanted));
                }
                changed = true;
            }
        }
        // With no end of its own, an assignment ends with its period of service.
        if (validTo == null && !Objects.equals(storedEnd,
                batch.periodOfService(first.periodOfServiceId()).orElseThrow().period().to())) {
            recordWrite("/end", first, () -> service.removeEnd(id));
            changed = true;
        } else if (validTo != null && !validTo.equals(storedEnd)) {
            recordWrite("/end", first, () -> service.endAssignment(id, validTo));
            changed = true;
        }
        return changed ? Outcome.CHANGED : Outcome.UNCHANGED;
    }

    private AssignmentValues mergeDetails(ImportAssignmentRow row, AssignmentView.Row current) {
        Assignment stored = current.row();
        return new AssignmentValues(null, null, document.effectiveDate, null,
                row.givenCodeOr("jobTitle", CodeKind.JOB_TITLE, row.jobTitle(), current.jobTitle()),
                row.givenCodeOr("occupation", CodeKind.OCCUPATION, row.occupation(), current.occupation()),
                row.givenCodeOr("kind", CodeKind.ASSIGNMENT_KIND, row.kind(), current.kind()),
                row.givenCodeOr("workLocation", CodeKind.WORK_LOCATION, row.workLocation(),
                        current.places().workLocation()),
                row.givenCodeOr("costCenter", CodeKind.COST_CENTER, row.costCenter(), current.places().costCenter()),
                row.givenOr("head", row.head(), stored.head()), row.givenOr("primary", row.primary(), stored.primary()),
                false, row.givenOr("allocationPercent", row.allocationPercent(), stored.allocationPercent()),
                row.givenOr("displayOrder", row.displayOrder(), stored.displayOrder()),
                Merged.mergeAttributes(row, row.attributes(), stored.attributes(), rules, Target.ASSIGNMENT), null,
                null);
    }

    private void recordWrite(String suffix, Assignment first, Supplier<AssignmentService.Written> write) {
        batch.storePending();
        AssignmentService.Written after = write.get();
        stored.remove(first.assignmentId());
        batch.forgetStoredRows(first.periodOfServiceId());
        writes.add(() -> new AssignmentWrite(false, suffix, after.view(), after.propagated()));
        after.others().forEach(other -> writes.add(() -> other));
    }

    // A row with an ID changes that assignment. An external ID beside it must be one of that assignment.
    private AssignmentId byId(ImportAssignmentRow row, SourceSystem source) {
        AssignmentId id = row.id();
        AssignmentView view = findAssignment(row.id())
                .orElseThrow(() -> FuhitoException.invalidValue("import.id_unknown", Map.of("id", id)));
        ImportMatch.checkSource(id, view.rows().getFirst().row().source(), row.source(), row.externalId(),
                row.periodOfServiceExternalId(), row.orgUnitExternalId());
        PeopleImport.requireNames(ids, IdKind.ASSIGNMENT, row.id(), source,
                ExternalId.ofOptionalField("externalId", row.externalId()));
        return row.id();
    }

    // A row of a stored assignment that leaves out the period of service keeps the stored one.
    private PeriodOfServiceId periodOfServiceId(ImportAssignmentRow row, SourceSystem source,
            Optional<Assignment> stored) {
        if (row.periodOfServiceExternalId() != null && row.periodOfServiceId() != null) {
            throw FuhitoException.invalidValue("import.period_of_service_twice",
                    Map.of("periodOfServiceExternalId", row.periodOfServiceExternalId(),
                            "periodOfServiceId", row.periodOfServiceId()));
        }
        if (row.periodOfServiceId() != null) {
            PeriodOfServiceId id = row.periodOfServiceId();
            if (batch.periodOfService(id).isEmpty()) {
                throw FuhitoException.invalidValue("import.id_unknown", Map.of("id", id));
            }
            return id;
        }
        if (!row.givesKey("periodOfServiceExternalId", row.periodOfServiceExternalId())
                && !row.isNull("periodOfServiceId")
                && stored.isPresent()) {
            return stored.get().periodOfServiceId();
        }
        ExternalId externalId = ExternalId.ofField("periodOfServiceExternalId", row.periodOfServiceExternalId());
        return ids.resourceForWrite(IdKind.PERIOD_OF_SERVICE, source, externalId)
                .orElseThrow(() -> FuhitoException.invalidValue("import.period_of_service_unknown",
                        Map.of("periodOfServiceExternalId", externalId)));
    }

    // A row of a stored assignment that leaves out the org unit keeps the stored one.
    private OrgUnitId orgUnitId(ImportAssignmentRow row, SourceSystem source, Optional<Assignment> stored) {
        if (row.orgUnitExternalId() != null && row.orgUnitId() != null) {
            throw FuhitoException.invalidValue("import.org_unit_twice",
                    Map.of("orgUnitExternalId", row.orgUnitExternalId(), "orgUnitId", row.orgUnitId()));
        }
        if (row.orgUnitId() != null) {
            OrgUnitId id = row.orgUnitId();
            if (!units.computeIfAbsent(id, unit -> document.orgUnits.findUnit(unit).isPresent())) {
                throw FuhitoException.invalidValue("import.id_unknown", Map.of("id", id));
            }
            return id;
        }
        if (!row.givesKey("orgUnitExternalId", row.orgUnitExternalId()) && !row.isNull("orgUnitId")
                && stored.isPresent()) {
            return stored.get().orgUnitId();
        }
        ExternalId externalId = ExternalId.ofField("orgUnitExternalId", row.orgUnitExternalId());
        return ids.resourceForWrite(IdKind.ORG_UNIT, source, externalId)
                .orElseThrow(() -> FuhitoException.invalidValue("import.org_unit_unknown",
                        Map.of("orgUnitExternalId", externalId)));
    }

    private static boolean sameDetails(AssignmentValues wanted, AssignmentView.Row current) {
        Assignment stored = current.row();
        return Objects.equals(wanted.jobTitle(), current.jobTitle())
                && Objects.equals(wanted.occupation(), current.occupation())
                && Objects.equals(wanted.kind(), current.kind())
                && Objects.equals(wanted.workLocation(), current.places().workLocation())
                && Objects.equals(wanted.costCenter(), current.places().costCenter())
                && Boolean.TRUE.equals(wanted.head()) == stored.head()
                && Boolean.TRUE.equals(wanted.primary()) == stored.primary()
                && PeopleImport.sameNumber(wanted.allocationPercent(), stored.allocationPercent())
                && (wanted.displayOrder() == null ? 0 : wanted.displayOrder()) == stored.displayOrder()
                && (wanted.attributes() == null ? Map.of() : wanted.attributes()).equals(stored.attributes());
    }
}
