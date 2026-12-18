package net.exoego.keycloak.fuhito.store;

import java.time.Instant;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.PersonId;

/**
 * Removes what identifies a person from the stored data about one user, and keeps the records.
 */
public interface UserDataMasker {

    /**
     * Tells when the data of a person was masked.
     *
     * @param personId the ID of the person
     * @return the time of the masking, or empty when the data was never masked
     */
    Optional<Instant> maskedAt(PersonId personId);

    /**
     * Clears the names of a person, and the staff numbers, the leave reasons, the end reasons, the numbers of
     * qualifications, the external IDs, and the free attributes of the person and of its records. Every ID, the org
     * units, the job titles, the occupations, and the dates stay.
     *
     * @param personId the ID of the person
     * @param now the time to record as the time of the masking
     */
    void maskPerson(PersonId personId, Instant now);

    /**
     * Takes the mask of a person away. What the mask cleared stays cleared.
     *
     * @param personId the ID of the person
     * @return whether the data of the person was masked
     */
    boolean unmaskPerson(PersonId personId);
}
