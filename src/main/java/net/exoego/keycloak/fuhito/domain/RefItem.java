package net.exoego.keycloak.fuhito.domain;

import java.time.LocalDate;
import java.util.Map;

/**
 * One entry of a list that a realm defines, for example one unit type.
 *
 * @param id the ID
 * @param kind the name of a fixed kind, or the code of a kind that the realm added
 * @param code the code, which is unique in the realm for the kind and never changes
 * @param names the names on the date of the read, by language tag
 * @param displayOrder the position in lists, lowest first
 * @param attributes free values that the realm defines
 * @param active false when the item must not be used for new data
 * @param actingHead true for an assignment kind whose heads stand in for an absent head
 * @param unitCategory the category of the org units of a unit type, or null for an item of another kind
 * @param version the number that each write of the item counts up. A new item has 1.
 * @param validFrom the first date of the names, or null when they hold from the start
 * @param validTo the first date after the names, or null when they have no end
 */
public record RefItem(RefItemId id, RefKindCode kind, AnyRefItemCode code, Localized<RefItemName> names,
        int displayOrder, Map<String, Object> attributes, boolean active, boolean actingHead,
        UnitCategory unitCategory, long version, LocalDate validFrom, LocalDate validTo) {

    /**
     * Returns the item with the names of a period.
     *
     * @param period the names and their dates
     * @return the item with those names
     */
    public RefItem withNames(RefItemPeriod period) {
        return new RefItem(id, kind, code, period.names(), displayOrder, attributes, active,
                actingHead, unitCategory, version, period.validFrom(), period.validTo());
    }

    /**
     * Makes a new, active item of a fixed kind with no mark, no free value, and the position 0. The org units of a
     * unit type are ordinary ones.
     *
     * @param id the ID
     * @param kind the kind
     * @param code the code
     * @param names the names by language tag
     * @return the item
     */
    public static RefItem ofKind(RefItemId id, RefKind kind, AnyRefItemCode code, Localized<RefItemName> names) {
        return new RefItem(id, kind.kindCode(), code, names, 0, Map.of(), true, false,
                kind == RefKind.UNIT_TYPE ? UnitCategory.ORDINARY_UNIT : null, 1, null, null);
    }

    public RefItem withDisplayOrder(int value) {
        return new RefItem(id, kind, code, names, value, attributes, active, actingHead, unitCategory, version,
                validFrom, validTo);
    }

    public RefItem withActive(boolean value) {
        return new RefItem(id, kind, code, names, displayOrder, attributes, value, actingHead, unitCategory, version,
                validFrom, validTo);
    }
}
