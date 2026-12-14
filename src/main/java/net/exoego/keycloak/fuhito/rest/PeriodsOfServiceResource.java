package net.exoego.keycloak.fuhito.rest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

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
import net.exoego.keycloak.fuhito.service.Cursor;
import net.exoego.keycloak.fuhito.service.CutRecords;
import net.exoego.keycloak.fuhito.service.EmploymentService;
import net.exoego.keycloak.fuhito.service.PeriodOfServiceView;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;
import net.exoego.keycloak.fuhito.service.LeaveService;
import net.exoego.keycloak.fuhito.service.OrgUnitService;
import net.exoego.keycloak.fuhito.service.OrgUnitState;
import net.exoego.keycloak.fuhito.service.Page;
import net.exoego.keycloak.fuhito.service.PersonService;
import net.exoego.keycloak.fuhito.service.PromotionService;
import net.exoego.keycloak.fuhito.service.TermsChange;
import net.exoego.keycloak.fuhito.service.Today;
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
 * The periods of service of one realm.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.PERIODS_OF_SERVICE)
public class PeriodsOfServiceResource {

    /**
     * The resource type of periods of service in the admin event log.
     */
    public static final ResourceType RESOURCE_TYPE = ResourceType.FUHITO_PERIOD_OF_SERVICE;

    private final RequestContext context;
    private final EmploymentService service;
    private final ExternalIdService externalIds;
    private final PersonService people;
    private final AssignmentService assignments;
    private final OrgUnitService orgUnits;
    private final PromotionService promotions;
    private final LeaveService leaves;
    private final RemovalService removals;
    private final Today today;
    private final WriteScopes scopes;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param service the operations on the realm of the request
     * @param externalIds the IDs that systems have for the resources of the realm
     * @param people the operations on people of the realm
     * @param assignments the reads of assignments of the realm
     * @param orgUnits the operations on org units of the realm
     * @param promotions the promotion of the realm
     * @param leaves the start and the end of a leave in the realm
     * @param removals the removal of resources that were made by mistake
     * @param today the date of the realm
     * @param scopes finds the other resources that a write changes, to lock them
     */
    public PeriodsOfServiceResource(RequestContext context, EmploymentService service, ExternalIdService externalIds,
            PersonService people, AssignmentService assignments, OrgUnitService orgUnits, PromotionService promotions,
            LeaveService leaves, RemovalService removals, Today today, WriteScopes scopes) {
        this.scopes = scopes;
        this.externalIds = externalIds;
        this.today = today;
        this.removals = removals;
        this.leaves = leaves;
        this.promotions = promotions;
        this.orgUnits = orgUnits;
        this.context = context;
        this.service = service;
        this.people = people;
        this.assignments = assignments;
    }

