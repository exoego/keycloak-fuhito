package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.List;

/** The values of an import document that a test gives by name. */
record ImportDocumentBuilder(
        LocalDate effectiveDate,
        boolean dryRun,
        String source,
        List<ImportRefItemRow> refItems,
        List<ImportOrgUnitRow> orgUnits,
        List<ImportPeriodOfServiceRow> periodsOfService,
        List<ImportAssignmentRow> assignments,
        List<ImportPersonRow> people) {

    ImportDocumentBuilder withDryRun(boolean value) {
        return new ImportDocumentBuilder(effectiveDate, value, source, refItems, orgUnits, periodsOfService,
                assignments, people);
    }

    ImportDocumentBuilder withSource(String value) {
        return new ImportDocumentBuilder(effectiveDate, dryRun, value, refItems, orgUnits, periodsOfService,
                assignments, people);
    }

    ImportDocumentBuilder withRefItems(List<ImportRefItemRow> value) {
        return new ImportDocumentBuilder(effectiveDate, dryRun, source, value, orgUnits, periodsOfService, assignments,
                people);
    }

    ImportDocumentBuilder withOrgUnits(List<ImportOrgUnitRow> value) {
        return new ImportDocumentBuilder(effectiveDate, dryRun, source, refItems, value, periodsOfService, assignments,
                people);
    }

    ImportDocumentBuilder withPeriodsOfService(List<ImportPeriodOfServiceRow> value) {
        return new ImportDocumentBuilder(effectiveDate, dryRun, source, refItems, orgUnits, value, assignments, people);
    }

    ImportDocumentBuilder withAssignments(List<ImportAssignmentRow> value) {
        return new ImportDocumentBuilder(effectiveDate, dryRun, source, refItems, orgUnits, periodsOfService, value,
                people);
    }

    ImportDocumentBuilder withPeople(List<ImportPersonRow> value) {
        return new ImportDocumentBuilder(effectiveDate, dryRun, source, refItems, orgUnits, periodsOfService,
                assignments, value);
    }

    ImportDocument toDocument() {
        return new ImportDocument(effectiveDate, dryRun, source, refItems, orgUnits, periodsOfService, assignments,
                people, null, null, null, null, null, null, null, null, null);
    }
}
