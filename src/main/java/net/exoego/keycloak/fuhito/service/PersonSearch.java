package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;

import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * The filters of a list of people, and the date of their names. A filter that is null keeps every person.
 *
 * @param userId the ID of the Keycloak user that the person is linked to
 * @param text a text that a name of the person on the date or of its Keycloak user has, in any case
 * @param staffNumber a staff number that a period of service of the person has
 * @param asOf the date of the names, or null for today
 */
public record PersonSearch(UserId userId, String text, StaffNumber staffNumber, LocalDate asOf) {

    /** Every person, with the names of today. */
    public static final PersonSearch EVERYONE = new PersonSearch(null, null, null, null);
}
