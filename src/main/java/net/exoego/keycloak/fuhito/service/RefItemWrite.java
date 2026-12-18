package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * A write of a reference item.
 *
 * @param isCreation true for a new item, false for a change
 * @param state the item after the write
 */
public record RefItemWrite(boolean isCreation, RefItem state) implements Write {

    @Override
    public ResourceType resourceType() {
        return ResourceType.FUHITO_REF_ITEM;
    }

    @Override
    public String resourceId() {
        return state.id().value();
    }

    @Override
    public String resourcePath() {
        return "fuhito/ref-items/" + resourceId();
    }
}
