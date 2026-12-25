package net.exoego.keycloak.fuhito.store;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonNamePeriod;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * Storage of the people of one realm.
 */
public interface PersonStore {

    /**
     * What a search of people looks for.
     *
     * @param userId the ID of the Keycloak user that the person is linked to, or null for any
     * @param text a text that the name or the phonetic name of the date in any language, or the first or the last
     *        name of the Keycloak user has, in any case, or null for any
     * @param staffNumber a staff number that a period of service of the person has, or null for any
     * @param date the date of the names
     */
    record PersonFilter(UserId userId, String text, StaffNumber staffNumber, LocalDate date) {
    }

    /**
     * Finds a person by ID, with the names of its last period.
     *
     * @param id the ID
     * @return the person, or empty when the realm has no such person
     */
    Optional<Person> findById(PersonId id);

    /**
     * Finds a person by ID, with the names of a date. A date before the first names gets the first names.
     *
     * @param id the ID
     * @param date the date of the names
     * @return the person, or empty when the realm has no such person
     */
    Optional<Person> findById(PersonId id, LocalDate date);

    /**
     * Finds the person that is linked to a Keycloak user, with the names of its last period.
     *
     * @param userId the ID of the user
     * @return the person, or empty when no person is linked to the user
     */
    Optional<Person> findByUser(UserId userId);

    /**
     * Lists the people with the given IDs, with the names of their last periods.
     *
     * @param ids the IDs
     * @return the people that exist in the realm, in no order
     */
    default List<Person> findAll(Collection<PersonId> ids) {
        return ids.stream().distinct().map(this::findById).flatMap(Optional::stream).toList();
    }

    /**
     * Lists the people with the given IDs, with the names of a date.
     *
     * @param ids the IDs
     * @param date the date of the names
     * @return the people that exist in the realm, in no order
     */
    default List<Person> findAll(Collection<PersonId> ids, LocalDate date) {
        return ids.stream().distinct().map(id -> findById(id, date)).flatMap(Optional::stream).toList();
    }

    /**
     * Lists the people that are linked to some Keycloak users, with the names of their last periods.
     *
     * @param userIds the IDs of the users
     * @return the people, in no order
     */
    default List<Person> findByUsers(Collection<UserId> userIds) {
        return userIds.stream().distinct().map(this::findByUser).flatMap(Optional::stream).toList();
    }

    /**
     * Lists the people of the realm, ordered by ID, with the names of a date.
     *
     * @param afterId the ID of the person that the list goes on after, or null to start at the first one
     * @param first the number of people to skip
     * @param max the largest number of people to return
     * @param date the date of the names
     * @return the people
     */
    List<Person> listPage(String afterId, int first, int max, LocalDate date);

    /**
     * Finds people of the realm, ordered by ID, with the names of the date of the filter.
     *
     * @param filter what the people must have
     * @param afterId the ID of the person that the list goes on after, or null to start at the first one
     * @param first the number of people to skip
     * @param max the largest number of people to return
     * @return the people
     */
    List<Person> searchPage(PersonFilter filter, String afterId, int first, int max);

    /**
     * Counts the people that {@link #searchPage} finds on all pages together.
     *
     * @param filter what the people must have
     * @return the number of people
     */
    long countMatching(PersonFilter filter);

    /**
     * Returns every period of the names of a person.
     *
     * @param id the ID of the person
     * @return the periods, oldest first. None for a person with no names.
     */
    List<PersonNamePeriod> namesOf(PersonId id);

    /**
     * Returns every period of the names of several people. The default reads them one by one.
     *
     * @param ids the IDs of the people
     * @return the periods of all of them, oldest first
     */
    default List<PersonNamePeriod> namesOfAll(Collection<PersonId> ids) {
        return ids.stream().distinct().flatMap(id -> namesOf(id).stream()).toList();
    }

    /**
     * Stores a new person.
     *
     * @param person the person
     * @param names every period of its names, or none for a person with no names
     */
    void insertNew(Person person, List<PersonNamePeriod> names);

    /**
     * Stores the new link and the new attributes of an existing person. The names have writes of their own.
     *
     * @param person the person
     */
    void updateExisting(Person person);

    /**
     * Stores the names of a new period of a stored person.
     *
     * @param names the names and their dates
     */
    void insertNames(PersonNamePeriod names);

    /**
     * Stores the names and the dates of a stored period in place of the ones it has.
     *
     * @param names the names and their dates
     */
    void updateNames(PersonNamePeriod names);

    /**
     * Removes the names of every period of a stored person.
     *
     * @param id the ID of the person
     */
    void deleteNames(PersonId id);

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
