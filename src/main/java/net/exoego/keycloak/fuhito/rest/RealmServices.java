package net.exoego.keycloak.fuhito.rest;

import java.time.Clock;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.jpa.JpaAssignmentStore;
import net.exoego.keycloak.fuhito.jpa.JpaAttributeDefinitionStore;
import net.exoego.keycloak.fuhito.jpa.JpaAttributeValues;
import net.exoego.keycloak.fuhito.jpa.JpaChangeLogStore;
import net.exoego.keycloak.fuhito.jpa.JpaChangeOrderStore;
import net.exoego.keycloak.fuhito.jpa.JpaEffectiveChangeStore;
import net.exoego.keycloak.fuhito.jpa.JpaExternalIdStore;
import net.exoego.keycloak.fuhito.jpa.JpaHierarchyStore;
import net.exoego.keycloak.fuhito.jpa.JpaJobRunStore;
import net.exoego.keycloak.fuhito.jpa.JpaLongRead;
import net.exoego.keycloak.fuhito.jpa.JpaLongWrite;
import net.exoego.keycloak.fuhito.jpa.JpaMaskedPeople;
import net.exoego.keycloak.fuhito.jpa.JpaOrgUnitStore;
import net.exoego.keycloak.fuhito.jpa.JpaPeriodOfServiceStore;
import net.exoego.keycloak.fuhito.jpa.JpaPersonStore;
import net.exoego.keycloak.fuhito.jpa.JpaPlaceStore;
import net.exoego.keycloak.fuhito.jpa.JpaQualificationStore;
import net.exoego.keycloak.fuhito.jpa.JpaRealmExportStore;
import net.exoego.keycloak.fuhito.jpa.JpaRealmKindStore;
import net.exoego.keycloak.fuhito.jpa.JpaRefItemStore;
import net.exoego.keycloak.fuhito.jpa.JpaRemovedIds;
import net.exoego.keycloak.fuhito.jpa.JpaReportingLineStore;
import net.exoego.keycloak.fuhito.jpa.JpaResourceRemoval;
import net.exoego.keycloak.fuhito.jpa.JpaUnitRoleStore;
import net.exoego.keycloak.fuhito.jpa.JpaUserDataMasker;
import net.exoego.keycloak.fuhito.jpa.JpaWriteScopes;
import net.exoego.keycloak.fuhito.jpa.RowLocks;
import net.exoego.keycloak.fuhito.service.AllowedOrgUnits;
import net.exoego.keycloak.fuhito.service.AssignmentService;
import net.exoego.keycloak.fuhito.service.AssignmentStores;
import net.exoego.keycloak.fuhito.service.AttributeDefinitionService;
import net.exoego.keycloak.fuhito.service.ChangeLogService;
import net.exoego.keycloak.fuhito.service.ChangeOrderService;
import net.exoego.keycloak.fuhito.service.CsvExportService;
import net.exoego.keycloak.fuhito.service.CsvImportService;
import net.exoego.keycloak.fuhito.service.EffectiveChangeService;
import net.exoego.keycloak.fuhito.service.EmploymentService;
import net.exoego.keycloak.fuhito.service.EmploymentStores;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.Guards;
import net.exoego.keycloak.fuhito.service.HierarchyService;
import net.exoego.keycloak.fuhito.service.ImportService;
import net.exoego.keycloak.fuhito.service.LegalEntityEmployers;
import net.exoego.keycloak.fuhito.service.MembershipService;
import net.exoego.keycloak.fuhito.service.OrgUnitAccess;
import net.exoego.keycloak.fuhito.service.OrgUnitRange;
import net.exoego.keycloak.fuhito.service.OrgUnitService;
import net.exoego.keycloak.fuhito.service.OrgUnitStores;
import net.exoego.keycloak.fuhito.service.OrganizationLinkService;
import net.exoego.keycloak.fuhito.service.PersonMaskingService;
import net.exoego.keycloak.fuhito.service.PersonService;
import net.exoego.keycloak.fuhito.service.PromotionService;
import net.exoego.keycloak.fuhito.service.QualificationService;
import net.exoego.keycloak.fuhito.service.QualificationStores;
import net.exoego.keycloak.fuhito.service.RealmExportPages;
import net.exoego.keycloak.fuhito.service.RealmExportService;
import net.exoego.keycloak.fuhito.service.RealmKindService;
import net.exoego.keycloak.fuhito.service.RefItemService;
import net.exoego.keycloak.fuhito.service.RemovalService;
import net.exoego.keycloak.fuhito.service.RemovedIdService;
import net.exoego.keycloak.fuhito.service.ReportingLineService;
import net.exoego.keycloak.fuhito.service.SourceAccess;
import net.exoego.keycloak.fuhito.service.SyncWork;
import net.exoego.keycloak.fuhito.service.Today;
import net.exoego.keycloak.fuhito.service.UnitDays;
import net.exoego.keycloak.fuhito.service.UnitRoleService;
import net.exoego.keycloak.fuhito.store.JobRunStore;
import net.exoego.keycloak.fuhito.store.OrganizationDirectory;
import net.exoego.keycloak.fuhito.store.UserAttributeSource;
import net.exoego.keycloak.fuhito.store.UserDirectory;
import net.exoego.keycloak.fuhito.store.WriteScopes;

