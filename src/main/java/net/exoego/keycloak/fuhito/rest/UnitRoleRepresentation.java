package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;
import java.util.List;

import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.UnitRoleService;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * A role over an org unit in requests and responses.
 */
@Schema(
        name = "UnitRole",
        description = "A role that a period of service holds over an org unit without being a member of it, such as "
        + "the "
                + "HR contact of a division.",
        requiredProperties = {"periodOfServiceId", "orgUnitId", "role", "validFrom"})
public record UnitRoleRepresentation(
        @Schema(readOnly = true)
        UnitRoleId id,
        @Schema(
                description = "The version of the role. A new role has 1. Each write counts it up by one, also a "
                        + "change of an ID of another system.",
                readOnly = true)
        Long version,
        @Schema(description = "The ID of the period of service that holds the role.")
        PeriodOfServiceId periodOfServiceId,
        @Schema(description = "The ID of the person of the period of service.", readOnly = true)
        PersonId personId,
        @Schema(description = "The ID of the Keycloak user of the person.", readOnly = true)
        String userId,
        @Schema(description = "The ID of the org unit.")
        OrgUnitId orgUnitId,
        @Schema(description = "The code of a reference item of the kind `UNIT_ROLE`.")
        String role,
        @Schema(
                description = "True when the role also covers every unit below in the default hierarchy.",
                defaultValue = "false")
        Boolean includesDescendants,
        @Schema(description = "The first date of the role.")
        LocalDate validFrom,
        @Schema(
                description = "The first date after the role. Leave it out to last as long as the period of service.")
        LocalDate validTo,
        @Schema(
                description = "The ID of the role in the system that `source` names. Only a create reads it. "
                        + "A read gives every ID in `externalIds`.",
                maxLength = 255,
                writeOnly = true)
        String externalId,
        @Schema(
                description = "The name of the system of `externalId`. Only a create reads it. A role keeps no system "
                        + "that made it, so a create with this and no `externalId` fails with 400 and "
                        + "`invalid.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$",
                writeOnly = true)
        String source,
        @Schema(description = "Every ID that a system has for the role, by system.", readOnly = true)
        List<ExternalIdPairRepresentation> externalIds) {

    static UnitRoleRepresentation ofView(UnitRoleService.View view, ExternalIdLists ids) {
        var role = view.role();
        return new UnitRoleRepresentation(role.id(), role.version(),
                role.periodOfServiceId(), role.personId(), KeycloakId.textOf(role.userId()),
                role.orgUnitId(), RefItemCode.textOf(view.code()), role.includesDescendants(),
                role.period().from(), role.period().to(), null, null,
                ExternalIdPairRepresentation.ofIds(ids.ofResource(role.id(), null)));
    }
}
