package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.CostCenterCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.UnitDefaults;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.domain.WorkLocationCode;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * Gives org units and assignments the codes of their work location and cost center, and of the ones that apply to
 * them.
 */
final class UnitPlaces {

    private UnitPlaces() {
    }

    /**
     * Gives each unit its values on a date, with one read for all of them.
     *
     * @param states the units on the date
     * @param store the storage of org units of the realm
     * @param refItems the storage of reference items of the realm
     * @param date the date
     * @return the units with their values, in the same order
     */
    static List<OrgUnitState> withPlacesOn(List<OrgUnitState> states, OrgUnitStore store, RefItemStore refItems,
            LocalDate date) {
        if (states.isEmpty()) {
            return states;
        }
        Map<OrgUnitId, UnitDefaults> applying = store.treeStore().defaultsOn(
                states.stream().map(s -> s.unit().id()).toList(), date);
        CodeLookup codes = RefItemLookup.codeLookupOfKinds(refItems, Stream.concat(
                states.stream().flatMap(state -> Stream.of(state.version().workLocationId(),
                        state.version().costCenterId())),
                applying.values().stream().flatMap(unit -> Stream.of(unit.workLocationId(), unit.costCenterId()))));
        return states.stream().map(state -> {
            UnitDefaults effective = applying.getOrDefault(state.unit().id(), UnitDefaults.NONE);
            return state.withPlaces(new LocationAndCost(codes.codeOf(CodeKind.WORK_LOCATION,
                    state.version().workLocationId()),
                    codes.codeOf(CodeKind.COST_CENTER, state.version().costCenterId()),
                    codes.codeOf(CodeKind.WORK_LOCATION, effective.workLocationId()),
                    codes.codeOf(CodeKind.COST_CENTER, effective.costCenterId())));
        }).toList();
    }

    /**
     * Gives the work location and the cost center that apply to one unit on every date of a period. They change only
     * where the details or the parent of the unit or of a unit above change. So the unit is read on the first date
     * of the period and on each such date in it.
     *
     * @param store the storage of org units of the realm
     * @param id the ID of the unit, which exists on every date of the period
     * @param period the dates
     * @return the values by the date from which they apply, until the next date
     */
    static NavigableMap<LocalDate, UnitDefaults> applyingTo(OrgUnitStore store, OrgUnitId id, ValidPeriod period) {
        HierarchyId hierarchyId = store.defaultHierarchyId();
        Set<LocalDate> changes = new HashSet<>(List.of(period.from()));
        Deque<Map.Entry<OrgUnitId, ValidPeriod>> line = new ArrayDeque<>(List.of(Map.entry(id, period)));
        while (!line.isEmpty()) {
            Map.Entry<OrgUnitId, ValidPeriod> unit = line.pop();
            ValidPeriod dates = unit.getValue();
            store.versionsOf(unit.getKey()).stream()
                    .map(version -> version.period().from())
                    .filter(dates::containsDate)
                    .forEach(changes::add);
            for (OrgUnitLink link : store.parentLinks(hierarchyId, unit.getKey())) {
                link.period().sharedPeriod(dates).ifPresent(shared -> {
                    changes.add(shared.from());
                    Optional.ofNullable(shared.to()).filter(dates::containsDate).ifPresent(changes::add);
                    line.push(Map.entry(link.parentId(), shared));
                });
            }
        }
        NavigableMap<LocalDate, UnitDefaults> applying = new TreeMap<>();
        for (LocalDate date : changes) {
            applying.put(date, store.treeStore().defaultsOn(List.of(id), date).getOrDefault(id, UnitDefaults.NONE));
        }
        return applying;
    }

