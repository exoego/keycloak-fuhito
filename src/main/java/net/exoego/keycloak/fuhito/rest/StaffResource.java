package net.exoego.keycloak.fuhito.rest;

import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.rest.RequestContext.Change;
import net.exoego.keycloak.fuhito.service.AssignmentService;
import net.exoego.keycloak.fuhito.service.EmploymentService;
import net.exoego.keycloak.fuhito.service.PeriodOfServiceView;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.PersonService;
import net.exoego.keycloak.fuhito.store.WriteScopes;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * A shortcut for the common case of a person who joins one org unit.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.ASSIGNMENTS)
public class StaffResource {

    private final RequestContext context;
    private final EmploymentService periodsOfService;
    private final AssignmentService assignments;
    private final PersonService people;
    private final ExternalIdService externalIds;
    private final WriteScopes scopes;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param periodsOfService the operations on periods of service of the realm
     * @param assignments the operations on assignments of the realm
     * @param people the operations on people of the realm
     * @param externalIds the IDs that systems have for the resources of the realm
     * @param scopes finds the stored resources that a write changes
     */
    public StaffResource(RequestContext context, EmploymentService periodsOfService, AssignmentService assignments,
            PersonService people, ExternalIdService externalIds, WriteScopes scopes) {
        this.scopes = scopes;
        this.people = people;
        this.externalIds = externalIds;
        this.context = context;
        this.periodsOfService = periodsOfService;
        this.assignments = assignments;
    }

    @POST
    @Operation(
            operationId = "addStaff",
            summary = "Starts a period of service and adds its first assignment in one call.",
            description = "It is for a new person, and also for a person who left and comes back. The old "
                    + "period of service of that person stays as it is. The new one can have the same staff number.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "201",
            description = "The new period of service and the new assignment.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = StaffRepresentation.class)))
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public Response addStaff(StaffRepresentation body) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            Calls.checkedBody(body);
            // The org unit is checked first, so that a request without it does not get as far as the period of service.
            Checks.requiredValue("orgUnitId", body.orgUnitId());
            String personId = Writes.personId(context, people, "personId", ExtensionId.textOf(body.personId()),
                    "userId", body.userId());
            // The new period of service is checked against the others of the person, so the write locks the person.
            context.lockRows(Map.of("people", Set.of(personId)));
            PeriodOfServiceView started = Calls.staffNumberFree(context, body.staffNumber(),
                    () -> periodsOfService.startPeriodOfService(body.toNewPeriodOfService(personId)));
            var periodOfService = PeriodOfServiceRepresentation.ofView(started, externalIds.readLists(
                    ExternalId.ResourceKind.PERIOD_OF_SERVICE, List.of(started.periodOfService().id())));
            // A person who comes back has the assignments of the old periods of service.
            context.lockRows(scopes.assignmentsOfPerson(periodOfService.id().value()));
            AssignmentService.Written added =
                    assignments.addAssignment(body.toAssignment(periodOfService.id().value()));
            var assignment = AssignmentsResource.toRepresentations(List.of(added.view()), externalIds).getFirst();
            context.recordChange(Change.CREATE, PeriodsOfServiceResource.RESOURCE_TYPE, periodOfService.id().value(),
                    "fuhito/periods-of-service/" + periodOfService.id(), periodOfService);
            context.recordChange(Change.CREATE, AssignmentsResource.RESOURCE_TYPE, assignment.id().value(),
                    "fuhito/assignments/" + assignment.id(), assignment, added.propagated());
            return Response.status(Response.Status.CREATED)
                    .entity(StaffRepresentation.ofParts(periodOfService, assignment))
                    .build();
        });
    }
}
