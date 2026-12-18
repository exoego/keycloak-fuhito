package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * The units that follow an org unit that ended.
 *
 * @param orgUnitId the ID of the unit that ended
 * @param state the units before and after the unit
 */
public record SuccessionWrite(OrgUnitId orgUnitId, OrgUnitSuccessions state) implements Write {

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
        return "fuhito/org-units/" + orgUnitId + "/succession";
    }
}
