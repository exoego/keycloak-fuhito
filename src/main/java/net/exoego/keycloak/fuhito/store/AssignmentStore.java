package net.exoego.keycloak.fuhito.store;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.MemberCursor;
import net.exoego.keycloak.fuhito.domain.MemberFilter;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;

/**
 * Storage of the assignments of one realm.
 */
public interface AssignmentStore {

    /**
     * Lists all rows of an assignment, oldest first.
     *
     * @param assignmentId the ID of the assignment
     * @return the rows, or an empty list when the realm has no such assignment
     */
    List<Assignment> rowsOf(AssignmentId assignmentId);

    /**
     * Lists all rows of many assignments, by the ID of the assignment and then oldest first.
     *
     * @param assignmentIds the IDs of the assignments
     * @return the rows
     */
    List<Assignment> rowsOf(Collection<AssignmentId> assignmentIds);

    /**
     * Lists all rows of all assignments of a period of service, oldest first.
     *
     * @param periodOfServiceId the ID of the period of service
     * @return the rows
     */
    List<Assignment> rowsOfPeriodOfService(PeriodOfServiceId periodOfServiceId);

    /**
     * Lists all rows of all assignments of several periods of service. The rows of one period of service come oldest
     * first.
     *
     * @param periodOfServiceIds the IDs of the periods of service
     * @return the rows
     */
    default List<Assignment> rowsOfPeriodsOfService(Collection<PeriodOfServiceId> periodOfServiceIds) {
        return periodOfServiceIds.stream().distinct().flatMap(id -> rowsOfPeriodOfService(id).stream()).toList();
    }

    /**
     * Lists the rows of all assignments of several periods of service that hold on at least one date of a range. The
     * rows of one period of service come oldest first.
     *
     * @param periodOfServiceIds the IDs of the periods of service
     * @param first the first date of the range
     * @param last the last date of the range
     * @return the rows
     */
    default List<Assignment> rowsOfPeriodsOfService(Collection<PeriodOfServiceId> periodOfServiceIds, LocalDate first,
            LocalDate last) {
        return rowsOfPeriodsOfService(periodOfServiceIds).stream()
                .filter(row -> !row.period().from().isAfter(last) && row.period().endsAfter(first))
                .toList();
    }

    /**
     * Finds the assignments that end on the start of each of some assignments. Such an assignment is of the same
     * person, in any period of service of the person. Its last row ends on the first date of the other assignment, and
     * has the primary flag of the first row of the other one.
     *
     * @param assignmentIds the IDs of the assignments
     * @return the last row of each assignment that ends on the start of one of them, by the ID of that one, in the
     *         order of the IDs of the assignments that end. An assignment with none is left out.
     */
    Map<AssignmentId, List<Assignment>> endedOnStart(Collection<AssignmentId> assignmentIds);

    /**
     * Lists the first row of each assignment of the people of some periods of service, in every period of service of
     * each person.
     *
     * @param periodOfServiceIds the IDs of the periods of service
     * @return the first rows by the ID of each of the periods of service. A period of service of a person with no
     *         assignment is left out.
     */
    Map<PeriodOfServiceId, List<Assignment>> firstRowsOfPeople(Collection<PeriodOfServiceId> periodOfServiceIds);

    /**
     * Counts up the versions of assignments whose read changed although no write changed their rows. An assignment
     * that a write of the transaction counted up already keeps its version.
     *
     * @param assignmentIds the IDs of the assignments
     */
    void countUp(Collection<AssignmentId> assignmentIds);

    /**
     * Counts the assignments to an org unit that hold on a date or after it.
     *
     * @param orgUnitId the ID of the org unit
     * @param date the date
     * @return the number of assignments
     */
    long assignmentsHoldingFrom(OrgUnitId orgUnitId, LocalDate date);

    /**
     * Lists the rows that are valid on a date in any of the given org units.
     *
     * @param orgUnitIds the IDs of the org units, at least one
     * @param date the date
     * @return the rows
     */
    List<Assignment> rowsOn(Collection<OrgUnitId> orgUnitIds, LocalDate date);

    /**
     * Lists a page of the rows of the members of an org unit on a date.
     * With descendants, the units come in tree order.
     * Inside one unit, the rows follow the display order, then the start of the row, then the assignment ID.
     *
     * @param filter which assignments to take
     * @param after the last row of the page before, or null to start at the first row
     * @param first the number of rows to skip
     * @param max the largest number of rows to return
     * @return the rows of the page
     */
    List<Assignment> membersOn(MemberFilter filter, MemberCursor after, int first, int max);

    /**
     * Counts the assignments that the same filter as {@link #membersOn} keeps, on all pages.
     *
     * @param filter the unit, the date, and what to keep
     * @return the number of assignments
     */
    long countMembersOn(MemberFilter filter);

    /**
     * Lists the rows with a source that are valid on a date.
     *
     * @param source the name of the system that the rows came from
     * @param date the date
     * @return the rows
     */
    List<Assignment> rowsBySourceOn(SourceSystem source, LocalDate date);

    /**
     * Stores a new row.
     *
     * @param row the row
     */
    default void insertNew(Assignment row) {
        insertAll(List.of(row));
    }

    /**
     * Stores new rows in their order. A row of a stored assignment counts up the version of the assignment, once in
     * the transaction. A new assignment takes the version of its first row.
     *
     * @param rows the rows
     */
    void insertAll(List<Assignment> rows);

    /**
     * Stores the new state of an existing row.
     *
     * @param row the row
     */
    default void updateExisting(Assignment row) {
        updateAll(List.of(row));
    }

    /**
     * Stores the new state of several existing rows, as {@link #updateExisting} says.
     *
     * @param rows the rows
     */
    void updateAll(List<Assignment> rows);

    /**
     * Removes a row. The IDs that systems have for the assignment go with its last row.
     *
     * @param rowId the ID of the row
     */
    default void deleteById(AssignmentRowId rowId) {
        deleteAll(List.of(rowId));
    }

    /**
     * Removes several rows, as {@link #deleteById} says.
     *
     * @param rowIds the IDs of the rows
     */
    void deleteAll(Collection<AssignmentRowId> rowIds);

    /**
     * What a list of assignments across the realm keeps. A value that is null keeps everything.
     *
     * @param orgUnitId the ID of the org unit
     * @param jobTitleId the ID of the job title
     * @param occupationId the ID of the occupation
     * @param kindId the ID of the assignment kind
     * @param date the date on which the rows hold
     */
    record AssignmentFilter(OrgUnitId orgUnitId, RefItemId jobTitleId, RefItemId occupationId, RefItemId kindId,
            LocalDate date) {
    }

    /**
     * Lists a page of the rows of a date that match a search, by the ID of the assignment.
     *
     * @param search what to keep
     * @param afterAssignmentId the ID of the assignment after which the page starts, or null for the start
     * @param first the number of rows to skip
     * @param max the largest number of rows to return
     * @return the rows of the page
     */
    List<Assignment> searchOn(AssignmentFilter search, String afterAssignmentId, int first, int max);

    /**
     * Counts the rows of a date that match a search.
     *
     * @param search what to keep
     * @return the number of rows
     */
    long countSearchOn(AssignmentFilter search);
}
