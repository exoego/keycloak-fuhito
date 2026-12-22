package net.exoego.keycloak.fuhito.rest;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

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
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.RefKindCode;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.ChangeLogEntry.Change;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.RealmKindService;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The kinds of reference data of one realm.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.REF_ITEMS)
public class RefKindsResource {

    /**
     * The resource type of kinds of reference data in the admin event log.
     */
    public static final ResourceType RESOURCE_TYPE = ResourceType.FUHITO_REF_KIND;

    private final RequestContext context;
    private final RealmKindService service;
    private final ExternalIdService externalIds;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param service the operations on the realm of the request
     * @param externalIds the IDs that systems have for the resources of the realm
     */
    public RefKindsResource(RequestContext context, RealmKindService service, ExternalIdService externalIds) {
        this.context = context;
        this.service = service;
        this.externalIds = externalIds;
    }

    @GET
    @Operation(
            operationId = "listRefKinds",
            summary = "Lists the kinds of reference data, the fixed ones first, then the ones of the realm.")
    @APIResponse(responseCode = "200", description = "The kinds.")
    @BadRequest
    @ApiErrors
    public List<RefKindRepresentation> listRefKinds() {
        context.requireReadStructure();
        return Calls.runOperation(context, () -> toRepresentations(service.listKinds()));
    }

    @POST
    @Operation(
            operationId = "createRefKind",
            summary = "Adds a kind of reference data to the realm, such as a working time system or a collective "
                    + "agreement.",
            description = "The body needs `code`, `primaryLanguage`, and `names`. Its items are reference items with "
                    + "the code as their kind. Attributes of the type `REF_ITEM` can point to it.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "201",
            description = "The new kind.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = RefKindRepresentation.class)))
    @BadRequest
    @ContentTooLarge
    @ApiErrors
    public Response createRefKind(RefKindRepresentation body) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            Calls.checkedBody(body);
            Writes.requireNoSource(body.source(), body.externalId());
            var kind = toRepresentation(externalIds.createWithId(IdKind.REF_KIND,
                    SourceSystem.ofOptionalField("source", body.source()),
                    ExternalId.ofOptionalField("externalId", body.externalId()),
                    () -> service.createKind(RefKindCode.ofOptionalField("code", body.code()),
                            LanguageTags.ofOptionalField("primaryLanguage", body.primaryLanguage()),
                            LanguageTags.keysOfField("names", body.names())), view -> view.id()));
            context.recordChange(Change.CREATE, RESOURCE_TYPE, kind.code(), pathOf(kind.code()), kind);
            return Response.status(Response.Status.CREATED).entity(kind).build();
        });
    }

    @PUT
    @Path("{code}")
    @Operation(
            operationId = "renameRefKind",
            summary = "Changes the names of a kind of the realm.",
            description = "The code never changes. The body can leave it out or give the code of the path. Another "
                    + "code fails with 400 and `invalid.value_fixed`. With `source` and `externalId`, the kind gets "
                    + "that ID of that system. `source` with no `externalId` fails with 400 and "
                    + "`invalid.value_fixed`, because a kind keeps no system that made it.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The changed kind.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public RefKindRepresentation renameRefKind(
            @Parameter(description = "The code of the kind.")
            @PathParam("code") String code,
            @RequestBody(required = true, content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(allOf = {RefKindRepresentation.class, VersionCheckRepresentation.class})))
            RefKindRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(code), () -> {
            Checks.fixedValue("code", code, body.code());
            RealmKindService.View stored = service.getKind(kindOf(code));
            Writes.requireNoSource(body.source(), body.externalId());
            Writes.requireRead(body, () -> toRepresentation(stored), RefKindRepresentation.READ_ONLY);
            var kind = toRepresentation(externalIds.writeWithId(stored.id(),
                    SourceSystem.ofOptionalField("source", body.source()),
                    ExternalId.ofOptionalField("externalId", body.externalId()),
                    () -> service.renameKind(kindOf(code),
                            LanguageTags.ofOptionalField("primaryLanguage", body.primaryLanguage()),
                            LanguageTags.keysOfField("names", body.names()))));
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, code, pathOf(code), kind);
            return kind;
        });
    }

    @DELETE
    @Path("{code}")
    @Operation(
            operationId = "deleteRefKind",
            summary = "Removes a kind of the realm that has no items.",
            description = "A kind with items fails with 409 and `ref_kind.in_use`. So does a kind that a definition "
                    + "of an attribute has as `refKind`. The error then names the definition in `target` and `name`.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "204", description = "The kind is gone.")
    @BadRequest
    @NotFound
    @ApiErrors
    public Response deleteRefKind(
            @Parameter(description = "The code of the kind.")
            @PathParam("code") String code,
            @Parameter(
                    description = "The version of the kind that the caller read.",
                    required = true)
            @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> currentVersion(code), () -> {
            service.deleteKind(kindOf(code));
            context.recordChange(Change.DELETE, RESOURCE_TYPE, code, pathOf(code), null);
            return Response.noContent().build();
        });
    }

    private static String pathOf(String code) {
        return "fuhito/ref-kinds/" + code;
    }

    // The IDs of every kind of a list are read with one query. A fixed kind has no ID.
    private List<RefKindRepresentation> toRepresentations(List<RealmKindService.View> kinds) {
        ExternalIdLists ids = externalIds.readLists(
                kinds.stream().map(RealmKindService.View::id).filter(Objects::nonNull).toList());
        Locale language = context.nameLanguage();
        return kinds.stream().map(kind -> RefKindRepresentation.ofView(kind, ids, language)).toList();
    }

    private RefKindRepresentation toRepresentation(RealmKindService.View kind) {
        return toRepresentations(List.of(kind)).getFirst();
    }

    private long currentVersion(String code) {
        return service.getKind(kindOf(code)).version();
    }

    // A code in another form fails as an unknown code does, as an ID of a path does.
    private static RefKindCode kindOf(String code) {
        if (!Checks.isCode(code)) {
            throw FuhitoException.notFound("ref_kind.not_found", Map.of("code", code));
        }
        return new RefKindCode(code);
    }
}
