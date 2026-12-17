package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportAssignmentRow",
        description = "An assignment. It is matched by its ID in the system of `source`, whichever system made "
                + "it, or by `id`. A row needs one of them. A new assignment names its period of service and its "
                + "org " + "unit.")
@JsonDeserialize(using = ImportRowReader.class)
public record ImportAssignmentRow(
        @Schema(
                description = "The name of the system that the row comes from. The default is the source of the "
                        + "document. A row by `id` with this and none of `externalId`, "
                        + "`periodOfServiceExternalId`, and "
                        + "`orgUnitExternalId` must give the `source` that a read of the assignment has, or it "
                        + "fails with `import.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The ID of the assignment in that system.")
        String externalId,
        @Schema(description = "The external ID of the period of service with the same source. A row of a stored "
                + "assignment that leaves out the period of service keeps the one that is stored.")
        String periodOfServiceExternalId,
        @Schema(description = "The external ID of the org unit with the same source. A row of a stored "
                + "assignment that leaves out the org unit keeps the one that is stored.")
        String orgUnitExternalId,
        @Schema(description = "The code of the job title.")
        String jobTitle,
        @Schema(description = "The code of the occupation.")
        String occupation,
        @Schema(description = "The code of the assignment kind.")
        String kind,
        @Schema(description = "True when the person leads the org unit.", defaultValue = "false")
        Boolean head,
        @Schema(description = "True when this is the main assignment of the period of service.",
        defaultValue = "false") Boolean primary,
        @Schema(
                description = "The share of the person's work in percent.",
                minimum = "0",
                exclusiveMinimum = true,
                maximum = "100")
        BigDecimal allocationPercent,
        @Schema(description = "The position among the members of the org unit.", defaultValue = "0")
        Integer displayOrder,
        @Schema(description = "Free values that the realm defines.")
        Map<String, Object> attributes,
        @Schema(
                description = "The first date of a new assignment. The default is the effective date. A row "
                        + "of a stored assignment can leave it out or give the start of the whole assignment, "
                        + "not of its details. Another date fails.")
        LocalDate validFrom,
        @Schema(
                description = "The first date on which the assignment no longer holds. The default is the end "
                        + "of the period of service. `null` gives a stored assignment the end of its period of "
                        + "service.")
        LocalDate validTo,
        @Schema(description = "The ID of the period of service, for a period of service with no external ID of "
        + "the same "
                + "source. Give this or `periodOfServiceExternalId`, not both.")
        PeriodOfServiceId periodOfServiceId,
        @Schema(description = "The ID of the org unit, for an org unit with no external ID of the same source. "
                + "Give this or `orgUnitExternalId`, not both.")
        OrgUnitId orgUnitId,
        @Schema(description = "The ID of a stored assignment, for a row of an assignment with no external ID. A "
                + "CSV export has it in every row. A new assignment has none.")
        AssignmentId id,
        @Schema(description = "The code of the work location. With none, the one of the org unit applies.")
        String workLocation,
        @Schema(description = "The code of the cost center. With none, the one of the org unit applies.")
        String costCenter,
        @Schema(hidden = true)
        Set<String> nullKeys) implements ImportRow {

    ImportAssignmentRow(String source, String externalId, String periodOfServiceExternalId, String orgUnitExternalId,
            String jobTitle, String occupation, String kind, Boolean head, Boolean primary,
            BigDecimal allocationPercent, Integer displayOrder, Map<String, Object> attributes, LocalDate validFrom,
            LocalDate validTo, PeriodOfServiceId periodOfServiceId, OrgUnitId orgUnitId, AssignmentId id,
            String workLocation, String costCenter) {
        this(source, externalId, periodOfServiceExternalId, orgUnitExternalId, jobTitle, occupation, kind, head,
                primary,
                allocationPercent, displayOrder, attributes, validFrom, validTo, periodOfServiceId, orgUnitId, id,
                workLocation, costCenter, Set.of());
    }

    ImportAssignmentRow(String source, String externalId, String periodOfServiceExternalId, String orgUnitExternalId,
            String jobTitle, String occupation, String kind, Boolean head, Boolean primary,
            BigDecimal allocationPercent, Integer displayOrder, Map<String, Object> attributes, LocalDate validFrom,
            LocalDate validTo, PeriodOfServiceId periodOfServiceId, OrgUnitId orgUnitId, AssignmentId id) {
        this(source, externalId, periodOfServiceExternalId, orgUnitExternalId, jobTitle, occupation, kind, head,
                primary, allocationPercent, displayOrder, attributes, validFrom, validTo, periodOfServiceId,
                orgUnitId, id, null, null);
    }

    /**
     * Makes a row that names the period of service and the org unit by external ID.
     *
     * @param source the name of the system that the row comes from, or null
     * @param externalId the ID of the assignment in that system
     * @param periodOfServiceExternalId the external ID of the period of service
     * @param orgUnitExternalId the external ID of the org unit
     * @param jobTitle the code of the job title, or null
     * @param occupation the code of the occupation, or null
     * @param kind the code of the assignment kind, or null
     * @param head true when the person leads the org unit, or null
     * @param primary true when this is the main assignment of the period of service, or null
     * @param allocationPercent the share of the person's work in percent, or null
     * @param displayOrder the position among the members of the org unit, or null
     * @param attributes free values, or null
     * @param validFrom the first date of the assignment, or null
     * @param validTo the first date on which the assignment no longer holds, or null
     */
    ImportAssignmentRow(String source, String externalId, String periodOfServiceExternalId,
            String orgUnitExternalId, String jobTitle, String occupation, String kind, Boolean head,
            Boolean primary, BigDecimal allocationPercent, Integer displayOrder, Map<String, Object> attributes,
            LocalDate validFrom, LocalDate validTo) {
        this(source, externalId, periodOfServiceExternalId, orgUnitExternalId, jobTitle, occupation, kind, head,
                primary, allocationPercent, displayOrder, attributes, validFrom, validTo, null, null, null, null,
                null);
    }
}
