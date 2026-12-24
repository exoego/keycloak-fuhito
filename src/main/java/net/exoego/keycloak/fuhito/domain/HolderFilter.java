package net.exoego.keycloak.fuhito.domain;

import java.time.LocalDate;

/**
 * Which roles over an org unit a read takes.
 *
 * @param hierarchyId the ID of the default hierarchy
 * @param orgUnitId the ID of the org unit
 * @param roleId the ID of the role to keep, or null for every role
 * @param nearest true to keep, for each role, only the holders of the nearest unit
 * @param date the date
 */
public record HolderFilter(HierarchyId hierarchyId, OrgUnitId orgUnitId, RefItemId roleId, boolean nearest,
        LocalDate date) {
}
