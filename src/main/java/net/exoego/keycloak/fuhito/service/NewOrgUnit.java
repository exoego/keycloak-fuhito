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
     * Makes a request that gives no optional value.
     *
     * @param validFrom the first date of the unit
     * @param primaryLanguage the language tag of the primary names
     * @param names the names by language tag
     * @return the request
     */
    public static NewOrgUnit startingOn(LocalDate validFrom, Locale primaryLanguage, Map<Locale, OrgUnitName> names) {
        return new NewOrgUnit(null, primaryLanguage, names, null, null, null, null, validFrom, null, null, null, null);
    }

    public NewOrgUnit withCode(OrgUnitCode value) {
        return new NewOrgUnit(value, primaryLanguage, names, unitType, workLocation, costCenter, parentId, validFrom,
                displayOrder, attributes, externalId, source);
    }

    public NewOrgUnit withUnitType(UnitTypeCode value) {
        return new NewOrgUnit(code, primaryLanguage, names, value, workLocation, costCenter, parentId, validFrom,
                displayOrder, attributes, externalId, source);
    }

    public NewOrgUnit withWorkLocation(WorkLocationCode value) {
        return new NewOrgUnit(code, primaryLanguage, names, unitType, value, costCenter, parentId, validFrom,
                displayOrder, attributes, externalId, source);
    }

    public NewOrgUnit withCostCenter(CostCenterCode value) {
        return new NewOrgUnit(code, primaryLanguage, names, unitType, workLocation, value, parentId, validFrom,
                displayOrder, attributes, externalId, source);
    }

    public NewOrgUnit withParentId(OrgUnitId value) {
        return new NewOrgUnit(code, primaryLanguage, names, unitType, workLocation, costCenter, value, validFrom,
                displayOrder, attributes, externalId, source);
    }

    public NewOrgUnit withDisplayOrder(Integer value) {
        return new NewOrgUnit(code, primaryLanguage, names, unitType, workLocation, costCenter, parentId, validFrom,
                value, attributes, externalId, source);
    }

    public NewOrgUnit withAttributes(Map<String, Object> value) {
        return new NewOrgUnit(code, primaryLanguage, names, unitType, workLocation, costCenter, parentId, validFrom,
                displayOrder, value, externalId, source);
    }

    public NewOrgUnit withExternalId(ExternalId value) {
        return new NewOrgUnit(code, primaryLanguage, names, unitType, workLocation, costCenter, parentId, validFrom,
                displayOrder, attributes, value, source);
    }

    public NewOrgUnit withSource(SourceSystem value) {
        return new NewOrgUnit(code, primaryLanguage, names, unitType, workLocation, costCenter, parentId, validFrom,
                displayOrder, attributes, externalId, value);
    }
}