    @GET
    @Operation(
            operationId = "listPeriodsOfService",
            summary = "Lists the periods of service of the realm, ordered by ID, each with all its terms.",
            description = "To read every period of service, follow the `Link` header of each response.")
    @APIResponse(
            responseCode = "200", description = "The periods of service.", headers = {
                @Header(
                        name = "Link",
                        description = "The URL of the next page, with `rel=\"next\"`. It is there when the page "
                                + "is full. A full page can be the last one, and the next page is then empty.",
                        schema = @Schema(type = SchemaType.STRING))},
            content = @Content(mediaType = "application/json",
                    schema = @Schema(type = SchemaType.ARRAY, implementation = PeriodOfServiceRepresentation.class)))
    @BadRequest
    @ApiErrors
    public Response listPeriodsOfService(
            @Parameter(description = "A staff number to keep.")
            @QueryParam("staffNumber") String staffNumber,
            @Parameter(description = "The ID of the org unit that employs, to keep.")
            @QueryParam("employerId") String employerId,
            @Parameter(description = "The code of the external employer that employs, to keep. An item that is no "
                    + "longer active can be named too.")
            @QueryParam("externalEmployer") String externalEmployer,
            @Parameter(
                    description = "A date to keep the periods of service that hold on it. Leave it out for every date.",
                    schema = @Schema(format = "date"))
            @QueryParam("asOf") String asOf,
            @Parameter(
                    description = "The earliest contract end to keep. It is the `contractEndDate` of the terms on "
                            + "`asOf`, or on today in the time zone of the realm when `asOf` is left out.",
                    schema = @Schema(format = "date"))
            @QueryParam("contractEndFrom") String contractEndFrom,
            @Parameter(
                    description = "The first date after the latest contract end to keep.",
                    schema = @Schema(format = "date"))
            @QueryParam("contractEndTo") String contractEndTo,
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
            EmploymentService.PeriodOfServiceQuery search = new EmploymentService.PeriodOfServiceQuery(staffNumber,
                    employerId, externalEmployer, asOf, contractEndFrom, contractEndTo, today.ofRealm());
            return Pages.ofEntries(context,
                    toRepresentations(service.listPeriodsOfService(search, Page.ofRequest(first, max), after)),
                    Page.ofRequest(first, max).max(),
                    periodOfService -> Cursor.encodeValues(Cursor.PERIODS_OF_SERVICE, periodOfService.id()));
        });
    }

    @GET
    @Path("count")
    @Operation(
            operationId = "countPeriodsOfService",
            summary = "Counts the periods of service that `GET /periods-of-service` lists with the same filters.")
    @APIResponse(responseCode = "200", description = "The number of periods of service on all pages.")
    @BadRequest
    @ApiErrors
    public CountRepresentation countPeriodsOfService(
            @Parameter(description = "A staff number to keep.")
            @QueryParam("staffNumber") String staffNumber,
            @Parameter(description = "The ID of the org unit that employs, to keep.")
            @QueryParam("employerId") String employerId,
            @Parameter(description = "The code of the external employer that employs, to keep. An item that is no "
                    + "longer active can be named too.")
            @QueryParam("externalEmployer") String externalEmployer,
            @Parameter(
                    description = "A date to keep the periods of service that hold on it. Leave it out for every date.",
                    schema = @Schema(format = "date"))
            @QueryParam("asOf") String asOf,
            @Parameter(
                    description = "The earliest contract end to keep. It is the `contractEndDate` of the terms on "
                            + "`asOf`, or on today in the time zone of the realm when `asOf` is left out.",
                    schema = @Schema(format = "date"))
            @QueryParam("contractEndFrom") String contractEndFrom,
            @Parameter(
                    description = "The first date after the latest contract end to keep.",
                    schema = @Schema(format = "date"))
            @QueryParam("contractEndTo") String contractEndTo) {
        context.requireRead();
        return Calls.runOperation(context,
                () -> new CountRepresentation(service.countPeriodsOfService(new EmploymentService.PeriodOfServiceQuery(
                        staffNumber, employerId, externalEmployer, asOf, contractEndFrom, contractEndTo,
                        today.ofRealm()))));
    }

    @POST
    @Operation(operationId = "startPeriodOfService", summary = "Starts a period of service of a user.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "201", description = "The new period of service.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = PeriodOfServiceRepresentation.class)))
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public Response startPeriodOfService(PeriodOfServiceRepresentation body) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            Calls.checkedBody(body);
            String personId = Writes.personId(context, people, "personId", body.personId(), "userId", body.userId());
            // The new period of service is checked against the others of the person, so the write locks the person.
            context.lockRows(Map.of("people", Set.of(personId)));
            var periodOfService = toRepresentation(Calls.staffNumberFree(context, body.staffNumber(),
                    () -> service.startPeriodOfService(body.toNewPeriodOfService(personId))));
            context.recordChange(Change.CREATE, RESOURCE_TYPE, periodOfService.id(), "fuhito/periods-of-service/"
                    + periodOfService.id(), periodOfService);
            return Response.status(Response.Status.CREATED).entity(periodOfService).build();
        });
    }

    @DELETE
    @Path("{id}")
    @Operation(
            operationId = "deletePeriodOfService",
            summary = "Deletes a period of service that nothing refers to, with all its history.",
            description = "It works only when the period of service has no assignment and no role over an org unit, "
            + "and no period of service continues it. Its terms go with it. End a period of service that held for a "
            + "while instead.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "204", description = "The resource is gone.")
    @BadRequest
    @NotFound
    @ApiErrors
    public Response deletePeriodOfService(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The version of the period of service that the caller read.", required = true)
            @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> currentVersion(id), () -> {
            removals.removeResource(ResourceRemoval.RemovableResource.PERIOD_OF_SERVICE, id);
            context.recordChange(Change.DELETE, RESOURCE_TYPE, id, "fuhito/periods-of-service/" + id, null);
            return Response.noContent().build();
        });
    }

    @PUT
    @Path("{id}/terms")
    @Operation(
            operationId = "changeEmploymentTerms",
            summary = "Replaces the terms of a period of service from the `validFrom` date of the body.",
            description = "The terms are the employment type, the grade, the status with its leave reason, the work "
                    + "percentage, the end of a fixed-term contract, and the attributes.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The period of service with the terms of every period.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public PeriodOfServiceRepresentation changeEmploymentTerms(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            PeriodOfServiceRepresentation.Terms body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> {
            Writes.requireRead(body, () -> Writes.periodOn(toRepresentation(service.getPeriodOfService(id)).terms(),
                    PeriodOfServiceRepresentation.Terms::validFrom, PeriodOfServiceRepresentation.Terms::validTo,
                    Checks.requiredDate("validFrom", body.validFrom())), PeriodOfServiceRepresentation.Terms.READ_ONLY);
            var periodOfService = toRepresentation(service.changeTerms(id, new TermsChange(body.validFrom(),
                    body.employmentType(), body.grade(), body.status(), body.leaveReason(), body.workPercent(),
                    body.contractEndDate(), body.attributes())));
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id, "fuhito/periods-of-service/" + id + "/terms",
                    periodOfService);
            return periodOfService;
        });
    }

    @PUT
    @Path("{id}/end")
    @Operation(
            operationId = "endPeriodOfService", summary = "Sets the end of a period of service.",
            description = "An earlier end is how a person leaves. It also ends the terms, the assignments, the roles "
                    + "over org units, and the reporting lines of the assignments on that date, and removes the ones "
                    + "that would start later. Each assignment, role, and line that it ends or removes gets an entry "
                    + "of its own in the change log. A later end extends a fixed-term period of service. A later end "
                    + "that "
                    + "comes after the start of a period of service that continues this one fails with 409 and "
                    + "`period_of_service.continues_holds`.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The period of service with the terms of every period.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public PeriodOfServiceRepresentation endPeriodOfService(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            PeriodOfServiceEndRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> scopes.periodOfService(id), () -> {
            EmploymentService.Ended ended = service.endPeriodOfService(id, body.validTo(), body.endReason());
            var periodOfService = toRepresentation(ended.view());
            Writes.recordAll(context, externalIds, List.of(new RequestContext.ChangeRecord(Change.UPDATE,
                    RESOURCE_TYPE, id, "fuhito/periods-of-service/" + id + "/end", periodOfService, ended.cut()
                    .propagated())), ended.cut().toWrites(assignments));
            return periodOfService;
        });
    }

    @POST
    @Path("{id}/promotion")
    @Operation(
            operationId = "promote", summary = "Promotes a person on a date, in one write.",
            description = "It sets the grade of the period of service, and the job title or the head flag of one "
                    + "assignment, from the date on. Every value that the request does not name stays. The change "
                    + "lasts until the next change that is already stored. A failure writes nothing.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "200", description = "The period of service and the assignment after the promotion.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = PromotionRepresentation.class)))
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public PromotionRepresentation promotePeriodOfService(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            PromotionRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> scopes.periodOfService(id), () -> {
            PromotionService.Promotion promotion = promotions.promotePeriodOfService(id, body.toRequest());
            var periodOfService = toRepresentation(promotion.periodOfService());
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id, "fuhito/periods-of-service/" + id + "/promotion",
                    periodOfService);
            AssignmentRepresentation assignment = null;
            if (promotion.assignment() != null) {
                assignment = AssignmentsResource.toRepresentations(List.of(promotion.assignment()), externalIds)
                        .getFirst();
                context.recordChange(Change.UPDATE, AssignmentsResource.RESOURCE_TYPE, assignment.id(),
                        "fuhito/assignments/" + assignment.id() + "/details", assignment);
            }
            return PromotionRepresentation.ofParts(periodOfService, assignment);
        });
    }

    @POST
    @Path("{id}/leave")
    @Operation(
            operationId = "startLeave", summary = "Puts a person on leave from a date.",
            description = "The status of the period of service is `ON_LEAVE` from the date. Every other value of the "
                    + "terms stays. With `validTo`, the status of before the leave comes back on that date, in "
                    + "the same write. A change of terms that is stored for a later date rejects the leave.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The period of service with the terms of every period.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public PeriodOfServiceRepresentation startLeave(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            LeaveRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> {
            var periodOfService = toRepresentation(leaves.startLeave(id, body.validFrom(), body.validTo(),
                    body.reason()));
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id, "fuhito/periods-of-service/" + id + "/leave",
                    periodOfService);
            return periodOfService;
        });
    }

    @POST
    @Path("{id}/return")
    @Operation(
            operationId = "endLeave", summary = "Ends the leave of a person on a date.",
            description = "The status of the period of service is `ACTIVE` from the date. Every other value of the "
            + "terms "
                    + "stays. A return that was stored for a later date stays too, and changes nothing more.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The period of service with the terms of every period.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public PeriodOfServiceRepresentation endLeave(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            ReturnRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> {
            var periodOfService = toRepresentation(leaves.endLeave(id, body.validFrom()));
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id, "fuhito/periods-of-service/" + id + "/return",
                    periodOfService);
            return periodOfService;
        });
    }

    @POST
    @Path("{id}/transfer")
    @Operation(
            operationId = "transferPeriodOfService",
            summary = "Moves a person to another employer on a date, in one write.",
            description = "The period of service ends on the date. A new period of service at the new employer starts "
            + "on the "
                    + "same date. It gets the terms, the assignments, the reporting lines, and the roles over org "
                    + "units of the old one from the date on, also the ones that were stored for a later date. It "
                    + "names the old period of service in `continuesPeriodOfServiceId`. It keeps the end of the old "
                    + "one, and the "
                    + "new employer must exist until that end. The contract in the terms of the date must not end "
                    + "before the date. An assignment, a line, or a role that "
                    + "starts on the date or later goes away from the old period of service, and its copy takes its "
                    + "IDs " + "of other systems. One that holds before the date only ends and keeps its IDs. Its copy "
                    + "gets none, and the `endedOnStart` of the copy lists it. Each old one that ends or goes away "
                    + "gets an entry of its own in the change log. A failure writes nothing. An "
                    + "period of service with an external employer cannot move. End it and start another period of "
                    + "service.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "201", description = "The two periods of service, and what the new one got.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = TransferRepresentation.class)))
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public Response transferPeriodOfService(
            @Parameter(description = "The ID of the period of service at the old employer.")
            @PathParam("id") String id,
            TransferRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> scopes.periodOfService(id), () -> {
            return Response.status(Response.Status.CREATED)
                    .entity(recordTransfers(List.of(Calls.staffNumberFree(context, body.staffNumber(),
                            () -> service.transferPeriodOfService(id, body.toRequest())))).getFirst())
                    .build();
        });
    }

    @POST
    @Path("transfers")
    @Operation(
            operationId = "transferPeriodsOfService",
            summary = "Moves every person of one employer to another employer on a date, in one write.",
            description = "It is for a merger of two legal entities. Each period of service that holds on the day "
            + "before "
                    + "and on the date is transferred, as `POST /periods-of-service/{id}/transfer` does for one. With "
                    + "`endEmployer`, the old employer ends on the same date. A failure writes nothing. Both "
                    + "employers are legal entities, so a period of service with an external employer never moves.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "201", description = "The old and the new period of service of each person.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = TransfersRepresentation.class)))
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public Response transferPeriodsOfService(TransfersRepresentation body) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            Calls.checkedBody(body);
            Map<String, Set<String>> changed = new HashMap<>(scopes.periodsOfEmployer(body.fromEmployerId()));
            if (Boolean.TRUE.equals(body.endEmployer()) && body.fromEmployerId() != null) {
                changed.put("org-units", Set.of(body.fromEmployerId()));
            }
            context.lockRows(changed);
            List<TransfersRepresentation.Moved> moved = recordTransfers(service.transferAll(body.toRequest())).stream()
                    .map(transfer -> new TransfersRepresentation.Moved(transfer.started().personId(),
                            transfer.ended().id(), transfer.started().id()))
                    .toList();
            OrgUnitRepresentation endedEmployer = null;
            if (Boolean.TRUE.equals(body.endEmployer())) {
                String employerId = body.fromEmployerId();
                OrgUnitState ended = orgUnits.endOrgUnit(employerId, body.validFrom());
                endedEmployer = OrgUnitRepresentation.ofState(ended,
                        externalIds.readLists(ExternalId.ResourceKind.ORG_UNIT, List.of(ended.unit().id())),
                        context.nameLanguage());
                context.recordChange(Change.UPDATE, OrgUnitsResource.RESOURCE_TYPE, employerId,
                        "fuhito/org-units/" + employerId + "/end", endedEmployer);
            }
            return Response.status(Response.Status.CREATED)
                    .entity(TransfersRepresentation.ofMoved(moved, endedEmployer))
                    .build();
        });
    }

    // Every part of a transfer gets its own entry in the admin events and in the change log.
    private List<TransferRepresentation> recordTransfers(List<EmploymentService.Transfer> transfers) {
        Iterator<PeriodOfServiceRepresentation> periodsOfService = toRepresentations(transfers.stream()
                .flatMap(transfer -> Stream.of(transfer.ended(), transfer.started()))
                .toList()).iterator();
        Iterator<AssignmentRepresentation> newAssignments = AssignmentsResource.toRepresentations(assignments.getAll(
                transfers.stream().flatMap(transfer -> transfer.assignmentIds().stream()).toList()), externalIds)
                .iterator();
        Iterator<ReportingLineRepresentation> newLines = ReportingLinesResource.toRepresentations(transfers.stream()
                .flatMap(transfer -> transfer.reportingLines().stream()).toList(), externalIds).iterator();
        Iterator<UnitRoleRepresentation> newRoles = UnitRolesResource.toRepresentations(transfers.stream()
                .flatMap(transfer -> transfer.unitRoles().stream()).toList(), externalIds).iterator();
        List<List<Write>> cuts = CutRecords.toWritesOfEach(
                transfers.stream().map(EmploymentService.Transfer::cut).toList(), assignments);
        Iterator<RequestContext.ChangeRecord> cutChanges = Writes.toChangeRecords(context, externalIds,
                cuts.stream().flatMap(List::stream).toList()).iterator();
        Iterator<List<Write>> cutOfTransfer = cuts.iterator();
        List<RequestContext.ChangeRecord> changes = new ArrayList<>();
        List<TransferRepresentation> recorded = new ArrayList<>();
        for (EmploymentService.Transfer transfer : transfers) {
            var ended = periodsOfService.next();
            var started = periodsOfService.next();
            changes.add(new RequestContext.ChangeRecord(Change.UPDATE, RESOURCE_TYPE, ended.id(),
                    "fuhito/periods-of-service/" + ended.id() + "/transfer", ended, transfer.cut().propagated()));
            changes.addAll(takeNext(cutChanges, cutOfTransfer.next().size()));
            changes.add(new RequestContext.ChangeRecord(Change.CREATE, RESOURCE_TYPE, started.id(),
                    "fuhito/periods-of-service/" + started.id(), started));
            var assignmentsOfTransfer = takeNext(newAssignments, transfer.assignmentIds().size());
            assignmentsOfTransfer.forEach(assignment -> changes.add(new RequestContext.ChangeRecord(Change.CREATE,
                    AssignmentsResource.RESOURCE_TYPE, assignment.id(), "fuhito/assignments/" + assignment.id(),
                    assignment)));
            var linesOfTransfer = takeNext(newLines, transfer.reportingLines().size());
            linesOfTransfer.forEach(line -> changes.add(new RequestContext.ChangeRecord(Change.CREATE,
                    ReportingLinesResource.RESOURCE_TYPE, line.id(), "fuhito/reporting-lines/" + line.id(), line)));
            var rolesOfTransfer = takeNext(newRoles, transfer.unitRoles().size());
            rolesOfTransfer.forEach(role -> changes.add(new RequestContext.ChangeRecord(Change.CREATE,
                    UnitRolesResource.RESOURCE_TYPE, role.id(), "fuhito/unit-roles/" + role.id(), role)));
            recorded.add(TransferRepresentation.ofParts(ended, started, assignmentsOfTransfer, linesOfTransfer,
                    rolesOfTransfer));
        }
        context.recordChanges(changes);
        return recorded;
    }

    private static <T> List<T> takeNext(Iterator<T> items, int count) {
        List<T> taken = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            taken.add(items.next());
        }
        return taken;
    }

    @DELETE
    @Path("{id}/end")
    @Operation(
            operationId = "removePeriodOfServiceEnd",
            summary = "Removes the end of a period of service, for example to take back a resignation.",
            description = "The end reason goes with the end, because a period of service with no end has no end "
            + "reason. "
                    + "A period of service that another one continues, as after a transfer, keeps its end. The "
                    + "request then fails with 409 and `period_of_service.continues_holds`.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The period of service with the terms of every period.")
    @BadRequest
    @NotFound
    @ApiErrors
    public PeriodOfServiceRepresentation removePeriodOfServiceEnd(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The version of the period of service that the caller read.", required = true)
            @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> currentVersion(id), () -> {
            var periodOfService = toRepresentation(service.removeEnd(id));
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id, "fuhito/periods-of-service/" + id + "/end",
                    periodOfService);
            return periodOfService;
        });
    }

    @GET
    @Path("{id}")
    @Operation(operationId = "getPeriodOfService",
            summary = "Returns a period of service with the terms of every period.")
    @APIResponse(responseCode = "200", description = "The period of service.")
    @NotFound
    @BadRequest
    @ApiErrors
    public PeriodOfServiceRepresentation getPeriodOfService(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id) {
        context.requireRead();
        return Calls.runOperation(context, () -> toRepresentation(service.getPeriodOfService(id)));
    }

    // The IDs of every period of service of a list are read with one query.
    private List<PeriodOfServiceRepresentation> toRepresentations(List<PeriodOfServiceView> views) {
        ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.PERIOD_OF_SERVICE,
                views.stream().map(view -> view.periodOfService().id()).toList());
        return views.stream().map(view -> PeriodOfServiceRepresentation.ofView(view, ids)).toList();
    }

    private PeriodOfServiceRepresentation toRepresentation(PeriodOfServiceView view) {
        return toRepresentations(List.of(view)).getFirst();
    }

    private long currentVersion(String id) {
        return service.getPeriodOfService(id).periodOfService().version();
    }
}
