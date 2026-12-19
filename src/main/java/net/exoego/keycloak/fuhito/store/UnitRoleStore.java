package net.exoego.keycloak.fuhito.store;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;

/**
 * Storage of the roles over org units of one realm.
 */
public interface UnitRoleStore {

    /**
     * Finds a role by ID.
     *
     * @param id the ID
     * @return the role, or empty when the realm has none with the ID
     */
    Optional<UnitRole> findById(UnitRoleId id);

    /**
     * Lists the roles of a period of service over all time, oldest first.
     *
     * @param periodOfServiceId the ID of the period of service
     * @return the roles
     */
    List<UnitRole> findByPeriodOfService(PeriodOfServiceId periodOfServiceId);

    /**
     * Lists the roles of several periods of service over all time. The roles of one period of service come oldest
     * first.
     *
     * @param periodOfServiceIds the IDs of the periods of service
     * @return the roles
     */
    default List<UnitRole> findByPeriodsOfService(Collection<PeriodOfServiceId> periodOfServiceIds) {
        return periodOfServiceIds.stream().distinct().flatMap(id -> findByPeriodOfService(id).stream()).toList();
    }

    /**
     * Lists a page of the roles over an org unit on a date. These are the roles over the unit, and the roles over
     * a unit above that cover the units below. The nearest unit comes first, then the code of the role.
     *
     * @param hierarchyId the ID of the default hierarchy
     * @param orgUnitId the ID of the org unit
     * @param roleId the ID of the role to keep, or null for every role
     * @param nearest true to keep, for each role, only the holders of the nearest unit
     * @param date the date
     * @param first the number of roles to skip
     * @param max the largest number of roles to return
     * @return the roles of the page
     */
    List<UnitRole> holdersOn(HierarchyId hierarchyId, OrgUnitId orgUnitId, RefItemId roleId, boolean nearest,
            LocalDate date, int first, int max);

    /**
     * Counts the roles that {@link #holdersOn} lists on all pages together.
     *
     * @param hierarchyId the ID of the default hierarchy
     * @param orgUnitId the ID of the org unit
     * @param roleId the ID of the role to keep, or null for every role
     * @param nearest true to keep, for each role, only the holders of the nearest unit
     * @param date the date
     * @return the number of roles
     */
    long countHoldersOn(HierarchyId hierarchyId, OrgUnitId orgUnitId, RefItemId roleId, boolean nearest,
            LocalDate date);

    /**
     * Lists a page of the roles of a person on a date, in the order of the start, then the ID.
     *
     * @param personId the ID of the person
     * @param date the date
     * @param first the number of roles to skip
     * @param max the largest number of roles to return
     * @return the roles of the page
     */
    List<UnitRole> ofPersonOn(PersonId personId, LocalDate date, int first, int max);

    /**
     * Counts the roles that {@link #ofPersonOn} lists on all pages together.
     *
     * @param personId the ID of the person
     * @param date the date
     * @return the number of roles
     */
    long countOfPersonOn(PersonId personId, LocalDate date);

    /**
     * Stores a new role.
     *
     * @param role the role
     */
    default void insertNew(UnitRole role) {
        insertAll(List.of(role));
    }

    /**
     * Stores new roles.
     *
     * @param roles the roles
     */
    void insertAll(List<UnitRole> roles);

    /**
     * What a list of the roles of a date across the realm keeps. A value that is null keeps everything.
     *
     * @param roleId the ID of the role
     * @param orgUnitId the ID of the org unit that the role is over. A unit above does not count.
     * @param date the date on which the roles hold
     */
    record UnitRoleFilter(RefItemId roleId, OrgUnitId orgUnitId, LocalDate date) {
    }

    /**
     * Lists a page of the roles that match a search, ordered by ID.
     *
     * @param search what to keep
     * @param afterId the ID after which the page starts, or null for the start
     * @param first the number of roles to skip
     * @param max the largest number of roles to return
     * @return the roles of the page
     */
    List<UnitRole> searchOn(UnitRoleFilter search, String afterId, int first, int max);

    /**
     * Counts the roles that match a search.
     *
     * @param search what to keep
     * @return the number of roles
     */
    long countSearchOn(UnitRoleFilter search);

    /**
     * Stores the new period of a role.
     *
     * @param role the role with its new period
     */
    default void updateExisting(UnitRole role) {
        updateAll(List.of(role));
    }

    /**
     * Stores the new periods of several roles.
     *
     * @param roles the roles with their new periods
     */
    void updateAll(List<UnitRole> roles);

    /**
     * Deletes a role.
     *
     * @param id the ID
     */
    default void deleteById(UnitRoleId id) {
        deleteAll(List.of(id));
    }

    /**
     * Deletes several roles.
     *
     * @param ids the IDs
     */
    void deleteAll(Collection<UnitRoleId> ids);
}
