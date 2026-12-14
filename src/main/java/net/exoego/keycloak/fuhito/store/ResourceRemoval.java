package net.exoego.keycloak.fuhito.store;

import java.util.List;

/**
 * Removes an org unit, a period of service, or an assignment that was made by mistake, in one realm.
 */
public interface ResourceRemoval {

    /**
     * The name that {@link #dependentsOf} gives to the periods of service that continue the resource.
     */
    String CONTINUATION = "continuation";

    /**
     * The kinds of resources that can be removed.
     */
    enum RemovableResource {
        /** An org unit. */
        ORG_UNIT,
        /** A period of service. */
        PERIOD_OF_SERVICE,
        /** An assignment. */
        ASSIGNMENT
    }

    /**
     * Tells whether the realm has the resource.
     *
     * @param kind the kind of resource
     * @param id the ID
     * @return true when it exists
     */
    boolean resourceExists(RemovableResource kind, String id);

    /**
     * Names what still refers to the resource, for example {@code children} or {@code assignments}.
     *
     * @param kind the kind of resource
     * @param id the ID
     * @return the names, empty when nothing refers to it
     */
    List<String> dependentsOf(RemovableResource kind, String id);

    /**
     * Removes the resource with the rows that belong to it alone, such as its periods.
     *
     * @param kind the kind of resource
     * @param id the ID
     */
    void removeResource(RemovableResource kind, String id);
}
