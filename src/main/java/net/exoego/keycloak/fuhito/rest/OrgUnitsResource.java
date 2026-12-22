package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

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
import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.ChangeLogEntry.Change;
import net.exoego.keycloak.fuhito.service.Cursor;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.OrgUnitHistory;
import net.exoego.keycloak.fuhito.service.OrgUnitQuery;
import net.exoego.keycloak.fuhito.service.OrgUnitReadService;
import net.exoego.keycloak.fuhito.service.OrgUnitService;
import net.exoego.keycloak.fuhito.service.OrgUnitState;
import net.exoego.keycloak.fuhito.service.OrganizationLinkService;
import net.exoego.keycloak.fuhito.service.Page;
import net.exoego.keycloak.fuhito.service.RemovalService;
import net.exoego.keycloak.fuhito.store.ResourceRemoval;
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
 * The org units of one realm.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.ORG_UNITS)
public class OrgUnitsResource {

    /**
     * The resource type of org units in the admin event log.
     */
    public static final ResourceType RESOURCE_TYPE = ResourceType.FUHITO_ORG_UNIT;

    private final RequestContext context;
    private final OrgUnitService service;
    private final OrgUnitReadService reads;
    private final ExternalIdService externalIds;
    private final OrganizationLinkService organizationLinks;
    private final RemovalService removals;
    private final StructureLimit limit;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param service the operations on the realm of the request
     * @param externalIds the IDs that systems have for the resources of the realm
     * @param organizationLinks the links to Keycloak organizations of the realm
     * @param removals the removal of resources that were made by mistake
     * @param limit how far ahead a caller who may read only the structure may read it
     */
    OrgUnitsResource(RequestContext context, OrgUnitService service, ExternalIdService externalIds,
            OrganizationLinkService organizationLinks, RemovalService removals, StructureLimit limit) {
        this.externalIds = externalIds;
        this.limit = limit;
        this.removals = removals;
        this.organizationLinks = organizationLinks;
        this.context = context;
        this.service = service;
        this.reads = service.readService();
    }

