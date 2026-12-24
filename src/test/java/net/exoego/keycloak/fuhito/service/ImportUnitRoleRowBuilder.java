package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;

/** The values of an import row of a unit role that a test gives by name. */
record ImportUnitRoleRowBuilder(
        UnitRoleId id,
        String externalId,
        String periodOfServiceExternalId,
        PeriodOfServiceId periodOfServiceId,
        String orgUnitExternalId,
        OrgUnitId orgUnitId,
        String role,
        Boolean includesDescendants,
        LocalDate validFrom,
        LocalDate validTo) {

    ImportUnitRoleRowBuilder withId(UnitRoleId value) {
        return new ImportUnitRoleRowBuilder(value, externalId, periodOfServiceExternalId, periodOfServiceId,
                orgUnitExternalId, orgUnitId, role, includesDescendants, validFrom, validTo);
    }

    ImportUnitRoleRowBuilder withExternalId(String value) {
        return new ImportUnitRoleRowBuilder(id, value, periodOfServiceExternalId, periodOfServiceId, orgUnitExternalId,
                orgUnitId, role, includesDescendants, validFrom, validTo);
    }

    ImportUnitRoleRowBuilder withPeriodOfServiceExternalId(String value) {
        return new ImportUnitRoleRowBuilder(id, externalId, value, periodOfServiceId, orgUnitExternalId, orgUnitId,
                role, includesDescendants, validFrom, validTo);
    }

    ImportUnitRoleRowBuilder withPeriodOfServiceId(PeriodOfServiceId value) {
        return new ImportUnitRoleRowBuilder(id, externalId, periodOfServiceExternalId, value, orgUnitExternalId,
                orgUnitId, role, includesDescendants, validFrom, validTo);
    }

    ImportUnitRoleRowBuilder withOrgUnitExternalId(String value) {
        return new ImportUnitRoleRowBuilder(id, externalId, periodOfServiceExternalId, periodOfServiceId, value,
                orgUnitId, role, includesDescendants, validFrom, validTo);
    }

    ImportUnitRoleRowBuilder withOrgUnitId(OrgUnitId value) {
        return new ImportUnitRoleRowBuilder(id, externalId, periodOfServiceExternalId, periodOfServiceId,
                orgUnitExternalId, value, role, includesDescendants, validFrom, validTo);
    }

    ImportUnitRoleRowBuilder withRole(String value) {
        return new ImportUnitRoleRowBuilder(id, externalId, periodOfServiceExternalId, periodOfServiceId,
                orgUnitExternalId, orgUnitId, value, includesDescendants, validFrom, validTo);
    }

    ImportUnitRoleRowBuilder withIncludesDescendants(Boolean value) {
        return new ImportUnitRoleRowBuilder(id, externalId, periodOfServiceExternalId, periodOfServiceId,
                orgUnitExternalId, orgUnitId, role, value, validFrom, validTo);
    }

    ImportUnitRoleRowBuilder withValidFrom(LocalDate value) {
        return new ImportUnitRoleRowBuilder(id, externalId, periodOfServiceExternalId, periodOfServiceId,
                orgUnitExternalId, orgUnitId, role, includesDescendants, value, validTo);
    }

    ImportUnitRoleRowBuilder withValidTo(LocalDate value) {
        return new ImportUnitRoleRowBuilder(id, externalId, periodOfServiceExternalId, periodOfServiceId,
                orgUnitExternalId, orgUnitId, role, includesDescendants, validFrom, value);
    }

    ImportUnitRoleRow toRow() {
        return new ImportUnitRoleRow(id, null, externalId, periodOfServiceExternalId, periodOfServiceId,
                orgUnitExternalId, orgUnitId, role, includesDescendants, validFrom, validTo, Set.of());
    }
}
