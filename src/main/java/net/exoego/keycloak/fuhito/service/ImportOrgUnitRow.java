package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportOrgUnitRow",
        description = "An org unit. It is matched by its ID in the system of `source`, whichever system made "
                + "it, or by `id`. A row needs one of them. A new unit needs `primaryLanguage` and `names`.")
@JsonDeserialize(using = ImportRowReader.class)
public record ImportOrgUnitRow(
        @Schema(
                description = "The name of the system that the row comes from. The default is the source of the "
                        + "document. A row by `id` with this and none of `externalId`, `parentExternalId`, and "
                        + "`successorExternalIds` must give the `source` that a read of the unit has, or it fails "
                        + "with `import.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The ID of the unit in that system.")
        String externalId,
        @Schema(
                description = "A code that no other org unit has on the same date. A row for a stored unit "
                        + "changes it from the effective date.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String code,
        @Schema(description = "The language tag of the primary names, such as `ja`. It is the same text as a key "
                + "of `names`, also after the merge. So a row that changes the case of the key of the primary "
                + "language gives `primaryLanguage` too.")
        String primaryLanguage,
        @Schema(description = "The names by language tag, such as `ja`, `en`, or `zh-Hant`. A tag is in the form that "
                + "`java.util.Locale.toLanguageTag()` gives back, such as `en-US` and not `en-us`, or `he` and not "
                + "`iw`. Another form fails with `invalid.language_tag`. They merge with the stored names by language "
                + "and by field. `null` for a language removes its names.")
        Map<String, OrgUnitName> names,
        @Schema(description = "The code of the unit type.")
        String unitType,
        @Schema(description = "The external ID of the parent with the same source. A root has none. A row of a "
                + "stored unit that leaves out the parent keeps it, and `null` makes a root.")
        String parentExternalId,
        @Schema(description = "The ID of the parent, for a parent that has no external ID with the same source. "
                + "Give this or `parentExternalId`, not both.")
        OrgUnitId parentId,
        @Schema(description = "The position among siblings.", defaultValue = "0")
        Integer displayOrder,
        @Schema(description = "Free values that the realm defines.")
        Map<String, Object> attributes,
        @Schema(
                description = "The first date of a new unit. The default is the effective date. A row of a "
                        + "stored unit can leave it out or give the first date of the unit, not of its details. "
                        + "Another date fails.")
        LocalDate validFrom,
        @Schema(description = "The first date on which the unit no longer exists. `null` removes the end of a "
                + "stored unit.")
        LocalDate validTo,
        @Schema(description = "The ID of a stored unit, for a row of a unit with no external ID. A CSV export has "
                + "it in every row. A new unit has none.")
        OrgUnitId id,
        @Schema(description = "The external IDs of the units that follow this one from `validTo`, with the same "
                + "source. A row with successors needs `validTo`. The end and the successors are one write.")
        List<String> successorExternalIds,
        @Schema(description = "The IDs of the units that follow this one from `validTo`.")
        List<OrgUnitId> successorIds,
        @Schema(description = "The alias of the Keycloak organization that the unit is linked to. A row that "
                + "leaves it out keeps the link. `null` removes it.")
        String organizationAlias,
        @Schema(description = "The time zone of the unit and the units below, for example `Asia/Tokyo`. A row "
                + "that leaves it out keeps it. `null` removes it.")
        String timeZone,
        @Schema(description = "The time of day when the date changes, as `HH:mm`. A row that leaves it out keeps "
                + "it. `null` removes it.")
        String dayStart,
        @Schema(description = "The code of the work location that the unit gives its members.")
        String workLocation,
        @Schema(description = "The code of the cost center that the unit gives its members.")
        String costCenter,
        @Schema(
                description = "The code of the hierarchy of the parent, as a read of an org unit has it. A row "
                        + "gives the parent in the default hierarchy, so it takes only `default`, or none. This "
                        + "holds for a new unit and for a stored one. Another value fails with "
                        + "`invalid.value_fixed`, also a code that no hierarchy has. The list `orgUnitParents` "
                        + "gives a parent in another hierarchy. A CSV file has no such column.")
        String hierarchy,
        @Schema(hidden = true)
        Set<String> nullKeys) implements ImportRow {

    public ImportOrgUnitRow(String source, String externalId, String code, String primaryLanguage,
            Map<String, OrgUnitName> names, String unitType, String parentExternalId, OrgUnitId parentId,
            Integer displayOrder, Map<String, Object> attributes, LocalDate validFrom, LocalDate validTo, OrgUnitId id,
            List<String> successorExternalIds, List<OrgUnitId> successorIds, String organizationAlias, String timeZone,
            String dayStart, String workLocation, String costCenter) {
        this(source, externalId, code, primaryLanguage, names, unitType, parentExternalId, parentId, displayOrder,
                attributes, validFrom, validTo, id, successorExternalIds, successorIds, organizationAlias, timeZone,
                dayStart, workLocation, costCenter, null, Set.of());
    }

    public ImportOrgUnitRow(String source, String externalId, String code, String primaryLanguage,
            Map<String, OrgUnitName> names, String unitType, String parentExternalId, OrgUnitId parentId,
            Integer displayOrder, Map<String, Object> attributes, LocalDate validFrom, LocalDate validTo,
            OrgUnitId id) {
        this(source, externalId, code, primaryLanguage, names, unitType, parentExternalId, parentId,
                displayOrder, attributes, validFrom, validTo, id, null, null, null, null, null, null, null);
    }
}
