package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.UnitRoleCode;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.service.ImportReport.Outcome;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;

/**
 * The roles over org units of one document. A row is matched by source and external ID, or by ID. The period of
 * service, the org unit, the role, whether it covers the units below, and the start do not change for a stored role. A
 * new role fails while another role of the same period of service, org unit, and role holds on the same dates, as in
 * {@code POST /unit-roles}.
 */
final class UnitRoleImport {

    static final String UNIT_ROLES = "unitRoles";

    private record Role(ImportUnitRoleRow row, SourceSystem source, PeriodOfServiceId periodOfServiceId,
            OrgUnitId orgUnitId, UnitRoleCode code, boolean below, Optional<UnitRole> stored) {
    }

    private final UnitRoleService roles;
    private final PeriodOfServiceStore periodsOfService;
    private final ExternalIdService externalIds;
    private final LocalDate date;
    private final SourceSystem defaultSource;
    private final ImportReport report;
    private final ImportMatch<UnitRoleId> match;
    private final Runnable rowDone;

    UnitRoleImport(UnitRoleService roles, PeriodOfServiceStore periodsOfService, ImportRun run) {
        this.rowDone = run.rowDone();
        this.roles = roles;
        this.periodsOfService = periodsOfService;
        this.externalIds = run.externalIds();
        this.date = run.effectiveDate();
        this.defaultSource = run.defaultSource();
        this.report = run.report();
        this.match = new ImportMatch<>(run.externalIds(), IdKind.UNIT_ROLE);
    }

