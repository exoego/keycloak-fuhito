package net.exoego.keycloak.fuhito.store;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.EmploymentTerms;

/**
 * Storage of the periods of service of one realm.
 */
public interface PeriodOfServiceStore {

    /**
     * Finds a period of service by ID.
     *
     * @param id the ID
     * @return the period of service, or empty when the realm has no such period of service
     */
    Optional<PeriodOfService> find(String id);

    /**
     * Lists the periods of service that use a staff number.
     *
     * @param staffNumber the staff number
     * @return the periods of service
     */
    List<PeriodOfService> findByStaffNumber(String staffNumber);

    /**
     * Lists the periods of service that use one of several staff numbers.
     *
     * @param staffNumbers the staff numbers
     * @return the periods of service
     */
    default List<PeriodOfService> findByStaffNumbers(Collection<String> staffNumbers) {
        return staffNumbers.stream().distinct().flatMap(number -> findByStaffNumber(number).stream()).toList();
    }

    /**
     * Lists the periods of service of a user, oldest first.
     *
     * @param userId the ID of the user
     * @return the periods of service
     */
    List<PeriodOfService> findByUser(String userId);

    /**
     * Lists the periods of service of several users, oldest first.
     *
     * @param userIds the IDs of the users
     * @return the periods of service of those users
     */
    List<PeriodOfService> findByUsers(Collection<String> userIds);

    /**
     * Lists the periods of service with the given IDs.
     *
     * @param ids the IDs
     * @return the periods of service that exist in the realm
     */
    List<PeriodOfService> findAll(Collection<String> ids);

    /**
     * Gives the user of each period of service with the given IDs.
     *
     * @param ids the IDs of the periods of service
     * @return the ID of the user by the ID of the period of service. A period of service whose person has no user is
     *         left out.
     */
    default Map<String, String> usersOfPeriodsOfService(Collection<String> ids) {
        Map<String, String> result = new HashMap<>();
        findAll(ids).stream()
                .filter(periodOfService -> periodOfService.userId() != null)
                .forEach(periodOfService -> result.put(periodOfService.id(), periodOfService.userId()));
        return result;
    }

    /**
     * Lists every period of service that names an org unit as its employer, oldest first. A period of service with an
     * external employer names no org unit.
     * This is for an operation that changes all of them in one write.
     *
     * @param employerId the ID of the org unit
     * @return the periods of service
     */
    List<PeriodOfService> findByEmployer(String employerId);

    /**
     * Lists the periods of service of a person, oldest first.
     *
     * @param personId the ID of the person
     * @return the periods of service
     */
    List<PeriodOfService> findByPerson(String personId);

    /**
     * Lists the periods of service of several people.
     *
     * @param personIds the IDs of the people
     * @return the periods of service of those people
     */
    default List<PeriodOfService> findByPeople(Collection<String> personIds) {
        return personIds.stream().distinct().flatMap(id -> findByPerson(id).stream()).toList();
    }

    /**
     * Lists the terms that are valid on a date for the given periods of service.
     *
     * @param periodOfServiceIds the IDs of the periods of service
     * @param date the date
     * @return at most one set of terms for each period of service
     */
    List<EmploymentTerms> termsOn(Collection<String> periodOfServiceIds, LocalDate date);

    /**
     * Stores a new period of service.
     *
     * @param periodOfService the period of service
     */
    default void insert(PeriodOfService periodOfService) {
        insertAll(List.of(periodOfService));
    }

    /**
     * Stores new periods of service.
     *
     * @param periodsOfService the periods of service
     */
    void insertAll(List<PeriodOfService> periodsOfService);

    /**
     * Lists all terms of a period of service, oldest first.
     *
     * @param periodOfServiceId the ID of the period of service
     * @return the terms
     */
    List<EmploymentTerms> terms(String periodOfServiceId);

    /**
     * Stores new terms.
     *
     * @param terms the terms
     */
    void insertTerms(EmploymentTerms terms);

    /**
     * Stores the new state of existing terms.
     *
     * @param terms the terms
     */
    default void updateTerms(EmploymentTerms terms) {
        updateAllTerms(List.of(terms));
    }

    /**
     * Stores the new state of several existing terms.
     *
     * @param terms the terms
     */
    void updateAllTerms(List<EmploymentTerms> terms);

    /**
     * Stores the new state of an existing period of service.
     * The link to the period of service that it continues never changes, so only {@link #insert} writes it.
     *
     * @param periodOfService the period of service
     */
    void update(PeriodOfService periodOfService);

    /**
     * Removes a period of service with the IDs that systems have for it. Its terms and assignments must be removed
     * first.
     *
     * @param id the ID
     */
    void delete(String id);

    /**
     * Removes terms.
     *
     * @param termsId the ID of the terms
     */
    default void deleteTerms(String termsId) {
        deleteAllTerms(List.of(termsId));
    }

    /**
     * Removes several terms.
     *
     * @param termsIds the IDs of the terms
     */
    void deleteAllTerms(Collection<String> termsIds);

    /**
     * What a list of periods of service keeps. A value that is null keeps everything.
     *
     * @param staffNumber the staff number
     * @param employerId the ID of the org unit that employs
     * @param externalEmployerId the ID of the reference item of the external employer that employs
     * @param date a date on which the period of service holds
     * @param termsDate the date of the terms whose contract end is compared
     * @param contractEndFrom the earliest contract end
     * @param contractEndTo the first date after the latest contract end
     */
    record Search(String staffNumber, String employerId, String externalEmployerId, LocalDate date,
            LocalDate termsDate, LocalDate contractEndFrom, LocalDate contractEndTo) {

        /**
         * Makes a search that does not look at contracts.
         *
         * @param staffNumber the staff number
         * @param employerId the ID of the org unit that employs
         * @param date a date on which the period of service holds
         */
        public Search(String staffNumber, String employerId, LocalDate date) {
            this(staffNumber, employerId, null, date, null, null, null);
        }

        /**
         * Tells whether the search looks at contracts.
         *
         * @return true when it has a bound of the contract end
         */
        public boolean byContractEnd() {
            return contractEndFrom != null || contractEndTo != null;
        }
    }

    /**
     * Lists a page of the periods of service that match a search, by ID.
     *
     * @param search what to keep
     * @param afterId the ID after which the page starts, or null for the start
     * @param first the number of periods of service to skip
     * @param max the largest number of periods of service to return
     * @return the periods of service of the page
     */
    List<PeriodOfService> search(Search search, String afterId, int first, int max);

    /**
     * Counts the periods of service that match a search.
     *
     * @param search what to keep
     * @return the number of periods of service
     */
    long count(Search search);

    /**
     * Lists every period of the terms of several periods of service, by period of service and then oldest first.
     *
     * @param periodOfServiceIds the IDs of the periods of service
     * @return the terms
     */
    List<EmploymentTerms> termsOf(Collection<String> periodOfServiceIds);
}
