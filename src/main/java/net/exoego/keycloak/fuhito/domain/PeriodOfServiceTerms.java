package net.exoego.keycloak.fuhito.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/**
 * The conditions of a period of service for a period.
 *
 * @param id the ID
 * @param periodOfServiceId the ID of the period of service
 * @param period the dates when these conditions are true
 * @param employmentTypeId the ID of the employment type, or null
 * @param gradeId the ID of the grade, or null
 * @param status whether the person works
 * @param leaveReasonId the ID of the leave reason, or null. Only terms with the status {@code ON_LEAVE} have one.
 * @param workPercent the share of full-time work in percent, or null. 100 is full time.
 * @param contractEndDate the last day of the fixed-term contract in force, or null for an indefinite contract
 * @param attributes free values that the realm defines
 */
public record PeriodOfServiceTerms(PeriodOfServiceTermsId id, PeriodOfServiceId periodOfServiceId, ValidPeriod period,
        RefItemId employmentTypeId, RefItemId gradeId, EmploymentStatus status, RefItemId leaveReasonId,
        BigDecimal workPercent, LocalDate contractEndDate, Map<String, Object> attributes) {

    /**
     * Returns the same conditions for another period.
     *
     * @param newPeriod the period
     * @return the terms
     */
    public PeriodOfServiceTerms withPeriod(ValidPeriod newPeriod) {
        return copyForPeriod(id, periodOfServiceId, newPeriod);
    }

    /**
     * Returns the same conditions under another ID, for another period of service and period.
     *
     * @param newId the ID
     * @param newPeriodOfServiceId the ID of the period of service
     * @param newPeriod the period
     * @return the terms
     */
    public PeriodOfServiceTerms copyForPeriod(PeriodOfServiceTermsId newId, PeriodOfServiceId newPeriodOfServiceId,
            ValidPeriod newPeriod) {
        return new PeriodOfServiceTerms(newId, newPeriodOfServiceId, newPeriod, employmentTypeId, gradeId, status,
                leaveReasonId, workPercent, contractEndDate, attributes);
    }
}