    void applyRows(List<ImportUnitRoleRow> rows) {
        report.startList(UNIT_ROLES);
        // New roles go last, so that the row that ends a role can come before or after the row of the next one.
        Map<Integer, Role> added = new LinkedHashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            try {
                Role role = resolveRole(EmptyValues.checkedRow(rows.get(i)));
                if (role.stored().isEmpty()) {
                    added.put(i, role);
                } else {
                    report.countRow(UNIT_ROLES, changeStored(role.stored().get(), role.row()));
                }
            } catch (FuhitoException e) {
                report.addError(UNIT_ROLES, i, e);
            }
            rowDone.run();
        }
        for (Map.Entry<Integer, Role> entry : added.entrySet()) {
            try {
                report.countRow(UNIT_ROLES, addNew(entry.getValue()));
            } catch (FuhitoException e) {
                report.addError(UNIT_ROLES, entry.getKey(), e);
            }
            rowDone.run();
        }
    }

    private Role resolveRole(ImportUnitRoleRow row) {
        SourceSystem source = row.source() == null ? defaultSource : SourceSystem.ofField("source", row.source());
        Optional<UnitRoleService.View> stored = match.findStored(source, row.id(),
                ExternalId.ofOptionalField("externalId", row.externalId()),
                id -> roles.findUnitRole(id).isPresent()).flatMap(roles::findUnitRole);
        PeriodOfServiceId periodOfServiceId = periodOfServiceId(row, source, stored);
        OrgUnitId orgUnitId = orgUnitId(row, source, stored);
        UnitRoleCode role = row.role() != null ? CodeKind.UNIT_ROLE.ofField("role", row.role())
                : stored.filter(view -> !row.isNull("role"))
                .map(UnitRoleService.View::code)
                .orElseThrow(() -> FuhitoException.invalidValue("invalid.required", Map.of("field", "role")));
        boolean below = row.givesKey("includesDescendants", row.includesDescendants())
                ? Boolean.TRUE.equals(row.includesDescendants())
                : stored.map(view -> view.role().includesDescendants()).orElse(false);
        stored.ifPresent(view -> {
            UnitRoleId id = view.role().id();
            ImportMatch.checkSource(id, null, row.source(), row.externalId(), row.periodOfServiceExternalId(),
                    row.orgUnitExternalId());
            ImportMatch.checkFixed(id, "periodOfServiceId", view.role().periodOfServiceId(), periodOfServiceId);
            ImportMatch.checkFixed(id, "orgUnitId", view.role().orgUnitId(), orgUnitId);
            ImportMatch.checkFixed(id, "role", view.code(), role);
            ImportMatch.checkFixed(id, "includesDescendants", view.role().includesDescendants(), below);
            ImportMatch.checkFixed(row, id, "validFrom", view.role().period().from(), row.validFrom());
        });
        return new Role(row, source, periodOfServiceId, orgUnitId, role, below, stored.map(UnitRoleService.View::role));
    }

    // With no end of its own, a role ends with its period of service.
    private Outcome changeStored(UnitRole before, ImportUnitRoleRow row) {
        LocalDate end = before.period().to();
        LocalDate validTo = row.givenOr("validTo", row.validTo(), end);
        if (validTo == null) {
            if (Objects.equals(end,
                    periodsOfService.findById(before.periodOfServiceId()).orElseThrow().period().to())) {
                return Outcome.UNCHANGED;
            }
            report.addWrite(new UnitRoleWrite(false, "/end", roles.removeEnd(before.id())));
            return Outcome.CHANGED;
        }
        if (validTo.equals(end)) {
            return Outcome.UNCHANGED;
        }
        report.addWrite(new UnitRoleWrite(false, "/end", roles.endUnitRole(before.id(), validTo)));
        return Outcome.CHANGED;
    }

    private Outcome addNew(Role role) {
        ImportUnitRoleRow row = role.row();
        report.addWrite(new UnitRoleWrite(true, "",
                match.createWithId(role.source(), ExternalId.ofOptionalField("externalId", row.externalId()),
                () -> roles.addUnitRole(role.periodOfServiceId(), role.orgUnitId(), role.code(), role.below(),
                        row.validFrom() == null ? date : row.validFrom(), row.validTo()),
                view -> view.role().id())));
        return Outcome.CREATED;
    }

    private PeriodOfServiceId periodOfServiceId(ImportUnitRoleRow row, SourceSystem source,
            Optional<UnitRoleService.View> stored) {
        if (row.periodOfServiceExternalId() != null && row.periodOfServiceId() != null) {
            throw FuhitoException.invalidValue("import.period_of_service_twice", Map.of(
                    "periodOfServiceExternalId", row.periodOfServiceExternalId(),
                    "periodOfServiceId", row.periodOfServiceId().value()));
        }
        if (row.periodOfServiceId() != null) {
            return row.periodOfServiceId();
        }
        if (row.periodOfServiceExternalId() == null) {
            return stored.filter(view -> !row.isNull("periodOfServiceExternalId") && !row.isNull("periodOfServiceId"))
                    .map(view -> view.role().periodOfServiceId()).orElseThrow(() -> FuhitoException.invalidValue(
                            "invalid.required", Map.of("field", "periodOfServiceExternalId")));
        }
        return externalIds.resourceForWrite(IdKind.PERIOD_OF_SERVICE, source,
                ExternalId.ofOptionalField("periodOfServiceExternalId", row.periodOfServiceExternalId()))
                .orElseThrow(() -> FuhitoException.invalidValue("import.period_of_service_unknown",
                        Map.of("periodOfServiceExternalId", row.periodOfServiceExternalId())));
    }

    private OrgUnitId orgUnitId(ImportUnitRoleRow row, SourceSystem source, Optional<UnitRoleService.View> stored) {
        if (row.orgUnitExternalId() != null && row.orgUnitId() != null) {
            throw FuhitoException.invalidValue("import.org_unit_twice",
                    Map.of("orgUnitExternalId", row.orgUnitExternalId(), "orgUnitId", row.orgUnitId()));
        }
        if (row.orgUnitId() != null) {
            return row.orgUnitId();
        }
        if (row.orgUnitExternalId() == null) {
            return stored.filter(view -> !row.isNull("orgUnitExternalId") && !row.isNull("orgUnitId"))
                    .map(view -> view.role().orgUnitId()).orElseThrow(() -> FuhitoException.invalidValue(
                            "invalid.required", Map.of("field", "orgUnitExternalId")));
        }
        return externalIds.resourceForWrite(IdKind.ORG_UNIT, source,
                ExternalId.ofOptionalField("orgUnitExternalId", row.orgUnitExternalId()))
                .orElseThrow(() -> FuhitoException.invalidValue("import.org_unit_unknown",
                        Map.of("orgUnitExternalId", row.orgUnitExternalId())));
    }
}
