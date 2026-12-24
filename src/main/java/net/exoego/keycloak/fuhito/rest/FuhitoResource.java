package net.exoego.keycloak.fuhito.rest;

import java.io.InputStream;
import java.util.Optional;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import jakarta.persistence.EntityManager;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.Unchecked;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.service.AllowedOrgUnits;
import net.exoego.keycloak.fuhito.service.AttributeSyncService;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.LeaveService;
import net.exoego.keycloak.fuhito.service.ReorganizationService;
import net.exoego.keycloak.fuhito.service.SourceAccess;
import net.exoego.keycloak.fuhito.service.SyncWork;
import net.exoego.keycloak.fuhito.store.JobRunStore;
import net.exoego.keycloak.fuhito.store.OrganizationDirectory;
import net.exoego.keycloak.fuhito.store.UserAttributeSource;
import net.exoego.keycloak.fuhito.store.UserDirectory;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SecuritySchemeType;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.security.SecurityScheme;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.logging.Logger;

/**
 * The root of the admin REST API for one realm.
 */
@SecurityScheme(securitySchemeName = "bearer", type = SecuritySchemeType.HTTP, scheme = "bearer",
        bearerFormat = "JWT", description = "An access token for the admin API of Keycloak.")
public class FuhitoResource {

    /**
     * Runs work that is too large for the transaction of the request.
     */
    public interface Pieces {

        /**
         * Runs one piece with a resource of its own, bound to a session and a transaction of its own.
         * The writes of the piece are recorded in that transaction.
         *
         * @param <T> the type of the result
         * @param rollBack true to undo the writes of the piece at its end
         * @param piece the piece
         * @return the result of the piece
         */
        <T> T inNewTransaction(boolean rollBack, Function<FuhitoResource, T> piece);

        /**
         * Runs a whole job, unless another run of it for the realm is going on.
         *
         * @param <T> the type of the result
         * @param job the name of the job, which is also the start of the error code
         * @param record true to keep the state of the run as the last run of the job. A dry run is not kept.
         * @param run the job
         * @return the result of the job
         */
        <T> T runAlone(JobRunStore.Job job, boolean record, Supplier<T> run);
    }

    private static final String VERSION = loadVersion();

    private static final Logger LOG = Logger.getLogger(FuhitoResource.class);

    private final RealmId realmId;
    private final RequestContext context;
    private final RealmServices services;
    private final UserAttributeSource userAttributes;
    private final Consumer<PersonId> erasePerson;
    private final Pieces pieces;

    /**
     * Creates the resource for one request.
     *
     * @param realmId the ID of the realm of the request
     * @param context the request and its caller
     * @param sources tells whether the client of the caller may write for a system
     * @param allowedOrgUnits reads the org units that the client of the caller may write for
     * @param entityManager the entity manager of the request
     * @param rule the time zone and the day start of the realm
     * @param users the users of the realm
     * @param organizations the Keycloak organizations of the realm
     * @param userAttributes the user attributes that an identity provider fills
     * @param erasePerson removes every row about one person
     * @param pieces runs each piece of a sync in a transaction of its own
     */
    // sloplint-allow(custom/too-many-params): each parameter is a collaborator of its own type, so no two can swap
    public FuhitoResource(RealmId realmId, RequestContext context, SourceAccess sources,
            Supplier<AllowedOrgUnits> allowedOrgUnits, EntityManager entityManager, BusinessDay.Rule rule,
            UserDirectory users,
            OrganizationDirectory organizations,
            UserAttributeSource userAttributes, Consumer<PersonId> erasePerson, Pieces pieces) {
        this.pieces = pieces;
        this.userAttributes = userAttributes;
        this.erasePerson = erasePerson;
        this.realmId = realmId;
        this.context = context;
        this.services = new RealmServices(realmId, sources, allowedOrgUnits, entityManager, rule, users,
                organizations);
    }

    /**
     * Returns the assignments of the realm.
     *
     * @return the sub-resource
     */
    @Path("assignments")
    public AssignmentsResource assignmentsResource() {
        return new AssignmentsResource(context, services.assignmentService(), services.externalIdService(),
                services.membershipService(), services.removalService(), services.writeScopes());
    }

    /**
     * Returns the change orders of the realm.
     *
     * @return the sub-resource
     */
    @Path("change-orders")
    public ChangeOrdersResource changeOrdersResource() {
        return new ChangeOrdersResource(context, services.changeOrderService(), services.changeLogService(),
                services.externalIdService());
    }

    /**
     * Returns the change log of the realm.
     *
     * @return the sub-resource
     */
    @Path("change-log")
    public ChangeLogResource changeLogResource() {
        return new ChangeLogResource(context, services.changeLogService());
    }

    /**
     * Returns what takes effect on which date in the realm.
     *
     * @return the sub-resource
     */
    @Path("effective-changes")
    public EffectiveChangesResource effectiveChangesResource() {
        return new EffectiveChangesResource(context, services.effectiveChangeService());
    }

