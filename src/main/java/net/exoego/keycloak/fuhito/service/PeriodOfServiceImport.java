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
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.service.ImportDocument.PeriodOfServiceRow;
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
    private final EmploymentService.NewPeriodsOfService started;
    private final Map<String, Optional<PeriodOfServiceView>> stored = new HashMap<>();
    private final Map<String, Boolean> units = new HashMap<>();
    private final List<Supplier<Write>> writes = new ArrayList<>();
    private final Map<String, PeriodOfServiceView> views = new HashMap<>();
    // The new periods of service that continue another, by row. The rows that set an end, by period of service.
    private final Map<Integer, PeriodOfService> continuing = new HashMap<>();
    private final Map<String, Integer> ends = new HashMap<>();
    // The periods of service whose dates a row gave, by their IDs, with the index of the row.
    private final Map<String, Integer> dated = new HashMap<>();

    PeriodOfServiceImport(PeopleImport document) {
        this.document = document;
        this.ids = new ListIds(document.externalIds);
        this.service = document.people.employmentService().remembering();
        this.rules = service.attributeRules();
        this.started = service.newPeriodsOfService(
                (source, value) -> ids.resourceOf(ExternalId.Kind.PERIOD_OF_SERVICE, source, value));
    }

    void run(List<PeriodOfServiceRow> rows) {
        document.report.startList(PERIODS_OF_SERVICE);
        read(rows);
        Set<String> seen = new HashSet<>();
        Map<Integer, Outcome> outcomes = new HashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            try {
                outcomes.put(i, apply(EmptyValues.checked(rows.get(i)), i, seen));
            } catch (FuhitoException e) {
                document.report.error(PERIODS_OF_SERVICE, i, e);
            }
            document.rowDone.run();
        }
        started.insert();
        Map<Integer, FuhitoException> late = new TreeMap<>(unended());
        overlapping().forEach(late::putIfAbsent);
        late.forEach((row, e) -> {
            outcomes.remove(row);
            document.report.error(PERIODS_OF_SERVICE, row, e);
        });
        outcomes.values().forEach(outcome -> document.report.count(PERIODS_OF_SERVICE, outcome));
        views.putAll(started.views());
        writes.forEach(write -> document.report.write(write.get()));
        document.rowDone.run();
    }

    // The stored periods of service that the rows name. The people and the staff numbers of the new ones.
    private void read(List<PeriodOfServiceRow> rows) {
        List<PeriodOfServiceRow> given = rows.stream().filter(EmptyValues::passes).toList();
        for (PeriodOfServiceRow row : given) {
            String source = document.sourceOf(row.source());
            ids.want(ExternalId.Kind.PERIOD_OF_SERVICE, source, row.externalId())
                    .want(ExternalId.Kind.PERIOD_OF_SERVICE, source, row.continuesPeriodOfServiceExternalId())
                    .want(ExternalId.Kind.PERSON, source, row.personExternalId())
                    .want(ExternalId.Kind.ORG_UNIT, source, row.employerExternalId());
        }
        ids.read();
        List<Set<String>> named = given.stream()
                .map(row -> document.named(ids, row.id(), ExternalId.Kind.PERIOD_OF_SERVICE, row.source(), row
                .externalId()))
                .toList();
        Set<String> periodOfServiceIds = new HashSet<>();
        named.forEach(periodOfServiceIds::addAll);
        Map<String, PeriodOfServiceView> found = service.getAll(periodOfServiceIds);
        periodOfServiceIds.forEach(id -> stored.put(id, Optional.ofNullable(found.get(id))));
        Set<String> personIds = new HashSet<>();
        Set<String> staffNumbers = new HashSet<>();
        for (int i = 0; i < given.size(); i++) {
            PeriodOfServiceRow row = given.get(i);
            if (row.personId() != null) {
                personIds.add(row.personId());
            }
            if (named.get(i).stream().noneMatch(found::containsKey)) {
                personIds.addAll(document.named(ids, null, ExternalId.Kind.PERSON, row.source(),
                        row.personExternalId()));
                if (row.staffNumber() != null) {
                    staffNumbers.add(row.staffNumber());
                }
            }
        }
        started.read(personIds, staffNumbers);
    }

    private Optional<PeriodOfServiceView> find(String id) {
        return stored.computeIfAbsent(id, key -> document.people.periodsOfService().findById(key).map(e -> service.get(
                key)));
    }

    private Outcome apply(PeriodOfServiceRow row, int index, Set<String> seen) {
        document.requireFirst(seen, row.source(), row.externalId(), row.id());
        String source = Checks.requiredCode("source", row.source() == null ? document.defaultSource : row.source());
        String name = row.externalId() == null ? row.id() : row.externalId();
        Optional<PeriodOfServiceView> before = row.id() == null
                ? ids.resourceForWrite(ExternalId.Kind.PERIOD_OF_SERVICE, source, row.externalId()).flatMap(this::find)
                : Optional.of(byId(row, source));
        String personId = personId(row, name, source, before);
        String employerId = employerId(row, source);
        String continues = continued(row, source);
        if (before.isEmpty()) {
            requireEnd(row.validTo(), row.endReason());
            NewPeriodOfService request = new NewPeriodOfService(personId,
                    row.validFrom() == null ? document.effectiveDate : row.validFrom(), row.validTo(),
                    row.staffNumber(), row.employmentType(), row.grade(), row.status(), row.leaveReason(),
                    row.workPercent(), row.contractEndDate(),
                    Merged.attributes(row, row.attributes(), null, rules, Target.EMPLOYMENT_TERMS),
                    row.externalId(), source, employerId, row.externalEmployer());
            PeriodOfService periodOfService = ids.create(ExternalId.Kind.PERIOD_OF_SERVICE, source, row.externalId(),
                    () -> started.start(request, continues), PeriodOfService::id);
            String id = periodOfService.id();
            dated.put(id, index);
            boolean ended = row.endReason() != null;
            // The new period of service has no end reason until the end that the row gives.
            writes.add(() -> new Write.OfPeriodOfService(true, "", ended ? withoutEndReason(views.get(id)) : views.get(
                    id)));
            if (ended) {
                started.endReason(id, row.endReason());
                writes.add(() -> new Write.OfPeriodOfService(false, "/end", views.get(id)));
            }
            if (continues != null) {
                continuing.put(index, periodOfService);
            }
            return Outcome.CREATED;
        }
        return change(row, index, name, before.get(), personId, employerId, continues);
    }

    private Outcome change(PeriodOfServiceRow row, int index, String name, PeriodOfServiceView before, String personId,
            String employerId, String continues) {
        PeriodOfService periodOfService = before.periodOfService();
        String id = periodOfService.id();
        if (!periodOfService.personId().equals(personId)) {
            throw FuhitoException.dataConflict("import.user_mismatch", Map.of("externalId", name));
        }
        // The employer never changes. A transfer to another employer is the way to move a person. The code of an
        // external employer is compared, so a row may name an item that is no longer active. Null names none.
        boolean givesEmployer = row.gives("employerExternalId", row.employerExternalId())
                || row.gives("employerId", row.employerId());
        if ((givesEmployer && !Objects.equals(employerId, periodOfService.employer().legalEntityId()))
                || (row.gives("externalEmployer", row.externalEmployer())
                        && !Objects.equals(row.externalEmployer(), before.externalEmployer()))) {
            throw FuhitoException.dataConflict("import.employer_mismatch", Map.of("externalId", name));
        }
        if (row.gives("staffNumber", row.staffNumber())) {
            service.requireStaffNumber(periodOfService, row.staffNumber(), name);
        }
        boolean givesContinued = row.gives("continuesPeriodOfServiceExternalId", row.continuesPeriodOfServiceExternalId(
                )) || row.gives("continuesPeriodOfServiceId", row.continuesPeriodOfServiceId());
        if (givesContinued && !Objects.equals(continues, periodOfService.continuesPeriodOfServiceId())) {
            throw FuhitoException.dataConflict("import.continues_mismatch", Map.of("externalId", name));
        }
        ImportMatch.start(row, id, periodOfService.period().from(), row.validFrom());
        String storedEnd = Objects.toString(periodOfService.period().to(), null);
        String validTo = row.or("validTo", row.validTo(), storedEnd);
        requireEnd(validTo, row.endReason());
        boolean changed = false;
        // A period of service that ended by the effective date has no terms to compare. One that starts later can only
        // come again as it is, for example in the document that made it.
        LocalDate date = Checks.requiredDate("effectiveDate", document.effectiveDate);
        boolean endsBefore = periodOfService.period().to() != null && !periodOfService.period().to().isAfter(date);
        if (!endsBefore) {
            boolean later = periodOfService.period().from().isAfter(date);
            LocalDate on = later ? periodOfService.period().from() : date;
            PeriodOfServiceView.TermsView terms = before.terms().stream()
                    .filter(t -> t.terms().period().containsDate(on))
                    .findFirst()
                    .orElseThrow(() -> FuhitoException.notFound("period_of_service.not_valid_on",
                            Map.of("id", id, "date", document.effectiveDate)));
            TermsChange wanted = terms(row, terms);
            if (!sameTerms(wanted, terms)) {
                if (later) {
                    throw FuhitoException.notFound("period_of_service.not_valid_on",
                            Map.of("id", id, "date", document.effectiveDate));
                }
                written("/terms", id, () -> service.changeTerms(id, wanted));
                changed = true;
            }
        }
        String endReason = row.or("endReason", row.endReason(), before.endReason());
        if (validTo == null && storedEnd != null) {
            written("/end", id, () -> service.removeEnd(id, false));
            dated.put(id, index);
            changed = true;
        } else if (validTo != null && (!validTo.equals(storedEnd) || !Objects.equals(endReason, before.endReason()))) {
            started.insert();
            EmploymentService.Ended ended = service.end(id, validTo, endReason, false);
            stored.remove(id);
            writes.add(() -> new Write.OfPeriodOfService(false, "/end", ended.view(), ended.cut().propagated()));
            ended.cut().writes(document.people.assignmentService()).forEach(write -> writes.add(() -> write));
            ends.put(id, index);
            dated.put(id, index);
            changed = true;
        }
        return changed ? Outcome.CHANGED : Outcome.UNCHANGED;
    }

    /**
     * Requires that only a period of service with an end has an end reason. A row that removes the end and gives no
     * reason removes the stored one with the end.
     *
     * @param validTo the end of the period of service, or null
     * @param endReason the end reason, or null
     * @throws FuhitoException when the period of service has an end reason and no end
     */
    static void requireEnd(String validTo, String endReason) {
        if (validTo == null && endReason != null) {
            throw FuhitoException.invalidValue("period_of_service.end_reason_without_end",
                    Map.of("endReason", endReason));
        }
    }

    // A status that is not a leave drops the stored reason, unless the row gives one.
    private TermsChange terms(PeriodOfServiceRow row, PeriodOfServiceView.TermsView terms) {
        var stored = terms.terms();
        String status = row.or("status", row.status(), stored.status().name());
        boolean hasReason = row.gives("leaveReason", row.leaveReason())
                || EmploymentStatus.ON_LEAVE.name().equals(status);
        String leaveReason = hasReason ? row.or("leaveReason", row.leaveReason(), terms.leaveReason()) : null;
        return new TermsChange(document.effectiveDate,
                row.or("employmentType", row.employmentType(), terms.employmentType()),
                row.or("grade", row.grade(), terms.grade()), status, leaveReason,
                row.or("workPercent", row.workPercent(), stored.workPercent()),
                row.or("contractEndDate", row.contractEndDate(), Objects.toString(stored.contractEndDate(), null)),
                Merged.attributes(row, row.attributes(), stored.attributes(), rules, Target.EMPLOYMENT_TERMS));
    }

    // A period of service that another one continues must end by the start of that one. The row that ends it may come
    // after the row of the new one, so the check looks at what the whole list made. It also keeps a later end from
    // opening such a period of service again.
    private Map<Integer, FuhitoException> unended() {
        if (continuing.isEmpty() && ends.isEmpty()) {
            return Map.of();
        }
        Set<String> ids = new HashSet<>(ends.keySet());
        continuing.values().forEach(next -> ids.add(next.continuesPeriodOfServiceId()));
        Map<String, PeriodOfService> found = new HashMap<>();
        document.people.periodsOfService().findAll(ids).forEach(periodOfService -> found.put(periodOfService.id(),
                periodOfService));
        Map<Integer, FuhitoException> failed = new TreeMap<>();
        continuing.forEach((row, next) -> holds(found, next).ifPresent(e -> failed.put(row, e)));
        if (ends.isEmpty()) {
            return failed;
        }
        // A new one is checked on its own row.
        Set<String> newIds = continuing.values().stream().map(PeriodOfService::id).collect(Collectors.toSet());
        for (PeriodOfService next : service.continuing(ends.keySet().stream().map(found::get).toList())) {
            if (!newIds.contains(next.id())) {
                holds(found, next).ifPresent(e -> failed.putIfAbsent(ends.get(next.continuesPeriodOfServiceId()), e));
            }
        }
        return failed;
    }

    // A person has at most one period of service at one employer on a date. The row that ends one may come after the
    // row of the next one, so the check looks at what the whole list made.
    private Map<Integer, FuhitoException> overlapping() {
        if (dated.isEmpty()) {
            return Map.of();
        }
        List<PeriodOfService> written = document.people.periodsOfService().findAll(dated.keySet());
        List<PeriodOfService> all = document.people.periodsOfService().findByPeople(written.stream()
                .map(PeriodOfService::personId).distinct().toList());
        Map<Integer, FuhitoException> failed = new TreeMap<>();
        written.forEach(periodOfService -> EmploymentService.overlap(all, periodOfService)
                .ifPresent(e -> failed.putIfAbsent(dated.get(periodOfService.id()), e)));
        return failed;
    }

    private static Optional<FuhitoException> holds(Map<String, PeriodOfService> found, PeriodOfService next) {
        PeriodOfService previous = found.get(next.continuesPeriodOfServiceId());
        return EmploymentService.stillHolds(previous.id(), previous.period(), next.period().from());
    }

    private void written(String suffix, String id, Supplier<PeriodOfServiceView> write) {
        started.insert();
        PeriodOfServiceView after = write.get();
        stored.remove(id);
        writes.add(() -> new Write.OfPeriodOfService(false, suffix, after));
    }

    private static PeriodOfServiceView withoutEndReason(PeriodOfServiceView view) {
        PeriodOfService e = view.periodOfService();
        return new PeriodOfServiceView(new PeriodOfService(e.id(), e.employmentId(), e.personId(), e.userId(),
                e.employer(), e.period(), e.staffNumber(), null, e.source(), e.continuesPeriodOfServiceId(),
                e.version()), view.externalEmployer(), null, view.terms());
    }

    // A row with an ID changes that period of service. An external ID beside it must be one of that period of service.
    private PeriodOfServiceView byId(PeriodOfServiceRow row, String source) {
        PeriodOfServiceView view = find(row.id())
                .orElseThrow(() -> FuhitoException.invalidValue("import.id_unknown", Map.of("id", row.id())));
        ImportMatch.source(row.id(), view.periodOfService().source(), row.source(), row.externalId(),
                row.personExternalId(), row.employerExternalId(), row.continuesPeriodOfServiceExternalId());
        PeopleImport.requireNames(ids, ExternalId.Kind.PERIOD_OF_SERVICE, row.id(), source, row.externalId());
        return view;
    }

    // The ID of the legal entity that a row names. The rule for a new period of service checks the external employer.
    private String employerId(PeriodOfServiceRow row, String source) {
        if (row.employerExternalId() != null && row.employerId() != null) {
            throw FuhitoException.invalidValue("import.employer_twice",
                    Map.of("employerExternalId", row.employerExternalId(), "employerId", row.employerId()));
        }
        if (row.externalEmployer() != null && (row.employerExternalId() != null || row.employerId() != null)) {
            throw FuhitoException.invalidValue("period_of_service.employer_twice",
                    Map.of("externalEmployer", row.externalEmployer()));
        }
        if (row.employerId() != null) {
            if (!units.computeIfAbsent(row.employerId(), id -> document.orgUnits.findUnit(id).isPresent())) {
                throw FuhitoException.invalidValue("import.id_unknown", Map.of("id", row.employerId()));
            }
            return row.employerId();
        }
        return row.employerExternalId() == null ? null
                : ids.resourceForWrite(ExternalId.Kind.ORG_UNIT, source, row.employerExternalId())
                        .orElseThrow(() -> FuhitoException.invalidValue("import.org_unit_unknown",
                                Map.of("orgUnitExternalId", row.employerExternalId())));
    }

    private String continued(PeriodOfServiceRow row, String source) {
        if (row.continuesPeriodOfServiceExternalId() != null && row.continuesPeriodOfServiceId() != null) {
            throw FuhitoException.invalidValue("import.continues_twice", Map.of());
        }
        if (row.continuesPeriodOfServiceExternalId() == null) {
            return row.continuesPeriodOfServiceId();
        }
        return ids.resourceForWrite(ExternalId.Kind.PERIOD_OF_SERVICE, source, row.continuesPeriodOfServiceExternalId())
                .orElseThrow(() -> FuhitoException.invalidValue("import.period_of_service_unknown",
                        Map.of("periodOfServiceExternalId", row.continuesPeriodOfServiceExternalId())));
    }

    // A row names a person of the list of people, or a Keycloak user. The person of a user is used, and created
    // when the user has none. A row for a stored period of service may name nobody.
    private String personId(PeriodOfServiceRow row, String name, String source, Optional<PeriodOfServiceView> before) {
        boolean namesUser = row.userId() != null || row.username() != null;
        if (row.personExternalId() != null && row.personId() != null) {
            throw FuhitoException.invalidValue("import.person_twice",
                    Map.of("personExternalId", row.personExternalId(), "personId", row.personId()));
        }
        if (row.personExternalId() != null || row.personId() != null) {
            String id = row.personId() != null
                    ? started.person(row.personId()).map(Person::id)
                            .orElseThrow(() -> FuhitoException.invalidValue("import.id_unknown",
                                    Map.of("id", row.personId())))
                    : ids.resourceForWrite(ExternalId.Kind.PERSON, source, row.personExternalId())
                            .orElseThrow(() -> FuhitoException.invalidValue("import.person_unknown",
                                    Map.of("personExternalId", row.personExternalId())));
            if (namesUser && !document.userId(row.userId(), row.username())
                    .equals(started.person(id).map(Person::userId).orElse(null))) {
                throw FuhitoException.dataConflict("import.user_mismatch", Map.of("externalId", name));
            }
            return id;
        }
        boolean givesPerson = row.gives("userId", row.userId()) || row.gives("username", row.username())
                || row.gives("personExternalId", row.personExternalId()) || row.gives("personId", row.personId());
        if (!givesPerson && before.isPresent()) {
            return before.get().periodOfService().personId();
        }
        PersonService.Resolved resolved = document.people.personService()
                .forUser(document.userId(row.userId(), row.username()));
        if (resolved.created() != null) {
            Write person = new Write.OfPerson(resolved.created());
            writes.add(() -> person);
        }
        return resolved.person().id();
    }

    private static boolean sameTerms(TermsChange wanted, PeriodOfServiceView.TermsView terms) {
        var stored = terms.terms();
        String status = wanted.status() == null ? "ACTIVE" : wanted.status();
        return Objects.equals(wanted.employmentType(), terms.employmentType())
                && Objects.equals(wanted.grade(), terms.grade()) && status.equals(stored.status().name())
                && Objects.equals(wanted.leaveReason(), terms.leaveReason())
                && PeopleImport.sameNumber(wanted.workPercent(), stored.workPercent())
                && Objects.equals(wanted.contractEndDate(), Objects.toString(stored.contractEndDate(), null))
                && (wanted.attributes() == null ? Map.of() : wanted.attributes()).equals(stored.attributes());
    }
}
