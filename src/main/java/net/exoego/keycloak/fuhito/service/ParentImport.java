package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.service.ImportReport.Outcome;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;

/**
 * The parents of org units in hierarchies of one document. A row gives the parent from the effective date. A row that
 * leaves out the parent keeps it, and null takes the unit out of the hierarchy.
 */
final class ParentImport {

    static final String ORG_UNIT_PARENTS = "orgUnitParents";

    private final OrgUnitService orgUnitService;
    private final OrgUnitStore orgUnits;
    private final ExternalIdService externalIds;
    private final LocalDate effectiveDate;
    private final SourceSystem defaultSource;
    private final ImportReport report;
    private final Set<String> seen = new HashSet<>();
    private final Runnable rowDone;

    ParentImport(OrgUnitService orgUnitService, OrgUnitStore orgUnits, ExternalIdService externalIds,
            LocalDate effectiveDate, SourceSystem defaultSource, ImportReport report, Runnable rowDone) {
        this.rowDone = rowDone;
        this.orgUnitService = orgUnitService;
        this.orgUnits = orgUnits;
        this.externalIds = externalIds;
        this.effectiveDate = effectiveDate;
        this.defaultSource = defaultSource;
        this.report = report;
    }

    void applyRows(List<ImportOrgUnitParentRow> rows) {
        report.startList(ORG_UNIT_PARENTS);
        for (int i = 0; i < rows.size(); i++) {
            try {
                report.countRow(ORG_UNIT_PARENTS, applyRow(EmptyValues.checkedRow(rows.get(i))));
            } catch (FuhitoException e) {
                report.addError(ORG_UNIT_PARENTS, i, e);
            }
            rowDone.run();
        }
    }

    private Outcome applyRow(ImportOrgUnitParentRow row) {
        HierarchyCode hierarchy = HierarchyCode.ofField("hierarchy", row.hierarchy());
        SourceSystem source = row.source() == null ? defaultSource : SourceSystem.ofField("source", row.source());
        if (row.orgUnitExternalId() != null && row.orgUnitId() != null) {
            throw FuhitoException.invalidValue("import.org_unit_twice",
                    Map.of("orgUnitExternalId", row.orgUnitExternalId(), "orgUnitId", row.orgUnitId()));
        }
        if (row.orgUnitExternalId() == null && row.orgUnitId() == null) {
            throw FuhitoException.invalidValue("invalid.required", Map.of("field", "orgUnitExternalId"));
        }
        OrgUnitId unitId = row.orgUnitId() != null ? requireKnown(row.orgUnitId(), "import.id_unknown", "id")
                : externalIds.resourceForWrite(IdKind.ORG_UNIT, source,
                ExternalId.ofOptionalField("orgUnitExternalId", row.orgUnitExternalId()))
                        .orElseThrow(() -> FuhitoException.invalidValue("import.org_unit_unknown",
                                Map.of("orgUnitExternalId", row.orgUnitExternalId())));
        // A parent keeps no source.
        ImportMatch.checkSource(unitId, null, row.source(), row.orgUnitExternalId(), row.parentExternalId());
        if (!seen.add(hierarchy.value() + "\u0000" + unitId)) {
            throw FuhitoException.invalidValue("import.duplicate_row",
                    Map.of("externalId", Objects.requireNonNullElse(row.orgUnitExternalId(), unitId)));
        }
        OrgUnitState before = orgUnitService.readService().getOrgUnit(unitId, effectiveDate, hierarchy);
        // A row that leaves out the parent keeps the stored one.
        boolean keeps = !row.givesKey("parentExternalId", row.parentExternalId())
                && !row.givesKey("parentId", row.parentId());
        OrgUnitId parentId = keeps ? before.parentId() : parentId(row, source);
        if (Objects.equals(before.parentId(), parentId)) {
            return Outcome.UNCHANGED;
        }
        report.addWrite(new OrgUnitWrite("/parent",
                orgUnitService.moveOrgUnit(unitId, parentId, effectiveDate, hierarchy)));
        return Outcome.CHANGED;
    }

    // Null for the parent takes the unit out of the hierarchy.
    private OrgUnitId parentId(ImportOrgUnitParentRow row, SourceSystem source) {
        if (row.parentExternalId() != null && row.parentId() != null) {
            throw FuhitoException.invalidValue("import.parent_twice",
                    Map.of("parentExternalId", row.parentExternalId(), "parentId", row.parentId()));
        }
        if (row.parentId() != null) {
            return requireKnown(row.parentId(), "import.parent_id_unknown", "parentId");
        }
        if (row.parentExternalId() == null) {
            return null;
        }
        return externalIds.resourceForWrite(IdKind.ORG_UNIT, source,
                ExternalId.ofOptionalField("parentExternalId", row.parentExternalId()))
                .orElseThrow(() -> FuhitoException.invalidValue("import.parent_unknown",
                        Map.of("parentExternalId", row.parentExternalId())));
    }

    private OrgUnitId requireKnown(OrgUnitId id, String error, String field) {
        if (orgUnits.findUnit(id).isEmpty()) {
            throw FuhitoException.invalidValue(error, Map.of(field, id));
        }
        return id;
    }
}
