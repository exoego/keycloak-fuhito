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
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.rest.RequestContext.Change;
import net.exoego.keycloak.fuhito.service.AssignmentService;
import net.exoego.keycloak.fuhito.service.AssignmentView;
import net.exoego.keycloak.fuhito.service.Cursor;
import net.exoego.keycloak.fuhito.service.EndedOnStartChanges;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.MembershipService;
import net.exoego.keycloak.fuhito.service.Page;
import net.exoego.keycloak.fuhito.service.RemovalService;
import net.exoego.keycloak.fuhito.store.ResourceRemoval;
import net.exoego.keycloak.fuhito.store.WriteScopes;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The assignments of one realm.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.ASSIGNMENTS)
public class AssignmentsResource {

    /**
     * The resource type of assignments in the admin event log.
     */
    public static final ResourceType RESOURCE_TYPE = ResourceType.FUHITO_ASSIGNMENT;

    private final RequestContext context;
    private final AssignmentService service;
    private final ExternalIdService externalIds;
    private final MembershipService members;
    private final RemovalService removals;
    private final WriteScopes scopes;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param service the operations on the realm of the request
     * @param externalIds the IDs that systems have for the resources of the realm
     * @param members the reads of assignments in the shape of members
     * @param removals the removal of resources that were made by mistake
     * @param scopes finds the other resources that a write changes, to lock them
     */
    public AssignmentsResource(RequestContext context, AssignmentService service, ExternalIdService externalIds,
            MembershipService members, RemovalService removals, WriteScopes scopes) {
        this.scopes = scopes;
        this.externalIds = externalIds;
        this.removals = removals;
        this.members = members;
        this.context = context;
        this.service = service;
    }

