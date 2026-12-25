package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.LeaveReasonCode;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTerms;
import net.exoego.keycloak.fuhito.service.PeriodOfServiceView.TermsView;

/**
 * The start and the end of a leave of absence as operations of their own.
 * They change only the status of a period of service, and keep every other value of its terms.
 */
public class LeaveService {

    private final EmploymentService periodsOfService;

    /**
     * Creates the service.
     *
     * @param periodsOfService the operations on periods of service of the realm
     */
    public LeaveService(EmploymentService periodsOfService) {
        this.periodsOfService = periodsOfService;
    }

    /**
     * Puts a person on leave from a date. With an end, the status of before comes back on that date.
     *
     * @param periodOfServiceId the ID of the period of service
     * @param validFrom the first date of the leave
     * @param validTo the first date after the leave, or null when it is not known yet
     * @param reason the code of the leave reason, or null
     * @return the period of service with all its terms
     * @throws FuhitoException when the period of service does not hold on a date, the person is on leave already,
     *         a change of terms is stored for a later date, or the reason is unknown
     */
    public PeriodOfServiceView startLeave(PeriodOfServiceId periodOfServiceId, LocalDate validFrom, LocalDate validTo,
            LeaveReasonCode reason) {
        LocalDate from = Checks.requiredValue("validFrom", validFrom);
        if (validTo != null) {
            Checks.validPeriod(from, validTo);
        }
        List<TermsView> all = periodsOfService.getPeriodOfService(periodOfServiceId).terms();
        TermsView current = termsOn(all, periodOfServiceId, from);
        if (current.terms().status() == EmploymentStatus.ON_LEAVE) {
            throw FuhitoException.dataConflict("period_of_service.already_on_leave",
                    Map.of("id", periodOfServiceId, "date", from.toString()));
        }
        // The leave would end without a word on the date of a change that is stored for later.
        TermsView last = all.getLast();
        if (!last.terms().id().equals(current.terms().id())) {
            throw FuhitoException.dataConflict("period_of_service.terms_change_stored", Map.of("id", periodOfServiceId,
                    "date", last.terms().period().from().toString()));
        }
        LocalDate end = current.terms().period().to();
        if (validTo != null && end != null && validTo.isAfter(end)) {
            throw FuhitoException.notFound("period_of_service.not_valid_on", Map.of("id", periodOfServiceId, "date",
                    validTo.toString()));
        }
        periodsOfService.changeTerms(periodOfServiceId, withStatus(current, validFrom, EmploymentStatus.ON_LEAVE,
                reason));
        // A leave up to the end of the period of service has no day to come back on.
        if (validTo != null && !validTo.equals(end)) {
            periodsOfService.changeTerms(periodOfServiceId, withStatus(current, validTo, current.terms().status(),
                    current.leaveReason()));
        }
        return periodsOfService.getPeriodOfService(periodOfServiceId);
    }

    /**
     * Ends a leave on a date. The person is active from that date.
     * A return that was stored for a later date stays, and changes nothing more.
     *
     * @param periodOfServiceId the ID of the period of service
     * @param validFrom the first date back at work
     * @return the period of service with all its terms
     * @throws FuhitoException when the period of service does not hold on the date or the person is not on leave
     */
    public PeriodOfServiceView endLeave(PeriodOfServiceId periodOfServiceId, LocalDate validFrom) {
        LocalDate from = Checks.requiredValue("validFrom", validFrom);
        TermsView current = termsOn(periodsOfService.getPeriodOfService(periodOfServiceId).terms(), periodOfServiceId,
                from);
        if (current.terms().status() != EmploymentStatus.ON_LEAVE) {
            throw FuhitoException.dataConflict("period_of_service.not_on_leave", Map.of("id", periodOfServiceId, "date",
                    from.toString()));
        }
        return periodsOfService.changeTerms(periodOfServiceId, withStatus(current, validFrom, EmploymentStatus.ACTIVE,
                null));
    }

    private static TermsView termsOn(List<TermsView> all, PeriodOfServiceId periodOfServiceId, LocalDate date) {
        return all.stream()
                .filter(terms -> terms.terms().period().containsDate(date))
                .findFirst()
                .orElseThrow(() -> FuhitoException.notFound("period_of_service.not_valid_on",
                        Map.of("id", periodOfServiceId, "date", date.toString())));
    }

    private static TermsChange withStatus(TermsView current, LocalDate validFrom, EmploymentStatus status,
            LeaveReasonCode reason) {
        PeriodOfServiceTerms terms = current.terms();
        return new TermsChange(validFrom, current.employmentType(), current.grade(), status, reason,
                terms.workPercent(), terms.contractEndDate(), terms.attributes());
    }
}
