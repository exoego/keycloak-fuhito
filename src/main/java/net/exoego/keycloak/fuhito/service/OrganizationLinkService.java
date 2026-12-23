package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.OrganizationDirectory;

/**
 * Links org units to Keycloak organizations.
 * The link says that an org unit, for example a hospital, stands for a Keycloak organization.
 */
public class OrganizationLinkService {

    private final OrgUnitStore orgUnits;
    private final OrganizationDirectory organizations;
    private final OrgUnitAccess access;

    /**
     * Creates the service.
     *
     * @param orgUnits the storage of org units of the realm
     * @param organizations the Keycloak organizations of the realm
     * @param access tells whether the caller may write for an org unit
     */
    public OrganizationLinkService(OrgUnitStore orgUnits, OrganizationDirectory organizations,
            OrgUnitAccess access) {
        this.orgUnits = orgUnits;
        this.organizations = organizations;
        this.access = access;
    }

    /**
     * Links an org unit to a Keycloak organization. A link that the unit has already is replaced.
     *
     * @param orgUnitId the ID of the org unit
     * @param organizationId the ID of the Keycloak organization
     * @return the org unit with the link
     * @throws FuhitoException when the unit or the organization does not exist, or another unit has the
     *         organization
     */
    public OrgUnit linkOrganization(OrgUnitId orgUnitId, OrganizationId organizationId) {
        Checks.requiredValue("organizationId", organizationId);
        OrgUnit unit = requireUnit(orgUnitId);
        access.requireResource(orgUnitId);
        if (!organizations.organizationExists(organizationId)) {
            throw FuhitoException.invalidValue("organization.unknown", Map.of("organizationId", organizationId));
        }
        orgUnits.findUnitByOrganizationId(organizationId)
                .filter(other -> !other.id().equals(orgUnitId))
                .ifPresent(other -> {
                    throw FuhitoException.dataConflict("organization.linked",
                            Map.of("organizationId", organizationId, "orgUnitId", other.id()));
                });
        return storeLink(unit, organizationId);
    }

    /**
     * Removes the link of an org unit to a Keycloak organization. A unit with no link stays as it is.
     *
     * @param orgUnitId the ID of the org unit
     * @return the org unit with no link
     * @throws FuhitoException when the unit does not exist
     */
    public OrgUnit unlinkOrganization(OrgUnitId orgUnitId) {
        OrgUnit unit = requireUnit(orgUnitId);
        access.requireResource(orgUnitId);
        return storeLink(unit, null);
    }

    /**
     * Returns the Keycloak organization that an org unit is linked to.
     *
     * @param orgUnitId the ID of the org unit
     * @return the ID of the organization, or empty for none
     * @throws FuhitoException when the unit does not exist
     */
    public Optional<OrganizationId> organizationOf(OrgUnitId orgUnitId) {
        return Optional.ofNullable(requireUnit(orgUnitId).keycloakOrganizationId());
    }

    private OrgUnit requireUnit(OrgUnitId orgUnitId) {
        return orgUnits.findUnit(orgUnitId)
                .orElseThrow(() -> FuhitoException.notFound("org_unit.not_found", Map.of("id", orgUnitId)));
    }

    private OrgUnit storeLink(OrgUnit unit, OrganizationId organizationId) {
        orgUnits.updateUnit(new OrgUnit(unit.id(), unit.source(), organizationId, unit.timeZone(), unit.dayStart(),
                unit.version()));
        return requireUnit(unit.id());
    }
}
