package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OrganizationLinkServiceTest {

    private final MemoryOrgUnitStore store = new MemoryOrgUnitStore();
    private final OrganizationLinkService service =
            new OrganizationLinkService(store, Set.of("org-x", "org-y")::contains);

    @BeforeEach
    void createUnits() {
        store.insertUnit(new OrgUnit("x", "hr", null));
        store.insertUnit(new OrgUnit("y", null, null));
    }

    @Test
    void linksReplacesAndRemovesALink() {
        OrgUnit linked = service.linkOrganization("x", "org-x");

        assertEquals("org-x", linked.keycloakOrganizationId());
        assertEquals("hr", linked.source());
        assertEquals(linked, store.findUnit("x").orElseThrow());
        // The same link again is fine, and a unit can change its organization.
        assertEquals("org-x", service.linkOrganization("x", "org-x").keycloakOrganizationId());
        assertEquals("org-y", service.linkOrganization("x", "org-y").keycloakOrganizationId());
        assertEquals("org-x", service.linkOrganization("y", "org-x").keycloakOrganizationId());

        assertNull(service.unlinkOrganization("x").keycloakOrganizationId());
        assertNull(service.unlinkOrganization("x").keycloakOrganizationId());
        assertEquals("org-y", service.linkOrganization("y", "org-y").keycloakOrganizationId());
    }

    @Test
    void oneOrganizationHasOneOrgUnit() {
        service.linkOrganization("x", "org-x");

        FuhitoException e = assertThrows(FuhitoException.class, () -> service.linkOrganization("y", "org-x"));

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("organization.linked", e.errorCode());
        assertEquals(Map.of("organizationId", "org-x", "orgUnitId", "x"), e.messageParams());
        assertNull(store.findUnit("y").orElseThrow().keycloakOrganizationId());
    }

    @Test
    void rejectsUnknownThings() {
        FuhitoException organization = assertThrows(FuhitoException.class, () -> service.linkOrganization("x", "nope"));
        assertEquals(FuhitoException.Reason.INVALID, organization.failureReason());
        assertEquals("organization.unknown", organization.errorCode());
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.linkOrganization("x", null)).errorCode());
        FuhitoException unit = assertThrows(FuhitoException.class, () -> service.linkOrganization("nope", "org-x"));
        assertEquals(FuhitoException.Reason.NOT_FOUND, unit.failureReason());
        assertEquals("org_unit.not_found", unit.errorCode());
        assertEquals("org_unit.not_found",
                assertThrows(FuhitoException.class, () -> service.unlinkOrganization("nope")).errorCode());
    }
}
