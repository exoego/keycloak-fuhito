package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccession;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.PlacedOrgUnit;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UnitCategories;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import net.exoego.keycloak.fuhito.domain.UnitDefaults;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.OrgUnitTreeStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * Reads of the org units of one realm.
 */
public class OrgUnitReadService {

    private final OrgUnitStore store;
    private final RefItemStore refItems;
    private final OrgUnitRules.Items items;
    private final Today today;
    private final OrgUnitRules rules;

    OrgUnitReadService(OrgUnitStore store, RefItemStore refItems, OrgUnitRules.Items items, Today today,
            OrgUnitRules rules) {
        this.store = store;
        this.refItems = refItems;
        this.items = items;
        this.today = today;
        this.rules = rules;
    }

    /**
     * Returns an org unit as it is on a date.
     *
     * @param id the ID
     * @param asOf the date, or null for today
     * @return the unit on the date
     * @throws FuhitoException when the unit does not exist, or does not exist on the date
     */
    public OrgUnitState getOrgUnit(OrgUnitId id, LocalDate asOf) {
        return getOrgUnit(id, asOf, null);
    }

    /**
     * Returns an org unit as it is on a date, with its parent in a hierarchy.
     *
     * @param id the ID
     * @param asOf the date, or null for today
     * @param hierarchy the code of the hierarchy, or null for the default one
     * @return the unit on the date
     * @throws FuhitoException when the unit or the hierarchy does not exist, or the unit does not exist on the date
     */
    public OrgUnitState getOrgUnit(OrgUnitId id, LocalDate asOf, HierarchyCode hierarchy) {
        return stateInHierarchy(id, dateOrToday(asOf, id), hierarchyId(hierarchy), hierarchy);
    }

    OrgUnitState stateInHierarchy(OrgUnitId id, LocalDate date, HierarchyId hierarchyId, HierarchyCode hierarchy) {
        OrgUnit unit = rules.requireUnit(id);
        OrgUnitVersion version = rules.versionOn(id, date);
        RefItem unitType = version.unitTypeId() == null ? null
                : items.byId().apply(version.unitTypeId()).orElse(null);
        OrgUnitId parentId = store.parentLinks(hierarchyId, id).stream()
                .filter(link -> link.period().containsDate(date))
                .map(OrgUnitLink::parentId)
                .findFirst()
                .orElse(null);
        return UnitPlaces.withPlacesOn(List.of(OrgUnitState.ofDefaultHierarchy(unit, version, unitType, parentId)
                .withHierarchy(codeOf(hierarchy))), store, refItems, date).getFirst();
    }

    /**
     * Lists a page of the direct children of an org unit on a date.
     *
     * @param id the ID
     * @param asOf the date, or null for today
     * @param hierarchy the code of the hierarchy, or null for the default one
     * @param categories the categories of units to keep, or null for all
     * @param page the part of the list to return
     * @return the children of the page on the date
     * @throws FuhitoException when the unit or the hierarchy does not exist, or the unit does not exist on the date
     */
    public List<OrgUnitState> listChildren(OrgUnitId id, LocalDate asOf, HierarchyCode hierarchy,
            UnitCategories categories, Page page) {
        LocalDate date = dateOfUnit(id, asOf);
        return toStates(store.treeStore().childrenOn(hierarchyId(hierarchy), id, categories, date, page.first(),
                page.max()), date, hierarchy);
    }

    /**
     * Counts the direct children of an org unit on a date that {@link #listChildren} lists on all pages together.
     *
     * @param id the ID
     * @param asOf the date, or null for today
     * @param hierarchy the code of the hierarchy, or null for the default one
     * @param categories the categories of units to keep, or null for all
     * @return the number of children
     * @throws FuhitoException when the unit or the hierarchy does not exist, or the unit does not exist on the date
     */
    public long countChildren(OrgUnitId id, LocalDate asOf, HierarchyCode hierarchy, UnitCategories categories) {
        LocalDate date = dateOfUnit(id, asOf);
        return store.treeStore().countChildrenOn(hierarchyId(hierarchy), id, categories, date);
    }

