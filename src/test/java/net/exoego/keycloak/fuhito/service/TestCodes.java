package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.AssignmentKindCode;
import net.exoego.keycloak.fuhito.domain.CostCenterCode;
import net.exoego.keycloak.fuhito.domain.EmploymentTypeCode;
import net.exoego.keycloak.fuhito.domain.EndReasonCode;
import net.exoego.keycloak.fuhito.domain.ExternalEmployerCode;
import net.exoego.keycloak.fuhito.domain.GradeCode;
import net.exoego.keycloak.fuhito.domain.JobTitleCode;
import net.exoego.keycloak.fuhito.domain.LeaveReasonCode;
import net.exoego.keycloak.fuhito.domain.OccupationCode;
import net.exoego.keycloak.fuhito.domain.QualificationKindCode;
import net.exoego.keycloak.fuhito.domain.UnitRoleCode;
import net.exoego.keycloak.fuhito.domain.UnitTypeCode;
import net.exoego.keycloak.fuhito.domain.WorkLocationCode;

/** Codes of reference items that a test names by their text, or null for none. */
final class TestCodes {

    private TestCodes() {
    }

    static EmploymentTypeCode employmentTypeCode(String code) {
        return code == null ? null : new EmploymentTypeCode(code);
    }

    static GradeCode gradeCode(String code) {
        return code == null ? null : new GradeCode(code);
    }

    static LeaveReasonCode leaveReasonCode(String code) {
        return code == null ? null : new LeaveReasonCode(code);
    }

    static EndReasonCode endReasonCode(String code) {
        return code == null ? null : new EndReasonCode(code);
    }

    static AssignmentKindCode assignmentKindCode(String code) {
        return code == null ? null : new AssignmentKindCode(code);
    }

    static JobTitleCode jobTitleCode(String code) {
        return code == null ? null : new JobTitleCode(code);
    }

    static OccupationCode occupationCode(String code) {
        return code == null ? null : new OccupationCode(code);
    }

    static CostCenterCode costCenterCode(String code) {
        return code == null ? null : new CostCenterCode(code);
    }

    static WorkLocationCode workLocationCode(String code) {
        return code == null ? null : new WorkLocationCode(code);
    }

    static UnitTypeCode unitTypeCode(String code) {
        return code == null ? null : new UnitTypeCode(code);
    }

    static QualificationKindCode qualificationKindCode(String code) {
        return code == null ? null : new QualificationKindCode(code);
    }

    static UnitRoleCode unitRoleCode(String code) {
        return code == null ? null : new UnitRoleCode(code);
    }

    static ExternalEmployerCode externalEmployerCode(String code) {
        return code == null ? null : new ExternalEmployerCode(code);
    }
}
