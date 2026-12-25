package net.exoego.keycloak.fuhito.rest;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.PersonNamePeriod;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.PersonHistory;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "PersonHistory",
        description = "Everything that is stored about one person over time.",
        requiredProperties = {"versions", "periodsOfService", "assignments"})
public record PersonHistoryRepresentation(
        @Schema(description = "The ID of the person. A user with no person has none.")
        String personId,
        @Schema(description = "The ID of the Keycloak user that the person is linked to.")
        String userId,
        @Schema(
                description = "When the personal data of the person was masked, in UTC. It is missing when it never "
                        + "was.",
                format = "date-time")
        String maskedAt,
        @Schema(description = "The names of each period, oldest first. A person with no names of its own has none, "
                + "and so has a masked person.")
        List<Names> versions,
        @Schema(description = "The periods of service with their terms, oldest first.")
        List<PeriodOfServiceRepresentation> periodsOfService,
        @Schema(description = "The assignments with their details, oldest first.")
        List<AssignmentRepresentation> assignments) {

    @Schema(
            name = "PersonNames",
            description = "The names of a person for a period.",
            requiredProperties = {"name", "primaryLanguage", "names"})
    public record Names(
            @Schema(description = "The first date. It is missing for names that hold from the start.")
            LocalDate validFrom,
            @Schema(description = "The first date after the period. It is missing for no end.")
            LocalDate validTo,
            @Schema(description = "The name in the language of the request, as `GET /people/{id}` gives it.")
            String name,
            @Schema(description = "The phonetic name in the language of the request.")
            String phoneticName,
            @Schema(description = "The language tag of the primary names. It is a key of `names`.")
            String primaryLanguage,
            @Schema(description = "The names by language tag.")
            Map<String, PersonName> names) {

        static Names ofPeriod(PersonNamePeriod period, Locale language) {
            PersonName read = period.names().valueIn(language);
            return new Names(period.validFrom(), period.validTo(), read.name(), read.phoneticName(),
                    LanguageTags.textOf(period.names().primaryLanguage()),
                    LanguageTags.keysAsText(period.names().byLanguage()));
        }
    }

    /**
     * What a person has of its own, beside the periods of service and the assignments.
     *
     * @param maskedAt the time of the mask, or empty
     * @param names every period of the names, oldest first
     */
    record OwnData(Optional<Instant> maskedAt, List<PersonNamePeriod> names) {
    }

    // The IDs of every period of service and of every assignment are read with one query for each.
    static PersonHistoryRepresentation ofHistory(PersonHistory history, OwnData own, ExternalIdService externalIds,
            Locale language) {
        ExternalIdLists periodOfServiceIds = externalIds.readLists(
                history.periodsOfService().stream().map(view -> view.periodOfService().id()).toList());
        ExternalIdLists assignmentIds = externalIds.readLists(
                history.assignments().stream().map(view -> view.assignmentId()).toList());
        return new PersonHistoryRepresentation(ExtensionId.textOf(history.personId()),
                KeycloakId.textOf(history.userId()),
                own.maskedAt().map(Instant::toString).orElse(null),
                own.names().stream().map(period -> Names.ofPeriod(period, language)).toList(),
                history.periodsOfService().stream().map(view -> PeriodOfServiceRepresentation.ofView(view,
                periodOfServiceIds))
                        .toList(),
                history.assignments().stream().map(view -> AssignmentRepresentation.ofView(view, assignmentIds))
                        .toList());
    }
}
