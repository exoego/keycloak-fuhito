package net.exoego.keycloak.fuhito.domain;

import java.time.LocalDate;
import java.util.Map;

/**
 * A person that the realm knows. A person does not need a Keycloak user.
 *
 * @param id the ID
 * @param userId the ID of the linked Keycloak user, or null
 * @param names the names on the date of the read in each language, or null when only Keycloak has the name
 * @param attributes free values that the realm defines
 * @param source the name of the system that made the person, or null. Its IDs in each system are stored apart.
 * @param version the number that each write of the resource counts up. A new resource has 1.
 * @param validFrom the first date of the names, or null when they hold from the start or the person has none
 * @param validTo the first date after the names, or null when they have no end or the person has none
 */
public record Person(PersonId id, UserId userId, Localized<PersonName> names, Map<String, Object> attributes,
        SourceSystem source, long version, LocalDate validFrom, LocalDate validTo) {

    /**
     * Makes a person with names that have no dates, or with no names.
     *
     * @param id the ID
     * @param userId the ID of the linked Keycloak user, or null
     * @param names the names in each language, or null when only Keycloak has the name
     * @param attributes free values that the realm defines
     * @param source the name of the system that made the person, or null
     * @param version the number that each write of the resource counts up
     */
    public Person(PersonId id, UserId userId, Localized<PersonName> names, Map<String, Object> attributes,
            SourceSystem source, long version) {
        this(id, userId, names, attributes, source, version, null, null);
    }

    /**
     * Returns the person with the names of a period.
     *
     * @param period the names and their dates, or null for no names
     * @return the person with those names
     */
    public Person withNames(PersonNamePeriod period) {
        return period == null ? new Person(id, userId, null, attributes, source, version)
                : new Person(id, userId, period.names(), attributes, source, version, period.validFrom(),
                        period.validTo());
    }
}
