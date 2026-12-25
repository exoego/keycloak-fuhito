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
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ReportingLine.LineKind;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.ChangeLogEntry.Change;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.PersonService;
import net.exoego.keycloak.fuhito.service.ReportingLineService;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The reporting lines of one realm.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.REPORTING_LINES)
public class ReportingLinesResource {

    /**
     * The resource type of reporting lines in the admin event log.
     */
    public static final ResourceType RESOURCE_TYPE = ResourceType.FUHITO_REPORTING_LINE;

    private final RequestContext context;
    private final ReportingLineService service;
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
    public ReportingLinesResource(RequestContext context, ReportingLineService service, PersonService people,
            ExternalIdService externalIds) {
        this.context = context;
        this.service = service;
        this.people = people;
        this.externalIds = externalIds;
    }

    @POST
    @Operation(operationId = "addReportingLine", summary = "Adds a reporting line from an assignment to a manager.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "201",
            description = "The new line.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ReportingLineRepresentation.class)))
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public Response addReportingLine(ReportingLineRepresentation body) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            Calls.checkedBody(body);
            Writes.requireNoSource(body.source(), body.externalId());
            AssignmentId assignmentId = body.assignmentId();
            Writes.lockParent(context, "assignments", assignmentId.value());
            PersonId manager = Writes.personId(context, people, "managerPersonId", body.managerPersonId(),
                    "managerUserId", body.managerUserId());
            var line = toRepresentation(externalIds.createWithId(IdKind.REPORTING_LINE,
                    SourceSystem.ofOptionalField("source", body.source()),
                    ExternalId.ofOptionalField("externalId", body.externalId()),
                    () -> service.addReportingLine(assignmentId, manager,
                            Checks.optionalEnum("kind", LineKind.class, body.kind(), LineKind.SOLID), body.validFrom(),
                            body.validTo()),
                    created -> created.id()));
            context.recordChange(Change.CREATE, RESOURCE_TYPE, line.id().value(), pathOf(line.id()), line);
            return Response.status(Response.Status.CREATED).entity(line).build();
        });
    }

    @GET
    @Path("{id}")
    @Operation(operationId = "getReportingLine", summary = "Returns one reporting line.")
    @APIResponse(responseCode = "200", description = "The line.")
    @NotFound
    @BadRequest
    @ApiErrors
    public ReportingLineRepresentation getReportingLine(
            @Parameter(ref = "id") @PathParam("id") ReportingLineId id) {
        context.requireRead();
        return Calls.runOperation(context, () -> toRepresentation(service.getReportingLine(id)));
    }

    @PUT
    @Path("{id}/end")
    @Operation(
            operationId = "endReportingLine",
            summary = "Sets the end of a reporting line.",
            description = "The end can move earlier or later. A later end that takes the line out of its "
                    + "assignment fails with 409 and `reporting_line.outside_assignment`. A later end of a solid "
                    + "line that would then share a date with another solid line of the assignment fails with 409 "
                    + "and `reporting_line.solid_exists`.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The changed line.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public ReportingLineRepresentation endReportingLine(
            @Parameter(ref = "id") @PathParam("id") ReportingLineId id,
            EndRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> {
            var line = toRepresentation(service.endReportingLine(id, body.validTo()));
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id.value(), pathOf(id) + "/end", line);
            return line;
        });
    }

    @DELETE
    @Path("{id}/end")
    @Operation(
            operationId = "removeReportingLineEnd",
            summary = "Removes the end of a reporting line.",
            description = "The line then lasts as long as its assignment. A solid line that would then share a date "
                    + "with another solid line of the assignment fails with 409 and `reporting_line.solid_exists`.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The changed line.")
    @BadRequest
    @NotFound
    @ApiErrors
    public ReportingLineRepresentation removeReportingLineEnd(
            @Parameter(ref = "id") @PathParam("id") ReportingLineId id,
            @Parameter(
                    description = "The version of the line that the caller read.",
                    required = true)
            @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> currentVersion(id), () -> {
            var line = toRepresentation(service.removeEnd(id));
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id.value(), pathOf(id) + "/end", line);
            return line;
        });
    }

    @DELETE
    @Path("{id}")
    @Operation(
            operationId = "deleteReportingLine",
            summary = "Deletes a reporting line, as if it had never been stored.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "204", description = "The line was deleted.")
    @BadRequest
    @NotFound
    @ApiErrors
    public Response deleteReportingLine(
            @Parameter(ref = "id") @PathParam("id") ReportingLineId id,
            @Parameter(
                    description = "The version of the line that the caller read.",
                    required = true)
            @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> currentVersion(id), () -> {
            service.deleteReportingLine(id);
            context.recordChange(Change.DELETE, RESOURCE_TYPE, id.value(), pathOf(id), null);
            return Response.noContent().build();
        });
    }

    private static String pathOf(ReportingLineId id) {
        return "fuhito/reporting-lines/" + id;
    }

    // The IDs of every line of a list are read with one query.
    static List<ReportingLineRepresentation> toRepresentations(List<ReportingLine> lines,
            ExternalIdService externalIds) {
        ExternalIdLists ids = externalIds.readLists(lines.stream().map(line -> line.id()).toList());
        return lines.stream().map(line -> ReportingLineRepresentation.ofLine(line, ids)).toList();
    }

    private ReportingLineRepresentation toRepresentation(ReportingLine line) {
        return toRepresentations(List.of(line), externalIds).getFirst();
    }

    private long currentVersion(ReportingLineId id) {
        return service.getReportingLine(id).version();
    }
}
