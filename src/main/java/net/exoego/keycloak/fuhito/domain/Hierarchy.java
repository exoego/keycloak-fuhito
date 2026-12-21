package net.exoego.keycloak.fuhito.domain;

/**
 * A named tree of org units. Every realm has the default one.
 *
 * @param id the ID
 * @param code the code. It is unique in the realm and never changes.
 * @param name the name
 * @param version the number that each write of the resource counts up. A new resource has 1.
 */
public record Hierarchy(HierarchyId id, HierarchyCode code, String name, long version) {

    /**
     * Tells whether this is the hierarchy that every realm has.
     *
     * @return true for the default hierarchy
     */
    public boolean isDefault() {
        return HierarchyCode.DEFAULT.equals(code);
    }
}
