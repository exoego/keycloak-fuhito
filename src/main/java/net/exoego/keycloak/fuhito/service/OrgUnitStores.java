package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * The storage that the operations on org units read and write.
 *
 * @param orgUnits the storage of org units of the realm
 * @param externalIds the storage of the IDs that systems have for the resources of the realm
 * @param assignments the storage of assignments of the realm
 * @param refItems the storage of reference items of the realm
 */
public record OrgUnitStores(OrgUnitStore orgUnits, ExternalIdStore externalIds, AssignmentStore assignments,
        RefItemStore refItems) {
}
