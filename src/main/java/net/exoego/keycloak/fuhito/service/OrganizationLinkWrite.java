package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * The link of an org unit to a Keycloak organization.
 *
 * @param orgUnitId the ID of the unit
 * @param organizationId the ID of the organization, or null for no link
 * @param version the version of the unit after the write
 */
public record OrganizationLinkWrite(OrgUnitId orgUnitId, OrganizationId organizationId, long version) implements Write {

    @Override
    public boolean isCreation() {
        return false;
    }

    @Override
    public ResourceType resourceType() {
        return ResourceType.FUHITO_ORG_UNIT;
    }

    @Override
    public String resourceId() {
        return orgUnitId.value();
    }

    @Override
    public String resourcePath() {
        return "fuhito/org-units/" + orgUnitId + "/organization";
    }
}
