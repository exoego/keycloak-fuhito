package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * A request to put a person on leave.
 */
@Schema(
        name = "Leave",
        description = "A request to put a person on leave.",
        requiredProperties = {"version", "validFrom"})
public record LeaveRepresentation(
        @Schema(description = "The version of the period of service that the caller read.")
        Long version,
        @Schema(description = "The first date of the leave.")
        LocalDate validFrom,
        @Schema(
                description = "The first date back at work. Leave it out when it is not known yet. On that date "
                        + "the status of before the leave comes back.")
        LocalDate validTo,
        @Schema(description = "The code of the leave reason.")
        String reason) implements Versioned {
}
