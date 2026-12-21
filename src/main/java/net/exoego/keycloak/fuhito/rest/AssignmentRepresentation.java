package net.exoego.keycloak.fuhito.rest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.service.AssignmentValues;
import net.exoego.keycloak.fuhito.service.AssignmentView;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "Assignment",
        description = "A request to add an assignment gives the first details in the fields of the assignment "
                + "itself. A response gives the details of every period in `periods`.",
        requiredProperties = {"periodOfServiceId", "orgUnitId", "validFrom"})
public record AssignmentRepresentation(
        @Schema(readOnly = true)
        AssignmentId id,
        @Schema(
                description = "The version of the assignment. A new assignment has 1. Each write counts it up by one, "
                        + "also a change of a period or of an ID of another system.",
                readOnly = true)
        Long version,
        PeriodOfServiceId periodOfServiceId,
        @Schema(description = "The ID of the Keycloak user of the period of service.", readOnly = true)
        String userId,
        OrgUnitId orgUnitId,
        @Schema(description = "The first date of the assignment.")
        LocalDate validFrom,
        @Schema(description = "The first date after the assignment. It is missing for no end.")
        LocalDate validTo,
        @Schema(
                description = "The ID of the assignment in the system that `source` names. A write stores it as the "
                        + "ID of that system, in place of the one that the system had. A read gives every ID in "
                        + "`externalIds`.",
                maxLength = 255,
                writeOnly = true)
        String externalId,
        @Schema(
                description = "The name of the system that made the assignment. A create sets it, and it never "
                        + "changes. With `externalId`, it names the system of that ID.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(
                description = "Every ID that a system has for the assignment. The one of `source` comes first, then "
                        + "the others by system.",
                readOnly = true)
        List<ExternalIdPairRepresentation> externalIds,
        @Schema(
                description = "The assignments of the same person, in any of the person's periods of service, whose "
                        + "`validTo` is the `validFrom` of this one and that have the same primary flag, by "
                        + "`assignmentId`. A move to another org unit gives the old assignment, and so do a transfer "
                        + "and a merger of employers. Two posts can also end and start on one day with no tie "
                        + "between them, so this states only the dates. A gap gives none. It is missing when there "
                        + "is none. A read works it out from the other assignments, and a write never stores it. A "
                        + "write that changes the list of another assignment counts up the version of that one, and "
                        + "the change log gets a propagated change of it. A create may leave it out. A create that gives another list than the one that the new "
                        + "assignment gets fails with 400 and `invalid.value_fixed`, and writes nothing.",
                readOnly = true)
        List<EndedAssignmentRepresentation> endedOnStart,
        @Schema(description = "The code of the first job title.", writeOnly = true)
        String jobTitle,
        @Schema(description = "The code of the first occupation.", writeOnly = true)
        String occupation,
        @Schema(description = "The code of the first assignment kind.", writeOnly = true)
        String kind,
        @Schema(
                description = "The code of the first work location. Leave it out to take the one of the org unit.",
                writeOnly = true)
        String workLocation,
        @Schema(
                description = "The code of the first cost center. Leave it out to take the one of the org unit.",
                writeOnly = true)
        String costCenter,
        @Schema(description = "Whether the person leads the org unit at first.", writeOnly = true)
        Boolean head,
        @Schema(description = "Whether this is the main assignment at first.", writeOnly = true)
        Boolean primary,
        @Schema(
                description = "True to take the primary flag away from other assignments of the period of service for "
                        + "the " + "same dates. Each of them gets an entry of its own in the change log. True needs "
                        + "`primary` true. Without it, the request fails with `assignment.switch_primary_unused`.",
                writeOnly = true)
        Boolean switchPrimary,
        @Schema(
                description = "The first share of the person's work in percent.",
                minimum = "0",
                exclusiveMinimum = true,
                maximum = "100",
                writeOnly = true)
        BigDecimal allocationPercent,
        @Schema(description = "The first position among the members of the org unit.", writeOnly = true)
        Integer displayOrder,
        @Schema(description = "The first free values.", writeOnly = true)
        Map<String, Object> attributes,
        @Schema(description = "The details of each period, oldest first.", readOnly = true)
        List<Details> periods) {

    @Schema(
            name = "AssignmentDetails",
            description = "The details of an assignment for a period.",
            requiredProperties = {"version", "validFrom"})
    public record Details(
            @Schema(description = "The version of the assignment that the caller read.", writeOnly = true)
            Long version,
            @Schema(description = "The first date of these details.")
            LocalDate validFrom,
            @Schema(
                    description = "The first date after these details. It is missing for no end. A change of the "
                            + "details with another value than the end of the details on its `validFrom` fails with "
                            + "400 and `invalid.value_fixed`.",
                    readOnly = true)
            LocalDate validTo,
            @Schema(description = "The code of the job title.")
            String jobTitle,
            @Schema(description = "The code of the occupation.")
            String occupation,
            @Schema(description = "The code of the assignment kind.")
            String kind,
            @Schema(
                    description = "The code of the work location of the assignment itself. Leave it out to take the "
                            + "one of the org unit.")
            String workLocation,
            @Schema(
                    description = "The code of the cost center of the assignment itself. Leave it out to take the "
                            + "one of the org unit.")
            String costCenter,
            @Schema(
                    description = "The code of the work location that applies. It is the one of the assignment, "
                            + "else the one of the org unit, else the one of the nearest unit above it in the default "
                            + "hierarchy. It is read on the date of the period nearest to today. A change of the "
                            + "details fails with 400 and `invalid.value_fixed` when this is not the value of the "
                            + "details on its `validFrom`.",
                    readOnly = true)
            String effectiveWorkLocation,
            @Schema(
                    description = "The code of the cost center that applies. It is the one of the assignment, else "
                            + "the one of the org unit, else the one of the nearest unit above it in the default "
                            + "hierarchy. It is read on the date of the period nearest to today. A change of the "
                            + "details fails with 400 and `invalid.value_fixed` when this is not the value of the "
                            + "details on its `validFrom`.",
                    readOnly = true)
            String effectiveCostCenter,
            @Schema(description = "True when the person leads the org unit.")
            Boolean head,
            @Schema(description = "True when this is the main assignment of the period of service.")
            Boolean primary,
            @Schema(
                    description = "True to take the primary flag away from other assignments of the period of service "
                            + "for "
                            + "the same dates. Each of them gets an entry of its own in the change log. True needs "
                            + "`primary` true. Without it, the request fails with "
                            + "`assignment.switch_primary_unused`.",
                    writeOnly = true)
            Boolean switchPrimary,
            @Schema(
                    description = "The share of the person's work in percent.",
                    minimum = "0",
                    exclusiveMinimum = true,
                    maximum = "100")
            BigDecimal allocationPercent,
            @Schema(description = "The position among the members of the org unit, lowest first.")
            Integer displayOrder,
            @Schema(description = "Free values that the realm defines.")
            Map<String, Object> attributes) implements Versioned {

        // The fields that only a response fills.
        static final List<String> READ_ONLY = List.of("validTo", "effectiveWorkLocation", "effectiveCostCenter");

        AssignmentValues toValues() {
            return new AssignmentValues(null, null, validFrom, null,
                    CodeKind.JOB_TITLE.ofOptionalField("jobTitle", jobTitle),
                    CodeKind.OCCUPATION.ofOptionalField("occupation", occupation),
                    CodeKind.ASSIGNMENT_KIND.ofOptionalField("kind", kind),
                    CodeKind.WORK_LOCATION.ofOptionalField("workLocation", workLocation),
                    CodeKind.COST_CENTER.ofOptionalField("costCenter", costCenter), head, primary,
                    switchPrimary, allocationPercent, displayOrder, attributes, null, null);
        }
    }

    static AssignmentRepresentation ofView(AssignmentView view, ExternalIdLists ids) {
        var first = view.rows().getFirst().row();
        return new AssignmentRepresentation(view.assignmentId(), first.version(),
                first.periodOfServiceId(), KeycloakId.textOf(view.userId()), first.orgUnitId(),
                view.period().from(), view.period().to(), null,
                SourceSystem.textOf(first.source()),
                        ExternalIdPairRepresentation.ofIds(ids.ofResource(view.assignmentId(), first.source())),
                EndedAssignmentRepresentation.ofLastRows(view.endedOnStart()), null, null, null, null, null, null, null,
                null, null, null, null, view.rows().stream()
                        .map(r -> new Details(null, r.row().period().from(), r.row().period().to(),
                                RefItemCode.textOf(r.jobTitle()), RefItemCode.textOf(r.occupation()),
                                RefItemCode.textOf(r.kind()), RefItemCode.textOf(r.places().workLocation()),
                                RefItemCode.textOf(r.places().costCenter()),
                                RefItemCode.textOf(r.places().effectiveWorkLocation()),
                                RefItemCode.textOf(r.places().effectiveCostCenter()), r.row().head(), r.row().primary(),
                                null,
                                Numbers.plainDecimal(r.row().allocationPercent()), r.row().displayOrder(),
                                r.row().attributes()))
                        .toList());
    }

    AssignmentValues toValues() {
        return new AssignmentValues(periodOfServiceId, orgUnitId, validFrom,
                validTo, CodeKind.JOB_TITLE.ofOptionalField("jobTitle", jobTitle),
                CodeKind.OCCUPATION.ofOptionalField("occupation", occupation),
                CodeKind.ASSIGNMENT_KIND.ofOptionalField("kind", kind),
                CodeKind.WORK_LOCATION.ofOptionalField("workLocation", workLocation),
                CodeKind.COST_CENTER.ofOptionalField("costCenter", costCenter), head, primary,
                switchPrimary,
                allocationPercent, displayOrder, attributes, ExternalId.ofOptionalField("externalId", externalId),
                SourceSystem.ofOptionalField("source", source));
    }

}
