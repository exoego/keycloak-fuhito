package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "PeriodOfServiceEnd", description = "A request to end a period of service on a date.",
        requiredProperties = {"version", "validTo"})
public record PeriodOfServiceEndRepresentation(
        @Schema(description = "The version of the period of service that the caller read.")
        Long version,
        @Schema(description = "The first date on which the period of service no longer holds.")
        LocalDate validTo,
        @Schema(description = "The code of the end reason. A request without it removes a stored reason.")
        String endReason) implements Versioned {
}
