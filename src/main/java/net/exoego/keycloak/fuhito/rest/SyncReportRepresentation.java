package net.exoego.keycloak.fuhito.rest;

import java.util.List;

import net.exoego.keycloak.fuhito.service.SyncReport;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "SyncReport",
        description = "What a sync from user attributes did, or would do.",
        requiredProperties = {"dryRun", "users", "periodsOfServiceStarted", "assignmentsAdded", "assignmentsMoved",
        "assignmentsChanged", "assignmentsEnded", "reportingLinesChanged", "unmatched", "failed"})
public record SyncReportRepresentation(
        @Schema(description = "True when the request asked for a dry run.")
        boolean dryRun,
        @Schema(description = "The number of users with a department.")
        int users,
        @Schema(description = "The number of periods of service that were started.")
        int periodsOfServiceStarted,
        @Schema(description = "The number of assignments that were added.")
        int assignmentsAdded,
        @Schema(description = "The number of users whose assignment moved to another org unit.")
        int assignmentsMoved,
        @Schema(description = "The number of assignments whose job title changed. One that lost its title counts too.")
        int assignmentsChanged,
        @Schema(description = "The number of assignments that ended because the department was removed.")
        int assignmentsEnded,
        @Schema(description = "The number of users whose reporting line changed.")
        int reportingLinesChanged,
        @Schema(description = "The values of user attributes that matched nothing.")
        List<SyncReport.Unmatched> unmatched,
        @Schema(description = "The users that the sync could not handle. The run went on with the other users.")
        List<SyncReport.Failed> failed) {

    static SyncReportRepresentation ofReport(SyncReport report, boolean dryRun) {
        return new SyncReportRepresentation(dryRun, report.users(), report.periodsOfServiceStarted(),
                report.assignmentsAdded(), report.assignmentsMoved(), report.assignmentsChanged(),
                report.assignmentsEnded(), report.reportingLinesChanged(), report.unmatched(), report.failed());
    }
}
