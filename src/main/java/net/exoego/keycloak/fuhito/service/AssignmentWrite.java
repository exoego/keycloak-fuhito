package net.exoego.keycloak.fuhito.service;

import java.util.List;

import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * A write of an assignment.
 *
 * @param isCreation true for a new assignment, false for a change
 * @param suffix the end of the path after the ID, for example {@code /end}, or an empty text
 * @param state the assignment after the write
 * @param propagatedChanges the other assignments of the person whose read the write changed
 */
public record AssignmentWrite(boolean isCreation, String suffix, AssignmentView state,
        List<PropagatedChange> propagatedChanges) implements Write {

    /**
     * Makes the write of an assignment that changed no read of another resource.
     *
     * @param isCreation true for a new assignment, false for a change
     * @param suffix the end of the path after the ID, for example {@code /end}, or an empty text
     * @param state the assignment after the write
     */
    public AssignmentWrite(boolean isCreation, String suffix, AssignmentView state) {
        this(isCreation, suffix, state, List.of());
    }

    @Override
    public ResourceType resourceType() {
        return ResourceType.FUHITO_ASSIGNMENT;
    }

    @Override
    public String resourceId() {
        return state.assignmentId().value();
    }

    @Override
    public String resourcePath() {
        return "fuhito/assignments/" + resourceId() + suffix;
    }
}
