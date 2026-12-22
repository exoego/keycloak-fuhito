package net.exoego.keycloak.fuhito.rest;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.RealmKindService;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * A kind of reference data in requests and responses.
 */
@Schema(name = "RefKindDefinition", description = "A kind of reference data.",
        requiredProperties = {"code", "primaryLanguage", "names"})
public record RefKindRepresentation(
        @Schema(
                description = "The ID of a kind that the realm added. A fixed kind has none. A write of a stored kind "
                        + "with another ID fails with 400 and `invalid.value_fixed`.",
                readOnly = true)
        RefKindId id,
        @Schema(
                description = "The code that items name as their kind. It never changes. A write of a stored kind "
                        + "with another code fails with 400 and `invalid.value_fixed`.",
                maxLength = 32,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String code,
        @Schema(
                description = "The name in the language of the request. It is the one whose key is the first tag of "
                        + "`Accept-Language` by `q`, with case ignored. Else it is the one of the language alone, such "
                        + "as `en` for `en-GB`, else the primary one. A tag goes through no mapping, so `iw` does not "
                        + "find `he`. A tag with `q=0` is never used. A request with no `Accept-Language`, or with no "
                        + "tag left, reads the primary one. "
                        + "A fixed kind has none. A write of a stored kind with another value fails with 400 and "
                        + "`invalid.value_fixed`.",
                readOnly = true)
        String name,
        @Schema(
                description = "The language tag of the primary name, such as `ja`. It is the same text as a key of "
                        + "`names`. A fixed kind has none.",
                maxLength = 64)
        String primaryLanguage,
        @Schema(
                description = "The names by language tag, such as `ja`, `en`, or `zh-Hant`. A tag is in the form that "
                        + "`java.util.Locale.toLanguageTag()` gives back, such as `en-US` and not `en-us`, or `he` "
                        + "and not `iw`. Another form fails with 400 and `invalid.language_tag`. A fixed kind has "
                        + "none.")
        Map<String, RefKindName> names,
        @Schema(
                description = "True for a kind that every realm has. A write of a stored kind with another value fails "
                        + "with 400 and `invalid.value_fixed`.",
                readOnly = true)
        Boolean fixed,
        @Schema(description = "The version of a kind that the realm added. A new kind has 1. Each write counts it "
                + "up by one, also a change of an ID of another system. A fixed kind has none. A write of a stored "
                + "kind sends the version that the caller read. A create needs none.")
        Long version,
        @Schema(
                description = "The ID of the kind in the system that `source` names. A write stores it as the ID of "
                        + "that system, in place of the one that the system had. A read gives every ID in "
                        + "`externalIds`.",
                maxLength = 255,
                writeOnly = true)
        String externalId,
        @Schema(
                description = "The name of the system of `externalId`. A kind keeps no system that made it, so a "
                        + "create or a write of a stored kind with this and no `externalId` fails with 400 and "
                        + "`invalid.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$",
                writeOnly = true)
        String source,
        @Schema(
                description = "Every ID that a system has for the kind, by system. A write of a stored kind with "
                        + "another list fails with 400 and `invalid.value_fixed`.",
                readOnly = true)
        List<ExternalIdPairRepresentation> externalIds) implements Versioned {

    // The fields that only a response fills.
    static final List<String> READ_ONLY = List.of("id", "name", "fixed", "externalIds");

    static RefKindRepresentation ofView(RealmKindService.View view, ExternalIdLists ids, Locale language) {
        if (view.names() == null) {
            return new RefKindRepresentation(null, view.code().value(), null, null, null, view.fixed(), view.version(),
                    null, null, null);
        }
        return new RefKindRepresentation(view.id(), view.code().value(), view.names().valueIn(language).name(),
                LanguageTags.textOf(view.names().primaryLanguage()), LanguageTags.keysAsText(view.names().byLanguage()),
                view.fixed(), view.version(), null, null,
                ExternalIdPairRepresentation.ofIds(ids.ofResource(view.id(), null)));
    }
}
