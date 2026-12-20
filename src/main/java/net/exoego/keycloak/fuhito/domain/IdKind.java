package net.exoego.keycloak.fuhito.domain;

import java.util.function.Function;

/**
 * A kind of resource that an external ID can name, with the type of the ID of such a resource. A lookup of this kind
 * gives an ID of that type, so the compiler stops a caller who takes the ID of one kind for another.
 *
 * @param <T> the type of the ID of a resource of this kind
 */
public final class IdKind<T extends ResourceId<T>> {

    /** Org units. */
    public static final IdKind<OrgUnitId> ORG_UNIT = new IdKind<>(ExternalIdRow.ResourceKind.ORG_UNIT, OrgUnitId::new);
    /** People. */
    public static final IdKind<PersonId> PERSON = new IdKind<>(ExternalIdRow.ResourceKind.PERSON, PersonId::new);
    /** Periods of service. */
    public static final IdKind<PeriodOfServiceId> PERIOD_OF_SERVICE =
            new IdKind<>(ExternalIdRow.ResourceKind.PERIOD_OF_SERVICE, PeriodOfServiceId::new);
    /** Assignments. */
    public static final IdKind<AssignmentId> ASSIGNMENT =
            new IdKind<>(ExternalIdRow.ResourceKind.ASSIGNMENT, AssignmentId::new);
    /** Qualifications. */
    public static final IdKind<QualificationId> QUALIFICATION =
            new IdKind<>(ExternalIdRow.ResourceKind.QUALIFICATION, QualificationId::new);
    /** Reporting lines. */
    public static final IdKind<ReportingLineId> REPORTING_LINE =
            new IdKind<>(ExternalIdRow.ResourceKind.REPORTING_LINE, ReportingLineId::new);
    /** Unit roles. */
    public static final IdKind<UnitRoleId> UNIT_ROLE = new IdKind<>(ExternalIdRow.ResourceKind.UNIT_ROLE,
            UnitRoleId::new);
    /** Change orders. */
    public static final IdKind<ChangeOrderId> CHANGE_ORDER =
            new IdKind<>(ExternalIdRow.ResourceKind.CHANGE_ORDER, ChangeOrderId::new);
    /** Reference items. */
    public static final IdKind<RefItemId> REF_ITEM = new IdKind<>(ExternalIdRow.ResourceKind.REF_ITEM, RefItemId::new);
    /** Kinds of reference data. */
    public static final IdKind<RefKindId> REF_KIND = new IdKind<>(ExternalIdRow.ResourceKind.REF_KIND, RefKindId::new);
    /** Hierarchies. */
    public static final IdKind<HierarchyId> HIERARCHY =
            new IdKind<>(ExternalIdRow.ResourceKind.HIERARCHY, HierarchyId::new);
    /** Attribute definitions. */
    public static final IdKind<AttributeDefinitionId> ATTRIBUTE_DEFINITION =
            new IdKind<>(ExternalIdRow.ResourceKind.ATTRIBUTE_DEFINITION, AttributeDefinitionId::new);

    private final ExternalIdRow.ResourceKind resourceKind;
    private final Function<String, T> idOf;

    private IdKind(ExternalIdRow.ResourceKind resourceKind, Function<String, T> idOf) {
        this.resourceKind = resourceKind;
        this.idOf = idOf;
    }

    /**
     * Gives the kind for a kind that the database or a request names.
     *
     * @param resourceKind the kind of resource
     * @return the kind with the type of its IDs
     */
    public static IdKind<?> ofResourceKind(ExternalIdRow.ResourceKind resourceKind) {
        return switch (resourceKind) {
            case ORG_UNIT -> ORG_UNIT;
            case PERSON -> PERSON;
            case PERIOD_OF_SERVICE -> PERIOD_OF_SERVICE;
            case ASSIGNMENT -> ASSIGNMENT;
            case QUALIFICATION -> QUALIFICATION;
            case REPORTING_LINE -> REPORTING_LINE;
            case UNIT_ROLE -> UNIT_ROLE;
            case CHANGE_ORDER -> CHANGE_ORDER;
            case REF_ITEM -> REF_ITEM;
            case REF_KIND -> REF_KIND;
            case HIERARCHY -> HIERARCHY;
            case ATTRIBUTE_DEFINITION -> ATTRIBUTE_DEFINITION;
        };
    }

    /**
     * Returns the kind of resource that the database stores.
     *
     * @return the kind of resource
     */
    public ExternalIdRow.ResourceKind resourceKind() {
        return resourceKind;
    }

    /**
     * Takes the text of an ID of a resource of this kind.
     *
     * @param text the text of the ID
     * @return the ID
     * @throws IllegalArgumentException when the text is not the text of an ID
     */
    // sloplint-allow(slop/passthrough-wrapper): the type token keeps the constructor of the type of its kind
    public T idOf(String text) {
        return idOf.apply(text);
    }
}