    @GET
    @Operation(
            operationId = "listAssignments",
            summary = "Lists the assignments of a date across the realm, ordered by ID, in the shape of members.",
            description = "To read every assignment, follow the `Link` header of each response.")
    @APIResponse(
            responseCode = "200",
            description = "The assignments of the date.",
            headers = {
                @Header(
                        name = "Link",
                        description = "The URL of the next page, with `rel=\"next\"`. It is there when the page "
                                + "is full. A full page can be the last one, and the next page is then empty.",
                        schema = @Schema(type = SchemaType.STRING))},
            content = @Content(mediaType = "application/json",
                    schema = @Schema(type = SchemaType.ARRAY, implementation = MemberRepresentation.class)))
    @BadRequest
    @ApiErrors
    public Response listAssignments(
            @Parameter(description = "The ID of an org unit to keep. The units below do not count.")
            @QueryParam("orgUnitId") String orgUnitId,
            @Parameter(description = "The code of a job title to keep.")
            @QueryParam("jobTitle") String jobTitle,
            @Parameter(description = "The code of an occupation to keep.")
            @QueryParam("occupation") String occupation,
            @Parameter(description = "The code of an assignment kind to keep.")
            @QueryParam("kind") String kind,
            @Parameter(
                    description = "The date to read. The default is today in the time zone of the realm.",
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
            MembershipService.AssignmentQuery search = new MembershipService.AssignmentQuery(orgUnitId, jobTitle,
                    occupation, kind, asOf);
            String language = context.nameLanguage();
            return Pages.ofEntries(context,
                    MemberRepresentation.ofMembers(members.searchAssignments(search, Page.ofRequest(first, max), after),
                            language, members),
                    Page.ofRequest(first, max).max(),
                    member -> Cursor.encodeValues(Cursor.ASSIGNMENTS, member.assignmentId()));
        });
    }

    @GET
    @Path("count")
    @Operation(
            operationId = "countAssignments",
            summary = "Counts the assignments that `GET /assignments` lists with the same filters.")
    @APIResponse(responseCode = "200", description = "The number of assignments on all pages.")
    @BadRequest
    @ApiErrors
    public CountRepresentation countAssignments(
            @Parameter(description = "The ID of an org unit to keep. The units below do not count.")
            @QueryParam("orgUnitId") String orgUnitId,
            @Parameter(description = "The code of a job title to keep.")
            @QueryParam("jobTitle") String jobTitle,
            @Parameter(description = "The code of an occupation to keep.")
            @QueryParam("occupation") String occupation,
            @Parameter(description = "The code of an assignment kind to keep.")
            @QueryParam("kind") String kind,
            @Parameter(
                    description = "The date to read. The default is today in the time zone of the realm.",
                    schema = @Schema(format = "date"))
            @QueryParam("asOf") String asOf) {
        context.requireRead();
        return Calls.runOperation(context, () -> new CountRepresentation(members.countAssignments(
                new MembershipService.AssignmentQuery(orgUnitId, jobTitle, occupation, kind, asOf))));
    }

    @POST
    @Operation(operationId = "addAssignment", summary = "Adds an assignment of a period of service to an org unit.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "201",
            description = "The new assignment.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = AssignmentRepresentation.class)))
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public Response addAssignment(AssignmentRepresentation body) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            Calls.checkedBody(body);
            context.lockRows(scopes.assignmentsOfPerson(body.periodOfServiceId()));
            AssignmentService.Written added = service.addAssignment(body.toValues());
            var assignment = toRepresentation(added.view());
            // The list is known only once the assignment is there. A failure rolls the write back.
            Checks.fixedValue("endedOnStart", assignment.endedOnStart(), body.endedOnStart());
            Writes.recordAll(context, externalIds, List.of(new RequestContext.ChangeRecord(Change.CREATE,
                    RESOURCE_TYPE, assignment.id(), pathOf(assignment.id()), assignment, added.propagated())),
                    added.others());
            return Response.status(Response.Status.CREATED).entity(assignment).build();
        });
    }

    @GET
    @Path("{id}")
    @Operation(operationId = "getAssignment", summary = "Returns an assignment with the details of every period.")
    @APIResponse(responseCode = "200", description = "The assignment.")
    @NotFound
    @BadRequest
    @ApiErrors
    public AssignmentRepresentation getAssignment(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id) {
        context.requireRead();
        return Calls.runOperation(context, () -> toRepresentation(service.getAssignment(id)));
    }

    @DELETE
    @Path("{id}")
    @Operation(
            operationId = "deleteAssignment",
            summary = "Deletes an assignment that nothing refers to, with all its history.",
            description = "It works only when the assignment has no reporting line. Every period of it goes. End an assignment that held for a while instead.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "204", description = "The resource is gone.")
    @BadRequest
    @NotFound
    @ApiErrors
    public Response deleteAssignment(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The version of the assignment that the caller read.",
                    required = true)
            @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> currentVersion(id), () -> scopes.assignmentsBeside(id), () -> {
            EndedOnStartChanges endings = service.watchAssignment(id);
            removals.removeResource(ResourceRemoval.RemovableResource.ASSIGNMENT, id);
            context.recordChange(Change.DELETE, RESOURCE_TYPE, id, "fuhito/assignments/" + id, null,
                    endings.changedOthers());
            return Response.noContent().build();
        });
    }

    @PUT
    @Path("{id}/details")
    @Operation(
            operationId = "changeAssignmentDetails",
            summary = "Replaces the details of an assignment from the `validFrom` date of the body.",
            description = "The period of service and the org unit do not change.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The assignment with the details of every period.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public AssignmentRepresentation changeAssignmentDetails(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            AssignmentRepresentation.Details body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> scopes.assignmentsBeside(id), () -> {
            Writes.requireRead(body, () -> Writes.periodOn(toRepresentation(service.getAssignment(id)).periods(),
                    AssignmentRepresentation.Details::validFrom, AssignmentRepresentation.Details::validTo,
                    Checks.requiredDate("validFrom", body.validFrom())), AssignmentRepresentation.Details.READ_ONLY);
            AssignmentService.Written changed = service.changeDetails(id, body.toValues());
            var assignment = toRepresentation(changed.view());
            Writes.recordAll(context, externalIds, List.of(new RequestContext.ChangeRecord(Change.UPDATE,
                    RESOURCE_TYPE, id, pathOf(id) + "/details", assignment, changed.propagated())), changed.others());
            return assignment;
        });
    }

    @PUT
    @Path("{id}/end")
    @Operation(
            operationId = "endAssignment",
            summary = "Sets the end of an assignment.",
            description = "Its history stays readable. The end can move earlier or later. An earlier end also ends "
                    + "the reporting lines of the assignment on the date, and removes the ones that would start "
                    + "later. Each of them gets an entry of its own in the change log. A later end of a "
                    + "primary assignment that would then share a date with another primary assignment of the "
                    + "period of service fails with 409 and `assignment.primary_exists`.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The assignment with the details of every period.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public AssignmentRepresentation endAssignment(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            EndRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> scopes.assignmentsBeside(id), () -> {
            AssignmentService.Written ended = service.endAssignment(id, body.validTo());
            var assignment = toRepresentation(ended.view());
            Writes.recordAll(context, externalIds, List.of(new RequestContext.ChangeRecord(Change.UPDATE,
                    RESOURCE_TYPE, id, pathOf(id) + "/end", assignment, ended.propagated())), ended.others());
            return assignment;
        });
    }

    @POST
    @Path("{id}/move")
    @Operation(
            operationId = "moveAssignment",
            summary = "Moves a person to another org unit on a date, in one write.",
            description = "The assignment ends on the date. A new assignment of the same period of service to the new "
                    + "org unit starts on the same date, and its `endedOnStart` lists the old one. It "
                    + "keeps the occupation, the kind, the primary flag, the allocation, and the attributes. It "
                    + "keeps the job title unless the request gives one. The head flag, the display order, the "
                    + "work location, and the cost center belong to the old org unit and are not kept. The "
                    + "reporting lines of the old assignment end with it, and each gets an entry of its own in the "
                    + "change log. A failure writes nothing.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "201",
            description = "The two assignments.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = MoveRepresentation.class)))
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public Response moveAssignment(
            @Parameter(description = "The ID of the assignment to the old org unit.")
            @PathParam("id") String id,
            MoveRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> scopes.assignmentsBeside(id), () -> {
            AssignmentService.Move move = service.moveAssignment(id, body.toRequest());
            var ended = toRepresentation(move.ended());
            var started = toRepresentation(move.started());
            Writes.recordAll(context, externalIds, List.of(
                    new RequestContext.ChangeRecord(Change.UPDATE, RESOURCE_TYPE, id, pathOf(id) + "/move", ended,
                            move.propagated()),
                    new RequestContext.ChangeRecord(Change.CREATE, RESOURCE_TYPE, started.id(), pathOf(started.id()),
                            started)), move.lines());
            return Response.status(Response.Status.CREATED).entity(MoveRepresentation.ofParts(ended, started)).build();
        });
    }

    @DELETE
    @Path("{id}/end")
    @Operation(
            operationId = "removeAssignmentEnd",
            summary = "Removes the end of an assignment.",
            description = "The assignment then lasts as long as its period of service. A primary assignment that would "
                    + "then share a date with another primary assignment of the period of service, as after a move, "
                    + "fails " + "with 409 and `assignment.primary_exists`.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The assignment with the details of every period.")
    @BadRequest
    @NotFound
    @ApiErrors
    public AssignmentRepresentation removeAssignmentEnd(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The version of the assignment that the caller read.",
                    required = true)
            @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> currentVersion(id), () -> scopes.assignmentsBeside(id), () -> {
            AssignmentService.Written opened = service.removeEnd(id);
            var assignment = toRepresentation(opened.view());
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id, pathOf(id) + "/end", assignment,
                    opened.propagated());
            return assignment;
        });
    }

    private static String pathOf(String id) {
        return "fuhito/assignments/" + id;
    }

    // The IDs of every assignment of a list are read with one query.
    static List<AssignmentRepresentation> toRepresentations(List<AssignmentView> views, ExternalIdService externalIds) {
        ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.ASSIGNMENT,
                views.stream().map(AssignmentView::assignmentId).toList());
        return views.stream().map(view -> AssignmentRepresentation.ofView(view, ids)).toList();
    }

    private AssignmentRepresentation toRepresentation(AssignmentView view) {
        return toRepresentations(List.of(view), externalIds).getFirst();
    }

    private long currentVersion(String id) {
        return service.versionOf(id);
    }
}
