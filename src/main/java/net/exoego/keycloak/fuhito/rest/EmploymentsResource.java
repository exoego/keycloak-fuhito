package net.exoego.keycloak.fuhito.rest;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import net.exoego.keycloak.fuhito.service.Cursor;
import net.exoego.keycloak.fuhito.service.EmploymentService;
import net.exoego.keycloak.fuhito.service.Page;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The employments of one realm. They are read only. A write of a period of service finds or starts its employment.
 */
@Produces(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.EMPLOYMENTS)
public class EmploymentsResource {

    private final RequestContext context;
    private final EmploymentService service;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param service the operations on the realm of the request
     */
    public EmploymentsResource(RequestContext context, EmploymentService service) {
        this.context = context;
        this.service = service;
    }

    @GET
    @Operation(
            operationId = "listEmployments",
            summary = "Lists the employments of the realm, ordered by ID, each with its periods of service.",
            description = "To read every employment, follow the `Link` header of each response.")
    @APIResponse(
            responseCode = "200", description = "The employments.", headers = {
                @Header(
                        name = "Link",
                        description = "The URL of the next page, with `rel=\"next\"`. It is there when the page "
                                + "is full. A full page can be the last one, and the next page is then empty.",
                        schema = @Schema(type = SchemaType.STRING))},
            content = @Content(mediaType = "application/json",
                    schema = @Schema(type = SchemaType.ARRAY, implementation = EmploymentRepresentation.class)))
    @BadRequest
    @ApiErrors
    public Response listEmployments(
            @Parameter(description = "A staff number to keep. With `employerId` or `externalEmployer`, it finds one "
                    + "employment at most.")
            @QueryParam("staffNumber") String staffNumber,
            @Parameter(description = "The ID of the org unit that employs, to keep.")
            @QueryParam("employerId") String employerId,
            @Parameter(description = "The code of the external employer that employs, to keep. An item that is no "
                    + "longer active can be named too.")
            @QueryParam("externalEmployer") String externalEmployer,
            @Parameter(description = "The ID of the person, to keep.")
            @QueryParam("personId") String personId,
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
            EmploymentService.EmploymentSearch search = new EmploymentService.EmploymentSearch(staffNumber,
                    employerId, externalEmployer, personId);
            return Pages.ofEntries(context, service.listEmployments(search, Page.ofRequest(first, max), after).stream()
                            .map(EmploymentRepresentation::ofView).toList(), Page.ofRequest(first, max).max(),
                    employment -> Cursor.encodeValues(Cursor.EMPLOYMENTS, employment.id()));
        });
    }

    @GET
    @Path("{id}")
    @Operation(operationId = "getEmployment", summary = "Returns an employment with its periods of service.")
    @APIResponse(responseCode = "200", description = "The employment.")
    @NotFound
    @BadRequest
    @ApiErrors
    public EmploymentRepresentation getEmployment(
            @Parameter(description = "The ID of the resource.")
            @PathParam("id") String id) {
        context.requireRead();
        return Calls.runOperation(context, () -> EmploymentRepresentation.ofView(service.getEmployment(id)));
    }
}
