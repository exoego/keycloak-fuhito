package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;

/** The values of an import row of a period of service that a test gives by name. */
record ImportPeriodOfServiceRowBuilder(
        String source,
        String externalId,
        String username,
        String userId,
        String staffNumber,
        String employmentType,
        String grade,
        String status,
        BigDecimal workPercent,
        LocalDate contractEndDate,
        Map<String, Object> attributes,
        LocalDate validFrom,
        LocalDate validTo,
        String endReason,
        String employerExternalId,
        String personExternalId,
        PersonId personId,
        OrgUnitId employerId,
        PeriodOfServiceId id,
        String continuesPeriodOfServiceExternalId,
        PeriodOfServiceId continuesPeriodOfServiceId,
        String externalEmployer) {

    ImportPeriodOfServiceRowBuilder withSource(String value) {
        return new ImportPeriodOfServiceRowBuilder(value, externalId, username, userId, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withExternalId(String value) {
        return new ImportPeriodOfServiceRowBuilder(source, value, username, userId, staffNumber, employmentType, grade,
                status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason, employerExternalId,
                personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withUsername(String value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, value, userId, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withUserId(String value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, value, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withStaffNumber(String value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, value, employmentType, grade,
                status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason, employerExternalId,
                personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withEmploymentType(String value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, value, grade,
                status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason, employerExternalId,
                personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withGrade(String value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                value, status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withStatus(String value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, value, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withWorkPercent(BigDecimal value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, status, value, contractEndDate, attributes, validFrom, validTo, endReason, employerExternalId,
                personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withContractEndDate(LocalDate value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, status, workPercent, value, attributes, validFrom, validTo, endReason, employerExternalId,
                personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withAttributes(Map<String, Object> value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, value, validFrom, validTo, endReason, employerExternalId,
                personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withValidFrom(LocalDate value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, attributes, value, validTo, endReason, employerExternalId,
                personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withValidTo(LocalDate value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, attributes, validFrom, value, endReason,
                employerExternalId, personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withEndReason(String value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, attributes, validFrom, validTo, value, employerExternalId,
                personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withEmployerExternalId(String value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason, value,
                personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withPersonExternalId(String value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, value, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withPersonId(PersonId value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, personExternalId, value, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withEmployerId(OrgUnitId value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, personExternalId, personId, value, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withId(PeriodOfServiceId value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, personExternalId, personId, employerId, value, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withContinuesPeriodOfServiceExternalId(String value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, personExternalId, personId, employerId, id, value, continuesPeriodOfServiceId,
                externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withContinuesPeriodOfServiceId(PeriodOfServiceId value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                value, externalEmployer);
    }

    ImportPeriodOfServiceRowBuilder withExternalEmployer(String value) {
        return new ImportPeriodOfServiceRowBuilder(source, externalId, username, userId, staffNumber, employmentType,
                grade, status, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, value);
    }

    ImportPeriodOfServiceRow toRow() {
        return new ImportPeriodOfServiceRow(source, externalId, username, userId, staffNumber, employmentType, grade,
                status, null, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer, Set.of());
    }
}
