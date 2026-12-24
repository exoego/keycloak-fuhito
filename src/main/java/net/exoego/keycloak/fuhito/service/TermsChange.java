package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.EmploymentTypeCode;
import net.exoego.keycloak.fuhito.domain.GradeCode;
import net.exoego.keycloak.fuhito.domain.LeaveReasonCode;

/**
 * The values of a request to change the terms of a period of service from a date. They are not checked yet.
 * The values replace all terms. A missing optional value clears it.
 *
 * @param validFrom the first date of the new terms
 * @param employmentType the code of the employment type, or null
 * @param grade the code of the grade, or null
 * @param status the status, or null for {@code ACTIVE}
 * @param leaveReason the code of the leave reason, or null. Only the status {@code ON_LEAVE} may have one.
 * @param workPercent the share of full-time work in percent, or null
 * @param contractEndDate the last day of the fixed-term contract, or null for an indefinite contract
 * @param attributes free values, or null
 */
public record TermsChange(LocalDate validFrom, EmploymentTypeCode employmentType, GradeCode grade,
        EmploymentStatus status, LeaveReasonCode leaveReason, BigDecimal workPercent, LocalDate contractEndDate,
        Map<String, Object> attributes) {

    /**
     * Makes a request that gives no optional value.
     *
     * @param validFrom the first date of the new terms
     * @return the request
     */
    public static TermsChange startingOn(LocalDate validFrom) {
        return new TermsChange(validFrom, null, null, null, null, null, null, null);
    }

    public TermsChange withEmploymentType(EmploymentTypeCode value) {
        return new TermsChange(validFrom, value, grade, status, leaveReason, workPercent, contractEndDate, attributes);
    }

    public TermsChange withGrade(GradeCode value) {
        return new TermsChange(validFrom, employmentType, value, status, leaveReason, workPercent, contractEndDate,
                attributes);
    }

    public TermsChange withStatus(EmploymentStatus value) {
        return new TermsChange(validFrom, employmentType, grade, value, leaveReason, workPercent, contractEndDate,
                attributes);
    }

    public TermsChange withLeaveReason(LeaveReasonCode value) {
        return new TermsChange(validFrom, employmentType, grade, status, value, workPercent, contractEndDate,
                attributes);
    }

    public TermsChange withWorkPercent(BigDecimal value) {
        return new TermsChange(validFrom, employmentType, grade, status, leaveReason, value, contractEndDate,
                attributes);
    }

    public TermsChange withContractEndDate(LocalDate value) {
        return new TermsChange(validFrom, employmentType, grade, status, leaveReason, workPercent, value, attributes);
    }

    public TermsChange withAttributes(Map<String, Object> value) {
        return new TermsChange(validFrom, employmentType, grade, status, leaveReason, workPercent, contractEndDate,
                value);
    }

    /**
     * Tells whether the change gives the terms that are stored already.
     *
     * @param terms the stored terms
     * @return true when the change would write the same values
     */
    boolean givesSameAs(PeriodOfServiceView.TermsView terms) {
        var stored = terms.terms();
        EmploymentStatus wantedStatus = status == null ? EmploymentStatus.ACTIVE : status;
        return Objects.equals(employmentType, terms.employmentType()) && Objects.equals(grade, terms.grade())
                && wantedStatus == stored.status() && Objects.equals(leaveReason, terms.leaveReason())
                && PeopleImport.sameNumber(workPercent, stored.workPercent())
                && Objects.equals(contractEndDate, stored.contractEndDate())
                && (attributes == null ? Map.of() : attributes).equals(stored.attributes());
    }
}
