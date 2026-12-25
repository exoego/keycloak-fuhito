package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.AssignmentKindCode;
import net.exoego.keycloak.fuhito.domain.CostCenterCode;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.JobTitleCode;
import net.exoego.keycloak.fuhito.domain.OccupationCode;
import net.exoego.keycloak.fuhito.domain.WorkLocationCode;

/**
 * What a list of members keeps, by the codes and the values of a request. They are not checked yet. A value that is
 * null keeps everything. The members of an org unit and the assignments across the realm take the same ones.
 *
 * @param occupation the code of an occupation to keep
 * @param jobTitle the code of a job title to keep
 * @param kind the code of an assignment kind to keep
 * @param status an employment status to keep
 * @param seconded true to keep the seconded people, false to keep everyone else
 * @param workLocation the code of a work location that applies to the members to keep
 * @param costCenter the code of a cost center that applies to the members to keep
 */
public record MemberCriteria(OccupationCode occupation, JobTitleCode jobTitle, AssignmentKindCode kind,
        EmploymentStatus status, Boolean seconded, WorkLocationCode workLocation, CostCenterCode costCenter) {

    /** The criteria that keep every member. */
    public static final MemberCriteria NONE = new MemberCriteria(null, null, null, null, null, null, null);

    public MemberCriteria withOccupation(OccupationCode value) {
        return new MemberCriteria(value, jobTitle, kind, status, seconded, workLocation, costCenter);
    }

    public MemberCriteria withJobTitle(JobTitleCode value) {
        return new MemberCriteria(occupation, value, kind, status, seconded, workLocation, costCenter);
    }

    public MemberCriteria withKind(AssignmentKindCode value) {
        return new MemberCriteria(occupation, jobTitle, value, status, seconded, workLocation, costCenter);
    }

    public MemberCriteria withStatus(EmploymentStatus value) {
        return new MemberCriteria(occupation, jobTitle, kind, value, seconded, workLocation, costCenter);
    }

    public MemberCriteria withSeconded(Boolean value) {
        return new MemberCriteria(occupation, jobTitle, kind, status, value, workLocation, costCenter);
    }

    public MemberCriteria withWorkLocation(WorkLocationCode value) {
        return new MemberCriteria(occupation, jobTitle, kind, status, seconded, value, costCenter);
    }

    public MemberCriteria withCostCenter(CostCenterCode value) {
        return new MemberCriteria(occupation, jobTitle, kind, status, seconded, workLocation, value);
    }
}
