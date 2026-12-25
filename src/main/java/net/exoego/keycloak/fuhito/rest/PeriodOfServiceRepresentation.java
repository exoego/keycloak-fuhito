package net.exoego.keycloak.fuhito.rest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.service.PeriodOfServiceView;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.NewPeriodOfService;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "PeriodOfService",
        description = "A request to start a period of service gives the first terms in the fields of the period of "
        + "service "
                + "itself. It names the person by `personId`, by `userId`, or by both of the same person. A "
                + "response gives the terms of every period in `terms`.",
        requiredProperties = {"validFrom"})
public record PeriodOfServiceRepresentation(
        @Schema(readOnly = true)
        PeriodOfServiceId id,
        @Schema(
                description = "The version of the period of service. A new period of service has 1. Each write counts "
                        + "it up by one, " + "also a change of the terms or of an ID of another system.",
                readOnly = true)
        Long version,
        @Schema(description = "The ID of the employment that holds the period of service. `GET /employments/{id}` "
                + "reads it with every period of service of the person at the employer.", readOnly = true)
        EmploymentId employmentId,
        @Schema(
                description = "The ID of the person. A request gives this, `userId`, or both. Both must name the "
                        + "same person, or the request fails with 400 and `invalid.mismatch`.")
        PersonId personId,
        @Schema(
                description = "The ID of the Keycloak user that the person is linked to. A request can give it in "
                        + "place of `personId`. The person of the user is then used, and created when the user has "
                        + "none. A read of a person with a user has both, and a request made from a read works. With "
                        + "`personId`, the user must be the one of that person.")
        String userId,
        @Schema(
                description = "The ID of the org unit that employs the person. It is a legal entity on the first "
                        + "date of the period of service, and it never changes. A request can leave it out when the "
                        + "realm has exactly one legal entity on that date. It is missing for an external "
                        + "employer.")
        OrgUnitId employerId,
        @Schema(
                description = "The code of the employer outside the realm, such as a staffing agency or a "
                        + "contractor. It is a reference item of the kind `EXTERNAL_EMPLOYER`, and it never "
                        + "changes. A request gives this or `employerId`, not both. A new period of service needs an "
                        + "active " + "item.")
        String externalEmployer,
        @Schema(description = "The first date of the period of service.")
        LocalDate validFrom,
        @Schema(description = "The first date after the period of service. It is missing for no end.")
        LocalDate validTo,
        @Schema(
                description = "The number that the employer gives to the person. It is the number of the "
                        + "employment. A new period of service joins the employment of the person with the number at "
                        + "the employer, or starts one. A new period of service with no number starts an employment "
                        + "of its own.", maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String staffNumber,
        @Schema(description = "The code of the end reason. Only a period of service with an end has one.",
        readOnly = true) String endReason,
        @Schema(
                description = "The ID of the period of service in the system that `source` names. A write stores it "
                        + "as the "
                        + "ID of that system, in place of the one that the system had. A read gives every ID in "
                        + "`externalIds`.",
                maxLength = 255, writeOnly = true)
        String externalId,
        @Schema(
                description = "The name of the system that made the period of service. A create sets it, and it never "
                        + "changes. With `externalId`, it names the system of that ID.",
                maxLength = 64, pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(
                description = "Every ID that a system has for the period of service. The one of `source` comes first, "
                        + "then " + "the others by system.",
                readOnly = true)
        List<ExternalIdPairRepresentation> externalIds,
        @Schema(
                description = "The ID of the period of service that this one continues after a transfer to another "
                        + "employer.",
                readOnly = true)
        PeriodOfServiceId continuesPeriodOfServiceId,
        @Schema(description = "The code of the first employment type.", writeOnly = true)
        String employmentType,
        @Schema(description = "The code of the first grade.", writeOnly = true)
        String grade,
        @Schema(
                description = "The first status.", ref = "EmploymentStatus", defaultValue = "ACTIVE", writeOnly = true)
        String status,
        @Schema(description = "The code of the first leave reason.", writeOnly = true)
        String leaveReason,
        @Schema(
                description = "The first share of full-time work in percent.", minimum = "0", exclusiveMinimum = true,
                maximum = "100", writeOnly = true)
        BigDecimal workPercent,
        @Schema(
                description = "The last day of the first fixed-term contract. Leave it out for an indefinite "
                        + "contract.",
                writeOnly = true)
        LocalDate contractEndDate,
        @Schema(description = "The first free values.", writeOnly = true)
        Map<String, Object> attributes,
        @Schema(description = "The terms of each period, oldest first.", readOnly = true)
        List<Terms> terms) {

    @Schema(
            name = "PeriodOfServiceTerms", description = "The conditions of a period of service for a period.",
            requiredProperties = {"version", "validFrom"})
    public record Terms(
            @Schema(description = "The version of the period of service that the caller read.", writeOnly = true)
            Long version,
            @Schema(description = "The first date of these conditions.")
            LocalDate validFrom,
            @Schema(
                    description = "The first date after these conditions. It is missing for no end. A change of the "
                            + "terms with another value than the end of the terms on its `validFrom` fails with 400 "
                            + "and `invalid.value_fixed`.",
                    readOnly = true)
            LocalDate validTo,
            @Schema(description = "The code of the employment type.")
            String employmentType,
            @Schema(description = "The code of the grade.")
            String grade,
            @Schema(ref = "EmploymentStatus", defaultValue = "ACTIVE")
            String status,
            @Schema(description = "The code of the leave reason. Only the status `ON_LEAVE` may have one.")
            String leaveReason,
            @Schema(
                    description = "The share of full-time work in percent.", minimum = "0", exclusiveMinimum = true,
                    maximum = "100")
            BigDecimal workPercent,
            @Schema(
                    description = "The last day of the fixed-term contract in force. It is missing for an "
                            + "indefinite contract. A renewal is new terms with a later date. It does not end the "
                            + "period of service.")
            LocalDate contractEndDate,
            @Schema(description = "Free values that the realm defines.")
            Map<String, Object> attributes) implements Versioned {

        // The fields that only a response fills.
        static final List<String> READ_ONLY = List.of("validTo");
    }

    /**
     * Builds the representation of a period of service.
     *
     * @param view the period of service with its terms
     * @param ids the IDs that systems have for the period of service
     * @return the representation
     */
    public static PeriodOfServiceRepresentation ofView(PeriodOfServiceView view, ExternalIdLists ids) {
        var e = view.periodOfService();
        return new PeriodOfServiceRepresentation(e.id(), e.version(),
                e.employmentId(), e.personId(), KeycloakId.textOf(e.userId()),
                e.employer().legalEntityId(), RefItemCode.textOf(view.externalEmployer()),
                e.period().from(), e.period().to(), StaffNumber.textOf(e.staffNumber()),
                RefItemCode.textOf(view.endReason()), null,
                SourceSystem.textOf(e.source()),
                ExternalIdPairRepresentation.ofIds(ids.ofResource(e.id(), e.source())),
                e.continuesPeriodOfServiceId(),
                null, null, null, null, null, null, null, view.terms().stream()
                        .map(t -> new Terms(null, t.terms().period().from(), t.terms().period().to(),
                                RefItemCode.textOf(t.employmentType()), RefItemCode.textOf(t.grade()),
                                t.terms().status().name(), RefItemCode.textOf(t.leaveReason()),
                                Numbers.plainDecimal(t.terms().workPercent()), t.terms().contractEndDate(),
                                t.terms().attributes()))
                        .toList());
    }

    NewPeriodOfService toNewPeriodOfService(PersonId person) {
        return new NewPeriodOfService(person, validFrom, validTo,
                StaffNumber.ofOptionalField("staffNumber", staffNumber),
                CodeKind.EMPLOYMENT_TYPE.ofOptionalField("employmentType", employmentType),
                CodeKind.GRADE.ofOptionalField("grade", grade),
                Checks.optionalEnum("status", EmploymentStatus.class, status, null),
                CodeKind.LEAVE_REASON.ofOptionalField("leaveReason", leaveReason), workPercent, contractEndDate,
                attributes, ExternalId.ofOptionalField("externalId", externalId),
                SourceSystem.ofOptionalField("source", source), employerId,
                CodeKind.EXTERNAL_EMPLOYER.ofOptionalField("externalEmployer", externalEmployer));
    }

}
