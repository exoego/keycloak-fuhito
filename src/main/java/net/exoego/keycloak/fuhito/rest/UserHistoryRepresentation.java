package net.exoego.keycloak.fuhito.rest;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.UserHistory;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "UserHistory",
        description = "Everything that is stored about one person over time.",
        requiredProperties = {"periodsOfService", "assignments"})
public record UserHistoryRepresentation(
        @Schema(description = "The ID of the person. A user with no person has none.")
        String personId,
        @Schema(description = "The ID of the Keycloak user that the person is linked to.")
        String userId,
        @Schema(
                description = "When the personal data of the person was masked, in UTC. It is missing when it never "
                        + "was.",
                format = "date-time")
        String maskedAt,
        @Schema(description = "The periods of service with their terms, oldest first.")
        List<PeriodOfServiceRepresentation> periodsOfService,
        @Schema(description = "The assignments with their details, oldest first.")
        List<AssignmentRepresentation> assignments) {

    // The IDs of every period of service and of every assignment are read with one query for each.
    static UserHistoryRepresentation ofHistory(UserHistory history, Optional<Instant> maskedAt,
            ExternalIdService externalIds) {
        ExternalIdLists periodOfServiceIds = externalIds.readLists(ExternalId.ResourceKind.PERIOD_OF_SERVICE,
                history.periodsOfService().stream().map(view -> view.periodOfService().id().value()).toList());
        ExternalIdLists assignmentIds = externalIds.readLists(ExternalId.ResourceKind.ASSIGNMENT,
                history.assignments().stream().map(view -> view.assignmentId().value()).toList());
        return new UserHistoryRepresentation(ExtensionId.textOf(history.personId()),
                KeycloakId.textOf(history.userId()),
                maskedAt.map(Instant::toString).orElse(null),
                history.periodsOfService().stream().map(view -> PeriodOfServiceRepresentation.ofView(view,
                periodOfServiceIds))
                        .toList(),
                history.assignments().stream().map(view -> AssignmentRepresentation.ofView(view, assignmentIds))
                        .toList());
    }
}
