package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * The values of a list of periods of service. They are not checked yet. A value that is null keeps everything.
 *
 * @param staffNumber the staff number
 * @param employerId the ID of the org unit that employs
 * @param externalEmployer the code of the external employer that employs. An item that is no longer active
 *        counts too, because stored periods of service may still name it.
 * @param asOf a date as {@code YYYY-MM-DD} on which the period of service holds
 * @param contractEndFrom the first date of a range as {@code YYYY-MM-DD}. The contract end in the terms of
 *        {@code asOf} is on it or later.
 * @param contractEndTo the first date after that range as {@code YYYY-MM-DD}
 * @param today the date of the terms when {@code asOf} is null
 */
public record PeriodOfServiceQuery(String staffNumber, String employerId, String externalEmployer, String asOf,
        String contractEndFrom, String contractEndTo, LocalDate today) {

    /**
     * Makes a search that does not look at contracts.
     *
     * @param staffNumber the staff number
     * @param employerId the ID of the org unit that employs
     * @param asOf a date as {@code YYYY-MM-DD} on which the period of service holds
     */
    public PeriodOfServiceQuery(String staffNumber, String employerId, String asOf) {
        this(staffNumber, employerId, null, asOf, null, null, null);
    }

    PeriodOfServiceStore.PeriodOfServiceFilter toStore(RefItemStore refItems) {
        LocalDate date = Checks.optionalDate("asOf", asOf);
        LocalDate from = Checks.optionalDate("contractEndFrom", contractEndFrom);
        LocalDate to = Checks.optionalDate("contractEndTo", contractEndTo);
        if (from != null && to != null && !to.isAfter(from)) {
            throw FuhitoException.invalidValue("invalid.period", Map.of("validFrom", contractEndFrom,
                    "validTo", contractEndTo));
        }
        String externalEmployerId = externalEmployer == null ? null
                : refItems.findByCode(RefKind.EXTERNAL_EMPLOYER, externalEmployer).map(RefItem::id)
                        .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                                Map.of("kind", RefKind.EXTERNAL_EMPLOYER.name(), "code", externalEmployer)));
        return new PeriodOfServiceStore.PeriodOfServiceFilter(staffNumber, employerId, externalEmployerId, date,
                date == null ? today : date, from, to);
    }
}
