package net.exoego.keycloak.fuhito.service;

import java.util.List;

import net.exoego.keycloak.fuhito.domain.Employment;
import net.exoego.keycloak.fuhito.domain.ExternalEmployerCode;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * An employment with its periods of service.
 *
 * @param employment the employment
 * @param userId the ID of the Keycloak user of the person, or null
 * @param externalEmployer the code of the external employer, or null
 * @param periodsOfService the periods of service, oldest first
 */
public record EmploymentView(Employment employment, UserId userId, ExternalEmployerCode externalEmployer,
        List<PeriodOfService> periodsOfService) {
}
