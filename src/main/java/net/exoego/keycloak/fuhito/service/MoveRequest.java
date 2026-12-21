package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;

import net.exoego.keycloak.fuhito.domain.CostCenterCode;
import net.exoego.keycloak.fuhito.domain.JobTitleCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.WorkLocationCode;

/**
 * The values of a request to move a person to another org unit. They are not checked yet.
 *
 * @param orgUnitId the ID of the org unit where the person works from the date
 * @param validFrom the first date in the new org unit
 * @param jobTitle the code of the job title in the new org unit, or null to keep the job title
 * @param head true when the person leads the new org unit, or null for false
 * @param displayOrder the position among the members of the new org unit, or null for 0
 * @param workLocation the code of the work location in the new org unit, or null to take the one of the unit
 * @param costCenter the code of the cost center in the new org unit, or null to take the one of the unit
 */
public record MoveRequest(OrgUnitId orgUnitId, LocalDate validFrom, JobTitleCode jobTitle, Boolean head,
        Integer displayOrder, WorkLocationCode workLocation, CostCenterCode costCenter) {

    /**
     * Creates the values with no work location and no cost center of the new assignment itself.
     *
     * @param orgUnitId the ID of the org unit where the person works from the date
     * @param validFrom the first date in the new org unit
     * @param jobTitle the code of the job title in the new org unit, or null to keep the job title
     * @param head true when the person leads the new org unit, or null for false
     * @param displayOrder the position among the members of the new org unit, or null for 0
     */
    public MoveRequest(OrgUnitId orgUnitId, LocalDate validFrom, JobTitleCode jobTitle, Boolean head,
            Integer displayOrder) {
        this(orgUnitId, validFrom, jobTitle, head, displayOrder, null, null);
    }
}
