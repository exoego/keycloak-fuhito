package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.EmploymentTypeCode;
import net.exoego.keycloak.fuhito.domain.ExternalEmployerCode;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.GradeCode;
import net.exoego.keycloak.fuhito.domain.LeaveReasonCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.StaffNumber;

/**
 * The values of a request to start a period of service. They are not checked yet.
 *
 * @param personId the ID of the person
 * @param validFrom the first date of the period of service
 * @param validTo the first date after the period of service, or null for no end
 * @param staffNumber the number that the employer gives to the person, or null
 * @param employmentType the code of the employment type, or null
 * @param grade the code of the grade, or null
 * @param status the status, or null for {@code ACTIVE}
 * @param leaveReason the code of the leave reason, or null
 * @param workPercent the share of full-time work in percent, or null
 * @param contractEndDate the last day of the first fixed-term contract, or null for an indefinite contract
 * @param attributes free values, or null
 * @param externalId the ID of the period of service in the system that the source names, or null
 * @param source the name of the system that makes the period of service, or null
 * @param employerId the ID of the org unit that employs the person, or null when the realm has one legal entity or
 *        the request names an external employer
 * @param externalEmployer the code of the external employer that employs the person, or null
 */
public record NewPeriodOfService(PersonId personId, LocalDate validFrom, LocalDate validTo, StaffNumber staffNumber,
        EmploymentTypeCode employmentType, GradeCode grade, EmploymentStatus status, LeaveReasonCode leaveReason,
        BigDecimal workPercent,
        LocalDate contractEndDate, Map<String, Object> attributes, ExternalId externalId, SourceSystem source,
        OrgUnitId employerId, ExternalEmployerCode externalEmployer) {

    /**
     * Makes a request that names no external employer.
     *
     * @param personId the ID of the person
     * @param validFrom the first date of the period of service
     * @param validTo the first date after the period of service, or null for no end
     * @param staffNumber the number that the legal entity gives to the person, or null
     * @param employmentType the code of the employment type, or null
     * @param grade the code of the grade, or null
     * @param status the status, or null for {@code ACTIVE}
     * @param leaveReason the code of the leave reason, or null
     * @param workPercent the share of full-time work in percent, or null
     * @param contractEndDate the last day of the first fixed-term contract, or null for an indefinite contract
     * @param attributes free values, or null
     * @param externalId the ID of the period of service in the system that the source names, or null
     * @param source the name of the system that makes the period of service, or null
     * @param employerId the ID of the org unit that employs the person, or null when the realm has one legal entity
     */
    public NewPeriodOfService(PersonId personId, LocalDate validFrom, LocalDate validTo, StaffNumber staffNumber,
            EmploymentTypeCode employmentType, GradeCode grade, EmploymentStatus status, LeaveReasonCode leaveReason,
            BigDecimal workPercent,
            LocalDate contractEndDate, Map<String, Object> attributes, ExternalId externalId, SourceSystem source,
            OrgUnitId employerId) {
        this(personId, validFrom, validTo, staffNumber, employmentType, grade, status, leaveReason, workPercent,
                contractEndDate, attributes, externalId, source, employerId, null);
    }

    /**
     * Makes a request for an indefinite contract.
     *
     * @param personId the ID of the person
     * @param validFrom the first date of the period of service
     * @param validTo the first date after the period of service, or null for no end
     * @param staffNumber the number that the legal entity gives to the person, or null
     * @param employmentType the code of the employment type, or null
     * @param grade the code of the grade, or null
     * @param status the status, or null for {@code ACTIVE}
     * @param leaveReason the code of the leave reason, or null
     * @param workPercent the share of full-time work in percent, or null
     * @param attributes free values, or null
     * @param externalId the ID of the period of service in the system that the source names, or null
     * @param source the name of the system that makes the period of service, or null
     * @param employerId the ID of the org unit that employs the person, or null when the realm has one legal entity
     */
    public NewPeriodOfService(PersonId personId, LocalDate validFrom, LocalDate validTo, StaffNumber staffNumber,
            EmploymentTypeCode employmentType, GradeCode grade, EmploymentStatus status, LeaveReasonCode leaveReason,
            BigDecimal workPercent,
            Map<String, Object> attributes, ExternalId externalId, SourceSystem source, OrgUnitId employerId) {
        this(personId, validFrom, validTo, staffNumber, employmentType, grade, status, leaveReason, workPercent,
                null, attributes, externalId, source, employerId);
    }

    /**
     * Makes a request for an indefinite contract that names no employer. It works in a realm with one legal entity.
     *
     * @param personId the ID of the person
     * @param validFrom the first date of the period of service
     * @param validTo the first date after the period of service, or null for no end
     * @param staffNumber the number that the legal entity gives to the person, or null
     * @param employmentType the code of the employment type, or null
     * @param grade the code of the grade, or null
     * @param status the status, or null for {@code ACTIVE}
     * @param workPercent the share of full-time work in percent, or null
     * @param attributes free values, or null
     * @param externalId the ID of the period of service in the system that the source names, or null
     * @param source the name of the system that makes the period of service, or null
     */
    public NewPeriodOfService(PersonId personId, LocalDate validFrom, LocalDate validTo, StaffNumber staffNumber,
            EmploymentTypeCode employmentType, GradeCode grade, EmploymentStatus status, BigDecimal workPercent,
            Map<String, Object> attributes, ExternalId externalId, SourceSystem source) {
        this(personId, validFrom, validTo, staffNumber, employmentType, grade, status, null, workPercent,
                null, attributes, externalId, source, null);
    }
}
