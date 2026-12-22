package net.exoego.keycloak.fuhito.domain;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * The ID that one system has for a resource. Every ID of every system is one of these, also the ID of the system
 * that made the resource.
 *
 * @param id the ID of the row
 * @param resourceId the ID of the resource, which knows its kind
 * @param source the name of the system
 * @param externalId the ID of the resource in that system
 * @param version the number that each write of the resource counts up. A new resource has 1.
 */
public record ExternalIdRow(ExternalIdRowId id, ResourceId<?> resourceId, SourceSystem source, ExternalId externalId,
        long version) {

    /**
     * Gives the kind of resource of the row.
     *
     * @return the kind of resource
     */
    public ResourceKind resourceKind() {
        return resourceId.resourceKind();
    }

    /**
     * The kinds of resources that can have IDs of other systems.
     */
    public enum ResourceKind {
        /** An org unit. */
        ORG_UNIT,
        /** A person. */
        PERSON,
        /** A period of service. */
        PERIOD_OF_SERVICE,
        /** An assignment. */
        ASSIGNMENT,
        /** A qualification. */
        QUALIFICATION,
        /** A reporting line. */
        REPORTING_LINE,
        /** A role over an org unit. */
        UNIT_ROLE,
        /** A change order. */
        CHANGE_ORDER,
        /** A reference item. */
        REF_ITEM,
        /** A kind of reference data that a realm added. */
        REF_KIND,
        /** A hierarchy. */
        HIERARCHY,
        /** The definition of a free attribute. */
        ATTRIBUTE_DEFINITION;

        /**
         * Reads the kind of resource of a request.
         *
         * @param field the name of the field
         * @param text the name of the kind
         * @return the kind
         * @throws FuhitoException when the text is missing or names no kind
         */
        public static ResourceKind ofField(String field, String text) {
            return Checks.optionalEnum(field, ResourceKind.class, Checks.requiredValue(field, text), null);
        }
    }

    /**
     * The ID that a write gives for a resource in one system.
     *
     * @param source the name of the system
     * @param externalId the ID in that system
     */
    public record Pair(SourceSystem source, ExternalId externalId) {
    }

    /**
     * The system that made a resource.
     *
     * @param source the name of the system, or null when the resource names none
     */
    public record Origin(SourceSystem source) {
    }

    /**
     * Orders the IDs of one resource for a read. The ID of the system that made the resource comes first, then the
     * others by system.
     *
     * @param ids the IDs of the resource
     * @param origin the name of the system that made the resource, or null
     * @return the IDs in order
     */
    public static List<ExternalIdRow> originFirst(Collection<ExternalIdRow> ids, SourceSystem origin) {
        return ids.stream()
                .sorted(Comparator.comparing((ExternalIdRow id) -> !Objects.equals(id.source(), origin))
                        .thenComparing(id -> id.source().value()))
                .toList();
    }
}
