package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition.Target;
import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.service.ImportReport.Outcome;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * The org units of one document. A parent is applied before its children, wherever it is in the list. The list reads
 * what its rows name with one read for each kind, and stores its new units together. A row that changes a stored
 * unit first stores the new units of the rows before it, so that its checks see them. The writes of the list come
 * into the report in the order in which its rows are applied, once the new units are stored.
 */
final class OrgUnitImport {

    private static final String ORG_UNITS = "orgUnits";

    private final OrgUnitService orgUnitService;
    private final AttributeRules rules;
    private final NewOrgUnits units;
    private final ListIds ids;
    private final ImportService.Organizations organizations;
    private final LocalDate effectiveDate;
    private final SourceSystem defaultSource;
    private final List<ImportOrgUnitRow> rows;
    private final ImportReport report;
    private final Map<String, Integer> rowByKey = new HashMap<>();
    private final Map<Integer, OrgUnitId> unitIdByRow = new HashMap<>();
    private final Set<Integer> done = new HashSet<>();
    private final Set<Integer> failed = new HashSet<>();
    private final Set<Integer> running = new HashSet<>();
    private final List<Ending> endings = new ArrayList<>();
    private final List<Supplier<Write>> writes = new ArrayList<>();
    private final Runnable rowDone;

    // An end with successors waits for every row, because a successor can come later in the document.
    private record Ending(int index, OrgUnitId unitId, SourceSystem source, LocalDate validTo, ImportOrgUnitRow row) {
    }

    OrgUnitImport(OrgUnitService orgUnitService, ExternalIdService externalIds,
            ImportService.Organizations organizations, LocalDate effectiveDate, SourceSystem defaultSource,
            List<ImportOrgUnitRow> rows, ImportReport report, Runnable rowDone) {
        this.rowDone = rowDone;
        this.orgUnitService = orgUnitService.rememberingReads();
        this.rules = this.orgUnitService.attributeRules();
        this.ids = new ListIds(externalIds);
        this.units = this.orgUnitService.newOrgUnits(
                (source, value) -> ids.resourceOf(IdKind.ORG_UNIT, source, value));
        this.organizations = organizations;
        this.effectiveDate = effectiveDate;
        this.defaultSource = defaultSource;
        this.rows = rows;
        this.report = report;
    }

    void applyRows() {
        report.startList(ORG_UNITS);
        for (int i = 0; i < rows.size(); i++) {
            ImportOrgUnitRow row = rows.get(i);
            if (row == null || (row.externalId() == null && row.id() == null)) {
                failRow(i, FuhitoException.invalidValue("invalid.required", Map.of("field", "externalId")));
            } else if (rowByKey.putIfAbsent(keyOf(row), i) != null) {
                failRow(i, FuhitoException.invalidValue("import.duplicate_row", Map.of("externalId", nameOf(row))));
            } else {
                try {
                    EmptyValues.checkedRow(row);
                } catch (FuhitoException e) {
                    failRow(i, e);
                }
            }
            if (EmptyValues.rowPasses(row)) {
                ids.wantId(IdKind.ORG_UNIT, sourceOf(row), ExternalId.ofOptionalField("externalId", row.externalId()))
                        .wantId(IdKind.ORG_UNIT, sourceOf(row),
                        ExternalId.ofOptionalField("parentExternalId", row.parentExternalId()));
                successorExternalIds(row).forEach(successor -> ids.wantId(IdKind.ORG_UNIT,
                        sourceOf(row), successor));
            }
        }
        ids.readWanted();
        readAhead();
        for (int i = 0; i < rows.size(); i++) {
            applyRowAt(i);
            rowDone.run();
        }
        units.insertNew();
        writes.forEach(write -> report.addWrite(write.get()));
        rowDone.run();
        for (Ending ending : endings) {
            applySuccession(ending);
            rowDone.run();
        }
    }

