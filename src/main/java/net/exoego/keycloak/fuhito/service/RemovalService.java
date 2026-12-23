package net.exoego.keycloak.fuhito.service;

import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.store.ResourceRemoval;

/**
 * Removes an org unit, a period of service, or an assignment that was made by mistake. It works only when nothing
 * refers to the resource.
 */
public class RemovalService {

    private final ResourceRemoval removal;
    private final OrgUnitAccess access;

    /**
     * Creates the service.
     *
     * @param removal the removal of the realm
     * @param access tells whether the caller may write for an org unit
     */
    public RemovalService(ResourceRemoval removal,
            OrgUnitAccess access) {
        this.removal = removal;
        this.access = access;
    }

    /**
     * Removes a resource and every period of it.
     *
     * @param kind the kind of resource
     * @param id the ID
     * @throws FuhitoException when the resource does not exist, or other data refers to it
     */
    public void removeResource(ResourceRemoval.RemovableResource kind, String id) {
        if (!removal.resourceExists(kind, id)) {
            throw FuhitoException.notFound(codePrefix(kind) + ".not_found", Map.of("id", id));
        }
        access.requireResource(switch (kind) {
            case ORG_UNIT -> new OrgUnitId(id);
            case PERIOD_OF_SERVICE -> new PeriodOfServiceId(id);
            case ASSIGNMENT -> new AssignmentId(id);
        });
        List<String> dependents = removal.dependentsOf(kind, id);
        if (!dependents.isEmpty()) {
            throw inUse(kind, id, dependents);
        }
        removal.removeResource(kind, id);
    }

    /**
     * Returns the error of a removal of a resource that other data refers to.
     *
     * @param kind the kind of resource
     * @param id the ID
     * @param dependents the names of what refers to it, as {@link ResourceRemoval#dependentsOf} gives them
     * @return the error
     */
    static FuhitoException inUse(ResourceRemoval.RemovableResource kind, String id, List<String> dependents) {
        return FuhitoException.dataConflict(codePrefix(kind) + ".in_use", Map.of("id", id, "uses",
                String.join(", ", dependents)));
    }

    private static String codePrefix(ResourceRemoval.RemovableResource kind) {
        return switch (kind) {
            case ORG_UNIT -> "org_unit";
            case PERIOD_OF_SERVICE -> "period_of_service";
            case ASSIGNMENT -> "assignment";
        };
    }
}
