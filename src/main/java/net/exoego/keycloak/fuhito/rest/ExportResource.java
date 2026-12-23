package net.exoego.keycloak.fuhito.rest;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import net.exoego.keycloak.fuhito.service.Cursor;
import net.exoego.keycloak.fuhito.service.OrgUnitAccess;
import net.exoego.keycloak.fuhito.service.Page;
import net.exoego.keycloak.fuhito.service.RealmExportPages;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The export of every stored row of one realm.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.BULK)
public class ExportResource {

    private static final Cursor.Format CURSOR = new Cursor.Format("export.v1", 1);

    private final RequestContext context;
    private final RealmExportPages pages;
    private final OrgUnitAccess access;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param pages the reads of the export of the realm
     * @param access tells whether the client of the caller has the whole realm
     */
    public ExportResource(RequestContext context, RealmExportPages pages, OrgUnitAccess access) {
        this.context = context;
        this.pages = pages;
        this.access = access;
    }

    @GET
    @Path("{list}")
    @Operation(
            operationId = "exportList",
            summary = "Reads one page of one list of every stored row of the realm, ordered by ID.",
            description = "Follow the `Link` header of each response to the end of the list. Put the lists "
                    + "together under their names in camel case, with `format`, to get the document that `POST "
                    + "/restore` takes. Rows name Keycloak users by username. The list `erasures` has a row for "
                    + "each person whose data was erased, with the ID of the person and the time of the erase, and "
                    + "nothing else. Its rows have no ID of their own, so it is ordered by the ID of the person. A "
                    + "restore erases these people again after the load.")
    @APIResponse(
            responseCode = "200",
            description = "The rows of the page.",
            headers = @Header(
                    name = "Link",
                    description = "The URL of the next page, with `rel=\"next\"`. It is there when the page is "
                            + "full.",
                    schema = @Schema(type = SchemaType.STRING)))
    @BadRequest
    @NotFound
    @ApiErrors
    public Response exportList(
            @Parameter(
                    description = "The list.",
                    schema = @Schema(enumeration = {"ref-kinds", "ref-items", "attribute-definitions", "hierarchies",
                        "org-units", "people", "periods-of-service", "assignments", "reporting-lines", "unit-roles",
                        "qualifications", "external-ids", "change-orders", "erasures"}))
            @PathParam("list") String list,
            @Parameter(ref = "max") @QueryParam("max") Integer max,
            @Parameter(ref = "after") @QueryParam("after") String after) {
        context.requireRead();
        return Calls.runOperation(context, () -> {
            access.requireWholeRealm();
            int size = Page.ofRequest(null, max).max();
            String afterId = after == null ? null : Cursor.decodeValues(CURSOR, after).getFirst();
            RealmExportPages.ExportPage page = pages.readPage(list, afterId, size);
            Response.ResponseBuilder response = Response.ok(page.rows());
            if (size > 0 && page.rows().size() == size) {
                response.header("Link", "<" + context.nextPage(Cursor.encodeValues(CURSOR, page.lastId()))
                        + ">; rel=\"next\"");
            }
            return response.build();
        });
    }
}
