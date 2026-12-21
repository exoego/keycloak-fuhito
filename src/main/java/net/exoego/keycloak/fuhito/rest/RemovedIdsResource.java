package net.exoego.keycloak.fuhito.rest;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.ChangeLogEntry.Change;
import net.exoego.keycloak.fuhito.service.RemovedIdService;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The IDs of people that a mask or an erase removed. The list has no read, because it holds only hashes.
 */
@Produces(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.PEOPLE)
public class RemovedIdsResource {

    private static final ResourceType RESOURCE_TYPE = ResourceType.FUHITO_REMOVED_ID;

    private final RequestContext context;
    private final RemovedIdService service;

    RemovedIdsResource(RequestContext context, RemovedIdService service) {
        this.context = context;
        this.service = service;
    }

    /**
     * Allows an ID or a user again.
     *
     * @param source the name of the system
     * @param externalId the ID in that system
     * @param userId the ID of the Keycloak user
     * @return 204
     */
    @DELETE
    @Operation(
            operationId = "allowRemovedId",
            summary = "Allows an ID of a person again that a mask or an erase removed, or a user whose person "
                    + "was erased.",
            description = "A mask and an erase remember each ID that a system has for the person. A later write "
                    + "that gives a person such an ID fails with 409 and `external_id.removed`, so that the next "
                    + "file of that system does not bring the person back. An erase also remembers the Keycloak "
                    + "user of the person, and a later write that links a person to that user fails with 409 and "
                    + "`person.user_erased`. This request takes one entry out of that list, for a person who "
                    + "comes back. It names an ID with `source` and `externalId`, or a user with `userId`. For an "
                    + "ID, the client of the caller must be allowed to write for the system, or the request gets "
                    + "403 with `source.not_allowed`. An ID that is not in the list gets 404 with "
                    + "`external_id.not_removed`, and such a user gets 404 with `person.user_not_erased`. The "
                    + "entry of the change log has the user who called and the time, and neither the ID nor the "
                    + "user that was allowed.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "204", description = "The ID is allowed again.")
    @BadRequest
    @NotFound
    @ApiErrors
    public Response allowRemovedId(
            @Parameter(description = "The name of the system, for an ID.", schema = @Schema(maxLength = 64))
            @QueryParam("source") String source,
            @Parameter(description = "The ID in that system.", schema = @Schema(maxLength = 255))
            @QueryParam("externalId") String externalId,
            @Parameter(description = "The ID of the Keycloak user, in place of `source` and `externalId`.")
            @QueryParam("userId") String userId) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            String entry = service.allowAgain(SourceSystem.ofOptionalField("source", source),
                    ExternalId.ofOptionalField("externalId", externalId), userId);
            context.recordChange(Change.DELETE, RESOURCE_TYPE, entry, "fuhito/removed-ids/" + entry, null);
            return Response.noContent().build();
        });
    }
}
