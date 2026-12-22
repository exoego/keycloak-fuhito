package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.CostCenterCode;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UnitTypeCode;
import net.exoego.keycloak.fuhito.domain.WorkLocationCode;

/**
 * The values of a request to create an org unit. They are not checked yet.
 *
 * @param code a code that is unique in the realm, or null
 * @param primaryLanguage the language tag of the primary names
 * @param names the names by language tag
 * @param unitType the code of the unit type, or null
 * @param workLocation the code of the work location that the unit gives its members, or null
 * @param costCenter the code of the cost center that the unit gives its members, or null
 * @param parentId the ID of the parent in the default hierarchy, or null for a root
 * @param validFrom the first date of the unit
 * @param displayOrder the position among siblings, or null for 0
 * @param attributes free values, or null
 * @param externalId the ID of the unit in the system that the source names, or null
 * @param source the name of the system that makes the unit, or null
 */
public record NewOrgUnit(OrgUnitCode code, Locale primaryLanguage, Map<Locale, OrgUnitName> names,
        UnitTypeCode unitType, WorkLocationCode workLocation, CostCenterCode costCenter, OrgUnitId parentId,
        LocalDate validFrom, Integer displayOrder, Map<String, Object> attributes, ExternalId externalId,
        SourceSystem source) {

    /**
     * Creates the values with no work location and no cost center.
     *
     * @param code a code that is unique in the realm, or null
     * @param primaryLanguage the language tag of the primary names
     * @param names the names by language tag
     * @param unitType the code of the unit type, or null
     * @param parentId the ID of the parent in the default hierarchy, or null for a root
     * @param validFrom the first date of the unit
     * @param displayOrder the position among siblings, or null for 0
     * @param attributes free values, or null
     * @param externalId the ID of the unit in the system that the source names, or null
     * @param source the name of the system that makes the unit, or null
     */
    public NewOrgUnit(OrgUnitCode code, Locale primaryLanguage, Map<Locale, OrgUnitName> names, UnitTypeCode unitType,
            OrgUnitId parentId, LocalDate validFrom, Integer displayOrder, Map<String, Object> attributes,
            ExternalId externalId, SourceSystem source) {
        this(code, primaryLanguage, names, unitType, null, null, parentId, validFrom, displayOrder, attributes,
                externalId, source);
    }
}
