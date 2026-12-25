package net.exoego.keycloak.fuhito.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * The names of a person for a period. The periods of one person have no gaps, and the last one has no end.
 *
 * @param id the ID
 * @param personId the ID of the person
 * @param validFrom the first date of the names, or null when they hold from the start
 * @param validTo the first date after the names, or null when they have no end
 * @param names the names by language tag
 */
public record PersonNamePeriod(PersonNamePeriodId id, PersonId personId, LocalDate validFrom, LocalDate validTo,
        Localized<PersonName> names) {

    /**
     * Creates the names of a period.
     *
     * @throws IllegalArgumentException when {@code validTo} is not after {@code validFrom}
     */
    public PersonNamePeriod {
        if (validFrom != null && validTo != null && !validTo.isAfter(validFrom)) {
            throw new IllegalArgumentException("validTo must be after validFrom: " + validFrom + " to " + validTo);
        }
    }

    /**
     * Tells whether the names hold on a date.
     *
     * @param date the date
     * @return true when the date is in the period
     */
    public boolean holdsOn(LocalDate date) {
        return (validFrom == null || !date.isBefore(validFrom)) && (validTo == null || date.isBefore(validTo));
    }

    /**
     * Returns these names with a new end.
     *
     * @param to the first date after the names, or null for no end
     * @return the names with the new end
     */
    public PersonNamePeriod endingAt(LocalDate to) {
        return new PersonNamePeriod(id, personId, validFrom, to, names);
    }

    /**
     * Returns other names for the same period.
     *
     * @param newNames the names by language tag
     * @return the names of the period
     */
    public PersonNamePeriod withNames(Localized<PersonName> newNames) {
        return new PersonNamePeriod(id, personId, validFrom, validTo, newNames);
    }

    /**
     * Picks the names that a read of a date shows. A person has no dates of its own, and a record of any date may
     * name the person. So a date before the first period shows the first names.
     *
     * @param all every period of one person, oldest first
     * @param date the date
     * @return the names of the date, or empty for a person with no names
     */
    public static Optional<PersonNamePeriod> shownOn(List<PersonNamePeriod> all, LocalDate date) {
        return all.stream().filter(names -> names.holdsOn(date)).findFirst().or(() -> all.stream().findFirst());
    }
}
