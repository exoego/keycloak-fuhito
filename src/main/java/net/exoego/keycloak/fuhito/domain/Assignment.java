package net.exoego.keycloak.fuhito.domain;

import java.math.BigDecimal;
import java.util.Map;

/**
 * The placement of a period of service in an org unit, as it is for a period.
 * An assignment keeps its ID when its details change. Each change adds a row with the same assignment ID.
 * A move to another org unit is not a change. It ends one assignment and adds another.
 *
 * @param rowId the ID of this row
 * @param assignmentId the ID of the assignment, shared by all its rows
 * @param periodOfServiceId the ID of the period of service
 * @param orgUnitId the ID of the org unit
 * @param period the dates when these details are true
 * @param jobTitleId the ID of the job title, or null
 * @param occupationId the ID of the occupation, or null
 * @param kindId the ID of the assignment kind, or null
 * @param workLocationId the ID of the work location, or null to take the one of the org unit
 * @param costCenterId the ID of the cost center, or null to take the one of the org unit
 * @param head true when the person leads the org unit
 * @param primary true when this is the main assignment of the period of service
 * @param allocationPercent the share of the person's work that goes to this assignment in percent, or null
 * @param displayOrder the position among the members of the org unit, lowest first
 * @param attributes free values that the realm defines
 * @param source the name of the system that made the assignment, or null. Its IDs in each system are stored
 *        apart.
 * @param version the number that each write of the assignment counts up. It is the version of the whole
 *        assignment, so the rows of one assignment carry the same one. A new assignment has 1.
 */
public record Assignment(AssignmentRowId rowId, AssignmentId assignmentId, PeriodOfServiceId periodOfServiceId,
        OrgUnitId orgUnitId, ValidPeriod period, RefItemId jobTitleId, RefItemId occupationId, RefItemId kindId,
        RefItemId workLocationId, RefItemId costCenterId, boolean head, boolean primary, BigDecimal allocationPercent,
        int displayOrder, Map<String, Object> attributes, SourceSystem source, long version) {

    /**
     * Returns a copy of this row for another period, with another row ID and another primary flag.
     *
     * @param newRowId the ID of the new row
     * @param newPeriod the period of the new row
     * @param newPrimary the primary flag of the new row
     * @return the new row
     */
    public Assignment copyForPeriod(AssignmentRowId newRowId, ValidPeriod newPeriod, boolean newPrimary) {
        return new Assignment(newRowId, assignmentId, periodOfServiceId, orgUnitId, newPeriod, jobTitleId, occupationId,
                kindId, workLocationId, costCenterId, head, newPrimary, allocationPercent, displayOrder, attributes,
                source, version);
    }

    /**
     * Returns this row with another period.
     *
     * @param newPeriod the new period
     * @return the row with the new period
     */
    public Assignment withPeriod(ValidPeriod newPeriod) {
        return new Assignment(rowId, assignmentId, periodOfServiceId, orgUnitId, newPeriod, jobTitleId, occupationId,
                kindId, workLocationId, costCenterId, head, primary, allocationPercent, displayOrder, attributes,
                source, version);
    }
}
