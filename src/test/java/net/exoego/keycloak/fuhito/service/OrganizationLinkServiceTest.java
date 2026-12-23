package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.sourceSystem;
import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OrganizationLinkServiceTest {

    private static final OrganizationId ORG_X = new OrganizationId("org-x");
    private static final OrganizationId ORG_Y = new OrganizationId("org-y");

    private final MemoryOrgUnitStore store = new MemoryOrgUnitStore();
    private final OrganizationLinkService service = new OrganizationLinkService(store, Set.of(ORG_X, ORG_Y)::contains,
            OrgUnitAccess.ANY);

    @BeforeEach
    void createUnits() {
        store.insertUnit(new OrgUnit(unitId("x"), sourceSystem("hr"), null));
        store.insertUnit(new OrgUnit(unitId("y"), null, null));
    }

    @Test
    void linksReplacesAndRemovesALink() {
        OrgUnit linked = service.linkOrganization(unitId("x"), ORG_X);

        assertEquals(ORG_X, linked.keycloakOrganizationId());
        assertEquals(sourceSystem("hr"), linked.source());
        assertEquals(linked, store.findUnit(unitId("x")).orElseThrow());
        // The same link again is fine, and a unit can change its organization.
        assertEquals(ORG_X, service.linkOrganization(unitId("x"), ORG_X).keycloakOrganizationId());
        assertEquals(ORG_Y, service.linkOrganization(unitId("x"), ORG_Y).keycloakOrganizationId());
        assertEquals(ORG_X, service.linkOrganization(unitId("y"), ORG_X).keycloakOrganizationId());

        assertNull(service.unlinkOrganization(unitId("x")).keycloakOrganizationId());
        assertNull(service.unlinkOrganization(unitId("x")).keycloakOrganizationId());
        assertEquals(ORG_Y, service.linkOrganization(unitId("y"), ORG_Y).keycloakOrganizationId());
    }

    @Test
    void oneOrganizationHasOneOrgUnit() {
        service.linkOrganization(unitId("x"), ORG_X);

        FuhitoException e = assertThrows(FuhitoException.class, () -> service.linkOrganization(unitId("y"), ORG_X));

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("organization.linked", e.errorCode());
        assertEquals(Map.of("organizationId", "org-x", "orgUnitId", unitId("x").value()), e.messageParams());
        assertNull(store.findUnit(unitId("y")).orElseThrow().keycloakOrganizationId());
    }

    @Test
    void rejectsUnknownThings() {
        FuhitoException organization = assertThrows(FuhitoException.class,
                () -> service.linkOrganization(unitId("x"), new OrganizationId("nope")));
        assertEquals(FuhitoException.Reason.INVALID, organization.failureReason());
        assertEquals("organization.unknown", organization.errorCode());
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.linkOrganization(unitId("x"), null)).errorCode());
        FuhitoException unit = assertThrows(FuhitoException.class,
                () -> service.linkOrganization(unitId("nope"), ORG_X));
        assertEquals(FuhitoException.Reason.NOT_FOUND, unit.failureReason());
        assertEquals("org_unit.not_found", unit.errorCode());
        assertEquals("org_unit.not_found",
                assertThrows(FuhitoException.class, () -> service.unlinkOrganization(unitId("nope"))).errorCode());
    }
}
