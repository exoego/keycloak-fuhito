package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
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
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.RefItemId;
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
    private final OrgUnitAccess access;

    AssignmentRules(AssignmentStore store, OrgUnitStore orgUnits, RefItemStore refItems,
            AttributeRules attributeRules,
            OrgUnitAccess access) {
        this.store = store;
        this.orgUnits = orgUnits;
        this.refItems = refItems;
        this.attributeRules = attributeRules;
        this.access = access;
    }

    /**
     * Which row of an assignment it is, where it places the period of service, and when.
     *
     * @param rowId the ID of the row
     * @param assignmentId the ID of the assignment
     * @param periodOfServiceId the ID of the period of service
     * @param orgUnitId the ID of the org unit
     * @param period the period of the row
     */
    record Placement(AssignmentRowId rowId, AssignmentId assignmentId, PeriodOfServiceId periodOfServiceId,
            OrgUnitId orgUnitId, ValidPeriod period) {
    }

    // A row may keep a reference item that was deactivated after the row got it.
    Assignment buildRow(Placement placement, AssignmentValues values, Assignment current, SourceSystem source) {
        return new Assignment(placement.rowId(), placement.assignmentId(), placement.periodOfServiceId(),
                placement.orgUnitId(), placement.period(),
                usableItemId(values.jobTitle(), current == null ? null : current.jobTitleId()),
                usableItemId(values.occupation(), current == null ? null : current.occupationId()),
                usableItemId(values.kind(), current == null ? null : current.kindId()),
                usableItemId(values.workLocation(), current == null ? null : current.workLocationId()),
                usableItemId(values.costCenter(), current == null ? null : current.costCenterId()),
                Boolean.TRUE.equals(values.head()),
                Boolean.TRUE.equals(values.primary()),
                Checks.optionalPercent("allocationPercent", values.allocationPercent()),
                values.displayOrder() == null ? 0 : values.displayOrder(),
                attributeRules.checkAttributes(AttributeDefinition.Target.ASSIGNMENT, values.attributes()),
                source, current == null ? 1 : current.version());
    }

    /**
     * New details of an assignment from a date.
     *
     * @param claimant the row with the new details
     * @param shortened the stored row that ends where the new one starts, or null when the new details correct the
     *        stored row
     */
    record DetailChange(Assignment claimant, Assignment shortened) {
    }

    /**
     * Checks new details of an assignment. It stores nothing, so a bad value fails before anything is written.
     *
     * @param rows every stored row of the assignment
     * @param request the new details and their first date
     * @return the rows to store
     * @throws FuhitoException when the assignment does not hold on the date or a value is bad
     */
    DetailChange checkedDetails(List<Assignment> rows, AssignmentValues request) {
        LocalDate from = Checks.requiredValue("validFrom", request.validFrom());
        AssignmentId id = rows.getFirst().assignmentId();
        Assignment current = rows.stream()
                .filter(r -> r.period().containsDate(from))
                .findFirst()
                .orElseThrow(() -> FuhitoException.notFound("assignment.not_valid_on",
                        Map.of("id", id, "date", from.toString())));
        boolean correction = current.period().from().equals(from);
        List<ValidPeriod> parts = correction ? List.of(current.period()) : current.period().splitAt(from);
        Placement placement = new Placement(
                correction ? current.rowId() : ExtensionId.randomId(AssignmentRowId::new), id,
                current.periodOfServiceId(), current.orgUnitId(), parts.getLast());
        Assignment claimant = buildRow(placement, request, current, current.source());
        return new DetailChange(claimant, correction ? null : current.withPeriod(parts.getFirst()));
    }

    RefItemId usableItemId(RefItemCode<?> code, RefItemId currentId) {
        return code == null ? null : EmploymentRules.requireUsable(code, refItems.findByCode(code), currentId).id();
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
        holders.forEach(holder -> access.requireUnit(holder.orgUnitId(),
                holder.period().sharedPeriod(claimant.period()).orElseThrow()));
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
