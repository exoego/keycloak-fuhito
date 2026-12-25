package net.exoego.keycloak.fuhito.domain;

/**
 * The org units that a list of members of an org unit is of. That is the unit, or the unit and every unit below it.
 *
 * @param hierarchyId the ID of the hierarchy that says what is below the unit
 * @param orgUnitId the ID of the org unit
 * @param includeDescendants true to also take every unit below
 */
public record MemberUnits(HierarchyId hierarchyId, OrgUnitId orgUnitId, boolean includeDescendants) {
}
