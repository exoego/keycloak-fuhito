package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * A write of a role over an org unit.
 *
 * @param isCreation true for a new role, false for a change
 * @param suffix the end of the path after the ID, for example {@code /end}, or an empty text
 * @param state the role after the write
 */
public record UnitRoleWrite(boolean isCreation, String suffix, UnitRoleService.View state) implements Write {

    @Override
    public ResourceType resourceType() {
        return ResourceType.FUHITO_UNIT_ROLE;
    }

    @Override
    public String resourceId() {
        return state.role().id().value();
    }

    @Override
    public String resourcePath() {
        return "fuhito/unit-roles/" + resourceId() + suffix;
    }
}
