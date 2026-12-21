package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;
import java.util.List;

import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.service.EmploymentView;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * An employment, with its periods of service.
 *
 * @param id the ID
 * @param personId the ID of the person
 * @param userId the ID of the Keycloak user of the person, or null
 * @param employerId the ID of the org unit that employs, or null for an external employer
 * @param externalEmployer the code of the external employer, or null
 * @param staffNumber the staff number, or null
 * @param periodsOfService the periods of service, oldest first
 */
@Schema(
        name = "Employment",
        description = "A person at an employer, with the staff number that the employer gives. It holds the periods "
                + "of service of the person there. A return with the same staff number adds a period of service to "
                + "it. A period of service with no staff number has an employment of its own. No request writes an "
                + "employment. A new period of service finds it or starts it.")
public record EmploymentRepresentation(
        String id,
        String personId,
        @Schema(description = "The ID of the Keycloak user that the person is linked to.")
        String userId,
        @Schema(description = "The ID of the org unit that employs the person. It is missing for an external "
                + "employer.")
        String employerId,
        @Schema(description = "The code of the employer outside the realm.")
        String externalEmployer,
        @Schema(description = "The number that the employer gives to the person.")
        String staffNumber,
        @Schema(description = "The periods of service, oldest first. `GET /periods-of-service/{id}` reads one with "
                + "its terms.")
        List<Period> periodsOfService) {

    /**
     * A period of service of the employment.
     *
     * @param id the ID of the period of service
     * @param validFrom the first date
     * @param validTo the date after the last one, or null
     */
    @Schema(name = "EmploymentPeriodOfService")
    public record Period(String id, LocalDate validFrom, LocalDate validTo) {
    }

    static EmploymentRepresentation ofView(EmploymentView view) {
        var e = view.employment();
        return new EmploymentRepresentation(e.id().value(), e.personId().value(), KeycloakId.textOf(view.userId()),
                ExtensionId.textOf(e.employer().legalEntityId()), RefItemCode.textOf(view.externalEmployer()),
                StaffNumber.textOf(e.staffNumber()),
                view.periodsOfService().stream()
                        .map(p -> new Period(p.id().value(), p.period().from(), p.period().to()))
                        .toList());
    }
}
