package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;

/** The values of an import row of an org unit that a test gives by name. */
record ImportOrgUnitRowBuilder(
        String source,
        String externalId,
        String code,
        String primaryLanguage,
        Map<String, OrgUnitName> names,
        String unitType,
        String parentExternalId,
        OrgUnitId parentId,
        Integer displayOrder,
        Map<String, Object> attributes,
        LocalDate validFrom,
        LocalDate validTo,
        OrgUnitId id,
        List<String> successorExternalIds,
        List<OrgUnitId> successorIds,
        String organizationAlias,
        String timeZone,
        String dayStart,
        String workLocation,
        String costCenter) {

    ImportOrgUnitRowBuilder withSource(String value) {
        return new ImportOrgUnitRowBuilder(value, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, attributes, validFrom, validTo, id, successorExternalIds, successorIds,
                organizationAlias, timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withExternalId(String value) {
        return new ImportOrgUnitRowBuilder(source, value, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, attributes, validFrom, validTo, id, successorExternalIds, successorIds,
                organizationAlias, timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withCode(String value) {
        return new ImportOrgUnitRowBuilder(source, externalId, value, primaryLanguage, names, unitType,
                parentExternalId, parentId, displayOrder, attributes, validFrom, validTo, id, successorExternalIds,
                successorIds, organizationAlias, timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withPrimaryLanguage(String value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, value, names, unitType, parentExternalId, parentId,
                displayOrder, attributes, validFrom, validTo, id, successorExternalIds, successorIds, organizationAlias,
                timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withNames(Map<String, OrgUnitName> value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, value, unitType, parentExternalId,
                parentId, displayOrder, attributes, validFrom, validTo, id, successorExternalIds, successorIds,
                organizationAlias, timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withUnitType(String value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, value, parentExternalId,
                parentId, displayOrder, attributes, validFrom, validTo, id, successorExternalIds, successorIds,
                organizationAlias, timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withParentExternalId(String value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, unitType, value, parentId,
                displayOrder, attributes, validFrom, validTo, id, successorExternalIds, successorIds, organizationAlias,
                timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withParentId(OrgUnitId value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                value, displayOrder, attributes, validFrom, validTo, id, successorExternalIds, successorIds,
                organizationAlias, timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withDisplayOrder(Integer value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, value, attributes, validFrom, validTo, id, successorExternalIds, successorIds,
                organizationAlias, timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withAttributes(Map<String, Object> value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, value, validFrom, validTo, id, successorExternalIds, successorIds,
                organizationAlias, timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withValidFrom(LocalDate value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, attributes, value, validTo, id, successorExternalIds, successorIds,
                organizationAlias, timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withValidTo(LocalDate value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, attributes, validFrom, value, id, successorExternalIds, successorIds,
                organizationAlias, timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withId(OrgUnitId value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, attributes, validFrom, validTo, value, successorExternalIds, successorIds,
                organizationAlias, timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withSuccessorExternalIds(List<String> value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, attributes, validFrom, validTo, id, value, successorIds, organizationAlias,
                timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withSuccessorIds(List<OrgUnitId> value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, attributes, validFrom, validTo, id, successorExternalIds, value,
                organizationAlias, timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withOrganizationAlias(String value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, attributes, validFrom, validTo, id, successorExternalIds, successorIds, value,
                timeZone, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withTimeZone(String value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, attributes, validFrom, validTo, id, successorExternalIds, successorIds,
                organizationAlias, value, dayStart, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withDayStart(String value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, attributes, validFrom, validTo, id, successorExternalIds, successorIds,
                organizationAlias, timeZone, value, workLocation, costCenter);
    }

    ImportOrgUnitRowBuilder withWorkLocation(String value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, attributes, validFrom, validTo, id, successorExternalIds, successorIds,
                organizationAlias, timeZone, dayStart, value, costCenter);
    }

    ImportOrgUnitRowBuilder withCostCenter(String value) {
        return new ImportOrgUnitRowBuilder(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, attributes, validFrom, validTo, id, successorExternalIds, successorIds,
                organizationAlias, timeZone, dayStart, workLocation, value);
    }

    ImportOrgUnitRow toRow() {
        return new ImportOrgUnitRow(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, attributes, validFrom, validTo, id, successorExternalIds, successorIds,
                organizationAlias, timeZone, dayStart, workLocation, costCenter, null, Set.of());
    }
}
