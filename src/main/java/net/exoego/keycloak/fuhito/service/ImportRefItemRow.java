package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportRefItemRow",
        description = "A reference item. It is matched by its ID in the system of `source`, or by `id`. A row "
                + "needs one of them. The kind and the code of a stored item do not change. A new item needs "
                + "`primaryLanguage` and `names`.")
@JsonDeserialize(using = ImportRowReader.class)
public record ImportRefItemRow(
        @Schema(description = "The ID of a stored item. A CSV export has it in every row. A new item has none.")
        RefItemId id,
        @Schema(
                description = "The name of the system that the row comes from. The default is the source of the "
                        + "document. An item keeps no source, so a row by `id` with this and no `externalId` "
                        + "fails with `import.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The ID of the item in that system.")
        String externalId,
        @Schema(description = "A fixed kind such as `UNIT_TYPE`, or the code of a kind that the realm added. A "
                + "row of a stored item may leave it out.")
        String kind,
        @Schema(description = "A code that no other item of the kind has. A row of a stored item may leave it "
                + "out.", maxLength = 64, pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String code,
        @Schema(description = "The language tag of the primary name, such as `ja`. It is the same text as a key "
                + "of `names`, also after the merge. So a row that changes the case of the key of the primary "
                + "language gives `primaryLanguage` too.")
        String primaryLanguage,
        @Schema(description = "The names by language tag, such as `ja`, `en`, or `zh-Hant`. A tag is in the form that "
                + "`java.util.Locale.toLanguageTag()` gives back, such as `en-US` and not `en-us`, or `he` and not "
                + "`iw`. Another form fails with `invalid.language_tag`. They merge with the stored names of the date "
                + "by language. `null` for a language removes its names.")
        Map<String, RefItemName> names,
        @Schema(description = "The position in lists.", defaultValue = "0")
        Integer displayOrder,
        @Schema(description = "Free values that the realm defines.")
        Map<String, Object> attributes,
        @Schema(description = "False to stop the use of the item for new data.", defaultValue = "true")
        Boolean active,
        @Schema(description = "True for a unit type whose org units are legal entities. A row that leaves it "
                + "out keeps the mark of a stored item.")
        Boolean legalEntity,
        @Schema(description = "True for an assignment kind whose heads stand in for an absent head. A row "
                + "that leaves it out keeps the mark of a stored item.")
        Boolean actingHead,
        @Schema(description = "True for a unit type whose org units are lateral units, outside the line "
                + "organization. A row that leaves it out keeps the mark of a stored item.")
        Boolean lateral,
        @Schema(description = "True for a unit type whose org units are rollup units, which gather units in "
                + "another hierarchy and are not in the default hierarchy. A row that leaves it out keeps the "
                + "mark of a stored item.")
        Boolean rollup,
        @Schema(
                description = "The first date of the names of the row. A new item without it has names that "
                        + "hold for every date. A stored item without it gets the names from the effective "
                        + "date. A date that starts stored names corrects them.")
        LocalDate validFrom,
        @Schema(hidden = true)
        Set<String> nullKeys) implements ImportRow {

    ImportRefItemRow(RefItemId id, String source, String externalId, String kind, String code,
            String primaryLanguage, Map<String, RefItemName> names, Integer displayOrder,
            Map<String, Object> attributes, Boolean active,
            Boolean legalEntity, Boolean actingHead, Boolean lateral, Boolean rollup, LocalDate validFrom) {
        this(id, source, externalId, kind, code, primaryLanguage, names, displayOrder, attributes, active,
                legalEntity, actingHead, lateral, rollup, validFrom, Set.of());
    }

    /**
     * Makes a row of the source of the document that does not speak about the marks, with names from the
     * effective date.
     *
     * @param externalId the ID of the item in the source of the document
     * @param kind the kind
     * @param code the code
     * @param primaryLanguage the tag of the language of the primary name
     * @param names the names by language tag
     * @param displayOrder the position in lists, or null
     * @param attributes free values, or null
     * @param active false to stop the use of the item for new data, or null
     */
    public ImportRefItemRow(String externalId, String kind, String code, String primaryLanguage,
            Map<String, RefItemName> names, Integer displayOrder, Map<String, Object> attributes, Boolean active) {
        this(null, null, externalId, kind, code, primaryLanguage, names, displayOrder, attributes, active, null,
                null, null, null, null);
    }
}
