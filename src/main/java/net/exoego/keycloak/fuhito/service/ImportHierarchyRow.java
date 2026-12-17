package net.exoego.keycloak.fuhito.service;

import java.util.Set;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportHierarchyRow",
        description = "A hierarchy. It is matched by its ID in the system of `source`, or by `id`. A row needs "
                + "one of them. A row of a stored hierarchy changes its name. The code does not change. A new "
                + "hierarchy needs a name.")
@JsonDeserialize(using = ImportRowReader.class)
public record ImportHierarchyRow(
        @Schema(description = "The ID of a stored hierarchy. A CSV export has it in every row. A new hierarchy "
                + "has none.")
        HierarchyId id,
        @Schema(
                description = "The name of the system that the row comes from. The default is the source of the "
                        + "document. A hierarchy keeps no source, so a row by `id` with this and no `externalId` "
                        + "fails with `import.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The ID of the hierarchy in that system.")
        String externalId,
        @Schema(description = "A code that no other hierarchy has. A row of a stored hierarchy may leave it out.",
                maxLength = 64, pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String code,
        @Schema(maxLength = 255)
        String name,
        @Schema(hidden = true)
        Set<String> nullKeys) implements ImportRow {

    public ImportHierarchyRow(HierarchyId id, String source, String externalId, String code, String name) {
        this(id, source, externalId, code, name, Set.of());
    }
}
