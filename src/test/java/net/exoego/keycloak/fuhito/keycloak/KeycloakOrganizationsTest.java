package net.exoego.keycloak.fuhito.keycloak;

import java.lang.reflect.Proxy;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.OrganizationId;
import org.junit.jupiter.api.Test;
import org.keycloak.models.KeycloakSession;
import org.keycloak.organization.OrganizationProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class KeycloakOrganizationsTest {

    private static final OrganizationId ORG_1 = new OrganizationId("org-1");

    private static KeycloakSession sessionWith(OrganizationProvider provider) {
        return (KeycloakSession) Proxy.newProxyInstance(KeycloakOrganizationsTest.class.getClassLoader(),
                new Class<?>[] {KeycloakSession.class}, (proxy, method, args) -> {
                    assertEquals("getProvider", method.getName());
                    assertEquals(OrganizationProvider.class, args[0]);
                    return provider;
                });
    }

    private static OrganizationProvider turnedOff() {
        return (OrganizationProvider) Proxy.newProxyInstance(KeycloakOrganizationsTest.class.getClassLoader(),
                new Class<?>[] {OrganizationProvider.class}, (proxy, method, args) -> {
                    assertEquals("isEnabled", method.getName());
                    return false;
                });
    }

    @Test
    void thereAreNoOrganizationsWhenTheServerRunsWithoutTheFeature() {
        var organizations = new KeycloakOrganizations(sessionWith(null));

        assertFalse(organizations.organizationExists(ORG_1));
        assertEquals(Optional.empty(), organizations.aliasOf(ORG_1));
        assertEquals(Optional.empty(), organizations.idOfAlias("hospital"));
    }

    @Test
    void thereAreNoOrganizationsWhenTheRealmTurnedThemOff() {
        var organizations = new KeycloakOrganizations(sessionWith(turnedOff()));

        assertFalse(organizations.organizationExists(ORG_1));
        assertEquals(Optional.empty(), organizations.aliasOf(ORG_1));
        assertEquals(Optional.empty(), organizations.idOfAlias("hospital"));
    }
}