/**
 * Builds the services of one request over the tables of its realm.
 */
final class RealmServices {

    /**
     * The import of a document, the import of a CSV file, and the CSV files of the lists.
     *
     * @param importService the import of a document
     * @param csvImport the import of a CSV file, which uses the import of a document
     * @param csvExport the CSV files of the lists
     */
    record Imports(ImportService importService, CsvImportService csvImport, CsvExportService csvExport) {
    }

    private final RealmId realmId;
    private final SourceAccess sources;
    private final OrgUnitAccess units;
    private final Guards guards;
    private final JpaRemovedIds removedIds;
    private final EntityManager entityManager;
    private final Clock clock;
    private final BusinessDay.Rule rule;
    private final UserDirectory users;
    private final OrganizationDirectory organizations;

    /**
     * Creates the builder for one request.
     *
     * @param realmId the ID of the realm of the request
     * @param sources tells whether the client of the caller may write for a system
     * @param allowedOrgUnits reads the org units that the client of the caller may write for
     * @param entityManager the entity manager of the request
     * @param rule the time zone and the day start of the realm
     * @param users the users of the realm
     * @param organizations the Keycloak organizations of the realm
     */
    // sloplint-allow(custom/too-many-params): each parameter is a collaborator of its own type, so no two can swap
    RealmServices(RealmId realmId, SourceAccess sources, Supplier<AllowedOrgUnits> allowedOrgUnits,
            EntityManager entityManager, BusinessDay.Rule rule, UserDirectory users,
            OrganizationDirectory organizations) {
        this.organizations = organizations;
        this.realmId = realmId;
        this.sources = sources;
        this.removedIds = new JpaRemovedIds(entityManager, realmId);
        this.entityManager = entityManager;
        this.rule = rule;
        this.units = new OrgUnitRange(allowedOrgUnits, new OrgUnitRange.Stores(
                new JpaOrgUnitStore(entityManager, realmId), new JpaPeriodOfServiceStore(entityManager, realmId),
                new JpaAssignmentStore(entityManager, realmId), new JpaUnitRoleStore(entityManager, realmId),
                new JpaReportingLineStore(entityManager, realmId), new JpaQualificationStore(entityManager, realmId),
                new JpaChangeOrderStore(entityManager, realmId)), newToday());
        this.guards = new Guards(sources, units, new JpaMaskedPeople(entityManager, realmId), removedIds, removedIds);
        // The date of this clock is the date of the realm. Its instant is not a time stamp.
        this.clock = rule.dateClock(Clock.systemUTC());
        // A removed user who still has a person is known to the reads.
        this.users = new UserDirectory() {
            @Override
            public boolean userExists(UserId userId) {
                return users.userExists(userId);
            }

            @Override
            public Optional<UserId> findIdByUsername(String username) {
                return users.findIdByUsername(username);
            }

            @Override
            public Optional<String> displayName(UserId userId) {
                return users.displayName(userId);
            }

            @Override
            public Map<UserId, String> usernamesOf(Collection<UserId> userIds) {
                return users.usernamesOf(userIds);
            }

            @Override
            public Map<UserId, String> displayNames(Collection<UserId> userIds) {
                return users.displayNames(userIds);
            }

            @Override
            public boolean clearName(UserId userId) {
                return users.clearName(userId);
            }

            @Override
            public boolean isKnown(UserId userId) {
                var people = new JpaPersonStore(entityManager, realmId);
                return !people.hidesPersonOf(userId)
                        && (users.userExists(userId) || people.findByUser(userId).isPresent());
            }
        };
    }

