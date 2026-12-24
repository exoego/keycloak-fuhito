package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;

import net.exoego.keycloak.fuhito.domain.SourceSystem;

/**
 * What every list of one import shares.
 *
 * @param externalIds the IDs that systems have for the resources of the realm
 * @param effectiveDate the date from which the rows hold
 * @param defaultSource the system of a row that names none
 * @param report the report of the import
 * @param rowDone runs after each row
 */
record ImportRun(ExternalIdService externalIds, LocalDate effectiveDate, SourceSystem defaultSource,
        ImportReport report, Runnable rowDone) {
}
