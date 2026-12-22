package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitLinkId;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccession;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.PlacedOrgUnit;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.UnitCategories;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import net.exoego.keycloak.fuhito.domain.UnitDefaults;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.OrgUnitTreeStore;

final class MemoryOrgUnitStore implements OrgUnitStore, OrgUnitTreeStore {

    final Map<OrgUnitId, OrgUnit> units = new LinkedHashMap<>();
    final List<OrgUnitVersion> versions = new ArrayList<>();
    final List<OrgUnitLink> links = new ArrayList<>();
    final List<OrgUnitSuccession> successions = new ArrayList<>();
    final Map<HierarchyId, HierarchyCode> hierarchyCodes =
            new LinkedHashMap<>(Map.of(MemoryHierarchyStore.DEFAULT_ID, HierarchyCode.DEFAULT));

    @Override
    public OrgUnitTreeStore treeStore() {
        return this;
    }

    @Override
    public Map<HierarchyId, HierarchyCode> hierarchyCodes() {
        return hierarchyCodes;
    }

    @Override
    public HierarchyId defaultHierarchyId() {
        return MemoryHierarchyStore.DEFAULT_ID;
    }

    /** How often one unit, its versions, or its parents were read. */
    int oneReads;
    /** How often the units, the versions, or the parents of a list, or the versions with some codes were read. */
    int manyReads;

    @Override
    public Optional<OrgUnit> findUnit(OrgUnitId id) {
        oneReads++;
        return Optional.ofNullable(units.get(id));
    }

    @Override
    public List<OrgUnit> findUnits(Collection<OrgUnitId> ids) {
        manyReads++;
        return ids.stream().distinct().map(units::get).filter(Objects::nonNull).toList();
    }

    @Override
    public Optional<OrgUnit> findUnitByCode(OrgUnitCode code, LocalDate date) {
        return versions.stream()
                .filter(v -> code.equals(v.code()) && v.period().containsDate(date))
                .findFirst()
                .map(v -> units.get(v.orgUnitId()));
    }

    @Override
    public List<OrgUnitVersion> versionsWithCodes(Collection<OrgUnitCode> codes) {
        manyReads++;
        return versions.stream().filter(v -> v.code() != null && codes.contains(v.code())).toList();
    }

    @Override
    public Map<OrgUnitId, List<OrgUnitVersion>> versionsOf(Collection<OrgUnitId> orgUnitIds) {
        manyReads++;
        Map<OrgUnitId, List<OrgUnitVersion>> found = new HashMap<>();
        orgUnitIds.stream().distinct().forEach(id -> {
            List<OrgUnitVersion> of = storedVersions(id);
            if (!of.isEmpty()) {
                found.put(id, of);
            }
        });
        return found;
    }

    @Override
    public Map<OrgUnitId, ValidPeriod> livesOf(Collection<OrgUnitId> ids) {
        Map<OrgUnitId, ValidPeriod> lives = new HashMap<>();
        versionsOf(ids).forEach((id, of) -> lives.put(id, new ValidPeriod(of.getFirst().period().from(),
                of.getLast().period().to())));
        return lives;
    }

    @Override
    public Map<OrgUnitId, List<OrgUnitLink>> parentLinksOf(HierarchyId hierarchyId, Collection<OrgUnitId> childIds) {
        manyReads++;
        Map<OrgUnitId, List<OrgUnitLink>> found = new HashMap<>();
        childIds.stream().distinct().forEach(id -> {
            List<OrgUnitLink> of = parentsOf(hierarchyId, id);
            if (!of.isEmpty()) {
                found.put(id, of);
            }
        });
        return found;
    }

    @Override
    public Optional<OrgUnit> findUnitByOrganizationId(OrganizationId organizationId) {
        return units.values().stream().filter(u -> organizationId.equals(u.keycloakOrganizationId())).findFirst();
    }

    @Override
    public void updateUnit(OrgUnit unit) {
        units.put(unit.id(), unit);
    }

    /** The unit types that tell lateral units from line units. A test of lateral units sets it. */
    MemoryRefItemStore refItems = new MemoryRefItemStore();

    @Override
    public List<PlacedOrgUnit> treeOn(HierarchyId hierarchyId, OrgUnitId rootId, UnitCategories categories,
            LocalDate date, int first, int max) {
        OrgUnitTree tree = new OrgUnitTree(this, refItems, date, hierarchyId);
        // As in the database, a unit that does not exist on the date has no tree.
        return tree.unitExists(rootId) ? toPlaced(filterCategories(categories, tree.subtreeOf(rootId)), first, max)
                : List.of();
    }

