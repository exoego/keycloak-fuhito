package net.exoego.keycloak.fuhito.service;

import java.util.Set;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportOrgUnitParentRow",
        description = "The parent of an org unit in a hierarchy from the effective date. It is matched by "
                + "hierarchy and org unit. A row with `null` for the parent takes the unit out of the "
                + "hierarchy, and a row that leaves out the parent keeps it.",
        requiredProperties = {"hierarchy"})
@JsonDeserialize(using = ImportRowReader.class)
public record ImportOrgUnitParentRow(
        @Schema(description = "The code of the hierarchy.")
        String hierarchy,
        @Schema(
                description = "The name of the system that the external IDs come from. The default is the source "
                        + "of the document. A parent keeps no source, so a row with this and neither "
                        + "`orgUnitExternalId` nor `parentExternalId` fails with `import.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The external ID of the org unit. Give this or `orgUnitId`.")
        String orgUnitExternalId,
        @Schema(description = "The ID of the org unit.")
        OrgUnitId orgUnitId,
        @Schema(description = "The external ID of the parent. Give this or `parentId`, or `null` for no "
                + "parent.")
        String parentExternalId,
        @Schema(description = "The ID of the parent.")
        OrgUnitId parentId,
        @Schema(hidden = true)
        Set<String> nullKeys) implements ImportRow {

    public ImportOrgUnitParentRow(String hierarchy, String source, String orgUnitExternalId, OrgUnitId orgUnitId,
            String parentExternalId, OrgUnitId parentId) {
        this(hierarchy, source, orgUnitExternalId, orgUnitId, parentExternalId, parentId, Set.of());
    }
}
