package net.exoego.keycloak.fuhito.store;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * Finds the stored resources that a write changes besides the one that its path names, so that the write can lock
 * them all before it changes any. Each result has the IDs by the first part of the path of their kind, for example
 * {@code periods-of-service}. Only the IDs are read, so the rows are still unread when the write locks them.
 */
public interface WriteScopes {

    /**
     * Finds a person with the periods of service and the qualifications of the person, and with what
     * {@link #periodOfService(PeriodOfServiceId)} finds for each period of service. It also finds the reporting lines
     * where the person is the manager. A mask and an erase change them.
     *
     * @param personId the ID of the person
     * @return the IDs
     */
    Map<String, Set<String>> personData(PersonId personId);

    /**
     * Finds the same as {@link #personData(PersonId)} for the person of a user.
     *
     * @param userId the ID of the Keycloak user
     * @return the IDs, or none when the user has no person
     */
    Map<String, Set<String>> userData(UserId userId);

    /**
     * Finds the Keycloak user that a person is linked to. A mask that empties the name of the user locks the user
     * before anything else.
     *
     * @param personId the ID of the person
     * @return the ID of the user, or empty when the person has none or does not exist
     */
    Optional<UserId> userOfPerson(PersonId personId);

    /**
     * Finds a period of service with its assignments, the reporting lines of the assignments, and its roles over org
     * units. An end and a transfer of the period of service end them. It also finds the assignments of every other
     * period of service of the person, whose {@code endedOnStart} an end can change, and the person, so that two writes
     * of periods of service of one person check their dates in turn.
     *
     * @param periodOfServiceId the ID of the period of service
     * @return the IDs
     */
    Map<String, Set<String>> periodOfService(PeriodOfServiceId periodOfServiceId);

    /**
     * Finds the same as {@link #periodOfService(PeriodOfServiceId)} for every period of service of an employer. A
     * transfer of everyone of the employer ends them.
     *
     * @param employerId the ID of the org unit that employs
     * @return the IDs
     */
    Map<String, Set<String>> periodsOfEmployer(OrgUnitId employerId);

    /**
     * Finds the assignments of every period of service of the person of a period of service. A new assignment can
     * change
     * {@code endedOnStart} of any of them, and a switch of the primary flag changes the ones of the period of service.
     *
     * @param periodOfServiceId the ID of the period of service
     * @return the IDs
     */
    Map<String, Set<String>> assignmentsOfPerson(PeriodOfServiceId periodOfServiceId);

    /**
     * Finds the assignments of every period of service of the person of an assignment, with the assignment itself. A
     * write of the assignment can change {@code endedOnStart} of the others.
     *
     * @param assignmentId the ID of the assignment
     * @return the IDs
     */
    Map<String, Set<String>> assignmentsBeside(AssignmentId assignmentId);
}