    OrgUnitAccess orgUnitAccess() {
        return units;
    }

    UserDirectory userDirectory() {
        return users;
    }

    /**
     * Takes the lock of the realm until the end of the transaction of the request.
     *
     * @param alone true for a bulk write
     */
    void lockRealm(boolean alone) {
        RowLocks.lockRealm(entityManager, realmId, alone);
    }

    EffectiveChangeService effectiveChangeService() {
        return new EffectiveChangeService(new JpaEffectiveChangeStore(entityManager, realmId), clock);
    }

    PromotionService promotionService() {
        return new PromotionService(employmentService(), assignmentService(),
                new JpaAssignmentStore(entityManager, realmId));
    }

    RemovedIdService removedIdService() {
        return new RemovedIdService(removedIds, sources, units);
    }

    OrganizationLinkService organizationLinkService() {
        return new OrganizationLinkService(new JpaOrgUnitStore(entityManager, realmId), organizations, units);
    }

    HierarchyService hierarchyService() {
        return new HierarchyService(new JpaHierarchyStore(entityManager, realmId), units);
    }

    PersonMaskingService personMaskingService() {
        return new PersonMaskingService(new JpaUserDataMasker(entityManager, realmId),
                new JpaPeriodOfServiceStore(entityManager, realmId), clock, Clock.systemUTC());
    }

    JobRunStore jobRuns() {
        return new JpaJobRunStore(entityManager, realmId);
    }

    // The sync writes for its own system, whoever calls it.
    SyncWork.Sources syncSources(UserAttributeSource userAttributes) {
        Guards ofSync = guards.withCaller(SourceAccess.ANY, OrgUnitAccess.ANY);
        return new SyncWork.Sources(
                userAttributes, users, new JpaOrgUnitStore(entityManager, realmId),
                new JpaRefItemStore(entityManager, realmId), new JpaPeriodOfServiceStore(entityManager, realmId),
                employmentService(ofSync), new JpaAssignmentStore(entityManager, realmId),
                assignmentService(ofSync), new JpaReportingLineStore(entityManager, realmId),
                reportingLineService(OrgUnitAccess.ANY), personService(ofSync));
    }

    /**
     * Builds the imports and the CSV files of the lists.
     *
     * @param requireManageOrganization checks that the caller may manage an organization, by its ID
     * @return the services
     */
    Imports importServices(Consumer<OrganizationId> requireManageOrganization) {
        var refItemStore = new JpaRefItemStore(entityManager, realmId);
        var orgUnitStore = new JpaOrgUnitStore(entityManager, realmId);
        var people = new ImportService.People(employmentService(), new JpaPeriodOfServiceStore(entityManager, realmId),
                assignmentService(), new JpaAssignmentStore(entityManager, realmId), users, personService());
        var importService = new ImportService(refItemService(), refItemStore,
                orgUnitService(), orgUnitStore, people, new ImportService.Setup(realmKinds(), attributeRules(),
                        hierarchyService()),
                new ImportService.Organizations(organizationLinkService(),
                        organizations, requireManageOrganization),
                new ImportService.Records(reportingLineService(), unitRoleService(), qualificationService(),
                        externalIdService(), changeOrderService()), new JpaLongWrite(entityManager));
        var definitions = new JpaAttributeDefinitionStore(entityManager, realmId);
        return new Imports(importService, new CsvImportService(importService, refItemStore,
                orgUnitService(), people, definitions::listByTarget),
                new CsvExportService(refItemService(), () -> realmKinds().listKinds(), orgUnitService().readService(),
                        personService(), employmentService(), assignmentService(), newToday(),
                        hierarchyService(), organizations,
                        reportingLineService(), unitRoleService(), qualificationService(), externalIdService(),
                        changeOrderService(), definitions::listByTarget, new JpaLongRead(entityManager)));
    }

