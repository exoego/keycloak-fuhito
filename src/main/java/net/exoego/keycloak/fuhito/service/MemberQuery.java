package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import net.exoego.keycloak.fuhito.domain.CostCenterCode;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.JobTitleCode;
import net.exoego.keycloak.fuhito.domain.OccupationCode;
import net.exoego.keycloak.fuhito.domain.WorkLocationCode;

/**
 * The options of a request to list the members of an org unit. They are not checked yet.
 *
 * @param asOf the date, or null for today
 * @param includeDescendants true to also list the members of every unit below
 * @param occupation the code of an occupation to keep, or null for all
 * @param jobTitle the code of a job title to keep, or null for all
 * @param status an employment status to keep, or null for all
 * @param first the number of members to skip, or null for 0
 * @param max the largest number of members to return, or null for 100. At most 1000 are returned.
 * @param hierarchy the code of the hierarchy that says what is below the unit, or null for the default one
 * @param after the cursor of the page before, or null to start at the first member
 * @param seconded true to keep the seconded people, false to keep everyone else, or null for all
 * @param workLocation the code of a work location that applies to the members to keep, or null for all
 * @param costCenter the code of a cost center that applies to the members to keep, or null for all
 */
public record MemberQuery(LocalDate asOf, boolean includeDescendants, OccupationCode occupation, JobTitleCode jobTitle,
        EmploymentStatus status, Integer first, Integer max, HierarchyCode hierarchy, String after, Boolean seconded,
        WorkLocationCode workLocation, CostCenterCode costCenter) {

    /**
     * Makes the options of a request for the members of the unit itself, with no filter.
     *
     * @param asOf the date, or null for today
     * @return the options
     */
    public static MemberQuery onDate(LocalDate asOf) {
        return new MemberQuery(asOf, false, null, null, null, null, null, null, null, null, null, null);
    }

    public MemberQuery withIncludeDescendants(boolean value) {
        return new MemberQuery(asOf, value, occupation, jobTitle, status, first, max, hierarchy, after, seconded,
                workLocation, costCenter);
    }

    public MemberQuery withOccupation(OccupationCode value) {
        return new MemberQuery(asOf, includeDescendants, value, jobTitle, status, first, max, hierarchy, after,
                seconded, workLocation, costCenter);
    }

    public MemberQuery withJobTitle(JobTitleCode value) {
        return new MemberQuery(asOf, includeDescendants, occupation, value, status, first, max, hierarchy, after,
                seconded, workLocation, costCenter);
    }

    public MemberQuery withStatus(EmploymentStatus value) {
        return new MemberQuery(asOf, includeDescendants, occupation, jobTitle, value, first, max, hierarchy, after,
                seconded, workLocation, costCenter);
    }

    public MemberQuery withFirst(Integer value) {
        return new MemberQuery(asOf, includeDescendants, occupation, jobTitle, status, value, max, hierarchy, after,
                seconded, workLocation, costCenter);
    }

    public MemberQuery withMax(Integer value) {
        return new MemberQuery(asOf, includeDescendants, occupation, jobTitle, status, first, value, hierarchy, after,
                seconded, workLocation, costCenter);
    }

    public MemberQuery withHierarchy(HierarchyCode value) {
        return new MemberQuery(asOf, includeDescendants, occupation, jobTitle, status, first, max, value, after,
                seconded, workLocation, costCenter);
    }

    public MemberQuery withAfter(String value) {
        return new MemberQuery(asOf, includeDescendants, occupation, jobTitle, status, first, max, hierarchy, value,
                seconded, workLocation, costCenter);
    }

    public MemberQuery withSeconded(Boolean value) {
        return new MemberQuery(asOf, includeDescendants, occupation, jobTitle, status, first, max, hierarchy, after,
                value, workLocation, costCenter);
    }

    public MemberQuery withWorkLocation(WorkLocationCode value) {
        return new MemberQuery(asOf, includeDescendants, occupation, jobTitle, status, first, max, hierarchy, after,
                seconded, value, costCenter);
    }

    public MemberQuery withCostCenter(CostCenterCode value) {
        return new MemberQuery(asOf, includeDescendants, occupation, jobTitle, status, first, max, hierarchy, after,
                seconded, workLocation, value);
    }
}
