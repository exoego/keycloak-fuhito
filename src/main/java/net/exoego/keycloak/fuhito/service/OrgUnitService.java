package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitLinkId;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccession;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccessionId;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersionId;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.PlaceStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

import static net.exoego.keycloak.fuhito.service.OrgUnitRules.requireDefaultLink;
import static net.exoego.keycloak.fuhito.service.OrgUnitRules.requireNoCycle;

/**
 * Operations on the org units of one realm.
 */
public class OrgUnitService {

    private final AttributeRules attributeRules;
    private final Guards guards;
    private final OrgUnitStore store;
    private final ExternalIdStore externalIdStore;
    private final ExternalIdWrites<OrgUnitId> externalIds;
    private final AssignmentStore assignments;
    private final RefItemStore refItems;
    private final OrgUnitRules.Items items;
    private final Today today;
    private final DerivedPlaces places;
    private final OrgUnitRules rules;
    private final OrgUnitReadService reads;

    /**
     * Creates the service.
     *
     * @param store the storage of org units of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param assignments the storage of assignments of the realm
     * @param refItems the storage of reference items of the realm
     * @param clock the clock that decides what "today" is
     */
    public OrgUnitService(OrgUnitStore store, ExternalIdStore externalIds, AssignmentStore assignments,
            RefItemStore refItems, Clock clock) {
        this(store, externalIds, assignments, refItems, Today.ofClock(clock));
    }

    /**
     * Creates the service for a realm where an org unit can have its own time settings.
     *
     * @param store the storage of org units of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param assignments the storage of assignments of the realm
     * @param refItems the storage of reference items of the realm
     * @param today what today is for the realm and for each org unit
     */
    public OrgUnitService(OrgUnitStore store, ExternalIdStore externalIds, AssignmentStore assignments,
            RefItemStore refItems, Today today) {
        this(store, externalIds, assignments, refItems, today, AttributeRules.NONE);
    }

    /**
     * Creates the service with a check of free attributes. A write of it finds no read of another resource that it
     * changed.
     *
     * @param store the storage of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param assignments the storage of assignments of the realm
     * @param refItems the storage of reference items of the realm
     * @param today the rule that decides what "today" is for each org unit
     * @param attributeRules the check of free attributes against the definitions of the realm
     */
    public OrgUnitService(OrgUnitStore store, ExternalIdStore externalIds, AssignmentStore assignments,
            RefItemStore refItems, Today today, AttributeRules attributeRules) {
        this(store, externalIds, assignments, refItems, today, attributeRules, PlaceStore.NONE);
    }

    /**
     * Creates the service that also finds the units and the assignments whose work location or cost center that
     * applies a write changed, and counts up their versions. The service of a request needs it.
     *
     * @param store the storage of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param assignments the storage of assignments of the realm
     * @param refItems the storage of reference items of the realm
     * @param today the rule that decides what "today" is for each org unit
     * @param attributeRules the check of free attributes against the definitions of the realm
     * @param places the reads of what applies below a unit
     */
    public OrgUnitService(OrgUnitStore store, ExternalIdStore externalIds, AssignmentStore assignments,
            RefItemStore refItems, Today today, AttributeRules attributeRules, PlaceStore places) {
        this(store, externalIds, assignments, refItems, today, attributeRules, OrgUnitRules.Items.ofStore(refItems),
                new DerivedPlaces(store, places, today, Set.of()), Guards.NONE);
    }

    private OrgUnitService(OrgUnitStore store, ExternalIdStore externalIds, AssignmentStore assignments,
            RefItemStore refItems, Today today, AttributeRules attributeRules, OrgUnitRules.Items items,
            DerivedPlaces places, Guards guards) {
        this.places = places;
        this.attributeRules = attributeRules;
        this.store = store;
        this.externalIdStore = externalIds;
        this.guards = guards;
        this.externalIds = new ExternalIdWrites<>(externalIds, IdKind.ORG_UNIT, guards);
        this.assignments = assignments;
        this.refItems = refItems;
        this.items = items;
        this.today = today;
        this.rules = new OrgUnitRules(store, items, attributeRules);
        this.reads = new OrgUnitReadService(store, refItems, items, today, rules);
    }

