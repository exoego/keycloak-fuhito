package net.exoego.keycloak.fuhito.service;

import java.util.List;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * The removal of a resource.
 *
 * @param resourceType the type of the removed resource, as the event log names it
 * @param resourceId the ID of the removed resource
 * @param resourcePath the path that the same removal has in its own endpoint
 * @param propagatedChanges the other resources whose read the removal changed
 */
public record RemovalWrite(ResourceType resourceType, String resourceId, String resourcePath,
        List<PropagatedChange> propagatedChanges) implements Write {

    /**
     * Makes the removal of a resource that changed no read of another resource.
     *
     * @param resourceType the type of the removed resource, as the event log names it
     * @param resourceId the ID of the removed resource
     * @param path the path that the same removal has in its own endpoint
     */
    public RemovalWrite(ResourceType resourceType, String resourceId, String path) {
        this(resourceType, resourceId, path, List.of());
    }

    @Override
    public boolean isCreation() {
        return false;
    }

    @Override
    public boolean isRemoval() {
        return true;
    }

    static RemovalWrite ofLine(ReportingLineId id) {
        return new RemovalWrite(ResourceType.FUHITO_REPORTING_LINE, id.value(), "fuhito/reporting-lines/" + id);
    }

    static RemovalWrite ofAssignment(AssignmentId id) {
        return ofAssignment(id, List.of());
    }

    static RemovalWrite ofAssignment(AssignmentId id, List<PropagatedChange> propagated) {
        return new RemovalWrite(ResourceType.FUHITO_ASSIGNMENT, id.value(), "fuhito/assignments/" + id, propagated);
    }

    static RemovalWrite ofPeriodOfService(String id) {
        return new RemovalWrite(ResourceType.FUHITO_PERIOD_OF_SERVICE, id, "fuhito/periods-of-service/" + id);
    }

    static RemovalWrite ofUnitRole(UnitRoleId id) {
        return new RemovalWrite(ResourceType.FUHITO_UNIT_ROLE, id.value(), "fuhito/unit-roles/" + id);
    }
}