    // The stored units that the rows name by ID and by an ID of another system, and the codes of the rows.
    private void readAhead() {
        Set<OrgUnitId> named = new HashSet<>();
        Set<OrgUnitCode> codes = new HashSet<>();
        for (ImportOrgUnitRow row : rows) {
            if (!EmptyValues.rowPasses(row)) {
                continue;
            }
            List<ExternalId> externalIds = new ArrayList<>(successorExternalIds(row));
            externalIds.add(ExternalId.ofOptionalField("externalId", row.externalId()));
            externalIds.add(ExternalId.ofOptionalField("parentExternalId", row.parentExternalId()));
            externalIds.stream().filter(Objects::nonNull).forEach(externalId -> ids.resourceOf(
                    IdKind.ORG_UNIT, sourceOf(row), externalId).ifPresent(named::add));
            List<OrgUnitId> given = new ArrayList<>(Optional.ofNullable(row.successorIds()).orElse(List.of()));
            given.add(row.id());
            given.add(row.parentId());
            given.stream().filter(Objects::nonNull).forEach(named::add);
            // A code with a bad form fails in its own row.
            if (Checks.isCode(row.code())) {
                codes.add(new OrgUnitCode(row.code()));
            }
        }
        units.readAhead(named, codes);
    }

    private static List<ExternalId> successorExternalIds(ImportOrgUnitRow row) {
        return Optional.ofNullable(row.successorExternalIds()).orElse(List.of()).stream()
                .map(text -> ExternalId.ofField("successorExternalIds", text))
                .toList();
    }

    private static boolean hasSuccessors(ImportOrgUnitRow row) {
        return (row.successorExternalIds() != null && !row.successorExternalIds().isEmpty())
                || (row.successorIds() != null && !row.successorIds().isEmpty());
    }

    // A unit that ended on the same date with the same successors stays as it is, so a document can come again.
    private void applySuccession(Ending ending) {
        if (failed.contains(ending.index())) {
            return;
        }
        try {
            List<OrgUnitId> successors = successorIds(ending.row(), ending.source());
            LocalDate end = lastDay(ending.unitId());
            if (end == null) {
                report.addWrite(new OrgUnitWrite(false, "/end", units.runWrite(ending.unitId(),
                        () -> orgUnitService.succeedOrgUnit(ending.unitId(), ending.validTo(), successors))));
                report.addWrite(new SuccessionWrite(ending.unitId(),
                        orgUnitService.readService().successionsOf(ending.unitId())));
                return;
            }
            Set<OrgUnitId> stored = new HashSet<>();
            orgUnitService.readService().successionsOf(ending.unitId()).successors().stream()
                    .filter(link -> link.effectiveDate().equals(end))
                    .forEach(link -> stored.add(link.successorId()));
            if (!end.equals(ending.validTo()) || !stored.equals(new HashSet<>(successors))) {
                throw FuhitoException.dataConflict("import.successors_differ", Map.of("id", ending.unitId(),
                        "validTo", end.toString()));
            }
        } catch (FuhitoException e) {
            failRow(ending.index(), e);
        }
    }

    private List<OrgUnitId> successorIds(ImportOrgUnitRow row, SourceSystem source) {
        List<OrgUnitId> found = new ArrayList<>();
        for (ExternalId externalId : successorExternalIds(row)) {
            found.add(ids.resourceForWrite(IdKind.ORG_UNIT, source, externalId)
                    .orElseThrow(() -> FuhitoException.invalidValue("import.successor_unknown",
                            Map.of("successorExternalId", externalId))));
        }
        for (OrgUnitId successor : Optional.ofNullable(row.successorIds()).orElse(List.of())) {
            OrgUnitId id = Checks.requiredValue("successorIds", successor);
            if (units.findUnit(id).isEmpty()) {
                throw FuhitoException.invalidValue("import.id_unknown", Map.of("id", id));
            }
            found.add(id);
        }
        return found;
    }

    private SourceSystem sourceOf(ImportOrgUnitRow row) {
        return row.source() == null ? defaultSource : SourceSystem.ofField("source", row.source());
    }

    // A row with no external ID names a stored unit by its ID.
    private String keyOf(ImportOrgUnitRow row) {
        return row.externalId() == null ? "\\u0000id\\u0000" + ExtensionId.textOf(row.id())
                : (row.source() == null ? defaultSource.value() : row.source()) + "\\u0000" + row.externalId();
    }

    private static String nameOf(ImportOrgUnitRow row) {
        return row.externalId() == null ? ExtensionId.textOf(row.id()) : row.externalId();
    }

    private void failRow(int index, FuhitoException error) {
        failed.add(index);
        done.add(index);
        report.addError(ORG_UNITS, index, error);
    }

