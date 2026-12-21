package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.List;

/**
 * Reads every org unit of a date for a test, root by root. The API has no read of the whole tree.
 */
final class Trees {

    private Trees() {
    }

    static List<OrgUnitState> allUnits(OrgUnitService service, LocalDate asOf, String hierarchy) {
        Page page = Page.ofRequest(null, 1000);
        OrgUnitReadService reads = service.readService();
        return reads.listOrgUnits(new OrgUnitQuery(null, null, null, null, null, null, true,
                TestIds.hierarchyCode(hierarchy), asOf), page, null)
                .stream()
                .flatMap(root -> reads.listSubtree(root.unit().id(), asOf, TestIds.hierarchyCode(hierarchy), null,
                page).stream())
                .toList();
    }
}
