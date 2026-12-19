package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * A write of a qualification.
 *
 * @param isCreation true for a new qualification, false for a change
 * @param state the qualification after the write
 */
public record QualificationWrite(boolean isCreation, QualificationView state) implements Write {

    @Override
    public ResourceType resourceType() {
        return ResourceType.FUHITO_QUALIFICATION;
    }

    @Override
    public String resourceId() {
        return state.qualification().id().value();
    }

    @Override
    public String resourcePath() {
        return "fuhito/qualifications/" + resourceId();
    }
}
