package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitLinkId;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersionId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

import static net.exoego.keycloak.fuhito.service.OrgUnitRules.lifeOf;
import static net.exoego.keycloak.fuhito.service.OrgUnitRules.requireDefaultLink;
import static net.exoego.keycloak.fuhito.service.OrgUnitRules.requireFreeCode;
import static net.exoego.keycloak.fuhito.service.OrgUnitRules.requireParentCovers;

/**
 * The new org units of one list of writes, and the stored ones that its rows name. Each new unit is checked
 * against the stored units and the new ones before it. All of them are stored together.
 */
final class NewOrgUnits {

    private final OrgUnitRules rules;
    private final ExternalIdWrites<OrgUnitId> ids;
    private final OrgUnitStore store;
    private final ExternalIdStore externalIdStore;
    private final RefItemStore refItems;
    private final OrgUnitRules.Items items;
    private final OrgUnitAccess access;
    private final Map<OrgUnitId, Optional<OrgUnit>> units = new HashMap<>();
    private final Map<OrgUnitId, List<OrgUnitVersion>> versions = new HashMap<>();
    private final Map<OrgUnitId, List<OrgUnitLink>> parents = new HashMap<>();
    private final Map<OrgUnitCode, List<OrgUnitVersion>> holders = new HashMap<>();
    private final List<OrgUnitState> made = new ArrayList<>();
    private final Set<OrgUnitId> madeIds = new HashSet<>();
    private final List<OrgUnitLink> links = new ArrayList<>();
    private final List<ExternalIdRow> rows = new ArrayList<>();
    private final Map<OrgUnitId, OrgUnitState> states = new HashMap<>();
    private HierarchyId hierarchyId;

    NewOrgUnits(OrgUnitRules rules, ExternalIdWrites<OrgUnitId> ids, OrgUnitStore store,
            ExternalIdStore externalIdStore, RefItemStore refItems, OrgUnitRules.Items items,
            OrgUnitAccess access) {
        this.rules = rules;
        this.ids = ids;
        this.store = store;
        this.externalIdStore = externalIdStore;
        this.refItems = refItems;
        this.items = items;
        this.access = access;
    }

    /**
     * Reads some units with their versions and their parents in the default hierarchy, and the versions with
     * some codes, with one read for each kind.
     *
     * @param unitIds the IDs of the units
     * @param codes the codes
     */
    void readAhead(Collection<OrgUnitId> unitIds, Collection<OrgUnitCode> codes) {
        List<OrgUnitId> unread = unitIds.stream().distinct().filter(id -> !units.containsKey(id)).toList();
        if (!unread.isEmpty()) {
            unread.forEach(id -> units.put(id, Optional.empty()));
            store.findUnits(unread).forEach(unit -> units.put(unit.id(), Optional.of(unit)));
            Map<OrgUnitId, List<OrgUnitVersion>> found = store.versionsOf(unread);
            unread.forEach(id -> versions.put(id, found.getOrDefault(id, List.of())));
            Map<OrgUnitId, List<OrgUnitLink>> linked = store.parentLinksOf(hierarchyId(), unread);
            unread.forEach(id -> parents.put(id, linked.getOrDefault(id, List.of())));
        }
        List<OrgUnitCode> unreadCodes = codes.stream().distinct().filter(code -> !holders.containsKey(code)).toList();
        unreadCodes.forEach(code -> holders.put(code, new ArrayList<>()));
        store.versionsWithCodes(unreadCodes).forEach(version -> holders.get(version.code()).add(version));
    }

    /**
     * Finds a unit, a new one of the list included.
     *
     * @param id the ID of the unit
     * @return the unit, or empty when the realm has no such unit
     */
    Optional<OrgUnit> findUnit(OrgUnitId id) {
        return units.computeIfAbsent(id, store::findUnit);
    }

    /**
     * Lists all versions of a unit, a new one of the list included.
     *
     * @param unitId the ID of the unit
     * @return the versions, oldest first, or none when the realm has no such unit
     */
    List<OrgUnitVersion> versionsOf(OrgUnitId unitId) {
        return versions.computeIfAbsent(unitId, store::versionsOf);
    }

    /**
     * Returns a stored unit as it is on a date on which it exists, as {@link OrgUnitReadService#getOrgUnit} does. Its
     * work location and its cost center are those of its own version, with none that apply from above.
     *
     * @param id the ID of the unit
     * @param date the date
     * @return the unit on the date
     */
    OrgUnitState stateOn(OrgUnitId id, LocalDate date) {
        OrgUnit unit = findUnit(id).orElseThrow();
        OrgUnitVersion version = versionsOf(id).stream()
                .filter(v -> v.period().containsDate(date))
                .findFirst()
                .orElseThrow();
        RefItem unitType = version.unitTypeId() == null ? null
                : items.byId().apply(version.unitTypeId()).orElse(null);
        OrgUnitId parentId = parents.computeIfAbsent(id, key -> store.parentLinks(hierarchyId(), key)).stream()
                .filter(link -> link.period().containsDate(date))
                .map(OrgUnitLink::parentId)
                .findFirst()
                .orElse(null);
        return OrgUnitState.ofDefaultHierarchy(unit, version, unitType, parentId).withPlaces(new LocationAndCost(
                codeOf(CodeKind.WORK_LOCATION, version.workLocationId()),
                codeOf(CodeKind.COST_CENTER, version.costCenterId()), null, null));
    }

