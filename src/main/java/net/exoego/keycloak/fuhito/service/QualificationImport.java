package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition.Target;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.service.ImportReport.Outcome;

/**
 * The qualifications of one document. A row is matched by source and external ID, or by ID. A row of a stored one
 * changes the values that it gives.
 */
final class QualificationImport {

    static final String QUALIFICATIONS = "qualifications";

    private final QualificationService qualifications;
    private final AttributeRules rules;
    private final ImportService.People people;
    private final ExternalIdService externalIds;
    private final LocalDate effectiveDate;
    private final SourceSystem defaultSource;
    private final ImportReport report;
    private final Set<String> seen = new HashSet<>();
    private final Runnable rowDone;

    QualificationImport(QualificationService qualifications, ImportService.People people,
            ExternalIdService externalIds, LocalDate effectiveDate, SourceSystem defaultSource, ImportReport report,
            Runnable rowDone) {
        this.rowDone = rowDone;
        this.qualifications = qualifications;
        this.rules = qualifications.attributeRules().rememberingReads();
        this.people = people;
        this.externalIds = externalIds;
        this.effectiveDate = effectiveDate;
        this.defaultSource = defaultSource;
        this.report = report;
    }

    void applyRows(List<ImportQualificationRow> rows) {
        report.startList(QUALIFICATIONS);
        for (int i = 0; i < rows.size(); i++) {
            try {
                report.countRow(QUALIFICATIONS, applyRow(EmptyValues.checkedRow(rows.get(i))));
            } catch (FuhitoException e) {
                report.addError(QUALIFICATIONS, i, e);
            }
            rowDone.run();
        }
    }

    private Outcome applyRow(ImportQualificationRow row) {
        SourceSystem source = row.source() == null ? defaultSource : SourceSystem.ofField("source", row.source());
        if (row.externalId() == null && row.id() == null) {
            throw FuhitoException.invalidValue("invalid.required", Map.of("field", "externalId"));
        }
        String id = ExtensionId.textOf(row.id());
        if (!seen.add(id == null ? source + "\u0000" + row.externalId() : "\u0000id\u0000" + id)) {
            throw FuhitoException.invalidValue("import.duplicate_row",
                    Map.of("externalId", Objects.requireNonNullElse(row.externalId(), id)));
        }
        Optional<QualificationView> stored = findStored(row, source);
        PersonId personId = personId(row, source, stored);
        if (stored.isEmpty()) {
            LocalDate from = row.validFrom() == null ? effectiveDate : row.validFrom();
            report.addWrite(new QualificationWrite(true,
                    qualifications.addQualification(new QualificationValues(personId,
                    CodeKind.QUALIFICATION.ofOptionalField("kind", row.kind()), row.number(), from,
                    row.validTo(), Merged.mergeAttributes(row, row.attributes(), null, rules, Target.QUALIFICATION),
                    ExternalId.ofOptionalField("externalId", row.externalId()), source))));
            return Outcome.CREATED;
        }
        Qualification before = stored.get().qualification();
        if (!before.personId().equals(personId)) {
            throw FuhitoException.invalidValue("import.id_mismatch", Map.of("id", before.id(), "externalId", personId));
        }
        if (row.isNull("validFrom")) {
            throw FuhitoException.invalidValue("invalid.required", Map.of("field", "validFrom"));
        }
        QualificationValues values = new QualificationValues(personId,
                row.givenCodeOr("kind", CodeKind.QUALIFICATION, row.kind(), stored.get().kind()),
                row.givenOr("number", row.number(), before.number()),
                row.givenOr("validFrom", row.validFrom(), before.period().from()),
                row.givenOr("validTo", row.validTo(), before.period().to()),
                Merged.mergeAttributes(row, row.attributes(), before.attributes(), rules, Target.QUALIFICATION),
                ExternalId.ofOptionalField("externalId", row.externalId()), source);
        boolean same = Objects.equals(stored.get().kind(), values.kind())
                && Objects.equals(before.number(), Checks.optionalName("number", values.number()))
                && before.period().from().equals(values.validFrom())
                && Objects.equals(before.period().to(), values.validTo())
                && values.attributes().equals(before.attributes());
        if (same) {
            return Outcome.UNCHANGED;
        }
        report.addWrite(new QualificationWrite(false, qualifications.replaceQualification(before.id(), values)));
        return Outcome.CHANGED;
    }

    // A row with an ID changes that qualification. An external ID beside it must be one of it.
    private Optional<QualificationView> findStored(ImportQualificationRow row, SourceSystem source) {
        if (row.id() == null) {
            return externalIds.resourceForWrite(IdKind.QUALIFICATION, source,
                    ExternalId.ofOptionalField("externalId", row.externalId()))
                    .flatMap(qualifications::findQualification);
        }
        QualificationId id = row.id();
        QualificationView view = qualifications.findQualification(row.id())
                .orElseThrow(() -> FuhitoException.invalidValue("import.id_unknown", Map.of("id", id)));
        ImportMatch.checkSource(id, view.qualification().source(), row.source(), row.externalId(),
                row.personExternalId());
        if (row.externalId() != null && !externalIds.resourceOf(IdKind.QUALIFICATION, source,
                ExternalId.ofOptionalField("externalId", row.externalId())).equals(Optional.of(row.id()))) {
            throw FuhitoException.invalidValue("import.id_mismatch", Map.of("id", id, "externalId", row.externalId()));
        }
        return Optional.of(view);
    }

    // A row of a stored qualification may leave out the person. A user who has no person yet gets one.
    private PersonId personId(ImportQualificationRow row, SourceSystem source, Optional<QualificationView> stored) {
        if (Stream.of(row.personExternalId(), row.personId(), row.username()).filter(Objects::nonNull).count() > 1) {
            throw FuhitoException.invalidValue("import.person_ways", Map.of());
        }
        if (row.personId() != null) {
            PersonId id = row.personId();
            if (people.personService().findPerson(id).isEmpty()) {
                throw FuhitoException.invalidValue("import.id_unknown", Map.of("id", id));
            }
            return id;
        }
        if (row.personExternalId() != null) {
            return externalIds.resourceForWrite(IdKind.PERSON, source,
                    ExternalId.ofOptionalField("personExternalId", row.personExternalId()))
                    .orElseThrow(() -> FuhitoException.invalidValue("import.person_unknown",
                            Map.of("personExternalId", row.personExternalId())));
        }
        if (row.username() != null) {
            UserId userId = people.users().findIdByUsername(row.username()).orElseThrow(() ->
                    FuhitoException.invalidValue("import.username_unknown", Map.of("username", row.username())));
            PersonService.Resolved resolved = people.personService().forUser(userId);
            if (resolved.created() != null) {
                report.addWrite(new PersonWrite(resolved.created()));
            }
            return resolved.person().id();
        }
        boolean cleared = row.isNull("personExternalId") || row.isNull("personId") || row.isNull("username");
        return stored.filter(view -> !cleared).map(view -> view.qualification().personId()).orElseThrow(
                () -> FuhitoException.invalidValue("invalid.required", Map.of("field", "personExternalId")));
    }
}
