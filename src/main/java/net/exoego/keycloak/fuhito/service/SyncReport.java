package net.exoego.keycloak.fuhito.service;

import java.util.List;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * What a sync from user attributes did, or would do.
 *
 * @param users the number of users with a department
 * @param periodsOfServiceStarted the number of periods of service that were started
 * @param assignmentsAdded the number of assignments that were added for users who had none from the sync
 * @param assignmentsMoved the number of users whose assignment ended and started again in another org unit
 * @param assignmentsChanged the number of assignments whose job title changed. One that lost its title counts too.
 * @param assignmentsEnded the number of assignments that ended because the department was removed
 * @param reportingLinesChanged the number of users whose reporting line was added, replaced, or ended
 * @param unmatched the values that matched nothing
 * @param failed the users that the sync could not handle
 * @param writes the writes that the sync did, when it ran in the transaction of the caller
 */
public record SyncReport(int users, int periodsOfServiceStarted, int assignmentsAdded, int assignmentsMoved,
        int assignmentsChanged, int assignmentsEnded, int reportingLinesChanged, List<Unmatched> unmatched,
        List<Failed> failed, List<ImportReport.Write> writes) {

    @Schema(
            name = "SyncUnmatched",
            description = "A value of a user attribute that matched nothing.",
            requiredProperties = {"userId", "field", "value", "reason"})
    public record Unmatched(
            String userId,
            @Schema(enumeration = {"department", "title", "manager"})
            String field,
            String value,
            @Schema(
                    description = "`unknown` when nothing has the value, or when it names a deactivated job title "
                            + "that the assignment does not have. `ambiguous` when more than one org unit has the "
                            + "name.",
                    enumeration = {"unknown", "ambiguous"})
            String reason) {
    }

    /**
     * A user that the sync could not handle. Nothing of the user was written.
     *
     * @param userId the ID of the user
     * @param error the error code
     */
    @Schema(
            name = "SyncFailed",
            description = "A user that the sync could not handle. Nothing of the user was written, and the run went "
                    + "on with the other users. The next run tries the user again.",
            requiredProperties = {"userId", "error"})
    public record Failed(
            String userId,
            @Schema(description = "The error code, as an error response has it. `internal` when the error has no "
                    + "code. The log of the server then has the cause.")
            String error) {
    }
}
