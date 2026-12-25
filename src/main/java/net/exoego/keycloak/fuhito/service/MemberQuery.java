package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;

/**
 * The options of a request to list the members of an org unit. They are not checked yet.
 *
 * @param asOf the date, or null for today
 * @param includeDescendants true to also list the members of every unit below
 * @param hierarchy the code of the hierarchy that says what is below the unit, or null for the default one
 * @param first the number of members to skip, or null for 0
 * @param max the largest number of members to return, or null for 100. At most 1000 are returned.
 * @param after the cursor of the page before, or null to start at the first member
 * @param criteria which members to keep
 */
public record MemberQuery(LocalDate asOf, boolean includeDescendants, HierarchyCode hierarchy, Integer first,
        Integer max, String after, MemberCriteria criteria) {

    /**
     * Makes the options of a request for the members of the unit itself, with no filter.
     *
     * @param asOf the date, or null for today
     * @return the options
     */
    public static MemberQuery onDate(LocalDate asOf) {
        return new MemberQuery(asOf, false, null, null, null, null, MemberCriteria.NONE);
    }

    public MemberQuery withIncludeDescendants(boolean value) {
        return new MemberQuery(asOf, value, hierarchy, first, max, after, criteria);
    }

    public MemberQuery withHierarchy(HierarchyCode value) {
        return new MemberQuery(asOf, includeDescendants, value, first, max, after, criteria);
    }

    public MemberQuery withFirst(Integer value) {
        return new MemberQuery(asOf, includeDescendants, hierarchy, value, max, after, criteria);
    }

    public MemberQuery withMax(Integer value) {
        return new MemberQuery(asOf, includeDescendants, hierarchy, first, value, after, criteria);
    }

    public MemberQuery withAfter(String value) {
        return new MemberQuery(asOf, includeDescendants, hierarchy, first, max, value, criteria);
    }

    public MemberQuery withCriteria(MemberCriteria value) {
        return new MemberQuery(asOf, includeDescendants, hierarchy, first, max, after, value);
    }
}
