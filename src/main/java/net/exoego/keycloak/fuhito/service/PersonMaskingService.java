package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.UserDataMasker;

/**
 * Masks the personal data of a person who left. The records stay, so that applications that refer to them by ID
 * still find them.
 */
public class PersonMaskingService {

    private final UserDataMasker masker;
    private final PeriodOfServiceStore periodsOfService;
    private final Clock clock;
    private final Clock timestamps;

    /**
     * Creates the service.
     *
     * @param masker the storage operation that masks
     * @param periodsOfService the storage of periods of service of the realm
     * @param clock the clock that decides what "today" is
     * @param timestamps the clock for the time of the masking
     */
    public PersonMaskingService(UserDataMasker masker, PeriodOfServiceStore periodsOfService, Clock clock,
            Clock timestamps) {
        this.timestamps = timestamps;
        this.masker = masker;
        this.periodsOfService = periodsOfService;
        this.clock = clock;
    }

    /**
     * Masks the data of a person. What it clears does not come back.
     * Masking again keeps the first time.
     *
     * @param personId the ID of the person
     * @return the time of the first masking
     * @throws FuhitoException when the person has a period of service that is open today or starts later
     */
    public Instant maskPerson(PersonId personId) {
        LocalDate today = LocalDate.now(clock);
        boolean active = periodsOfService.findByPerson(personId).stream()
                .anyMatch(periodOfService -> periodOfService.period().endsAfter(today));
        if (active) {
            throw FuhitoException.dataConflict("person.still_employed", Map.of("id", personId));
        }
        Instant first = masker.maskedAt(personId).orElse(Instant.now(timestamps).truncatedTo(ChronoUnit.MILLIS));
        masker.maskPerson(personId, first);
        return first;
    }

    /**
     * Takes the mask of a person away, so that the person takes every write again. What the mask cleared stays
     * cleared.
     *
     * @param personId the ID of the person
     * @throws FuhitoException when the data of the person is not masked
     */
    public void unmaskPerson(PersonId personId) {
        if (!masker.unmaskPerson(personId)) {
            throw FuhitoException.notFound("person.not_masked", Map.of("id", personId));
        }
    }

    /**
     * Tells when the data of a user was masked.
     *
     * @param personId the ID of the person
     * @return the time of the masking, or empty when the data was never masked
     */
    // sloplint-allow(slop/passthrough-wrapper): the callers would get the store, whose writes skip the checks here
    public Optional<Instant> maskedAt(PersonId personId) {
        return masker.maskedAt(personId);
    }
}