    private void applyRowAt(int index) {
        if (done.contains(index)) {
            return;
        }
        if (!running.add(index)) {
            throw FuhitoException.invalidValue("import.parent_cycle",
                    Map.of("externalId", nameOf(rows.get(index))));
        }
        try {
            ImportOrgUnitRow row = rows.get(index);
            // The parent of a row is in the default hierarchy. The list orgUnitParents gives the others.
            Checks.fixedValue("hierarchy", HierarchyCode.DEFAULT.value(), row.hierarchy());
            SourceSystem source = sourceOf(row);
            OrgUnitId parentId = parentId(row, source);
            report.countRow(ORG_UNITS, applyRow(index, row, source, parentId));
        } catch (FuhitoException e) {
            failRow(index, e);
        } finally {
            running.remove(index);
            done.add(index);
        }
    }

    // Applies the parent row first when the parent is in the same document.
    private OrgUnitId parentId(ImportOrgUnitRow row, SourceSystem source) {
        if (row.parentExternalId() != null && row.parentId() != null) {
            throw FuhitoException.invalidValue("import.parent_twice",
                    Map.of("parentExternalId", row.parentExternalId(), "parentId", row.parentId()));
        }
        if (row.parentExternalId() == null) {
            OrgUnitId parentId = row.parentId();
            if (parentId != null && units.findUnit(parentId).isEmpty()) {
                throw FuhitoException.invalidValue("import.parent_id_unknown", Map.of("parentId", parentId));
            }
            return parentId;
        }
        ids.requireSource(source);
        Integer parentRow = rowByKey.get(source.value() + "\\u0000" + row.parentExternalId());
        if (parentRow != null) {
            applyRowAt(parentRow);
            if (failed.contains(parentRow)) {
                throw FuhitoException.invalidValue("import.parent_failed",
                        Map.of("parentExternalId", row.parentExternalId()));
            }
            return unitIdByRow.get(parentRow);
        }
        return ids.resourceOf(IdKind.ORG_UNIT, source,
                ExternalId.ofOptionalField("parentExternalId", row.parentExternalId()))
                .orElseThrow(() -> FuhitoException.invalidValue("import.parent_unknown",
                        Map.of("parentExternalId", row.parentExternalId())));
    }

    private Outcome applyRow(int index, ImportOrgUnitRow row, SourceSystem source, OrgUnitId parentId) {
        boolean succeeds = hasSuccessors(row);
        Optional<OrgUnitId> stored = findStored(row, source);
        if (stored.isEmpty()) {
            if (succeeds && row.validTo() == null) {
                throw FuhitoException.invalidValue("invalid.required", Map.of("field", "validTo"));
            }
            NewOrgUnit request = new NewOrgUnit(OrgUnitCode.ofOptionalField("code", row.code()),
                    LanguageTags.ofOptionalField("primaryLanguage", row.primaryLanguage()),
                    Merged.mergeNames(row, row.names(), null, Merged.UNIT_NAMES),
                    CodeKind.UNIT_TYPE.ofOptionalField("unitType", row.unitType()),
                    CodeKind.WORK_LOCATION.ofOptionalField("workLocation", row.workLocation()),
                    CodeKind.COST_CENTER.ofOptionalField("costCenter", row.costCenter()), parentId,
                    row.validFrom() == null ? effectiveDate : row.validFrom(),
                    row.displayOrder(), Merged.mergeAttributes(row, row.attributes(), null, rules, Target.ORG_UNIT),
                    ExternalId.ofOptionalField("externalId", row.externalId()), source);
            OrgUnitId id = ids.createWithId(IdKind.ORG_UNIT, source,
                    ExternalId.ofOptionalField("externalId", row.externalId()), () -> units.createOrgUnit(request),
                    state -> state.unit().id()).unit().id();
            unitIdByRow.put(index, id);
            writes.add(() -> new OrgUnitWrite(true, "", units.firstState(id)));
            applyOrganizationLink(id, row);
            applyTimeSettings(id, row);
            if (succeeds) {
                endings.add(new Ending(index, id, source, row.validTo(), row));
            } else if (row.validTo() != null) {
                recordWrite("/end", id, () -> orgUnitService.endOrgUnit(id, row.validTo()));
            }
            return Outcome.CREATED;
        }
        OrgUnitId id = stored.get();
        unitIdByRow.put(index, id);
        List<OrgUnitVersion> versions = units.versionsOf(id);
        LocalDate end = versions.getLast().period().to();
        LocalDate first = versions.getFirst().period().from();
        ImportMatch.checkFixed(row, id, "validFrom", first, row.validFrom());
        LocalDate validTo = row.givenOr("validTo", row.validTo(), end);
        if (succeeds && validTo == null) {
            throw FuhitoException.invalidValue("invalid.required", Map.of("field", "validTo"));
        }
        if (!succeeds && end != null && clearsSuccessors(row)
                && !orgUnitService.readService().successionsOf(id).successors().isEmpty()) {
            throw FuhitoException.dataConflict("import.successors_differ",
                    Map.of("id", id, "validTo", lastDay(id).toString()));
        }
        // A row that leaves out the parent keeps the stored one.
        boolean keepsParent = !row.givesKey("parentExternalId", row.parentExternalId())
                && !row.givesKey("parentId", row.parentId());
        boolean changed = false;
        // A unit that ended by the effective date keeps its details. One that starts later can only come again as
        // it is, for example in the document that made it.
        if (first.isAfter(effectiveDate)) {
            OrgUnitState onFirst = units.stateOn(id, first);
            OrgUnitId parent = keepsParent ? onFirst.parentId() : parentId;
            if (!quietlySame(row, onFirst) || !Objects.equals(parent, onFirst.parentId())) {
                throw FuhitoException.notFound("org_unit.not_valid_on",
                        Map.of("id", id, "date", effectiveDate.toString()));
            }
        } else if (end == null || end.isAfter(effectiveDate)) {
            OrgUnitState before = units.stateOn(id, effectiveDate);
            changed = applyDetailsAndParent(row, before, keepsParent ? before.parentId() : parentId);
        }
        changed |= applyOrganizationLink(id, row);
        changed |= applyTimeSettings(id, row);
        if (succeeds) {
            endings.add(new Ending(index, id, source, validTo, row));
            changed |= lastDay(id) == null;
        } else if (validTo == null && lastDay(id) != null) {
            recordWrite("/end", id, () -> orgUnitService.removeEnd(id));
            changed = true;
        } else if (validTo != null && !validTo.equals(lastDay(id))) {
            recordWrite("/end", id, () -> orgUnitService.endOrgUnit(id, validTo));
            changed = true;
        }
        return changed ? Outcome.CHANGED : Outcome.UNCHANGED;
    }

