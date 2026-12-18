package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.RefItemId;

/**
 * IDs of names for the tests. A name always has the same ID.
 */
final class TestIds {

    private TestIds() {
    }

    /**
     * Gives the ID of a reference item of a name.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static RefItemId itemId(String name) {
        return RestoreDocument.idNamed(name, RefItemId::new);
    }

    /**
     * Gives the ID of a hierarchy of a name.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static HierarchyId hierarchyId(String name) {
        return RestoreDocument.idNamed(name, HierarchyId::new);
    }

    /**
     * Gives the ID of an org unit of a name.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static OrgUnitId unitId(String name) {
        return RestoreDocument.idNamed(name, OrgUnitId::new);
    }
}
