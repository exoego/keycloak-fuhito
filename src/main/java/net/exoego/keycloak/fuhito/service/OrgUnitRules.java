package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersionId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * The rules that the org units of one realm keep. A unit has one code on a date that no other unit has, its parent
 * exists as long as the link to it, no unit is above itself, and the nature of its unit type allows its place in the
 * default hierarchy.
 */
final class OrgUnitRules {

    private final OrgUnitStore store;
    private final Items items;
    private final AttributeRules attributeRules;

    OrgUnitRules(OrgUnitStore store, Items items, AttributeRules attributeRules) {
        this.store = store;
        this.items = items;
        this.attributeRules = attributeRules;
    }

    OrgUnit requireUnit(OrgUnitId id) {
        return store.findUnit(id)
                .orElseThrow(() -> FuhitoException.notFound("org_unit.not_found", Map.of("id", id)));
    }

    OrgUnitVersion versionOn(OrgUnitId id, LocalDate date) {
        return store.versionsOf(id).stream()
                .filter(v -> v.period().containsDate(date))
                .findFirst()
                .orElseThrow(() -> FuhitoException.notFound("org_unit.not_valid_on",
                        Map.of("id", id, "date", date.toString())));
    }

    // A version may keep a work location or a cost center that was deactivated after the unit got it.
    OrgUnitVersion buildVersion(OrgUnitVersionId versionId, OrgUnitId unitId, ValidPeriod period, OrgUnitChange details,
            RefItem unitType, OrgUnitVersion current) {
        return new OrgUnitVersion(versionId, unitId, period,
                Checks.optionalCode("code", details.code()),
                Localized.checkedValues(details.primaryLanguage(), details.names(),
                        (field, name) -> name.checkedAt(field)),
                unitType == null ? null : unitType.id(),
                idOf(RefKind.WORK_LOCATION, details.workLocation(), current == null ? null : current.workLocationId()),
                idOf(RefKind.COST_CENTER, details.costCenter(), current == null ? null : current.costCenterId()),
                details.displayOrder() == null ? 0 : details.displayOrder(),
                attributeRules.checkAttributes(AttributeDefinition.Target.ORG_UNIT, details.attributes()));
    }

