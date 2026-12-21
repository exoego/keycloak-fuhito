package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;
import java.util.List;

import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.service.TransferRequest;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "Transfer",
        description = "A request to move a person to another employer on a date, and its response.",
        requiredProperties = {"version", "employerId", "validFrom"})
public record TransferRepresentation(
        @Schema(description = "The version of the period of service at the old employer that the caller read.",
                writeOnly = true)
        Long version,
        @Schema(
                description = "The ID of the org unit that employs the person from the date. It is a legal entity "
                        + "on that date, and not the employer of today.",
                writeOnly = true)
        OrgUnitId employerId,
        @Schema(description = "The first date at the new employer.", writeOnly = true)
        LocalDate validFrom,
        @Schema(
                description = "The number that the new employer gives to the person.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$",
                writeOnly = true)
        String staffNumber,
        @Schema(description = "The code of the end reason of the old period of service.", writeOnly = true)
        String endReason,
        @Schema(description = "The period of service at the old employer, with its end.", readOnly = true)
        PeriodOfServiceRepresentation ended,
        @Schema(description = "The period of service at the new employer.", readOnly = true)
        PeriodOfServiceRepresentation started,
        @Schema(description = "The assignments that the new period of service got.", readOnly = true)
        List<AssignmentRepresentation> assignments,
        @Schema(description = "The reporting lines that the new assignments got.", readOnly = true)
        List<ReportingLineRepresentation> reportingLines,
        @Schema(description = "The roles over org units that the new period of service got.", readOnly = true)
        List<UnitRoleRepresentation> unitRoles) implements Versioned {

    TransferRequest toRequest() {
        return new TransferRequest(employerId, validFrom, StaffNumber.ofOptionalField("staffNumber", staffNumber),
                CodeKind.END_REASON.ofOptionalField("endReason", endReason));
    }

    static TransferRepresentation ofParts(PeriodOfServiceRepresentation ended, PeriodOfServiceRepresentation started,
            List<AssignmentRepresentation> assignments, List<ReportingLineRepresentation> reportingLines,
            List<UnitRoleRepresentation> unitRoles) {
        return new TransferRepresentation(null, null, null, null, null, ended, started, assignments, reportingLines,
                unitRoles);
    }
}
