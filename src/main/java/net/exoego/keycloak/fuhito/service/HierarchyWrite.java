package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * A write of a hierarchy.
 *
 * @param isCreation true for a new hierarchy, false for a change
 * @param state the hierarchy after the write
 */
public record HierarchyWrite(boolean isCreation, Hierarchy state) implements Write {

    @Override
    public ResourceType resourceType() {
        return ResourceType.FUHITO_HIERARCHY;
    }

    @Override
    public String resourceId() {
        return state.id().value();
    }

    @Override
    public String resourcePath() {
        return "fuhito/hierarchies/" + resourceId();
    }
}
