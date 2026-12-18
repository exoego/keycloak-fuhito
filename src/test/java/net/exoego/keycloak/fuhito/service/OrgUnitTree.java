package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * The org units of one realm in one hierarchy as they are on one date.
 */
final class OrgUnitTree {

    private static final Comparator<OrgUnitState> SIBLING_ORDER = Comparator
            .comparingInt((OrgUnitState s) -> s.version().displayOrder())
            .thenComparing(s -> s.version().names().primaryValue().phoneticName(),
                    Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(s -> s.version().names().primaryValue().name())
            .thenComparing(s -> s.unit().id().value());

    private final LocalDate date;
    private final Map<OrgUnitId, OrgUnitState> states = new HashMap<>();
    private final Map<OrgUnitId, List<OrgUnitState>> children = new HashMap<>();
    private final List<OrgUnitState> roots = new ArrayList<>();

    OrgUnitTree(OrgUnitStore store, RefItemStore refItems, LocalDate date) {
        this(store, refItems, date, store.defaultHierarchyId());
    }

    OrgUnitTree(OrgUnitStore store, RefItemStore refItems, LocalDate date, HierarchyId hierarchyId) {
        this.date = date;
        Map<OrgUnitId, OrgUnit> units = store.allUnits().stream()
                .collect(Collectors.toMap(OrgUnit::id, Function.identity()));
        Map<RefItemId, RefItem> unitTypes = refItems.listByKind(RefKind.UNIT_TYPE, true).stream()
                .collect(Collectors.toMap(RefItem::id, Function.identity()));
        Map<OrgUnitId, OrgUnitId> parents = store.linksOn(hierarchyId, date).stream()
                .collect(Collectors.toMap(OrgUnitLink::childId, OrgUnitLink::parentId));
        store.versionsOn(date).forEach(version -> states.put(version.orgUnitId(), OrgUnitState.ofDefaultHierarchy(
                units.get(version.orgUnitId()), version, unitTypes.get(version.unitTypeId()),
                parents.get(version.orgUnitId()))));
        for (OrgUnitState state : states.values()) {
            if (state.parentId() == null) {
                roots.add(state);
            } else {
                children.computeIfAbsent(state.parentId(), id -> new ArrayList<>()).add(state);
            }
        }
        roots.sort(SIBLING_ORDER);
        children.values().forEach(list -> list.sort(SIBLING_ORDER));
    }

    boolean unitExists(OrgUnitId id) {
        return states.containsKey(id);
    }

    List<OrgUnitState> rootUnits() {
        return List.copyOf(roots);
    }

    /** The roots that have a child. */
    List<OrgUnitState> linkedRoots() {
        return roots.stream().filter(root -> children.containsKey(root.unit().id())).toList();
    }

    /** Every unit, each parent before its children. */
    List<OrgUnitState> allUnits() {
        List<OrgUnitState> result = new ArrayList<>();
        roots.forEach(root -> collectSubtree(root, result));
        return result;
    }

    List<OrgUnitState> childrenOf(OrgUnitId id) {
        requireUnit(id);
        return List.copyOf(children.getOrDefault(id, List.of()));
    }

    /** The unit and everything below it, each parent before its children. */
    List<OrgUnitState> subtreeOf(OrgUnitId id) {
        List<OrgUnitState> result = new ArrayList<>();
        collectSubtree(requireUnit(id), result);
        return result;
    }

    /** From the root down to the unit. */
    List<OrgUnitState> pathOf(OrgUnitId id) {
        List<OrgUnitState> result = new ArrayList<>();
        for (OrgUnitState state = requireUnit(id); state != null; state = states.get(state.parentId())) {
            result.add(0, state);
        }
        return result;
    }

    private void collectSubtree(OrgUnitState state, List<OrgUnitState> result) {
        result.add(state);
        children.getOrDefault(state.unit().id(), List.of()).forEach(child -> collectSubtree(child, result));
    }

    private OrgUnitState requireUnit(OrgUnitId id) {
        OrgUnitState state = states.get(id);
        if (state == null) {
            throw FuhitoException.notFound("org_unit.not_valid_on", Map.of("id", id, "date", date.toString()));
        }
        return state;
    }
}
