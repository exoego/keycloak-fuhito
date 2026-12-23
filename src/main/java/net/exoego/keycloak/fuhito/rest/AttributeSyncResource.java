package net.exoego.keycloak.fuhito.rest;

import java.time.Instant;
import java.util.Map;
import java.util.function.Function;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.service.AttributeSyncService;
import net.exoego.keycloak.fuhito.service.OrgUnitAccess;
import net.exoego.keycloak.fuhito.service.SyncReport;
import net.exoego.keycloak.fuhito.store.JobRunStore;
import net.exoego.keycloak.fuhito.store.JobRunStore.Job;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The sync from user attributes that an identity provider fills, for example over SCIM.
 */
@Produces(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.KEYCLOAK)
public class AttributeSyncResource {

    private final RequestContext context;
    private final Function<Boolean, AttributeSyncService> services;
    private final JobRunStore runs;
    private final OrgUnitAccess access;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param services makes the sync of the realm of the request. It takes true for a dry run.
     * @param runs the last runs of the realm
     * @param access tells whether the caller may write for an org unit
     */
    public AttributeSyncResource(RequestContext context, Function<Boolean, AttributeSyncService> services,
            JobRunStore runs, OrgUnitAccess access) {
        this.access = access;
        this.context = context;
        this.services = services;
        this.runs = runs;
    }

    @POST
    @Path("run")
    @Operation(
            operationId = "runAttributeSync",
            summary = "Makes the assignments and reporting lines of the sync match the user attributes of now.",
            description = "Running it again with no change in between changes nothing. A user that the sync "
                    + "cannot handle is listed in `failed`, and the run goes on with the other users. The run works "
                    + "in pieces of users. When it stops in the middle, the pieces before stay, and the next run "
                    + "does the rest.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "What the run did.")
    @BadRequest
    @ApiErrors
    public SyncReportRepresentation runAttributeSync(
            @Parameter(
                    description = "True to report what the sync would do and write nothing.",
                    schema = @Schema(defaultValue = "false"))
            @QueryParam("dryRun") boolean dryRun) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            access.requireWholeRealm();
            SyncReport report = services.apply(dryRun).runSync();
            return SyncReportRepresentation.ofReport(report, dryRun);
        });
    }

    @GET
    @Path("last-run")
    @Operation(
            operationId = "getLastSyncRun",
            summary = "Returns the state and the counts of the last sync from user attributes.",
            description = "A caller whose call a proxy ended can read the result here. The job goes on in the "
                    + "server either way.")
    @APIResponse(responseCode = "200", description = "The last run.")
    @NotFound
    @BadRequest
    @ApiErrors
    public JobRunRepresentation getLastSyncRun() {
        context.requireRead();
        return Calls.runOperation(context,
                () -> runs.lastRun(Job.SYNC).map(run -> JobRunRepresentation.ofRun(run, Instant.now()))
                        .orElseThrow(() -> FuhitoException.notFound("job.never_ran",
                                Map.of("job", Job.SYNC.apiName()))));
    }
}
