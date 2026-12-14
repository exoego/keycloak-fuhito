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
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.rest.RequestContext.Change;
import net.exoego.keycloak.fuhito.service.Cursor;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.Page;
import net.exoego.keycloak.fuhito.service.PersonService;
import net.exoego.keycloak.fuhito.service.PersonView;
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
 * The people of one realm.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.PEOPLE)
public class PeopleResource {

    /**
     * The resource type of people in the admin event log.
     */
    public static final ResourceType RESOURCE_TYPE = ResourceType.FUHITO_PERSON;

    private final RequestContext context;
    private final PersonService service;
    private final UsersResource.Reads reads;
    private final PersonData data;

    PeopleResource(RequestContext context, PersonService service, UsersResource.Reads reads, PersonData data) {
        this.context = context;
        this.service = service;
        this.reads = reads;
        this.data = data;
    }

    @GET
    @Operation(
            operationId = "listPeople",
            summary = "Lists the people of the realm, ordered by ID.",
            description = "To read every person, follow the `Link` header of each response. A late page then "
                    + "costs as much as the first one. With `first`, the database counts past the skipped "
                    + "people.")
    @APIResponse(
            responseCode = "200",
            description = "The people.",
            headers = @Header(
                    name = "Link",
                    description = "The URL of the next page, with `rel=\"next\"`. It is there when the page is "
                            + "full. A full page can be the last one, and the next page is then empty.",
                    schema = @Schema(type = SchemaType.STRING)),
            content = @Content(mediaType = "application/json",
                    schema = @Schema(type = SchemaType.ARRAY, implementation = PersonRepresentation.class)))
    @BadRequest
    @ApiErrors
    public Response listPeople(
            @Parameter(description = "The ID of a Keycloak user, to return only the person that is linked to it.")
            @QueryParam("userId") String userId,
            @Parameter(description = "A text that the name or the phonetic name of any language has, in any case. For "
                    + "a person with a Keycloak user, also the first name or the last name of the user. The username "
                    + "and the email of the user are not searched.")
            @QueryParam("q") String q,
            @Parameter(description = "A staff number that a period of service of the person has.")
            @QueryParam("staffNumber") String staffNumber,
            @Parameter(
                    description = "The number of entries to skip. It cannot be used with `after`.",
                    schema = @Schema(minimum = "0", defaultValue = "0"))
            @QueryParam("first") Integer first,
            @Parameter(
                    description = "The largest number of entries to return.",
                    schema = @Schema(minimum = "0", maximum = "1000", defaultValue = "100"))
            @QueryParam("max") Integer max,
            @Parameter(description = "The cursor from the `Link` header of the page before. It is the name of its format "
                    + "and the values of the last row of that page.")
            @QueryParam("after") String after) {
        context.requireRead();
        return Calls.runOperation(context, () -> Pages.ofEntries(context,
                toRepresentations(service.listPeople(userId, q, staffNumber, first, max, after)),
                Page.ofRequest(first, max).max(), person -> Cursor.encodeValues(Cursor.PEOPLE, person.id())));
    }

    @GET
    @Path("count")
    @Operation(operationId = "countPeople", summary = "Counts the people that `GET /people` lists with the same filters.")
    @APIResponse(responseCode = "200", description = "The number of people on all pages.")
    @BadRequest
    @ApiErrors
    public CountRepresentation countPeople(
            @Parameter(description = "The ID of a Keycloak user, to count only the person that is linked to it.")
            @QueryParam("userId") String userId,
            @Parameter(description = "A text that the name or the phonetic name of any language has, in any case. For "
                    + "a person with a Keycloak user, also the first name or the last name of the user. The username "
                    + "and the email of the user are not searched.")
            @QueryParam("q") String q,
            @Parameter(description = "A staff number that a period of service of the person has.")
            @QueryParam("staffNumber") String staffNumber) {
        context.requireRead();
        return Calls.runOperation(context, () -> new CountRepresentation(service.countPeople(userId, q, staffNumber)));
    }