    private RefItemId idOf(RefKind kind, String code, RefItemId currentId) {
        if (code == null) {
            return null;
        }
        return items.byCode().apply(kind, code)
                .filter(item -> item.active() || item.id().equals(currentId))
                .map(RefItem::id)
                .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                        Map.of("kind", kind.name(), "code", code)));
    }

    // A unit may keep a unit type that was deactivated after the unit got it.
    RefItem unitTypeForChange(String code, OrgUnitVersion current) {
        return items.byCode().apply(RefKind.UNIT_TYPE, code)
                .filter(item -> item.active() || item.id().equals(current.unitTypeId()))
                .orElseThrow(() -> FuhitoException.invalidValue("org_unit.unit_type_unknown",
                        Map.of("unitType", code)));
    }

    RefItem activeUnitType(String code) {
        return items.byCode().apply(RefKind.UNIT_TYPE, code)
                .filter(RefItem::active)
                .orElseThrow(() -> FuhitoException.invalidValue("org_unit.unit_type_unknown",
                        Map.of("unitType", code)));
    }

    void requireFreeCode(String code, OrgUnitId unitId, ValidPeriod period) {
        if (code != null) {
            requireFreeCode(store.versionsWithCodes(List.of(code)), code, unitId, period);
        }
    }

    // No two org units have the same code on the same date. One unit keeps its code over many periods.
    static void requireFreeCode(List<OrgUnitVersion> holders, String code, OrgUnitId unitId,
            ValidPeriod period) {
        if (holders.stream().anyMatch(v -> !v.orgUnitId().equals(unitId) && v.period().overlapsPeriod(period))) {
            throw FuhitoException.dataConflict("org_unit.code_taken", Map.of("code", code));
        }
    }

    /**
     * Whether a unit is a lateral unit or a rollup unit in a period of its details.
     *
     * @param period the period of the details
     * @param lateral true for a lateral unit
     * @param rollup true for a rollup unit
     */
    record Nature(ValidPeriod period, boolean lateral, boolean rollup) {

        static Nature ofUnitType(ValidPeriod period, RefItem unitType) {
            return new Nature(period, unitType != null && unitType.lateral(), unitType != null && unitType.rollup());
        }
    }

    List<Nature> naturesOf(OrgUnitId unitId) {
        return naturesOf(store.versionsOf(unitId));
    }

    List<Nature> naturesOf(List<OrgUnitVersion> versions) {
        return versions.stream()
                .map(v -> Nature.ofUnitType(v.period(), v.unitTypeId() == null ? null
                        : items.byId().apply(v.unitTypeId()).orElse(null)))
                .toList();
    }

    /**
     * Requires that a link of the default hierarchy joins no rollup unit on any date, and that the parent of a line
     * unit there is a line unit on every date. A lateral unit may be anywhere.
     *
     * @param childId the ID of the child
     * @param child the natures of the child
     * @param parentId the ID of the parent
     * @param parent the natures of the parent
     * @param link the period of the link
     * @throws FuhitoException when the link breaks the rule on a date
     */
    static void requireDefaultLink(OrgUnitId childId, List<Nature> child, OrgUnitId parentId, List<Nature> parent,
            ValidPeriod link) {
        for (Nature below : child) {
            for (Nature above : parent) {
                Optional<ValidPeriod> both = link.sharedPeriod(below.period())
                        .flatMap(period -> period.sharedPeriod(above.period()));
                if (both.isEmpty()) {
                    continue;
                }
                Map<String, Object> params = Map.of("id", childId, "parentId", parentId,
                        "date", both.get().from().toString());
                if (below.rollup()) {
                    throw FuhitoException.dataConflict("org_unit.rollup_has_parent", params);
                }
                if (above.rollup()) {
                    throw FuhitoException.dataConflict("org_unit.rollup_has_child", params);
                }
                if (!below.lateral() && above.lateral()) {
                    throw FuhitoException.dataConflict("org_unit.line_below_lateral", params);
                }
            }
        }
    }

    void requireParentCovers(OrgUnitId parentId, ValidPeriod period) {
        requireParentCovers(parentId, lifeOf(store.versionsOf(parentId)), period);
    }

    // Versions of one unit have no gaps.
    static Optional<ValidPeriod> lifeOf(List<OrgUnitVersion> versions) {
        return versions.isEmpty() ? Optional.empty()
                : Optional.of(new ValidPeriod(versions.getFirst().period().from(), versions.getLast().period().to()));
    }

    /**
     * Requires that a parent exists on every date of a link to it.
     *
     * @param parentId the ID of the parent
     * @param parentLife the life of the parent, or empty when the realm has no such unit
     * @param period the period of the link
     * @throws FuhitoException when the parent does not exist on a date of the link
     */
    static void requireParentCovers(OrgUnitId parentId, Optional<ValidPeriod> parentLife, ValidPeriod period) {
        ValidPeriod life = parentLife.orElseThrow(
                () -> FuhitoException.invalidValue("org_unit.parent_unknown", Map.of("parentId", parentId)));
        if (!life.enclosesPeriod(period)) {
            throw FuhitoException.dataConflict("org_unit.parent_not_valid",
                    Map.of("parentId", parentId, "validFrom", period.from().toString()));
        }
    }

    void requireLaterThanPredecessors(OrgUnitId id, ValidPeriod life) {
        store.successionsOf(id).stream()
                .filter(link -> link.successorId().equals(id))
                .forEach(link -> requireFollows(id, life, link.effectiveDate()));
    }

    /**
     * Requires that a unit that follows others exists on the date of a succession.
     *
     * @param id the ID of the unit that follows
     * @param life the life of the unit
     * @param date the date of the succession
     * @throws FuhitoException when the unit does not exist on the date
     */
    static void requireFollows(OrgUnitId id, ValidPeriod life, LocalDate date) {
        if (!life.containsDate(date)) {
            throw FuhitoException.dataConflict("org_unit.follows_others", Map.of("id", id, "date", date.toString()));
        }
    }

    // A merger or a split names the date of the end. The end stays where the successions put it.
    void requireNoSuccessors(OrgUnitId id) {
        if (store.successionsOf(id).stream().anyMatch(succession -> succession.predecessorId().equals(id))) {
            throw FuhitoException.dataConflict("org_unit.has_successors", Map.of("id", id));
        }
    }

    /**
     * Requires that a parent link puts no unit below itself. It walks up from the parent on every date of the link.
     * Meeting the child means a cycle. A walk that meets a unit of its path again found a cycle above the child,
     * which the links of that cycle report.
     *
     * @param parentLinks gives the parent links of a unit in the hierarchy of the link
     * @param movedId the ID of the child
     * @param ancestorId the ID of the parent, or of a unit above it
     * @param period the dates of the link that the walk is on
     * @param path the units of the walk so far
     * @throws FuhitoException when the child is above itself on a date
     */
    static void requireNoCycle(Function<OrgUnitId, List<OrgUnitLink>> parentLinks, OrgUnitId movedId,
            OrgUnitId ancestorId, ValidPeriod period, Set<OrgUnitId> path) {
        if (ancestorId.equals(movedId)) {
            throw FuhitoException.dataConflict("org_unit.cycle", Map.of("id", movedId));
        }
        if (!path.add(ancestorId)) {
            return;
        }
        for (OrgUnitLink link : parentLinks.apply(ancestorId)) {
            link.period().sharedPeriod(period)
                    .ifPresent(shared -> requireNoCycle(parentLinks, movedId, link.parentId(), shared, path));
        }
        path.remove(ancestorId);
    }

    static String newId() {
        return UUID.randomUUID().toString();
    }

    // The reference items that the checks of org units read.
    record Items(Function<RefItemId, Optional<RefItem>> byId,
            BiFunction<RefKind, String, Optional<RefItem>> byCode) {

        static Items ofStore(RefItemStore store) {
            return new Items(store::findById, store::findByCode);
        }

        Items rememberingReads() {
            Map<RefItemId, Optional<RefItem>> ids = new HashMap<>();
            Map<List<String>, Optional<RefItem>> codes = new HashMap<>();
            return new Items(id -> ids.computeIfAbsent(id, byId),
                    (kind, code) -> codes.computeIfAbsent(List.of(kind.name(), code), key -> byCode.apply(kind, code)));
        }
    }
}