    /**
     * Lists a page of an org unit and everything below it on a date. Each parent comes before its children.
     * A rollup unit is not in the default hierarchy, so the list there is empty for it.
     *
     * @param id the ID
     * @param asOf the date, or null for today
     * @param hierarchy the code of the hierarchy, or null for the default one
     * @param categories the categories of units to keep, or null for all
     * @param page the part of the list to return
     * @return the units of the page on the date
     * @throws FuhitoException when the unit or the hierarchy does not exist, or the unit does not exist on the date
     */
    public List<OrgUnitState> listSubtree(OrgUnitId id, LocalDate asOf, HierarchyCode hierarchy,
            UnitCategories categories, Page page) {
        LocalDate date = dateOfUnit(id, asOf);
        List<OrgUnitState> units = toStates(store.treeStore().treeOn(hierarchyId(hierarchy), id, categories, date,
                page.first(), page.max()), date, hierarchy);
        // A rollup unit is not in the default hierarchy. It can only be the unit of the read there, with no child.
        return isDefault(hierarchy) ? units.stream()
                .filter(unit -> unit.unitCategory() != UnitCategory.ROLLUP_UNIT)
                .toList() : units;
    }

    /**
     * Counts the units that {@link #listSubtree} lists on all pages together.
     *
     * @param id the ID
     * @param asOf the date, or null for today
     * @param hierarchy the code of the hierarchy, or null for the default one
     * @param categories the categories of units to keep, or null for all
     * @return the number of units
     * @throws FuhitoException when the unit or the hierarchy does not exist, or the unit does not exist on the date
     */
    public long countSubtree(OrgUnitId id, LocalDate asOf, HierarchyCode hierarchy, UnitCategories categories) {
        LocalDate date = dateOfUnit(id, asOf);
        long count = store.treeStore().countTreeOn(hierarchyId(hierarchy), id, categories, date);
        // A rollup unit has no child in the default hierarchy, so only a count of one can be the rollup unit.
        return count == 1 && isDefault(hierarchy) && isRollup(rules.versionOn(id, date)) ? 0 : count;
    }

    /**
     * Lists a page of the org units of a date that match a search, at any depth, each with its parent in the
     * hierarchy of the search. They follow the display order, then the primary names, then the ID.
     * Every unit but a rollup unit is in the default hierarchy. The roots of another hierarchy are the units with no
     * parent and with a child in it.
     *
     * @param search what to keep, the hierarchy, and the date
     * @param page the part of the list to return
     * @param after the cursor after which the page starts, or null
     * @return the units of the page
     * @throws FuhitoException when a value is bad, the unit type or the hierarchy is unknown, or the unit of the
     *         cursor does not exist on the date
     */
    public List<OrgUnitState> listOrgUnits(OrgUnitQuery search, Page page, String after) {
        LocalDate date = dateOrToday(search.asOf(), null);
        HierarchyId hierarchyId = hierarchyId(search.hierarchy());
        OrgUnitTreeStore.OrgUnitFilter filter = storeSearch(search, hierarchyId);
        OrgUnitVersion last = after == null ? null : versionAfter(after, date);
        return toStates(store.treeStore().searchOn(hierarchyId, filter, date, last, page.first(), page.max()), date,
                search.hierarchy());
    }

    /**
     * Lists the languages of the names of the org units on a date, other than the primary language of each unit.
     *
     * @param asOf the date, or null for today
     * @return the languages
     */
    public Set<Locale> otherLanguages(LocalDate asOf) {
        return store.otherLanguagesOn(dateOrToday(asOf, null));
    }

    /**
     * Counts the org units of a date that match a search.
     *
     * @param search what to keep, the hierarchy, and the date
     * @return the number of units
     * @throws FuhitoException when a value is bad, or the unit type or the hierarchy is unknown
     */
    public long countOrgUnits(OrgUnitQuery search) {
        HierarchyId hierarchyId = hierarchyId(search.hierarchy());
        return store.treeStore().countSearchOn(hierarchyId, storeSearch(search, hierarchyId),
                dateOrToday(search.asOf(), null));
    }

