package net.exoego.keycloak.fuhito.store;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.PlacedOrgUnit;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.UnitDefaults;

/**
 * Reads of the tree of the org units of one realm. They follow the links between the units. These are the lists
 * of the units below a unit, the searches, and the walks from a unit up to its root.
 */
public interface OrgUnitTreeStore {

    /**
     * Lists a page of a unit and everything below it on a date, each parent before its children.
     * Siblings follow the display order, then the primary phonetic name, then the primary name, then the ID.
     *
     * @param hierarchyId the ID of the hierarchy
     * @param rootId the ID of the unit to start from
     * @param lateral true for lateral units only, false for line units only, or null for both
     * @param date the date
     * @param first the number of units to skip
     * @param max the largest number of units to return
     * @return the units of the page
     */
    List<PlacedOrgUnit> treeOn(HierarchyId hierarchyId, OrgUnitId rootId, Boolean lateral, LocalDate date, int first,
            int max);

    /**
     * Counts the units that {@link #treeOn} lists on all pages together.
     *
     * @param hierarchyId the ID of the hierarchy
     * @param rootId the ID of the unit to start from
     * @param lateral true for lateral units only, false for line units only, or null for both
     * @param date the date
     * @return the number of units
     */
    long countTreeOn(HierarchyId hierarchyId, OrgUnitId rootId, Boolean lateral, LocalDate date);

    /**
     * Lists a page of the direct children of a unit on a date, in the order of siblings.
     *
     * @param hierarchyId the ID of the hierarchy
     * @param parentId the ID of the parent
     * @param lateral true for lateral units only, false for line units only, or null for both
     * @param date the date
     * @param first the number of units to skip
     * @param max the largest number of units to return
     * @return the units of the page
     */
    List<PlacedOrgUnit> childrenOn(HierarchyId hierarchyId, OrgUnitId parentId, Boolean lateral, LocalDate date,
            int first, int max);

    /**
     * Counts the units that {@link #childrenOn} lists on all pages together.
     *
     * @param hierarchyId the ID of the hierarchy
     * @param parentId the ID of the parent
     * @param lateral true for lateral units only, false for line units only, or null for both
     * @param date the date
     * @return the number of children
     */
    long countChildrenOn(HierarchyId hierarchyId, OrgUnitId parentId, Boolean lateral, LocalDate date);

    /**
     * The roots that a search of org units keeps.
     */
    enum Roots {
        /**
         * The roots of the default hierarchy. These are the units with no parent in it, but not the rollup units,
         * which are not in it.
         */
        DEFAULT,
        /**
         * The units with no parent and with a child in the hierarchy. These are the roots of a hierarchy other than
         * the default one.
         */
        LINKED
    }

    /**
     * What a search of org units keeps. A value that is null keeps everything.
     *
     * @param text a part of a name, a short name, or a phonetic name in any language, with no regard to case
     * @param code the code
     * @param unitTypeId the ID of the unit type
     * @param lateral true for lateral units only, false for line units only
     * @param rollup true for rollup units only, false for the other units
     * @param legalEntity true for legal entities only, false for the other units
     * @param roots the roots to keep in the hierarchy of the search, or null for every unit
     */
    record OrgUnitFilter(String text, OrgUnitCode code, RefItemId unitTypeId, Boolean lateral, Boolean rollup,
            Boolean legalEntity, Roots roots) {
    }

    /**
     * Lists a page of the org units that match a search on a date, in the order of siblings.
     * Siblings follow the display order, then the primary phonetic name, then the primary name, then the ID.
     *
     * @param hierarchyId the ID of the hierarchy whose parents the units come with, and whose roots the search keeps
     * @param search what to keep
     * @param date the date
     * @param after the details on the date of the unit after which the page starts, or null
     * @param first the number of units to skip
     * @param max the largest number of units to return
     * @return the units of the page
     */
    List<PlacedOrgUnit> searchOn(HierarchyId hierarchyId, OrgUnitFilter search, LocalDate date, OrgUnitVersion after,
            int first, int max);

