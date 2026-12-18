package net.exoego.keycloak.fuhito.service;

import java.util.List;

import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * A write of a period of service.
 *
 * @param isCreation true for a new period of service, false for a change
 * @param suffix the end of the path after the ID, for example {@code /terms}, or an empty text
 * @param state the period of service after the write
 * @param propagatedChanges the assignments of the person whose read an end changed
 */
public record PeriodOfServiceWrite(boolean isCreation, String suffix, PeriodOfServiceView state,
        List<PropagatedChange> propagatedChanges) implements Write {

    /**
     * Makes the write of a period of service that changed no read of another resource.
     *
     * @param isCreation true for a new period of service, false for a change
     * @param suffix the end of the path after the ID, for example {@code /terms}, or an empty text
     * @param state the period of service after the write
     */
    public PeriodOfServiceWrite(boolean isCreation, String suffix, PeriodOfServiceView state) {
        this(isCreation, suffix, state, List.of());
    }

    @Override
    public ResourceType resourceType() {
        return ResourceType.FUHITO_PERIOD_OF_SERVICE;
    }

    @Override
    public String resourceId() {
        return state.periodOfService().id().value();
    }

    @Override
    public String resourcePath() {
        return "fuhito/periods-of-service/" + resourceId() + suffix;
    }
}
