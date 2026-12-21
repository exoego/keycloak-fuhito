package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;

import net.exoego.keycloak.fuhito.domain.EndReasonCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.StaffNumber;

/**
 * The values of a request to move a person to another employer. They are not checked yet.
 *
 * @param employerId the ID of the org unit that employs the person from the date
 * @param validFrom the first date at the new employer
 * @param staffNumber the number that the new employer gives to the person, or null
 * @param endReason the code of the end reason of the old period of service, or null
 */
public record TransferRequest(OrgUnitId employerId, LocalDate validFrom, StaffNumber staffNumber,
        EndReasonCode endReason) {
}