    private OrgUnitTreeStore.OrgUnitFilter storeSearch(OrgUnitQuery search, HierarchyId hierarchyId) {
        RefItemId unitTypeId = search.unitType() == null ? null : refItems.findByCode(search.unitType())
                .map(RefItem::id)
                .orElseThrow(() -> FuhitoException.invalidValue("org_unit.unit_type_unknown",
                        Map.of("unitType", search.unitType())));
        String text = search.q() == null || search.q().isBlank() ? null : search.q().strip();
        OrgUnitTreeStore.Roots roots = !search.roots() ? null
                : hierarchyId.equals(store.defaultHierarchyId()) ? OrgUnitTreeStore.Roots.DEFAULT
                : OrgUnitTreeStore.Roots.LINKED;
        return new OrgUnitTreeStore.OrgUnitFilter(text, search.code(), unitTypeId, search.categories(), roots);
    }

    // The cursor has only the ID. The details of the unit on the date give the other values of the order.
    private OrgUnitVersion versionAfter(String after, LocalDate date) {
        String id = Cursor.decodeValues(Cursor.ORG_UNITS, after).getFirst();
        List<OrgUnitVersion> versions = ExtensionId.hasForm(id) ? store.versionsOf(new OrgUnitId(id)) : List.of();
        return versions.stream()
                .filter(version -> version.period().containsDate(date))
                .findFirst()
                .orElseThrow(() -> FuhitoException.invalidValue("invalid.cursor_unit",
                        Map.of("field", "after", "id", id, "date", date.toString())));
    }

    private LocalDate dateOfUnit(OrgUnitId id, LocalDate asOf) {
        rules.requireUnit(id);
        LocalDate date = dateOrToday(asOf, id);
        rules.versionOn(id, date);
        return date;
    }

    // The code of the default hierarchy never changes.
    private static boolean isDefault(HierarchyCode hierarchy) {
        return hierarchy == null || hierarchy.equals(HierarchyCode.DEFAULT);
    }

    private static HierarchyCode codeOf(HierarchyCode hierarchy) {
        return hierarchy == null ? HierarchyCode.DEFAULT : hierarchy;
    }

    private boolean isRollup(OrgUnitVersion version) {
        return version.unitTypeId() != null && UnitCategory.ofUnitType(items.byId().apply(version.unitTypeId())
                .orElse(null)) == UnitCategory.ROLLUP_UNIT;
    }

    private List<OrgUnitState> toStates(List<PlacedOrgUnit> placed, LocalDate date, HierarchyCode hierarchy) {
        return UnitPlaces.withPlacesOn(OrgUnitPaths.toStates(placed, refItems).stream()
                .map(state -> state.withHierarchy(codeOf(hierarchy)))
                .toList(), store, refItems, date);
    }

    /**
     * Lists the units from the root down to an org unit on a date.
     *
     * @param id the ID
     * @param asOf the date, or null for today
     * @return the path, with the root first and the unit last
     * @throws FuhitoException when the unit does not exist, or does not exist on the date
     */
    public List<OrgUnitState> pathOf(OrgUnitId id, LocalDate asOf) {
        return pathOf(id, asOf, null);
    }

    /**
     * Lists the units from the root down to an org unit on a date, in a hierarchy.
     * A rollup unit is not in the default hierarchy, so its path there is empty.
     *
     * @param id the ID
     * @param asOf the date, or null for today
     * @param hierarchy the code of the hierarchy, or null for the default one
     * @return the path, with the root first and the unit last
     * @throws FuhitoException when the unit or the hierarchy does not exist, or the unit does not exist on the date
     */
    public List<OrgUnitState> pathOf(OrgUnitId id, LocalDate asOf, HierarchyCode hierarchy) {
        rules.requireUnit(id);
        LocalDate date = dateOrToday(asOf, id);
        List<OrgUnitState> path = OrgUnitPaths.pathOn(store, refItems, hierarchyId(hierarchy), id, date);
        // A rollup unit is not in the default hierarchy.
        if (path.getLast().unitCategory() == UnitCategory.ROLLUP_UNIT && isDefault(hierarchy)) {
            return List.of();
        }
        return UnitPlaces.withPlacesOn(path.stream().map(state -> state.withHierarchy(codeOf(hierarchy))).toList(),
                store, refItems, date);
    }

