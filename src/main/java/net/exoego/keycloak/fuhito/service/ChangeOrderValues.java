package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;

import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * The values of a request to create or replace a change order. They are not checked yet.
 *
 * @param number the number that the legal entity gives to the order, or null
 * @param kind a code for the kind of order, or null
 * @param title the title
 * @param note a longer text, or null
 * @param orderDate the date when the order was issued, or null
 * @param effectiveDate the date from which the changes are true
 * @param approverUserId the ID of the Keycloak user who approved the order, or null
 * @param requesterUserId the ID of the Keycloak user who asked for the order, or null
 * @param externalReference a reference to the order in another system, or null
 * @param orgUnitId the org unit that the order is for, or null when it is for the whole realm
 */
public record ChangeOrderValues(String number, String kind, String title, String note, LocalDate orderDate,
        LocalDate effectiveDate, UserId approverUserId, UserId requesterUserId, String externalReference,
        OrgUnitId orgUnitId) {
}