    /**
     * Returns the employments of the realm.
     *
     * @return the sub-resource
     */
    @Path("employments")
    public EmploymentsResource employmentsResource() {
        return new EmploymentsResource(context, services.employmentService());
    }

    /**
     * Returns the periods of service of the realm.
     *
     * @return the sub-resource
     */
    @Path("periods-of-service")
    public PeriodsOfServiceResource periodsOfServiceResource() {
        return new PeriodsOfServiceResource(context, services.employmentService(), services.externalIdService(),
                services.personService(), services.assignmentService(),
                services.orgUnitService(), services.promotionService(),
                new LeaveService(services.employmentService()), services.removalService(), services.newToday(),
                services.writeScopes());
    }

    /**
     * Returns the shortcut that adds a person to an org unit in one call.
     *
     * @return the sub-resource
     */
    @Path("staff")
    public StaffResource staffResource() {
        return new StaffResource(context, services.employmentService(), services.assignmentService(),
                services.personService(), services.externalIdService(), services.writeScopes());
    }

    /**
     * Returns the reference items of the realm.
     *
     * @return the sub-resource
     */
    @Path("ref-items")
    public RefItemsResource refItemsResource() {
        return new RefItemsResource(context, services.refItemService(), services.externalIdService(),
                new StructureLimit(context, services.newToday()));
    }

    /**
     * Returns the kinds of reference data of the realm.
     *
     * @return the sub-resource
     */
    @Path("ref-kinds")
    public RefKindsResource refKindsResource() {
        return new RefKindsResource(context, services.realmKinds(), services.externalIdService());
    }

    /**
     * Returns the definitions of free attributes of the realm.
     *
     * @return the sub-resource
     */
    @Path("attribute-definitions")
    public AttributeDefinitionsResource attributeDefinitionsResource() {
        return new AttributeDefinitionsResource(context, services.attributeRules(), services.externalIdService());
    }

    /**
     * Returns the IDs that other systems have for the resources of the realm.
     *
     * @return the sub-resource
     */
    @Path("external-ids")
    public ExternalIdsResource externalIdsResource() {
        return new ExternalIdsResource(context, services.externalIdService(), services.orgUnitService().readService(),
                services.realmKinds(), new StructureLimit(context, services.newToday()));
    }

    /**
     * Returns the IDs of people that a mask or an erase removed.
     *
     * @return the sub-resource
     */
    @Path("removed-ids")
    public RemovedIdsResource removedIdsResource() {
        return new RemovedIdsResource(context, services.removedIdService());
    }

    /**
     * Returns the export of every stored row of the realm.
     *
     * @return the sub-resource
     */
    @Path("export")
    public ExportResource exportResource() {
        return new ExportResource(context, services.exportPages(), services.orgUnitAccess());
    }

    /**
     * Returns the restore of an export into the realm.
     *
     * @return the sub-resource
     */
    @Path("restore")
    public RestoreResource restoreResource() {
        return new RestoreResource(context, services.realmExport(), realmId, services.orgUnitAccess());
    }

    /**
     * Returns the reporting lines of the realm.
     *
     * @return the sub-resource
     */
    @Path("reporting-lines")
    public ReportingLinesResource reportingLinesResource() {
        return new ReportingLinesResource(context, services.reportingLineService(), services.personService(),
                services.externalIdService());
    }

    /**
     * Returns the roles over org units of the realm.
     *
     * @return the sub-resource
     */
    @Path("unit-roles")
    public UnitRolesResource unitRolesResource() {
        return new UnitRolesResource(context, services.unitRoleService(), services.externalIdService());
    }

    /**
     * Returns the org units of the realm.
     *
     * @return the sub-resource
     */
    @Path("org-units")
    public OrgUnitsResource orgUnitsResource() {
        return new OrgUnitsResource(context, services.orgUnitService(), services.externalIdService(),
                services.organizationLinkService(), services.removalService(),
                new StructureLimit(context, services.newToday()));
    }

    /**
     * Returns the direct children of one org unit of the realm.
     *
     * @return the sub-resource
     */
    @Path("org-units/{id}/children")
    public OrgUnitChildrenResource orgUnitChildrenResource() {
        return new OrgUnitChildrenResource(context, services.orgUnitService().readService(),
                services.externalIdService(), new StructureLimit(context, services.newToday()));
    }

    /**
     * Returns one org unit of the realm with everything below it.
     *
     * @return the sub-resource
     */
    @Path("org-units/{id}/subtree")
    public OrgUnitSubtreeResource orgUnitSubtreeResource() {
        return new OrgUnitSubtreeResource(context, services.orgUnitService().readService(),
                services.externalIdService(), new StructureLimit(context, services.newToday()));
    }

    /**
     * Returns the members of one org unit of the realm.
     *
     * @return the sub-resource
     */
    @Path("org-units/{id}/members")
    public OrgUnitMembersResource orgUnitMembersResource() {
        return new OrgUnitMembersResource(context, services.membershipService());
    }