    /**
     * Returns everything that is stored about an org unit over time.
     *
     * @param id the ID
     * @return the details of every period and the parent of every period
     * @throws FuhitoException when the unit does not exist
     */
    public OrgUnitHistory historyOf(OrgUnitId id) {
        OrgUnit unit = rules.requireUnit(id);
        Map<RefItemId, RefItem> unitTypes = new HashMap<>();
        refItems.listByKind(RefKind.UNIT_TYPE, true).forEach(item -> unitTypes.put(item.id(), item));
        List<OrgUnitState> versions = UnitPlaces.withOwnPlaces(store.versionsOf(id).stream()
                .map(version -> OrgUnitState.ofDefaultHierarchy(unit, version, unitTypes.get(version.unitTypeId()),
                        null)
                        .withHierarchy(null))
                .toList(), refItems);
        store.defaultHierarchyId();
        return new OrgUnitHistory(unit, versions, store.parentLinks(id), store.hierarchyCodes());
    }

    /**
     * Returns the version of an org unit.
     *
     * @param id the ID
     * @return the number that each write of the unit counts up
     * @throws FuhitoException when the unit does not exist
     */
    public long versionOf(OrgUnitId id) {
        return rules.requireUnit(id).version();
    }

    /**
     * Returns the name of the system that made an org unit.
     *
     * @param id the ID
     * @return the name of the system, or null when no system made the unit
     * @throws FuhitoException when the realm has no such unit
     */
    public SourceSystem sourceOf(OrgUnitId id) {
        return rules.requireUnit(id).source();
    }

    /**
     * The values that a read of an org unit has on the dates of the details that a change of details replaces.
     *
     * @param parentIds the IDs of the parents in the hierarchy that the request names
     * @param workLocations the codes of the work locations that apply
     * @param costCenters the codes of the cost centers that apply
     */
    public record ReplacedDetails(Set<OrgUnitId> parentIds, Set<String> workLocations, Set<String> costCenters) {
    }

    /**
     * Returns the values that a read of an org unit has on the dates of the details that a change of details from a
     * date replaces. These dates run from that date to the end of the stored details of that date. The parent and the
     * work location and cost center that apply can change inside them, when the unit moves or a unit above changes.
     *
     * @param id the ID
     * @param validFrom the first date of the change
     * @param hierarchy the code of the hierarchy of the parents, or null for the default one
     * @return the values. A value that no date has, such as the parent of a root, is not there.
     * @throws FuhitoException when the date is missing, the hierarchy does not exist, or the unit does not exist on
     *         the date
     */
    public ReplacedDetails replacedDetails(OrgUnitId id, LocalDate validFrom, HierarchyCode hierarchy) {
        LocalDate from = Checks.requiredValue("validFrom", validFrom);
        HierarchyId parentHierarchyId = hierarchyId(hierarchy);
        rules.requireUnit(id);
        ValidPeriod replaced = new ValidPeriod(from, rules.versionOn(id, from).period().to());
        Set<OrgUnitId> parentIds = store.parentLinks(parentHierarchyId, id).stream()
                .filter(link -> link.period().sharedPeriod(replaced).isPresent())
                .map(OrgUnitLink::parentId)
                .collect(Collectors.toUnmodifiableSet());
        Collection<UnitDefaults> applyingOnDates = UnitPlaces.applyingTo(store, id, replaced).values();
        CodeLookup codes = RefItemLookup.codeLookup(refItems, applyingOnDates.stream()
                .flatMap(applying -> Stream.of(applying.workLocationId(), applying.costCenterId())));
        Set<String> workLocations = new HashSet<>();
        Set<String> costCenters = new HashSet<>();
        for (UnitDefaults applying : applyingOnDates) {
            Optional.ofNullable(RefItemCode.textOf(codes.codeOf(CodeKind.WORK_LOCATION, applying.workLocationId())))
                    .ifPresent(workLocations::add);
            Optional.ofNullable(RefItemCode.textOf(codes.codeOf(CodeKind.COST_CENTER, applying.costCenterId())))
                    .ifPresent(costCenters::add);
        }
        return new ReplacedDetails(parentIds, Set.copyOf(workLocations), Set.copyOf(costCenters));
    }