    @Override
    public List<PlacedOrgUnit> childrenOn(HierarchyId hierarchyId, OrgUnitId parentId, UnitCategories categories,
            LocalDate date, int first, int max) {
        return toPlaced(filterCategories(categories, new OrgUnitTree(this, refItems, date,
                hierarchyId).childrenOf(parentId)), first, max);
    }

    @Override
    public long countTreeOn(HierarchyId hierarchyId, OrgUnitId rootId, UnitCategories categories, LocalDate date) {
        return treeOn(hierarchyId, rootId, categories, date, 0, Integer.MAX_VALUE).size();
    }

    @Override
    public long countChildrenOn(HierarchyId hierarchyId, OrgUnitId parentId, UnitCategories categories,
            LocalDate date) {
        return childrenOn(hierarchyId, parentId, categories, date, 0, Integer.MAX_VALUE).size();
    }

    private List<OrgUnitState> filterCategories(UnitCategories categories, List<OrgUnitState> states) {
        return states.stream().filter(state -> categories == null || categories.kept().contains(categoryOf(state)))
                .toList();
    }

    private UnitCategory categoryOf(OrgUnitState state) {
        if (legalEntityTypes.contains(state.version().unitTypeId())) {
            return UnitCategory.LEGAL_ENTITY;
        }
        return state.lateral() ? UnitCategory.LATERAL_UNIT
                : state.rollup() ? UnitCategory.ROLLUP_UNIT : UnitCategory.ORDINARY_UNIT;
    }

    @Override
    public List<PlacedOrgUnit> placedOn(HierarchyId hierarchyId, Collection<OrgUnitId> ids, LocalDate date) {
        return toPlaced(new OrgUnitTree(this, new MemoryRefItemStore(), date, hierarchyId).allUnits().stream()
                .filter(state -> ids.contains(state.unit().id())).toList(), 0, Integer.MAX_VALUE);
    }

