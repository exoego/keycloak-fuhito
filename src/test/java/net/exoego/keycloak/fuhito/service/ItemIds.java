package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.RefItemId;

/**
 * IDs of reference items for the tests.
 */
final class ItemIds {

    private ItemIds() {
    }

    /**
     * Gives the ID of a name. A name always has the same ID.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static RefItemId itemId(String name) {
        return RestoreDocument.idNamed(name, RefItemId::new);
    }
}
