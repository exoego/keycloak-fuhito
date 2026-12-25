package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition.Target;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.EndReasonCode;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.LeaveReasonCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.service.ImportReport.Outcome;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * The list of periods of service of one document. The writes of the list come into the report in the order of its rows,
 * once the new periods of service are stored.
 */
final class PeriodOfServiceImport {

    private static final String PERIODS_OF_SERVICE = "periodsOfService";

    private final PeopleImport document;
    private final ListIds ids;
    // The rows change no org unit, so the employer of a date is the same for all of them.
    private final EmploymentService service;
    private final AttributeRules rules;
    private final NewPeriodsOfService started;
    private final Map<PeriodOfServiceId, Optional<PeriodOfServiceView>> stored = new HashMap<>();
    private final Map<OrgUnitId, Boolean> units = new HashMap<>();
    private final List<Supplier<Write>> writes = new ArrayList<>();
    private final Map<PeriodOfServiceId, PeriodOfServiceView> views = new HashMap<>();
    // The new periods of service that continue another, by row. The rows that set an end, by period of service.
    private final Map<Integer, PeriodOfService> continuing = new HashMap<>();
    private final Map<PeriodOfServiceId, Integer> ends = new HashMap<>();
    // The periods of service whose dates a row gave, by their IDs, with the index of the row.
    private final Map<PeriodOfServiceId, Integer> dated = new HashMap<>();

    PeriodOfServiceImport(PeopleImport document) {
        this.document = document;
        this.ids = new ListIds(document.externalIds);
        this.service = document.people.employmentService().rememberingReads();
        this.rules = service.attributeRules();
        this.started = service.newPeriodsOfService(
                (source, value) -> ids.resourceOf(IdKind.PERIOD_OF_SERVICE, source, value));
    }

