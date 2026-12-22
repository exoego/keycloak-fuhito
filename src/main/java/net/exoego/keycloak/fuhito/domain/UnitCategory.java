package net.exoego.keycloak.fuhito.domain;

/**
 * What kind of unit the org units of a unit type are. A unit is in the category of its unit type of the date.
 */
public enum UnitCategory {
    /** A unit of none of the other categories, such as a department. A unit with no unit type is one too. */
    ORDINARY_UNIT(false),
    /** A legal entity, such as a company. */
    LEGAL_ENTITY(false),
    /** A lateral unit outside the line organization, such as a committee. */
    LATERAL_UNIT(true),
    /** A rollup unit, such as a region, which gathers units in another hierarchy and is not in the default one. */
    ROLLUP_UNIT(true);

    private final boolean placesUnits;

    UnitCategory(boolean placesUnits) {
        this.placesUnits = placesUnits;
    }

    /**
     * Gives the category of the units of a unit type.
     *
     * @param unitType the unit type, or null for a unit with none
     * @return the category
     */
    public static UnitCategory ofUnitType(RefItem unitType) {
        return unitType == null ? ORDINARY_UNIT : unitType.unitCategory();
    }

    /**
     * Tells whether the category has a rule on where a unit is in the default hierarchy. A unit type that org units
     * have cannot get or lose such a category.
     *
     * @return true for a lateral unit and a rollup unit
     */
    public boolean placesUnits() {
        return placesUnits;
    }
}
