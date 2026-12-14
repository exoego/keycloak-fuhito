package net.exoego.keycloak.fuhito.rest;

import java.util.List;
import java.util.Objects;

import net.exoego.keycloak.fuhito.service.EmploymentService;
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
    public record Period(String id, String validFrom, String validTo) {
    }

    static EmploymentRepresentation ofView(EmploymentService.EmploymentView view) {
        var e = view.employment();
        return new EmploymentRepresentation(e.id(), e.personId(), view.userId(), e.employer().legalEntityId(),
                view.externalEmployer(), e.staffNumber(), view.periodsOfService().stream()
                        .map(p -> new Period(p.id(), p.period().from().toString(),
                                Objects.toString(p.period().to(), null)))
                        .toList());
    }
}