    /**
     * Returns the same operations with the checks that do not depend on the kind of resource.
     *
     * @param checks the checks
     * @return the operations
     */
    public OrgUnitService withGuards(Guards checks) {
        return new OrgUnitService(store, externalIdStore, assignments, refItems, today, attributeRules, items, places,
                checks);
    }

    /**
     * Returns the check of free attributes of these operations, so that an import checks the names of a row with it.
     *
     * @return the check
     */
    AttributeRules attributeRules() {
        return attributeRules;
    }

    /**
     * Returns the same operations that read each reference item once, and the definitions of attributes once for
     * each kind of resource. They suit a list of writes that changes no reference item and no definition.
     *
     * @return the operations
     */
    OrgUnitService rememberingReads() {
        return new OrgUnitService(store, externalIdStore, assignments, refItems, today,
                attributeRules.rememberingReads(), items.rememberingReads(), places, guards);
    }

    /**
     * Returns the same operations for a request that also writes some other units, such as a reorganization. A write
     * here gives those units no propagated change, as each has an entry of its own write.
     *
     * @param unitIds the IDs of the units
     * @return the operations
     */
    OrgUnitService alsoWriting(Collection<OrgUnitId> unitIds) {
        return new OrgUnitService(store, externalIdStore, assignments, refItems, today, attributeRules, items,
                places.alsoWriting(unitIds), guards);
    }

    /**
     * An org unit after a write of its details or of its parent, and the reads of other resources that the write
     * changed.
     *
     * @param state the unit as it is on the first date of the write
     * @param propagated the units below and the assignments whose work location or cost center that applies
     *         changed on a date. Their versions are counted up.
     */
    public record Written(OrgUnitState state, List<PropagatedChange> propagated) {
    }

    /**
     * Creates an org unit that starts on a date and has no end.
     *
     * @param request the values of the request. The unit keeps the source as the system that made it.
     * @return the unit as it is on its first date
     * @throws FuhitoException when a value is bad, the code or the external ID is taken, or the parent is not
     *         valid
     */
    public OrgUnitState createOrgUnit(NewOrgUnit request) {
        NewOrgUnits units = newOrgUnits(externalIds);
        OrgUnitId id = units.createOrgUnit(request).unit().id();
        units.insertNew();
        return units.firstState(id);
    }

    /**
     * Starts new org units of one list of writes.
     *
     * @param ids finds the unit that an ID of a system names
     * @return the new units
     */
    NewOrgUnits newOrgUnits(ExternalIdWrites.Lookup<OrgUnitId> ids) {
        return newOrgUnits(new ExternalIdWrites<>(externalIdStore, IdKind.ORG_UNIT, ids, guards));
    }

    private NewOrgUnits newOrgUnits(ExternalIdWrites<OrgUnitId> ids) {
        return new NewOrgUnits(rules, ids, store, externalIdStore, refItems, items, guards.units());
    }

    /**
     * Returns the reads of the org units, with the stores of these operations.
     *
     * @return the reads
     */
    public OrgUnitReadService readService() {
        return reads;
    }

    /**
     * Replaces the details of an org unit from a date, and stores the ID that a system has for the unit.
     *
     * @param id the ID
     * @param request the new details and their first date
     * @param hierarchy the code of the hierarchy of the parent of the result, or null for the default one
     * @param source the name of the system, or null
     * @param externalId the ID in that system, or null to keep the IDs as they are
     * @return the unit as it is on that date, with its parent in that hierarchy
     * @throws FuhitoException when the unit or the hierarchy does not exist, the unit does not exist on the date, a
     *         value is bad, or the ID names another unit
     */
    public Written changeDetails(OrgUnitId id, OrgUnitChange request, HierarchyCode hierarchy, SourceSystem source,
            ExternalId externalId) {
        HierarchyId hierarchyId = HierarchyCodes.idOf(store, hierarchy);
        ExternalIdRow.Pair pair = externalIds.checkPair(id, source, externalId);
        Written written = changeDetails(id, request, hierarchyId, hierarchy);
        externalIds.storePair(id, pair);
        return written;
    }

