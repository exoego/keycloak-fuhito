package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportPeriodOfServiceRow",
        description = "A period of service. It is matched by its ID in the system of `source`, whichever system "
        + "made "
                + "it, or by `id`. A row needs one of them.")
@JsonDeserialize(using = ImportRowReader.class)
public record ImportPeriodOfServiceRow(
        @Schema(
                description = "The name of the system that the row comes from. The default is the source of the "
                        + "document. A row by `id` with this and none of `externalId`, `personExternalId`, "
                        + "`employerExternalId`, and `continuesPeriodOfServiceExternalId` must give the `source` "
                        + "that " + "a read of the period of service has, or it fails with `import.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The ID of the period of service in that system.")
        String externalId,
        @Schema(description = "The username of the Keycloak user. A row needs this, `userId`, or "
                + "`personExternalId`, except for a stored period of service.")
        String username,
        @Schema(description = "The ID of the Keycloak user. Give this or `username`. A row with both fails with "
                + "`import.user_twice`.")
        String userId,
        @Schema(
                description = "The number that the legal entity gives to the person. It is used only when the "
                        + "period of service is created.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String staffNumber,
        @Schema(description = "The code of the employment type.")
        String employmentType,
        @Schema(description = "The code of the grade.")
        String grade,
        @Schema(ref = "EmploymentStatus", defaultValue = "ACTIVE")
        String status,
        @Schema(description = "The code of the leave reason. Only the status `ON_LEAVE` may have one.")
        String leaveReason,
        @Schema(
                description = "The share of full-time work in percent.",
                minimum = "0",
                exclusiveMinimum = true,
                maximum = "100")
        BigDecimal workPercent,
        @Schema(
                description = "The last day of the fixed-term contract. `null` for an indefinite contract.")
        LocalDate contractEndDate,
        @Schema(description = "Free values of the terms.")
        Map<String, Object> attributes,
        @Schema(
                description = "The first date of a new period of service. The default is the effective date. A row "
                        + "of a stored period of service can leave it out or give the start of the period of "
                        + "service, not of " + "its terms. Another date fails.")
        LocalDate validFrom,
        @Schema(description = "The first date on which the period of service no longer holds. `null` removes the "
        + "end of "
                + "a stored period of service.")
        LocalDate validTo,
        @Schema(description = "The code of the end reason. It is used only with an end.")
        String endReason,
        @Schema(description = "The external ID of the org unit that employs the person. It is a legal entity. "
                + "Leave it out when the realm has exactly one, or for an external employer. A stored period of "
                        + "service "
                + "keeps its employer, so the value must name that one.")
        String employerExternalId,
        @Schema(description = "The external ID of the person with the same source, for a person from the list "
                + "of people. It names a person with no Keycloak user too.")
        String personExternalId,
        @Schema(description = "The ID of the person, for a person with no external ID of the same source. Give "
                + "this or `personExternalId`, not both.")
        PersonId personId,
        @Schema(description = "The ID of the employer, for an employer with no external ID of the same source. "
                + "Give this or `employerExternalId`, not both.")
        OrgUnitId employerId,
        @Schema(description = "The ID of a stored period of service, for a row of a period of service with no "
        + "external ID. A "
                + "CSV export has it in every row. A new period of service has none.")
        PeriodOfServiceId id,
        @Schema(description = "The external ID of the period of service that this one continues after a transfer "
                + "between employers, with the same source. A new period of service gets the link. A stored one "
                        + "must "
                + "have the same. The one it continues must end by the start of this one.")
        String continuesPeriodOfServiceExternalId,
        @Schema(description = "The ID of the period of service that this one continues. Give this or "
                + "`continuesPeriodOfServiceExternalId`, not both.")
        PeriodOfServiceId continuesPeriodOfServiceId,
        @Schema(description = "The code of the employer outside the realm, a reference item of the kind "
                + "`EXTERNAL_EMPLOYER`, such as a staffing agency. Give this or the employer, not both. A new "
                + "period of service needs an active item. A stored period of service keeps its employer, so the "
                + "value must " + "name that one.")
        String externalEmployer,
        @Schema(hidden = true)
        Set<String> nullKeys) implements ImportRow {

    public ImportPeriodOfServiceRow(String source, String externalId, String username, String userId,
            String staffNumber, String employmentType, String grade, String status, String leaveReason,
            BigDecimal workPercent, LocalDate contractEndDate, Map<String, Object> attributes, LocalDate validFrom,
            LocalDate validTo, String endReason, String employerExternalId, String personExternalId, PersonId personId,
            OrgUnitId employerId, PeriodOfServiceId id, String continuesPeriodOfServiceExternalId,
            PeriodOfServiceId continuesPeriodOfServiceId, String externalEmployer) {
        this(source, externalId, username, userId, staffNumber, employmentType, grade, status, leaveReason,
                workPercent, contractEndDate, attributes, validFrom, validTo, endReason, employerExternalId,
                personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer, Set.of());
    }

    public ImportPeriodOfServiceRow(String source, String externalId, String username, String userId,
            String staffNumber, String employmentType, String grade, String status, String leaveReason,
            BigDecimal workPercent, LocalDate contractEndDate, Map<String, Object> attributes, LocalDate validFrom,
            LocalDate validTo, String endReason, String employerExternalId, String personExternalId, PersonId personId,
            OrgUnitId employerId, PeriodOfServiceId id, String continuesPeriodOfServiceExternalId,
            PeriodOfServiceId continuesPeriodOfServiceId) {
        this(source, externalId, username, userId, staffNumber, employmentType, grade, status, leaveReason,
                workPercent, contractEndDate, attributes, validFrom, validTo, endReason, employerExternalId,
                personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, null);
    }

    public ImportPeriodOfServiceRow(String source, String externalId, String username, String userId,
            String staffNumber, String employmentType, String grade, String status, String leaveReason,
            BigDecimal workPercent, Map<String, Object> attributes, LocalDate validFrom, LocalDate validTo,
            String endReason, String employerExternalId, String personExternalId, PersonId personId,
            OrgUnitId employerId, PeriodOfServiceId id, String continuesPeriodOfServiceExternalId,
            PeriodOfServiceId continuesPeriodOfServiceId) {
        this(source, externalId, username, userId, staffNumber, employmentType, grade, status, leaveReason,
                workPercent, null, attributes, validFrom, validTo, endReason, employerExternalId,
                personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId);
    }

    public ImportPeriodOfServiceRow(String source, String externalId, String username, String userId,
            String staffNumber, String employmentType, String grade, String status, String leaveReason,
            BigDecimal workPercent, Map<String, Object> attributes, LocalDate validFrom, LocalDate validTo,
            String endReason, String employerExternalId, String personExternalId, PersonId personId,
            OrgUnitId employerId, PeriodOfServiceId id) {
        this(source, externalId, username, userId, staffNumber, employmentType, grade, status, leaveReason,
                workPercent, null, attributes, validFrom, validTo, endReason, employerExternalId,
                personExternalId, personId, employerId, id, null, null);
    }

    /**
     * Makes a row that names no employer.
     *
     * @param source the name of the system that the row comes from, or null
     * @param externalId the ID of the period of service in that system
     * @param username the username of the user, or null
     * @param userId the ID of the user, or null
     * @param staffNumber the staff number, or null
     * @param employmentType the code of the employment type, or null
     * @param grade the code of the grade, or null
     * @param status the status, or null
     * @param workPercent the share of full-time work in percent, or null
     * @param attributes free values, or null
     * @param validFrom the first date of the period of service, or null
     * @param validTo the first date on which the period of service no longer holds, or null
     * @param endReason the code of the end reason, or null
     */
    public ImportPeriodOfServiceRow(String source, String externalId, String username, String userId,
            String staffNumber, String employmentType, String grade, String status, BigDecimal workPercent,
            Map<String, Object> attributes, LocalDate validFrom, LocalDate validTo, String endReason) {
        this(source, externalId, username, userId, staffNumber, employmentType, grade, status, null,
                workPercent, null, attributes, validFrom, validTo, endReason, null, null, null, null, null, null,
                null);
    }
}
