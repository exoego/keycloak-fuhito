package net.exoego.keycloak.fuhito.store;

import java.util.List;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;

/**
 * Storage of the hierarchies of one realm.
 */
public interface HierarchyStore {

    /**
     * Returns the ID of the default hierarchy, and creates that hierarchy when the realm has none yet.
     *
     * @return the ID
     */
    HierarchyId defaultId();

    /**
     * Lists a page of the hierarchies, ordered by code.
     *
     * @param first the number of hierarchies to skip
     * @param max the largest number of hierarchies to return
     * @return the hierarchies of the page
     */
    List<Hierarchy> listPage(int first, int max);

    /**
     * Counts the hierarchies.
     *
     * @return the number of hierarchies
     */
    long countAll();

    /**
     * Finds a hierarchy by its ID.
     *
     * @param id the ID
     * @return the hierarchy, or empty when the realm has none with this ID
     */
    Optional<Hierarchy> findById(HierarchyId id);

    /**
     * Finds a hierarchy by its code.
     *
     * @param code the code
     * @return the hierarchy, or empty when the realm has none with this code
     */
    Optional<Hierarchy> findByCode(HierarchyCode code);

    /**
     * Stores a new hierarchy.
     *
     * @param hierarchy the hierarchy
     */
    void insertNew(Hierarchy hierarchy);

    /**
     * Stores the new name of an existing hierarchy.
     *
     * @param hierarchy the hierarchy
     */
    void updateExisting(Hierarchy hierarchy);

    /**
     * Deletes a hierarchy.
     *
     * @param id the ID
     */
    void deleteById(HierarchyId id);

    /**
     * Tells whether any parent link belongs to a hierarchy, on any date.
     *
     * @param id the ID of the hierarchy
     * @return true when the hierarchy has links
     */
    boolean hasLinks(HierarchyId id);
}