    private boolean applyDetailsAndParent(ImportOrgUnitRow row, OrgUnitState before, OrgUnitId parent) {
        OrgUnitId id = before.unit().id();
        boolean moves = !Objects.equals(parent, before.parentId());
        // A unit that becomes a rollup unit leaves its parent first. A rollup unit has no parent.
        if (moves && parent == null) {
            recordPropagatingWrite("/parent", id, () -> orgUnitService.moveOrgUnit(id, null, effectiveDate));
        }
        OrgUnitChange details = mergeDetails(row, before);
        boolean differs = !sameDetails(details, before);
        if (differs) {
            recordPropagatingWrite("", id, () -> orgUnitService.changeDetails(id, details));
        }
        if (moves && parent != null) {
            recordPropagatingWrite("/parent", id, () -> orgUnitService.moveOrgUnit(id, parent, effectiveDate));
        }
        return differs || moves;
    }

    private static boolean clearsSuccessors(ImportOrgUnitRow row) {
        return row.givesKey("successorExternalIds", row.successorExternalIds())
                || row.givesKey("successorIds", row.successorIds());
    }

    // A row with an ID changes that unit. An external ID beside it must be one of that unit.
    private Optional<OrgUnitId> findStored(ImportOrgUnitRow row, SourceSystem source) {
        if (row.id() == null) {
            return ids.resourceForWrite(IdKind.ORG_UNIT, source,
                    ExternalId.ofOptionalField("externalId", row.externalId()));
        }
        OrgUnitId id = row.id();
        OrgUnit unit = units.findUnit(id)
                .orElseThrow(() -> FuhitoException.invalidValue("import.id_unknown", Map.of("id", id)));
        ImportMatch.checkSource(id, unit.source(), row.source(), row.externalId(), row.parentExternalId(),
                row.successorExternalIds());
        if (row.externalId() != null && !ids.resourceOf(IdKind.ORG_UNIT, source,
                ExternalId.ofOptionalField("externalId", row.externalId()))
                .equals(Optional.of(id))) {
            throw FuhitoException.invalidValue("import.id_mismatch", Map.of("id", id, "externalId", row.externalId()));
        }
        return Optional.of(id);
    }

