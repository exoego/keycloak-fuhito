package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.EmploymentTypeCode;
import net.exoego.keycloak.fuhito.domain.EndReasonCode;
import net.exoego.keycloak.fuhito.domain.GradeCode;
import net.exoego.keycloak.fuhito.domain.LeaveReasonCode;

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
}
