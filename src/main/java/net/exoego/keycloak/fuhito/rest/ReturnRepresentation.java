package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * A request to end the leave of a person.
 */
@Schema(
        name = "Return",
        description = "A request to end the leave of a person.",
        requiredProperties = {"version", "validFrom"})
public record ReturnRepresentation(
        @Schema(description = "The version of the period of service that the caller read.")
        Long version,
        @Schema(description = "The first date back at work.")
        LocalDate validFrom) implements Versioned {
}
