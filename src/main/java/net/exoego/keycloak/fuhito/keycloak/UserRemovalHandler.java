package net.exoego.keycloak.fuhito.keycloak;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.ChangeLogEntry.Change;
import net.exoego.keycloak.fuhito.domain.ChangeLogEntry;
import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.ResourceChange;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.jpa.JpaAssignmentStore;
import net.exoego.keycloak.fuhito.jpa.JpaChangeLogStore;
import net.exoego.keycloak.fuhito.jpa.JpaPeriodOfServiceStore;
import net.exoego.keycloak.fuhito.jpa.JpaExternalIdStore;
import net.exoego.keycloak.fuhito.jpa.JpaOrgUnitStore;
import net.exoego.keycloak.fuhito.jpa.JpaPersonStore;
import net.exoego.keycloak.fuhito.jpa.JpaRefItemStore;
import net.exoego.keycloak.fuhito.jpa.JpaUnitRoleStore;
import net.exoego.keycloak.fuhito.jpa.JpaReportingLineStore;
import net.exoego.keycloak.fuhito.jpa.JpaWriteScopes;
import net.exoego.keycloak.fuhito.jpa.RealmData;
import net.exoego.keycloak.fuhito.jpa.RowLocks;
import net.exoego.keycloak.fuhito.jpa.Versions;
import net.exoego.keycloak.fuhito.service.AssignmentService;
import net.exoego.keycloak.fuhito.service.AssignmentStores;
import net.exoego.keycloak.fuhito.service.AttributeRules;
import net.exoego.keycloak.fuhito.service.EmploymentService;
import net.exoego.keycloak.fuhito.service.EmploymentStores;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;
import net.exoego.keycloak.fuhito.service.LegalEntityEmployers;
import net.exoego.keycloak.fuhito.service.RetirementStores;
import net.exoego.keycloak.fuhito.service.Today;
import net.exoego.keycloak.fuhito.service.UserRetirement;
import org.keycloak.models.RealmModel;
import org.keycloak.models.UserModel;

/**
 * Keeps the history of a user who is removed from Keycloak, and ends what would still hold.
 * A person whose read gave the name of the user gets a new version and a propagated change.
 */
final class UserRemovalHandler {

    private UserRemovalHandler() {
    }

    static void retireUser(EntityManager em, RealmModel realm, UserModel user, int lockWaitSeconds) {
        RealmId realmId = new RealmId(realm.getId());
        UserId userId = new UserId(user.getId());
        // The removal ends the periods of service of the user with what belongs to them, as a write of the API does.
        // It finds them after a bulk write of the realm that runs.
        RealmLock.shareLock(em, realmId, lockWaitSeconds);
        RowLocks.lockRows(em, realmId, new JpaWriteScopes(em, realmId).userData(userId));
        var periodsOfService = new JpaPeriodOfServiceStore(em, realmId);
        var assignments = new JpaAssignmentStore(em, realmId);
        var lines = new JpaReportingLineStore(em, realmId);
        var externalIds = new JpaExternalIdStore(em, realmId);
        var employmentService = new EmploymentService(
                new EmploymentStores(periodsOfService, externalIds, assignments,
                        new JpaRefItemStore(em, realmId), new JpaPersonStore(em, realmId), lines,
                        new JpaUnitRoleStore(em, realmId)),
                new LegalEntityEmployers(new JpaOrgUnitStore(em, realmId), new JpaRefItemStore(em, realmId)));
        Clock clock = RealmTime.clockOrUtc(realm);
        var assignmentService = new AssignmentService(
                new AssignmentStores(assignments, externalIds, periodsOfService,
                        new JpaOrgUnitStore(em, realmId), new JpaRefItemStore(em, realmId), lines),
                Today.ofClock(clock), AttributeRules.NONE);
        var changeLog = new JpaChangeLogStore(em, realmId);
        var stores = new RetirementStores(periodsOfService, assignments, lines, new JpaPersonStore(em, realmId),
                new JpaUnitRoleStore(em, realmId), externalIds);
        for (Write write : new UserRetirement(stores, employmentService, assignmentService, clock)
                .retireUser(userId)) {
            // No administrator did this write. The removal of the user did.
            var change = new ResourceChange(write.resourceType(), write.resourceId(),
                    write.isRemoval() ? Change.DELETE : Change.UPDATE, write.resourcePath());
            changeLog.appendEntry(ChangeLogEntry.ofWrite(UUID.randomUUID().toString(),
                    Instant.now().truncatedTo(ChronoUnit.MILLIS), null, change, null));
        }
        // A person with no names reads the name of the user, which goes with the user.
        RealmData.personNamedByUser(em, realmId, userId).filter(person -> !UserNames.fullName(realm, user).isEmpty())
                .ifPresent(person -> {
                    Versions.countUpPerson(em, realmId, person);
                    changeLog.appendEntry(ChangeLogEntry.ofPropagatedChange(UUID.randomUUID().toString(),
                            Instant.now().truncatedTo(ChronoUnit.MILLIS),
                            new PropagatedChange(DerivedValue.PERSON_NAME, person),
                            ChangeLogEntry.Cause.KEYCLOAK_USER_REMOVED, null, null));
                });
    }
}
