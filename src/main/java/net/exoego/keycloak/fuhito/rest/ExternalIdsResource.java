package net.exoego.keycloak.fuhito.rest;

import java.util.List;
import java.util.Map;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.RefKindCode;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.AnyResourceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.ExternalIdsWrite;
import net.exoego.keycloak.fuhito.service.OrgUnitReadService;
import net.exoego.keycloak.fuhito.service.RealmKindService;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The IDs that systems have for the resources of one realm.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.GENERAL)
public class ExternalIdsResource {

    private static final String KINDS = "ORG_UNIT, PERSON, PERIOD_OF_SERVICE, ASSIGNMENT, QUALIFICATION, "
            + "REPORTING_LINE, " + "UNIT_ROLE, CHANGE_ORDER, REF_ITEM, REF_KIND, HIERARCHY, or ATTRIBUTE_DEFINITION.";

    private final RequestContext context;
    private final ExternalIdService service;
    private final OrgUnitReadService orgUnits;
    private final RealmKindService refKinds;
    private final StructureLimit limit;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param service the operations on the realm of the request
     * @param orgUnits the org units of the realm of the request
     * @param refKinds the kinds of reference data of the realm of the request
     * @param limit how far ahead a caller who may read only the structure may read it
     */
    ExternalIdsResource(RequestContext context, ExternalIdService service, OrgUnitReadService orgUnits,
            RealmKindService refKinds, StructureLimit limit) {
        this.context = context;
        this.service = service;
        this.orgUnits = orgUnits;
        this.refKinds = refKinds;
        this.limit = limit;
    }

    @GET
    @Operation(
            operationId = "listExternalIds",
            summary = "Lists every ID that systems have for one resource.",
            description = "The ID of the system that made the resource comes first, then the others by system. "
                    + "The IDs of an org unit, a reference item, a kind of reference data, a hierarchy, and an "
                    + "attribute definition need the permission to read the org structure. The others need the "
                    + "full read.")
    @APIResponse(responseCode = "200", description = "The IDs.")
    @BadRequest
    @NotFound
    @ApiErrors
    public List<ExternalIdRepresentation> listExternalIds(
            @Parameter(description = "The kind of resource, " + KINDS, required = true)
            @QueryParam("resourceType") String resourceType,
            @Parameter(description = "The ID of the resource.", required = true)
            @QueryParam("resourceId") AnyResourceId resourceId) {
        return Calls.runOperation(context, () -> {
            requireRead(resourceType);
            String resource = ExtensionId.textOf(resourceId);
            // A unit that starts after the last date that a limited caller may read stays unknown to it.
            if (ExternalIdRow.ResourceKind.ORG_UNIT.name().equals(resourceType) && resource != null
                    && limit.hidesUnit(new OrgUnitId(resource), orgUnits::firstDate)) {
                throw FuhitoException.notFound("external_id.resource_unknown",
                        Map.of("resourceType", resourceType, "resourceId", resource));
            }
            return service.listOfResource(resourceType, resourceId).stream().map(ExternalIdRepresentation::ofView)
                    .toList();
        });
    }

    @GET
    @Path("lookup")
    @Operation(
            operationId = "lookUpExternalId",
            summary = "Finds the resource that an ID of a system names.",
            description = "Every ID of every system counts, also the one of the system that made the resource. A "
                    + "read stores nothing, so it checks no form. An ID with spaces around it, which no write stores, "
                    + "finds nothing and fails with 404 and `external_id.unknown`.")
    @APIResponse(responseCode = "200", description = "The ID with its resource.")
    @BadRequest
    @NotFound
    @ApiErrors
    public ExternalIdRepresentation lookUpExternalId(
            @Parameter(description = "The kind of resource, " + KINDS, required = true)
            @QueryParam("resourceType") String resourceType,
            @Parameter(description = "The name of the system.", required = true)
            @QueryParam("source") String source,
            @Parameter(description = "The ID in that system.", required = true)
            @QueryParam("externalId") String externalId) {
        return Calls.runOperation(context, () -> {
            requireRead(resourceType);
            ExternalIdService.View found = service.lookUpExternalId(resourceType,
                    SourceSystem.ofOptionalField("source", source),
                    ExternalId.ofOptionalField("externalId", externalId));
            if (found.resourceKind() == ExternalIdRow.ResourceKind.ORG_UNIT
                    && limit.hidesUnit(IdKind.ORG_UNIT.idOf(found.resourceId().value()),
                    orgUnits::firstDate)) {
                throw FuhitoException.notFound("external_id.unknown",
                        Map.of("source", found.source(), "externalId", found.externalId()));
            }
            return ExternalIdRepresentation.ofView(found);
        });
    }

