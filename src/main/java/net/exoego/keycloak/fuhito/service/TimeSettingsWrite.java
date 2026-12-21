package net.exoego.keycloak.fuhito.service;

import java.time.ZoneId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * The time zone and the day start of an org unit.
 *
 * @param orgUnitId the ID of the unit
 * @param timeZone the time zone, or null for none
 * @param dayStart the day start, or null for none
 * @param version the version of the unit after the write
 */
public record TimeSettingsWrite(OrgUnitId orgUnitId, ZoneId timeZone, String dayStart, long version) implements Write {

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
        return "fuhito/org-units/" + orgUnitId + "/time-settings";
    }
}
