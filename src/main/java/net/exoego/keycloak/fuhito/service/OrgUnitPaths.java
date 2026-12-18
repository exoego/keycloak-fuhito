package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PlacedOrgUnit;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * Reads the way from a root down to one org unit, without the rest of the tree.
 */
final class OrgUnitPaths {

    private OrgUnitPaths() {
    }

    /**
     * Lists the units from the root down to an org unit on a date.
     *
     * @param store the storage of org units of the realm
     * @param refItems the storage of reference items of the realm
     * @param hierarchyId the ID of the hierarchy
     * @param id the ID of the unit
     * @param date the date
     * @return the path, with the root first and the unit last
     * @throws FuhitoException when the unit does not exist on the date
     */
    static List<OrgUnitState> pathOn(OrgUnitStore store, RefItemStore refItems, HierarchyId hierarchyId, OrgUnitId id,
            LocalDate date) {
        return pathsOn(store, refItems, hierarchyId, List.of(id), date).get(id);
    }

    /**
     * Lists the units from the root down to each of some org units on a date, with one read of the store and one
     * of the unit types.
     *
     * @param store the storage of org units of the realm
     * @param refItems the storage of reference items of the realm
     * @param hierarchyId the ID of the hierarchy
     * @param ids the IDs of the units
     * @param date the date
     * @return the path of each unit, with the root first and the unit last
     * @throws FuhitoException when a unit does not exist on the date
     */
    static Map<OrgUnitId, List<OrgUnitState>> pathsOn(OrgUnitStore store, RefItemStore refItems,
            HierarchyId hierarchyId, Collection<OrgUnitId> ids, LocalDate date) {
        Map<OrgUnitId, List<PlacedOrgUnit>> paths = store.treeStore().pathsOn(hierarchyId, ids, date);
        for (OrgUnitId id : ids) {
            if (!paths.containsKey(id)) {
                throw FuhitoException.notFound("org_unit.not_valid_on", Map.of("id", id, "date", date.toString()));
            }
        }
        Function<RefItemId, RefItem> unitType = unitTypes(paths.values().stream().flatMap(List::stream), refItems);
        Map<OrgUnitId, List<OrgUnitState>> result = new HashMap<>();
        ids.forEach(id -> result.put(id, toStates(paths.get(id), unitType)));
        return result;
    }

    /**
     * Gives each unit its unit type, with one read of the unit types.
     *
     * @param placed the units
     * @param refItems the storage of reference items of the realm
     * @return the units as states, in the same order
     */
    static List<OrgUnitState> toStates(List<PlacedOrgUnit> placed, RefItemStore refItems) {
        return toStates(placed, unitTypes(placed.stream(), refItems));
    }

    private static List<OrgUnitState> toStates(List<PlacedOrgUnit> placed, Function<RefItemId, RefItem> unitType) {
        return placed.stream()
                .map(row -> OrgUnitState.ofDefaultHierarchy(row.unit(), row.version(),
                        unitType.apply(row.version().unitTypeId()), row.parentId()))
                .toList();
    }

    private static Function<RefItemId, RefItem> unitTypes(Stream<PlacedOrgUnit> placed, RefItemStore refItems) {
        return RefItemLookup.itemLookup(refItems, placed.map(row -> row.version().unitTypeId()));
    }
}
