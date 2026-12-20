package net.exoego.keycloak.fuhito.domain;

import java.util.Map;

/**
 * A license or certificate that a person holds.
 *
 * @param id the ID
 * @param personId the ID of the person
 * @param userId the ID of the Keycloak user that the person is linked to, or null. It is read from the person.
 * @param kindId the ID of the qualification kind
 * @param number the number of the license or certificate, or null
 * @param period the dates when the qualification is valid
 * @param attributes free values that the realm defines
 * @param source the name of the system that made the qualification, or null. Its IDs in each system are stored
 *        apart.
 * @param version the number that each write of the resource counts up. A new resource has 1.
 */
public record Qualification(QualificationId id, PersonId personId, UserId userId, RefItemId kindId, String number,
        ValidPeriod period, Map<String, Object> attributes, SourceSystem source, long version) {
}
