package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Set;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportChangeOrderRow",
        description = "A change order. It is matched by its ID in the system of `source`, or by `id`. A row "
                + "needs one of them. A row of a stored order changes the values that it gives. The "
                + "announcement is not part of a row. A new order needs a title.")
@JsonDeserialize(using = ImportRowReader.class)
public record ImportChangeOrderRow(
        @Schema(description = "The ID of a stored order. A CSV export has it in every row. A new order has none.")
        ChangeOrderId id,
        @Schema(
                description = "The name of the system that the row comes from. The default is the source of the "
                        + "document. An order keeps no source, so a row by `id` with this and no `externalId` "
                        + "fails with `import.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The ID of the order in that system.")
        String externalId,
        @Schema(description = "A number that no other order has.", maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String number,
        @Schema(maxLength = 64, pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String kind,
        @Schema(maxLength = 255)
        String title,
        String note,
        LocalDate orderDate,
        @Schema(description = "A new order without it takes the effective date of the import. A stored order "
                + "without it keeps its date, and one with `null` takes the effective date of the import.")
        LocalDate effectiveDate,
        @Schema(description = "The ID of the Keycloak user who approved it. Give this or `approverUsername`.")
        String approverUserId,
        @Schema(description = "The username of the user who approved it.")
        String approverUsername,
        @Schema(description = "The ID of the Keycloak user who asked for it. Give this or `requesterUsername`.")
        String requesterUserId,
        @Schema(description = "The username of the user who asked for it.")
        String requesterUsername,
        @Schema(description = "A reference in another system, such as a workflow.", maxLength = 255)
        String externalReference,
        @Schema(description = "The ID of the org unit that the order is for. Give this or `orgUnitExternalId`. A new "
                + "order without both is for the whole realm. A stored order without both keeps its unit, and `null` "
                + "for them removes it.")
        OrgUnitId orgUnitId,
        @Schema(description = "The ID of the org unit in the system of `source`.")
        String orgUnitExternalId,
        @Schema(hidden = true)
        Set<String> nullKeys) implements ImportRow {
}