    ChangeOrderService changeOrderService() {
        return new ChangeOrderService(new JpaChangeOrderStore(entityManager, realmId),
                new JpaChangeLogStore(entityManager, realmId), users, new JpaOrgUnitStore(entityManager, realmId),
                Clock.systemUTC(), units);
    }

    ChangeLogService changeLogService() {
        return new ChangeLogService(new JpaChangeLogStore(entityManager, realmId),
                new JpaChangeOrderStore(entityManager, realmId));
    }

    RefItemService refItemService() {
        return new RefItemService(new JpaRefItemStore(entityManager, realmId), attributeRules(),
                realmKinds()::isKnown, newToday(), units);
    }

    RealmKindService realmKinds() {
        return new RealmKindService(new JpaRealmKindStore(entityManager, realmId),
                new JpaRefItemStore(entityManager, realmId), new JpaAttributeDefinitionStore(entityManager, realmId),
                units);
    }

    ExternalIdService externalIdService() {
        return new ExternalIdService(new JpaExternalIdStore(entityManager, realmId), guards);
    }

    RealmExportService realmExport() {
        return new RealmExportService(new RealmExportService.Stores(
                new JpaRealmExportStore(entityManager, realmId), new JpaRealmKindStore(entityManager, realmId),
                new JpaRefItemStore(entityManager, realmId), new JpaAttributeDefinitionStore(entityManager, realmId),
                new JpaHierarchyStore(entityManager, realmId), new JpaOrgUnitStore(entityManager, realmId),
                new JpaPersonStore(entityManager, realmId), new JpaPeriodOfServiceStore(entityManager, realmId),
                new JpaAssignmentStore(entityManager, realmId), new JpaReportingLineStore(entityManager, realmId),
                new JpaUnitRoleStore(entityManager, realmId), new JpaQualificationStore(entityManager, realmId),
                new JpaExternalIdStore(entityManager, realmId), new JpaChangeOrderStore(entityManager, realmId),
                users, organizations), new JpaLongWrite(entityManager), Clock.systemUTC());
    }

    RealmExportPages exportPages() {
        return new RealmExportPages(new JpaRealmExportStore(entityManager, realmId),
                new JpaOrgUnitStore(entityManager, realmId), users, organizations);
    }

    WriteScopes writeScopes() {
        return new JpaWriteScopes(entityManager, realmId);
    }

    RemovalService removalService() {
        return new RemovalService(new JpaResourceRemoval(entityManager, realmId), units);
    }

    AttributeDefinitionService attributeRules() {
        return new AttributeDefinitionService(new JpaAttributeDefinitionStore(entityManager, realmId),
                new JpaAttributeValues(entityManager, realmId), new JpaRefItemStore(entityManager, realmId),
                realmKinds()::isKnown, units);
    }

    AssignmentService assignmentService() {
        return assignmentService(guards);
    }

    AssignmentService assignmentService(Guards checks) {
        var stores = new AssignmentStores(new JpaAssignmentStore(entityManager, realmId),
                new JpaExternalIdStore(entityManager, realmId), new JpaPeriodOfServiceStore(entityManager, realmId),
                new JpaOrgUnitStore(entityManager, realmId), new JpaRefItemStore(entityManager, realmId),
                new JpaReportingLineStore(entityManager, realmId));
        return new AssignmentService(stores, newToday(), attributeRules()).withGuards(checks);
    }