    /**
     * Returns the first date on which an org unit no longer exists.
     *
     * @param id the ID
     * @return the date, or empty for a unit with no end
     * @throws FuhitoException when the unit does not exist
     */
    public Optional<LocalDate> endOf(OrgUnitId id) {
        rules.requireUnit(id);
        return Optional.ofNullable(store.versionsOf(id).getLast().period().to());
    }

    /**
     * Lists the parent links of some hierarchies on a date, with one read.
     *
     * @param hierarchies the hierarchies
     * @param date the date
     * @return the links by the ID of their hierarchy, each with the unit and its parent
     */
    public Map<HierarchyId, List<OrgUnitLink>> parentLinks(Collection<Hierarchy> hierarchies, LocalDate date) {
        return store.linksOn(hierarchies.stream().map(Hierarchy::id).toList(), date).stream()
                .collect(Collectors.groupingBy(OrgUnitLink::hierarchyId));
    }

    /**
     * Tells whether a change of the details can change what applies to other units or to assignments. It can when
     * it gives the unit another work location or cost center than the details of its first date have. A request
     * that cannot be read can, and then fails in the write.
     *
     * @param id the ID
     * @param validFrom the first date of the change
     * @param workLocation the code of the work location of the change, or null
     * @param costCenter the code of the cost center of the change, or null
     * @return true when the change can change other reads
     */
    public boolean changesPlaces(OrgUnitId id, LocalDate validFrom, String workLocation, String costCenter) {
        try {
            OrgUnitVersion current = rules.versionOn(id, Checks.requiredValue("validFrom", validFrom));
            CodeLookup codes = RefItemLookup.codeLookup(refItems,
                    Stream.of(current.workLocationId(), current.costCenterId()));
            return !Objects.equals(RefItemCode.textOf(codes.codeOf(CodeKind.WORK_LOCATION, current.workLocationId())),
                    workLocation)
                    || !Objects.equals(RefItemCode.textOf(codes.codeOf(CodeKind.COST_CENTER, current.costCenterId())),
                            costCenter);
        } catch (FuhitoException e) {
            return true;
        }
    }

    /**
     * Returns the first date of an org unit.
     *
     * @param id the ID
     * @return the first date, or empty when the realm has no such unit
     */
    public Optional<LocalDate> firstDate(OrgUnitId id) {
        return Optional.ofNullable(store.livesOf(List.of(id)).get(id)).map(ValidPeriod::from);
    }

    /**
     * Returns the org units that an org unit follows, and the ones that follow it.
     *
     * @param id the ID
     * @return the links before and after the unit, oldest first, and by the ID of the other unit for one date
     * @throws FuhitoException when the unit does not exist
     */
    public OrgUnitSuccessions successionsOf(OrgUnitId id) {
        rules.requireUnit(id);
        List<OrgUnitSuccession> all = store.successionsOf(id);
        return new OrgUnitSuccessions(all.stream().filter(link -> link.successorId().equals(id)).toList(),
                all.stream().filter(link -> link.predecessorId().equals(id)).toList());
    }

    private HierarchyId hierarchyId(HierarchyCode code) {
        return HierarchyCodes.idOf(store, code);
    }

    // A read about one org unit uses the date of that unit. A read about the whole realm uses the date of the realm.
    private LocalDate dateOrToday(LocalDate asOf, OrgUnitId orgUnitId) {
        if (asOf != null) {
            return asOf;
        }
        return orgUnitId == null ? today.ofRealm() : today.ofUnit(orgUnitId);
    }
}
