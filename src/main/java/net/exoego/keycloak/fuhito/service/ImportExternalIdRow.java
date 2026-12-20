package net.exoego.keycloak.fuhito.service;

import java.util.Set;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import net.exoego.keycloak.fuhito.domain.AnyResourceId;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportExternalIdRow",
        description = "The ID that a system has for a resource. It is matched by type of resource, resource, "
                + "and source. Another external ID replaces the stored one, and `null` removes it. The "
                + "resource keeps the name of the system that made it.",
        requiredProperties = {"resourceType", "resourceId"})
@JsonDeserialize(using = ImportRowReader.class)
public record ImportExternalIdRow(
        @Schema(enumeration = {"ORG_UNIT", "PERSON", "PERIOD_OF_SERVICE", "ASSIGNMENT", "QUALIFICATION",
        "REPORTING_LINE",
                "UNIT_ROLE", "CHANGE_ORDER", "REF_ITEM", "REF_KIND", "HIERARCHY", "ATTRIBUTE_DEFINITION"})
        String resourceType,
        @Schema(description = "The ID of the resource.")
        AnyResourceId resourceId,
        @Schema(
                description = "The name of the system. The default is the source of the document.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The ID in that system, or `null` to remove the stored one. A row that leaves "
                + "it out keeps the stored one.")
        String externalId,
        @Schema(hidden = true)
        Set<String> nullKeys) implements ImportRow {

    public ImportExternalIdRow(String resourceType, AnyResourceId resourceId, String source, String externalId) {
        this(resourceType, resourceId, source, externalId, Set.of());
    }
}
