package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;

/** The values of an import row of a reporting line that a test gives by name. */
record ImportReportingLineRowBuilder(
        ReportingLineId id,
        String externalId,
        String assignmentExternalId,
        AssignmentId assignmentId,
        String managerPersonExternalId,
        String managerUsername,
        String kind,
        LocalDate validFrom,
        LocalDate validTo) {

    ImportReportingLineRowBuilder withId(ReportingLineId value) {
        return new ImportReportingLineRowBuilder(value, externalId, assignmentExternalId, assignmentId,
                managerPersonExternalId, managerUsername, kind, validFrom, validTo);
    }

    ImportReportingLineRowBuilder withExternalId(String value) {
        return new ImportReportingLineRowBuilder(id, value, assignmentExternalId, assignmentId, managerPersonExternalId,
                managerUsername, kind, validFrom, validTo);
    }

    ImportReportingLineRowBuilder withAssignmentExternalId(String value) {
        return new ImportReportingLineRowBuilder(id, externalId, value, assignmentId, managerPersonExternalId,
                managerUsername, kind, validFrom, validTo);
    }

    ImportReportingLineRowBuilder withAssignmentId(AssignmentId value) {
        return new ImportReportingLineRowBuilder(id, externalId, assignmentExternalId, value, managerPersonExternalId,
                managerUsername, kind, validFrom, validTo);
    }

    ImportReportingLineRowBuilder withManagerPersonExternalId(String value) {
        return new ImportReportingLineRowBuilder(id, externalId, assignmentExternalId, assignmentId, value,
                managerUsername, kind, validFrom, validTo);
    }

    ImportReportingLineRowBuilder withManagerUsername(String value) {
        return new ImportReportingLineRowBuilder(id, externalId, assignmentExternalId, assignmentId,
                managerPersonExternalId, value, kind, validFrom, validTo);
    }

    ImportReportingLineRowBuilder withKind(String value) {
        return new ImportReportingLineRowBuilder(id, externalId, assignmentExternalId, assignmentId,
                managerPersonExternalId, managerUsername, value, validFrom, validTo);
    }

    ImportReportingLineRowBuilder withValidFrom(LocalDate value) {
        return new ImportReportingLineRowBuilder(id, externalId, assignmentExternalId, assignmentId,
                managerPersonExternalId, managerUsername, kind, value, validTo);
    }

    ImportReportingLineRowBuilder withValidTo(LocalDate value) {
        return new ImportReportingLineRowBuilder(id, externalId, assignmentExternalId, assignmentId,
                managerPersonExternalId, managerUsername, kind, validFrom, value);
    }

    ImportReportingLineRow toRow() {
        return new ImportReportingLineRow(id, null, externalId, assignmentExternalId, assignmentId,
                managerPersonExternalId, null, managerUsername, kind, validFrom, validTo, Set.of());
    }
}
