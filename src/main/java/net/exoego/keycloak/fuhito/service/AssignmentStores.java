package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;

/**
 * The storage that the operations on assignments read and write.
 *
 * @param assignments the storage of assignments of the realm
 * @param externalIds the storage of the IDs that systems have for the resources of the realm
 * @param periodsOfService the storage of periods of service of the realm
 * @param orgUnits the storage of org units of the realm
 * @param refItems the storage of reference items of the realm
 * @param reportingLines the storage of reporting lines of the realm
 */
public record AssignmentStores(AssignmentStore assignments, ExternalIdStore externalIds,
        PeriodOfServiceStore periodsOfService, OrgUnitStore orgUnits, RefItemStore refItems,
        ReportingLineStore reportingLines) {
}
