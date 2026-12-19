package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;
import java.util.List;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * A reporting line in requests and responses.
 */
@Schema(name = "ReportingLine", requiredProperties = {"assignmentId", "validFrom"})
public record ReportingLineRepresentation(
        @Schema(readOnly = true)
        ReportingLineId id,
        @Schema(
                description = "The version of the line. A new line has 1. Each write counts it up by one, also a "
                        + "change of an ID of another system.",
                readOnly = true)
        Long version,
        @Schema(description = "The ID of the assignment of the person who reports.")
        AssignmentId assignmentId,
        @Schema(
                description = "The ID of the person who is the manager. A request gives this, `managerUserId`, or "
                        + "both. Both must name the same person, or the request fails with 400 and "
                        + "`invalid.mismatch`.")
        PersonId managerPersonId,
        @Schema(
                description = "The ID of the Keycloak user that the manager is linked to. A request can give it in "
                        + "place of `managerPersonId`. The person of the user is then used, and created when the user "
                        + "has none. A read of a manager with a user has both, and a request made from a read works. "
                        + "With `managerPersonId`, the user must be the one of that person.")
        String managerUserId,
        @Schema(ref = "ReportingKind", defaultValue = "SOLID")
        String kind,
        @Schema(description = "The first date of the line.")
        LocalDate validFrom,
        @Schema(
                description = "The first date after the line. Leave it out to last as long as the assignment.")
        LocalDate validTo,
        @Schema(
                description = "The ID of the line in the system that `source` names. Only a create reads it. "
                        + "A read gives every ID in `externalIds`.",
                maxLength = 255,
                writeOnly = true)
        String externalId,
        @Schema(
                description = "The name of the system of `externalId`. Only a create reads it. A line keeps no system "
                        + "that made it, so a create with this and no `externalId` fails with 400 and "
                        + "`invalid.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$",
                writeOnly = true)
        String source,
        @Schema(description = "Every ID that a system has for the line, by system.", readOnly = true)
        List<ExternalIdPairRepresentation> externalIds) {

    /**
     * Makes the representation of a reporting line.
     *
     * @param line the line
     * @param ids the IDs of other systems, read with those of the other lines of the response
     * @return the representation
     */
    public static ReportingLineRepresentation ofLine(ReportingLine line, ExternalIdLists ids) {
        return new ReportingLineRepresentation(line.id(), line.version(),
                line.assignmentId(), line.managerPersonId(), KeycloakId.textOf(line.managerUserId()),
                line.kind().name(), line.period().from(), line.period().to(), null, null,
                ExternalIdPairRepresentation.ofIds(ids.ofResource(line.id().value(), null)));
    }
}
