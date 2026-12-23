package net.exoego.keycloak.userstore;

import org.keycloak.component.ComponentModel;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.keycloak.models.SubjectCredentialManager;
import org.keycloak.models.UserModel;
import org.keycloak.storage.StorageId;
import org.keycloak.storage.UserStorageProvider;
import org.keycloak.storage.UserStorageProviderFactory;
import org.keycloak.storage.adapter.AbstractUserAdapter;
import org.keycloak.storage.user.UserLookupProvider;

/**
 * A user storage provider that imports no users, so its one user has no row in the tables of Keycloak. It runs inside
 * Keycloak. It is not in the package of the extension, so that the coverage does not count it.
 */
public final class UsersWithNoRow implements UserStorageProviderFactory<UsersWithNoRow.Store> {

    /** The ID of the provider. */
    public static final String PROVIDER_ID = "users-with-no-row";

    /** The username of the only user. */
    public static final String ONLY_USER = "outsider";

    @Override
    public String getId() {
        return PROVIDER_ID;
    }

    @Override
    public Store create(KeycloakSession session, ComponentModel model) {
        return new Store(session, model);
    }

    /**
     * Reads the only user.
     *
     * @param session the session of the request
     * @param model the settings of the provider in the realm
     */
    public record Store(KeycloakSession session, ComponentModel model)
            implements UserStorageProvider, UserLookupProvider {

        @Override
        public UserModel getUserById(RealmModel realm, String id) {
            return getUserByUsername(realm, StorageId.externalId(id));
        }

        @Override
        public UserModel getUserByUsername(RealmModel realm, String username) {
            return ONLY_USER.equals(username) ? new Outsider(session, realm, model) : null;
        }

        @Override
        public UserModel getUserByEmail(RealmModel realm, String email) {
            return null;
        }

        @Override
        public void close() {
        }
    }

    private static final class Outsider extends AbstractUserAdapter {

        private Outsider(KeycloakSession session, RealmModel realm, ComponentModel model) {
            super(session, realm, model);
        }

        @Override
        public String getUsername() {
            return ONLY_USER;
        }

        @Override
        public String getFirstName() {
            return "Jiro";
        }

        @Override
        public String getLastName() {
            return "Sato";
        }

        @Override
        public SubjectCredentialManager credentialManager() {
            throw new UnsupportedOperationException("The tests do not log in as this user.");
        }
    }
}