    /**
     * Returns the people who have a role over one org unit of the realm.
     *
     * @return the sub-resource
     */
    @Path("org-units/{id}/role-holders")
    public OrgUnitRoleHoldersResource orgUnitRoleHoldersResource() {
        return new OrgUnitRoleHoldersResource(context, services.unitRoleService(), services.externalIdService());
    }

    /**
     * Returns the endpoint that changes many org units on one date.
     *
     * @return the sub-resource
     */
    @Path("reorganizations")
    public ReorganizationsResource reorganizationsResource() {
        return new ReorganizationsResource(context, new ReorganizationService(services.orgUnitService()),
                services.externalIdService());
    }

    /**
     * Returns the sync from user attributes.
     *
     * @return the sub-resource
     */
    @Path("attribute-sync")
    public AttributeSyncResource attributeSyncResource() {
        return new AttributeSyncResource(context, dryRun -> new AttributeSyncService(new SyncWork() {
            @Override
            public <T> T inNewTransaction(Function<SyncWork.Parts, T> piece) {
                return pieces.inNewTransaction(dryRun, resource -> {
                    // The other writes of the realm wait for one piece at a time, not for the whole run.
                    resource.services.lockRealm(true);
                    return piece.apply(resource.syncParts());
                });
            }

            @Override
            public <T> T readInNewTransaction(Function<SyncWork.Parts, T> piece) {
                return pieces.inNewTransaction(dryRun, resource -> {
                    // It shares the realm only so that it never reads during a bulk write.
                    resource.services.lockRealm(false);
                    return piece.apply(resource.syncParts());
                });
            }

            @Override
            public <T> T runAlone(Supplier<T> run) {
                return pieces.runAlone(JobRunStore.Job.SYNC, !dryRun, run);
            }

            @Override
            public Optional<String> codeOfStopped(UserId userId, RuntimeException error) {
                return StoppedStatement.findInCauses(error).map(stopped -> {
                    LOG.warnf("The sync from user attributes failed for the user with the ID %s with %s. PostgreSQL "
                            + "stopped a statement with %s: %s.", userId, stopped.code(), stopped.sqlState(),
                            stopped.message());
                    return stopped.code();
                });
            }
        }), services.jobRuns(), services.orgUnitAccess());
    }

    private SyncWork.Parts syncParts() {
        ExternalIdService externalIds = services.externalIdService();
        return new SyncWork.Parts(services.syncSources(userAttributes), services.newToday(),
                write -> Writes.recordOne(context, externalIds, write));
    }

    /**
     * Returns the endpoint that loads many rows in one request.
     *
     * @return the sub-resource
     */
    @Path("imports")
    public ImportsResource importsResource() {
        RealmServices.Imports imports = services.importServices(context::requireManageOrganization);
        return new ImportsResource(context, imports.importService(), imports.csvImport(), imports.csvExport(),
                services.externalIdService());
    }

    /**
     * Returns what is stored about the users of the realm.
     *
     * @return the sub-resource
     */
    @Path("users")
    public UsersResource usersResource() {
        return new UsersResource(context, userReads(), services.userDirectory(), services.personService(),
                personData(), services.writeScopes());
    }

    private UsersResource.Reads userReads() {
        return new UsersResource.Reads(services.membershipService(), services.employmentService(),
                services.assignmentService(), services.qualificationService(), services.reportingLineService(),
                services.unitRoleService(), services.externalIdService());
    }

    private PersonData personData() {
        return new PersonData(context, services.userMaskingService(), services.userDirectory(), erasePerson,
                services.personService(), services.writeScopes(), services.orgUnitAccess());
    }

    /**
     * Returns the people of the realm.
     *
     * @return the sub-resource
     */
    @Path("people")
    public PeopleResource peopleResource() {
        return new PeopleResource(context, services.personService(), userReads(), personData(),
                services.writeScopes());
    }

    /**
     * Returns the qualifications of the realm.
     *
     * @return the sub-resource
     */
    @Path("qualifications")
    public QualificationsResource qualificationsResource() {
        return new QualificationsResource(context, services.qualificationService(), services.personService(),
                services.externalIdService());
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(operationId = "getVersion", summary = "Returns the version of this extension.")
    @Tag(ref = Tags.GENERAL)
    @APIResponse(responseCode = "200", description = "The version.")
    @BadRequest
    @ApiErrors
    public VersionRepresentation getVersion() {
        context.requireReadStructure();
        return new VersionRepresentation(VERSION);
    }

    /**
     * Returns the hierarchies of the realm.
     *
     * @return the sub-resource
     */
    @Path("hierarchies")
    public HierarchiesResource hierarchiesResource() {
        return new HierarchiesResource(context, services.hierarchyService(), services.externalIdService());
    }

    private static String loadVersion() {
        return Unchecked.runIo(() -> {
            Properties properties = new Properties();
            try (InputStream in = FuhitoResource.class.getResourceAsStream("/META-INF/fuhito/version.properties")) {
                properties.load(in);
            }
            return properties.getProperty("version");
        });
    }
}
