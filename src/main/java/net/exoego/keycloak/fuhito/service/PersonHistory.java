package net.exoego.keycloak.fuhito.service;

import java.util.List;

import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * Everything that is stored about one person over time.
 *
 * @param personId the ID of the person, or null for a user with no person
 * @param userId the ID of the Keycloak user that the person is linked to, or null
 * @param periodsOfService the periods of service with their terms, oldest first
 * @param assignments the assignments with their details, oldest first
 */
public record PersonHistory(PersonId personId, UserId userId, List<PeriodOfServiceView> periodsOfService,
        List<AssignmentView> assignments) {
}
