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
     * Makes a request that gives no optional value.
     *
     * @param personId the ID of the person
     * @param validFrom the first date of the period of service
     * @return the request
     */
    public static NewPeriodOfService startingOn(PersonId personId, LocalDate validFrom) {
        return new NewPeriodOfService(personId, validFrom, null, null, null, null, null, null, null, null, null, null,
                null, null, null);
    }

    public NewPeriodOfService withValidTo(LocalDate value) {
        return new NewPeriodOfService(personId, validFrom, value, staffNumber, employmentType, grade, status,
                leaveReason, workPercent, contractEndDate, attributes, externalId, source, employerId,
                externalEmployer);
    }

    public NewPeriodOfService withStaffNumber(StaffNumber value) {
        return new NewPeriodOfService(personId, validFrom, validTo, value, employmentType, grade, status, leaveReason,
                workPercent, contractEndDate, attributes, externalId, source, employerId, externalEmployer);
    }

    public NewPeriodOfService withEmploymentType(EmploymentTypeCode value) {
        return new NewPeriodOfService(personId, validFrom, validTo, staffNumber, value, grade, status, leaveReason,
                workPercent, contractEndDate, attributes, externalId, source, employerId, externalEmployer);
    }

    public NewPeriodOfService withGrade(GradeCode value) {
        return new NewPeriodOfService(personId, validFrom, validTo, staffNumber, employmentType, value, status,
                leaveReason, workPercent, contractEndDate, attributes, externalId, source, employerId,
                externalEmployer);
    }

    public NewPeriodOfService withStatus(EmploymentStatus value) {
        return new NewPeriodOfService(personId, validFrom, validTo, staffNumber, employmentType, grade, value,
                leaveReason, workPercent, contractEndDate, attributes, externalId, source, employerId,
                externalEmployer);
    }

    public NewPeriodOfService withLeaveReason(LeaveReasonCode value) {
        return new NewPeriodOfService(personId, validFrom, validTo, staffNumber, employmentType, grade, status, value,
                workPercent, contractEndDate, attributes, externalId, source, employerId, externalEmployer);
    }

    public NewPeriodOfService withWorkPercent(BigDecimal value) {
        return new NewPeriodOfService(personId, validFrom, validTo, staffNumber, employmentType, grade, status,
                leaveReason, value, contractEndDate, attributes, externalId, source, employerId, externalEmployer);
    }

    public NewPeriodOfService withContractEndDate(LocalDate value) {
        return new NewPeriodOfService(personId, validFrom, validTo, staffNumber, employmentType, grade, status,
                leaveReason, workPercent, value, attributes, externalId, source, employerId, externalEmployer);
    }

    public NewPeriodOfService withAttributes(Map<String, Object> value) {
        return new NewPeriodOfService(personId, validFrom, validTo, staffNumber, employmentType, grade, status,
                leaveReason, workPercent, contractEndDate, value, externalId, source, employerId, externalEmployer);
    }

    public NewPeriodOfService withExternalId(ExternalId value) {
        return new NewPeriodOfService(personId, validFrom, validTo, staffNumber, employmentType, grade, status,
                leaveReason, workPercent, contractEndDate, attributes, value, source, employerId, externalEmployer);
    }

    public NewPeriodOfService withSource(SourceSystem value) {
        return new NewPeriodOfService(personId, validFrom, validTo, staffNumber, employmentType, grade, status,
                leaveReason, workPercent, contractEndDate, attributes, externalId, value, employerId, externalEmployer);
    }

    public NewPeriodOfService withEmployerId(OrgUnitId value) {
        return new NewPeriodOfService(personId, validFrom, validTo, staffNumber, employmentType, grade, status,
                leaveReason, workPercent, contractEndDate, attributes, externalId, source, value, externalEmployer);
    }

    public NewPeriodOfService withExternalEmployer(ExternalEmployerCode value) {
        return new NewPeriodOfService(personId, validFrom, validTo, staffNumber, employmentType, grade, status,
                leaveReason, workPercent, contractEndDate, attributes, externalId, source, employerId, value);
    }
}
