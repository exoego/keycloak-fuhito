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
     * Makes a request for an indefinite contract.
     *
     * @param validFrom the first date of the new terms
     * @param employmentType the code of the employment type, or null
     * @param grade the code of the grade, or null
     * @param status the status, or null for {@code ACTIVE}
     * @param leaveReason the code of the leave reason, or null. Only the status {@code ON_LEAVE} may have one.
     * @param workPercent the share of full-time work in percent, or null
     * @param attributes free values, or null
     */
    public TermsChange(LocalDate validFrom, EmploymentTypeCode employmentType, GradeCode grade, EmploymentStatus status,
            LeaveReasonCode leaveReason, BigDecimal workPercent, Map<String, Object> attributes) {
        this(validFrom, employmentType, grade, status, leaveReason, workPercent, null, attributes);
    }

    /**
     * Makes a request with no leave reason, for an indefinite contract.
     *
     * @param validFrom the first date of the new terms
     * @param employmentType the code of the employment type, or null
     * @param grade the code of the grade, or null
     * @param status the status, or null for {@code ACTIVE}
     * @param workPercent the share of full-time work in percent, or null
     * @param attributes free values, or null
     */
    public TermsChange(LocalDate validFrom, EmploymentTypeCode employmentType, GradeCode grade, EmploymentStatus status,
            BigDecimal workPercent, Map<String, Object> attributes) {
        this(validFrom, employmentType, grade, status, null, workPercent, null, attributes);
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