    void applyRows(List<ImportPeriodOfServiceRow> rows) {
        document.report.startList(PERIODS_OF_SERVICE);
        readAhead(rows);
        Set<String> seen = new HashSet<>();
        Map<Integer, Outcome> outcomes = new HashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            try {
                outcomes.put(i, applyRow(EmptyValues.checkedRow(rows.get(i)), i, seen));
            } catch (FuhitoException e) {
                document.report.addError(PERIODS_OF_SERVICE, i, e);
            }
            document.rowDone.run();
        }
        started.insertNew();
        Map<Integer, FuhitoException> late = new TreeMap<>(findUnended());
        findOverlapping().forEach(late::putIfAbsent);
        late.forEach((row, e) -> {
            outcomes.remove(row);
            document.report.addError(PERIODS_OF_SERVICE, row, e);
        });
        outcomes.values().forEach(outcome -> document.report.countRow(PERIODS_OF_SERVICE, outcome));
        views.putAll(started.readViews());
        writes.forEach(write -> document.report.addWrite(write.get()));
        document.rowDone.run();
    }

    // The stored periods of service that the rows name. The people and the staff numbers of the new ones.
    private void readAhead(List<ImportPeriodOfServiceRow> rows) {
        List<ImportPeriodOfServiceRow> given = rows.stream().filter(EmptyValues::rowPasses).toList();
        for (ImportPeriodOfServiceRow row : given) {
            SourceSystem source = document.sourceOf(row.source());
            ids.wantId(IdKind.PERIOD_OF_SERVICE, source, PeopleImport.lookUpIdOf(row.externalId()))
                    .wantId(IdKind.PERIOD_OF_SERVICE, source,
                            PeopleImport.lookUpIdOf(row.continuesPeriodOfServiceExternalId()))
                    .wantId(IdKind.PERSON, source, PeopleImport.lookUpIdOf(row.personExternalId()))
                    .wantId(IdKind.ORG_UNIT, source, PeopleImport.lookUpIdOf(row.employerExternalId()));
        }
        ids.readWanted();
        List<Set<PeriodOfServiceId>> named = given.stream()
                .map(row -> document.namedRecords(ids, row.id(), IdKind.PERIOD_OF_SERVICE, row.source(),
                        PeopleImport.lookUpIdOf(row.externalId())))
                .toList();
        Set<PeriodOfServiceId> periodOfServiceIds = new HashSet<>();
        named.forEach(periodOfServiceIds::addAll);
        Map<PeriodOfServiceId, PeriodOfServiceView> found = service.getAll(periodOfServiceIds);
        periodOfServiceIds.forEach(id -> stored.put(id, Optional.ofNullable(found.get(id))));
        Set<PersonId> personIds = new HashSet<>();
        Set<StaffNumber> staffNumbers = new HashSet<>();
        for (int i = 0; i < given.size(); i++) {
            ImportPeriodOfServiceRow row = given.get(i);
            if (row.personId() != null) {
                personIds.add(row.personId());
            }
            if (named.get(i).stream().noneMatch(found::containsKey)) {
                document.namedRecords(ids, null, IdKind.PERSON, row.source(),
                        ExternalId.ofOptionalField("personExternalId", row.personExternalId()))
                        .forEach(personIds::add);
                // A number with a bad form fails in its own row.
                if (Checks.isCode(row.staffNumber())) {
                    staffNumbers.add(new StaffNumber(row.staffNumber()));
                }
            }
        }
        started.readAhead(personIds, staffNumbers);
    }

    private Optional<PeriodOfServiceView> findPeriodOfService(PeriodOfServiceId id) {
        return stored.computeIfAbsent(id, key -> document.people.periodsOfService().findById(key)
                .map(e -> service.getPeriodOfService(key)));
    }

    private Outcome applyRow(ImportPeriodOfServiceRow row, int index, Set<String> seen) {
        ExternalId externalId = ExternalId.ofOptionalField("externalId", row.externalId());
        document.requireFirst(seen, row.source(), externalId, ExtensionId.textOf(row.id()));
        SourceSystem source = document.sourceOf(row.source());
        String name = row.externalId() == null ? ExtensionId.textOf(row.id()) : row.externalId();
        Optional<PeriodOfServiceView> before = row.id() == null
                ? ids.resourceForWrite(IdKind.PERIOD_OF_SERVICE, source, externalId).flatMap(this::findPeriodOfService)
                : Optional.of(byId(row, source, externalId));
        PersonId personId = personId(row, name, source, before);
        OrgUnitId employerId = employerId(row, source);
        PeriodOfServiceId continues = continuedId(row, source);
        if (before.isEmpty()) {
            EndReasonCode endReason = CodeKind.END_REASON.ofOptionalField("endReason", row.endReason());
            EmploymentRules.requireEnd(row.validTo(), endReason);
            LocalDate from = row.validFrom() == null ? document.effectiveDate : row.validFrom();
            NewPeriodOfService request = new NewPeriodOfService(personId, from, row.validTo(),
                    StaffNumber.ofOptionalField("staffNumber", row.staffNumber()),
                    CodeKind.EMPLOYMENT_TYPE.ofOptionalField("employmentType", row.employmentType()),
                    CodeKind.GRADE.ofOptionalField("grade", row.grade()),
                    Checks.optionalEnum("status", EmploymentStatus.class, row.status(), null),
                    CodeKind.LEAVE_REASON.ofOptionalField("leaveReason", row.leaveReason()), row.workPercent(),
                    row.contractEndDate(),
                    Merged.mergeAttributes(row, row.attributes(), null, rules, Target.PERIOD_OF_SERVICE_TERMS),
                    externalId, source, employerId,
                    CodeKind.EXTERNAL_EMPLOYER.ofOptionalField("externalEmployer", row.externalEmployer()));
            PeriodOfService periodOfService = ids.createWithId(IdKind.PERIOD_OF_SERVICE, source, externalId,
                    () -> started.startPeriodOfService(request, continues), e -> e.id());
            PeriodOfServiceId id = periodOfService.id();
            dated.put(id, index);
            boolean ended = endReason != null;
            // The new period of service has no end reason until the end that the row gives.
            writes.add(() -> new PeriodOfServiceWrite(true, "", ended ? withoutEndReason(views.get(id)) : views.get(
                    id)));
            if (ended) {
                started.endReason(id, endReason);
                writes.add(() -> new PeriodOfServiceWrite(false, "/end", views.get(id)));
            }
            if (continues != null) {
                continuing.put(index, periodOfService);
            }
            return Outcome.CREATED;
        }
        return changeStored(row, index, name, before.get(), new RowReferences(personId, employerId, continues));
    }

    // The person, the employer, and the earlier period of service that a row names.
    private record RowReferences(PersonId personId, OrgUnitId employerId, PeriodOfServiceId continues) {
    }

    private Outcome changeStored(ImportPeriodOfServiceRow row, int index, String name, PeriodOfServiceView before,
            RowReferences references) {
        PeriodOfService periodOfService = before.periodOfService();
        PeriodOfServiceId id = periodOfService.id();
        if (!periodOfService.personId().equals(references.personId())) {
            throw FuhitoException.dataConflict("import.user_mismatch", Map.of("externalId", name));
        }
        // The employer never changes. A transfer to another employer is the way to move a person. The code of an
        // external employer is compared, so a row may name an item that is no longer active. Null names none.
        boolean givesEmployer = row.givesKey("employerExternalId", row.employerExternalId())
                || row.givesKey("employerId", row.employerId());
        if ((givesEmployer && !Objects.equals(references.employerId(), periodOfService.employer().legalEntityId()))
                || (row.givesKey("externalEmployer", row.externalEmployer())
                        && !Objects.equals(CodeKind.EXTERNAL_EMPLOYER.ofOptionalField("externalEmployer",
                                row.externalEmployer()), before.externalEmployer()))) {
            throw FuhitoException.dataConflict("import.employer_mismatch", Map.of("externalId", name));
        }
        if (row.givesKey("staffNumber", row.staffNumber())) {
            service.requireStaffNumber(periodOfService, StaffNumber.ofOptionalField("staffNumber", row.staffNumber()),
                    name);
        }
        boolean givesContinued =
                row.givesKey("continuesPeriodOfServiceExternalId", row.continuesPeriodOfServiceExternalId())
                || row.givesKey("continuesPeriodOfServiceId", row.continuesPeriodOfServiceId());
        if (givesContinued && !Objects.equals(references.continues(), periodOfService.continuesPeriodOfServiceId())) {
            throw FuhitoException.dataConflict("import.continues_mismatch", Map.of("externalId", name));
        }
        ImportMatch.checkFixed(row, id, "validFrom", periodOfService.period().from(), row.validFrom());
        LocalDate storedEnd = periodOfService.period().to();
        LocalDate validTo = row.givenOr("validTo", row.validTo(), storedEnd);
        EndReasonCode givenReason = CodeKind.END_REASON.ofOptionalField("endReason", row.endReason());
        EmploymentRules.requireEnd(validTo, givenReason);
        boolean changed = applyTerms(row, before);
        EndReasonCode endReason = row.givenOr("endReason", givenReason, before.endReason());
        if (validTo == null && storedEnd != null) {
            recordWrite("/end", id, () -> service.removeEnd(id, false));
            dated.put(id, index);
            changed = true;
        } else if (validTo != null && (!validTo.equals(storedEnd) || !Objects.equals(endReason, before.endReason()))) {
            started.insertNew();
            EmploymentService.Ended ended = service.endPeriodOfService(id, validTo, endReason, false);
            stored.remove(id);
            writes.add(() -> new PeriodOfServiceWrite(false, "/end", ended.view(), ended.cut().propagated()));
            ended.cut().toWrites(document.people.assignmentService()).forEach(write -> writes.add(() -> write));
            ends.put(id, index);
            dated.put(id, index);
            changed = true;
        }
        return changed ? Outcome.CHANGED : Outcome.UNCHANGED;
    }

    private boolean applyTerms(ImportPeriodOfServiceRow row, PeriodOfServiceView before) {
        PeriodOfService periodOfService = before.periodOfService();
        PeriodOfServiceId id = periodOfService.id();
        // A period of service that ended by the effective date has no terms to compare. One that starts later can only
        // come again as it is, for example in the document that made it.
        LocalDate date = document.effectiveDate;
        if (periodOfService.period().to() != null && !periodOfService.period().to().isAfter(date)) {
            return false;
        }
        boolean later = periodOfService.period().from().isAfter(date);
        LocalDate on = later ? periodOfService.period().from() : date;
        PeriodOfServiceView.TermsView terms = before.terms().stream()
                .filter(t -> t.terms().period().containsDate(on))
                .findFirst()
                .orElseThrow(() -> FuhitoException.notFound("period_of_service.not_valid_on",
                        Map.of("id", id, "date", date.toString())));
        TermsChange wanted = mergeTerms(row, terms);
        if (wanted.givesSameAs(terms)) {
            return false;
        }
        if (later) {
            throw FuhitoException.notFound("period_of_service.not_valid_on", Map.of("id", id, "date", date.toString()));
        }
        recordWrite("/terms", id, () -> service.changeTerms(id, wanted));
        return true;
    }

    // A status that is not a leave drops the stored reason, unless the row gives one.
    private TermsChange mergeTerms(ImportPeriodOfServiceRow row, PeriodOfServiceView.TermsView terms) {
        var stored = terms.terms();
        EmploymentStatus status = row.givenOr("status",
                Checks.optionalEnum("status", EmploymentStatus.class, row.status(), null), stored.status());
        boolean hasReason = row.givesKey("leaveReason", row.leaveReason()) || status == EmploymentStatus.ON_LEAVE;
        LeaveReasonCode leaveReason = hasReason
                ? row.givenCodeOr("leaveReason", CodeKind.LEAVE_REASON, row.leaveReason(), terms.leaveReason()) : null;
        return new TermsChange(document.effectiveDate,
                row.givenCodeOr("employmentType", CodeKind.EMPLOYMENT_TYPE, row.employmentType(),
                        terms.employmentType()),
                row.givenCodeOr("grade", CodeKind.GRADE, row.grade(), terms.grade()), status, leaveReason,
                row.givenOr("workPercent", row.workPercent(), stored.workPercent()),
                row.givenOr("contractEndDate", row.contractEndDate(), stored.contractEndDate()),
                Merged.mergeAttributes(row, row.attributes(), stored.attributes(), rules,
                        Target.PERIOD_OF_SERVICE_TERMS));
    }

    // A period of service that another one continues must end by the start of that one. The row that ends it may come
    // after the row of the new one, so the check looks at what the whole list made. It also keeps a later end from
    // opening such a period of service again.
    private Map<Integer, FuhitoException> findUnended() {
        if (continuing.isEmpty() && ends.isEmpty()) {
            return Map.of();
        }
        Set<PeriodOfServiceId> ids = new HashSet<>(ends.keySet());
        continuing.values().forEach(next -> ids.add(next.continuesPeriodOfServiceId()));
        Map<PeriodOfServiceId, PeriodOfService> found = new HashMap<>();
        document.people.periodsOfService().findAll(ids).forEach(periodOfService -> found.put(periodOfService.id(),
                periodOfService));
        Map<Integer, FuhitoException> failed = new TreeMap<>();
        continuing.forEach((row, next) -> previousStillHolds(found, next).ifPresent(e -> failed.put(row, e)));
        if (ends.isEmpty()) {
            return failed;
        }
        // A new one is checked on its own row.
        Set<PeriodOfServiceId> newIds = continuing.values().stream().map(PeriodOfService::id)
                .collect(Collectors.toSet());
        for (PeriodOfService next : service.findContinuing(ends.keySet().stream().map(found::get).toList())) {
            if (!newIds.contains(next.id())) {
                previousStillHolds(found, next)
                        .ifPresent(e -> failed.putIfAbsent(ends.get(next.continuesPeriodOfServiceId()), e));
            }
        }
        return failed;
    }

    // A person has at most one period of service at one employer on a date. The row that ends one may come after the
    // row of the next one, so the check looks at what the whole list made.
    private Map<Integer, FuhitoException> findOverlapping() {
        if (dated.isEmpty()) {
            return Map.of();
        }
        List<PeriodOfService> written = document.people.periodsOfService().findAll(dated.keySet());
        List<PeriodOfService> all = document.people.periodsOfService().findByPeople(written.stream()
                .map(PeriodOfService::personId).distinct().toList());
        Map<Integer, FuhitoException> failed = new TreeMap<>();
        written.forEach(periodOfService -> EmploymentRules.findOverlap(all, periodOfService)
                .ifPresent(e -> failed.putIfAbsent(dated.get(periodOfService.id()), e)));
        return failed;
    }

    private static Optional<FuhitoException> previousStillHolds(Map<PeriodOfServiceId, PeriodOfService> found,
            PeriodOfService next) {
        PeriodOfService previous = found.get(next.continuesPeriodOfServiceId());
        return EmploymentRules.stillHolds(previous.id(), previous.period(), next.period().from());
    }

    private void recordWrite(String suffix, PeriodOfServiceId id, Supplier<PeriodOfServiceView> write) {
        started.insertNew();
        PeriodOfServiceView after = write.get();
        stored.remove(id);
        writes.add(() -> new PeriodOfServiceWrite(false, suffix, after));
    }

    private static PeriodOfServiceView withoutEndReason(PeriodOfServiceView view) {
        PeriodOfService e = view.periodOfService();
        return new PeriodOfServiceView(new PeriodOfService(e.id(), e.employmentId(), e.personId(), e.userId(),
                e.employer(), e.period(), e.staffNumber(), null, e.source(), e.continuesPeriodOfServiceId(),
                e.version()), view.externalEmployer(), null, view.terms());
    }

    // A row with an ID changes that period of service. An external ID beside it must be one of that period of service.
    private PeriodOfServiceView byId(ImportPeriodOfServiceRow row, SourceSystem source, ExternalId externalId) {
        PeriodOfServiceId id = row.id();
        PeriodOfServiceView view = findPeriodOfService(row.id())
                .orElseThrow(() -> FuhitoException.invalidValue("import.id_unknown", Map.of("id", id)));
        ImportMatch.checkSource(id, view.periodOfService().source(), row.source(), row.externalId(),
                row.personExternalId(), row.employerExternalId(), row.continuesPeriodOfServiceExternalId());
        PeopleImport.requireNames(ids, IdKind.PERIOD_OF_SERVICE, row.id(), source, externalId);
        return view;
    }

    // The ID of the legal entity that a row names. The rule for a new period of service checks the external employer.
    private OrgUnitId employerId(ImportPeriodOfServiceRow row, SourceSystem source) {
        if (row.employerExternalId() != null && row.employerId() != null) {
            throw FuhitoException.invalidValue("import.employer_twice",
                    Map.of("employerExternalId", row.employerExternalId(), "employerId", row.employerId()));
        }
        if (row.externalEmployer() != null && (row.employerExternalId() != null || row.employerId() != null)) {
            throw FuhitoException.invalidValue("period_of_service.employer_twice",
                    Map.of("externalEmployer", row.externalEmployer()));
        }
        if (row.employerId() != null) {
            OrgUnitId id = row.employerId();
            if (!units.computeIfAbsent(id, unit -> document.orgUnits.findUnit(unit).isPresent())) {
                throw FuhitoException.invalidValue("import.id_unknown", Map.of("id", id));
            }
            return id;
        }
        return row.employerExternalId() == null ? null
                : ids.resourceForWrite(IdKind.ORG_UNIT, source,
                ExternalId.ofOptionalField("employerExternalId", row.employerExternalId()))
                        .orElseThrow(() -> FuhitoException.invalidValue("import.org_unit_unknown",
                                Map.of("orgUnitExternalId", row.employerExternalId())));
    }

    private PeriodOfServiceId continuedId(ImportPeriodOfServiceRow row, SourceSystem source) {
        if (row.continuesPeriodOfServiceExternalId() != null && row.continuesPeriodOfServiceId() != null) {
            throw FuhitoException.invalidValue("import.continues_twice", Map.of());
        }
        if (row.continuesPeriodOfServiceExternalId() == null) {
            return row.continuesPeriodOfServiceId();
        }
        return ids.resourceForWrite(IdKind.PERIOD_OF_SERVICE, source, ExternalId.ofOptionalField(
                "continuesPeriodOfServiceExternalId", row.continuesPeriodOfServiceExternalId()))
                .orElseThrow(() -> FuhitoException.invalidValue("import.period_of_service_unknown",
                        Map.of("periodOfServiceExternalId", row.continuesPeriodOfServiceExternalId())));
    }

    // A row names a person of the list of people, or a Keycloak user. The person of a user is used, and created
    // when the user has none. A row for a stored period of service may name nobody.
    private PersonId personId(ImportPeriodOfServiceRow row, String name, SourceSystem source,
            Optional<PeriodOfServiceView> before) {
        boolean namesUser = row.userId() != null || row.username() != null;
        if (row.personExternalId() != null && row.personId() != null) {
            throw FuhitoException.invalidValue("import.person_twice",
                    Map.of("personExternalId", row.personExternalId(), "personId", row.personId()));
        }
        if (row.personExternalId() != null || row.personId() != null) {
            PersonId id = row.personId() != null
                    ? started.findPerson(row.personId()).map(Person::id)
                            .orElseThrow(() -> FuhitoException.invalidValue("import.id_unknown",
                                    Map.of("id", row.personId())))
                    : ids.resourceForWrite(IdKind.PERSON, source,
                    ExternalId.ofOptionalField("personExternalId", row.personExternalId()))
                            .orElseThrow(() -> FuhitoException.invalidValue("import.person_unknown",
                                    Map.of("personExternalId", row.personExternalId())));
            if (namesUser && !document.userId(row.userId(), row.username())
                    .equals(started.findPerson(id).map(Person::userId).orElse(null))) {
                throw FuhitoException.dataConflict("import.user_mismatch", Map.of("externalId", name));
            }
            return id;
        }
        boolean givesPerson = row.givesKey("userId", row.userId()) || row.givesKey("username", row.username())
                || row.givesKey("personExternalId", row.personExternalId()) || row.givesKey("personId", row.personId());
        if (!givesPerson && before.isPresent()) {
            return before.get().periodOfService().personId();
        }
        PersonService.Resolved resolved = document.people.personService()
                .forUser(document.userId(row.userId(), row.username()));
        if (resolved.created() != null) {
            Write person = new PersonWrite(resolved.created());
            writes.add(() -> person);
        }
        return resolved.person().id();
    }
}
