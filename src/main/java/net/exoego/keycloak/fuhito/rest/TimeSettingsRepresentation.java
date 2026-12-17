package net.exoego.keycloak.fuhito.rest;

import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "TimeSettings",
        description = "The time settings of an org unit. They also hold for the units below it, unless one of them "
                + "has its own.",
        requiredProperties = {"version"})
public record TimeSettingsRepresentation(
        @Schema(
                description = "The ID of the org unit. A request with another unit than the one of the path fails "
                        + "with 400 and `invalid.value_fixed`.",
                readOnly = true)
        OrgUnitId orgUnitId,
        @Schema(description = "The version of the org unit. A request sends the one that the caller read. A response "
                + "has the one after the write.")
        Long version,
        @Schema(
                description = "The time zone. Leave it out to use the one from above.",
                examples = {"America/New_York"})
        String timeZone,
        @Schema(
                description = "The time of day when the date changes, as `HH:mm`. Leave it out to use the one from "
                        + "above.",
                examples = {"05:00"})
        String dayStart) implements Versioned {
}
