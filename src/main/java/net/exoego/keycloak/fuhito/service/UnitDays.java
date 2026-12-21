package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;

/**
 * Decides today for the realm and for each org unit, from the settings of the realm and of the org units.
 */
public class UnitDays implements Today {

    private final OrgUnitStore store;
    private final BusinessDay.Rule realmRule;
    private final Clock base;

    // Only the units that set a time of their own. Most realms have none, and then nothing else is read.
    private Map<OrgUnitId, OrgUnit> ownTime;
    private final Map<OrgUnitId, LocalDate> cache = new HashMap<>();
    private HierarchyId hierarchyId;

    /**
     * Creates the rule for one request.
     *
     * @param store the storage of org units of the realm
     * @param realmRule the time zone and the day start of the realm
     * @param base the clock that gives the real time
     */
    public UnitDays(OrgUnitStore store, BusinessDay.Rule realmRule, Clock base) {
        this.store = store;
        this.realmRule = realmRule;
        this.base = base;
    }

    @Override
    public LocalDate ofRealm() {
        return LocalDate.now(realmRule.dateClock(base));
    }

    @Override
    public LocalDate ofUnit(OrgUnitId orgUnitId) {
        if (ownTime().isEmpty()) {
            return ofRealm();
        }
        return cache.computeIfAbsent(orgUnitId, this::resolveDate);
    }

    // The lines of the units that are not known yet come with one read.
    @Override
    public Map<OrgUnitId, LocalDate> ofUnits(Collection<OrgUnitId> orgUnitIds) {
        Map<OrgUnitId, LocalDate> dates = new HashMap<>();
        if (ownTime().isEmpty()) {
            orgUnitIds.forEach(id -> dates.put(id, ofRealm()));
            return dates;
        }
        List<OrgUnitId> unknown = orgUnitIds.stream().distinct().filter(id -> !cache.containsKey(id)).toList();
        if (!unknown.isEmpty()) {
            Map<OrgUnitId, List<OrgUnitId>> lines = store.treeStore().linesOn(hierarchyId(), unknown, ofRealm());
            unknown.forEach(id -> cache.put(id, dateOf(lines.getOrDefault(id, List.of()))));
        }
        orgUnitIds.forEach(id -> dates.put(id, cache.get(id)));
        return dates;
    }

    @Override
    public Set<LocalDate> datesEverywhere() {
        Set<LocalDate> dates = new LinkedHashSet<>();
        dates.add(ofRealm());
        ownTime().keySet().forEach(id -> dates.add(ofUnit(id)));
        return dates;
    }

    private Map<OrgUnitId, OrgUnit> ownTime() {
        if (ownTime == null) {
            ownTime = new HashMap<>();
            store.unitsWithOwnTime().forEach(unit -> ownTime.put(unit.id(), unit));
        }
        return ownTime;
    }

    private LocalDate resolveDate(OrgUnitId orgUnitId) {
        return dateOf(store.treeStore().lineOn(hierarchyId(), orgUnitId, ofRealm()));
    }

    private LocalDate dateOf(List<OrgUnitId> line) {
        return LocalDate.now(ruleOf(line).dateClock(base));
    }

    private HierarchyId hierarchyId() {
        if (hierarchyId == null) {
            hierarchyId = store.defaultHierarchyId();
        }
        return hierarchyId;
    }

    // The tree can change on a date, and the date depends on the tree. The tree of the date of the realm is
    // used to find the units above.
    // The nearest time zone and the nearest day start are looked up one by one, so a unit can set only one.
    private BusinessDay.Rule ruleOf(List<OrgUnitId> line) {
        ZoneId timeZone = null;
        String dayStart = null;
        for (OrgUnitId id : line) {
            OrgUnit unit = ownTime.get(id);
            if (unit == null) {
                continue;
            }
            if (timeZone == null) {
                timeZone = unit.timeZone();
            }
            if (dayStart == null) {
                dayStart = unit.dayStart();
            }
        }
        return realmRule.withUnitSettings(timeZone, dayStart);
    }
}