    /**
     * Replaces the details of an org unit from a date. The unit keeps its ID.
     * The change lasts until the next change that is already stored, or has no end.
     * A change on the first date of stored details corrects those details.
     * Another work location or cost center changes what applies to the units below and to the assignments.
     *
     * @param id the ID
     * @param request the new details and their first date
     * @return the unit as it is on that date, and the reads that the change changed
     * @throws FuhitoException when the unit does not exist on the date or a value is bad
     */
    public Written changeDetails(OrgUnitId id, OrgUnitChange request) {
        return changeDetails(id, request, store.defaultHierarchyId(), null);
    }

    private Written changeDetails(OrgUnitId id, OrgUnitChange request, HierarchyId parentHierarchyId,
            HierarchyCode hierarchy) {
        Checks.requiredValue("body", request);
        LocalDate from = Checks.requiredValue("validFrom", request.validFrom());
        rules.requireUnit(id);
        OrgUnitVersion current = rules.versionOn(id, from);
        RefItem unitType = request.unitType() == null ? null : rules.unitTypeForChange(request.unitType(), current);
        if (UnitCategory.ofUnitType(unitType) != UnitCategory.LEGAL_ENTITY) {
            // A period of service needs its employer to be a legal entity on its first date.
            long periodsOfService = store.periodsOfServiceStartingIn(id, from, current.period().to());
            if (periodsOfService > 0) {
                throw FuhitoException.dataConflict("org_unit.is_employer",
                        Map.of("id", id, "validFrom", from.toString(), "count", Long.toString(periodsOfService)));
            }
        }

        ValidPeriod changed = current.period().from().equals(from) ? current.period()
                : current.period().splitAt(from).get(1);
        rules.requireFreeCode(request.code(), id, changed);
        List<OrgUnitRules.Nature> nature = List.of(OrgUnitRules.Nature.ofUnitType(changed, unitType));
        HierarchyId hierarchyId = store.defaultHierarchyId();
        for (OrgUnitLink link : store.parentLinks(hierarchyId, id)) {
            requireDefaultLink(id, nature, link.parentId(), rules.naturesOf(link.parentId()), link.period());
        }
        for (OrgUnitLink link : store.childLinks(hierarchyId, id)) {
            requireDefaultLink(link.childId(), rules.naturesOf(link.childId()), id, nature, link.period());
        }

        guards.units().requireUnit(id, changed);
        boolean corrects = current.period().from().equals(from);
        // Build the new version first, so that a bad value fails before anything is written.
        OrgUnitVersion next = rules.buildVersion(corrects ? current.id() : ExtensionId.randomId(OrgUnitVersionId::new),
                id, changed, request, unitType,
                current);
        DerivedPlaces.Watch watch = Objects.equals(next.workLocationId(), current.workLocationId())
                && Objects.equals(next.costCenterId(), current.costCenterId()) ? null
                : places.watchDetails(id, changed);
        if (corrects) {
            store.updateVersion(next);
        } else {
            store.updateVersion(current.withPeriod(current.period().splitAt(from).getFirst()));
            store.insertVersion(next);
        }
        return new Written(reads.stateInHierarchy(id, from, parentHierarchyId, hierarchy),
                watch == null ? List.of() : watch.afterWrite());
    }

    /**
     * Gives an org unit a new parent in the default hierarchy from a date, or makes it a root.
     *
     * @param id the ID
     * @param parentId the ID of the new parent, or null to make the unit a root
     * @param validFrom the first date under the new parent
     * @return the unit as it is on that date
     * @throws FuhitoException when the unit or the parent is not valid, or the move would make a cycle
     */
    public Written moveOrgUnit(OrgUnitId id, OrgUnitId parentId, LocalDate validFrom) {
        return moveOrgUnit(id, parentId, validFrom, null);
    }

