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
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.UnitCategories;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.OrgUnitReadService;
import net.exoego.keycloak.fuhito.service.Page;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * One org unit with everything below it.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.ORG_UNITS)
public class OrgUnitSubtreeResource {

    private final RequestContext context;
    private final OrgUnitReadService service;
    private final ExternalIdService externalIds;
    private final StructureLimit limit;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param service the operations on the realm of the request
     * @param externalIds the IDs that systems have for the resources of the realm
     * @param limit how far ahead a caller who may read only the structure may read it
     */
    OrgUnitSubtreeResource(RequestContext context, OrgUnitReadService service, ExternalIdService externalIds,
            StructureLimit limit) {
        this.context = context;
        this.service = service;
        this.externalIds = externalIds;
        this.limit = limit;
    }

    @GET
    @Operation(
            operationId = "listOrgUnitSubtree",
            summary = "Lists an org unit and everything below it on a date.",
            description = "Each parent comes before its children. A rollup unit is not in the default hierarchy, so "
                    + "the list there is empty for it.")
    @APIResponse(responseCode = "200", description = "The unit and its descendants on the date.")
    @BadRequest
    @NotFound
    @ApiErrors
    public List<OrgUnitRepresentation> listOrgUnitSubtree(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @Parameter(ref = "orgUnitAsOf") @QueryParam("asOf") LocalDate asOf,
            @Parameter(ref = "hierarchy") @QueryParam("hierarchy") HierarchyCode hierarchy,
            @Parameter(ref = "unitCategory") @QueryParam("unitCategory") UnitCategories categories,
            @Parameter(ref = "first") @QueryParam("first") Integer first,
            @Parameter(ref = "max") @QueryParam("max") Integer max) {
        context.requireReadStructure();
        return Calls.runOperation(context, () -> OrgUnitsResource.toRepresentations(
                service.listSubtree(id, limit.checkedDate(id, asOf, service::firstDate),
                hierarchy, categories, Page.ofRequest(first, max)),
                context, externalIds, limit));
    }

    @GET
    @Path("count")
    @Operation(
            operationId = "countOrgUnitSubtree",
            summary = "Counts the units that `GET /org-units/{id}/subtree` lists with the same filters.",
            description = "The org unit itself counts too, unless `unitCategory` leaves it out, or it is a rollup unit "
                    + "and the hierarchy is the default one.")
    @APIResponse(responseCode = "200", description = "The number of units on all pages.")
    @BadRequest
    @NotFound
    @ApiErrors
    public CountRepresentation countOrgUnitSubtree(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @Parameter(ref = "orgUnitAsOf") @QueryParam("asOf") LocalDate asOf,
            @Parameter(ref = "hierarchy") @QueryParam("hierarchy") HierarchyCode hierarchy,
            @Parameter(ref = "unitCategory") @QueryParam("unitCategory") UnitCategories categories) {
        context.requireReadStructure();
        return Calls.runOperation(context, () -> new CountRepresentation(service.countSubtree(id,
                limit.checkedDate(id, asOf, service::firstDate), hierarchy,
                categories)));
    }
}
