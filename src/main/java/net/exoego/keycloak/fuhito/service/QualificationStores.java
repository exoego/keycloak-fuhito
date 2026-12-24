package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.PersonStore;
import net.exoego.keycloak.fuhito.store.QualificationStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * The storage that the operations on qualifications read and write.
 *
 * @param qualifications the storage of qualifications of the realm
 * @param externalIds the storage of the IDs that systems have for the resources of the realm
 * @param refItems the storage of reference items of the realm
 * @param people the storage of people of the realm
 */
public record QualificationStores(QualificationStore qualifications, ExternalIdStore externalIds, RefItemStore refItems,
        PersonStore people) {
}