    /**
     * Gives an org unit a new parent in a hierarchy from a date, or takes its parent away.
     * The change lasts until the next parent change that is already stored, or has no end.
     * A move in the default hierarchy changes what applies to the unit, to the units below, and to the assignments.
     *
     * @param id the ID
     * @param parentId the ID of the new parent, or null for no parent
     * @param validFrom the first date under the new parent
     * @param hierarchy the code of the hierarchy, or null for the default one
     * @return the unit as it is on that date, with its parent in that hierarchy, and the reads that the move changed
     * @throws FuhitoException when the unit, the parent, or the hierarchy is not valid, or the move would make a
     *         cycle
     */
    public Written moveOrgUnit(OrgUnitId id, OrgUnitId parentId, LocalDate validFrom, HierarchyCode hierarchy) {
        LocalDate from = Checks.requiredValue("validFrom", validFrom);
        rules.requireUnit(id);
        rules.versionOn(id, from);
        HierarchyId hierarchyId = HierarchyCodes.idOf(store, hierarchy);
        List<OrgUnitLink> links = store.parentLinks(hierarchyId, id);
        OrgUnitLink current = links.stream().filter(l -> l.period().containsDate(from)).findFirst().orElse(null);
        List<OrgUnitVersion> versions = store.versionsOf(id);
        // With no later parent change, the new parent lasts as long as the unit does.
        LocalDate until = current != null ? current.period().to() : links.stream()
                .map(l -> l.period().from())
                .filter(start -> start.isAfter(from))
                .findFirst()
                .orElse(versions.getLast().period().to());
        ValidPeriod period = new ValidPeriod(from, until);

        boolean inDefault = hierarchyId.equals(store.defaultHierarchyId());
        if (parentId != null) {
            rules.requireParentCovers(parentId, period);
            requireNoCycle(unitId -> store.parentLinks(hierarchyId, unitId), id, parentId, period, new HashSet<>());
            if (inDefault) {
                requireDefaultLink(id, rules.naturesOf(id), parentId, rules.naturesOf(parentId), period);
            }
        }
        guards.units().requireUnit(id, period);
        if (current != null) {
            guards.units().requireUnit(current.parentId(), period);
        }
        if (parentId != null) {
            guards.units().requireUnit(parentId, period);
        } else if (inDefault) {
            guards.units().requireWholeRealm();
        }
        DerivedPlaces.Watch watch = inDefault ? places.watchMove(id, period) : null;
        if (current != null && current.period().from().equals(from)) {
            if (parentId == null) {
                store.deleteLink(current.id());
            } else {
                store.updateLink(new OrgUnitLink(current.id(), hierarchyId, id, parentId, period));
            }
        } else {
            if (current != null) {
                store.updateLink(new OrgUnitLink(current.id(), hierarchyId, id, current.parentId(),
                        current.period().endingAt(from)));
            }
            if (parentId != null) {
                store.insertLink(new OrgUnitLink(ExtensionId.randomId(OrgUnitLinkId::new), hierarchyId, id, parentId,
                        period));
            }
        }
        return new Written(reads.stateInHierarchy(id, from, hierarchyId, hierarchy),
                watch == null ? List.of() : watch.afterWrite());
    }