    @POST
    @Operation(
            operationId = "createPerson",
            summary = "Creates a person.",
            description = "The body needs `primaryLanguage` and `names`, or `userId` of a Keycloak user that has a "
                    + "name.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "201",
            description = "The new person.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = PersonRepresentation.class)))
    @BadRequest
    @ContentTooLarge
    @ApiErrors
    public Response createPerson(PersonRepresentation body) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            Calls.checkedBody(body);
            var person = toRepresentation(service.createPerson(body.toValues()));
            context.recordChange(Change.CREATE, RESOURCE_TYPE, person.id(), pathOf(person.id()), person);
            return Response.status(Response.Status.CREATED).entity(person).build();
        });
    }

    @GET
    @Path("{id}")
    @Operation(operationId = "getPerson", summary = "Returns one person.")
    @APIResponse(responseCode = "200", description = "The person.")
    @NotFound
    @BadRequest
    @ApiErrors
    public PersonRepresentation getPerson(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id) {
        context.requireRead();
        return Calls.runOperation(context, () -> toRepresentation(service.getPerson(id)));
    }

    @PUT
    @Path("{id}")
    @Operation(
            operationId = "replacePerson",
            summary = "Replaces the names, the attributes, and the link to a Keycloak user.",
            description = "A body with no `userId` removes the link. The person keeps `source`. With `source` and "
                    + "`externalId`, the person gets that ID of that system. Another `source` with no `externalId` "
                    + "fails with 400 and `invalid.value_fixed`. A change of the link changes the read of each "
                    + "period of service, assignment, qualification, and role over org units of the person, and of "
                    + "each " + "reporting line where the person is the manager. Each of them gets a new version and a "
                    + "propagated change in the change log.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The changed person.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public PersonRepresentation replacePerson(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @RequestBody(required = true, content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(allOf = {PersonRepresentation.class, VersionCheckRepresentation.class})))
            PersonRepresentation body) {
        context.requireWrite();
        // A change of the user writes the versions of the records of the person too.
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> data.ofPerson(id), () -> {
            PersonView stored = service.getPerson(id);
            Writes.requireSource(stored.person().source(), body.source(), body.externalId());
            Writes.requireRead(body, () -> toRepresentation(stored), PersonRepresentation.READ_ONLY);
            PersonService.Replaced replaced = service.replacePerson(id, body.toValues());
            var person = toRepresentation(replaced.view());
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id, pathOf(id), person, replaced.propagated());
            return person;
        });
    }

    @DELETE
    @Path("{id}")
    @Operation(operationId = "deletePerson", summary = "Deletes a person.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "204", description = "The person was deleted.")
    @BadRequest
    @NotFound
    @ApiErrors
    public Response deletePerson(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The version of the person that the caller read.",
                    required = true)
            @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> currentVersion(id), () -> {
            service.deletePerson(id);
            context.recordChange(Change.DELETE, RESOURCE_TYPE, id, pathOf(id), null);
            return Response.noContent().build();
        });
    }

    @GET
    @Path("{id}/assignments")
    @Operation(
            operationId = "listPersonAssignments",
            summary = "Lists the assignments of a person that hold on a date.",
            description = "The primary assignment comes first.")
    @APIResponse(responseCode = "200", description = "The assignments of the person on the date.")
    @BadRequest
    @NotFound
    @ApiErrors
    public List<MemberRepresentation> listPersonAssignments(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The date to read. The default is today for the org unit of each assignment.",
                    schema = @Schema(format = "date"))
            @QueryParam("asOf") String asOf,
            @Parameter(
                    description = "True to return each org unit with its path from the root.",
                    schema = @Schema(defaultValue = "false"))
            @QueryParam("includePath") boolean includePath) {
        context.requireRead();
        String language = context.nameLanguage();
        return Calls.runOperation(context, () -> MemberRepresentation.ofMembers(reads.membership()
                .assignmentsOfPerson(service.getPerson(id).person().id(), asOf, includePath), language,
                        reads.membership()));
    }

    @GET
    @Path("{id}/history")
    @Operation(
            operationId = "getPersonHistory",
            summary = "Returns every period of service and every assignment of a person, with all their periods.")
    @APIResponse(responseCode = "200", description = "The history of the person.")
    @NotFound
    @BadRequest
    @ApiErrors
    public UserHistoryRepresentation getPersonHistory(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id) {
        context.requireRead();
        return Calls.runOperation(context, () -> UserHistoryRepresentation.ofHistory(
                reads.membership().historyOfPerson(service.getPerson(id).person(), reads.periodsOfService(),
                        reads.assignments()),
                data.maskedAt(id), reads.externalIds()));
    }

    @GET
    @Path("{id}/unit-roles")
    @Operation(operationId = "listPersonUnitRoles", summary = "Lists the roles over org units of a person on a date.")
    @APIResponse(responseCode = "200", description = "The roles, in the order of their start.")
    @BadRequest
    @NotFound
    @ApiErrors
    public List<UnitRoleRepresentation> listPersonUnitRoles(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The date to read. The default is today in the time zone of the realm.",
                    schema = @Schema(format = "date"))
            @QueryParam("asOf") String asOf,
            @Parameter(
                    description = "The number of entries to skip.",
                    schema = @Schema(minimum = "0", defaultValue = "0"))
            @QueryParam("first") Integer first,
            @Parameter(
                    description = "The largest number of entries to return.",
                    schema = @Schema(minimum = "0", maximum = "1000", defaultValue = "100"))
            @QueryParam("max") Integer max) {
        context.requireRead();
        return Calls.runOperation(context, () -> UnitRolesResource.toRepresentations(reads.unitRoles()
                .ofPerson(service.getPerson(id).person().id(), asOf, Page.ofRequest(first, max)), reads.externalIds()));
    }

    @GET
    @Path("{id}/unit-roles/count")
    @Operation(
            operationId = "countPersonUnitRoles",
            summary = "Counts the roles that `GET /people/{id}/unit-roles` lists with the same filters.")
    @APIResponse(responseCode = "200", description = "The number of roles on all pages.")
    @BadRequest
    @NotFound
    @ApiErrors
    public CountRepresentation countPersonUnitRoles(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The date to read. The default is today in the time zone of the realm.",
                    schema = @Schema(format = "date"))
            @QueryParam("asOf") String asOf) {
        context.requireRead();
        return Calls.runOperation(context, () -> new CountRepresentation(reads.unitRoles()
                .countOfPerson(service.getPerson(id).person().id(), asOf)));
    }

    @GET
    @Path("{id}/managers")
    @Operation(
            operationId = "listPersonManagers",
            summary = "Lists the managers of a person on a date, for each assignment of the person.",
            description = "An assignment with no stored solid line takes the head of its org unit, or of the "
                    + "nearest unit above.")
    @APIResponse(responseCode = "200", description = "The managers.")
    @BadRequest
    @NotFound
    @ApiErrors
    public List<ReportingRepresentation> listPersonManagers(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The date to read. The default is today in the time zone of the realm.",
                    schema = @Schema(format = "date"))
            @QueryParam("asOf") String asOf) {
        context.requireRead();
        return Calls.runOperation(context, () -> reads.reportingLines()
                .managersOfPerson(service.getPerson(id).person().id(), asOf).stream()
                .map(ReportingRepresentation::ofReporting)
                .toList());
    }

    @GET
    @Path("{id}/reports")
    @Operation(operationId = "listPersonReports", summary = "Lists the direct reports of a person on a date.")
    @APIResponse(responseCode = "200", description = "The direct reports.")
    @BadRequest
    @NotFound
    @ApiErrors
    public List<ReportingRepresentation> listPersonReports(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The date to read. The default is today in the time zone of the realm.",
                    schema = @Schema(format = "date"))
            @QueryParam("asOf") String asOf,
            @Parameter(
                    description = "The number of entries to skip.",
                    schema = @Schema(minimum = "0", defaultValue = "0"))
            @QueryParam("first") Integer first,
            @Parameter(
                    description = "The largest number of entries to return.",
                    schema = @Schema(minimum = "0", maximum = "1000", defaultValue = "100"))
            @QueryParam("max") Integer max) {
        context.requireRead();
        return Calls.runOperation(context, () -> reads.reportingLines()
                .reportsOfPerson(service.getPerson(id).person().id(), asOf, Page.ofRequest(first, max)).stream()
                .map(ReportingRepresentation::ofReporting)
                .toList());
    }

    @GET
    @Path("{id}/reports/count")
    @Operation(
            operationId = "countPersonReports",
            summary = "Counts the direct reports that `GET /people/{id}/reports` lists with the same filters.")
    @APIResponse(responseCode = "200", description = "The number of direct reports on all pages.")
    @BadRequest
    @NotFound
    @ApiErrors
    public CountRepresentation countPersonReports(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The date to read. The default is today in the time zone of the realm.",
                    schema = @Schema(format = "date"))
            @QueryParam("asOf") String asOf) {
        context.requireRead();
        return Calls.runOperation(context, () -> new CountRepresentation(reads.reportingLines()
                .countReportsOfPerson(service.getPerson(id).person().id(), asOf)));
    }

    @GET
    @Path("{id}/qualifications")
    @Operation(
            operationId = "listPersonQualifications",
            summary = "Lists the qualifications of a person, oldest first.")
    @APIResponse(responseCode = "200", description = "The qualifications.")
    @BadRequest
    @NotFound
    @ApiErrors
    public List<QualificationRepresentation> listPersonQualifications(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The date to read. The default is today in the time zone of the realm. It cannot be "
                            + "used with `all=true`.",
                    schema = @Schema(format = "date"))
            @QueryParam("asOf") String asOf,
            @Parameter(
                    description = "True to return every qualification, expired ones and future ones included. It "
                            + "cannot be used with `asOf`. A request with both fails with 400 and "
                            + "`invalid.not_together`.",
                    schema = @Schema(defaultValue = "false"))
            @QueryParam("all") boolean all) {
        context.requireRead();
        return Calls.runOperation(context, () -> QualificationsResource.toRepresentations(reads.qualifications()
                .ofPerson(service.getPerson(id).person().id(), asOf, all), reads.externalIds()));
    }

    @POST
    @Path("{id}/mask")
    @Operation(
            operationId = "maskPerson",
            summary = "Masks the personal data of a person who left. What it clears does not come back.",
            description = "It clears the names, the staff number, the leave reasons, the end reasons, the numbers of "
                    + "qualifications, the external IDs, and the free attributes. Every record keeps its ID, its org "
                    + "unit, its job title, its occupation, and its dates. The entries of the change log stay as they "
                    + "are. Afterwards a write that gives the person or a record of the person one of the cleared "
                    + "values fails with 409 and "
                    + "`person.masked`, until `DELETE /people/{id}/mask` takes the mask away.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The person and the time of the masking.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public UsersResource.MaskRepresentation maskPerson(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = """
                            True to also empty the first and the last name of the linked Keycloak user. \
                            It also needs the permission of Keycloak to manage that user. \
                            The username, the email, and the attributes stay. \
                            False leaves the Keycloak user as it is, so responses still show its name. \
                            A read-only user, for example from a user store, cannot be changed. \
                            The masking then fails with 409 and `person.keycloak_name_read_only`, \
                            and nothing is written.""",
                    schema = @Schema(defaultValue = "false"))
            @QueryParam("clearKeycloakName") boolean clearKeycloakName,
            VersionCheckRepresentation body) {
        String user = context.requireWriteOfUser(
                () -> clearKeycloakName && Calls.storableId(context) ? data.userOf(id) : null);
        return Calls.runGuarded(context, body, () -> currentVersion(id), () -> data.ofPerson(id),
                () -> data.maskPerson(service.getPerson(id).person(), clearKeycloakName, user));
    }

    @DELETE
    @Path("{id}/mask")
    @Operation(
            operationId = "unmaskPerson",
            summary = "Takes the mask of a person away.",
            description = "What the mask cleared stays cleared. The person and the records of the person take every "
                    + "write again, and the history of the person has no `maskedAt`. A person whose data is not "
                    + "masked gets 404 with `person.not_masked`.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "204", description = "The mask is gone.")
    @BadRequest
    @NotFound
    @ApiErrors
    public Response unmaskPerson(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The version of the person that the caller read.",
                    required = true)
            @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> currentVersion(id), () -> data.ofPerson(id), () -> {
            data.unmaskPerson(service.getPerson(id).person().id());
            return Response.noContent().build();
        });
    }

    @DELETE
    @Path("{id}/data")
    @Operation(
            operationId = "erasePersonData",
            summary = "Erases everything about one person for good.",
            description = "These are the person record, the periods of service with their terms and assignments, the "
                    + "qualifications, and the reporting lines of the person as a report and as a manager. The "
                    + "change log keeps its entries about them, because they hold only IDs. This endpoint is for "
                    + "a request to delete personal data. It needs the role `fuhito-erase`. The role `fuhito-manage` "
                    + "is not enough, because nothing brings the data back.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "204", description = "The data was erased.")
    @BadRequest
    @NotFound
    @ApiErrors
    public Response erasePersonData(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id,
            @Parameter(
                    description = "The version of the person that the caller read.",
                    required = true)
            @QueryParam("version") Long version) {
        context.requireErase();
        return Calls.runGuarded(context, version, () -> currentVersion(id), () -> data.ofPerson(id), () -> {
            data.erasePerson(service.getPerson(id).person().id());
            return Response.noContent().build();
        });
    }

    private static String pathOf(String id) {
        return "fuhito/people/" + id;
    }

    // The IDs of every person of a page are read with one query.
    private List<PersonRepresentation> toRepresentations(List<PersonView> views) {
        ExternalIdLists ids = reads.externalIds().readLists(ExternalId.ResourceKind.PERSON,
                views.stream().map(view -> view.person().id()).toList());
        String language = context.nameLanguage();
        return views.stream().map(view -> PersonRepresentation.ofView(view, ids, language)).toList();
    }

    private PersonRepresentation toRepresentation(PersonView view) {
        return toRepresentations(List.of(view)).getFirst();
    }

    private long currentVersion(String id) {
        return service.getPerson(id).person().version();
    }
}
