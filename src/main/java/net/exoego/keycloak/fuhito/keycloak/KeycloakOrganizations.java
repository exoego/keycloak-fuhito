package net.exoego.keycloak.fuhito.keycloak;

import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.store.OrganizationDirectory;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.ModelException;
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
    public boolean organizationExists(OrganizationId organizationId) {
        return enabledProvider().flatMap(provider -> findOrganization(provider, organizationId)).isPresent();
    }

    @Override
    public Optional<String> aliasOf(OrganizationId organizationId) {
        return enabledProvider().flatMap(provider -> findOrganization(provider, organizationId))
                .map(OrganizationModel::getAlias);
    }

    /**
     * Finds an organization of the realm of a provider.
     *
     * @param provider the provider of the realm
     * @param organizationId the ID of the organization
     * @return the organization, or empty when the realm has none with the ID
     */
    static Optional<OrganizationModel> findOrganization(OrganizationProvider provider, OrganizationId organizationId) {
        try {
            return Optional.ofNullable(provider.getById(organizationId.value()));
        } catch (ModelException e) {
            // Keycloak throws for an organization of another realm. A caller must not tell it from no organization.
            return Optional.empty();
        }
    }

    @Override
    public Optional<OrganizationId> idOfAlias(String alias) {
        return enabledProvider().map(provider -> provider.getByAlias(alias)).map(OrganizationModel::getId)
                .map(OrganizationId::new);
    }

    // There is no provider when the server runs with the organization feature off.
    private Optional<OrganizationProvider> enabledProvider() {
        return Optional.ofNullable(session.getProvider(OrganizationProvider.class))
                .filter(OrganizationProvider::isEnabled);
    }
}
