package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;

import net.exoego.keycloak.fuhito.domain.EffectiveChange;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "EffectiveChange",
        description = "The fact that something about a resource starts, changes, or ends on a date.",
        requiredProperties = {"effectiveDate", "resourceType", "resourceId", "resourcePath"})
public record EffectiveChangeRepresentation(
        @Schema(description = "The date that a period of the resource starts or ends on.")
        LocalDate effectiveDate,
        @Schema(enumeration = {"FUHITO_ORG_UNIT", "FUHITO_PERIOD_OF_SERVICE", "FUHITO_ASSIGNMENT",
            "FUHITO_REPORTING_LINE", "FUHITO_QUALIFICATION", "FUHITO_UNIT_ROLE", "FUHITO_REF_ITEM",
            "FUHITO_PERSON"})
        String resourceType,
        String resourceId,
        @Schema(description = "The path of the resource below the realm.", examples = {"fuhito/org-units/123"})
        String resourcePath) {

    static EffectiveChangeRepresentation ofChange(EffectiveChange change) {
        ResourceType type = switch (change.kind()) {
            case ORG_UNIT -> OrgUnitsResource.RESOURCE_TYPE;
            case PERIOD_OF_SERVICE -> PeriodsOfServiceResource.RESOURCE_TYPE;
            case ASSIGNMENT -> AssignmentsResource.RESOURCE_TYPE;
            case REPORTING_LINE -> ReportingLinesResource.RESOURCE_TYPE;
            case QUALIFICATION -> QualificationsResource.RESOURCE_TYPE;
            case UNIT_ROLE -> UnitRolesResource.RESOURCE_TYPE;
            case REF_ITEM -> RefItemsResource.RESOURCE_TYPE;
            case PERSON -> PeopleResource.RESOURCE_TYPE;
        };
        String collection = switch (change.kind()) {
            case ORG_UNIT -> "org-units";
            case PERIOD_OF_SERVICE -> "periods-of-service";
            case ASSIGNMENT -> "assignments";
            case REPORTING_LINE -> "reporting-lines";
            case QUALIFICATION -> "qualifications";
            case UNIT_ROLE -> "unit-roles";
            case REF_ITEM -> "ref-items";
            case PERSON -> "people";
        };
        return new EffectiveChangeRepresentation(change.date(), type.name(), change.resourceId(),
                "fuhito/" + collection + "/" + change.resourceId());
    }
}
