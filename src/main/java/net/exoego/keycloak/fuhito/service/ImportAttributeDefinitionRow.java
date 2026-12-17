package net.exoego.keycloak.fuhito.service;

import java.util.Set;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import net.exoego.keycloak.fuhito.domain.AttributeDefinitionId;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportAttributeDefinitionRow",
        description = "The definition of a free attribute. It is matched by its ID in the system of `source`, "
                + "or by `id`. A row needs one of them. A row of a stored definition changes whether a value is "
                + "required. The target, the name, the type, the kind, and whether the value is a list do not "
                + "change, and another value fails the row with `import.value_fixed`. A new definition needs a "
                + "type.")
@JsonDeserialize(using = ImportRowReader.class)
public record ImportAttributeDefinitionRow(
        @Schema(description = "The ID of a stored definition. A CSV export has it in every row. A new "
                + "definition has none.")
        AttributeDefinitionId id,
        @Schema(
                description = "The name of the system that the row comes from. The default is the source of the "
                        + "document. A definition keeps no source, so a row by `id` with this and no `externalId` "
                        + "fails with `import.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The ID of the definition in that system.")
        String externalId,
        @Schema(
                description = "The kind of resource. A row of a stored definition may leave it out.",
                enumeration = {"ORG_UNIT", "PERSON", "EMPLOYMENT_TERMS", "ASSIGNMENT", "QUALIFICATION",
                    "REF_ITEM"})
        String target,
        @Schema(description = "The name in `attributes`, which no other definition of the target has. A row of "
                + "a stored definition may leave it out.", maxLength = 64)
        String name,
        @Schema(
                description = "The type of the value. A `STRING` value must not be empty or only spaces, and "
                        + "must have no spaces around it, also in a list.",
                enumeration = {"STRING", "NUMBER", "BOOLEAN", "DATE", "REF_ITEM"})
        String type,
        @Schema(description = "The kind of reference data. Only the type `REF_ITEM` has it.")
        String refKind,
        @Schema(description = "True when the value is a JSON array, and each element has the type. An empty "
                + "array fails. Leave the name out or give null for no elements.",
                defaultValue = "false")
        Boolean multiple,
        @Schema(description = "True when every write of the resource must give a value. A new definition with "
                + "true, or a change from false to true, needs `fillValue` when a row of the resource has no "
                + "value.", defaultValue = "false")
        Boolean required,
        @Schema(description = "The value that the row puts into each row of the resource with no value, in "
                + "every version, as `fillValue` of `POST /attribute-definitions` does. Only this row uses it. "
                + "In a CSV file, the cell is read by the type of the definition, and the cell of a list holds "
                + "its items between `|`.")
        Object fillValue,
        @Schema(hidden = true)
        Set<String> nullKeys) implements ImportRow {

    ImportAttributeDefinitionRow(AttributeDefinitionId id, String source, String externalId, String target, String name,
            String type, String refKind, Boolean multiple, Boolean required) {
        this(id, source, externalId, target, name, type, refKind, multiple, required, null, Set.of());
    }
}
