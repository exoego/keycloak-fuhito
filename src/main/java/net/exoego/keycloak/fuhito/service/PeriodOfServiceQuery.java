package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.ExternalEmployerCode;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * The values of a list of periods of service. They are not checked yet. A value that is null keeps everything.
 *
 * @param staffNumber the staff number
 * @param employerId the ID of the org unit that employs
 * @param externalEmployer the code of the external employer that employs. An item that is no longer active
 *        counts too, because stored periods of service may still name it.
 * @param asOf a date on which the period of service holds
 * @param contractEndFrom the first date of a range. The contract end in the terms of {@code asOf} is on it or later.
 * @param contractEndTo the first date after that range
 * @param today the date of the terms when {@code asOf} is null
 */
public record PeriodOfServiceQuery(StaffNumber staffNumber, OrgUnitId employerId, ExternalEmployerCode externalEmployer,
        LocalDate asOf, LocalDate contractEndFrom, LocalDate contractEndTo, LocalDate today) {

    /**
     * Makes a search that does not look at contracts.
     *
     * @param staffNumber the staff number
     * @param employerId the ID of the org unit that employs
     * @param asOf a date on which the period of service holds
     */
    public PeriodOfServiceQuery(StaffNumber staffNumber, OrgUnitId employerId, LocalDate asOf) {
        this(staffNumber, employerId, null, asOf, null, null, null);
    }

    PeriodOfServiceStore.PeriodOfServiceFilter toStore(RefItemStore refItems) {
        if (contractEndFrom != null && contractEndTo != null && !contractEndTo.isAfter(contractEndFrom)) {
            throw FuhitoException.invalidValue("invalid.period", Map.of("validFrom", contractEndFrom.toString(),
                    "validTo", contractEndTo.toString()));
        }
        RefItemId externalEmployerId = externalEmployer == null ? null
                : refItems.findByCode(externalEmployer).map(RefItem::id)
                        .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                                Map.of("kind", externalEmployer.refKind().name(), "code", externalEmployer)));
        return new PeriodOfServiceStore.PeriodOfServiceFilter(staffNumber, employerId, externalEmployerId, asOf,
                asOf == null ? today : asOf, contractEndFrom, contractEndTo);
    }
}
