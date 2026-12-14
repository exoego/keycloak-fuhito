package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ReportingLine.LineKind;
import net.exoego.keycloak.fuhito.service.ImportDocument.ReportingLineRow;
import net.exoego.keycloak.fuhito.service.ImportReport.Outcome;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * The reporting lines of one document. A row is matched by source and external ID, or by ID. The assignment, the
 * manager, the kind, and the start of a stored line do not change. A new solid line fails while the assignment has a
 * solid line on the same dates, as in {@code POST /reporting-lines}.
 */
final class ReportingLineImport {

    static final String REPORTING_LINES = "reportingLines";

    private record Line(ReportingLineRow row, String source, String assignmentId, String managerId, LineKind kind,
            Optional<ReportingLine> stored) {
    }

    private final ReportingLineService lines;
    private final ImportService.People people;
    private final ExternalIdService externalIds;
    private final LocalDate date;
    private final String defaultSource;
    private final ImportReport report;
    private final ImportMatch match;
    private final Runnable rowDone;

    ReportingLineImport(ReportingLineService lines, ImportService.People people, ExternalIdService externalIds,
            String effectiveDate, String defaultSource, ImportReport report, Runnable rowDone) {
        this.rowDone = rowDone;
        this.lines = lines;
        this.people = people;
        this.externalIds = externalIds;
        this.date = Checks.requiredDate("effectiveDate", effectiveDate);
        this.defaultSource = defaultSource;
        this.report = report;
        this.match = new ImportMatch(externalIds, ExternalId.ResourceKind.REPORTING_LINE);
    }

    void applyRows(List<ReportingLineRow> rows) {
        report.startList(REPORTING_LINES);
        // New lines go last, so that the row that ends a solid line can come before or after the row of the next one.
        Map<Integer, Line> added = new LinkedHashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            try {
                Line line = resolveLine(EmptyValues.checkedRow(rows.get(i)));
                if (line.stored().isEmpty()) {
                    added.put(i, line);
                } else {
                    report.countRow(REPORTING_LINES, changeStored(line.stored().get(), line.row()));
                }
            } catch (FuhitoException e) {
                report.addError(REPORTING_LINES, i, e);
            }
            rowDone.run();
        }
        for (Map.Entry<Integer, Line> entry : added.entrySet()) {
            try {
                report.countRow(REPORTING_LINES, addNew(entry.getValue()));
            } catch (FuhitoException e) {
                report.addError(REPORTING_LINES, entry.getKey(), e);
            }
            rowDone.run();
        }
    }

    private Line resolveLine(ReportingLineRow row) {
        String source = Checks.requiredCode("source", row.source() == null ? defaultSource : row.source());
        Optional<ReportingLine> stored = match.findStored(source, row.id(), row.externalId(),
                id -> lines.findReportingLine(id).isPresent()).flatMap(lines::findReportingLine);
        String assignmentId = assignmentId(row, source, stored);
        String managerId = managerId(row, source, stored);
        LineKind kind = Checks.optionalEnum("kind", LineKind.class, row.kind(),
                stored.filter(line -> !row.isNull("kind")).map(ReportingLine::kind).orElse(LineKind.SOLID));
        stored.ifPresent(line -> {
            ImportMatch.checkSource(line.id(), null, row.source(), row.externalId(), row.assignmentExternalId(),
                    row.managerPersonExternalId());
            ImportMatch.checkFixed(line.id(), "assignmentId", line.assignmentId(), assignmentId);
            ImportMatch.checkFixed(line.id(), "managerPersonId", line.managerPersonId(), managerId);
            ImportMatch.checkFixed(line.id(), "kind", line.kind(), kind);
            ImportMatch.checkStart(row, line.id(), line.period().from(), row.validFrom());
        });
        return new Line(row, source, assignmentId, managerId, kind, stored);
    }

    // With no end of its own, a line ends with its assignment. A line can only end earlier.
    private Outcome changeStored(ReportingLine line, ReportingLineRow row) {
        LocalDate end = line.period().to();
        String validTo = row.givenOr("validTo", row.validTo(), Objects.toString(end, null));
        if (validTo == null) {
            ImportMatch.clearedEnd(line.id(), end,
                    people.assignments().rowsOf(line.assignmentId()).getLast().period().to());
            return Outcome.UNCHANGED;
        }
        if (validTo.equals(Objects.toString(end, null))) {
            return Outcome.UNCHANGED;
        }
        report.addWrite(new Write.OfReportingLine(false, "/end", lines.endReportingLine(line.id(), validTo)));
        return Outcome.CHANGED;
    }

    private Outcome addNew(Line line) {
        ReportingLineRow row = line.row();
        report.addWrite(new Write.OfReportingLine(true, "", match.createWithId(line.source(), row.externalId(),
                () -> lines.addReportingLine(line.assignmentId(), line.managerId(), line.kind().name(),
                        row.validFrom() == null ? date.toString() : row.validFrom(), row.validTo()),
                ReportingLine::id)));
        return Outcome.CREATED;
    }

    private String assignmentId(ReportingLineRow row, String source, Optional<ReportingLine> stored) {
        if (row.assignmentExternalId() != null && row.assignmentId() != null) {
            throw FuhitoException.invalidValue("import.assignment_twice", Map.of(
                    "assignmentExternalId", row.assignmentExternalId(), "assignmentId", row.assignmentId()));
        }
        if (row.assignmentId() != null) {
            return row.assignmentId();
        }
        if (row.assignmentExternalId() == null) {
            return stored.filter(line -> !row.isNull("assignmentExternalId") && !row.isNull("assignmentId"))
                    .map(ReportingLine::assignmentId).orElseThrow(() -> FuhitoException.invalidValue(
                            "invalid.required", Map.of("field", "assignmentExternalId")));
        }
        return externalIds.resourceForWrite(ExternalId.ResourceKind.ASSIGNMENT, source, row.assignmentExternalId())
                .orElseThrow(() -> FuhitoException.invalidValue("import.assignment_unknown",
                        Map.of("assignmentExternalId", row.assignmentExternalId())));
    }

    // A user who has no person yet gets one, as for a period of service.
    private String managerId(ReportingLineRow row, String source, Optional<ReportingLine> stored) {
        long given = Stream.of(row.managerPersonExternalId(), row.managerPersonId(),
                row.managerUsername()).filter(Objects::nonNull).count();
        if (given > 1) {
            throw FuhitoException.invalidValue("import.manager_twice", Map.of());
        }
        if (row.managerPersonId() != null) {
            return row.managerPersonId();
        }
        if (row.managerPersonExternalId() != null) {
            return externalIds.resourceForWrite(ExternalId.ResourceKind.PERSON, source, row.managerPersonExternalId())
                    .orElseThrow(() -> FuhitoException.invalidValue("import.person_unknown",
                            Map.of("personExternalId", row.managerPersonExternalId())));
        }
        if (row.managerUsername() != null) {
            String userId = people.users().findIdByUsername(row.managerUsername()).orElseThrow(() ->
                    FuhitoException.invalidValue("import.username_unknown", Map.of("username", row.managerUsername())));
            PersonService.Resolved resolved = people.personService().forUser(userId);
            if (resolved.created() != null) {
                report.addWrite(new Write.OfPerson(resolved.created()));
            }
            return resolved.person().id();
        }
        boolean cleared = row.isNull("managerPersonExternalId") || row.isNull("managerPersonId")
                || row.isNull("managerUsername");
        return stored.filter(line -> !cleared).map(ReportingLine::managerPersonId).orElseThrow(
                () -> FuhitoException.invalidValue("invalid.required", Map.of("field", "managerPersonExternalId")));
    }
}
