package net.exoego.keycloak.fuhito.rest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.service.Member;
import net.exoego.keycloak.fuhito.service.MembershipService;
import net.exoego.keycloak.fuhito.service.OrgUnitState;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "Member",
        description = "One assignment of one person on one date.",
        requiredProperties = {"assignmentId", "periodOfServiceId", "personId", "seconded", "orgUnitId", "orgUnitName",
        "validFrom", "head", "primary", "displayOrder", "status"})
public record MemberRepresentation(
        String assignmentId,
        @Schema(description = "The version of the assignment.", readOnly = true)
        Long version,
        String periodOfServiceId,
        @Schema(description = "The ID of the person.")
        String personId,
        @Schema(description = "The ID of the Keycloak user that the person is linked to.")
        String userId,
        @Schema(description = "The ID of the org unit that employs the person. It is missing for an external "
                + "employer.")
        String employerId,
        @Schema(description = "The code of the external employer that employs the person.")
        String externalEmployer,
        @Schema(
                description = "True when the person works outside the employer. The org unit then belongs to "
                        + "another legal entity on the date. A unit belongs to the legal entity that it is, else to "
                        + "the nearest legal entity above it in the default hierarchy. A unit that belongs to none, "
                        + "such as a rollup unit or a lateral root, gives no secondment. An external employer gives "
                        + "none either.")
        boolean seconded,
        @Schema(description = "The number that the employer gives to the person.")
        String staffNumber,
        String orgUnitId,
        @Schema(description = "The name of the org unit on the date, in the language of the request.")
        String orgUnitName,
        @Schema(description = "The units from the root down to the org unit. Only present when asked for.")
        List<PathEntry> orgUnitPath,
        @Schema(description = "The first date of these details of the assignment.")
        LocalDate validFrom,
        @Schema(description = "The first date after these details. It is missing for no end.")
        LocalDate validTo,
        @Schema(description = "The code of the job title.")
        String jobTitle,
        @Schema(description = "The code of the occupation.")
        String occupation,
        @Schema(description = "The code of the assignment kind.")
        String kind,
        @Schema(description = "The code of the work location of the assignment itself.")
        String workLocation,
        @Schema(description = "The code of the cost center of the assignment itself.")
        String costCenter,
        @Schema(
                description = "The code of the work location that applies on the date. It is the one of the "
                        + "assignment, else the one of the org unit, else the one of the nearest unit above it in the "
                        + "default hierarchy.")
        String effectiveWorkLocation,
        @Schema(
                description = "The code of the cost center that applies on the date. It is the one of the "
                        + "assignment, else the one of the org unit, else the one of the nearest unit above it in the "
                        + "default hierarchy.")
        String effectiveCostCenter,
        @Schema(description = "True when the person leads the org unit.")
        boolean head,
        @Schema(description = "True when this is the main assignment of the period of service.")
        boolean primary,
        @Schema(
                description = "The share of the person's work in percent.",
                minimum = "0",
                exclusiveMinimum = true,
                maximum = "100")
        BigDecimal allocationPercent,
        @Schema(description = "The position among the members of the org unit, lowest first.")
        int displayOrder,
        @Schema(description = "Free values that the realm defines.")
        Map<String, Object> attributes,
        @Schema(
                description = "The assignments of the same person, in any of the person's periods of service, whose "
                        + "`validTo` is the first date of the whole assignment and that have the same primary flag, "
                        + "by `assignmentId`. A move gives the old assignment, and so do a transfer and a merger of "
                        + "employers. A gap gives none. It is missing when there is none.")
        List<EndedAssignmentRepresentation> endedOnStart,
        @Schema(description = "The code of the employment type on the date.")
        String employmentType,
        @Schema(description = "The code of the grade on the date.")
        String grade,
        @Schema(ref = "EmploymentStatus")
        String status,
        @Schema(
                description = "The share of full-time work on the date in percent.",
                minimum = "0",
                exclusiveMinimum = true,
                maximum = "100")
        BigDecimal workPercent) {

    @Schema(
            name = "PathEntry",
            description = "One org unit on the way from the root.",
            requiredProperties = {"id", "name"})
    public record PathEntry(
            String id,
            @Schema(description = "The name of the org unit on the date, in the language of the request.")
            String name) {

        static PathEntry ofState(OrgUnitState state, Locale language) {
            return new PathEntry(state.unit().id().value(), state.version().names().valueIn(language).name());
        }
    }

    // The assignments that end on the start of every member of a list are read with one query.
    static List<MemberRepresentation> ofMembers(List<Member> members, Locale language, MembershipService membership) {
        Map<AssignmentId, List<Assignment>> endedOnStart = membership.endedOnStart(members);
        return members.stream().map(member -> ofMember(member, language, endedOnStart)).toList();
    }

    private static MemberRepresentation ofMember(Member member, Locale language,
            Map<AssignmentId, List<Assignment>> endedOnStart) {
        var row = member.assignment();
        var terms = member.terms();
        return new MemberRepresentation(row.assignmentId().value(), row.version(), row.periodOfServiceId().value(),
                member.periodOfService().personId().value(),
                KeycloakId.textOf(member.periodOfService().userId()),
                ExtensionId.textOf(member.periodOfService().employer().legalEntityId()),
                RefItemCode.textOf(member.externalEmployer()),
                member.seconded(),
                StaffNumber.textOf(member.periodOfService().staffNumber()), row.orgUnitId().value(),
                member.orgUnit().version().names().valueIn(language).name(), member.orgUnitPath() == null ? null
                        : member.orgUnitPath().stream().map(unit -> PathEntry.ofState(unit, language)).toList(),
                row.period().from(), row.period().to(),
                RefItemCode.textOf(member.jobTitle()), RefItemCode.textOf(member.occupation()),
                RefItemCode.textOf(member.kind()), RefItemCode.textOf(member.places().workLocation()),
                RefItemCode.textOf(member.places().costCenter()),
                RefItemCode.textOf(member.places().effectiveWorkLocation()),
                RefItemCode.textOf(member.places().effectiveCostCenter()), row.head(), row.primary(),
                Numbers.plainDecimal(row.allocationPercent()), row.displayOrder(), row.attributes(),
                EndedAssignmentRepresentation.ofLastRows(endedOnStart.getOrDefault(row.assignmentId(), List.of())),
                RefItemCode.textOf(member.employmentType()), RefItemCode.textOf(member.grade()), terms.status().name(),
                Numbers.plainDecimal(terms.workPercent()));
    }
}
