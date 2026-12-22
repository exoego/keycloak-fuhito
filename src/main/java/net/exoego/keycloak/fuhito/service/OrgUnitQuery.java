package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.UnitCategories;
import net.exoego.keycloak.fuhito.domain.UnitTypeCode;


/**
 * The values of a list of org units. They are not checked yet. A value that is null keeps everything.
 *
 * @param q a part of a name, a short name, or the phonetic name, in any language, with no regard to case
 * @param code the code
 * @param unitType the code of the unit type
 * @param categories the categories of units to keep, or null for all
 * @param roots true for the roots of the hierarchy only, false for every unit
 * @param hierarchy the code of the hierarchy of the parents and of the roots, or null for the default one
 * @param asOf the date, or null for today of the realm
 */
public record OrgUnitQuery(String q, OrgUnitCode code, UnitTypeCode unitType, UnitCategories categories,
        boolean roots, HierarchyCode hierarchy, LocalDate asOf) {

    /**
     * Makes a search that keeps every unit of a date.
     *
     * @param asOf the date, or null for today of the realm
     * @return the search
     */
    public static OrgUnitQuery allOn(LocalDate asOf) {
        return new OrgUnitQuery(null, null, null, null, false, null, asOf);
    }
}
