package net.exoego.keycloak.fuhito.service;

import java.util.List;

/**
 * Reads every org unit of a date for a test, root by root. The API has no read of the whole tree.
 */
final class Trees {

    private Trees() {
    }

    static List<OrgUnitState> allUnits(OrgUnitService service, String asOf, String hierarchy) {
        Page page = Page.ofRequest(null, 1000);
        return service.listOrgUnits(new OrgUnitService.OrgUnitQuery(null, null, null, null, null, null, true, hierarchy,
                asOf), page, null)
                .stream()
                .flatMap(root -> service.listSubtree(root.unit().id(), asOf, hierarchy, null, page).stream())
                .toList();
    }
}
