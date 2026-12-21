package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportRefKindRow",
        description = "A kind of reference data that the realm adds. It is matched by its ID in the system of "
                + "`source`, or by `id`. A row needs one of them. A row of a stored kind changes its names. The "
                + "code does not change. A new kind needs `primaryLanguage` and `names`.")
@JsonDeserialize(using = ImportRowReader.class)
public record ImportRefKindRow(
        @Schema(description = "The ID of a stored kind. A CSV export has it in every row. A new kind has none.")
        RefKindId id,
        @Schema(
                description = "The name of the system that the row comes from. The default is the source of the "
                        + "document. A kind keeps no source, so a row by `id` with this and no `externalId` fails "
                        + "with `import.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The ID of the kind in that system.")
        String externalId,
        @Schema(description = "A code that no other kind has. A row of a stored kind may leave it out.",
                maxLength = 32, pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String code,
        @Schema(description = "The language tag of the primary name, such as `ja`. It is the same text as a key "
                + "of `names`, also after the merge. So a row that changes the case of the key of the primary "
                + "language gives `primaryLanguage` too.")
        String primaryLanguage,
        @Schema(description = "The names by language tag, such as `ja`, `en`, or `zh-Hant`. A tag is in the form that "
                + "`java.util.Locale.toLanguageTag()` gives back, such as `en-US` and not `en-us`, or `he` and not "
                + "`iw`. Another form fails with `invalid.language_tag`. They merge with the stored names by "
                + "language. `null` for a language removes its names.")
        Map<String, RefKindName> names,
        @Schema(hidden = true)
        Set<String> nullKeys) implements ImportRow {

    public ImportRefKindRow(RefKindId id, String source, String externalId, String code, String primaryLanguage,
            Map<String, RefKindName> names) {
        this(id, source, externalId, code, primaryLanguage, names, Set.of());
    }
}
