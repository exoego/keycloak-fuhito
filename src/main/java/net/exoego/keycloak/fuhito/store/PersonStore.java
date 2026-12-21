package net.exoego.keycloak.fuhito.store;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * Storage of the people of one realm.
 */
public interface PersonStore {

    /**
     * Finds a person by ID.
     *
     * @param id the ID
     * @return the person, or empty when the realm has no such person
     */
    Optional<Person> findById(PersonId id);

    /**
     * Finds the person that is linked to a Keycloak user.
     *
     * @param userId the ID of the user
     * @return the person, or empty when no person is linked to the user
     */
    Optional<Person> findByUser(UserId userId);

    /**
     * Lists the people with the given IDs.
     *
     * @param ids the IDs
     * @return the people that exist in the realm, in no order
     */
    default List<Person> findAll(Collection<PersonId> ids) {
        return ids.stream().distinct().map(this::findById).flatMap(Optional::stream).toList();
    }

    /**
     * Lists the people that are linked to some Keycloak users.
     *
     * @param userIds the IDs of the users
     * @return the people, in no order
     */
    default List<Person> findByUsers(Collection<UserId> userIds) {
        return userIds.stream().distinct().map(this::findByUser).flatMap(Optional::stream).toList();
    }

    /**
     * Lists the people of the realm, ordered by ID.
     *
     * @param afterId the ID of the person that the list goes on after, or null to start at the first one
     * @param first the number of people to skip
     * @param max the largest number of people to return
     * @return the people
     */
    List<Person> listPage(String afterId, int first, int max);

    /**
     * Finds people of the realm, ordered by ID.
     *
     * @param userId the ID of the Keycloak user that the person is linked to, or null for any
     * @param text a text that the name or the phonetic name of any language, or the first or the last name of
     *        the Keycloak user has, in any case, or null for any
     * @param staffNumber a staff number that a period of service of the person has, or null for any
     * @param afterId the ID of the person that the list goes on after, or null to start at the first one
     * @param first the number of people to skip
     * @param max the largest number of people to return
     * @return the people
     */
    List<Person> searchPage(UserId userId, String text, StaffNumber staffNumber, String afterId, int first, int max);

    /**
     * Counts the people that {@link #searchPage} finds on all pages together.
     *
     * @param userId the ID of the Keycloak user that the person is linked to, or null for any
     * @param text a text that the name or the phonetic name of any language, or the first or the last name of
     *        the Keycloak user has, in any case, or null for any
     * @param staffNumber a staff number that a period of service of the person has, or null for any
     * @return the number of people
     */
    long countMatching(UserId userId, String text, StaffNumber staffNumber);

    /**
     * Stores a new person.
     *
     * @param person the person
     */
    void insertNew(Person person);

    /**
     * Stores the new state of an existing person.
     *
     * @param person the person
     */
    void updateExisting(Person person);

    /**
     * Removes a person with the IDs that systems have for it.
     *
     * @param id the ID
     */
    void deleteById(PersonId id);

    /**
     * Counts up the version of each record whose read gives the Keycloak user of a person. These are the periods of
     * service, the assignments, the qualifications, and the roles over org units of the person, and the reporting lines
     * where the person is the manager. A write that changes the user of the person calls it, and records a propagated
     * change of each.
     *
     * @param personId the ID of the person
     * @return the records
     */
    List<PropagatedChange> countUpReadsOfUser(PersonId personId);
}
