package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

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
import net.exoego.keycloak.fuhito.domain.AnyRefItemCode;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKindCode;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.ChangeLogEntry.Change;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.Page;
import net.exoego.keycloak.fuhito.service.RefItemService;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The reference items of one realm.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.REF_ITEMS)
public class RefItemsResource {

    /**
     * The resource type of reference items in the admin event log.
     */
    public static final ResourceType RESOURCE_TYPE = ResourceType.FUHITO_REF_ITEM;

    private final RequestContext context;
    private final RefItemService service;
    private final ExternalIdService externalIds;
    private final StructureLimit limit;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param service the operations on the realm of the request
     * @param externalIds the IDs that systems have for the resources of the realm
     * @param limit how far ahead a caller who may read only the structure may read
     */
    RefItemsResource(RequestContext context, RefItemService service, ExternalIdService externalIds,
            StructureLimit limit) {
        this.context = context;
        this.service = service;
        this.externalIds = externalIds;
        this.limit = limit;
    }

    @GET
    @Operation(
            operationId = "listRefItems",
            summary = "Lists the items of a kind, ordered by display order and then by code.",
            description = "Each item has the names of the date. A date before the first names of an item gets "
                    + "its first names.")
    @APIResponse(responseCode = "200", description = "The items.")
    @BadRequest
    @ApiErrors
    public List<RefItemRepresentation> listRefItems(
            @Parameter(required = true, description = "A fixed kind such as `UNIT_TYPE`, or the code of a kind that the realm added.")
            @QueryParam("kind") String kind,
            @Parameter(description = "True to also return inactive items.", schema = @Schema(defaultValue = "false"))
            @QueryParam("includeInactive") boolean includeInactive,
            @Parameter(description = "The date of the names. The default is today in the time zone of the realm.")
            @QueryParam("asOf") LocalDate asOf,
            @Parameter(ref = "first") @QueryParam("first") Integer first,
            @Parameter(ref = "max") @QueryParam("max") Integer max) {
        context.requireReadStructure();
        return Calls.runOperation(context,
                () -> toRepresentations(service.listItems(RefKindCode.ofOptionalField("kind", kind), includeInactive,
                limit.checkedDate(asOf), Page.ofRequest(first, max)).stream().map(limit::withinLimit).toList()));
    }

    @GET
    @Path("count")
    @Operation(
            operationId = "countRefItems",
            summary = "Counts the items that `GET /ref-items` lists with the same filters.",
            description = "Every item has names on every date, so the count is the same for every date.")
    @APIResponse(responseCode = "200", description = "The number of items on all pages.")
    @BadRequest
    @ApiErrors
    public CountRepresentation countRefItems(
            @Parameter(required = true, description = "A fixed kind such as `UNIT_TYPE`, or the code of a kind that the realm added.")
            @QueryParam("kind") String kind,
            @Parameter(description = "True to also count inactive items.", schema = @Schema(defaultValue = "false"))
            @QueryParam("includeInactive") boolean includeInactive) {
        context.requireReadStructure();
        return Calls.runOperation(context,
                () -> new CountRepresentation(service.countItems(RefKindCode.ofOptionalField("kind", kind),
                includeInactive)));
    }

    @GET
    @Path("{id}")
    @Operation(operationId = "getRefItem", summary = "Returns one item with the names of a date.")
    @APIResponse(responseCode = "200", description = "The item.")
    @NotFound
    @BadRequest
    @ApiErrors
    public RefItemRepresentation getRefItem(
            @Parameter(ref = "id") @PathParam("id") RefItemId id,
            @Parameter(description = "The date of the names. The default is today in the time zone of the realm.")
            @QueryParam("asOf") LocalDate asOf) {
        context.requireReadStructure();
        return Calls.runOperation(context,
                () -> toRepresentation(limit.withinLimit(service.getItem(id, limit.checkedDate(asOf)))));
    }

    @GET
    @Path("{id}/history")
    @Operation(
            operationId = "getRefItemHistory",
            summary = "Returns every period of the names of an item.",
            description = "A caller who may read only the structure gets 403 when the realm attribute "
                    + "`fuhito.structure.daysAhead` limits how far ahead the caller may read.")
    @APIResponse(responseCode = "200", description = "The names of every period, oldest first.")
    @NotFound
    @BadRequest
    @ApiErrors
    public RefItemHistoryRepresentation getRefItemHistory(
            @Parameter(ref = "id") @PathParam("id") RefItemId id) {
        context.requireReadStructure();
        return Calls.runOperation(context, () -> {
            limit.requireEveryDate();
            RefItemService.History history = service.historyOf(id);
            return RefItemHistoryRepresentation.ofHistory(history,
                    externalIds.readLists(List.of(history.item().id())),
                    context.nameLanguage());
        });
    }