    @POST
    @Operation(
            operationId = "createOrgUnit",
            summary = "Creates an org unit that starts on a date.",
            description = "The unit and its `parentId` are in the default hierarchy. A `hierarchy` other than `default` "
                    + "fails with 400 and `invalid.value_fixed`. `PUT /org-units/{id}/parent` gives the unit a parent "
                    + "in another hierarchy.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "201",
            description = "The unit as it is on its first date.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = OrgUnitRepresentation.class)))
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public Response createOrgUnit(OrgUnitRepresentation body) {
        context.requireWrite();
        return Calls.runOperation(context, () -> {
            Calls.checkedBody(body);
            Checks.fixedValue("hierarchy", HierarchyCode.DEFAULT.value(), body.hierarchy());
            var unit = Calls.codeFree(context, body.code(),
                    () -> toRepresentation(service.createOrgUnit(body.toNewOrgUnit())));
            context.recordChange(Change.CREATE, RESOURCE_TYPE, unit.id().value(), pathOf(unit.id()), unit);
            return Response.status(Response.Status.CREATED).entity(unit).build();
        });
    }

    @PUT
    @Path("{id}")
    @Operation(
            operationId = "changeOrgUnitDetails",
            summary = "Replaces the details of an org unit from the `validFrom` date of the body.",
            description = "The details are the code, the names, the unit type, the display order, and the "
                    + "attributes. The parent does not change here, and `PUT /org-units/{id}/parent` moves the unit. "
                    + "A `parentId`, an `effectiveWorkLocation`, or an `effectiveCostCenter` that the unit does not "
                    + "have on any date of the details that the write replaces fails with 400 and "
                    + "`invalid.value_fixed`. The `parentId` is the one in the `hierarchy` of the body. So a read in "
                    + "any hierarchy is a valid body. With `source` and `externalId`, the unit gets that "
                    + "ID of that system. Another `source` with no `externalId` fails with 400 and "
                    + "`invalid.value_fixed`. No other org unit may have the same code on a date of the change. "
                    + "Another work location or cost center changes the read of each unit below and each assignment "
                    + "that takes it on a date. Each of them gets a new version and a propagated change in the change "
                    + "log. Such a write holds the lock of the realm alone.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "200",
            description = "The unit as it is on that date, with its parent in the `hierarchy` of the body.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public OrgUnitRepresentation changeOrgUnitDetails(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @RequestBody(required = true, content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(allOf = {OrgUnitRepresentation.class, VersionCheckRepresentation.class})))
            OrgUnitRepresentation body) {
        context.requireWrite(() -> body != null
                && reads.changesPlaces(id, body.validFrom(), body.workLocation(), body.costCenter()));
        return Calls.runGuarded(context, body, () -> reads.versionOf(id), () -> {
            Writes.requireSource(reads.sourceOf(id), body.source(), body.externalId());
            Writes.requireRead(body, () -> toRepresentation(reads.getOrgUnit(id,
                    Checks.requiredValue("validFrom", body.validFrom()),
                    HierarchyCode.ofOptionalField("hierarchy", body.hierarchy()))),
                    OrgUnitRepresentation.READ_ONLY);
            requireReplacedValues(id, body);
            return Calls.codeFree(context, body.code(), () -> recordUpdate(pathOf(id), service.changeDetails(id,
                    body.toChange(), HierarchyCode.ofOptionalField("hierarchy", body.hierarchy()),
                    SourceSystem.ofOptionalField("source", body.source()),
                    ExternalId.ofOptionalField("externalId", body.externalId()))));
        });
    }

    @PUT
    @Path("{id}/parent")
    @Operation(
            operationId = "moveOrgUnit",
            summary = "Gives an org unit a new parent in a hierarchy from a date.",
            description = "The response has the parent in that hierarchy, and the code of that hierarchy in "
                    + "`hierarchy`. A move in the default hierarchy changes the work location and the cost center "
                    + "that apply to the unit, to the units below, and to their assignments. Each unit and assignment "
                    + "whose read changes gets a new version and a propagated change in the change log. A move in any "
                    + "hierarchy holds the lock of the realm alone.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The unit as it is on that date.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public OrgUnitRepresentation moveOrgUnit(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @Parameter(ref = "hierarchy") @QueryParam("hierarchy") String hierarchy,
            ParentChangeRepresentation body) {
        // Alone, so that no other move changes the parents between the cycle check and the write.
        context.requireWrite(() -> true);
        return Calls.runGuarded(context, body, () -> reads.versionOf(id),
                () -> recordUpdate(pathOf(id) + "/parent",
                        service.moveOrgUnit(id, body.parentId(), body.validFrom(),
                                HierarchyCode.ofOptionalField("hierarchy", hierarchy))));
    }

    @DELETE
    @Path("{id}")
    @Operation(
            operationId = "deleteOrgUnit",
            summary = "Deletes an org unit that nothing refers to, with all its history.",
            description = "It works only when no unit had it as a parent, no assignment, period of service, role, or "
            + "succession names it, and it has no link to a Keycloak organization. Its periods and its parents go "
            + "with it. End a unit that existed for a while instead.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "204", description = "The resource is gone.")
    @BadRequest
    @NotFound
    @ApiErrors
    public Response deleteOrgUnit(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @Parameter(ref = "orgUnitVersion") @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> reads.versionOf(id), () -> {
            removals.removeResource(ResourceRemoval.RemovableResource.ORG_UNIT, id.value());
            context.recordChange(Change.DELETE, RESOURCE_TYPE, id.value(), pathOf(id), null);
            return Response.noContent().build();
        });
    }

    @PUT
    @Path("{id}/end")
    @Operation(
            operationId = "endOrgUnit",
            summary = "Ends an org unit, or moves its end.",
            description = "Its history stays readable for earlier dates. A later end lengthens the last details and "
                    + "the parents that ended with the unit. The end of a unit that other units follow does not "
                    + "move.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The unit as it is on its last date.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public OrgUnitRepresentation endOrgUnit(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            EndRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> reads.versionOf(id),
                () -> recordUpdate(pathOf(id) + "/end", service.endOrgUnit(id, body.validTo())));
    }

