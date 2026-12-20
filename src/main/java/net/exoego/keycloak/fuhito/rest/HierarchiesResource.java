package net.exoego.keycloak.fuhito.rest;

import java.util.List;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.rest.RequestContext.Change;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.HierarchyService;
import net.exoego.keycloak.fuhito.service.Page;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The hierarchies of one realm.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.ORG_UNITS)
public class HierarchiesResource {

    /**
     * The resource type of hierarchies in the admin event log.
     */
    public static final ResourceType RESOURCE_TYPE = ResourceType.FUHITO_HIERARCHY;

    private final RequestContext context;
    private final HierarchyService service;
    private final ExternalIdService externalIds;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param service the operations on the realm of the request
     * @param externalIds the IDs that systems have for the resources of the realm
     */
    public HierarchiesResource(RequestContext context, HierarchyService service, ExternalIdService externalIds) {
        this.context = context;
        this.service = service;
        this.externalIds = externalIds;
    }

    @GET
    @Operation(operationId = "listHierarchies", summary = "Lists the hierarchies of the realm, ordered by code.")
    @APIResponse(responseCode = "200", description = "The hierarchies.")
    @BadRequest
    @ApiErrors
    public List<HierarchyRepresentation> listHierarchies(
            @Parameter(ref = "first") @QueryParam("first") Integer first,
            @Parameter(ref = "max") @QueryParam("max") Integer max) {
        context.requireReadStructure();
        return Calls.runOperation(context,
                () -> toRepresentations(service.listHierarchies(Page.ofRequest(first, max))));
    }

    @GET
    @Path("count")
    @Operation(operationId = "countHierarchies", summary = "Counts the hierarchies that `GET /hierarchies` lists.")
    @APIResponse(responseCode = "200", description = "The number of hierarchies on all pages.")
    @BadRequest
    @ApiErrors
    public CountRepresentation countHierarchies() {
        context.requireReadStructure();
        return Calls.runOperation(context, () -> new CountRepresentation(service.countHierarchies()));
    }

    @GET
    @Path("{id}")
    @Operation(operationId = "getHierarchy", summary = "Returns one hierarchy.")
    @APIResponse(responseCode = "200", description = "The hierarchy.")
    @NotFound
    @BadRequest
    @ApiErrors
    public HierarchyRepresentation getHierarchy(
            @Parameter(ref = "id") @PathParam("id") HierarchyId id) {
        context.requireReadStructure();
        return Calls.runOperation(context, () -> toRepresentation(service.getHierarchy(id)));
    }

    @POST
    @Operation(
            operationId = "createHierarchy",
            summary = "Creates a hierarchy.",
            description = "A second hierarchy puts the same org units in another tree, such as regions that "
                    + "gather branches of several divisions. The body needs `code` and `name`.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "201",
            description = "The new hierarchy.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = HierarchyRepresentation.class)))
    @BadRequest
    @ContentTooLarge
    @ApiErrors
    public Response createHierarchy(HierarchyRepresentation body) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            Calls.checkedBody(body);
            Writes.requireNoSource(body.source(), body.externalId());
            var hierarchy = toRepresentation(externalIds.createWithId(IdKind.HIERARCHY,
                    SourceSystem.ofOptionalField("source", body.source()),
                    ExternalId.ofOptionalField("externalId", body.externalId()),
                    () -> service.createHierarchy(body.code(), body.name()),
                            created -> created.id()));
            context.recordChange(Change.CREATE, RESOURCE_TYPE, hierarchy.id().value(), pathOf(hierarchy.id()),
                    hierarchy);
            return Response.status(Response.Status.CREATED).entity(hierarchy).build();
        });
    }

    @PUT
    @Path("{id}")
    @Operation(
            operationId = "renameHierarchy",
            summary = "Changes the name of a hierarchy.",
            description = "The code never changes. The body can leave it out or give the stored one. Another code "
                    + "fails with 400 and `invalid.value_fixed`. With `source` and `externalId`, the hierarchy gets "
                    + "that ID of that system. `source` with no `externalId` fails with 400 and "
                    + "`invalid.value_fixed`, because a hierarchy keeps no system that made it.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The changed hierarchy.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public HierarchyRepresentation renameHierarchy(
            @Parameter(ref = "id") @PathParam("id") HierarchyId id,
            @RequestBody(required = true, content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(allOf = {HierarchyRepresentation.class, VersionCheckRepresentation.class})))
            HierarchyRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> {
            Hierarchy stored = service.getHierarchy(id);
            Checks.fixedValue("code", stored.code(), body.code());
            Writes.requireNoSource(body.source(), body.externalId());
            Writes.requireRead(body, () -> toRepresentation(stored), HierarchyRepresentation.READ_ONLY);
            var hierarchy = toRepresentation(externalIds.writeWithId(IdKind.HIERARCHY, id,
                    SourceSystem.ofOptionalField("source", body.source()),
                    ExternalId.ofOptionalField("externalId", body.externalId()),
                    () -> service.renameHierarchy(id, body.name())));
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id.value(), pathOf(id), hierarchy);
            return hierarchy;
        });
    }

    @DELETE
    @Path("{id}")
    @Operation(
            operationId = "deleteHierarchy",
            summary = "Deletes a hierarchy.",
            description = "The default hierarchy cannot be deleted. A hierarchy with parent links, on any date, "
                    + "cannot be deleted.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "204", description = "The hierarchy was deleted.")
    @BadRequest
    @NotFound
    @ApiErrors
    public Response deleteHierarchy(
            @Parameter(ref = "id") @PathParam("id") HierarchyId id,
            @Parameter(
                    description = "The version of the hierarchy that the caller read.",
                    required = true)
            @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> currentVersion(id), () -> {
            service.deleteHierarchy(id);
            context.recordChange(Change.DELETE, RESOURCE_TYPE, id.value(), pathOf(id), null);
            return Response.noContent().build();
        });
    }

    private static String pathOf(HierarchyId id) {
        return "fuhito/hierarchies/" + id;
    }

    // The IDs of every hierarchy of a list are read with one query.
    private List<HierarchyRepresentation> toRepresentations(List<Hierarchy> hierarchies) {
        ExternalIdLists ids = externalIds.readLists(ExternalIdRow.ResourceKind.HIERARCHY,
                hierarchies.stream().map(hierarchy -> hierarchy.id()).toList());
        return hierarchies.stream().map(hierarchy -> HierarchyRepresentation.ofHierarchy(hierarchy, ids)).toList();
    }

    private HierarchyRepresentation toRepresentation(Hierarchy hierarchy) {
        return toRepresentations(List.of(hierarchy)).getFirst();
    }

    private long currentVersion(HierarchyId id) {
        return service.getHierarchy(id).version();
    }
}