    @POST
    @Operation(
            operationId = "createRefItem",
            summary = "Creates an item.",
            description = "The body needs `kind`, `code`, `primaryLanguage`, and `names`. With `validFrom`, the names "
                    + "hold from that date. Without it, they hold for every date.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "201",
            description = "The new item.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = RefItemRepresentation.class)))
    @BadRequest
    @ContentTooLarge
    @ApiErrors
    public Response createRefItem(RefItemRepresentation body) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            Calls.checkedBody(body);
            Writes.requireNoSource(body.source(), body.externalId());
            var item = toRepresentation(externalIds.createWithId(IdKind.REF_ITEM,
                    SourceSystem.ofOptionalField("source", body.source()),
                    ExternalId.ofOptionalField("externalId", body.externalId()),
                    () -> service.createItem(RefKindCode.ofOptionalField("kind", body.kind()),
                            AnyRefItemCode.ofOptionalField("code", body.code()),
                    LanguageTags.ofOptionalField("primaryLanguage", body.primaryLanguage()),
                    LanguageTags.keysOfField("names", body.names()), body.displayOrder(), body.attributes(),
                    body.toMarks(),
                    !Boolean.FALSE.equals(body.active()), body.validFrom()), created -> created.id()));
            context.recordChange(Change.CREATE, RESOURCE_TYPE, item.id().value(), pathOf(item.id()), item);
            return Response.status(Response.Status.CREATED).entity(item).build();
        });
    }

    @PUT
    @Path("{id}")
    @Operation(
            operationId = "updateRefItem",
            summary = "Replaces the changeable values of an item.",
            description = "The kind and the code never change. The body can leave them out or give the stored ones. "
                    + "Another kind or code fails with 400 and `invalid.value_fixed`. Only the names have "
                    + "dates. With `validFrom`, the new names hold from that date until the next stored names, and "
                    + "the old names stay for the dates before. A date that starts stored names corrects them. "
                    + "Without `validFrom`, the write changes the names of today. The response has the names of "
                    + "that date. With `source` and `externalId`, the item gets that ID of that system. `source` with "
                    + "no `externalId` fails with 400 and `invalid.value_fixed`, because an item keeps no system that "
                    + "made it.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The changed item.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public RefItemRepresentation updateRefItem(
            @Parameter(ref = "id") @PathParam("id") RefItemId id,
            @RequestBody(required = true, content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(allOf = {RefItemRepresentation.class, VersionCheckRepresentation.class})))
            RefItemRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> service.versionOf(id), () -> {
            RefItem stored = service.getItem(id);
            Checks.fixedValue("kind", stored.kind(), RefKindCode.ofOptionalField("kind", body.kind()));
            Checks.fixedValue("code", stored.code(), AnyRefItemCode.ofOptionalField("code", body.code()));
            Writes.requireNoSource(body.source(), body.externalId());
            Writes.requireRead(body, () -> toRepresentation(service.getItem(id, body.validFrom())),
                    RefItemRepresentation.READ_ONLY);
            var item = toRepresentation(externalIds.writeWithId(id,
                    SourceSystem.ofOptionalField("source", body.source()),
                    ExternalId.ofOptionalField("externalId", body.externalId()),
                    () -> service.updateItem(id,
                    LanguageTags.ofOptionalField("primaryLanguage", body.primaryLanguage()),
                    LanguageTags.keysOfField("names", body.names()), body.displayOrder(), body.attributes(),
                    body.active(), body.toMarks(), body.validFrom())));
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id.value(), pathOf(id), item);
            return item;
        });
    }

    @DELETE
    @Path("{id}")
    @Operation(
            operationId = "deleteRefItem",
            summary = "Deletes an item.",
            description = "An item that a field of a resource names fails with 409 and `ref_item.in_use`. So does an "
                    + "item whose code is the value of an attribute of the type `REF_ITEM` for its kind, also in a "
                    + "list or in a past or future version. The error then names the attribute in `target` and "
                    + "`name`. A value of the item itself does not count. Deactivate an item in use instead.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "204", description = "The item was deleted.")
    @BadRequest
    @NotFound
    @ApiErrors
    public Response deleteRefItem(
            @Parameter(ref = "id") @PathParam("id") RefItemId id,
            @Parameter(
                    description = "The version of the item that the caller read.",
                    required = true)
            @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> service.versionOf(id), () -> {
            service.deleteItem(id);
            context.recordChange(Change.DELETE, RESOURCE_TYPE, id.value(), pathOf(id), null);
            return Response.noContent().build();
        });
    }

    private static String pathOf(RefItemId id) {
        return "fuhito/ref-items/" + id;
    }

    // The IDs of every item of a list are read with one query.
    private List<RefItemRepresentation> toRepresentations(List<RefItem> items) {
        ExternalIdLists ids = externalIds.readLists(items.stream().map(item -> item.id()).toList());
        Locale language = context.nameLanguage();
        return items.stream().map(item -> RefItemRepresentation.ofItem(item, ids, language)).toList();
    }

    private RefItemRepresentation toRepresentation(RefItem item) {
        return toRepresentations(List.of(item)).getFirst();
    }
}
