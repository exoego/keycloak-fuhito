package net.exoego.keycloak.fuhito.service;

import java.util.Map;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * The filters of a list of employments. A filter that is null keeps every employment.
 *
 * @param staffNumber the staff number
 * @param employerId the ID of the org unit that employs
 * @param externalEmployer the code of the external employer
 * @param personId the ID of the person
 */
public record EmploymentSearch(String staffNumber, OrgUnitId employerId, String externalEmployer, PersonId personId) {

    PeriodOfServiceStore.EmploymentSearch toStore(RefItemStore refItems) {
        RefItemId externalEmployerId = externalEmployer == null ? null
                : refItems.findByCode(RefKind.EXTERNAL_EMPLOYER, externalEmployer).map(RefItem::id)
                        .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                                Map.of("kind", RefKind.EXTERNAL_EMPLOYER.name(), "code", externalEmployer)));
        return new PeriodOfServiceStore.EmploymentSearch(staffNumber, employerId, externalEmployerId, personId);
    }
}
