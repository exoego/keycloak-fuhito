package net.exoego.keycloak.fuhito.keycloak;

import jakarta.persistence.EntityManager;
import jakarta.ws.rs.ServiceUnavailableException;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.jpa.RowLocks;

/**
 * The lock of a realm for a change that Keycloak makes, such as the removal of a user. Such a change must not wait
 * long for a bulk write, because it holds a connection of the pool that all realms share.
 */
final class RealmLock {

    private RealmLock() {
    }

    /**
     * Shares the lock of the realm, or fails the request of Keycloak with the status 503.
     *
     * @param em the entity manager of the transaction
     * @param realmId the ID of the realm
     * @param waitSeconds the longest wait in seconds
     */
    static void shareLock(EntityManager em, RealmId realmId, int waitSeconds) {
        if (!RowLocks.lockRealmWithin(em, realmId, waitSeconds)) {
            throw new ServiceUnavailableException("A bulk write of the extension held the realm with the ID "
                    + realmId + " for more than " + waitSeconds + " seconds. The change in Keycloak was not made."
                    + " Send it again later.");
        }
    }
}