    private boolean applyTimeSettings(OrgUnitId id, ImportOrgUnitRow row) {
        if (!row.givesKey("timeZone", row.timeZone()) && !row.givesKey("dayStart", row.dayStart())) {
            return false;
        }
        OrgUnit unit = units.findUnit(id).orElseThrow();
        ZoneId zone = row.givenOr("timeZone", BusinessDay.unitZoneOf(row.timeZone()), unit.timeZone());
        String start = row.givenOr("dayStart", row.dayStart(), unit.dayStart());
        if (Objects.equals(zone, unit.timeZone()) && Objects.equals(start, unit.dayStart())) {
            return false;
        }
        OrgUnit changed = units.runWrite(id, () -> orgUnitService.setTime(id, zone, start));
        Write write = new TimeSettingsWrite(id, changed.timeZone(), changed.dayStart(), changed.version());
        writes.add(() -> write);
        return true;
    }

    // A link decides who is a member of the organization, so the caller must manage the old and the new one.
    private boolean applyOrganizationLink(OrgUnitId id, ImportOrgUnitRow row) {
        String alias = row.organizationAlias();
        if (!row.givesKey("organizationAlias", alias)) {
            return false;
        }
        OrganizationId wanted = alias == null ? null : organizations.directory().idOfAlias(alias).orElseThrow(
                () -> FuhitoException.invalidValue("import.organization_unknown", Map.of("alias", alias)));
        OrganizationId current = units.findUnit(id).orElseThrow().keycloakOrganizationId();
        if (Objects.equals(current, wanted)) {
            return false;
        }
        if (current != null) {
            organizations.manage().accept(current);
        }
        if (wanted != null) {
            organizations.manage().accept(wanted);
        }
        OrgUnit linked = units.runWrite(id, () -> wanted == null ? organizations.links().unlinkOrganization(id)
                : organizations.links().linkOrganization(id, wanted));
        Write write = new OrganizationLinkWrite(id, wanted, linked.version());
        writes.add(() -> write);
        return true;
    }

    private LocalDate lastDay(OrgUnitId id) {
        return units.versionsOf(id).getLast().period().to();
    }

    private OrgUnitChange mergeDetails(ImportOrgUnitRow row, OrgUnitState stored) {
        OrgUnitVersion version = stored.version();
        return new OrgUnitChange(effectiveDate,
                row.givenOr("code", OrgUnitCode.ofOptionalField("code", row.code()), version.code()),
                row.givenOr("primaryLanguage", LanguageTags.ofOptionalField("primaryLanguage", row.primaryLanguage()),
                        version.names().primaryLanguage()),
                Merged.mergeNames(row, row.names(), version.names().byLanguage(), Merged.UNIT_NAMES),
                row.givenCodeOr("unitType", CodeKind.UNIT_TYPE, row.unitType(), stored.unitType()),
                row.givenCodeOr("workLocation", CodeKind.WORK_LOCATION, row.workLocation(),
                        stored.places().workLocation()),
                row.givenCodeOr("costCenter", CodeKind.COST_CENTER, row.costCenter(), stored.places().costCenter()),
                row.givenOr("displayOrder", row.displayOrder(), version.displayOrder()),
                Merged.mergeAttributes(row, row.attributes(), version.attributes(), rules, Target.ORG_UNIT));
    }

    // A bad value is not the same as what is stored.
    private boolean quietlySame(ImportOrgUnitRow row, OrgUnitState stored) {
        try {
            return sameDetails(mergeDetails(row, stored), stored);
        } catch (FuhitoException e) {
            return false;
        }
    }

    private static boolean sameDetails(OrgUnitChange wanted, OrgUnitState before) {
        var version = before.version();
        return Objects.equals(wanted.code(), version.code())
                && OrgUnitName.checkedNames(wanted.primaryLanguage(), wanted.names())
                        .equals(version.names())
                && Objects.equals(wanted.unitType(), before.unitType())
                && Objects.equals(wanted.workLocation(), before.places().workLocation())
                && Objects.equals(wanted.costCenter(), before.places().costCenter())
                && (wanted.displayOrder() == null ? 0 : wanted.displayOrder()) == version.displayOrder()
                && (wanted.attributes() == null ? Map.of() : wanted.attributes()).equals(version.attributes());
    }

    private void recordWrite(String suffix, OrgUnitId id, Supplier<OrgUnitState> write) {
        OrgUnitState after = units.runWrite(id, write);
        writes.add(() -> new OrgUnitWrite(false, suffix, after));
    }

    private void recordPropagatingWrite(String suffix, OrgUnitId id, Supplier<OrgUnitService.Written> write) {
        OrgUnitService.Written after = units.runWrite(id, write);
        writes.add(() -> new OrgUnitWrite(suffix, after));
    }
}
