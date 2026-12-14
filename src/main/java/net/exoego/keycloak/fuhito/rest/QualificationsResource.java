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
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.rest.RequestContext.Change;
import net.exoego.keycloak.fuhito.service.Cursor;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.Page;
import net.exoego.keycloak.fuhito.service.PersonService;
import net.exoego.keycloak.fuhito.service.QualificationService;
import net.exoego.keycloak.fuhito.service.QualificationView;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The qualifications of one realm.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.QUALIFICATIONS)
public class QualificationsResource {

    /**
     * The resource type of qualifications in the admin event log.
     */
    public static final ResourceType RESOURCE_TYPE = ResourceType.FUHITO_QUALIFICATION;

    private final RequestContext context;
    private final QualificationService service;
    private final PersonService people;
    private final ExternalIdService externalIds;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param service the operations on the realm of the request
     * @param people the operations on people of the realm
     * @param externalIds the IDs that systems have for the resources of the realm
     */
    public QualificationsResource(RequestContext context, QualificationService service, PersonService people,
            ExternalIdService externalIds) {
        this.context = context;
        this.service = service;
        this.people = people;
        this.externalIds = externalIds;
    }

    @GET
    @Operation(
            operationId = "listQualifications",
            summary = "Lists the qualifications of the realm, ordered by ID.",
            description = "To read every qualification, follow the `Link` header of each response.")
    @APIResponse(
            responseCode = "200",
            description = "The qualifications.",
            headers = {
                @Header(
                        name = "Link",
                        description = "The URL of the next page, with `rel=\"next\"`. It is there when the page "
                                + "is full. A full page can be the last one, and the next page is then empty.",
                        schema = @Schema(type = SchemaType.STRING))},
            content = @Content(mediaType = "application/json",
                    schema = @Schema(type = SchemaType.ARRAY, implementation = QualificationRepresentation.class)))
    @BadRequest
    @ApiErrors
    public Response listQualifications(
            @Parameter(description = "The code of a kind of qualification to keep.")
            @QueryParam("kind") String kind,
            @Parameter(
                    description = "A date to keep the qualifications that hold on it. Leave it out for every date.",
                    schema = @Schema(format = "date"))
            @QueryParam("asOf") String asOf,
            @Parameter(
                    description = "The number of entries to skip. It cannot be used with `after`.",
                    schema = @Schema(minimum = "0", defaultValue = "0"))
            @QueryParam("first") Integer first,
            @Parameter(
                    description = "The largest number of entries to return.",
                    schema = @Schema(minimum = "0", maximum = "1000", defaultValue = "100"))
            @QueryParam("max") Integer max,
            @Parameter(description = "The cursor from the `Link` header of the page before.")
            @QueryParam("after") String after) {
        context.requireRead();
        return Calls.runOperation(context, () -> {
            Cursor.requireAlone(after, first);
            return Pages.ofEntries(context,
                    toRepresentations(service.listQualifications(kind, asOf, Page.ofRequest(first, max), after),
                            externalIds),
                    Page.ofRequest(first, max).max(),
                    qualification -> Cursor.encodeValues(Cursor.QUALIFICATIONS, qualification.id()));
        });
    }

    @GET
    @Path("count")
    @Operation(
            operationId = "countQualifications",
            summary = "Counts the qualifications that `GET /qualifications` lists with the same filters.")
    @APIResponse(responseCode = "200", description = "The number of qualifications on all pages.")
    @BadRequest
    @ApiErrors
    public CountRepresentation countQualifications(
            @Parameter(description = "The code of a kind of qualification to keep.")
            @QueryParam("kind") String kind,
            @Parameter(
                    description = "A date to keep the qualifications that hold on it. Leave it out for every date.",
                    schema = @Schema(format = "date"))
            @QueryParam("asOf") String asOf) {
        context.requireRead();
        return Calls.runOperation(context, () -> new CountRepresentation(service.countQualifications(kind, asOf)));
    }

    @POST
    @Operation(
            operationId = "addQualification",
            summary = "Adds a qualification of a person.",
            description = "The body needs `personId`, `userId`, or both of the same person.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "201",
            description = "The new qualification.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = QualificationRepresentation.class)))
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public Response addQualification(QualificationRepresentation body) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            Calls.checkedBody(body);
            var qualification = toRepresentation(service.addQualification(body.toValues(
                    Writes.personId(context, people, "personId", body.personId(), "userId", body.userId()))));
            context.recordChange(Change.CREATE, RESOURCE_TYPE, qualification.id(), pathOf(qualification.id()),
                    qualification);
            return Response.status(Response.Status.CREATED).entity(qualification).build();
        });
    }

    @GET
    @Path("{id}")
    @Operation(operationId = "getQualification", summary = "Returns one qualification.")
    @APIResponse(responseCode = "200", description = "The qualification.")
    @NotFound
    @BadRequest
    @ApiErrors
    public QualificationRepresentation getQualification(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id) {
        context.requireRead();
        return Calls.runOperation(context, () -> toRepresentation(service.getQualification(id)));
    }

    @PUT
    @Path("{id}")
    @Operation(
            operationId = "replaceQualification",
            summary = "Replaces the kind, the number, the dates, and the attributes of a qualification.",
            description = "The person never changes. The body can leave out `personId` and `userId`, or give the "
                    + "ones of the stored person. Another person fails with 400 and `invalid.value_fixed`.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The changed qualification.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public QualificationRepresentation replaceQualification(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @RequestBody(required = true, content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(allOf = {QualificationRepresentation.class, VersionCheckRepresentation.class})))
            QualificationRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> {
            QualificationView view = service.getQualification(id);
            Qualification stored = view.qualification();
            Checks.fixedValue("personId", stored.personId(), body.personId());
            Checks.fixedValue("userId", stored.userId(), body.userId());
            Writes.requireSource(stored.source(), body.source(), body.externalId());
            Writes.requireRead(body, () -> toRepresentation(view), QualificationRepresentation.READ_ONLY);
            var qualification = toRepresentation(service.replaceQualification(id, body.toValues(null)));
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id, pathOf(id), qualification);
            return qualification;
        });
    }

    @DELETE
    @Path("{id}")
    @Operation(operationId = "deleteQualification", summary = "Deletes a qualification.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "204", description = "The qualification was deleted.")
    @BadRequest
    @NotFound
    @ApiErrors
    public Response deleteQualification(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The version of the qualification that the caller read.",
                    required = true)
            @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> currentVersion(id), () -> {
            service.deleteQualification(id);
            context.recordChange(Change.DELETE, RESOURCE_TYPE, id, pathOf(id), null);
            return Response.noContent().build();
        });
    }

    private static String pathOf(String id) {
        return "fuhito/qualifications/" + id;
    }

    // The IDs of every qualification of a list are read with one query.
    static List<QualificationRepresentation> toRepresentations(List<QualificationView> views,
            ExternalIdService externalIds) {
        ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.QUALIFICATION,
                views.stream().map(view -> view.qualification().id()).toList());
        return views.stream().map(view -> QualificationRepresentation.ofView(view, ids)).toList();
    }

    private QualificationRepresentation toRepresentation(QualificationView view) {
        return toRepresentations(List.of(view), externalIds).getFirst();
    }

    private long currentVersion(String id) {
        return service.getQualification(id).qualification().version();
    }
}
