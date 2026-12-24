package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.RefItemService;
import net.exoego.keycloak.fuhito.service.RefItemValues;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * A reference item in requests and responses.
 */
@Schema(name = "RefItem", requiredProperties = {"primaryLanguage", "names"})
public record RefItemRepresentation(
        @Schema(
                description = "The ID of the item. A write of a stored item with another ID fails with 400 and "
                        + "`invalid.value_fixed`.",
                readOnly = true)
        RefItemId id,
        @Schema(description = "The version of the item. A new item has 1. Each write counts it up by one, also a "
                + "change of an ID of another system. A write of a stored item sends the version that the caller "
                + "read. A create needs none.")
        Long version,
        @Schema(description = "A fixed kind such as `UNIT_TYPE`, or the code of a kind that the realm added. It never "
                + "changes. A write of a stored item with another kind fails with 400 and `invalid.value_fixed`.")
        String kind,
        @Schema(
                description = "It never changes. A write of a stored item with another code fails with 400 and "
                        + "`invalid.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String code,
        @Schema(
                description = "The name of the date in the language of the request. It is the one whose key is "
                        + "the first tag of `Accept-Language` by `q`, with case ignored. Else it is the one of the "
                        + "language alone, such as `en` for `en-GB`, else the primary one. A tag goes through no "
                        + "mapping, so `iw` does not find `he`. A tag with `q=0` is never used. A request with no "
                        + "`Accept-Language`, or with no tag left, reads the primary one. A write of a stored item "
                        + "fails with 400 and `invalid.value_fixed` when this is not the name of the names that it "
                        + "changes.",
                readOnly = true)
        String name,
        @Schema(description = "The language tag of the primary name, such as `ja`. It is the same text as a key of "
                + "`names`.", maxLength = 64)
        String primaryLanguage,
        @Schema(
                description = "The names by language tag, such as `ja`, `en`, or `zh-Hant`. A read gives the names of "
                        + "its date. A tag is in the form that `java.util.Locale.toLanguageTag()` gives back, such as "
                        + "`en-US` and not `en-us`, or `he` and not `iw`. Another form fails with 400 and "
                        + "`invalid.language_tag`.")
        Map<String, RefItemName> names,
        @Schema(description = "The position in lists, lowest first.", defaultValue = "0")
        Integer displayOrder,
        @Schema(description = "Free values that the realm defines.")
        Map<String, Object> attributes,
        @Schema(description = "False when the item must not be used for new data.", defaultValue = "true")
        Boolean active,
        @Schema(
                description = "The category of the org units of a unit type. `ORDINARY_UNIT` is a unit of none of "
                        + "the other categories, such as a department. `LEGAL_ENTITY` is a legal entity, such "
                        + "as a company. `LATERAL_UNIT` is a lateral unit, which cuts across the line "
                        + "organization, such as a committee. `ROLLUP_UNIT` is a rollup unit, which gathers "
                        + "units in another hierarchy, such as a region, and is not in the default hierarchy. "
                        + "Only the kind `UNIT_TYPE` can have it, and an item of another kind has none. A "
                        + "write of a unit type without it gives `ORDINARY_UNIT`. A unit type that org units "
                        + "have cannot get or lose `LATERAL_UNIT` or `ROLLUP_UNIT`. An unknown one fails with "
                        + "400 and `invalid.choice`.",
                enumeration = {"ORDINARY_UNIT", "LEGAL_ENTITY", "LATERAL_UNIT", "ROLLUP_UNIT"})
        String unitCategory,
        @Schema(
                description = "True for an assignment kind whose heads stand in for an absent head. Only the kind "
                        + "`ASSIGNMENT_KIND` can have it.",
                defaultValue = "false")
        Boolean actingHead,
        @Schema(
                description = "The first date of the names. A create without it gives names that hold for every "
                        + "date. A change without it changes the names of today. A change with it keeps the old "
                        + "names for the dates before. A read leaves it out for names that hold from the start.")
        LocalDate validFrom,
        @Schema(
                description = "The first date after the names. It is missing for no end. A write of a stored item with "
                        + "another value than the end of the names that it changes fails with 400 and "
                        + "`invalid.value_fixed`.",
                readOnly = true)
        LocalDate validTo,
        @Schema(
                description = "The ID of the item in the system that `source` names. A write stores it as the ID of "
                        + "that system, in place of the one that the system had. A read gives every ID in "
                        + "`externalIds`.",
                maxLength = 255,
                writeOnly = true)
        String externalId,
        @Schema(
                description = "The name of the system of `externalId`. An item keeps no system that made it, so a "
                        + "create or a write of a stored item with this and no `externalId` fails with 400 and "
                        + "`invalid.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$",
                writeOnly = true)
        String source,
        @Schema(
                description = "Every ID that a system has for the item, by system. A write of a stored item with "
                        + "another list fails with 400 and `invalid.value_fixed`.",
                readOnly = true)
        List<ExternalIdPairRepresentation> externalIds) implements Versioned {

    // The fields that only a response fills.
    static final List<String> READ_ONLY = List.of("id", "name", "validTo", "externalIds");

    RefItemValues toValues() {
        return new RefItemValues(LanguageTags.ofOptionalField("primaryLanguage", primaryLanguage),
                LanguageTags.keysOfField("names", names), displayOrder, attributes);
    }

    RefItemService.Marks toMarks() {
        return new RefItemService.Marks(
                Checks.optionalEnum("unitCategory", UnitCategory.class, unitCategory, null), actingHead);
    }

    static RefItemRepresentation ofItem(RefItem item, ExternalIdLists ids, Locale language) {
        return new RefItemRepresentation(item.id(), item.version(), item.kind().value(), item.code().value(),
                item.names().valueIn(language).name(), LanguageTags.textOf(item.names().primaryLanguage()),
                LanguageTags.keysAsText(item.names().byLanguage()),
                item.displayOrder(), item.attributes(), item.active(),
                item.unitCategory() == null ? null : item.unitCategory().name(),
                item.actingHead() ? Boolean.TRUE : null,
                item.validFrom(), item.validTo(), null, null,
                ExternalIdPairRepresentation.ofIds(ids.ofResource(item.id(), null)));
    }
}
