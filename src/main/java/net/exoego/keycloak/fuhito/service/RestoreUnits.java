package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.service.OrgUnitRules.Nature;

import static net.exoego.keycloak.fuhito.service.RestoreRules.brokenRule;
import static net.exoego.keycloak.fuhito.service.RestoreRules.checkRule;
import static net.exoego.keycloak.fuhito.service.RestoreRules.dateOutside;
import static net.exoego.keycloak.fuhito.service.RestoreRules.orEmpty;
import static net.exoego.keycloak.fuhito.service.RestoreRules.requireNoGaps;

/**
 * The org units of an export, read once, and the rules between their rows: the versions of a unit, its parents, and
 * the units that follow it. Each rule is the one that the writes of org units use.
 */
final class RestoreUnits {

    private final List<RealmExport.Unit> units;
    private final Map<RefItemId, RealmExport.Item> items = new HashMap<>();
    private final Map<OrgUnitId, List<RealmExport.Version>> versions = new HashMap<>();
    private final Map<OrgUnitId, List<Nature>> natures = new HashMap<>();
    private final Map<String, Map<String, List<OrgUnitLink>>> links = new HashMap<>();

    RestoreUnits(RealmExport document) {
        units = orEmpty(document.orgUnits());
        orEmpty(document.refItems()).forEach(item -> items.put(item.id(), item));
        for (RealmExport.Unit unit : units) {
            List<RealmExport.Version> sorted = new ArrayList<>(orEmpty(unit.versions()));
            sorted.sort(Comparator.comparing(RealmExport.Version::validFrom));
            versions.put(unit.id(), sorted);
            for (RealmExport.Parent parent : orEmpty(unit.parents())) {
                links.computeIfAbsent(parent.hierarchy(), code -> new HashMap<>())
                        .computeIfAbsent(unit.id().value(), id -> new ArrayList<>())
                        // The cycle check reads only the parent and the dates of a link.
                        .add(new OrgUnitLink(parent.id().value(), null, unit.id().value(),
                                parent.parentId().value(), new ValidPeriod(parent.validFrom(), parent.validTo())));
            }
        }
    }

    /**
     * Returns the life of a unit, from the start of its first version to the end of its last, as a write takes it.
     *
     * @param unitId the ID of the unit
     * @return the life
     */
    ValidPeriod lifeOf(OrgUnitId unitId) {
        List<RealmExport.Version> sorted = versions.get(unitId);
        return new ValidPeriod(sorted.getFirst().validFrom(), sorted.getLast().validTo());
    }

    /**
     * Returns the version of a unit on a date.
     *
     * @param unitId the ID of the unit
     * @param date the date
     * @return the version, or empty when the unit does not exist on the date
     */
    Optional<RealmExport.Version> versionOn(OrgUnitId unitId, LocalDate date) {
        return versions.get(unitId).stream().filter(v -> new ValidPeriod(v.validFrom(), v.validTo()).containsDate(date))
                .findFirst();
    }

    /**
     * Tells whether a unit type is marked as a legal entity.
     *
     * @param unitTypeId the ID of the unit type, or null
     * @return true when it is
     */
    boolean legalEntity(RefItemId unitTypeId) {
        return unitTypeId != null && items.get(unitTypeId).legalEntity();
    }

    /**
     * Requires that every unit has versions with no gaps, that each parent link keeps the rules of the tree, and that
     * a unit that others follow ends on the date of the succession.
     */
    void checkUnits() {
        for (RealmExport.Unit unit : units) {
            List<RealmExport.Version> sorted = versions.get(unit.id());
            if (sorted.isEmpty()) {
                throw brokenRule("org-units", unit.id(), "versions", null);
            }
            requireNoGaps("org-unit-versions", sorted, RealmExport.Version::id,
                    v -> new ValidPeriod(v.validFrom(), v.validTo()));
        }
        units.forEach(this::requireParents);
        units.forEach(this::requireSuccessors);
    }

    // A link lies inside the life of its unit. The other rules come in the order of a move.
    private void requireParents(RealmExport.Unit unit) {
        ValidPeriod life = lifeOf(unit.id());
        for (RealmExport.Parent parent : orEmpty(unit.parents())) {
            ValidPeriod link = new ValidPeriod(parent.validFrom(), parent.validTo());
            if (!life.enclosesPeriod(link)) {
                throw brokenRule("org-unit-parents", parent.id(), dateOutside(link, life), null);
            }
            ValidPeriod parentLife = lifeOf(parent.parentId());
            checkRule("org-unit-parents", parent.id(), dateOutside(link, parentLife),
                    () -> OrgUnitRules.requireParentCovers(parent.parentId().value(), Optional.of(parentLife), link));
            Map<String, List<OrgUnitLink>> ofHierarchy = links.get(parent.hierarchy());
            checkRule("org-unit-parents", parent.id(), "parentId", () -> OrgUnitRules.requireNoCycle(
                    id -> ofHierarchy.getOrDefault(id, List.of()), unit.id().value(), parent.parentId().value(), link,
                    new HashSet<>()));
            if (Hierarchy.DEFAULT_CODE.equals(parent.hierarchy())) {
                checkRule("org-unit-parents", parent.id(), "parentId", () -> OrgUnitRules.requireDefaultLink(
                        unit.id().value(), naturesOf(unit.id()), parent.parentId().value(),
                        naturesOf(parent.parentId()), link));
            }
        }
    }

    // A succession ends the unit on its date, and that end never moves. The unit that follows exists on the date.
    private void requireSuccessors(RealmExport.Unit unit) {
        ValidPeriod life = lifeOf(unit.id());
        for (RealmExport.Succession succession : orEmpty(unit.successors())) {
            LocalDate date = succession.effectiveDate();
            if (life.isOpenEnded()) {
                throw brokenRule("org-unit-versions", versions.get(unit.id()).getLast().id(), "validTo",
                        "org_unit.has_successors");
            }
            if (!life.to().equals(date)) {
                throw brokenRule("org-unit-successions", succession.id(), "effectiveDate", "org_unit.has_successors");
            }
            checkRule("org-unit-successions", succession.id(), "effectiveDate", () -> OrgUnitRules.requireFollows(
                    succession.successorId().value(), lifeOf(succession.successorId()), date));
        }
    }

    private List<Nature> naturesOf(OrgUnitId unitId) {
        return natures.computeIfAbsent(unitId, id -> versions.get(id).stream().map(v -> {
            RealmExport.Item type = v.unitTypeId() == null ? null : items.get(v.unitTypeId());
            return new Nature(new ValidPeriod(v.validFrom(), v.validTo()), type != null && type.lateral(),
                    type != null && type.rollup());
        }).toList());
    }
}
