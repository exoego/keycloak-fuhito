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
import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.rest.RequestContext.Change;
import net.exoego.keycloak.fuhito.service.ChangeLogService;
import net.exoego.keycloak.fuhito.service.ChangeOrderService;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The change orders of one realm.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.CHANGE_ORDERS)
public class ChangeOrdersResource {

    /**
     * The resource type of change orders in the admin event log.
     */
    public static final ResourceType RESOURCE_TYPE = ResourceType.FUHITO_CHANGE_ORDER;

    private final RequestContext context;
    private final ChangeOrderService service;
    private final ChangeLogService changeLog;
    private final ExternalIdService externalIds;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param service the operations on the realm of the request
     * @param changeLog the reads of the change log of the realm
     * @param externalIds the IDs that systems have for the resources of the realm
     */
    public ChangeOrdersResource(RequestContext context, ChangeOrderService service, ChangeLogService changeLog,
            ExternalIdService externalIds) {
        this.context = context;
        this.service = service;
        this.changeLog = changeLog;
        this.externalIds = externalIds;
    }

    @GET
    @Path("{id}/changes")
    @Operation(
            operationId = "listChangeOrderChanges",
            summary = "Lists the writes that belong to a change order, oldest first.")
    @APIResponse(responseCode = "200", description = "The entries.")
    @NotFound
    @BadRequest
    @ApiErrors
    public List<ChangeLogRepresentation> listChangeOrderChanges(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The number of entries to skip.",
                    schema = @Schema(minimum = "0", defaultValue = "0"))
            @QueryParam("first") Integer first,
            @Parameter(
                    description = "The largest number of entries to return.",
                    schema = @Schema(minimum = "0", maximum = "1000", defaultValue = "100"))
            @QueryParam("max") Integer max) {
        context.requireRead();
        return Calls.runOperation(context, () -> changeLog.ofChangeOrder(id, first, max).stream()
                .map(ChangeLogRepresentation::ofEntry)
                .toList());
    }

    @GET
    @Path("{id}/changes/count")
    @Operation(
            operationId = "countChangeOrderChanges",
            summary = "Counts the writes that `GET /change-orders/{id}/changes` lists.")
    @APIResponse(responseCode = "200", description = "The number of entries.")
    @NotFound
    @BadRequest
    @ApiErrors
    public CountRepresentation countChangeOrderChanges(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id) {
        context.requireRead();
        return Calls.runOperation(context, () -> new CountRepresentation(changeLog.countOfChangeOrder(id)));
    }

    @GET
    @Operation(
            operationId = "listChangeOrders",
            summary = "Lists the change orders with an effective date in a range, newest effective date first.")
    @APIResponse(responseCode = "200", description = "The orders.")
    @BadRequest
    @ApiErrors
    public List<ChangeOrderRepresentation> listChangeOrders(
            @Parameter(description = "The first effective date to return.", schema = @Schema(format = "date"))
            @QueryParam("from") String from,
            @Parameter(description = "The first effective date not to return.", schema = @Schema(format = "date"))
            @QueryParam("to") String to,
            @Parameter(
                    description = "The number of entries to skip.",
                    schema = @Schema(minimum = "0", defaultValue = "0"))
            @QueryParam("first") Integer first,
            @Parameter(
                    description = "The largest number of entries to return.",
                    schema = @Schema(minimum = "0", maximum = "1000", defaultValue = "100"))
            @QueryParam("max") Integer max) {
        context.requireRead();
        return Calls.runOperation(context,
                () -> toRepresentations(service.listChangeOrders(from, to, first, max)));
    }

    @GET
    @Path("count")
    @Operation(
            operationId = "countChangeOrders",
            summary = "Counts the change orders that `GET /change-orders` lists with the same filters.")
    @APIResponse(responseCode = "200", description = "The number of orders on all pages.")
    @BadRequest
    @ApiErrors
    public CountRepresentation countChangeOrders(
            @Parameter(description = "The first effective date to count.", schema = @Schema(format = "date"))
            @QueryParam("from") String from,
            @Parameter(description = "The first effective date not to count.", schema = @Schema(format = "date"))
            @QueryParam("to") String to) {
        context.requireRead();
        return Calls.runOperation(context, () -> new CountRepresentation(service.countChangeOrders(from, to)));
    }

    @GET
    @Path("{id}")
    @Operation(operationId = "getChangeOrder", summary = "Returns one change order.")
    @APIResponse(responseCode = "200", description = "The order.")
    @NotFound
    @BadRequest
    @ApiErrors
    public ChangeOrderRepresentation getChangeOrder(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id) {
        context.requireRead();
        return Calls.runOperation(context, () -> toRepresentation(service.getChangeOrder(id)));
    }

    @POST
    @Operation(operationId = "createChangeOrder", summary = "Creates a change order.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "201",
            description = "The new order.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ChangeOrderRepresentation.class)))
    @BadRequest
    @ContentTooLarge
    @ApiErrors
    public Response createChangeOrder(ChangeOrderRepresentation body) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            Calls.checkedBody(body);
            Writes.requireNoSource(body.source(), body.externalId());
            var order = toRepresentation(externalIds.createWithId(ExternalId.ResourceKind.CHANGE_ORDER, body.source(),
                    body.externalId(), () -> service.createChangeOrder(body.toValues()), ChangeOrder::id));
            context.recordChange(Change.CREATE, RESOURCE_TYPE, order.id(), pathOf(order.id()), order);
            return Response.status(Response.Status.CREATED).entity(order).build();
        });
    }

    @PUT
    @Path("{id}")
    @Operation(
            operationId = "updateChangeOrder",
            summary = "Replaces the values of a change order.",
            description = "With `source` and `externalId`, the order gets that ID of that system. `source` with no "
                    + "`externalId` fails with 400 and `invalid.value_fixed`, because an order keeps no system that "
                    + "made it. Once the order is announced or an entry of the change log names it, another "
                    + "`effectiveDate`, `approverUserId`, or `requesterUserId` fails with 409 and "
                    + "`change_order.value_fixed`.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The changed order.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public ChangeOrderRepresentation updateChangeOrder(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @RequestBody(required = true, content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(allOf = {ChangeOrderRepresentation.class, VersionCheckRepresentation.class})))
            ChangeOrderRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> {
            Writes.requireNoSource(body.source(), body.externalId());
            Writes.requireRead(body, () -> toRepresentation(service.getChangeOrder(id)),
                    ChangeOrderRepresentation.READ_ONLY);
            var order = toRepresentation(externalIds.writeWithId(ExternalId.ResourceKind.CHANGE_ORDER, id,
                    body.source(), body.externalId(), () -> service.updateChangeOrder(id, body.toValues())));
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id, pathOf(id), order);
            return order;
        });
    }

    @POST
    @Path("{id}/announce")
    @Operation(
            operationId = "announceChangeOrder",
            summary = "Records that a change order was announced.",
            description = "It sets `announcedAt` to now and `announcedByUserId` to the caller. No other write sets "
                    + "them or takes them back. Only a restore sets them, as its export has them, and it needs the "
                    + "role `fuhito-restore`. No request can set a time in the future. An application that "
                    + "announces on a set day calls this on that day.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The changed order.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public ChangeOrderRepresentation announceChangeOrder(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            VersionCheckRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> {
            var order = toRepresentation(service.announceChangeOrder(id, context.callerUserId()));
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id, pathOf(id) + "/announce", order);
            return order;
        });
    }

    @DELETE
    @Path("{id}")
    @Operation(
            operationId = "deleteChangeOrder",
            summary = "Deletes a change order.",
            description = "A change order with writes cannot be deleted.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "204", description = "The order was deleted.")
    @BadRequest
    @NotFound
    @ApiErrors
    public Response deleteChangeOrder(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The version of the order that the caller read.",
                    required = true)
            @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> currentVersion(id), () -> {
            service.deleteChangeOrder(id);
            context.recordChange(Change.DELETE, RESOURCE_TYPE, id, pathOf(id), null);
            return Response.noContent().build();
        });
    }

    private static String pathOf(String id) {
        return "fuhito/change-orders/" + id;
    }

    // The IDs of every order of a list are read with one query.
    private List<ChangeOrderRepresentation> toRepresentations(List<ChangeOrder> orders) {
        ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.CHANGE_ORDER,
                orders.stream().map(ChangeOrder::id).toList());
        return orders.stream().map(order -> ChangeOrderRepresentation.ofOrder(order, ids)).toList();
    }

    private ChangeOrderRepresentation toRepresentation(ChangeOrder order) {
        return toRepresentations(List.of(order)).getFirst();
    }

    private long currentVersion(String id) {
        return service.getChangeOrder(id).version();
    }
}
