package net.exoego.keycloak.fuhito.service;

import java.util.List;

import net.exoego.keycloak.fuhito.domain.EmploymentTypeCode;
import net.exoego.keycloak.fuhito.domain.EndReasonCode;
import net.exoego.keycloak.fuhito.domain.ExternalEmployerCode;
import net.exoego.keycloak.fuhito.domain.GradeCode;
import net.exoego.keycloak.fuhito.domain.LeaveReasonCode;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTerms;

/**
 * A period of service with all its terms over time.
 *
 * @param periodOfService the period of service
 * @param externalEmployer the code of the external employer, or null for an employer that is a legal entity
 * @param endReason the code of the end reason, or null
 * @param terms the terms of each period, oldest first
 */
public record PeriodOfServiceView(PeriodOfService periodOfService, ExternalEmployerCode externalEmployer,
        EndReasonCode endReason, List<TermsView> terms) {

    /**
     * The terms of one period, with codes in place of IDs.
     *
     * @param terms the terms
     * @param employmentType the code of the employment type, or null
     * @param grade the code of the grade, or null
     * @param leaveReason the code of the leave reason, or null
     */
    public record TermsView(PeriodOfServiceTerms terms, EmploymentTypeCode employmentType, GradeCode grade,
            LeaveReasonCode leaveReason) {
    }
}
