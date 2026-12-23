package net.exoego.keycloak.fuhito.store;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.DirectReport;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;

/**
 * Storage of the reporting lines of one realm.
 */
public interface ReportingLineStore {

    /**
     * Finds a reporting line by ID.
     *
     * @param id the ID
     * @return the line, or empty when the realm has no such line
     */
    Optional<ReportingLine> findById(ReportingLineId id);

    /**
     * Lists the reporting lines of an assignment, oldest first.
     *
     * @param assignmentId the ID of the assignment
     * @return the lines
     */
    List<ReportingLine> findByAssignment(AssignmentId assignmentId);

    /**
     * Lists the lines of several assignments, oldest first.
     *
     * @param assignmentIds the IDs of the assignments
     * @return the lines of those assignments
     */
    List<ReportingLine> findByAssignments(Collection<AssignmentId> assignmentIds);

    /**
     * Lists the reporting lines to a manager, oldest first.
     *
     * @param managerPersonId the ID of the person who is the manager
     * @return the lines
     */
    List<ReportingLine> findByManager(PersonId managerPersonId);

    /**
     * Stores a new reporting line.
     *
     * @param line the line
     */
    void insertNew(ReportingLine line);

    /**
     * Lists a page of the lines that hold on a date, ordered by ID.
     *
     * @param date the date
     * @param afterId the ID after which the page starts, or null for the start
     * @param max the largest number of lines
     * @return the lines
     */
    List<ReportingLine> listOn(LocalDate date, String afterId, int max);

    /**
     * Stores the new state of an existing reporting line.
     *
     * @param line the line
     */
    default void updateExisting(ReportingLine line) {
        updateAll(List.of(line));
    }

    /**
     * Stores the new state of several existing reporting lines.
     *
     * @param lines the lines
     */
    void updateAll(List<ReportingLine> lines);

    /**
     * Removes a reporting line.
     *
     * @param id the ID
     */
    default void deleteById(ReportingLineId id) {
        deleteAll(List.of(id));
    }

    /**
     * Removes several reporting lines.
     *
     * @param ids the IDs
     */
    void deleteAll(Collection<ReportingLineId> ids);

    /**
     * Lists a page of the assignments whose person reports to a manager on a date.
     * A stored line says so. For an assignment with no solid line, the manager is the head of its org unit, or
     * of the nearest org unit above that has a head. So the people of an org unit that the manager leads report
     * to the manager, and so do the people below it down to the next head, and that head.
     * The stored lines come first. Then the order is the distance from the org unit of the manager, the org
     * unit, and the assignment.
     *
     * @param hierarchyId the ID of the hierarchy that says what is below an org unit
     * @param managerPersonId the ID of the manager
     * @param date the date
     * @param first the number of entries to skip
     * @param max the largest number of entries to return
     * @return the entries of the page
     */
    List<DirectReport> reportsOn(HierarchyId hierarchyId, PersonId managerPersonId, LocalDate date, int first, int max);

    /**
     * Counts the entries that {@link #reportsOn} lists on all pages together.
     *
     * @param hierarchyId the ID of the hierarchy that says what is below an org unit
     * @param managerPersonId the ID of the manager
     * @param date the date
     * @return the number of entries
     */
    long countReportsOn(HierarchyId hierarchyId, PersonId managerPersonId, LocalDate date);

    /**
     * Runs reads that also find what the caller may not read. They are for the managers of a person whom the caller
     * may read. A manager can work above the org units of the caller, and only the IDs of the manager go out.
     *
     * @param reads the reads
     * @param <T> the type of the result
     * @return the result of the reads
     */
    default <T> T readHiddenToo(Supplier<T> reads) {
        return reads.get();
    }
}
