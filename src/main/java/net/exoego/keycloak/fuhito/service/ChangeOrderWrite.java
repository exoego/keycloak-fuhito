package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * A write of a change order.
 *
 * @param isCreation true for a new order, false for a change
 * @param state the order after the write
 */
public record ChangeOrderWrite(boolean isCreation, ChangeOrder state) implements Write {

    @Override
    public ResourceType resourceType() {
        return ResourceType.FUHITO_CHANGE_ORDER;
    }

    @Override
    public String resourceId() {
        return state.id().value();
    }

    @Override
    public String resourcePath() {
        return "fuhito/change-orders/" + resourceId();
    }
}
