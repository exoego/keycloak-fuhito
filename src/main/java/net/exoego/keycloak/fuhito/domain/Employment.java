package net.exoego.keycloak.fuhito.domain;

/**
 * A person at an employer, with the staff number that the employer gives. It holds the periods of service of the
 * person there. A return with the same staff number adds a period of service to it. A period of service with no
 * staff number has an employment of its own.
 *
 * @param id the ID
 * @param personId the ID of the person
 * @param employer the legal entity of the realm or the external employer. It never changes.
 * @param staffNumber the number that the employer gives to the person, or null
 */
public record Employment(EmploymentId id, PersonId personId, Employer employer, StaffNumber staffNumber) {
}