    /**
     * Ends an org unit, or moves the end that it has. Its history stays readable for earlier dates.
     * An earlier end needs the same as a first end. A later end lengthens the last details and the parents that
     * ended with the unit, and each parent must exist on the new dates.
     *
     * @param id the ID
     * @param validTo the first date on which the unit no longer exists
     * @return the unit as it is on its last date
     * @throws FuhitoException when the unit has changes, children, assignments, or roles on or after the date, does
     *         not exist before the date, has units that follow it, or a parent does not exist on the new dates
     */
    public OrgUnitState endOrgUnit(OrgUnitId id, LocalDate validTo) {
        LocalDate to = Checks.requiredValue("validTo", validTo);
        rules.requireUnit(id);
        List<OrgUnitVersion> versions = store.versionsOf(id);
        OrgUnitVersion last = versions.getLast();
        LocalDate current = last.period().to();
        if (!to.isAfter(versions.getFirst().period().from())) {
            throw FuhitoException.notFound("org_unit.not_valid_on", Map.of("id", id, "date", to.toString()));
        }
        if (to.equals(current)) {
            return reads.getOrgUnit(id, to.minusDays(1));
        }
        guards.units().requireUnit(id, last.period());
        rules.requireLaterThanPredecessors(id, new ValidPeriod(versions.getFirst().period().from(), to));
        if (current != null) {
            rules.requireNoSuccessors(id);
        }
        if (current != null && to.isAfter(current)) {
            lengthenParentLinks(id, last, to);
            return reads.getOrgUnit(id, to.minusDays(1));
        }
        List<OrgUnitLink> parentLinks = store.parentLinks(id);
        // A parent link that ends later means the unit becomes a root on that date. That is a later change too.
        // A link that ends with the unit moves with it.
        boolean laterChange = !to.isAfter(last.period().from())
                || parentLinks.stream().anyMatch(l -> !l.period().from().isBefore(to)
                        || (l.period().to() != null && l.period().to().isAfter(to) && !l.period().to().equals(current)));
        if (laterChange) {
            throw FuhitoException.dataConflict("org_unit.later_changes_exist",
                    Map.of("id", id, "validTo", to.toString()));
        }
        long children = store.childrenHoldingFrom(id, to);
        if (children > 0) {
            throw FuhitoException.dataConflict("org_unit.has_children",
                    Map.of("id", id, "validTo", to.toString(), "count", Long.toString(children)));
        }

        long employed = store.periodsOfServiceHoldingFrom(id, to);
        if (employed > 0) {
            throw FuhitoException.dataConflict("org_unit.has_periods_of_service",
                    Map.of("id", id, "validTo", to.toString(), "count", Long.toString(employed)));
        }

        long staffed = assignments.assignmentsHoldingFrom(id, to);
        if (staffed > 0) {
            throw FuhitoException.dataConflict("org_unit.has_assignments",
                    Map.of("id", id, "validTo", to.toString(), "count", Long.toString(staffed)));
        }

        long roles = store.unitRolesHoldingFrom(id, to);
        if (roles > 0) {
            throw FuhitoException.dataConflict("org_unit.has_unit_roles",
                    Map.of("id", id, "validTo", to.toString(), "count", Long.toString(roles)));
        }

        store.updateVersion(last.withPeriod(last.period().endingAt(to)));
        parentLinks.stream()
                .filter(l -> l.period().isOpenEnded() || l.period().to().equals(current))
                .forEach(l -> store.updateLink(new OrgUnitLink(l.id(), l.hierarchyId(), l.childId(), l.parentId(),
                        l.period().endingAt(to))));
        return reads.getOrgUnit(id, to.minusDays(1));
    }

    /**
     * Removes the end of an org unit, for example to take back a closure. The last details and the parents that
     * ended with the unit get no end either.
     *
     * @param id the ID
     * @return the unit as it is on the last first date of its details
     * @throws FuhitoException when the unit does not exist, has units that follow it, or a parent ends
     */
    public OrgUnitState removeEnd(OrgUnitId id) {
        rules.requireUnit(id);
        OrgUnitVersion last = store.versionsOf(id).getLast();
        if (last.period().to() != null) {
            guards.units().requireUnit(id, last.period());
            rules.requireNoSuccessors(id);
            lengthenParentLinks(id, last, null);
        }
        return reads.getOrgUnit(id, last.period().from());
    }

