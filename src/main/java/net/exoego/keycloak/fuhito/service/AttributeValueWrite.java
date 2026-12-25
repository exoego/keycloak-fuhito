package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * A write of a definition that filled or cleared the value of the attribute in the rows of a resource.
 *
 * @param target the kind of the resource
 * @param resourceId the ID of the resource
 */
public record AttributeValueWrite(AttributeDefinition.Target target, String resourceId) implements Write {

    @Override
    public boolean isCreation() {
        return false;
    }

    @Override
    public ResourceType resourceType() {
        return switch (target) {
            case ORG_UNIT -> ResourceType.FUHITO_ORG_UNIT;
            case PERSON -> ResourceType.FUHITO_PERSON;
            case PERIOD_OF_SERVICE_TERMS -> ResourceType.FUHITO_PERIOD_OF_SERVICE;
            case ASSIGNMENT -> ResourceType.FUHITO_ASSIGNMENT;
            case QUALIFICATION -> ResourceType.FUHITO_QUALIFICATION;
            case REF_ITEM -> ResourceType.FUHITO_REF_ITEM;
        };
    }

    @Override
    public String resourcePath() {
        return switch (target) {
            case ORG_UNIT -> "fuhito/org-units/";
            case PERSON -> "fuhito/people/";
            case PERIOD_OF_SERVICE_TERMS -> "fuhito/periods-of-service/";
            case ASSIGNMENT -> "fuhito/assignments/";
            case QUALIFICATION -> "fuhito/qualifications/";
            case REF_ITEM -> "fuhito/ref-items/";
        } + resourceId;
    }
}