    // The order of siblings that the database uses.
    private static final Comparator<OrgUnitVersion> ORDER = Comparator.comparingInt(OrgUnitVersion::displayOrder)
            .thenComparing((OrgUnitVersion v) -> v.names().primaryValue().phoneticName(),
                    Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(v -> v.names().primaryValue().name())
            .thenComparing(version -> version.orgUnitId().value());

    @Override
    public List<PlacedOrgUnit> searchOn(HierarchyId hierarchyId, OrgUnitFilter search, LocalDate date,
            OrgUnitVersion after, int first, int max) {
        return toPlaced(findMatching(hierarchyId, search, date).stream()
                .filter(state -> after == null || ORDER.compare(state.version(), after) > 0)
                .toList(), first, max);
    }

    @Override
    public long countSearchOn(HierarchyId hierarchyId, OrgUnitFilter search, LocalDate date) {
        return findMatching(hierarchyId, search, date).size();
    }

    private List<OrgUnitState> findMatching(HierarchyId hierarchyId, OrgUnitFilter search, LocalDate date) {
        String text = search.text() == null ? null : search.text().toLowerCase(Locale.ROOT);
        OrgUnitTree tree = new OrgUnitTree(this, refItems, date, hierarchyId);
        List<OrgUnitState> units = search.roots() == null ? tree.allUnits()
                : search.roots() == Roots.LINKED ? tree.linkedRoots()
                : tree.rootUnits().stream().filter(state -> !state.rollup()).toList();
        return filterCategories(search.categories(), units).stream()
                .filter(state -> text == null || state.version().names().byLanguage().values().stream()
                        .flatMap(names -> java.util.stream.Stream.of(names.name(), names.shortName(),
                                names.phoneticName()))
                        .anyMatch(name -> name != null && name.toLowerCase(Locale.ROOT).contains(text)))
                .filter(state -> search.code() == null || search.code().equals(state.version().code()))
                .filter(state -> search.unitTypeId() == null
                        || search.unitTypeId().equals(state.version().unitTypeId()))
                .sorted(Comparator.comparing(OrgUnitState::version, ORDER))
                .toList();
    }

    /** The IDs of the unit types that mark a legal entity. A test of legal entities sets them. */
    final Set<RefItemId> legalEntityTypes = new HashSet<>();

    /** The roles over org units. A test of roles sets it. */
    MemoryUnitRoleStore unitRoles;

    @Override
    public long unitRolesHoldingFrom(OrgUnitId orgUnitId, LocalDate date) {
        return unitRoles == null ? 0 : unitRoles.roles.stream()
                .filter(r -> r.orgUnitId().equals(orgUnitId) && r.period().endsAfter(date))
                .count();
    }

    /** The periods of service that name an employer. A test of employers sets it. */
    MemoryPeriodOfServiceStore periodsOfService;

    @Override
    public long periodsOfServiceStartingIn(OrgUnitId employerId, LocalDate from, LocalDate to) {
        return periodsOfService == null ? 0 : periodsOfService.periodsOfService.values().stream()
                .filter(e -> employerId.equals(e.employer().legalEntityId()) && !e.period().from().isBefore(from)
                        && (to == null || e.period().from().isBefore(to)))
                .count();
    }

    @Override
    public long periodsOfServiceHoldingFrom(OrgUnitId employerId, LocalDate date) {
        return periodsOfService == null ? 0 : periodsOfService.periodsOfService.values().stream()
                .filter(e -> employerId.equals(e.employer().legalEntityId()) && e.period().endsAfter(date))
                .count();
    }

    @Override
    public Map<OrgUnitId,
            Set<OrgUnitId>> ancestorsOn(HierarchyId hierarchyId, Collection<OrgUnitId> ids, LocalDate date) {
        OrgUnitTree tree = new OrgUnitTree(this, new MemoryRefItemStore(), date, hierarchyId);
        Map<OrgUnitId, Set<OrgUnitId>> result = new LinkedHashMap<>();
        ids.stream().filter(tree::unitExists).forEach(id -> result.put(id,
                tree.pathOf(id).stream().map(state -> state.unit().id()).collect(Collectors.toSet())));
        return result;
    }

    @Override
    public Map<OrgUnitId,
            List<PlacedOrgUnit>> pathsOn(HierarchyId hierarchyId, Collection<OrgUnitId> ids, LocalDate date) {
        OrgUnitTree tree = new OrgUnitTree(this, new MemoryRefItemStore(), date, hierarchyId);
        Map<OrgUnitId, List<PlacedOrgUnit>> paths = new HashMap<>();
        ids.stream().filter(tree::unitExists)
                .forEach(id -> paths.put(id, toPlaced(tree.pathOf(id), 0, Integer.MAX_VALUE)));
        return paths;
    }

    /** How often the work locations and the cost centers that apply were read. */
    int defaultsReads;

    @Override
    public Map<OrgUnitId, UnitDefaults> defaultsOn(Collection<OrgUnitId> ids, LocalDate date) {
        defaultsReads++;
        Map<OrgUnitId, UnitDefaults> result = new LinkedHashMap<>();
        for (OrgUnitId id : ids) {
            RefItemId workLocationId = null;
            RefItemId costCenterId = null;
            for (OrgUnitId unitId : lineOf(defaultHierarchyId(), id, date)) {
                Optional<OrgUnitVersion> version = storedVersions(unitId).stream()
                        .filter(v -> v.period().containsDate(date))
                        .findFirst();
                if (version.isEmpty()) {
                    break;
                }
                workLocationId = workLocationId == null ? version.get().workLocationId() : workLocationId;
                costCenterId = costCenterId == null ? version.get().costCenterId() : costCenterId;
            }
            if (workLocationId != null || costCenterId != null) {
                result.put(id, new UnitDefaults(workLocationId, costCenterId));
            }
        }
        return result;
    }

    @Override
    public Map<OrgUnitId, OrgUnitId> legalEntitiesOn(Collection<OrgUnitId> ids, LocalDate date) {
        OrgUnitTree tree = new OrgUnitTree(this, refItems, date);
        Map<OrgUnitId, OrgUnitId> result = new HashMap<>();
        ids.stream().filter(tree::unitExists).forEach(id -> tree.pathOf(id).reversed().stream()
                .filter(OrgUnitState::legalEntity)
                .findFirst()
                .ifPresent(entity -> result.put(id, entity.unit().id())));
        return result;
    }

    @Override
    public List<OrgUnit> unitsWithOwnTime() {
        return units.values().stream().filter(unit -> unit.timeZone() != null || unit.dayStart() != null).toList();
    }

    /** How often the units above a unit were read. */
    int lineReads;

    @Override
    public List<OrgUnitId> lineOn(HierarchyId hierarchyId, OrgUnitId id, LocalDate date) {
        lineReads++;
        return lineOf(hierarchyId, id, date);
    }

    /** How often the units above some units were read together. */
    int linesReads;

    @Override
    public Map<OrgUnitId, List<OrgUnitId>> linesOn(HierarchyId hierarchyId, Collection<OrgUnitId> ids, LocalDate date) {
        linesReads++;
        Map<OrgUnitId, List<OrgUnitId>> lines = new HashMap<>();
        ids.forEach(id -> {
            List<OrgUnitId> line = lineOf(hierarchyId, id, date);
            if (!line.isEmpty()) {
                lines.put(id, line);
            }
        });
        return lines;
    }

    private List<OrgUnitId> lineOf(HierarchyId hierarchyId, OrgUnitId id, LocalDate date) {
        List<OrgUnitId> line = new ArrayList<>();
        for (OrgUnitId next = units.containsKey(id) ? id : null; next != null && !line.contains(next);) {
            line.add(next);
            OrgUnitId child = next;
            next = links.stream()
                    .filter(l -> l.hierarchyId().equals(hierarchyId) && l.childId().equals(child)
                            && l.period().containsDate(date))
                    .map(OrgUnitLink::parentId)
                    .findFirst()
                    .orElse(null);
        }
        return line;
    }

    private static List<PlacedOrgUnit> toPlaced(List<OrgUnitState> states, int first, int max) {
        return states.stream().skip(first).limit(max)
                .map(state -> new PlacedOrgUnit(state.unit(), state.version(), state.parentId()))
                .toList();
    }

    @Override
    public List<OrgUnit> allUnits() {
        return List.copyOf(units.values());
    }

    @Override
    public List<OrgUnitVersion> versionsOn(LocalDate date) {
        return versions.stream().filter(v -> v.period().containsDate(date)).toList();
    }

    @Override
    public List<OrgUnitLink> linksOn(HierarchyId hierarchyId, LocalDate date) {
        return links.stream()
                .filter(l -> l.hierarchyId().equals(hierarchyId) && l.period().containsDate(date))
                .toList();
    }

    @Override
    public void insertUnit(OrgUnit unit) {
        units.put(unit.id(), unit);
    }

    @Override
    public void insertUnits(List<OrgUnit> list) {
        list.forEach(this::insertUnit);
    }

    @Override
    public List<OrgUnitVersion> versionsOf(OrgUnitId orgUnitId) {
        oneReads++;
        return storedVersions(orgUnitId);
    }

    private List<OrgUnitVersion> storedVersions(OrgUnitId orgUnitId) {
        return versions.stream()
                .filter(v -> v.orgUnitId().equals(orgUnitId))
                .sorted(Comparator.comparing(v -> v.period().from()))
                .toList();
    }

    @Override
    public void insertVersion(OrgUnitVersion version) {
        versions.add(version);
    }

    @Override
    public void updateVersion(OrgUnitVersion version) {
        versions.replaceAll(v -> v.id().equals(version.id()) ? version : v);
    }

    @Override
    public List<OrgUnitLink> parentLinks(HierarchyId hierarchyId, OrgUnitId childId) {
        oneReads++;
        return parentsOf(hierarchyId, childId);
    }

    private List<OrgUnitLink> parentsOf(HierarchyId hierarchyId, OrgUnitId childId) {
        return links.stream()
                .filter(l -> l.hierarchyId().equals(hierarchyId) && l.childId().equals(childId))
                .sorted(Comparator.comparing(l -> l.period().from()))
                .toList();
    }

    @Override
    public List<OrgUnitLink> childLinks(HierarchyId hierarchyId, OrgUnitId parentId) {
        return links.stream()
                .filter(l -> l.hierarchyId().equals(hierarchyId) && parentId.equals(l.parentId()))
                .sorted(Comparator.comparing(l -> l.period().from()))
                .toList();
    }

    @Override
    public List<OrgUnitLink> parentLinks(OrgUnitId childId) {
        return links.stream()
                .filter(l -> l.childId().equals(childId))
                .sorted(Comparator.comparing(l -> l.period().from()))
                .toList();
    }

    @Override
    public long childrenHoldingFrom(OrgUnitId parentId, LocalDate date) {
        return links.stream()
                .filter(l -> l.parentId().equals(parentId) && l.period().endsAfter(date))
                .map(OrgUnitLink::childId)
                .distinct()
                .count();
    }

    @Override
    public void insertLink(OrgUnitLink link) {
        links.add(link);
    }

    @Override
    public void updateLink(OrgUnitLink link) {
        links.replaceAll(l -> l.id().equals(link.id()) ? link : l);
    }

    @Override
    public void deleteLink(OrgUnitLinkId id) {
        links.removeIf(l -> l.id().equals(id));
    }

    @Override
    public void insertSuccession(OrgUnitSuccession succession) {
        if (successions.stream().anyMatch(other -> other.predecessorId().equals(succession.predecessorId())
                && other.successorId().equals(succession.successorId()))) {
            throw new IllegalStateException("stored twice: " + succession);
        }
        successions.add(succession);
    }

    @Override
    public List<OrgUnitSuccession> successionsOf(OrgUnitId orgUnitId) {
        return successions.stream()
                .filter(s -> s.predecessorId().equals(orgUnitId) || s.successorId().equals(orgUnitId))
                .sorted(Comparator.comparing(OrgUnitSuccession::effectiveDate)
                        .thenComparing(succession -> succession.predecessorId().value())
                        .thenComparing(succession -> succession.successorId().value()))
                .toList();
    }
}
