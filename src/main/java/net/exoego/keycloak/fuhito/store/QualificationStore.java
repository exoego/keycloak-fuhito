package net.exoego.keycloak.fuhito.store;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * Storage of the qualifications of one realm.
 */
public interface QualificationStore {

    /**
     * Finds a qualification by ID.
     *
     * @param id the ID
     * @return the qualification, or empty when the realm has no such qualification
     */
    Optional<Qualification> findById(QualificationId id);

    /**
     * Lists the qualifications of a user, oldest first.
     *
     * @param userId the ID of the user
     * @return the qualifications
     */
    List<Qualification> findByUser(UserId userId);

    /**
     * Lists the qualifications of a person, oldest first.
     *
     * @param personId the ID of the person
     * @return the qualifications
     */
    List<Qualification> findByPerson(PersonId personId);

    /**
     * Stores a new qualification.
     *
     * @param qualification the qualification
     */
    void insertNew(Qualification qualification);

    /**
     * Stores the new state of an existing qualification.
     *
     * @param qualification the qualification
     */
    void updateExisting(Qualification qualification);

    /**
     * Removes a qualification with the IDs that systems have for it.
     *
     * @param id the ID
     */
    void deleteById(QualificationId id);

    /**
     * What a list of qualifications keeps. A value that is null keeps everything.
     *
     * @param kindId the ID of the kind
     * @param date a date on which the qualification holds
     */
    record QualificationFilter(RefItemId kindId, LocalDate date) {
    }

    /**
     * Lists a page of the qualifications that match a search, by ID.
     *
     * @param search what to keep
     * @param afterId the ID after which the page starts, or null for the start
     * @param first the number of qualifications to skip
     * @param max the largest number of qualifications to return
     * @return the qualifications of the page
     */
    List<Qualification> searchPage(QualificationFilter search, String afterId, int first, int max);

    /**
     * Counts the qualifications that match a search.
     *
     * @param search what to keep
     * @return the number of qualifications
     */
    long countMatching(QualificationFilter search);
}
