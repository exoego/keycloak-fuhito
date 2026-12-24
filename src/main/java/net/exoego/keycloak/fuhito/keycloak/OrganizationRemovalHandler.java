package net.exoego.keycloak.fuhito.keycloak;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.ChangeLogEntry;
import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.jpa.JpaChangeLogStore;
import net.exoego.keycloak.fuhito.jpa.RealmData;

/**
 * Takes the link to an organization that Keycloak removes away from the org unit that has it. The unit gets a new
 * version and a propagated change.
 */
final class OrganizationRemovalHandler {

    private OrganizationRemovalHandler() {
    }

    static void unlinkOrganization(EntityManager em, RealmId realmId, OrganizationId organizationId,
            int lockWaitSeconds) {
        RealmLock.shareLock(em, realmId, lockWaitSeconds);
        List<String> unitIds = RealmData.unlinkOrganization(em, realmId, organizationId);
        if (!unitIds.isEmpty()) {
            Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
            new JpaChangeLogStore(em, realmId).appendAll(unitIds.stream()
                    .map(unitId -> ChangeLogEntry.ofPropagatedChange(UUID.randomUUID().toString(), now,
                            new PropagatedChange(DerivedValue.KEYCLOAK_ORGANIZATION_ID, unitId),
                            ChangeLogEntry.Cause.KEYCLOAK_ORGANIZATION_REMOVED, null, null))
                    .toList());
        }
    }
}
