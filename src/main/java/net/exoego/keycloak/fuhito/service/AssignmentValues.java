package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.AssignmentKindCode;
import net.exoego.keycloak.fuhito.domain.CostCenterCode;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.JobTitleCode;
import net.exoego.keycloak.fuhito.domain.OccupationCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.WorkLocationCode;

/**
 * The values of a request to add an assignment or to change its details. They are not checked yet.
 * In a change, the values replace all details. A missing optional value clears it.
 *
 * @param periodOfServiceId the ID of the period of service. Only a new assignment uses it.
 * @param orgUnitId the ID of the org unit. Only a new assignment uses it.
 * @param validFrom the first date of the assignment or of the new details
 * @param validTo the first date after the assignment, or null. Only a new assignment uses it.
 * @param jobTitle the code of the job title, or null
 * @param occupation the code of the occupation, or null
 * @param kind the code of the assignment kind, or null
 * @param workLocation the code of the work location, or null to take the one of the org unit
 * @param costCenter the code of the cost center, or null to take the one of the org unit
 * @param head true when the person leads the org unit, or null for false
 * @param primary true when this is the main assignment of the period of service, or null for false
 * @param switchPrimary true to take the primary flag away from other assignments of the period of service for the
 *        same dates, or null for false. Only a request with {@code primary} true may give true.
 * @param allocationPercent the share of the person's work in percent, or null
 * @param displayOrder the position among the members of the org unit, or null for 0
 * @param attributes free values, or null
 * @param externalId the ID in the system that the source names, or null. Only a new assignment uses it.
 * @param source the name of the system, or null. A new assignment keeps it as the system that made it.
 */
public record AssignmentValues(PeriodOfServiceId periodOfServiceId, OrgUnitId orgUnitId, LocalDate validFrom,
        LocalDate validTo, JobTitleCode jobTitle, OccupationCode occupation, AssignmentKindCode kind,
        WorkLocationCode workLocation, CostCenterCode costCenter,
        Boolean head, Boolean primary, Boolean switchPrimary, BigDecimal allocationPercent, Integer displayOrder,
        Map<String, Object> attributes, ExternalId externalId, SourceSystem source) {

    /**
     * Makes a request that gives no optional value.
     *
     * @param validFrom the first date of the assignment or of its new details
     * @return the request
     */
    public static AssignmentValues startingOn(LocalDate validFrom) {
        return new AssignmentValues(null, null, validFrom, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null);
    }

    public AssignmentValues withPeriodOfServiceId(PeriodOfServiceId value) {
        return new AssignmentValues(value, orgUnitId, validFrom, validTo, jobTitle, occupation, kind, workLocation,
                costCenter, head, primary, switchPrimary, allocationPercent, displayOrder, attributes, externalId,
                source);
    }

    public AssignmentValues withOrgUnitId(OrgUnitId value) {
        return new AssignmentValues(periodOfServiceId, value, validFrom, validTo, jobTitle, occupation, kind,
                workLocation, costCenter, head, primary, switchPrimary, allocationPercent, displayOrder, attributes,
                externalId, source);
    }

    public AssignmentValues withValidTo(LocalDate value) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, value, jobTitle, occupation, kind,
                workLocation, costCenter, head, primary, switchPrimary, allocationPercent, displayOrder, attributes,
                externalId, source);
    }

    public AssignmentValues withJobTitle(JobTitleCode value) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, validTo, value, occupation, kind,
                workLocation, costCenter, head, primary, switchPrimary, allocationPercent, displayOrder, attributes,
                externalId, source);
    }

    public AssignmentValues withOccupation(OccupationCode value) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, validTo, jobTitle, value, kind,
                workLocation, costCenter, head, primary, switchPrimary, allocationPercent, displayOrder, attributes,
                externalId, source);
    }

    public AssignmentValues withKind(AssignmentKindCode value) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, validTo, jobTitle, occupation, value,
                workLocation, costCenter, head, primary, switchPrimary, allocationPercent, displayOrder, attributes,
                externalId, source);
    }

    public AssignmentValues withWorkLocation(WorkLocationCode value) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, validTo, jobTitle, occupation, kind, value,
                costCenter, head, primary, switchPrimary, allocationPercent, displayOrder, attributes, externalId,
                source);
    }

    public AssignmentValues withCostCenter(CostCenterCode value) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, validTo, jobTitle, occupation, kind,
                workLocation, value, head, primary, switchPrimary, allocationPercent, displayOrder, attributes,
                externalId, source);
    }

    public AssignmentValues withHead(Boolean value) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, validTo, jobTitle, occupation, kind,
                workLocation, costCenter, value, primary, switchPrimary, allocationPercent, displayOrder, attributes,
                externalId, source);
    }

    public AssignmentValues withPrimary(Boolean value) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, validTo, jobTitle, occupation, kind,
                workLocation, costCenter, head, value, switchPrimary, allocationPercent, displayOrder, attributes,
                externalId, source);
    }

    public AssignmentValues withSwitchPrimary(Boolean value) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, validTo, jobTitle, occupation, kind,
                workLocation, costCenter, head, primary, value, allocationPercent, displayOrder, attributes, externalId,
                source);
    }

    public AssignmentValues withAllocationPercent(BigDecimal value) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, validTo, jobTitle, occupation, kind,
                workLocation, costCenter, head, primary, switchPrimary, value, displayOrder, attributes, externalId,
                source);
    }

    public AssignmentValues withDisplayOrder(Integer value) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, validTo, jobTitle, occupation, kind,
                workLocation, costCenter, head, primary, switchPrimary, allocationPercent, value, attributes,
                externalId, source);
    }

    public AssignmentValues withAttributes(Map<String, Object> value) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, validTo, jobTitle, occupation, kind,
                workLocation, costCenter, head, primary, switchPrimary, allocationPercent, displayOrder, value,
                externalId, source);
    }

    public AssignmentValues withExternalId(ExternalId value) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, validTo, jobTitle, occupation, kind,
                workLocation, costCenter, head, primary, switchPrimary, allocationPercent, displayOrder, attributes,
                value, source);
    }

    public AssignmentValues withSource(SourceSystem value) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, validTo, jobTitle, occupation, kind,
                workLocation, costCenter, head, primary, switchPrimary, allocationPercent, displayOrder, attributes,
                externalId, value);
    }
}