    EmploymentService employmentService() {
        return employmentService(guards);
    }

    EmploymentService employmentService(Guards checks) {
        var stores = new EmploymentStores(new JpaPeriodOfServiceStore(entityManager, realmId),
                new JpaExternalIdStore(entityManager, realmId), new JpaAssignmentStore(entityManager, realmId),
                new JpaRefItemStore(entityManager, realmId), new JpaPersonStore(entityManager, realmId),
                new JpaReportingLineStore(entityManager, realmId), new JpaUnitRoleStore(entityManager, realmId));
        var employers = new LegalEntityEmployers(new JpaOrgUnitStore(entityManager, realmId),
                new JpaRefItemStore(entityManager, realmId));
        return new EmploymentService(stores, employers, attributeRules()).withGuards(checks);
    }

    UnitRoleService unitRoleService() {
        return new UnitRoleService(new JpaUnitRoleStore(entityManager, realmId), new UnitRoleService.Sources(
                new JpaPeriodOfServiceStore(entityManager, realmId), new JpaOrgUnitStore(entityManager, realmId),
                new JpaRefItemStore(entityManager, realmId)), newToday(), units);
    }

    ReportingLineService reportingLineService() {
        return reportingLineService(units);
    }

    ReportingLineService reportingLineService(OrgUnitAccess access) {
        return new ReportingLineService(new JpaReportingLineStore(entityManager, realmId),
                new ReportingLineService.Sources(new JpaAssignmentStore(entityManager, realmId),
                        new JpaPeriodOfServiceStore(entityManager, realmId), new JpaOrgUnitStore(entityManager,
                        realmId), new JpaRefItemStore(entityManager, realmId), users,
                        new JpaPersonStore(entityManager, realmId)),
                clock, access);
    }

    OrgUnitService orgUnitService() {
        var stores = new OrgUnitStores(new JpaOrgUnitStore(entityManager, realmId),
                new JpaExternalIdStore(entityManager, realmId), new JpaAssignmentStore(entityManager, realmId),
                new JpaRefItemStore(entityManager, realmId));
        return new OrgUnitService(stores, newToday(), attributeRules(), new JpaPlaceStore(entityManager, realmId))
                .withGuards(guards);
    }

    // A new one for each service, so that none of them sees the tree as another one loaded it.
    Today newToday() {
        return new UnitDays(new JpaOrgUnitStore(entityManager, realmId), rule, Clock.systemUTC());
    }

    PersonService personService() {
        return personService(guards);
    }

    PersonService personService(Guards checks) {
        return new PersonService(new JpaPersonStore(entityManager, realmId),
                new JpaExternalIdStore(entityManager, realmId), users,
                personId -> !new JpaPeriodOfServiceStore(entityManager, realmId).findByPerson(personId).isEmpty()
                        || !new JpaQualificationStore(entityManager, realmId).findByPerson(personId).isEmpty()
                        || !new JpaReportingLineStore(entityManager, realmId).findByManager(personId).isEmpty(),
                attributeRules()).withGuards(checks).withToday(newToday());
    }

    QualificationService qualificationService() {
        var stores = new QualificationStores(new JpaQualificationStore(entityManager, realmId),
                new JpaExternalIdStore(entityManager, realmId), new JpaRefItemStore(entityManager, realmId),
                new JpaPersonStore(entityManager, realmId));
        return new QualificationService(stores, users, clock, attributeRules()).withGuards(guards);
    }

    MembershipService membershipService() {
        return new MembershipService(new JpaAssignmentStore(entityManager, realmId),
                new JpaPeriodOfServiceStore(entityManager, realmId), new JpaOrgUnitStore(entityManager, realmId),
                new JpaRefItemStore(entityManager, realmId), users, newToday());
    }
}
