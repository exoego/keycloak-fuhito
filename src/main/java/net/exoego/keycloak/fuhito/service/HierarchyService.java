package net.exoego.keycloak.fuhito.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.store.HierarchyStore;

/**
 * Operations on the hierarchies of one realm.
 */
public class HierarchyService {

    private final HierarchyStore store;
    private final OrgUnitAccess access;

    /**
     * Creates the service.
     *
     * @param store the storage of the realm
     * @param access tells whether the caller may write for an org unit
     */
    public HierarchyService(HierarchyStore store,
            OrgUnitAccess access) {
        this.store = store;
        this.access = access;
    }

    /**
     * Lists a page of the hierarchies, ordered by code. The default hierarchy is always among them.
     *
     * @param page the part of the list to return
     * @return the hierarchies of the page
     */
    public List<Hierarchy> listHierarchies(Page page) {
        store.defaultId();
        return store.listPage(page.first(), page.max());
    }

    /**
     * Counts the hierarchies that {@link #listHierarchies} lists on all pages together.
     *
     * @return the number of hierarchies
     */
    public long countHierarchies() {
        store.defaultId();
        return store.countAll();
    }

    /**
     * Returns a hierarchy.
     *
     * @param id the ID
     * @return the hierarchy
     * @throws FuhitoException when the realm has no such hierarchy
     */
    public Hierarchy getHierarchy(HierarchyId id) {
        return store.findById(id).orElseThrow(() -> FuhitoException.notFound("hierarchy.not_found",
                Map.of("id", id)));
    }

    /**
     * Finds a hierarchy by ID. The default hierarchy is always there.
     *
     * @param id the ID
     * @return the hierarchy, or empty when the realm has none with the ID
     */
    public Optional<Hierarchy> findById(HierarchyId id) {
        store.defaultId();
        return store.findById(id);
    }

    /**
     * Finds a hierarchy by code. The default hierarchy is always there.
     *
     * @param code the code
     * @return the hierarchy, or empty when the realm has none with the code
     */
    public Optional<Hierarchy> findByCode(HierarchyCode code) {
        store.defaultId();
        return store.findByCode(code);
    }

    /**
     * Creates a hierarchy.
     *
     * @param code the code
     * @param name the name
     * @return the new hierarchy
     * @throws FuhitoException when a value is bad or the code is taken
     */
    public Hierarchy createHierarchy(HierarchyCode code, String name) {
        Checks.requiredValue("code", code);
        access.requireWholeRealm();
        // The default hierarchy exists from here on, so its code is taken too.
        store.defaultId();
        if (store.findByCode(code).isPresent()) {
            throw FuhitoException.dataConflict("hierarchy.code_taken", Map.of("code", code));
        }
        Hierarchy hierarchy = new Hierarchy(ExtensionId.randomId(HierarchyId::new), code,
                Checks.requiredName("name", name), 1);
        store.insertNew(hierarchy);
        return hierarchy;
    }

    /**
     * Renames a hierarchy. The code never changes.
     *
     * @param id the ID
     * @param name the new name
     * @return the changed hierarchy
     * @throws FuhitoException when the hierarchy does not exist or the name is bad
     */
    public Hierarchy renameHierarchy(HierarchyId id, String name) {
        Hierarchy current = getHierarchy(id);
        access.requireWholeRealm();
        store.updateExisting(new Hierarchy(id, current.code(), Checks.requiredName("name", name), current.version()));
        return getHierarchy(id);
    }

    /**
     * Deletes a hierarchy. The default hierarchy and a hierarchy with parent links cannot be deleted.
     *
     * @param id the ID
     * @throws FuhitoException when the hierarchy does not exist, is the default one, or has parent links
     */
    public void deleteHierarchy(HierarchyId id) {
        Hierarchy hierarchy = getHierarchy(id);
        access.requireWholeRealm();
        if (hierarchy.isDefault()) {
            throw FuhitoException.dataConflict("hierarchy.default", Map.of("id", id));
        }
        if (store.hasLinks(id)) {
            throw FuhitoException.dataConflict("hierarchy.in_use", Map.of("id", id));
        }
        store.deleteById(id);
    }
}
