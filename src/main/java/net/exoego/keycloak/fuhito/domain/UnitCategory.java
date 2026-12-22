package net.exoego.keycloak.fuhito.domain;

/**
 * What kind of unit an org unit is by the mark of its unit type. A unit type has one mark at most, so a unit is in one
 * category on a date.
 */
public enum UnitCategory {
    /** A unit whose unit type has no mark, or that has no unit type, such as a department. */
    ORDINARY_UNIT,
    /** A legal entity, such as a company. */
    LEGAL_ENTITY,
    /** A lateral unit, such as a committee. */
    LATERAL_UNIT,
    /** A rollup unit, such as a region. */
    ROLLUP_UNIT
}
