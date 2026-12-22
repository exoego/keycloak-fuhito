package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.ExternalEmployerCode;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PlacedOrgUnit;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.UnitCategories;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.OrgUnitTreeStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * Takes the employer from the legal entities of the realm, or from the external employers that the request names.
 * A request that names no employer gets the only legal entity of the date. Nothing is guessed.
 */
public class LegalEntityEmployers implements Employers {

    private static final OrgUnitTreeStore.OrgUnitFilter LEGAL_ENTITIES = new OrgUnitTreeStore.OrgUnitFilter(null, null,
            null, UnitCategories.keepOnly(UnitCategory.LEGAL_ENTITY), null);

    private final OrgUnitStore orgUnits;
    private final RefItemStore refItems;

    /**
     * Creates the rule.
     *
     * @param orgUnits the storage of org units of the realm
     * @param refItems the storage of reference items of the realm
     */
    public LegalEntityEmployers(OrgUnitStore orgUnits, RefItemStore refItems) {
        this.orgUnits = orgUnits;
        this.refItems = refItems;
    }

    @Override
    public Employer employerOf(OrgUnitId requestedId, ExternalEmployerCode externalEmployer, LocalDate firstDate) {
        if (externalEmployer == null) {
            return Employer.legalEntity(legalEntity(requestedId, firstDate));
        }
        if (requestedId != null) {
            throw FuhitoException.invalidValue("period_of_service.employer_twice", Map.of("externalEmployer",
                    externalEmployer));
        }
        RefItem item = refItems.findByCode(externalEmployer)
                .orElseThrow(() -> FuhitoException.invalidValue("period_of_service.external_employer_unknown",
                        Map.of("externalEmployer", externalEmployer)));
        if (!item.active()) {
            throw FuhitoException.invalidValue("period_of_service.external_employer_inactive",
                    Map.of("externalEmployer", externalEmployer));
        }
        return Employer.externalEmployer(item.id());
    }

    private OrgUnitId legalEntity(OrgUnitId requestedId, LocalDate firstDate) {
        HierarchyId hierarchy = orgUnits.defaultHierarchyId();
        if (requestedId == null) {
            // Two are enough to know that there is more than one.
            List<PlacedOrgUnit> entities = orgUnits.treeStore().searchOn(hierarchy, LEGAL_ENTITIES, firstDate, null,
                    0, 2);
            if (entities.isEmpty()) {
                throw FuhitoException.invalidValue("period_of_service.no_legal_entity",
                        Map.of("date", firstDate.toString()));
            }
            if (entities.size() > 1) {
                throw FuhitoException.invalidValue("period_of_service.employer_required",
                        Map.of("date", firstDate.toString()));
            }
            return entities.getFirst().unit().id();
        }
        Optional<PlacedOrgUnit> unit = orgUnits.treeStore().placedOn(hierarchy, List.of(requestedId), firstDate)
                .stream().findFirst();
        RefItemId unitTypeId = unit.map(placed -> placed.version().unitTypeId()).orElse(null);
        requireLegalEntity(requestedId, firstDate, unit.isPresent(),
                unitTypeId != null && refItems.findById(unitTypeId)
                        .filter(type -> type.unitCategory() == UnitCategory.LEGAL_ENTITY).isPresent(),
                () -> unit.orElseThrow().version().names().primaryValue().name());
        return requestedId;
    }

    /**
     * Requires that an org unit exists on the first date of a period of service and is a legal entity on it.
     *
     * @param employerId the ID of the org unit
     * @param firstDate the first date of the period of service
     * @param exists true when the unit exists on the date
     * @param legalEntity true when the unit type of the unit on the date is marked as a legal entity
     * @param name gives the name of the unit
     * @throws FuhitoException when the unit does not exist on the date, or is not a legal entity
     */
    static void requireLegalEntity(OrgUnitId employerId, LocalDate firstDate, boolean exists, boolean legalEntity,
            Supplier<String> name) {
        if (!exists) {
            throw FuhitoException.invalidValue("period_of_service.employer_unknown",
                    Map.of("employerId", employerId, "date", firstDate.toString()));
        }
        if (!legalEntity) {
            throw FuhitoException.invalidValue("period_of_service.employer_not_legal_entity",
                    Map.of("employerId", employerId, "name", name.get()));
        }
    }

    @Override
    public void requireCovers(Employer employer, ValidPeriod period) {
        coverageCheck(employer).accept(period);
    }

    @Override
    public Consumer<ValidPeriod> coverageCheck(Employer employer) {
        if (employer.isExternal()) {
            return period -> {
            };
        }
        OrgUnitId employerId = employer.legalEntityId();
        LocalDate end = orgUnits.versionsOf(employerId).getLast().period().to();
        return period -> requireEndsBy(employerId, end, period);
    }

    /**
     * Requires that a period of service ends by the end of its employer.
     *
     * @param employerId the ID of the employer
     * @param end the end of the employer, or null when it has none
     * @param period the period of the period of service
     * @throws FuhitoException when the employer ends before the period of service does
     */
    static void requireEndsBy(OrgUnitId employerId, LocalDate end, ValidPeriod period) {
        if (end != null && (period.to() == null || period.to().isAfter(end))) {
            throw FuhitoException.dataConflict("period_of_service.employer_ends",
                    Map.of("employerId", employerId, "date", end.toString()));
        }
    }
}
