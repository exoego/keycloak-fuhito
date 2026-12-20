package net.exoego.keycloak.fuhito.domain;

/**
 * The ID of a resource that can have IDs of other systems. The ID knows its kind, so a call that takes it needs no
 * kind beside it.
 *
 * @param <T> the type of the ID itself
 */
public sealed interface ResourceId<T extends ResourceId<T>> extends ExtensionId permits AssignmentId,
        AttributeDefinitionId, ChangeOrderId, HierarchyId, OrgUnitId, PeriodOfServiceId, PersonId, QualificationId,
        RefItemId, RefKindId, ReportingLineId, UnitRoleId {

    /**
     * Gives the kind of this ID, which also makes an ID of the same type from its text.
     *
     * @return the kind of this ID
     */
    IdKind<T> idKind();

    /**
     * Gives the kind of resource of this ID, as a row of an external ID keeps it.
     *
     * @return the kind of resource
     */
    default ExternalIdRow.ResourceKind resourceKind() {
        return idKind().resourceKind();
    }
}
