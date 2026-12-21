package net.exoego.keycloak.fuhito.rest;

import java.math.BigDecimal;
import java.time.LocalDate;

import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.service.AssignmentValues;
import net.exoego.keycloak.fuhito.service.NewPeriodOfService;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "Staff",
        description = "A request to add a person to an org unit in one call, and its response. The request starts "
                + "a period of service and adds its first assignment.",
        requiredProperties = {"orgUnitId", "validFrom"})
public record StaffRepresentation(
        @Schema(
                description = "The ID of the person. Give this, `userId`, or both. Both must name the same person, "
                        + "or the request fails with 400 and `invalid.mismatch`.",
                writeOnly = true)
        PersonId personId,
        @Schema(
                description = "The ID of the Keycloak user, in place of `personId`. The person of the user is used, "
                        + "and created when the user has none. With `personId`, the user must be the one of that "
                        + "person.",
                writeOnly = true)
        String userId,
        @Schema(
                description = "The ID of the org unit that employs the person. Leave it out when the realm has "
                        + "exactly one legal entity, or for an external employer.",
                writeOnly = true)
        OrgUnitId employerId,
        @Schema(
                description = "The code of the employer outside the realm, a reference item of the kind "
                        + "`EXTERNAL_EMPLOYER`. Give this or `employerId`, not both.",
                writeOnly = true)
        String externalEmployer,
        @Schema(writeOnly = true)
        OrgUnitId orgUnitId,
        @Schema(
                description = "The first date of the period of service and of the assignment.",
                writeOnly = true)
        LocalDate validFrom,
        @Schema(description = "The first date after both.", writeOnly = true)
        LocalDate validTo,
        @Schema(
                description = "The number that the employer gives to the person.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$",
                writeOnly = true)
        String staffNumber,
        @Schema(description = "The code of the employment type.", writeOnly = true)
        String employmentType,
        @Schema(description = "The code of the grade.", writeOnly = true)
        String grade,
        @Schema(
                description = "The share of full-time work in percent.",
                minimum = "0",
                exclusiveMinimum = true,
                maximum = "100",
                writeOnly = true)
        BigDecimal workPercent,
        @Schema(
                description = "The last day of the fixed-term contract. Leave it out for an indefinite contract.",
                writeOnly = true)
        LocalDate contractEndDate,
        @Schema(description = "The code of the job title.", writeOnly = true)
        String jobTitle,
        @Schema(description = "The code of the occupation.", writeOnly = true)
        String occupation,
        @Schema(
                description = "The code of the work location. Leave it out to take the one of the org unit.",
                writeOnly = true)
        String workLocation,
        @Schema(
                description = "The code of the cost center. Leave it out to take the one of the org unit.",
                writeOnly = true)
        String costCenter,
        @Schema(description = "True when the person leads the org unit.", defaultValue = "false", writeOnly = true)
        Boolean head,
        @Schema(description = "False when this is not the main assignment.", defaultValue = "true", writeOnly = true)
        Boolean primary,
        @Schema(readOnly = true)
        PeriodOfServiceRepresentation periodOfService,
        @Schema(readOnly = true)
        AssignmentRepresentation assignment) {

    NewPeriodOfService toNewPeriodOfService(PersonId person) {
        return new NewPeriodOfService(person, validFrom, validTo,
                StaffNumber.ofOptionalField("staffNumber", staffNumber),
                CodeKind.EMPLOYMENT_TYPE.ofOptionalField("employmentType", employmentType),
                CodeKind.GRADE.ofOptionalField("grade", grade), null, null, workPercent, contractEndDate, null, null,
                null, employerId, CodeKind.EXTERNAL_EMPLOYER.ofOptionalField("externalEmployer", externalEmployer));
    }

    // The first assignment of a new period of service is its primary one unless the request says otherwise.
    AssignmentValues toAssignment(PeriodOfServiceId periodOfServiceId) {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom, validTo,
                CodeKind.JOB_TITLE.ofOptionalField("jobTitle", jobTitle),
                CodeKind.OCCUPATION.ofOptionalField("occupation", occupation), null,
                CodeKind.WORK_LOCATION.ofOptionalField("workLocation", workLocation),
                CodeKind.COST_CENTER.ofOptionalField("costCenter", costCenter), head,
                primary == null || primary, null, null, null, null, null, null);
    }

    static StaffRepresentation ofParts(PeriodOfServiceRepresentation periodOfService,
            AssignmentRepresentation assignment) {
        return new StaffRepresentation(null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, periodOfService, assignment);
    }
}
