package net.exoego.keycloak.fuhito.keycloak;

import java.util.Optional;

import net.exoego.keycloak.fuhito.store.OrganizationDirectory;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.OrganizationModel;
import org.keycloak.organization.OrganizationProvider;

/**
 * The only class that calls the Organizations API of Keycloak. That API changes between minor versions.
 * It only reads. The extension never changes an organization, its groups, or its members.
 */
final class KeycloakOrganizations implements OrganizationDirectory {

    private final KeycloakSession session;

    KeycloakOrganizations(KeycloakSession session) {
        this.session = session;
    }

    @Override
    public boolean exists(String organizationId) {
        return enabledProvider().map(provider -> provider.getById(organizationId)).isPresent();
    }

    @Override
    public Optional<String> aliasOf(String organizationId) {
        return enabledProvider().map(provider -> provider.getById(organizationId)).map(OrganizationModel::getAlias);
    }

    @Override
    public Optional<String> idOfAlias(String alias) {
        return enabledProvider().map(provider -> provider.getByAlias(alias)).map(OrganizationModel::getId);
    }

    // There is no provider when the server runs with the organization feature off.
    private Optional<OrganizationProvider> enabledProvider() {
        return Optional.ofNullable(session.getProvider(OrganizationProvider.class))
                .filter(OrganizationProvider::isEnabled);
    }
}
