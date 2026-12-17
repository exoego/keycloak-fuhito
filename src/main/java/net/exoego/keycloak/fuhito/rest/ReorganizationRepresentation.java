package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;
import java.util.List;

import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.service.ReorganizationStep;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "Reorganization",
        description = "A request to change many org units on one date, and its response.",
        requiredProperties = {"effectiveDate", "steps"})
public record ReorganizationRepresentation(
        @Schema(description = "The date of every step.", writeOnly = true)
        LocalDate effectiveDate,
        @Schema(description = "The steps, in the order to apply them.", writeOnly = true)
        List<ReorganizationStep> steps,
        @Schema(description = "What each step did, in the same order.", readOnly = true)
        List<Result> results) {

    @Schema(name = "ReorganizationResult", description = "What one step did.", requiredProperties = {"op", "unit"})
    public record Result(
            @Schema(enumeration = {"create", "change", "move", "end", "succeed"})
            String op,
            @Schema(description = "The unit after the step. For an end and a succeed step, it is the unit on its "
                    + "last date.")
            OrgUnitRepresentation unit,
            @Schema(description = "For a succeed step, the IDs of the units that follow the unit that ended.")
            List<OrgUnitId> successorIds) {
    }
}
