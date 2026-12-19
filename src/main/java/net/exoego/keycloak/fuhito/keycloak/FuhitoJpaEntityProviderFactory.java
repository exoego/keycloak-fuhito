package net.exoego.keycloak.fuhito.keycloak;

import java.util.List;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.jpa.JpaHierarchyStore;
import net.exoego.keycloak.fuhito.jpa.RealmData;
import net.exoego.keycloak.fuhito.jpa.RowLocks;
import org.keycloak.Config;
import org.keycloak.connections.jpa.JpaConnectionProvider;
import org.keycloak.connections.jpa.entityprovider.JpaEntityProvider;
import org.keycloak.connections.jpa.entityprovider.JpaEntityProviderFactory;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;
import org.keycloak.models.OrganizationModel;
import org.keycloak.models.RealmModel;
import org.keycloak.models.UserModel;
import org.keycloak.models.utils.KeycloakModelUtils;
import org.keycloak.models.utils.PostMigrationEvent;
import org.keycloak.provider.ProviderConfigProperty;
import org.keycloak.provider.ProviderConfigurationBuilder;

/**
 * Registers the JPA entities and the Liquibase changelog of this extension.
 */
public class FuhitoJpaEntityProviderFactory implements JpaEntityProviderFactory {

    /**
     * The provider ID. Keycloak also uses it in the name of the Liquibase changelog table.
     */
    public static final String ID = "fuhito";

    static final String LOCK_WAIT_OPTION = "lock-wait";

    static final int DEFAULT_LOCK_WAIT_SECONDS = 5;

    // PostgreSQL takes the wait in milliseconds as an int.
    private static final int MAX_LOCK_WAIT_SECONDS = Integer.MAX_VALUE / 1000;

    private int lockWaitSeconds = DEFAULT_LOCK_WAIT_SECONDS;

    /**
     * Creates the factory.
     */
    public FuhitoJpaEntityProviderFactory() {
    }

    @Override
    public JpaEntityProvider create(KeycloakSession session) {
        return new FuhitoJpaEntityProvider();
    }

    @Override
    public void init(Config.Scope config) {
        lockWaitSeconds = config.getInt(LOCK_WAIT_OPTION, DEFAULT_LOCK_WAIT_SECONDS);
        if (lockWaitSeconds < 1 || lockWaitSeconds > MAX_LOCK_WAIT_SECONDS) {
            throw new IllegalArgumentException("The option " + LOCK_WAIT_OPTION + " must be a number of seconds from"
                    + " 1 to " + MAX_LOCK_WAIT_SECONDS + ", not " + lockWaitSeconds + ".");
        }
    }

    /**
     * Returns how long a change in Keycloak waits for the lock of a realm.
     *
     * @return the number of seconds
     */
    int lockWaitSeconds() {
        return lockWaitSeconds;
    }

    @Override
    public List<ProviderConfigProperty> getConfigMetadata() {
        return ProviderConfigurationBuilder.create()
                .property()
                .name(LOCK_WAIT_OPTION)
                .type(ProviderConfigProperty.INTEGER_TYPE)
                .helpText("The number of seconds that a change in Keycloak waits for a bulk write of the extension"
                        + " that holds the realm, such as an import. The changes are the removal of a user, the"
                        + " removal of an organization, and a change of the name of a user. A change that waits"
                        + " longer fails. A shorter lock_timeout of the database stays as it is.")
                .defaultValue(DEFAULT_LOCK_WAIT_SECONDS)
                .add()
                .build();
    }

    @Override
    public void postInit(KeycloakSessionFactory factory) {
        // Each event runs in the transaction of the change in Keycloak, so both happen or neither does.
        factory.register(event -> {
            switch (event) {
                // Realms from before the extension, or from before its roles, get the roles at the start.
                case PostMigrationEvent migrated -> KeycloakModelUtils.runJobInTransaction(factory, session -> {
                    session.realms().getRealmsStream().forEach(FuhitoRoles::addTo);
                    FuhitoRoles.warnOfOtherComposites(session, entityManager(session));
                });
                // A realm has its row for writes and its default hierarchy from its start, so two first requests
                // never both make them.
                case RealmModel.RealmPostCreateEvent created -> {
                    EntityManager em = entityManager(created.getKeycloakSession());
                    RealmId realmId = new RealmId(created.getCreatedRealm().getId());
                    RowLocks.lockRealm(em, realmId, false);
                    new JpaHierarchyStore(em, realmId).defaultId();
                    FuhitoRoles.addTo(created.getCreatedRealm());
                }
                case RealmModel.RealmRemovedEvent removed ->
                        RealmData.deleteAllRows(entityManager(removed.getKeycloakSession()),
                                new RealmId(removed.getRealm().getId()));
                case UserModel.UserRemovedEvent removed ->
                        UserRemovalHandler.retireUser(entityManager(removed.getKeycloakSession()), removed.getRealm(),
                                removed.getUser(), lockWaitSeconds);
                // Keycloak sends it only when the value changes, also for a write that records no admin event.
                case RealmModel.RealmAttributeUpdateEvent updated
                        when UserNames.ORDER_ATTRIBUTE.equals(updated.getAttributeName()) ->
                        NameOrderChangeHandler.recordOrderChange(updated.getKeycloakSession(),
                                new RealmId(updated.getRealm().getId()), updated.getAttributeValue());
                case OrganizationModel.OrganizationRemovedEvent removed -> {
                    KeycloakSession session = removed.getKeycloakSession();
                    OrganizationRemovalHandler.unlinkOrganization(entityManager(session),
                            new RealmId(session.getContext().getRealm().getId()),
                            new OrganizationId(removed.getOrganization().getId()),
                            lockWaitSeconds);
                }
                default -> { }
            }
        });
    }

    private static EntityManager entityManager(KeycloakSession session) {
        return session.getProvider(JpaConnectionProvider.class).getEntityManager();
    }

    @Override
    public void close() {
    }

    @Override
    public String getId() {
        return ID;
    }
}