    /**
     * Counts the org units that match a search on a date.
     *
     * @param hierarchyId the ID of the hierarchy whose roots the search keeps
     * @param search what to keep
     * @param date the date
     * @return the number of units
     */
    long countSearchOn(HierarchyId hierarchyId, OrgUnitFilter search, LocalDate date);

    /**
     * Returns, for each of some units, the unit itself and every unit above it on a date.
     * The database walks upward, so the whole tree is not loaded.
     *
     * @param hierarchyId the ID of the hierarchy
     * @param ids the IDs of the units
     * @param date the date
     * @return the IDs of the unit and of its ancestors, by the ID of the unit. A unit that does not exist on the
     *         date has no entry.
     */
    Map<OrgUnitId, Set<OrgUnitId>> ancestorsOn(HierarchyId hierarchyId, Collection<OrgUnitId> ids, LocalDate date);

    /**
     * Lists the units from the root down to each of some units on a date. The database walks upward from the
     * units, so the whole tree is not loaded.
     *
     * @param hierarchyId the ID of the hierarchy
     * @param ids the IDs of the units
     * @param date the date
     * @return the path of each unit, with the root first and the unit last. A unit that does not exist on the date
     *         has none.
     */
    Map<OrgUnitId, List<PlacedOrgUnit>> pathsOn(HierarchyId hierarchyId, Collection<OrgUnitId> ids, LocalDate date);

    /**
     * Lists the ID of a unit and the IDs of the units above it on a date, nearest first.
     * It follows the parent links only, so it also works for a unit that has no details on the date.
     *
     * @param hierarchyId the ID of the hierarchy
     * @param id the ID of the unit
     * @param date the date
     * @return the IDs, with the unit itself first. It is empty when the realm has no such unit.
     */
    List<OrgUnitId> lineOn(HierarchyId hierarchyId, OrgUnitId id, LocalDate date);

    /**
     * Lists the line of each of some units like {@link #lineOn}, with one read.
     *
     * @param hierarchyId the ID of the hierarchy
     * @param ids the IDs of the units
     * @param date the date
     * @return the IDs by the ID of the unit, with the unit itself first. A unit that the realm does not have has
     *         none.
     */
    default Map<OrgUnitId, List<OrgUnitId>> linesOn(HierarchyId hierarchyId, Collection<OrgUnitId> ids,
            LocalDate date) {
        Map<OrgUnitId, List<OrgUnitId>> lines = new HashMap<>();
        ids.forEach(id -> {
            List<OrgUnitId> line = lineOn(hierarchyId, id, date);
            if (!line.isEmpty()) {
                lines.put(id, line);
            }
        });
        return lines;
    }

    /**
     * Finds the work location and the cost center that apply to units on a date. Each comes from the unit, or else from
     * the nearest unit above it in the default hierarchy. The database walks upward, so the whole tree is not loaded.
     *
     * @param ids the IDs of the units
     * @param date the date
     * @return the values, by the ID of the unit. A unit with neither has no entry.
     */
    Map<OrgUnitId, UnitDefaults> defaultsOn(Collection<OrgUnitId> ids, LocalDate date);

    /** Maps units to the legal entity that each belongs to on a date. A unit that belongs to none has no entry. */
    Map<OrgUnitId, OrgUnitId> legalEntitiesOn(Collection<OrgUnitId> ids, LocalDate date);

    /**
     * Returns some units as they are on a date. A unit that does not exist on the date is left out.
     *
     * @param hierarchyId the ID of the hierarchy that the parents come from
     * @param ids the IDs of the units
     * @param date the date
     * @return the units, in no order
     */
    List<PlacedOrgUnit> placedOn(HierarchyId hierarchyId, Collection<OrgUnitId> ids, LocalDate date);
}