    // The parents that ended with the unit go on with it, so each must exist on the new dates.
    private void lengthenParentLinks(OrgUnitId id, OrgUnitVersion last, LocalDate to) {
        LocalDate current = last.period().to();
        List<OrgUnitLink> ending = store.parentLinks(id).stream()
                .filter(l -> current.equals(l.period().to()))
                .toList();
        ValidPeriod added = new ValidPeriod(current, to);
        rules.requireFreeCode(last.code(), id, added);
        for (OrgUnitLink link : ending) {
            rules.requireParentCovers(link.parentId(), added);
            if (link.hierarchyId().equals(store.defaultHierarchyId())) {
                requireDefaultLink(id, rules.naturesOf(List.of(last.withPeriod(added))), link.parentId(),
                        rules.naturesOf(link.parentId()), added);
            }
        }
        store.updateVersion(last.withPeriod(last.period().endingAt(to)));
        ending.forEach(l -> store.updateLink(new OrgUnitLink(l.id(), l.hierarchyId(), l.childId(), l.parentId(),
                l.period().endingAt(to))));
        // The parents of the added dates are stored only now.
        guards.units().requireUnit(id, added);
    }

    /**
     * Ends an org unit, and records the units that follow it from the same date.
     * One unit that follows is a succession. A split has several. A merger is several ends that name one unit.
     * The people and the units below must move first, the same as for an end.
     *
     * @param id the ID of the unit that ends
     * @param validTo the first date on which the unit no longer exists
     * @param successorIds the IDs of the units that follow it. Each must exist on the date.
     * @return the unit as it is on its last date
     * @throws FuhitoException when no unit follows, a unit that follows is the unit itself or does not exist on the
     *         date, or the unit cannot end
     */
    public OrgUnitState succeedOrgUnit(OrgUnitId id, LocalDate validTo, List<OrgUnitId> successorIds) {
        LocalDate to = Checks.requiredValue("validTo", validTo);
        if (successorIds == null || successorIds.isEmpty()) {
            throw FuhitoException.invalidValue("invalid.required", Map.of("field", "successorIds"));
        }
        rules.requireUnit(id);
        Set<OrgUnitId> successors = new LinkedHashSet<>(successorIds);
        for (OrgUnitId successorId : successors) {
            Checks.requiredValue("successorIds", successorId);
            if (successorId.equals(id)) {
                throw FuhitoException.invalidValue("org_unit.successor_self", Map.of("id", id));
            }
            reads.getOrgUnit(successorId, to);
        }
        OrgUnitVersion last = store.versionsOf(id).getLast();
        if (last.period().to() != null) {
            throw FuhitoException.dataConflict("org_unit.already_ended",
                    Map.of("id", id, "validTo", last.period().to().toString()));
        }
        OrgUnitState ended = endOrgUnit(id, validTo);
        successors.forEach(successorId -> store.insertSuccession(
                new OrgUnitSuccession(ExtensionId.randomId(OrgUnitSuccessionId::new), id, successorId, to)));
        return ended;
    }

    /**
     * Sets the time zone and the day start of an org unit. The units below it use the same, unless one of them
     * has its own. A missing value means that the unit uses the value from above, or from the realm.
     *
     * @param id the ID
     * @param timeZone the time zone, for example {@code America/New_York}, or null for none
     * @param dayStart the time of day when the date changes, as {@code HH:mm}, or null for none
     * @return the unit with the new settings
     * @throws FuhitoException when the unit does not exist, a value is empty, only spaces, or has spaces around it,
     *         the time zone is unknown, or the day start is bad
     */
    public OrgUnit setTime(OrgUnitId id, ZoneId timeZone, String dayStart) {
        OrgUnit unit = rules.requireUnit(id);
        guards.units().requireResource(id);
        Checks.unpaddedText("dayStart", Checks.optionalText("dayStart", dayStart));
        try {
            // Any rule will do for the check. Only the new day start is parsed.
            new BusinessDay.Rule(ZoneOffset.UTC, LocalTime.MIDNIGHT).withUnitSettings(null, dayStart);
        } catch (FuhitoException e) {
            throw FuhitoException.invalidValue(e.errorCode(), e.messageParams()).causedBy(e);
        }
        store.updateUnit(new OrgUnit(unit.id(), unit.source(), unit.keycloakOrganizationId(), timeZone, dayStart,
                unit.version()));
        return rules.requireUnit(id);
    }
}
