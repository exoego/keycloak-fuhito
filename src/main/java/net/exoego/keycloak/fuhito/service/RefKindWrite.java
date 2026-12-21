package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * A write of a kind of reference data.
 *
 * @param isCreation true for a new kind, false for a change
 * @param state the kind after the write
 */
public record RefKindWrite(boolean isCreation, RealmKindService.View state) implements Write {

    @Override
    public ResourceType resourceType() {
        return ResourceType.FUHITO_REF_KIND;
    }

    @Override
    public String resourceId() {
        return state.code().value();
    }

    @Override
    public String resourcePath() {
        return "fuhito/ref-kinds/" + resourceId();
    }
}
