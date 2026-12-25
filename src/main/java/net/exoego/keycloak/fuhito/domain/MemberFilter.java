package net.exoego.keycloak.fuhito.domain;

import java.time.LocalDate;

/**
 * Which assignments of a date a list of members keeps. A value that is null keeps everything.
 *
 * @param date the date that the assignments hold on
 * @param occupationId the ID of an occupation to keep
 * @param jobTitleId the ID of a job title to keep
 * @param kindId the ID of an assignment kind to keep
 * @param status an employment status to keep
 * @param seconded which side of a secondment to keep
 * @param places the work location and the cost center to keep
 */
public record MemberFilter(LocalDate date, RefItemId occupationId, RefItemId jobTitleId, RefItemId kindId,
        EmploymentStatus status, Seconded seconded, Places places) {

    /**
     * Makes a filter that keeps every assignment of a date.
     *
     * @param date the date
     * @return the filter
     */
    public static MemberFilter keepingAllOn(LocalDate date) {
        return new MemberFilter(date, null, null, null, null, null, null);
    }

    /**
     * A filter on whether a person works outside the legal entity that employs them.
     *
     * @param wanted true to keep the seconded people, false to keep everyone else
     * @param hierarchyId the ID of the default hierarchy, which says which legal entity a unit belongs to
     */
    public record Seconded(boolean wanted, HierarchyId hierarchyId) {
    }

    /**
     * A filter on the work location and the cost center that apply to an assignment on the date. Each is the one
     * of the assignment, else the one of its org unit, else the one of the nearest unit above it.
     *
     * @param workLocationId the ID of a work location to keep, or null for all
     * @param costCenterId the ID of a cost center to keep, or null for all
     * @param hierarchyId the ID of the default hierarchy, which says which units are above
     */
    public record Places(RefItemId workLocationId, RefItemId costCenterId, HierarchyId hierarchyId) {
    }
}
