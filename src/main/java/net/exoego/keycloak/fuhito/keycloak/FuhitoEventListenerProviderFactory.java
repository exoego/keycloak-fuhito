package net.exoego.keycloak.fuhito.keycloak;

import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.UserId;
import org.keycloak.Config;
import org.keycloak.connections.jpa.entityprovider.JpaEntityProvider;
import org.keycloak.events.EventListenerProvider;
import org.keycloak.events.EventListenerProviderFactory;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;

/**
 * Listens to the events of every realm, also of a realm that stores no events and lists no event listener.
 */
public class FuhitoEventListenerProviderFactory implements EventListenerProviderFactory {

    /**
     * The provider ID.
     */
    public static final String ID = "fuhito";

    private int lockWaitSeconds = FuhitoJpaEntityProviderFactory.DEFAULT_LOCK_WAIT_SECONDS;

    /**
     * Creates the factory.
     */
    public FuhitoEventListenerProviderFactory() {
    }

    @Override
    public EventListenerProvider create(KeycloakSession session) {
        return new UserUpdateEvents((realmId, userId) -> UserNameChangeHandler.recordNameChange(session,
                new RealmId(realmId), new UserId(userId), lockWaitSeconds));
    }

    @Override
    public boolean isGlobal() {
        return true;
    }

    @Override
    public void init(Config.Scope config) {
    }

    @Override
    public void postInit(KeycloakSessionFactory factory) {
        lockWaitSeconds = ((FuhitoJpaEntityProviderFactory) factory.getProviderFactory(JpaEntityProvider.class,
                FuhitoJpaEntityProviderFactory.ID)).lockWaitSeconds();
    }

    @Override
    public void close() {
    }

    @Override
    public String getId() {
        return ID;
    }
}
