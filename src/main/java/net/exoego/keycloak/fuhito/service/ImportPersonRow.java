package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonName;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportPersonRow",
        description = "A person, also one with no Keycloak user. It is matched by its ID in the system of "
                + "`source`, whichever system made it, or by `id`. A row needs one of them.")
@JsonDeserialize(using = ImportRowReader.class)
public record ImportPersonRow(
        @Schema(
                description = "The name of the system that the row comes from. The default is the source of the "
                        + "document. A row by `id` with this and no `externalId` must give the `source` that a "
                        + "read of the person has, or it fails with `import.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The ID of the person in that system.")
        String externalId,
        @Schema(description = "The username of a Keycloak user to link. A row that leaves out the user keeps the "
                + "link that is stored, and `null` for both ways removes it.")
        String username,
        @Schema(description = "The ID of a Keycloak user to link. Give this or `username`. A row with both fails "
                + "with `import.user_twice`.")
        String userId,
        @Schema(description = "The language tag of the primary names, such as `ja`. It is the same text as a key "
                + "of `names`, also after the merge. So a row that changes the case of the key of the primary "
                + "language gives `primaryLanguage` too.")
        String primaryLanguage,
        @Schema(description = "The names by language tag, such as `ja`, `en`, or `zh-Hant`. A person with no user "
                + "needs them. A tag is in the form that `java.util.Locale.toLanguageTag()` gives back, such as "
                + "`en-US` and not `en-us`, or `he` and not `iw`. Another form fails with `invalid.language_tag`. "
                + "They merge with the stored names of the date by language and by field.")
        Map<String, PersonName> names,
        @Schema(description = "Free values of the person.")
        Map<String, Object> attributes,
        @Schema(description = "The ID of a stored person, for a row of a person with no external ID. A CSV export "
                + "has it in every row. A new person has none.")
        PersonId id,
        @Schema(
                description = "The first date of the names of the row. A new person without it has names that "
                        + "hold for every date. A stored person without it gets the names from the effective "
                        + "date. A date that starts stored names corrects them. A row with it needs names.")
        LocalDate validFrom,
        @Schema(hidden = true)
        Set<String> nullKeys) implements ImportRow {
}
