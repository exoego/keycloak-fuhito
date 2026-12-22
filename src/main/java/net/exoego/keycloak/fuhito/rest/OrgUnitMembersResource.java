package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;
import java.util.Locale;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.service.Cursor;
import net.exoego.keycloak.fuhito.service.MemberQuery;
import net.exoego.keycloak.fuhito.service.MembershipService;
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
 * The members of one org unit.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.ORG_UNITS)
public class OrgUnitMembersResource {

    private final RequestContext context;
    private final MembershipService membership;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param membership the reads of members on the realm of the request
     */
    OrgUnitMembersResource(RequestContext context, MembershipService membership) {
        this.context = context;
        this.membership = membership;
    }

    @GET
    @Operation(
            operationId = "listOrgUnitMembers",
            summary = "Lists the assignments to an org unit that hold on a date.",
            description = "To read every member, follow the `Link` header of each response. A late page then "
                    + "costs as much as the first one.")
    @APIResponse(
            responseCode = "200",
            description = "The members on the date.",
            headers = {
                @Header(
                        name = "Link",
                        description = "The URL of the next page, with `rel=\"next\"`. It is there when the page "
                                + "is full. A full page can be the last one, and the next page is then empty.",
                        schema = @Schema(type = SchemaType.STRING))},
            content = @Content(mediaType = "application/json",
                    schema = @Schema(type = SchemaType.ARRAY, implementation = MemberRepresentation.class)))
    @BadRequest
    @NotFound
    @ApiErrors
    // sloplint-allow(complexity/boolean-params): query parameters of the API, which JAX-RS fills by name
    public Response listOrgUnitMembers(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @Parameter(ref = "orgUnitAsOf") @QueryParam("asOf") LocalDate asOf,
            @Parameter(ref = "hierarchy") @QueryParam("hierarchy") String hierarchy,
            @Parameter(
                    description = "True to also list the members of every unit below.",
                    schema = @Schema(defaultValue = "false"))
            @QueryParam("includeDescendants") boolean includeDescendants,
            @Parameter(ref = "occupation") @QueryParam("occupation") String occupation,
            @Parameter(ref = "jobTitle") @QueryParam("jobTitle") String jobTitle,
            @Parameter(
                    description = "An employment status to keep.",
                    schema = @Schema(ref = "EmploymentStatus"))
            @QueryParam("status") String status,
            @Parameter(description = "True to keep only the people who work outside the legal entity that employs "
                    + "them. The org unit then belongs to another legal entity, as `seconded` of a member says. False "
                    + "to keep everyone else. The default is everyone.")
            @QueryParam("seconded") Boolean seconded,
            @Parameter(
                    description = "The code of a work location to keep. It keeps the members whose work location "
                            + "that applies on the date is this one. That is the one of the assignment, else the one "
                            + "of its org unit, else the one of the nearest unit above it in the default hierarchy.")
            @QueryParam("workLocation") String workLocation,
            @Parameter(
                    description = "The code of a cost center to keep. It keeps the members whose cost center that "
                            + "applies on the date is this one. That is the one of the assignment, else the one of "
                            + "its org unit, else the one of the nearest unit above it in the default hierarchy.")
            @QueryParam("costCenter") String costCenter,
            @Parameter(ref = "first") @QueryParam("first") Integer first,
            @Parameter(ref = "max") @QueryParam("max") Integer max,
            @Parameter(description = "The cursor from the `Link` header of the page before. It is the name of its format "
                    + "and the values of the last row of that page. It cannot be used with `first`.")
            @QueryParam("after") String after) {
        context.requireRead();
        return Calls.runOperation(context, () -> {
            MemberQuery query = new MemberQuery(asOf, includeDescendants,
                    CodeKind.OCCUPATION.ofOptionalField("occupation", occupation),
                    CodeKind.JOB_TITLE.ofOptionalField("jobTitle", jobTitle),
                    Checks.optionalEnum("status", EmploymentStatus.class, status, null), first, max,
                    HierarchyCode.ofOptionalField("hierarchy", hierarchy), after,
                    seconded, CodeKind.WORK_LOCATION.ofOptionalField("workLocation", workLocation),
                    CodeKind.COST_CENTER.ofOptionalField("costCenter", costCenter));
            Locale language = context.nameLanguage();
            return Pages.ofEntries(context,
                    MemberRepresentation.ofMembers(membership.listMembers(id, query), language, membership),
                    Page.ofRequest(first, max).max(),
                    // The values that the order of the list uses, as MembershipService reads them back.
                    member -> Cursor.encodeValues(Cursor.MEMBERS, member.orgUnitId(),
                            Integer.toString(member.displayOrder()), member.validFrom().toString(),
                            member.assignmentId()));
        });
    }

    @GET
    @Path("count")
    @Operation(
            operationId = "countOrgUnitMembers",
            summary = "Counts the members that `GET /org-units/{id}/members` lists with the same filters.")
    @APIResponse(responseCode = "200", description = "The number of members on all pages.")
    @BadRequest
    @NotFound
    @ApiErrors
    // sloplint-allow(complexity/boolean-params): query parameters of the API, which JAX-RS fills by name
    public CountRepresentation countOrgUnitMembers(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @Parameter(ref = "orgUnitAsOf") @QueryParam("asOf") LocalDate asOf,
            @Parameter(ref = "hierarchy") @QueryParam("hierarchy") String hierarchy,
            @Parameter(
                    description = "True to also count the members of every unit below.",
                    schema = @Schema(defaultValue = "false"))
            @QueryParam("includeDescendants") boolean includeDescendants,
            @Parameter(ref = "occupation") @QueryParam("occupation") String occupation,
            @Parameter(ref = "jobTitle") @QueryParam("jobTitle") String jobTitle,
            @Parameter(
                    description = "An employment status to keep.",
                    schema = @Schema(ref = "EmploymentStatus"))
            @QueryParam("status") String status,
            @Parameter(description = "True to keep only the people who work outside the legal entity that employs "
                    + "them. The org unit then belongs to another legal entity, as `seconded` of a member says. False "
                    + "to keep everyone else. The default is everyone.")
            @QueryParam("seconded") Boolean seconded,
            @Parameter(
                    description = "The code of a work location to keep. It keeps the members whose work location "
                            + "that applies on the date is this one. That is the one of the assignment, else the one "
                            + "of its org unit, else the one of the nearest unit above it in the default hierarchy.")
            @QueryParam("workLocation") String workLocation,
            @Parameter(
                    description = "The code of a cost center to keep. It keeps the members whose cost center that "
                            + "applies on the date is this one. That is the one of the assignment, else the one of "
                            + "its org unit, else the one of the nearest unit above it in the default hierarchy.")
            @QueryParam("costCenter") String costCenter) {
        context.requireRead();
        return Calls.runOperation(context, () -> new CountRepresentation(membership.countMembers(id,
                new MemberQuery(asOf, includeDescendants, CodeKind.OCCUPATION.ofOptionalField("occupation", occupation),
                CodeKind.JOB_TITLE.ofOptionalField("jobTitle", jobTitle),
                Checks.optionalEnum("status", EmploymentStatus.class, status, null), null, null,
                HierarchyCode.ofOptionalField("hierarchy", hierarchy), null,
                seconded,
                CodeKind.WORK_LOCATION.ofOptionalField("workLocation", workLocation),
                CodeKind.COST_CENTER.ofOptionalField("costCenter", costCenter)))));
    }
}
