package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.EmploymentTerms;
import net.exoego.keycloak.fuhito.domain.EmploymentTermsId;
import net.exoego.keycloak.fuhito.domain.EndReasonCode;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.LeaveReasonCode;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * The rules that the periods of service of one realm and their terms keep. Terms name reference items that are in
 * use, only terms of a leave have a leave reason, and a contract does not end before its terms start. A person has
 * at most one period of service at one employer on a date, and a staff number of an employer belongs to one person.
 */
final class EmploymentRules {

    private final RefItemStore refItems;
    private final AttributeRules attributeRules;
    private final Guards guards;

    EmploymentRules(RefItemStore refItems, AttributeRules attributeRules, Guards guards) {
        this.refItems = refItems;
        this.attributeRules = attributeRules;
        this.guards = guards;
    }

    // Terms may keep a reference item that was deactivated after they got it.
    EmploymentTerms buildTerms(EmploymentTermsId termsId, PeriodOfServiceId periodOfServiceId, ValidPeriod period,
            TermsChange values, EmploymentTerms current) {
        EmploymentStatus status = Checks.optionalEnum("status", EmploymentStatus.class, values.status(),
                EmploymentStatus.ACTIVE);
        RefItem employmentType = usableItem(values.employmentType(),
                current == null ? null : current.employmentTypeId());
        RefItem grade = usableItem(values.grade(), current == null ? null : current.gradeId());
        RefItem leaveReason = usableItem(values.leaveReason(), current == null ? null : current.leaveReasonId());
        requireLeave(status, values.leaveReason());
        requireContractEnd(values.contractEndDate(), period.from());
        return new EmploymentTerms(termsId, periodOfServiceId, period, idOf(employmentType), idOf(grade), status,
                idOf(leaveReason), Checks.optionalPercent("workPercent", values.workPercent()),
                values.contractEndDate(),
                attributeRules.checkAttributes(AttributeDefinition.Target.EMPLOYMENT_TERMS, values.attributes()));
    }

    void requireUnmasked(PersonId personId, EmploymentTerms terms) {
        guards.masked().requireNone(personId, "leaveReason", terms.leaveReasonId());
        guards.masked().requireNone(personId, "attributes", terms.attributes());
    }

    RefItem usableItem(RefItemCode<?> code, RefItemId currentId) {
        return code == null ? null : requireUsable(code, refItems.findByCode(code), currentId);
    }

    static RefItem requireUsable(RefItemCode<?> code, Optional<RefItem> found, RefItemId currentId) {
        return requireUsable(code.refKind(), code.value(), found, currentId);
    }

