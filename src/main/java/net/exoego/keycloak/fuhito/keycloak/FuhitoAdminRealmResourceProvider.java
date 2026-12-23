package net.exoego.keycloak.fuhito.keycloak;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.jpa.ReadLimit;
import net.exoego.keycloak.fuhito.jpa.RealmData;
import net.exoego.keycloak.fuhito.jpa.RowLocks;
import net.exoego.keycloak.fuhito.jpa.StatementTimeout;
import net.exoego.keycloak.fuhito.jpa.UserRows;
import net.exoego.keycloak.fuhito.rest.FuhitoResource;
import net.exoego.keycloak.fuhito.service.AllowedOrgUnits;
import net.exoego.keycloak.fuhito.store.JobRunStore;
import net.exoego.keycloak.fuhito.store.UserDirectory;
import org.keycloak.connections.jpa.JpaConnectionProvider;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.keycloak.models.UserModel;
import org.keycloak.models.utils.KeycloakModelUtils;
import org.keycloak.services.resources.admin.AdminEventBuilder;
import org.keycloak.services.resources.admin.ext.AdminRealmResourceProvider;
import org.keycloak.services.resources.admin.fgap.AdminPermissionEvaluator;
import org.keycloak.storage.ReadOnlyException;

/**
 * Builds the root resource of the admin REST API for one request.
 */
public class FuhitoAdminRealmResourceProvider implements AdminRealmResourceProvider {

    private final int statementTimeoutSeconds;

    /**
     * Creates the provider.
     *
     * @param statementTimeoutSeconds the number of seconds that one statement of a request may run
     */
    public FuhitoAdminRealmResourceProvider(int statementTimeoutSeconds) {
        this.statementTimeoutSeconds = statementTimeoutSeconds;
    }

    @Override
    public Object getResource(KeycloakSession session, RealmModel realm, AdminPermissionEvaluator auth,
            AdminEventBuilder adminEvent) {
        KeycloakRequestContext.checkLanguage(session);
        // The filter that runs before a body is read asks this context for the role.
        return newResource(session, session, realm, auth, adminEvent,
                context -> session.setAttribute(BodyRoleFilter.CONTEXT, context));
    }

