package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;

/**
 * The people, the periods of service, and the assignments of one document. Each list reads what its rows name with one
 * read for each kind, checks its rows in their order, and stores its new records together. A row that changes a
 * stored record first stores the new records of the rows before it, so that its checks see them.
 */
final class PeopleImport {

    final ImportService.People people;
    final ExternalIdService externalIds;
    final OrgUnitStore orgUnits;
    final LocalDate effectiveDate;
    final SourceSystem defaultSource;
    final ImportReport report;
    final Runnable rowDone;

    PeopleImport(ImportService.People people, OrgUnitStore orgUnits, ImportRun run) {
        this.rowDone = run.rowDone();
        this.people = people;
        this.externalIds = run.externalIds();
        this.orgUnits = orgUnits;
        this.effectiveDate = run.effectiveDate();
        this.defaultSource = run.defaultSource();
        this.report = run.report();
    }

    void applyPeople(List<ImportPersonRow> rows) {
        new PersonImport(this).applyRows(rows);
    }

    void applyPeriodsOfService(List<ImportPeriodOfServiceRow> rows) {
        new PeriodOfServiceImport(this).applyRows(rows);
    }

    void applyAssignments(List<ImportAssignmentRow> rows) {
        new AssignmentImport(this).applyRows(rows);
    }

    SourceSystem sourceOf(String source) {
        return source == null ? defaultSource : SourceSystem.ofField("source", source);
    }

    // A row reaches a look-up ahead only when its keys passed their checks, so its IDs have the form of a write.
    static ExternalId lookUpIdOf(String text) {
        return text == null ? null : new ExternalId(text);
    }

    // The records that a row names by ID and by an ID of another system.
    <T extends ResourceId<T>> Set<T> namedRecords(ListIds ids, T id, IdKind<T> kind, String source,
            ExternalId externalId) {
        Set<T> named = new HashSet<>();
        if (id != null) {
            named.add(id);
        }
        if (externalId != null) {
            ids.resourceOf(kind, sourceOf(source), externalId).ifPresent(named::add);
        }
        return named;
    }

    // A row with an ID is known by it. Any other row needs an external ID.
    void requireFirst(Set<String> seen, String source, ExternalId externalId, String id) {
        requireFirstOfPart(seen, source, externalId, id, "");
    }

    // Two rows may name one record with other parts of it, such as the names of two dates.
    void requireFirstOfPart(Set<String> seen, String source, ExternalId externalId, String id, String part) {
        if (id != null) {
            if (!seen.add("\\u0000id\\u0000" + id + "\\u0000" + part)) {
                throw FuhitoException.invalidValue("import.duplicate_row", Map.of("externalId", id));
            }
            return;
        }
        Checks.requiredValue("externalId", externalId);
        String system = source == null ? defaultSource.value() : source;
        if (!seen.add(system + "\\u0000" + externalId + "\\u0000" + part)) {
            throw FuhitoException.invalidValue("import.duplicate_row", Map.of("externalId", externalId));
        }
    }

    // A row with an ID changes that record. An external ID beside it must be one of that record.
    static <T extends ResourceId<T>> void requireNames(ListIds ids, IdKind<T> kind, T id, SourceSystem source,
            ExternalId externalId) {
        if (externalId != null && !ids.resourceOf(kind, source, externalId).equals(Optional.of(id))) {
            throw FuhitoException.invalidValue("import.id_mismatch", Map.of("id", id, "externalId", externalId));
        }
    }

    UserId userId(String userId, String username) {
        if (userId != null && username != null) {
            throw FuhitoException.invalidValue("import.user_twice", Map.of("field", "userId"));
        }
        if (userId != null) {
            return new UserId(userId);
        }
        String name = Checks.requiredValue("username", username);
        return people.users().findIdByUsername(name)
                .orElseThrow(() -> FuhitoException.invalidValue("import.username_unknown", Map.of("username", name)));
    }

    static boolean sameNumber(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }
}
