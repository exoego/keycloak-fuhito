package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Set;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportReportingLineRow",
        description = "A reporting line from an assignment to a manager. It is matched by its ID in the system "
                + "of `source`, or by `id`. A row needs one of them. The assignment, the manager, the kind, and "
                + "the start of a stored line do not change. A row with another value fails. A row that leaves "
                + "one out keeps the stored value. A new solid line fails while the assignment has a solid line "
                + "on the same dates.")
@JsonDeserialize(using = ImportRowReader.class)
public record ImportReportingLineRow(
        @Schema(description = "The ID of a stored line. A CSV export has it in every row. A new line has none.")
        ReportingLineId id,
        @Schema(
                description = "The name of the system that the row and its external IDs come from. The default is "
                        + "the source of the document. A line keeps no source, so a row by `id` with this and none "
                        + "of `externalId`, `assignmentExternalId`, and `managerPersonExternalId` fails with "
                        + "`import.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The ID of the line in that system. A different line needs a different ID.")
        String externalId,
        @Schema(description = "The external ID of the assignment of the person who reports. Give this or "
                + "`assignmentId`.")
        String assignmentExternalId,
        @Schema(description = "The ID of the assignment.")
        AssignmentId assignmentId,
        @Schema(description = "The external ID of the person who is the manager. Give one of the three ways "
                + "to name the manager.")
        String managerPersonExternalId,
        @Schema(description = "The ID of the person who is the manager.")
        PersonId managerPersonId,
        @Schema(description = "The username of the manager. The person of the user is used, and created when "
                + "the user has none.")
        String managerUsername,
        @Schema(enumeration = {"SOLID", "DOTTED"}, defaultValue = "SOLID")
        String kind,
        @Schema(description = "The first date of a new line. The default is the effective date. A row of a "
                + "stored line can leave it out or give the start of the line. Another date fails.")
        LocalDate validFrom,
        @Schema(description = "The first date on which the line no longer holds. The default is the end of the "
                + "assignment.")
        LocalDate validTo,
        @Schema(hidden = true)
        Set<String> nullKeys) implements ImportRow {

    public ImportReportingLineRow(ReportingLineId id, String source, String externalId, String assignmentExternalId,
            AssignmentId assignmentId, String managerPersonExternalId, PersonId managerPersonId, String managerUsername,
            String kind, LocalDate validFrom, LocalDate validTo) {
        this(id, source, externalId, assignmentExternalId, assignmentId, managerPersonExternalId, managerPersonId,
                managerUsername, kind, validFrom, validTo, Set.of());
    }
}
