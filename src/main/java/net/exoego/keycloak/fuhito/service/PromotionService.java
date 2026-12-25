package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTerms;
import net.exoego.keycloak.fuhito.service.PeriodOfServiceView.TermsView;
import net.exoego.keycloak.fuhito.store.AssignmentStore;

/**
 * A promotion as one operation. It changes the grade of a period of service and the job title of an assignment on
 * one date, and keeps every value that the request does not name.
 */
public class PromotionService {

    /**
     * What a promotion wrote.
     *
     * @param periodOfService the period of service with all its terms
     * @param assignment the assignment with all its details, or null when the request named no job title and
     *        no head flag
     */
    public record Promotion(PeriodOfServiceView periodOfService, AssignmentView assignment) {
    }

    private final EmploymentService periodsOfService;
    private final AssignmentService assignments;
    private final AssignmentStore assignmentStore;

    /**
     * Creates the service.
     *
     * @param periodsOfService the operations on periods of service of the realm
     * @param assignments the operations on assignments of the realm
     * @param assignmentStore the storage of assignments of the realm
     */
    public PromotionService(EmploymentService periodsOfService, AssignmentService assignments,
            AssignmentStore assignmentStore) {
        this.periodsOfService = periodsOfService;
        this.assignments = assignments;
        this.assignmentStore = assignmentStore;
    }

    /**
     * Promotes a person on a date.
     * The change lasts until the next change that is already stored, as a change of terms or of details does.
     *
     * @param periodOfServiceId the ID of the period of service
     * @param request the date and what changes
     * @return the period of service and the assignment after the promotion
     * @throws FuhitoException when the request changes nothing, names an assignment with no job title and no
     *         head flag for it, the period of service or the assignment does not hold on the date, the assignment is of
     *         another period of service, or a code is unknown
     */
    public Promotion promotePeriodOfService(PeriodOfServiceId periodOfServiceId, PromotionRequest request) {
        Checks.requiredValue("body", request);
        LocalDate date = Checks.requiredValue("validFrom", request.validFrom());
        boolean changesAssignment = request.jobTitle() != null || request.head() != null;
        if (request.assignmentId() != null && !changesAssignment) {
            throw FuhitoException.invalidValue("period_of_service.promotion_assignment_unused",
                    Map.of("assignmentId", request.assignmentId()));
        }
        if (request.grade() == null && !changesAssignment) {
            throw FuhitoException.invalidValue("period_of_service.promotion_empty", Map.of());
        }
        TermsView current = periodsOfService.getPeriodOfService(periodOfServiceId).terms().stream()
                .filter(terms -> terms.terms().period().containsDate(date))
                .findFirst()
                .orElseThrow(() -> FuhitoException.notFound("period_of_service.not_valid_on",
                        Map.of("id", periodOfServiceId, "date", date.toString())));
        // The assignment is found first, so that a bad request fails before anything is written.
        AssignmentId assignmentId = changesAssignment ? assignmentOf(periodOfServiceId, request, date) : null;

        if (request.grade() != null) {
            PeriodOfServiceTerms terms = current.terms();
            periodsOfService.changeTerms(periodOfServiceId, new TermsChange(request.validFrom(), current.employmentType(
                    ), request.grade(), terms.status(), current.leaveReason(), terms.workPercent(),
                    terms.contractEndDate(), terms.attributes()));
        }
        AssignmentView assignment = null;
        if (assignmentId != null) {
            AssignmentView.Row details = assignments.getAssignment(assignmentId).rows().stream()
                    .filter(row -> row.row().period().containsDate(date))
                    .findFirst()
                    .orElseThrow();
            Assignment row = details.row();
            assignment = assignments.changeDetails(assignmentId, new AssignmentValues(null, null,
                    request.validFrom(), null, request.jobTitle() == null ? details.jobTitle() : request.jobTitle(),
                    details.occupation(), details.kind(), details.places().workLocation(),
                    details.places().costCenter(), request.head() == null ? row.head() : request.head(),
                    row.primary(), false, row.allocationPercent(), row.displayOrder(), row.attributes(), null,
                    null)).view();
        }
        return new Promotion(periodsOfService.getPeriodOfService(periodOfServiceId), assignment);
    }

    private AssignmentId assignmentOf(PeriodOfServiceId periodOfServiceId, PromotionRequest request, LocalDate date) {
        return assignmentStore.rowsOfPeriodOfService(periodOfServiceId).stream()
                .filter(row -> row.period().containsDate(date))
                .filter(row -> request.assignmentId() == null ? row.primary()
                        : row.assignmentId().equals(request.assignmentId()))
                .map(Assignment::assignmentId)
                .findFirst()
                .orElseThrow(() -> request.assignmentId() == null
                        ? FuhitoException.invalidValue("period_of_service.no_primary_assignment",
                                Map.of("id", periodOfServiceId, "date", date.toString()))
                        : FuhitoException.invalidValue("period_of_service.assignment_not_on",
                                Map.of("id", periodOfServiceId, "assignmentId", request.assignmentId(), "date",
                                        date.toString())));
    }
}