    // The request session knows the request. The other session does the reads and the writes.
    private FuhitoResource newResource(KeycloakSession request, KeycloakSession session, RealmModel realm,
            AdminPermissionEvaluator auth, AdminEventBuilder adminEvent, Consumer<KeycloakRequestContext> made) {
        var entityManager = session.getProvider(JpaConnectionProvider.class).getEntityManager();
        StatementTimeout.limitTransaction(entityManager, statementTimeoutSeconds);
        var organizations = new KeycloakOrganizations(session);
        // With a bad setting, the request context rejects every call before the rule is used.
        BusinessDay.Rule rule = RealmTime.UTC;
        FuhitoException timeSettingsError = null;
        try {
            rule = RealmTime.businessDayRule(realm);
        } catch (FuhitoException e) {
            timeSettingsError = e;
        }
        RealmId realmId = new RealmId(realm.getId());
        var allowedOrgUnits = new ClientOrgUnits(realm, auth);
        Clock dates = rule.dateClock(Clock.systemUTC());
        var context = new KeycloakRequestContext(request, realm, auth, adminEvent, entityManager, timeSettingsError,
                () -> limitReads(entityManager, realmId, allowedOrgUnits.get(), LocalDate.now(dates)));
        made.accept(context);
        return new FuhitoResource(realmId, context, new ClientSources(realm, auth, context),
                allowedOrgUnits, entityManager, rule,
                new UserDirectory() {
                    @Override
                    public boolean userExists(UserId userId) {
                        return session.users().getUserById(realm, userId.value()) != null;
                    }

                    @Override
                    public Optional<UserId> findIdByUsername(String username) {
                        return Optional.ofNullable(session.users().getUserByUsername(realm, username))
                                .map(UserModel::getId).map(UserId::new);
                    }

                    @Override
                    public Optional<String> usernameOf(UserId userId) {
                        return Optional.ofNullable(usernamesOf(List.of(userId)).get(userId));
                    }

                    @Override
                    public Optional<String> displayName(UserId userId) {
                        return Optional.ofNullable(displayNames(List.of(userId)).get(userId));
                    }

                    @Override
                    public Map<UserId, String> usernamesOf(Collection<UserId> userIds) {
                        return readEachUser(userIds, UserRows.Row::username, UserModel::getUsername);
                    }

                    @Override
                    public Map<UserId, String> displayNames(Collection<UserId> userIds) {
                        String order = realm.getAttribute(UserNames.ORDER_ATTRIBUTE);
                        Map<UserId, String> names = readEachUser(userIds,
                                row -> UserNames.fullName(row.firstName(), row.lastName(), order),
                                user -> UserNames.fullName(realm, user));
                        names.values().removeIf(String::isEmpty);
                        return names;
                    }

                    // A user storage provider that imports no users has no rows, and Keycloak reads its users one at
                    // a time only.
                    private Map<UserId, String> readEachUser(Collection<UserId> userIds,
                            Function<UserRows.Row, String> ofRow, Function<UserModel, String> ofUser) {
                        Set<UserId> ids = new HashSet<>(userIds);
                        Map<UserId, String> found = new HashMap<>();
                        UserRows.readByIds(entityManager, realmId, ids)
                                .forEach((id, row) -> found.put(id, ofRow.apply(row)));
                        ids.removeAll(found.keySet());
                        ids.forEach(id -> Optional.ofNullable(session.users().getUserById(realm, id.value()))
                                .ifPresent(user -> found.put(id, ofUser.apply(user))));
                        return found;
                    }

                    @Override
                    public boolean clearName(UserId userId) {
                        UserModel user = session.users().getUserById(realm, userId.value());
                        if (user == null) {
                            return false;
                        }
                        try {
                            user.setFirstName(null);
                            user.setLastName(null);
                        } catch (ReadOnlyException e) {
                            throw FuhitoException.dataConflict("person.keycloak_name_read_only",
                                    Map.of("userId", userId)).causedBy(e);
                        }
                        return true;
                    }
                }, organizations, new KeycloakUserAttributes(session, realm),
                personId -> RealmData.erasePerson(entityManager, realmId, personId,
                        Instant.now().truncatedTo(ChronoUnit.MILLIS)),
                new FuhitoResource.Pieces() {
                    @Override
                    public <T> T runAlone(JobRunStore.Job job, boolean record, Supplier<T> run) {
                        return OneAtATime.outsideTransaction(request, () -> OneAtATime.runJob(
                                session.getKeycloakSessionFactory(), job, realmId, record, run));
                    }

                    @Override
                    public <T> T inNewTransaction(boolean rollBack, Function<FuhitoResource, T> piece) {
                        return KeycloakModelUtils.runJobInTransactionWithResult(session.getKeycloakSessionFactory(),
                                own -> {
                                    RealmModel ownRealm = own.realms().getRealm(realm.getId());
                                    if (ownRealm == null) {
                                        throw RowLocks.realmNotFound(realmId);
                                    }
                                    own.getContext().setRealm(ownRealm);
                                    T result = piece.apply(newResource(request, own, ownRealm, auth,
                                            new AdminEventBuilder(ownRealm, auth.adminAuth(), own,
                                                    request.getContext().getConnection()), context -> { }));
                                    if (rollBack) {
                                        own.getTransactionManager().setRollbackOnly();
                                    }
                                    return result;
                                });
                    }
                });
    }

    private static void limitReads(EntityManager entityManager, RealmId realmId, AllowedOrgUnits allowed,
            LocalDate today) {
        if (!allowed.everywhere() && (allowed.orgUnitIds().isEmpty()
                || !ReadLimit.limitTransaction(entityManager, realmId, allowed.orgUnitIds(), today))) {
            throw allowed.notAllowed("*");
        }
    }

    @Override
    public void close() {
    }
}
