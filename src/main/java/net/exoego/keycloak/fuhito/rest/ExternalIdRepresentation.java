package net.exoego.keycloak.fuhito.rest;

import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.AnyResourceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * An ID of a resource in another system, in requests and responses.
 */
@Schema(
        name = "ExternalId",
        description = "The ID that one system has for one resource.",
        requiredProperties = {"resourceType", "resourceId", "source", "externalId"})
public record ExternalIdRepresentation(
        @Schema(enumeration = {"ORG_UNIT", "PERSON", "PERIOD_OF_SERVICE", "ASSIGNMENT", "QUALIFICATION",
        "REPORTING_LINE",
                "UNIT_ROLE", "CHANGE_ORDER", "REF_ITEM", "REF_KIND", "HIERARCHY", "ATTRIBUTE_DEFINITION"})
        String resourceType,
        AnyResourceId resourceId,
        @Schema(description = "The name of the system.", maxLength = 64, pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(description = "The ID in that system.", maxLength = 255)
        String externalId,
        @Schema(
                description = "True when the system made the resource, as the `source` of the resource says. A write "
                        + "with another value fails with 400 and `invalid.value_fixed`.",
                readOnly = true)
        Boolean own,
        @Schema(description = "The version of this ID. A new one has 1. Each write counts it up by one. A write of an "
                + "ID also counts up the version of its resource. A write of a stored ID sends the version that the "
                + "caller read. A new ID needs none.")
        Long version) {

    static ExternalIdRepresentation ofView(ExternalIdService.View view) {
        return new ExternalIdRepresentation(view.resourceKind().name(), new AnyResourceId(view.resourceId().value()),
                SourceSystem.textOf(view.source()), ExternalId.textOf(view.externalId()), view.own(), view.version());
    }
}
