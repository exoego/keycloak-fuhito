package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;
import java.util.List;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.Page;
import net.exoego.keycloak.fuhito.service.UnitRoleService;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The people who have a role over one org unit.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.ORG_UNITS)
public class OrgUnitRoleHoldersResource {

    private final RequestContext context;
    private final UnitRoleService unitRoles;
    private final ExternalIdService externalIds;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param unitRoles the roles over org units of the realm
     * @param externalIds the IDs that systems have for the resources of the realm
     */
    OrgUnitRoleHoldersResource(RequestContext context, UnitRoleService unitRoles, ExternalIdService externalIds) {
        this.context = context;
        this.unitRoles = unitRoles;
        this.externalIds = externalIds;
    }

    @GET
    @Operation(
            operationId = "listOrgUnitRoleHolders",
            summary = "Lists who has a role over an org unit on a date.",
            description = "These are the roles over the unit, and the roles over a unit above in the default "
                    + "hierarchy that cover the units below. The nearest unit comes first, then the code of the "
                    + "role. Nearness is the number of steps up the default hierarchy on the date. They name "
                    + "people, so the read needs the full read permission.")
    @APIResponse(responseCode = "200", description = "The roles.")
    @BadRequest
    @NotFound
    @ApiErrors
    public List<UnitRoleRepresentation> listOrgUnitRoleHolders(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @Parameter(ref = "role") @QueryParam("role") String role,
            @Parameter(
                    description = "True to keep, for each role, only the holders of the nearest unit. A holder of "
                            + "a unit above is then left out when a nearer unit has a holder of the same role.",
                    schema = @Schema(defaultValue = "false"))
            @QueryParam("nearest") boolean nearest,
            @Parameter(ref = "orgUnitAsOf") @QueryParam("asOf") LocalDate asOf,
            @Parameter(ref = "first") @QueryParam("first") Integer first,
            @Parameter(ref = "max") @QueryParam("max") Integer max) {
        context.requireRead();
        return Calls.runOperation(context, () -> UnitRolesResource.toRepresentations(
                unitRoles.listHolders(id, CodeKind.UNIT_ROLE.ofOptionalField("role", role), nearest, asOf,
                Page.ofRequest(first, max)), externalIds));
    }

    @GET
    @Path("count")
    @Operation(
            operationId = "countOrgUnitRoleHolders",
            summary = "Counts the roles that `GET /org-units/{id}/role-holders` lists with the same filters.",
            description = "They name people, so the read needs the full read permission.")
    @APIResponse(responseCode = "200", description = "The number of roles on all pages.")
    @BadRequest
    @NotFound
    @ApiErrors
    public CountRepresentation countOrgUnitRoleHolders(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @Parameter(ref = "role") @QueryParam("role") String role,
            @Parameter(
                    description = "True to keep, for each role, only the holders of the nearest unit. A holder of "
                            + "a unit above is then left out when a nearer unit has a holder of the same role.",
                    schema = @Schema(defaultValue = "false"))
            @QueryParam("nearest") boolean nearest,
            @Parameter(ref = "orgUnitAsOf") @QueryParam("asOf") LocalDate asOf) {
        context.requireRead();
        return Calls.runOperation(context,
                () -> new CountRepresentation(unitRoles.countHolders(id,
                CodeKind.UNIT_ROLE.ofOptionalField("role", role), nearest, asOf)));
    }
}
