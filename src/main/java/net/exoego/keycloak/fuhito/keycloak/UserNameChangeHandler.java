package net.exoego.keycloak.fuhito.keycloak;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.ChangeLogEntry;
import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.jpa.JpaChangeLogStore;
import net.exoego.keycloak.fuhito.jpa.RealmData;
import net.exoego.keycloak.fuhito.jpa.RowLocks;
import net.exoego.keycloak.fuhito.jpa.Versions;
import org.jboss.logging.Logger;
import org.keycloak.connections.jpa.JpaConnectionProvider;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;
import org.keycloak.models.RealmModel;
import org.keycloak.models.utils.KeycloakModelUtils;

/**
 * Gives a new version and a propagated change to the person of a user whose name Keycloak changed, when the read of
 * the person gives that name.
 */
final class UserNameChangeHandler {

    private static final Logger LOG = Logger.getLogger(UserNameChangeHandler.class);

    private UserNameChangeHandler() {
    }

    static void recordNameChange(KeycloakSession session, RealmId realmId, UserId userId, int lockWaitSeconds) {
        EntityManager em = session.getProvider(JpaConnectionProvider.class).getEntityManager();
        Optional<String> person = RealmData.personNamedByUser(em, realmId, userId);
        if (person.isEmpty()) {
            return;
        }
        RealmLock.shareLock(em, realmId, lockWaitSeconds);
        RowLocks.lockRows(em, realmId, Map.of("people", List.of(person.get())));
        RealmModel realm = session.realms().getRealm(realmId.value());
        // A write of the API may have given the person names before the lock.
        if (person.equals(RealmData.personNamedByUser(em, realmId, userId))
                && !committedName(session.getKeycloakSessionFactory(), realmId, userId)
                        .equals(Optional.of(UserNames.fullName(realm,
                                session.users().getUserById(realm, userId.value()))))) {
            Versions.countUpPerson(em, realmId, person.get());
            new JpaChangeLogStore(em, realmId).appendEntry(ChangeLogEntry.ofPropagatedChange(
                    UUID.randomUUID().toString(), Instant.now().truncatedTo(ChronoUnit.MILLIS),
                    new PropagatedChange(DerivedValue.PERSON_NAME, person.get()),
                    ChangeLogEntry.Cause.KEYCLOAK_USER_NAME_CHANGED, null, null));
        }
    }

    // No event has the name from before the change. Another transaction still reads it, until this one commits.
    // The lock of the person keeps a second change of the user waiting until then.
    // Keycloak hides the error of a listener and commits the change. So a read that fails must not stop the listener.
    private static Optional<String> committedName(KeycloakSessionFactory factory, RealmId realmId, UserId userId) {
        try {
            return Optional.of(KeycloakModelUtils.runJobInTransactionWithResult(factory, own -> {
                RealmModel realm = own.realms().getRealm(realmId.value());
                own.getContext().setRealm(realm);
                return UserNames.fullName(realm, own.users().getUserById(realm, userId.value()));
            }));
        } catch (RuntimeException e) {
            LOG.warnf(e, "In the realm with the ID %s, the extension could not read the name that the user with the "
                    + "ID %s had before an update. It records a change of the name, also when the name is the same.",
                    realmId, userId);
            return Optional.empty();
        }
    }
}
