package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.service.TransferAllRequest;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "Transfers",
        description = "A request to move every person of one employer to another employer on a date, and its "
                + "response. It is for a merger of two legal entities.",
        requiredProperties = {"fromEmployerId", "toEmployerId", "validFrom"})
public record TransfersRepresentation(
        @Schema(
                description = "The ID of the org unit that employs the people before the date. It is a legal entity "
                        + "on the date.",
                writeOnly = true)
        OrgUnitId fromEmployerId,
        @Schema(
                description = "The ID of the org unit that employs them from the date. It is a legal entity on "
                        + "that date.",
                writeOnly = true)
        OrgUnitId toEmployerId,
        @Schema(description = "The first date at the new employer.", writeOnly = true)
        LocalDate validFrom,
        @Schema(description = "The code of the end reason of the old periods of service.", writeOnly = true)
        String endReason,
        @Schema(
                description = "True to keep the staff number of each person. A number that the new employer has "
                        + "given to another person rejects the request.",
                defaultValue = "false",
                writeOnly = true)
        Boolean keepStaffNumbers,
        @Schema(
                description = "New staff numbers, by the ID of the old period of service. They win over "
                        + "`keepStaffNumbers`.",
                writeOnly = true)
        Map<String, String> staffNumbers,
        @Schema(
                description = "True to also end the old employer on the date. The request is rejected when an "
                        + "period of service, a child org unit, or an assignment would still be there.",
                defaultValue = "false",
                writeOnly = true)
        Boolean endEmployer,
        @Schema(description = "The number of people who moved.", readOnly = true)
        Integer transferred,
        @Schema(description = "The old and the new period of service of each person.", readOnly = true)
        List<Moved> periodsOfService,
        @Schema(description = "The old employer with its end, when the request asked for it.", readOnly = true)
        OrgUnitRepresentation endedEmployer) {

    @Schema(
            name = "MovedPeriodOfService",
            description = "One person who moved to the new employer.",
            requiredProperties = {"personId", "endedPeriodOfServiceId", "startedPeriodOfServiceId"})
    public record Moved(
            PersonId personId,
            @Schema(description = "The ID of the period of service at the old employer.")
            PeriodOfServiceId endedPeriodOfServiceId,
            @Schema(description = "The ID of the period of service at the new employer.")
            PeriodOfServiceId startedPeriodOfServiceId) {
    }

    TransferAllRequest toRequest() {
        return new TransferAllRequest(fromEmployerId, toEmployerId, validFrom,
                CodeKind.END_REASON.ofOptionalField("endReason", endReason),
                Boolean.TRUE.equals(keepStaffNumbers), staffNumbersOf(staffNumbers));
    }

    // A null value names no number, as a missing key with keepStaffNumbers false does.
    private static Map<String, StaffNumber> staffNumbersOf(Map<String, String> texts) {
        if (texts == null) {
            return null;
        }
        Map<String, StaffNumber> numbers = new LinkedHashMap<>();
        texts.forEach((id, text) -> numbers.put(id, StaffNumber.ofOptionalField("staffNumber", text)));
        return numbers;
    }

    static TransfersRepresentation ofMoved(List<Moved> periodsOfService, OrgUnitRepresentation endedEmployer) {
        return new TransfersRepresentation(null, null, null, null, null, null, null, periodsOfService.size(),
                periodsOfService, endedEmployer);
    }
}