    private <T extends RefItemCode<T>> T codeOf(CodeKind<T> kind, RefItemId itemId) {
        return itemId == null ? null : items.byId().apply(itemId).map(kind::codeOf).orElse(null);
    }

    /**
     * Returns the ID of the default hierarchy, which the list reads once.
     *
     * @return the ID
     */
    HierarchyId hierarchyId() {
        if (hierarchyId == null) {
            hierarchyId = store.defaultHierarchyId();
        }
        return hierarchyId;
    }

    /**
     * Runs a write that changes a stored unit. The new units go to the database first, so that the checks of the
     * write see them. A later question about the unit reads it again.
     *
     * @param <T> the type of the result
     * @param id the ID of the unit
     * @param write the write
     * @return the result of the write
     */
    <T> T runWrite(OrgUnitId id, Supplier<T> write) {
        insertNew();
        try {
            return write.get();
        } finally {
            units.remove(id);
            versions.remove(id);
            parents.remove(id);
            holders.clear();
        }
    }

    /**
     * Checks a new unit as {@link OrgUnitService#createOrgUnit} does, and keeps it for {@link #insertNew}.
     *
     * @param request the values of the request
     * @return the new unit on its first date, without the work location and the cost center that apply to it
     */
    OrgUnitState createOrgUnit(NewOrgUnit request) {
        Checks.requiredValue("body", request);
        LocalDate validFrom = Checks.requiredValue("validFrom", request.validFrom());
        ValidPeriod period = ValidPeriod.startingAt(validFrom);
        RefItem unitType = request.unitType() == null ? null : rules.activeUnitType(request.unitType());
        ExternalIdRow.Pair externalId = ids.checkPair(null, request.source(), request.externalId());
        OrgUnit unit = new OrgUnit(ExtensionId.randomId(OrgUnitId::new),
                request.source(), null);
        OrgUnitCode code = request.code();
        if (code != null) {
            requireFreeCode(holdersOf(code), code, unit.id(), period);
        }
        OrgUnitId parentId = request.parentId();
        if (parentId == null) {
            access.requireWholeRealm();
        } else {
            List<OrgUnitVersion> parent = versionsOf(parentId);
            requireParentCovers(parentId, lifeOf(parent), period);
            requireDefaultLink(unit.id(), List.of(OrgUnitRules.Nature.ofUnitType(period, unitType)), parentId,
                    rules.naturesOf(parent), period);
            // A new parent passed this check itself, and may not be stored yet.
            if (!madeIds.contains(parentId)) {
                access.requireUnit(parentId, period);
            }
        }

        OrgUnitVersion version = rules.buildVersion(ExtensionId.randomId(OrgUnitVersionId::new), unit.id(), period,
                new OrgUnitChange(request.validFrom(),
                request.code(), request.primaryLanguage(), request.names(), request.unitType(),
                request.workLocation(), request.costCenter(), request.displayOrder(), request.attributes()),
                unitType, null);
        units.put(unit.id(), Optional.of(unit));
        versions.put(unit.id(), List.of(version));
        if (code != null) {
            holdersOf(code).add(version);
        }
        List<OrgUnitLink> link = parentId == null ? List.of()
                : List.of(new OrgUnitLink(ExtensionId.randomId(OrgUnitLinkId::new), hierarchyId(), unit.id(), parentId,
                        period));
        parents.put(unit.id(), link);
        links.addAll(link);
        ids.forNew(unit.id(), externalId).ifPresent(rows::add);
        OrgUnitState state = OrgUnitState.ofDefaultHierarchy(unit, version, unitType, parentId);
        made.add(state);
        madeIds.add(unit.id());
        return state;
    }

    private List<OrgUnitVersion> holdersOf(OrgUnitCode code) {
        return holders.computeIfAbsent(code, key -> new ArrayList<>(store.versionsWithCodes(List.of(key))));
    }

    /**
     * Stores the new units that are not stored yet, with their versions, their parents, and their IDs of other
     * systems. Then reads the work location and the cost center that apply to each one on its first date.
     */
    void insertNew() {
        store.insertUnits(made.stream().map(OrgUnitState::unit).toList());
        made.forEach(state -> store.insertVersion(state.version()));
        links.forEach(store::insertLink);
        externalIdStore.insertAll(List.copyOf(rows));
        Map<LocalDate, List<OrgUnitState>> byDate = new LinkedHashMap<>();
        made.forEach(state -> byDate.computeIfAbsent(state.version().period().from(), date -> new ArrayList<>())
                .add(state));
        byDate.forEach((date, onDate) -> UnitPlaces.withPlacesOn(onDate, store, refItems, date)
                .forEach(state -> states.put(state.unit().id(), state)));
        made.clear();
        links.clear();
        rows.clear();
    }

    /**
     * Returns a new unit that {@link #insertNew} stored, as it was on its first date.
     *
     * @param id the ID of the unit
     * @return the unit
     */
    // sloplint-allow(slop/passthrough-wrapper): the callers would get the whole map, not only this read
    OrgUnitState firstState(OrgUnitId id) {
        return states.get(id);
    }
}
