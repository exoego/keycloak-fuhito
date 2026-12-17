package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportQualificationRow",
        description = "A qualification of a person, such as a license. It is matched by its ID in the system of "
                + "`source`, whichever system made it, or by `id`. A row needs one of them. A row of a stored "
                + "one changes the kind, the number, the dates, and the attributes that it gives. A new one "
                + "needs a kind.")
@JsonDeserialize(using = ImportRowReader.class)
public record ImportQualificationRow(
        @Schema(description = "The ID of a stored qualification. A CSV export has it in every row.")
        QualificationId id,
        @Schema(
                description = "The name of the system that the row comes from. The default is the source of the "
                        + "document. A row by `id` with this and neither `externalId` nor `personExternalId` must "
                        + "give the `source` that a read of the qualification has, or it fails with "
                        + "`import.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The ID of the qualification in that system.")
        String externalId,
        @Schema(description = "The external ID of the person, with the same source. Give one of the three ways "
                + "to name the person. A row of a stored qualification may name nobody.")
        String personExternalId,
        @Schema(description = "The ID of the person.")
        PersonId personId,
        @Schema(description = "The username of the person. The person of the user is used, and created when the "
                + "user has none.")
        String username,
        @Schema(description = "The code of a reference item of the kind `QUALIFICATION`.")
        String kind,
        @Schema(description = "The number, for example of a license.", maxLength = 255)
        String number,
        @Schema(description = "The first date. A new qualification starts on the effective date by default. A "
                + "stored one keeps its start by default.")
        LocalDate validFrom,
        @Schema(description = "The first date on which it no longer holds. `null` for no end.")
        LocalDate validTo,
        @Schema(description = "Free values that the realm defines.")
        Map<String, Object> attributes,
        @Schema(hidden = true)
        Set<String> nullKeys) implements ImportRow {

    public ImportQualificationRow(QualificationId id, String source, String externalId, String personExternalId,
            PersonId personId, String username, String kind, String number, LocalDate validFrom, LocalDate validTo,
            Map<String, Object> attributes) {
        this(id, source, externalId, personExternalId, personId, username, kind, number, validFrom, validTo,
                attributes, Set.of());
    }
}
