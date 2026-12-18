package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * A write of the definition of a free attribute.
 *
 * @param isCreation true for a new definition, false for a change
 * @param state the definition after the write
 */
public record AttributeDefinitionWrite(boolean isCreation, AttributeDefinition state) implements Write {

    @Override
    public ResourceType resourceType() {
        return ResourceType.FUHITO_ATTRIBUTE_DEFINITION;
    }

    @Override
    public String resourceId() {
        return state.id().value();
    }

    @Override
    public String resourcePath() {
        return "fuhito/attribute-definitions/" + resourceId();
    }
}
