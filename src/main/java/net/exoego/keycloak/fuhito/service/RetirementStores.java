package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.PersonStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;
import net.exoego.keycloak.fuhito.store.UnitRoleStore;

/**
 * The storage that the retirement of a user reads and writes.
 *
 * @param periodsOfService the storage of periods of service of the realm
 * @param assignments the storage of assignments of the realm
 * @param reportingLines the storage of reporting lines of the realm
 * @param people the storage of people of the realm
 * @param unitRoles the storage of roles over org units of the realm
 * @param externalIds the storage of the IDs of other systems of the realm
 */
public record RetirementStores(PeriodOfServiceStore periodsOfService, AssignmentStore assignments,
        ReportingLineStore reportingLines, PersonStore people, UnitRoleStore unitRoles, ExternalIdStore externalIds) {
}
