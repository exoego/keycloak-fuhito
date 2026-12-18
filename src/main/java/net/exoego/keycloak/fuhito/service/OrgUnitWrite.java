package net.exoego.keycloak.fuhito.service;

import java.util.List;

import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * A write of an org unit.
 *
 * @param isCreation true for a new unit, false for a change
 * @param suffix the end of the path after the ID, for example {@code /parent}, or an empty text
 * @param state the unit after the write
 * @param propagatedChanges the units below and the assignments whose read the write changed
 */
public record OrgUnitWrite(boolean isCreation, String suffix, OrgUnitState state,
        List<PropagatedChange> propagatedChanges) implements Write {

    /**
     * Makes the write of an org unit that changed no read of another resource.
     *
     * @param isCreation true for a new unit, false for a change
     * @param suffix the end of the path after the ID, for example {@code /parent}, or an empty text
     * @param state the unit after the write
     */
    public OrgUnitWrite(boolean isCreation, String suffix, OrgUnitState state) {
        this(isCreation, suffix, state, List.of());
    }

    /**
     * Makes the write of a change of the details or of the parent of a stored unit.
     *
     * @param suffix the end of the path after the ID, for example {@code /parent}, or an empty text
     * @param written the unit after the write, and the reads that the write changed
     */
    public OrgUnitWrite(String suffix, OrgUnitService.Written written) {
        this(false, suffix, written.state(), written.propagated());
    }

    @Override
    public ResourceType resourceType() {
        return ResourceType.FUHITO_ORG_UNIT;
    }

    @Override
    public String resourceId() {
        return state.unit().id().value();
    }

    @Override
    public String resourcePath() {
        return "fuhito/org-units/" + resourceId() + suffix;
    }
}
