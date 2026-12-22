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
 * The direct children of one org unit.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.ORG_UNITS)
public class OrgUnitChildrenResource {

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
    OrgUnitChildrenResource(RequestContext context, OrgUnitReadService service, ExternalIdService externalIds,
            StructureLimit limit) {
        this.context = context;
        this.service = service;
        this.externalIds = externalIds;
        this.limit = limit;
    }

    @GET
    @Operation(operationId = "listOrgUnitChildren", summary = "Lists the direct children of an org unit on a date.")
    @APIResponse(responseCode = "200", description = "The children on the date.")
    @BadRequest
    @NotFound
    @ApiErrors
    public List<OrgUnitRepresentation> listOrgUnitChildren(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @Parameter(ref = "orgUnitAsOf") @QueryParam("asOf") LocalDate asOf,
            @Parameter(ref = "hierarchy") @QueryParam("hierarchy") HierarchyCode hierarchy,
            @Parameter(ref = "unitCategory") @QueryParam("unitCategory") UnitCategories categories,
            @Parameter(ref = "first") @QueryParam("first") Integer first,
            @Parameter(ref = "max") @QueryParam("max") Integer max) {
        context.requireReadStructure();
        return Calls.runOperation(context, () -> OrgUnitsResource.toRepresentations(
                service.listChildren(id, limit.checkedDate(id, asOf, service::firstDate),
                hierarchy, categories, Page.ofRequest(first, max)),
                context, externalIds, limit));
    }

    @GET
    @Path("count")
    @Operation(
            operationId = "countOrgUnitChildren",
            summary = "Counts the children that `GET /org-units/{id}/children` lists with the same filters.")
    @APIResponse(responseCode = "200", description = "The number of children on all pages.")
    @BadRequest
    @NotFound
    @ApiErrors
    public CountRepresentation countOrgUnitChildren(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @Parameter(ref = "orgUnitAsOf") @QueryParam("asOf") LocalDate asOf,
            @Parameter(ref = "hierarchy") @QueryParam("hierarchy") HierarchyCode hierarchy,
            @Parameter(ref = "unitCategory") @QueryParam("unitCategory") UnitCategories categories) {
        context.requireReadStructure();
        return Calls.runOperation(context, () -> new CountRepresentation(service.countChildren(id,
                limit.checkedDate(id, asOf, service::firstDate), hierarchy,
                categories)));
    }
}