    static RefItem requireUsable(RefKind kind, String code, Optional<RefItem> found, RefItemId currentId) {
        return found.filter(item -> item.active() || item.id().equals(currentId))
                .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                        Map.of("kind", kind.name(), "code", code)));
    }

    static RefItemId idOf(RefItem item) {
        return item == null ? null : item.id();
    }

    /**
     * Requires that no other person has a staff number at an employer. Each employer gives its own numbers, so two
     * of them may give one number to two people.
     *
     * @param staffNumber the staff number
     * @param personId the ID of the person who gets the number
     * @param holders the IDs of the people who have the number at the employer
     * @throws FuhitoException when another person has the number
     */
    static void requireOwnStaffNumber(String staffNumber, PersonId personId, Collection<PersonId> holders) {
        if (holders.stream().anyMatch(holder -> !holder.equals(personId))) {
            throw FuhitoException.dataConflict("employment.staff_number_taken", Map.of("staffNumber", staffNumber));
        }
    }

    /**
     * Requires that a period of service continues only a period of service of the same person.
     *
     * @param continuesPeriodOfServiceId the ID of the period of service that it continues
     * @param previousPersonId the ID of the person of that period of service
     * @param personId the ID of the person of the period of service that continues it
     * @throws FuhitoException when they are two people
     */
    static void requireSamePerson(PeriodOfServiceId continuesPeriodOfServiceId, PersonId previousPersonId,
            PersonId personId) {
        if (!previousPersonId.equals(personId)) {
            throw FuhitoException.invalidValue("period_of_service.continues_other", Map.of("id",
                    continuesPeriodOfServiceId));
        }
    }

    /**
     * Requires that only terms with the status {@code ON_LEAVE} have a leave reason.
     *
     * @param status the status of the terms
     * @param leaveReason the leave reason, or null
     * @throws FuhitoException when the terms have a leave reason and are not on leave
     */
    static void requireLeave(EmploymentStatus status, LeaveReasonCode leaveReason) {
        requireLeaveOf(status, leaveReason);
    }

    /**
     * Requires that only stored terms with the status {@code ON_LEAVE} have a leave reason.
     *
     * @param status the status of the terms
     * @param leaveReasonId the ID of the leave reason, or null
     * @throws FuhitoException when the terms have a leave reason and are not on leave
     */
    static void requireLeave(EmploymentStatus status, RefItemId leaveReasonId) {
        requireLeaveOf(status, leaveReasonId);
    }

    private static void requireLeaveOf(EmploymentStatus status, Object leaveReason) {
        if (leaveReason != null && status != EmploymentStatus.ON_LEAVE) {
            throw FuhitoException.invalidValue("period_of_service.leave_reason_not_on_leave",
                    Map.of("leaveReason", leaveReason, "status", status.name()));
        }
    }

    /**
     * Requires that only a period of service with an end has an end reason. A row of an import that removes the end
     * and gives no reason removes the stored one with the end.
     *
     * @param validTo the end of the period of service, or null
     * @param endReason the end reason, or null
     * @throws FuhitoException when the period of service has an end reason and no end
     */
    static void requireEnd(LocalDate validTo, EndReasonCode endReason) {
        requireEndOf(validTo, endReason);
    }

    /**
     * Requires that only a stored period of service with an end has an end reason.
     *
     * @param validTo the end of the period of service, or null
     * @param endReasonId the ID of the end reason, or null
     * @throws FuhitoException when the period of service has an end reason and no end
     */
    static void requireEnd(LocalDate validTo, RefItemId endReasonId) {
        requireEndOf(validTo, endReasonId);
    }

    private static void requireEndOf(LocalDate validTo, Object endReason) {
        if (validTo == null && endReason != null) {
            throw FuhitoException.invalidValue("period_of_service.end_reason_without_end",
                    Map.of("endReason", endReason));
        }
    }

    /**
     * Requires that the contract of terms does not end before the terms start.
     *
     * @param contractEnd the end of the contract, or null
     * @param from the first date of the terms
     * @throws FuhitoException when the contract ends before the terms start
     */
    static void requireContractEnd(LocalDate contractEnd, LocalDate from) {
        if (contractEnd != null && contractEnd.isBefore(from)) {
            throw FuhitoException.invalidValue("period_of_service.contract_end_before_terms",
                    Map.of("contractEndDate", contractEnd.toString(), "validFrom", from.toString()));
        }
    }

    /**
     * Finds another period of service of the same person at the same employer that shares a date with one. A person
     * has at most one period of service at one employer on a date. Two periods of service of which one continues the
     * other do not count, as their own rule {@code period_of_service.continues_holds} covers them.
     *
     * @param periodsOfService the periods of service of the person, with or without the one
     * @param periodOfService the period of service with its new dates
     * @return the error that names the other period of service, or empty
     */
    static Optional<FuhitoException> findOverlap(Collection<PeriodOfService> periodsOfService,
            PeriodOfService periodOfService) {
        return periodsOfService.stream()
                .filter(other -> !other.id().equals(periodOfService.id())
                        && !other.id().equals(periodOfService.continuesPeriodOfServiceId())
                        && !periodOfService.id().equals(other.continuesPeriodOfServiceId())
                        && other.personId().equals(periodOfService.personId())
                        && other.employer().equals(periodOfService.employer())
                        && other.period().overlapsPeriod(periodOfService.period()))
                .findFirst()
                .map(other -> FuhitoException.dataConflict("period_of_service.overlap", Map.of("id", other.id())));
    }

    /**
     * Checks that a period of service ends by the start of a period of service that continues it.
     *
     * @param id the ID of the period of service
     * @param period the period of the period of service
     * @param from the start of the period of service that continues it
     * @return the error when the period of service still holds on that start
     */
    static Optional<FuhitoException> stillHolds(PeriodOfServiceId id, ValidPeriod period, LocalDate from) {
        if (!period.endsAfter(from)) {
            return Optional.empty();
        }
        return Optional.of(FuhitoException.dataConflict("period_of_service.continues_holds",
                Map.of("id", id, "date", from.toString())));
    }
}
