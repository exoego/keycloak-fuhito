package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Set;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportUnitRoleRow",
        description = "A role that a period of service holds over an org unit. It is matched by its ID in the "
        + "system "
                + "of `source`, or by `id`. A row needs one of them. The period of service, the org unit, the "
                + "role, "
                + "`includesDescendants`, and the start of a stored role do not change. A row with another value "
                + "fails. A row that leaves one out keeps the stored value.")
@JsonDeserialize(using = ImportRowReader.class)
public record ImportUnitRoleRow(
        @Schema(description = "The ID of a stored role. A CSV export has it in every row. A new role has none.")
        UnitRoleId id,
        @Schema(
                description = "The name of the system that the row and its external IDs come from. The default is "
                        + "the source of the document. A role keeps no source, so a row by `id` with this and "
                        + "none of `externalId`, `periodOfServiceExternalId`, and `orgUnitExternalId` fails with "
                        + "`import.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The ID of the role in that system. A different role needs a different ID.")
        String externalId,
        @Schema(description = "The external ID of the period of service. Give this or `periodOfServiceId`.")
        String periodOfServiceExternalId,
        @Schema(description = "The ID of the period of service.")
        PeriodOfServiceId periodOfServiceId,
        @Schema(description = "The external ID of the org unit. Give this or `orgUnitId`.")
        String orgUnitExternalId,
        @Schema(description = "The ID of the org unit.")
        OrgUnitId orgUnitId,
        @Schema(description = "The code of a reference item of the kind `UNIT_ROLE`.")
        String role,
        @Schema(description = "True when the role also covers the units below.", defaultValue = "false")
        Boolean includesDescendants,
        @Schema(description = "The first date of a new role. The default is the effective date. A row of a "
                + "stored role can leave it out or give the start of the role. Another date fails.")
        LocalDate validFrom,
        @Schema(description = "The first date on which the role no longer holds. The default is the end of the "
                + "period of service.")
        LocalDate validTo,
        @Schema(hidden = true)
        Set<String> nullKeys) implements ImportRow {

    public ImportUnitRoleRow(UnitRoleId id, String source, String externalId, String periodOfServiceExternalId,
            PeriodOfServiceId periodOfServiceId, String orgUnitExternalId, OrgUnitId orgUnitId, String role,
            Boolean includesDescendants, LocalDate validFrom, LocalDate validTo) {
        this(id, source, externalId, periodOfServiceExternalId, periodOfServiceId, orgUnitExternalId, orgUnitId,
                role, includesDescendants, validFrom, validTo, Set.of());
    }
}
