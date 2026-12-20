package net.exoego.keycloak.fuhito.service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * The rules that the rows of the assignments of one realm keep. A row names reference items that are in use, lies
 * inside its period of service and the life of its org unit, and is not primary on a date on which another
 * assignment of its period of service is.
 */
final class AssignmentRules {

    private final AssignmentStore store;
    private final OrgUnitStore orgUnits;
    private final RefItemStore refItems;
    private final AttributeRules attributeRules;

    AssignmentRules(AssignmentStore store, OrgUnitStore orgUnits, RefItemStore refItems,
            AttributeRules attributeRules) {
        this.store = store;
        this.orgUnits = orgUnits;
        this.refItems = refItems;
        this.attributeRules = attributeRules;
    }

    // A row may keep a reference item that was deactivated after the row got it.
    Assignment buildRow(AssignmentRowId rowId, AssignmentId assignmentId, PeriodOfServiceId periodOfServiceId,
            OrgUnitId orgUnitId, ValidPeriod period, AssignmentValues values, Assignment current, SourceSystem source) {
        return new Assignment(rowId, assignmentId, periodOfServiceId, orgUnitId, period,
                usableItemId(RefKind.JOB_TITLE, values.jobTitle(), current == null ? null : current.jobTitleId()),
                usableItemId(RefKind.OCCUPATION, values.occupation(), current == null ? null : current.occupationId()),
                usableItemId(RefKind.ASSIGNMENT_KIND, values.kind(), current == null ? null : current.kindId()),
                usableItemId(RefKind.WORK_LOCATION, values.workLocation(),
                        current == null ? null : current.workLocationId()),
                usableItemId(RefKind.COST_CENTER, values.costCenter(), current == null ? null : current.costCenterId()),
                Boolean.TRUE.equals(values.head()),
                Boolean.TRUE.equals(values.primary()),
                Checks.optionalPercent("allocationPercent", values.allocationPercent()),
                values.displayOrder() == null ? 0 : values.displayOrder(),
                attributeRules.checkAttributes(AttributeDefinition.Target.ASSIGNMENT, values.attributes()),
                source, current == null ? 1 : current.version());
    }

    RefItemId usableItemId(RefKind kind, String code, RefItemId currentId) {
        if (code == null) {
            return null;
        }
        return refItems.findByCode(kind, code)
                .filter(item -> item.active() || item.id().equals(currentId))
                .map(RefItem::id)
                .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                        Map.of("kind", kind.name(), "code", code)));
    }

    // A period of service has at most one primary assignment on any date.
    List<AssignmentId> claimPrimary(Assignment claimant, AssignmentValues request, EndedOnStartChanges endings) {
        return claimPrimary(claimant, request, store.rowsOfPeriodOfService(claimant.periodOfServiceId()), endings);
    }

    // Gives the assignments whose rows held the flag and gave it to the claimant. Those rows changed.
    List<AssignmentId> claimPrimary(Assignment claimant, AssignmentValues request,
            List<Assignment> ofPeriodOfService, EndedOnStartChanges endings) {
        if (!claimant.primary()) {
            if (Boolean.TRUE.equals(request.switchPrimary())) {
                throw FuhitoException.invalidValue("assignment.switch_primary_unused", Map.of());
            }
            return List.of();
        }
        List<Assignment> holders = ofPeriodOfService.stream()
                .filter(other -> other.primary() && !other.assignmentId().equals(claimant.assignmentId())
                        && other.period().overlapsPeriod(claimant.period()))
                .sorted(Comparator.comparing((Assignment other) -> other.period().from())
                        .thenComparing(other -> other.rowId().value()))
                .toList();
        if (holders.isEmpty()) {
            return List.of();
        }
        if (!Boolean.TRUE.equals(request.switchPrimary())) {
            throw FuhitoException.dataConflict("assignment.primary_exists", Map.of("periodOfServiceId",
                    claimant.periodOfServiceId(), "assignmentId", holders.getFirst().assignmentId(), "validFrom",
                    claimant.period().from().toString()));
        }
        List<AssignmentId> ids = holders.stream().map(Assignment::assignmentId).distinct().toList();
        endings.noteRows(ofPeriodOfService.stream().filter(row -> ids.contains(row.assignmentId())).toList());
        holders.forEach(holder -> releasePrimary(holder, claimant.period()));
        return ids;
    }

    // Splits the holder so that it stays primary before and after the period, and is not primary inside it.
    private void releasePrimary(Assignment holder, ValidPeriod period) {
        ValidPeriod shared = holder.period().sharedPeriod(period).orElseThrow();
        boolean startsBefore = holder.period().from().isBefore(shared.from());
        boolean endsAfter = shared.to() != null
                && holder.period().endsAfter(shared.to());
        if (startsBefore) {
            store.updateExisting(holder.withPeriod(new ValidPeriod(holder.period().from(), shared.from())));
            store.insertNew(holder.copyForPeriod(ExtensionId.randomId(AssignmentRowId::new), shared, false));
        } else {
            store.updateExisting(holder.copyForPeriod(holder.rowId(), shared, false));
        }
        if (endsAfter) {
            store.insertNew(holder.copyForPeriod(ExtensionId.randomId(AssignmentRowId::new),
                    new ValidPeriod(shared.to(), holder.period().to()), true));
        }
    }

    // The org unit must exist on every date of the assignment.
    void requireOrgUnitCovers(OrgUnitId orgUnitId, ValidPeriod period) {
        requireOrgUnitCovers(orgUnitId, period, lifeOf(orgUnitId));
    }

    Optional<ValidPeriod> lifeOf(OrgUnitId orgUnitId) {
        return Optional.ofNullable(orgUnits.livesOf(List.of(orgUnitId)).get(orgUnitId));
    }

    /**
     * Requires that a row of an assignment lies inside its period of service.
     *
     * @param periodOfServiceId the ID of the period of service
     * @param periodOfService the period of the period of service
     * @param period the period of the row
     * @throws FuhitoException when the row is not inside the period of service
     */
    static void requireInsidePeriodOfService(PeriodOfServiceId periodOfServiceId, ValidPeriod periodOfService,
            ValidPeriod period) {
        if (!periodOfService.enclosesPeriod(period)) {
            throw FuhitoException.dataConflict("assignment.outside_period_of_service", Map.of("periodOfServiceId",
                    periodOfServiceId, "validFrom", period.from().toString()));
        }
    }

    /**
     * Requires that the org unit of a row of an assignment exists on every date of the row.
     *
     * @param orgUnitId the ID of the org unit
     * @param period the period of the row
     * @param unitLife the life of the org unit, or empty when the realm has no such unit
     * @throws FuhitoException when the realm has no such unit, or it does not exist on a date of the row
     */
    static void requireOrgUnitCovers(OrgUnitId orgUnitId, ValidPeriod period, Optional<ValidPeriod> unitLife) {
        ValidPeriod life = unitLife.orElseThrow(() -> FuhitoException.invalidValue("assignment.org_unit_unknown",
                Map.of("orgUnitId", orgUnitId)));
        if (!life.enclosesPeriod(period)) {
            throw FuhitoException.dataConflict("assignment.org_unit_not_valid",
                    Map.of("orgUnitId", orgUnitId, "validFrom", period.from().toString()));
        }
    }
}
