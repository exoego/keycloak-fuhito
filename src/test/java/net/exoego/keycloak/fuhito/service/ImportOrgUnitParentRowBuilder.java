package net.exoego.keycloak.fuhito.service;

import java.util.Set;

import net.exoego.keycloak.fuhito.domain.OrgUnitId;

/** The values of an import row of the parent of an org unit that a test gives by name. */
record ImportOrgUnitParentRowBuilder(
        String hierarchy,
        String orgUnitExternalId,
        OrgUnitId orgUnitId,
        String parentExternalId,
        OrgUnitId parentId) {

    ImportOrgUnitParentRowBuilder withHierarchy(String value) {
        return new ImportOrgUnitParentRowBuilder(value, orgUnitExternalId, orgUnitId, parentExternalId, parentId);
    }

    ImportOrgUnitParentRowBuilder withOrgUnitExternalId(String value) {
        return new ImportOrgUnitParentRowBuilder(hierarchy, value, orgUnitId, parentExternalId, parentId);
    }

    ImportOrgUnitParentRowBuilder withOrgUnitId(OrgUnitId value) {
        return new ImportOrgUnitParentRowBuilder(hierarchy, orgUnitExternalId, value, parentExternalId, parentId);
    }

    ImportOrgUnitParentRowBuilder withParentExternalId(String value) {
        return new ImportOrgUnitParentRowBuilder(hierarchy, orgUnitExternalId, orgUnitId, value, parentId);
    }

    ImportOrgUnitParentRowBuilder withParentId(OrgUnitId value) {
        return new ImportOrgUnitParentRowBuilder(hierarchy, orgUnitExternalId, orgUnitId, parentExternalId, value);
    }

    ImportOrgUnitParentRow toRow() {
        return new ImportOrgUnitParentRow(hierarchy, null, orgUnitExternalId, orgUnitId, parentExternalId, parentId,
                Set.of());
    }
}
