package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AttributeDefinitionId;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.ChangeOrderStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.QualificationStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;
import net.exoego.keycloak.fuhito.store.UnitRoleStore;

/**
 * The org units that the setting of a client names, with the units below them in the default hierarchy.
 */
public final class OrgUnitRange implements OrgUnitAccess {

    /**
     * What the range reads.
     *
     * @param orgUnits the storage of org units
     * @param periodsOfService the storage of periods of service
     * @param assignments the storage of assignments
     * @param unitRoles the storage of roles over org units
     * @param reportingLines the storage of reporting lines
     * @param qualifications the storage of qualifications
     * @param changeOrders the storage of change orders
     */
    public record Stores(OrgUnitStore orgUnits, PeriodOfServiceStore periodsOfService, AssignmentStore assignments,
            UnitRoleStore unitRoles, ReportingLineStore reportingLines, QualificationStore qualifications,
            ChangeOrderStore changeOrders) {
    }

    private final Supplier<AllowedOrgUnits> setting;
    private final Stores stores;
    private final Today today;
    private final Function<OrgUnitId, List<OrgUnitLink>> parentLinks;
    private AllowedOrgUnits allowed;
    private HierarchyId defaultHierarchyId;

    /**
     * Creates the range of a client.
     *
     * @param setting reads the setting of the client, when a write first asks
     * @param stores what the range reads
     * @param today the rule that decides what "today" is
     */
    public OrgUnitRange(Supplier<AllowedOrgUnits> setting, Stores stores, Today today) {
        this.setting = setting;
        this.stores = stores;
        this.today = today;
        this.parentLinks = this::readParentLinks;
    }

    private OrgUnitRange(OrgUnitRange range) {
        this.setting = range::allowedUnits;
        this.stores = range.stores;
        this.today = range.today;
        Map<OrgUnitId, List<OrgUnitLink>> links = new HashMap<>();
        this.parentLinks = id -> links.computeIfAbsent(id, this::readParentLinks);
    }

    @Override
    public OrgUnitAccess rememberingReads() {
        return new OrgUnitRange(this);
    }

    @Override
    public void requireUnit(OrgUnitId orgUnitId, ValidPeriod period) {
        if (!allowedUnits().everywhere() && !holdsUnit(orgUnitId, fromToday(period))) {
            throw notAllowed(orgUnitId.value());
        }
    }

    @Override
    public void requireAnyUnit() {
        if (!allowedUnits().everywhere() && allowedUnits().orgUnitIds().isEmpty()) {
            throw notAllowed("*");
        }
    }

    @Override
    public void requireWholeRealm() {
        if (!allowedUnits().everywhere()) {
            throw notAllowed("*");
        }
    }

    @Override
    public void requireResource(ResourceId<?> resourceId) {
        if (allowedUnits().everywhere()) {
            return;
        }
        requireAnyUnit();
        switch (resourceId) {
            case OrgUnitId id -> stores.orgUnits().livesOf(List.of(id)).values()
                    .forEach(life -> requireUnit(id, life));
            case PersonId id -> requirePerson(id);
            case PeriodOfServiceId id -> stores.periodsOfService().findById(id)
                    .ifPresent(periodOfService -> requirePerson(periodOfService.personId()));
            case AssignmentId id -> requireRows(stores.assignments().rowsOf(id));
            case QualificationId id -> stores.qualifications().findById(id)
                    .ifPresent(qualification -> requirePerson(qualification.personId()));
            case ReportingLineId id -> stores.reportingLines().findById(id)
                    .ifPresent(line -> requirePersonOf(line.assignmentId()));
            case UnitRoleId id -> stores.unitRoles().findById(id)
                    .ifPresent(role -> requireUnit(role.orgUnitId(), role.period()));
            case ChangeOrderId id -> stores.changeOrders().findById(id).ifPresent(order -> {
                if (order.orgUnitId() == null) {
                    requireWholeRealm();
                } else {
                    requireResource(order.orgUnitId());
                }
            });
            case RefItemId id -> requireWholeRealm();
            case RefKindId id -> requireWholeRealm();
            case HierarchyId id -> requireWholeRealm();
            case AttributeDefinitionId id -> requireWholeRealm();
        }
    }

    // Only the assignments that hold today or later count. So an application can still write a person who left.
    private void requirePerson(PersonId personId) {
        Collection<PeriodOfServiceId> periodsOfService = stores.periodsOfService().findByPerson(personId).stream()
                .map(PeriodOfService::id)
                .toList();
        requireRows(stores.assignments().rowsOfPeriodsOfService(periodsOfService).stream()
                .filter(row -> row.period().endsAfter(today.ofRealm()))
                .toList());
    }

    private void requirePersonOf(AssignmentId assignmentId) {
        stores.assignments().rowsOf(assignmentId).stream().findFirst()
                .ifPresent(row -> requireResource(row.periodOfServiceId()));
    }

    private void requireRows(List<Assignment> rows) {
        rows.forEach(row -> requireUnit(row.orgUnitId(), row.period()));
    }

    private ValidPeriod fromToday(ValidPeriod period) {
        LocalDate date = today.ofRealm();
        if (!period.endsAfter(date)) {
            return new ValidPeriod(date, date.plusDays(1));
        }
        return period.from().isBefore(date) ? new ValidPeriod(date, period.to()) : period;
    }

    // A unit can have one parent after another. Each date needs a parent in the range.
    private boolean holdsUnit(OrgUnitId orgUnitId, ValidPeriod period) {
        if (allowedUnits().orgUnitIds().contains(orgUnitId)) {
            return true;
        }
        LocalDate next = period.from();
        for (OrgUnitLink link : parentLinks.apply(orgUnitId)) {
            ValidPeriod shared = link.period().sharedPeriod(period).orElse(null);
            if (shared != null) {
                if (!shared.from().equals(next) || !holdsUnit(link.parentId(), shared)) {
                    return false;
                }
                next = shared.to();
                if (next == null || next.equals(period.to())) {
                    return true;
                }
            }
        }
        return false;
    }

    private List<OrgUnitLink> readParentLinks(OrgUnitId orgUnitId) {
        if (defaultHierarchyId == null) {
            defaultHierarchyId = stores.orgUnits().defaultHierarchyId();
        }
        return stores.orgUnits().parentLinks(defaultHierarchyId, orgUnitId).stream()
                .sorted(Comparator.comparing(link -> link.period().from()))
                .toList();
    }

    // A named unit that no longer exists gives no range.
    private AllowedOrgUnits allowedUnits() {
        if (allowed == null) {
            AllowedOrgUnits named = setting.get();
            Set<OrgUnitId> existing = new HashSet<>();
            if (!named.orgUnitIds().isEmpty()) {
                stores.orgUnits().findUnits(named.orgUnitIds()).stream().map(OrgUnit::id).forEach(existing::add);
            }
            allowed = new AllowedOrgUnits(named.client(), named.setting(), named.everywhere(), existing);
        }
        return allowed;
    }

    private FuhitoException notAllowed(String orgUnitId) {
        return FuhitoException.forbiddenTarget("org_unit.not_allowed", Map.of("orgUnitId", orgUnitId,
                "client", allowedUnits().client(), "setting", allowedUnits().setting()));
    }
}