    @DELETE
    @Path("{id}/end")
    @Operation(
            operationId = "removeOrgUnitEnd",
            summary = "Removes the end of an org unit.",
            description = "The last details and the parents that ended with the unit get no end either. Each "
                    + "parent must have no end then.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The unit as it is on the first date of its last details.")
    @BadRequest
    @NotFound
    @ApiErrors
    public OrgUnitRepresentation removeOrgUnitEnd(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @Parameter(ref = "orgUnitVersion") @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> reads.versionOf(id),
                () -> Calls.codeFree(context, null, () -> recordUpdate(pathOf(id) + "/end",
                        service.removeEnd(id))));
    }

    @GET
    @Operation(
            operationId = "listOrgUnits",
            summary = "Lists the org units of a date that match the filters, at any depth.",
            description = "With no filter, the list has every org unit of the date. The filters apply together. "
                    + "Each unit comes with its parent in `hierarchy`. The order is the display order, then the "
                    + "phonetic name and the name of the primary language. To read every unit, follow the `Link` "
                    + "header of each response. The list is not in tree order. For the tree, start from the roots, "
                    + "then read the children of an org unit or one branch with its subtree.")
    @APIResponse(
            responseCode = "200",
            description = "The units that match.",
            headers = {
                @Header(
                        name = "Link",
                        description = "The URL of the next page, with `rel=\"next\"`. It is there when the page "
                                + "is full. A full page can be the last one, and the next page is then empty.",
                        schema = @Schema(type = SchemaType.STRING))},
            content = @Content(mediaType = "application/json",
                    schema = @Schema(type = SchemaType.ARRAY, implementation = OrgUnitRepresentation.class)))
    @BadRequest
    @ApiErrors
    // sloplint-allow(complexity/boolean-params): query parameters of the API, which JAX-RS fills by name
    public Response listOrgUnits(
            @Parameter(
                    description = "A part of the name, of the short name, or of the phonetic name, in any language, "
                            + "with no regard to case.")
            @QueryParam("q") String q,
            @Parameter(description = "The code of the unit on the date.")
            @QueryParam("code") String code,
            @Parameter(description = "The code of the unit type.")
            @QueryParam("unitType") String unitType,
            @Parameter(ref = "lateral") @QueryParam("lateral") Boolean lateral,
            @Parameter(
                    description = "True for rollup units only, such as regions. False for the other units only. "
                            + "Leave it out for both.")
            @QueryParam("rollup") Boolean rollup,
            @Parameter(
                    description = "True for the units that are legal entities only, such as companies. False for "
                            + "the other units only. Leave it out for both. A unit is one when its unit type says so.")
            @QueryParam("legalEntity") Boolean legalEntity,
            @Parameter(
                    description = "True for the units with no parent in `hierarchy` only, the roots. A rollup unit is "
                            + "not in the default hierarchy, so it is no root there. In a hierarchy other than the "
                            + "default one, a root also has a child in it.",
                    schema = @Schema(defaultValue = "false"))
            @QueryParam("roots") boolean roots,
            @Parameter(
                    description = "The code of the hierarchy of the parents and of `roots`. The default is the "
                            + "hierarchy `default`.")
            @QueryParam("hierarchy") String hierarchy,
            @Parameter(ref = "asOf") @QueryParam("asOf") LocalDate asOf,
            @Parameter(ref = "firstWithoutAfter") @QueryParam("first") Integer first,
            @Parameter(ref = "max") @QueryParam("max") Integer max,
            @Parameter(ref = "after") @QueryParam("after") String after) {
        context.requireReadStructure();
        return Calls.runOperation(context, () -> {
            Cursor.requireAlone(after, first);
            OrgUnitQuery search = new OrgUnitQuery(q, OrgUnitCode.ofOptionalField("code", code),
                    CodeKind.UNIT_TYPE.ofOptionalField("unitType", unitType), lateral, rollup, legalEntity, roots,
                    HierarchyCode.ofOptionalField("hierarchy", hierarchy), limit.checkedDate(asOf));
            return Pages.ofEntries(context,
                    toRepresentations(reads.listOrgUnits(search, Page.ofRequest(first, max), after)),
                    Page.ofRequest(first, max).max(),
                    unit -> Cursor.encodeValues(Cursor.ORG_UNITS, unit.id().value()));
        });
    }

    @GET
    @Path("count")
    @Operation(
            operationId = "countOrgUnits",
            summary = "Counts the org units that `GET /org-units` lists with the same filters.")
    @APIResponse(responseCode = "200", description = "The number of units on all pages.")
    @BadRequest
    @ApiErrors
    // sloplint-allow(complexity/boolean-params): query parameters of the API, which JAX-RS fills by name
    public CountRepresentation countOrgUnits(
            @Parameter(
                    description = "A part of the name, of the short name, or of the phonetic name, in any language, "
                            + "with no regard to case.")
            @QueryParam("q") String q,
            @Parameter(description = "The code of the unit on the date.")
            @QueryParam("code") String code,
            @Parameter(description = "The code of the unit type.")
            @QueryParam("unitType") String unitType,
            @Parameter(ref = "lateral") @QueryParam("lateral") Boolean lateral,
            @Parameter(
                    description = "True for rollup units only, such as regions. False for the other units only. "
                            + "Leave it out for both.")
            @QueryParam("rollup") Boolean rollup,
            @Parameter(
                    description = "True for the units that are legal entities only, such as companies. False for "
                            + "the other units only. Leave it out for both. A unit is one when its unit type says so.")
            @QueryParam("legalEntity") Boolean legalEntity,
            @Parameter(
                    description = "True for the units with no parent in `hierarchy` only, the roots. A rollup unit is "
                            + "not in the default hierarchy, so it is no root there. In a hierarchy other than the "
                            + "default one, a root also has a child in it.",
                    schema = @Schema(defaultValue = "false"))
            @QueryParam("roots") boolean roots,
            @Parameter(
                    description = "The code of the hierarchy of `roots`. The default is the hierarchy `default`.")
            @QueryParam("hierarchy") String hierarchy,
            @Parameter(ref = "asOf") @QueryParam("asOf") LocalDate asOf) {
        context.requireReadStructure();
        return Calls.runOperation(context,
                () -> new CountRepresentation(reads.countOrgUnits(new OrgUnitQuery(q,
                OrgUnitCode.ofOptionalField("code", code),
                CodeKind.UNIT_TYPE.ofOptionalField("unitType", unitType), lateral, rollup, legalEntity, roots,
                HierarchyCode.ofOptionalField("hierarchy", hierarchy), limit.checkedDate(asOf)))));
    }

    @GET
    @Path("{id}/path")
    @Operation(
            operationId = "getOrgUnitPath",
            summary = "Lists the units from the root down to an org unit on a date.",
            description = "A rollup unit is not in the default hierarchy, so its path there is empty.")
    @APIResponse(responseCode = "200", description = "The path, with the root first and the unit last.")
    @BadRequest
    @NotFound
    @ApiErrors
    public List<OrgUnitRepresentation> getOrgUnitPath(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @Parameter(ref = "orgUnitAsOf") @QueryParam("asOf") LocalDate asOf,
            @Parameter(ref = "hierarchy") @QueryParam("hierarchy") String hierarchy) {
        context.requireReadStructure();
        return Calls.runOperation(context,
                () -> toRepresentations(reads.pathOf(id, readableDate(id, asOf),
                HierarchyCode.ofOptionalField("hierarchy", hierarchy))));
    }

    @PUT
    @Path("{id}/organization")
    @Operation(
            operationId = "linkOrgUnitOrganization",
            summary = "Links an org unit to a Keycloak organization.",
            description = "The link says that the unit stands for the organization. One organization is linked to "
                    + "at most one org unit.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The link.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public OrganizationLinkRepresentation linkOrgUnitOrganization(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            OrganizationLinkRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> reads.versionOf(id), () -> {
            Checks.fixedValue("orgUnitId", id, body.orgUnitId());
            // A link decides who is a member of the organization, as the admin API of Keycloak does.
            organizationLinks.organizationOf(id).ifPresent(context::requireManageOrganization);
            OrganizationId organizationId = KeycloakId.ofText(body.organizationId(), OrganizationId::new);
            context.requireManageOrganization(organizationId);
            var unit = organizationLinks.linkOrganization(id, organizationId);
            var link = new OrganizationLinkRepresentation(unit.id(), unit.version(),
                    KeycloakId.textOf(unit.keycloakOrganizationId()));
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id.value(), pathOf(id) + "/organization", link);
            return link;
        });
    }

    @DELETE
    @Path("{id}/organization")
    @Operation(
            operationId = "unlinkOrgUnitOrganization",
            summary = "Removes the link of an org unit to a Keycloak organization.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The org unit with no link.")
    @BadRequest
    @NotFound
    @ApiErrors
    public OrganizationLinkRepresentation unlinkOrgUnitOrganization(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @Parameter(ref = "orgUnitVersion") @QueryParam("version") Long version) {
        context.requireWrite();
        return Calls.runGuarded(context, version, () -> reads.versionOf(id), () -> {
            organizationLinks.organizationOf(id).ifPresent(context::requireManageOrganization);
            var unit = organizationLinks.unlinkOrganization(id);
            var link = new OrganizationLinkRepresentation(unit.id(), unit.version(), null);
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id.value(), pathOf(id) + "/organization", link);
            return link;
        });
    }

    @PUT
    @Path("{id}/time-settings")
    @Operation(
            operationId = "setOrgUnitTimeSettings",
            summary = "Sets the time zone and the day start of an org unit.",
            description = "They decide what today is for the unit and for the units below it. A value that is left "
                    + "out is removed, and the unit then uses the value from above. An empty text fails with "
                    + "`invalid.blank`.")
    @Parameter(ref = "changeOrder")
    @APIResponse(responseCode = "200", description = "The settings of the org unit.")
    @BadRequest
    @NotFound
    @ContentTooLarge
    @ApiErrors
    public TimeSettingsRepresentation setOrgUnitTimeSettings(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            TimeSettingsRepresentation body) {
        context.requireWrite();
        return Calls.runGuarded(context, body, () -> reads.versionOf(id), () -> {
            Checks.fixedValue("orgUnitId", id, body.orgUnitId());
            var unit = service.setTime(id, BusinessDay.unitZoneOf(body.timeZone()), body.dayStart());
            var settings = new TimeSettingsRepresentation(unit.id(), unit.version(),
                    BusinessDay.textOf(unit.timeZone()), unit.dayStart());
            context.recordChange(Change.UPDATE, RESOURCE_TYPE, id.value(), pathOf(id) + "/time-settings", settings);
            return settings;
        });
    }

    @GET
    @Path("{id}/history")
    @Operation(
            operationId = "getOrgUnitHistory",
            summary = "Returns everything that is stored about an org unit over time.",
            description = "A caller who may read only the structure gets 403 when the realm attribute "
                    + "`fuhito.structure.daysAhead` limits how far ahead the caller may read.")
    @APIResponse(responseCode = "200", description = "The details of every period and the parent of every period.")
    @NotFound
    @BadRequest
    @ApiErrors
    public OrgUnitHistoryRepresentation getOrgUnitHistory(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id) {
        context.requireReadStructure();
        return Calls.runOperation(context, () -> {
            limit.requireEveryDate();
            return toHistoryRepresentation(reads.historyOf(id));
        });
    }

    @GET
    @Path("{id}/succession")
    @Operation(
            operationId = "getOrgUnitSuccession",
            summary = "Returns the org units that an org unit follows, and the ones that follow it.",
            description = "A step `succeed` of a reorganization records them. Several units before mean a merger. "
                    + "Several units after mean a split. For a caller who may read only the structure, the realm "
                    + "attribute `fuhito.structure.daysAhead` leaves out those after the last date the caller may "
                    + "read.")
    @APIResponse(responseCode = "200", description = "The units before and after, oldest first.")
    @NotFound
    @BadRequest
    @ApiErrors
    public OrgUnitSuccessionsRepresentation getOrgUnitSuccession(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id) {
        context.requireReadStructure();
        return Calls.runOperation(context, () -> {
            readableDate(id, null);
            return OrgUnitSuccessionsRepresentation.ofSuccessions(limit.withinLimit(reads.successionsOf(id)));
        });
    }

    // A read has the parent and the places that apply on its date. They can change inside its details, when the unit
    // moves or a unit above changes.
    private void requireReplacedValues(OrgUnitId id, OrgUnitRepresentation body) {
        if (body.parentId() == null && body.effectiveWorkLocation() == null && body.effectiveCostCenter() == null) {
            return;
        }
        OrgUnitReadService.ReplacedDetails replaced = reads.replacedDetails(id, body.validFrom(),
                HierarchyCode.ofOptionalField("hierarchy", body.hierarchy()));
        Checks.fixedAmong("parentId", replaced.parentIds(), body.parentId());
        Checks.fixedAmong("effectiveWorkLocation", replaced.workLocations(), body.effectiveWorkLocation());
        Checks.fixedAmong("effectiveCostCenter", replaced.costCenters(), body.effectiveCostCenter());
    }

    private OrgUnitRepresentation recordUpdate(String path, OrgUnitService.Written written) {
        var unit = toRepresentation(written.state());
        context.recordChange(Change.UPDATE, RESOURCE_TYPE, unit.id().value(), path, unit, written.propagated());
        return unit;
    }

    private OrgUnitRepresentation recordUpdate(String path, OrgUnitState state) {
        var unit = toRepresentation(state);
        context.recordChange(Change.UPDATE, RESOURCE_TYPE, unit.id().value(), path, unit);
        return unit;
    }

    private static String pathOf(OrgUnitId id) {
        return "fuhito/org-units/" + id;
    }

    private List<OrgUnitRepresentation> toRepresentations(List<OrgUnitState> states) {
        return toRepresentations(states, context, externalIds, limit);
    }

    // The IDs of every unit of a list are read with one query.
    static List<OrgUnitRepresentation> toRepresentations(List<OrgUnitState> states, RequestContext context,
            ExternalIdService externalIds, StructureLimit limit) {
        ExternalIdLists ids = externalIds.readLists(states.stream().map(state -> state.unit().id()).toList());
        Locale language = context.nameLanguage();
        return states.stream().map(limit::withinLimit).map(state -> OrgUnitRepresentation.ofState(state, ids, language))
                .toList();
    }

    private OrgUnitRepresentation toRepresentation(OrgUnitState state) {
        return OrgUnitRepresentation.ofState(state,
                externalIds.readLists(List.of(state.unit().id())),
                context.nameLanguage());
    }

    private OrgUnitHistoryRepresentation toHistoryRepresentation(OrgUnitHistory history) {
        return OrgUnitHistoryRepresentation.ofHistory(history,
                externalIds.readLists(List.of(history.unit().id())),
                context.nameLanguage());
    }

    @GET
    @Path("{id}")
    @Operation(operationId = "getOrgUnit", summary = "Returns an org unit as it is on a date.")
    @APIResponse(responseCode = "200", description = "The unit on the date.")
    @BadRequest
    @NotFound
    @ApiErrors
    public OrgUnitRepresentation getOrgUnit(
            @Parameter(ref = "id") @PathParam("id") OrgUnitId id,
            @Parameter(ref = "orgUnitAsOf") @QueryParam("asOf") LocalDate asOf,
            @Parameter(ref = "hierarchy") @QueryParam("hierarchy") String hierarchy) {
        context.requireReadStructure();
        return Calls.runOperation(context,
                () -> toRepresentation(limit.withinLimit(reads.getOrgUnit(id, readableDate(id, asOf),
                        HierarchyCode.ofOptionalField("hierarchy", hierarchy)))));
    }

    private LocalDate readableDate(OrgUnitId id, LocalDate asOf) {
        return limit.checkedDate(id, asOf, reads::firstDate);
    }
}
