package net.exoego.keycloak.fuhito.domain;

import java.time.LocalDate;

/**
 * The fact that something about a resource starts, changes, or ends on a date.
 * It comes from the valid periods of the stored rows, not from the day of a write.
 *
 * @param date the date that a period of the resource starts or ends on
 * @param kind the kind of the resource
 * @param resourceId the ID of the resource
 */
public record EffectiveChange(LocalDate date, DatedResource kind, String resourceId) {

    /**
     * The kinds of resources with valid periods.
     */
    public enum DatedResource {
        /** The details of an org unit, or its parent. */
        ORG_UNIT,
        /** A period of service, or its terms. */
        PERIOD_OF_SERVICE,
        /** An assignment. */
        ASSIGNMENT,
        /** A reporting line. */
        REPORTING_LINE,
        /** A qualification. */
        QUALIFICATION,
        /** A role over an org unit. */
        UNIT_ROLE,
        /** The names of a reference item. */
        REF_ITEM,
        /** The names of a person. */
        PERSON
    }
}