    @PUT
    @Operation(
            operationId = "putExternalId",
            summary = "Stores the ID of one system for a resource, or replaces it.",
            description = "A resource has at most one ID for each system. One ID of one system names one resource "
                    + "of a kind. The ID of the system that made the resource can change here too. A request that "
                    + "replaces a stored ID needs the `version` of that ID that the caller read. The client of the "
                    + "caller must be allowed to write for the system, or the request gets 403 with "
                    + "`source.not_allowed`. A request with the ID that the resource has changes nothing and needs "
                    + "no system.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The stored ID.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public ExternalIdRepresentation putExternalId(ExternalIdRepresentation body) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            Calls.checkedBody(body);
            String resource = ExtensionId.textOf(body.resourceId());
            lockOwner(body.resourceType(), resource);
            requireVersion(body.resourceType(), body.resourceId(), body.source(), body.version());
            ExternalIdService.View view = service.putExternalId(body.resourceType(), body.resourceId(),
                    SourceSystem.ofOptionalField("source", body.source()),
                    ExternalId.ofOptionalField("externalId", body.externalId())).view();
            // Whether the system made the resource does not depend on the ID, so the response has the value of a read.
            Checks.fixedValue("own", view.own(), body.own());
            recordOwner(view);
            return ExternalIdRepresentation.ofView(view);
        });
    }

    @DELETE
    @Operation(
            operationId = "deleteExternalId",
            summary = "Removes the ID of one system from a resource.",
            description = "The resource keeps the name of the system that made it in `source`, also when this ID "
                    + "is the one of that system. The client of the caller must be allowed to write for the "
                    + "system, or the request gets 403 with `source.not_allowed`.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "204", description = "The ID is gone.")
    @BadRequest
    @NotFound
    @ApiErrors
    public Response deleteExternalId(
            @Parameter(description = "The kind of resource, " + KINDS, required = true)
            @QueryParam("resourceType") String resourceType,
            @Parameter(description = "The ID of the resource.", required = true)
            @QueryParam("resourceId") AnyResourceId resourceId,
            @Parameter(description = "The name of the system.", required = true, schema = @Schema(maxLength = 64))
            @QueryParam("source") String source,
            @Parameter(
                    description = "The version of the ID that the caller read.",
                    required = true)
            @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            String resource = ExtensionId.textOf(resourceId);
            lockOwner(resourceType, resource);
            requireVersion(resourceType, resourceId, source, version);
            recordOwner(service.removeExternalId(resourceType, resourceId,
                    SourceSystem.ofOptionalField("source", source)));
            return Response.noContent().build();
        });
    }

    // The IDs are part of the resource that has them, so a write of one counts up the version of that resource.
    private void lockOwner(String resourceType, String resourceId) {
        ExternalIdRow.ResourceKind kind = Checks.optionalEnum("resourceType", ExternalIdRow.ResourceKind.class,
                Checks.requiredValue("resourceType", resourceType), null);
        if (resourceId == null) {
            return;
        }
        // The rows of a kind of reference data are locked by the code that its path names.
        List<String> ids = kind == ExternalIdRow.ResourceKind.REF_KIND
                ? refKinds.codeOf(new RefKindId(resourceId)).stream().map(RefKindCode::value).toList()
                : List.of(resourceId);
        context.lockRows(Map.of(ExternalIdsWrite.collectionOf(kind), ids));
    }

    // A write of an ID is a write of its resource, so both logs name the resource.
    private void recordOwner(ExternalIdService.View written) {
        Writes.recordOne(context, service, ExternalIdsWrite.ofWritten(written, service, refKinds));
    }

    // A new ID needs no version. JPA checks the version of the row again when it writes it.
    private void requireVersion(String resourceType, AnyResourceId resourceId, String source, Long version) {
        service.listOfResource(resourceType, resourceId).stream()
                .filter(stored -> stored.source().value().equals(source))
                .findFirst()
                .ifPresent(stored -> Checks.currentVersion(version, stored.version()));
    }

    private void requireRead(String resourceType) {
        if (ExternalIdService.isStructure(resourceType)) {
            context.requireReadStructure();
        } else {
            context.requireRead();
        }
    }
}
