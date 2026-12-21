package net.exoego.keycloak.fuhito.domain;

import java.time.ZoneId;

/**
 * The identity of a node in the organization tree. It stays the same when the name, the code, or the parent
 * changes.
 *
 * @param id the ID
 * @param source the name of the system that made the unit, or null. Its IDs in each system are stored apart.
 * @param keycloakOrganizationId the ID of the linked Keycloak organization, or null
 * @param timeZone the time zone of this unit and the units below it, or null to use the one from above
 * @param dayStart the time of day when the date changes for this unit and the units below it, as {@code HH:mm},
 *        or null to use the one from above
 * @param version the number that each write of the resource counts up. A new resource has 1.
 */
public record OrgUnit(OrgUnitId id, SourceSystem source, OrganizationId keycloakOrganizationId,
        ZoneId timeZone, String dayStart, long version) {

    /**
     * Creates a new unit with no time settings of its own.
     *
     * @param id the ID
     * @param source the name of the system that made the unit, or null
     * @param keycloakOrganizationId the ID of the linked Keycloak organization, or null
     */
    public OrgUnit(OrgUnitId id, SourceSystem source, OrganizationId keycloakOrganizationId) {
        this(id, source, keycloakOrganizationId, null, null, 1);
    }
}
