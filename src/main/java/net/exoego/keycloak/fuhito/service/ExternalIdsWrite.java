package net.exoego.keycloak.fuhito.service;

import java.util.List;

import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * A write that stores, replaces, or removes an ID that another system has for a resource. The IDs are part of
 * the resource, so the write is an update of the resource.
 *
 * @param kind the kind of the resource
 * @param resourceId the ID of the resource in its path, which is the code for a kind of reference data
 * @param state the IDs of the resource after the write
 */
public record ExternalIdsWrite(ExternalIdRow.ResourceKind kind, String resourceId, List<ExternalIdService.View> state)
        implements Write {

    /**
     * Makes the write of an ID that a write stored, replaced, or removed, with every ID that its resource has
     * now.
     *
     * @param written the ID
     * @param externalIds the operations on the IDs of other systems of the realm
     * @param refKinds the operations on the kinds of reference data of the realm
     * @return the write
     */
    public static ExternalIdsWrite ofWritten(ExternalIdService.View written, ExternalIdService externalIds,
            RealmKindService refKinds) {
        List<ExternalIdService.View> state = externalIds.listOfResource(written.resourceId());
        // The path of a kind of reference data names its code.
        String id = written.resourceKind() == ExternalIdRow.ResourceKind.REF_KIND
                ? refKinds.codeOf(IdKind.REF_KIND.idOf(written.resourceId().value())).orElseThrow().value()
                : written.resourceId().value();
        return new ExternalIdsWrite(written.resourceKind(), id, state);
    }

    /**
     * Returns the first part of the path of a resource of a kind.
     *
     * @param kind the kind of the resource
     * @return the part, for example {@code org-units}
     */
    public static String collectionOf(ExternalIdRow.ResourceKind kind) {
        return switch (kind) {
            case ORG_UNIT -> "org-units";
            case PERSON -> "people";
            case PERIOD_OF_SERVICE -> "periods-of-service";
            case ASSIGNMENT -> "assignments";
            case QUALIFICATION -> "qualifications";
            case REPORTING_LINE -> "reporting-lines";
            case UNIT_ROLE -> "unit-roles";
            case CHANGE_ORDER -> "change-orders";
            case REF_ITEM -> "ref-items";
            case REF_KIND -> "ref-kinds";
            case HIERARCHY -> "hierarchies";
            case ATTRIBUTE_DEFINITION -> "attribute-definitions";
        };
    }

    @Override
    public boolean isCreation() {
        return false;
    }

    @Override
    public ResourceType resourceType() {
        return switch (kind) {
            case ORG_UNIT -> ResourceType.FUHITO_ORG_UNIT;
            case PERSON -> ResourceType.FUHITO_PERSON;
            case PERIOD_OF_SERVICE -> ResourceType.FUHITO_PERIOD_OF_SERVICE;
            case ASSIGNMENT -> ResourceType.FUHITO_ASSIGNMENT;
            case QUALIFICATION -> ResourceType.FUHITO_QUALIFICATION;
            case REPORTING_LINE -> ResourceType.FUHITO_REPORTING_LINE;
            case UNIT_ROLE -> ResourceType.FUHITO_UNIT_ROLE;
            case CHANGE_ORDER -> ResourceType.FUHITO_CHANGE_ORDER;
            case REF_ITEM -> ResourceType.FUHITO_REF_ITEM;
            case REF_KIND -> ResourceType.FUHITO_REF_KIND;
            case HIERARCHY -> ResourceType.FUHITO_HIERARCHY;
            case ATTRIBUTE_DEFINITION -> ResourceType.FUHITO_ATTRIBUTE_DEFINITION;
        };
    }

    @Override
    public String resourcePath() {
        return "fuhito/" + collectionOf(kind) + "/" + resourceId;
    }
}
