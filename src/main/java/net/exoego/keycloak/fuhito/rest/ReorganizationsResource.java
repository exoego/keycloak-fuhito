package net.exoego.keycloak.fuhito.rest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.rest.RequestContext.Change;
import net.exoego.keycloak.fuhito.rest.RequestContext.ChangeRecord;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.ReorganizationService;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * Reorganizations of one realm.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.ORG_UNITS)
public class ReorganizationsResource {

    private final RequestContext context;
    private final ReorganizationService service;
    private final ExternalIdService externalIds;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param service the operations on the realm of the request
     * @param externalIds the IDs that systems have for the resources of the realm
     */
    public ReorganizationsResource(RequestContext context, ReorganizationService service,
            ExternalIdService externalIds) {
        this.context = context;
        this.service = service;
        this.externalIds = externalIds;
    }

    @POST
    @Operation(
            operationId = "applyReorganization",
            summary = "Changes many org units on one date, in one transaction.",
            description = "A failed step writes nothing. A step that changes a stored unit names the `version` of "
                    + "the unit that the caller read. An old version fails with 409 and `version.conflict`, and "
                    + "`step` in the values of the error. A step that gives a field that its operation does not read "
                    + "fails with 400 and `reorganization.field_unused` before any step runs. A step `change` or "
                    + "`move` can change the work location and the cost center that apply below its unit. Each unit "
                    + "and assignment whose read changes gets a new version and a propagated change. A reorganization "
                    + "with such a step holds the lock of the realm alone.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "What each step did.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public ReorganizationRepresentation applyReorganization(ReorganizationRepresentation body) {
        context.requireWrite(() -> body != null && ReorganizationService.changesOtherReads(body.steps()));
        return Calls.runOperation(context, () -> {
            // The service checks the empty values of each step, so that the error names the step.
            Checks.requiredValue("body", body);
            List<ReorganizationRepresentation.Result> results = new ArrayList<>();
            // A second request that changes the same unit waits for the first one.
            List<ReorganizationService.Result> applied = Calls.codeFree(context, null,
                    () -> service.applySteps(body.effectiveDate(), body.steps(),
                            ids -> context.lockRows(Map.of("org-units", ids))));
            ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.ORG_UNIT,
                    applied.stream().map(result -> result.unit().unit().id().value()).distinct().toList());
            String language = context.nameLanguage();
            List<ChangeRecord> records = new ArrayList<>();
            for (ReorganizationService.Result result : applied) {
                var unit = OrgUnitRepresentation.ofState(result.unit(), ids, language);
                String path = "fuhito/org-units/" + unit.id();
                List<OrgUnitId> successorIds = null;
                switch (result.op()) {
                    case "create" -> records.add(toChangeRecord(Change.CREATE, path, unit, result));
                    case "move" -> records.add(toChangeRecord(Change.UPDATE, path + "/parent", unit, result));
                    case "end" -> records.add(toChangeRecord(Change.UPDATE, path + "/end", unit, result));
                    case "succeed" -> {
                        records.add(toChangeRecord(Change.UPDATE, path + "/end", unit, result));
                        var successions = OrgUnitSuccessionsRepresentation.ofSuccessions(result.successions());
                        records.add(new ChangeRecord(Change.UPDATE, OrgUnitsResource.RESOURCE_TYPE, unit.id().value(),
                                path + "/succession", successions));
                        successorIds = successions.successors().stream()
                                .map(link -> new OrgUnitId(link.orgUnitId()))
                                .toList();
                    }
                    default -> records.add(toChangeRecord(Change.UPDATE, path, unit, result));
                }
                results.add(new ReorganizationRepresentation.Result(result.op(), unit, successorIds));
            }
            // One call for all steps, so that a resource that several steps change gets one propagated change.
            context.recordChanges(records);
            return new ReorganizationRepresentation(null, null, results);
        });
    }

    private static ChangeRecord toChangeRecord(Change change, String path, OrgUnitRepresentation unit,
            ReorganizationService.Result result) {
        return new ChangeRecord(change, OrgUnitsResource.RESOURCE_TYPE, unit.id().value(), path, unit,
                result.propagated());
    }
}