    /**
     * Gives the work location and the cost center that a unit takes from above on every date of a period. They are
     * the ones that apply to its parent in the default hierarchy, or none on a date with no parent.
     *
     * @param store the storage of org units of the realm
     * @param id the ID of the unit
     * @param period the dates
     * @return the values by the date from which they apply, until the next date
     */
    static NavigableMap<LocalDate, UnitDefaults> fromAbove(OrgUnitStore store, OrgUnitId id, ValidPeriod period) {
        NavigableMap<LocalDate, UnitDefaults> above = new TreeMap<>(Map.of(period.from(), UnitDefaults.NONE));
        for (OrgUnitLink link : store.parentLinks(store.defaultHierarchyId(), id)) {
            link.period().sharedPeriod(period).ifPresent(shared -> {
                if (shared.to() != null) {
                    above.putIfAbsent(shared.to(), UnitDefaults.NONE);
                }
                above.putAll(applyingTo(store, link.parentId(), shared));
            });
        }
        return above;
    }

    /**
     * Gives each row of assignments its values. The values that apply to a row are the ones on its date nearest to
     * the date of the row. There is one read for each such date, and one read of the codes.
     *
     * @param rows the rows
     * @param dateOf the date of each row
     * @param store the storage of org units of the realm
     * @param refItems the storage of reference items of the realm
     * @return the values of each row, in the same order
     */
    static List<LocationAndCost> ofRows(List<Assignment> rows, Function<Assignment, LocalDate> dateOf,
            OrgUnitStore store, RefItemStore refItems) {
        Map<LocalDate, Set<OrgUnitId>> unitsByDay = new HashMap<>();
        rows.forEach(row -> unitsByDay.computeIfAbsent(row.period().nearestDate(dateOf.apply(row)),
                day -> new HashSet<>()).add(row.orgUnitId()));
        Map<LocalDate, Map<OrgUnitId, UnitDefaults>> defaults = new HashMap<>();
        unitsByDay.forEach((day, ids) -> defaults.put(day, store.treeStore().defaultsOn(ids, day)));
        CodeLookup codes = RefItemLookup.codeLookupOfKinds(refItems, Stream.concat(
                rows.stream().flatMap(row -> Stream.of(row.workLocationId(), row.costCenterId())),
                defaults.values().stream().flatMap(units -> units.values().stream())
                        .flatMap(unit -> Stream.of(unit.workLocationId(), unit.costCenterId()))));
        return rows.stream().map(row -> {
            UnitDefaults unit = defaults.get(row.period().nearestDate(dateOf.apply(row)))
                    .getOrDefault(row.orgUnitId(), UnitDefaults.NONE);
            WorkLocationCode workLocation = codes.codeOf(CodeKind.WORK_LOCATION, row.workLocationId());
            CostCenterCode costCenter = codes.codeOf(CodeKind.COST_CENTER, row.costCenterId());
            return new LocationAndCost(workLocation, costCenter,
                    workLocation == null ? codes.codeOf(CodeKind.WORK_LOCATION, unit.workLocationId()) : workLocation,
                    costCenter == null ? codes.codeOf(CodeKind.COST_CENTER, unit.costCenterId()) : costCenter);
        }).toList();
    }

    /**
     * Gives a row of an assignment its own values only, for a read that does not need the ones that apply.
     *
     * @param row the row
     * @param codes the lookup of the codes of reference items
     * @return the values of the row
     */
    static LocationAndCost ownOfRow(Assignment row, CodeLookup codes) {
        return new LocationAndCost(codes.codeOf(CodeKind.WORK_LOCATION, row.workLocationId()),
                codes.codeOf(CodeKind.COST_CENTER, row.costCenterId()), null, null);
    }

    /**
     * Gives each unit the values of its own versions only, for a read of many dates.
     *
     * @param states the units
     * @param refItems the storage of reference items of the realm
     * @return the units with their own values, in the same order
     */
    static List<OrgUnitState> withOwnPlaces(List<OrgUnitState> states, RefItemStore refItems) {
        CodeLookup codes = RefItemLookup.codeLookupOfKinds(refItems, states.stream()
                .flatMap(state -> Stream.of(state.version().workLocationId(), state.version().costCenterId())));
        return states.stream().map(state -> state.withPlaces(new LocationAndCost(
                codes.codeOf(CodeKind.WORK_LOCATION, state.version().workLocationId()),
                codes.codeOf(CodeKind.COST_CENTER, state.version().costCenterId()), null,
                null))).toList();
    }
}
