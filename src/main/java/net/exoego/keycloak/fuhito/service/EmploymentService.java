package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.Employment;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.EmploymentTerms;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.EmploymentStore;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.PersonStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;
import net.exoego.keycloak.fuhito.store.UnitRoleStore;

/**
 * Operations on the employments of one realm.
 */
public class EmploymentService {

    private final AttributeRules attributeRules;
    private final Guards guards;
    private final EmploymentStore store;
    private final ExternalIdStore externalIds;
    private final AssignmentStore assignments;
    private final RefItemStore refItems;
    private final PersonStore people;
    private final Employers employers;
    private final ReportingLineStore reportingLines;
    private final UnitRoleStore unitRoles;

    /**
     * Creates the service.
     *
     * @param store the storage of employments of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param assignments the storage of assignments of the realm
     * @param refItems the storage of reference items of the realm
     * @param people the storage of people of the realm
     * @param reportingLines the storage of reporting lines of the realm
     * @param unitRoles the storage of roles over org units of the realm
     * @param employers the rule that decides who employs a person
     */
    public EmploymentService(EmploymentStore store, ExternalIdStore externalIds, AssignmentStore assignments,
            RefItemStore refItems, PersonStore people, ReportingLineStore reportingLines, UnitRoleStore unitRoles,
            Employers employers) {
        this(store, externalIds, assignments, refItems, people, reportingLines, unitRoles, employers,
                AttributeRules.NONE);
    }

    /**
     * Creates the service with a check of free attributes.
     *
     * @param store the storage of employments of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param assignments the storage of assignments of the realm
     * @param refItems the storage of reference items of the realm
     * @param people the storage of people of the realm
     * @param reportingLines the storage of reporting lines of the realm
     * @param unitRoles the storage of roles over org units of the realm
     * @param employers the rule that decides who employs a person
     * @param attributeRules the check of free attributes against the definitions of the realm
     */
    public EmploymentService(EmploymentStore store, ExternalIdStore externalIds, AssignmentStore assignments,
            RefItemStore refItems, PersonStore people, ReportingLineStore reportingLines, UnitRoleStore unitRoles,
            Employers employers, AttributeRules attributeRules) {
        this(store, externalIds, assignments, refItems, people, reportingLines, unitRoles, employers, attributeRules,
                Guards.NONE);
    }

    private EmploymentService(EmploymentStore store, ExternalIdStore externalIds, AssignmentStore assignments,
            RefItemStore refItems, PersonStore people, ReportingLineStore reportingLines, UnitRoleStore unitRoles,
            Employers employers, AttributeRules attributeRules, Guards guards) {
        this.guards = guards;
        this.attributeRules = attributeRules;
        this.employers = employers;
        this.reportingLines = reportingLines;
        this.unitRoles = unitRoles;
        this.store = store;
        this.externalIds = externalIds;
        this.assignments = assignments;
        this.refItems = refItems;
        this.people = people;
    }

    /**
     * Returns the same operations with the checks of a caller.
     *
     * @param checks the checks of a write
     * @return the operations
     */
    public EmploymentService checking(Guards checks) {
        return new EmploymentService(store, externalIds, assignments, refItems, people, reportingLines, unitRoles,
                employers, attributeRules, checks);
    }

    /**
     * Returns the check of free attributes of these operations, so that an import checks the names of a row with it.
     *
     * @return the check
     */
    AttributeRules attributeRules() {
        return attributeRules;
    }

    /**
     * Returns the same operations that ask the rule for employers once for each question, and read the definitions
     * of attributes once for each kind of resource. They suit a list of rows that changes no org unit and no
     * definition.
     *
     * @return the operations
     */
    EmploymentService remembering() {
        return new EmploymentService(store, externalIds, assignments, refItems, people, reportingLines, unitRoles,
                new RememberedEmployers(employers), attributeRules.remembering(), guards);
    }

    /**
     * Starts an employment of a person.
     * A person can have several employments. A new one after an old one ended is a rehire.
     * Two employments of one person may overlap, for a person with two contracts.
     *
     * @param request the values of the request
     * @return the new employment with its first terms
     * @throws FuhitoException when a value is bad, the person does not exist, the employer is not a legal entity or
     *         an active external employer, the request names both, or another person has the staff number at the
     *         same employer
     */
    public EmploymentView start(NewEmployment request) {
        return start(request, null);
    }

    /**
     * Starts an employment of a person that continues another employment of the person, as a transfer between
     * employers does. The link is written with the new employment, and it never changes.
     *
     * @param request the values of the request
     * @param continuesEmploymentId the ID of the employment that the new one continues, or null
     * @return the new employment with its first terms
     * @throws FuhitoException as {@link #start(NewEmployment)} does, and when the employment to continue does not
     *         exist or is of another person
     */
    EmploymentView start(NewEmployment request, String continuesEmploymentId) {
        NewEmployments starts = new NewEmployments(
                new ExternalIdWrites(externalIds, ExternalId.Kind.EMPLOYMENT, guards));
        String id = starts.start(request, continuesEmploymentId).id();
        starts.insert();
        return get(id);
    }

    /**
     * Starts new employments of one list of writes.
     *
     * @param ids finds the employment that an ID of a system names
     * @return the new employments
     */
    NewEmployments newEmployments(ExternalIdWrites.Lookup ids) {
        return new NewEmployments(new ExternalIdWrites(externalIds, ExternalId.Kind.EMPLOYMENT, ids, guards));
    }

    /**
     * The new employments of one list of writes. Each one is checked against the stored employments and the new
     * ones before it. All of them are stored together.
     */
    final class NewEmployments {

        private final ExternalIdWrites ids;
        private final Map<String, Optional<Person>> persons = new HashMap<>();
        // Each employer gives its own numbers, so two of them may give the same number to two people.
        private final Map<String, List<Employment>> holders = new HashMap<>();
        private final Map<String, Employment> started = new LinkedHashMap<>();
        private final List<EmploymentTerms> terms = new ArrayList<>();
        private final List<ExternalId> rows = new ArrayList<>();
        private final List<String> inserted = new ArrayList<>();

        private NewEmployments(ExternalIdWrites ids) {
            this.ids = ids;
        }

        /**
         * Reads some people and the employments with some staff numbers, with one read for each.
         *
         * @param personIds the IDs of the people
         * @param staffNumbers the staff numbers
         */
        void read(Collection<String> personIds, Collection<String> staffNumbers) {
            List<String> unreadPeople = personIds.stream().distinct().filter(id -> !persons.containsKey(id)).toList();
            unreadPeople.forEach(id -> persons.put(id, Optional.empty()));
            people.findAll(unreadPeople).forEach(person -> persons.put(person.id(), Optional.of(person)));
            List<String> unreadNumbers = staffNumbers.stream().distinct().filter(n -> !holders.containsKey(n)).toList();
            unreadNumbers.forEach(number -> holders.put(number, new ArrayList<>()));
            store.findByStaffNumbers(unreadNumbers).forEach(e -> holders.get(e.staffNumber()).add(e));
        }

        /**
         * Finds a person.
         *
         * @param id the ID of the person
         * @return the person, or empty when the realm has none with the ID
         */
        Optional<Person> person(String id) {
            return persons.computeIfAbsent(id, people::find);
        }

        /**
         * Checks a new employment as {@link EmploymentService#start(NewEmployment, String)} does, and keeps it for
         * {@link #insert}.
         *
         * @param request the values of the request
         * @param continuesEmploymentId the ID of the employment that the new one continues, or null
         * @return the new employment
         */
        Employment start(NewEmployment request, String continuesEmploymentId) {
            Checks.required("body", request);
            String personId = Checks.required("personId", request.personId());
            LocalDate from = Checks.date("validFrom", request.validFrom());
            ValidPeriod period = Checks.period(from, Checks.optionalDate("validTo", request.validTo()));
            String staffNumber = Checks.optionalCode("staffNumber", request.staffNumber());
            TermsChange firstTerms = new TermsChange(request.validFrom(), request.employmentType(), request.grade(),
                    request.status(), request.leaveReason(), request.workPercent(), request.contractEndDate(),
                    request.attributes());
            EmploymentTerms first = terms(newId(), null, period, firstTerms, null);
            Person person = person(personId).orElseThrow(
                    () -> FuhitoException.invalid("employment.person_unknown", Map.of("personId", personId)));
            Employer employer = employers.of(request.employerId(), request.externalEmployer(), from);
            employers.requireCovers(employer, period);
            if (staffNumber != null) {
                requireOwnStaffNumber(staffNumber, personId, holdersOf(staffNumber).stream()
                        .filter(e -> employer.equals(e.employer())).map(Employment::personId).toList());
            }
            ExternalId.Pair externalId = ids.check(null, request.source(), request.externalId());
            guards.masked().requireNone(personId, "staffNumber", staffNumber);
            guards.masked().requireNone(personId, "externalId", externalId);
            requireUnmasked(personId, first);
            if (continuesEmploymentId != null) {
                Employment previous = Optional.ofNullable(started.get(continuesEmploymentId))
                        .or(() -> store.find(continuesEmploymentId))
                        .orElseThrow(() -> FuhitoException.invalid("employment.continues_unknown",
                                Map.of("id", continuesEmploymentId)));
                requireSamePerson(continuesEmploymentId, previous.personId(), personId);
            }

            Employment employment = new Employment(newId(), personId, person.userId(), employer, period,
                    staffNumber, null, Checks.optionalCode("source", request.source()), continuesEmploymentId, 1);
            started.put(employment.id(), employment);
            if (staffNumber != null) {
                holdersOf(staffNumber).add(employment);
            }
            terms.add(first.copy(first.id(), employment.id(), first.period()));
            ids.forNew(employment.id(), externalId).ifPresent(rows::add);
            return employment;
        }

        private List<Employment> holdersOf(String staffNumber) {
            return holders.computeIfAbsent(staffNumber, number -> new ArrayList<>(store.findByStaffNumber(number)));
        }

        /**
         * Gives a new employment that is not stored yet the reason of its end. The employment keeps its period, as
         * {@link EmploymentService#end} keeps it on the last date of the period.
         *
         * @param id the ID of the new employment
         * @param endReason the code of the end reason
         * @throws FuhitoException when the realm has no active end reason with the code
         */
        void endReason(String id, String endReason) {
            Employment employment = started.get(id);
            String reasonId = usableItem(RefKind.END_REASON, endReason, null).id();
            started.put(id, new Employment(id, employment.personId(), employment.userId(), employment.employer(),
                    employment.period(), employment.staffNumber(), reasonId, employment.source(),
                    employment.continuesEmploymentId(), employment.version()));
        }

        /**
         * Stores the new employments that are not stored yet, with their terms and their IDs of other systems.
         */
        void insert() {
            store.insertAll(List.copyOf(started.values()));
            terms.forEach(store::insertTerms);
            externalIds.insertAll(List.copyOf(rows));
            inserted.addAll(started.keySet());
            started.clear();
            terms.clear();
            rows.clear();
        }

        /**
         * Reads the new employments that {@link #insert} stored, with one read for all of them.
         *
         * @return the employments, by ID
         */
        Map<String, EmploymentView> views() {
            return getAll(inserted);
        }
    }

    /**
     * Replaces the terms of an employment from a date. The employment itself does not change.
     * The change lasts until the next change that is already stored, or until the employment ends.
     * A change on the first date of stored terms corrects those terms.
     * A leave of absence is a change of the status to {@code ON_LEAVE}, and the return is a change back.
     *
     * @param id the ID of the employment
     * @param request the new terms and their first date
     * @return the employment with all its terms
     * @throws FuhitoException when the employment does not exist on the date or a value is bad
     */
    public EmploymentView changeTerms(String id, TermsChange request) {
        Checks.required("body", request);
        LocalDate from = Checks.date("validFrom", request.validFrom());
        String personId = get(id).employment().personId();
        EmploymentTerms current = store.terms(id).stream()
                .filter(t -> t.period().contains(from))
                .findFirst()
                .orElseThrow(() -> FuhitoException.notFound("employment.not_valid_on",
                        Map.of("id", id, "date", from.toString())));

        if (current.period().from().equals(from)) {
            EmploymentTerms corrected = terms(current.id(), id, current.period(), request, current);
            requireUnmasked(personId, corrected);
            store.updateTerms(corrected);
        } else {
            List<ValidPeriod> parts = current.period().splitAt(from);
            // Build the new terms first, so that a bad value fails before anything is written.
            EmploymentTerms next = terms(newId(), id, parts.get(1), request, current);
            requireUnmasked(personId, next);
            store.updateTerms(current.withPeriod(parts.getFirst()));
            store.insertTerms(next);
        }
        return get(id);
    }

    private void requireUnmasked(String personId, EmploymentTerms terms) {
        guards.masked().requireNone(personId, "leaveReason", terms.leaveReasonId());
        guards.masked().requireNone(personId, "attributes", terms.attributes());
    }

    // Terms may keep a reference item that was deactivated after they got it.
    private EmploymentTerms terms(String termsId, String employmentId, ValidPeriod period, TermsChange values,
            EmploymentTerms current) {
        EmploymentStatus status = Checks.optionalEnum("status", EmploymentStatus.class, values.status(),
                EmploymentStatus.ACTIVE);
        RefItem employmentType = usableItem(RefKind.EMPLOYMENT_TYPE, values.employmentType(),
                current == null ? null : current.employmentTypeId());
        RefItem grade = usableItem(RefKind.GRADE, values.grade(), current == null ? null : current.gradeId());
        RefItem leaveReason = usableItem(RefKind.LEAVE_REASON, values.leaveReason(),
                current == null ? null : current.leaveReasonId());
        requireLeave(status, leaveReason == null ? null : values.leaveReason());
        LocalDate contractEnd = Checks.optionalDate("contractEndDate", values.contractEndDate());
        requireContractEnd(contractEnd, period.from());
        return new EmploymentTerms(termsId, employmentId, period, idOf(employmentType), idOf(grade), status,
                idOf(leaveReason), Checks.optionalPercent("workPercent", values.workPercent()), contractEnd,
                attributeRules.check(AttributeDefinition.Target.EMPLOYMENT_TERMS, values.attributes()));
    }

    /**
     * Requires that no other person has a staff number at an employer. Each employer gives its own numbers, so two
     * of them may give one number to two people.
     *
     * @param staffNumber the staff number
     * @param personId the ID of the person who gets the number
     * @param holders the IDs of the people who have the number at the employer
     * @throws FuhitoException when another person has the number
     */
    static void requireOwnStaffNumber(String staffNumber, String personId, Collection<String> holders) {
        if (holders.stream().anyMatch(holder -> !holder.equals(personId))) {
            throw FuhitoException.conflict("employment.staff_number_taken", Map.of("staffNumber", staffNumber));
        }
    }

    /**
     * Requires that an employment continues only an employment of the same person.
     *
     * @param continuesEmploymentId the ID of the employment that it continues
     * @param previousPersonId the ID of the person of that employment
     * @param personId the ID of the person of the employment that continues it
     * @throws FuhitoException when they are two people
     */
    static void requireSamePerson(String continuesEmploymentId, String previousPersonId, String personId) {
        if (!previousPersonId.equals(personId)) {
            throw FuhitoException.invalid("employment.continues_other", Map.of("id", continuesEmploymentId));
        }
    }

    /**
     * Requires that only terms with the status {@code ON_LEAVE} have a leave reason.
     *
     * @param status the status of the terms
     * @param leaveReason the leave reason, or null
     * @throws FuhitoException when the terms have a leave reason and are not on leave
     */
    static void requireLeave(EmploymentStatus status, String leaveReason) {
        if (leaveReason != null && status != EmploymentStatus.ON_LEAVE) {
            throw FuhitoException.invalid("employment.leave_reason_not_on_leave",
                    Map.of("leaveReason", leaveReason, "status", status.name()));
        }
    }

    /**
     * Requires that the contract of terms does not end before the terms start.
     *
     * @param contractEnd the end of the contract, or null
     * @param from the first date of the terms
     * @throws FuhitoException when the contract ends before the terms start
     */
    static void requireContractEnd(LocalDate contractEnd, LocalDate from) {
        if (contractEnd != null && contractEnd.isBefore(from)) {
            throw FuhitoException.invalid("employment.contract_end_before_terms",
                    Map.of("contractEndDate", contractEnd.toString(), "validFrom", from.toString()));
        }
    }

    /**
     * An employment after an end, and the records of it that the end changed.
     *
     * @param view the employment with all its terms
     * @param cut the assignments, the roles over org units, and the reporting lines of the employment that the end
     *        ended on its date or removed
     */
    public record Ended(EmploymentView view, CutRecords cut) {
    }

    /**
     * Sets the end of an employment.
     * An earlier end is how a person leaves. It also ends the terms, the assignments, and the roles over org units
     * on that date, and removes stored changes that would start on or after it.
     * A later end extends a fixed-term employment and its last terms. It does not extend assignments.
     * A later end cannot pass the start of an employment that continues this one.
     *
     * @param id the ID of the employment
     * @param validTo the first date on which the employment no longer holds, as {@code YYYY-MM-DD}
     * @param endReason the code of the end reason, or null
     * @return the employment with all its terms, and the records of it that the end changed
     * @throws FuhitoException when the date is not after the start of the employment, a value is bad, the employment
     *         would hold on the start of an employment that continues it, or the request gives a masked person a
     *         reason
     */
    public Ended end(String id, String validTo, String endReason) {
        return end(id, validTo, endReason, true);
    }

    /**
     * Sets the end of an employment, as {@link #end(String, String, String)} does.
     *
     * @param id the ID of the employment
     * @param validTo the first date on which the employment no longer holds, as {@code YYYY-MM-DD}
     * @param endReason the code of the end reason, or null
     * @param checkNext false when the caller checks the employments that continue this one itself
     * @return the employment with all its terms, and the records of it that the end changed
     * @throws FuhitoException as {@link #end(String, String, String)} does
     */
    Ended end(String id, String validTo, String endReason, boolean checkNext) {
        LocalDate to = Checks.date("validTo", validTo);
        Employment employment = get(id).employment();
        if (!to.isAfter(employment.period().from())) {
            throw FuhitoException.notFound("employment.not_valid_on", Map.of("id", id, "date", validTo));
        }
        RefItem reason = usableItem(RefKind.END_REASON, endReason, employment.endReasonId());
        guards.masked().requireNone(employment.personId(), "endReason", reason);
        if (checkNext) {
            requireEndsByNext(employment, to);
        }
        CutRecords cut = setEnd(List.of(employment), to, any -> idOf(reason)).get(id);
        return new Ended(get(id), cut);
    }

    /**
     * Ends some employments on one date in one write, as {@link #end(String, String, String)} does for each. Each
     * keeps its end reason.
     *
     * @param ids the IDs of employments that start before the date and hold on it
     * @param to the date
     * @return the employments with all their terms, and the records of each that the end changed, in the order of
     *         the IDs
     * @throws FuhitoException when an employer does not exist until the end
     */
    List<Ended> endAll(List<String> ids, LocalDate to) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<String, CutRecords> cuts = setEnd(store.findAll(ids), to, Employment::endReasonId);
        Map<String, EmploymentView> ended = getAll(ids);
        return ids.stream().map(id -> new Ended(ended.get(id), cuts.get(id))).toList();
    }

    /**
     * Finds the employments that continue some employments. Such an employment is of the same person.
     *
     * @param employments the employments that others may continue
     * @return the employments that continue one of them
     */
    List<Employment> continuing(Collection<Employment> employments) {
        Set<String> ids = employments.stream().map(Employment::id).collect(Collectors.toSet());
        Set<String> personIds = employments.stream().map(Employment::personId).collect(Collectors.toSet());
        return store.findByPeople(personIds).stream()
                .filter(employment -> ids.contains(employment.continuesEmploymentId()))
                .toList();
    }

    /**
     * Checks that an employment ends by the start of an employment that continues it.
     *
     * @param id the ID of the employment
     * @param period the period of the employment
     * @param from the start of the employment that continues it
     * @return the error when the employment still holds on that start
     */
    static Optional<FuhitoException> stillHolds(String id, ValidPeriod period, LocalDate from) {
        if (!period.endsAfter(from)) {
            return Optional.empty();
        }
        return Optional.of(FuhitoException.conflict("employment.continues_holds",
                Map.of("id", id, "date", from.toString())));
    }

    // Only a later end or no end can make the employment hold on the start of one that continues it.
    private void requireEndsByNext(Employment employment, LocalDate to) {
        LocalDate stored = employment.period().to();
        if (stored == null || (to != null && !to.isAfter(stored))) {
            return;
        }
        ValidPeriod period = employment.period().endingAt(to);
        for (Employment next : continuing(List.of(employment))) {
            stillHolds(employment.id(), period, next.period().from()).ifPresent(e -> {
                throw e;
            });
        }
    }

    /**
     * What a transfer wrote.
     *
     * @param ended the employment at the old employer, with its end
     * @param started the employment at the new employer
     * @param assignmentIds the IDs of the assignments that the new employment got
     * @param reportingLines the reporting lines that the new assignments got
     * @param unitRoles the roles over org units that the new employment got
     * @param cut the records of the old employment that the end ended on the date or removed
     */
    public record Transfer(EmploymentView ended, EmploymentView started, List<String> assignmentIds,
            List<ReportingLine> reportingLines, List<UnitRoleService.View> unitRoles, CutRecords cut) {
    }

    /**
     * Moves a person to another employer on a date, in one write.
     * The employment ends on the date, and a new employment at the new employer starts on the same date.
     * The new employment gets the terms, the assignments, the reporting lines, and the roles over org units of the
     * old one from the date on. These are the ones that hold on the date and the ones that were stored for a later
     * date.
     * It names the old employment as the one that it continues. It keeps the end of the old one, and the new
     * employer must exist until that end. The new terms keep their contract end, which must not be before their
     * start.
     *
     * @param id the ID of the employment to end
     * @param request the new employer, the date, and the new staff number
     * @return the two employments and what the new one got
     * @throws FuhitoException when the employment has an external employer or does not hold on the day before and on
     *         the date, its terms of the date have a contract that ends before the date, the new employer is not a
     *         legal entity, is the old one, or ends before the new employment, or a value is bad
     */
    public Transfer transfer(String id, TransferRequest request) {
        Checks.required("body", request);
        LocalDate date = Checks.date("validFrom", request.validFrom());
        Employment old = get(id).employment();
        // A move from an agency to direct employment is the end of one employment and the start of another.
        if (old.employer().isExternal()) {
            throw FuhitoException.invalid("employment.transfer_external", Map.of("id", id));
        }
        if (!old.period().contains(date) || date.equals(old.period().from())) {
            throw FuhitoException.notFound("employment.not_valid_on", Map.of("id", id, "date", request.validFrom()));
        }
        Employer employer = employers.of(Checks.required("employerId", request.employerId()), null, date);
        return transfer(List.of(new Move(old, request.staffNumber())), employer, date, request.endReason())
                .getFirst();
    }

    /**
     * Moves every person of one employer to another employer on a date, in one write.
     * It is a transfer of each employment that holds on the day before and on the date.
     * An employment that starts on the date or later is not moved. Both employers are legal entities, so an
     * employment with an external employer is never moved. A request that moves nobody gets the same checks.
     *
     * @param request the two employers, the date, and the staff numbers
     * @return what each transfer wrote, in the order of the first dates of the old employments
     * @throws FuhitoException when a value is bad, an employer is not a legal entity on the date, both employers are
     *         the same, the realm has no active end reason with the code, a staff number names an employment that
     *         is not moved, or one transfer cannot happen
     */
    public List<Transfer> transferAll(TransferAllRequest request) {
        Checks.required("body", request);
        String fromEmployerId = Checks.required("fromEmployerId", request.fromEmployerId());
        String toEmployerId = Checks.required("toEmployerId", request.toEmployerId());
        LocalDate date = Checks.date("validFrom", request.validFrom());
        Employer from = employers.of(fromEmployerId, null, date);
        Employer to = employers.of(toEmployerId, null, date);
        if (from.equals(to)) {
            throw FuhitoException.invalid("employment.same_employer", Map.of("employerId", toEmployerId));
        }
        List<Employment> moving = store.findByEmployer(fromEmployerId).stream()
                .filter(e -> e.period().contains(date) && e.period().from().isBefore(date))
                .toList();
        Map<String, String> staffNumbers = request.staffNumbers() == null ? Map.of() : request.staffNumbers();
        Set<String> movingIds = moving.stream().map(Employment::id).collect(Collectors.toSet());
        for (String id : staffNumbers.keySet()) {
            if (!movingIds.contains(id)) {
                throw FuhitoException.invalid("employment.not_transferred",
                        Map.of("id", id, "date", request.validFrom()));
            }
        }
        if (moving.isEmpty()) {
            // Each move checks the reason itself, as an employment may keep an inactive reason that it has.
            usableItem(RefKind.END_REASON, request.endReason(), null);
            return List.of();
        }
        List<Move> moves = moving.stream()
                .map(employment -> new Move(employment, staffNumbers.containsKey(employment.id())
                        ? staffNumbers.get(employment.id())
                        : request.keepStaffNumbers() ? employment.staffNumber() : null))
                .toList();
        return transfer(moves, to, date, request.endReason());
    }

    private record Move(Employment employment, String staffNumber) {
    }

    // What the employments have from the date on, read before the end cuts it and removes what would start later.
    // The rows of an assignment are all there, also the ones that end before the date.
    private record Holding(Map<String, List<EmploymentTerms>> terms, Map<String, List<Assignment>> rows,
            Map<String, List<UnitRole>> roles, Map<String, List<ReportingLine>> lines) {
    }

    // What the new employment of a transfer gets. Gone has each old resource that the end removes, with its copy, by
    // kind.
    private record Copy(Employment started, List<EmploymentTerms> terms, List<Assignment> rows,
            List<String> assignmentIds, List<ReportingLine> lines, List<UnitRole> roles,
            Map<ExternalId.Kind, Map<String, String>> gone) {
    }

    // Every check comes before the first write.
    private List<Transfer> transfer(List<Move> moves, Employer employer, LocalDate date, String endReason) {
        Optional<RefItem> reason = Optional.ofNullable(endReason)
                .flatMap(code -> refItems.findByCode(RefKind.END_REASON, code));
        List<String> ids = moves.stream().map(move -> move.employment().id()).toList();
        Holding holding = holding(ids, date);
        List<String> staffNumbers = check(moves, employer, date, holding, endReason, reason);
        String reasonId = reason.map(RefItem::id).orElse(null);
        moves.forEach(move -> {
            guards.masked().requireNone(move.employment().personId(), "staffNumber", move.staffNumber());
            guards.masked().requireNone(move.employment().personId(), "endReason", reasonId);
        });
        // Each old assignment becomes one new assignment, with every period from the date on.
        Map<String, String> newAssignmentIds = new HashMap<>();
        holding.rows().values().stream()
                .flatMap(List::stream)
                .filter(row -> row.period().endsAfter(date))
                .forEach(row -> newAssignmentIds.computeIfAbsent(row.assignmentId(), oldId -> newId()));
        List<Copy> copies = new ArrayList<>();
        for (int i = 0; i < moves.size(); i++) {
            Employment old = moves.get(i).employment();
            copies.add(copy(old, new Employment(newId(), old.personId(), old.userId(), employer,
                    from(date, old.period()), staffNumbers.get(i), null, null, old.id(), 1), date, holding,
                    newAssignmentIds));
        }

        List<Employment> olds = moves.stream().map(Move::employment).toList();
        List<Assignment> rows = holding.rows().values().stream().flatMap(List::stream).toList();
        checkEnd(olds, date);

        // The end removes these old resources, so their copies take their external IDs and an import still finds them.
        Map<ExternalId.Kind, Map<String, String>> gone = new EnumMap<>(ExternalId.Kind.class);
        copies.forEach(copy -> copy.gone().forEach((kind, copyIds) ->
                gone.computeIfAbsent(kind, any -> new HashMap<>()).putAll(copyIds)));
        externalIds.moveAll(gone);
        EndedOnStartChanges endings = new EndedOnStartChanges(assignments);
        Map<String, CutRecords> ended = writeEnd(olds, date, any -> reasonId, rows, endings);
        store.insertAll(copies.stream().map(Copy::started).toList());
        copies.forEach(copy -> copy.terms().forEach(store::insertTerms));
        List<Assignment> copiedRows = copies.stream().flatMap(copy -> copy.rows().stream()).toList();
        assignments.insertAll(copiedRows);
        endings.noteNew(copiedRows);
        copies.forEach(copy -> copy.lines().forEach(reportingLines::insert));
        unitRoles.insertAll(copies.stream().flatMap(copy -> copy.roles().stream()).toList());
        // A copy belongs to the transfer of the employment that it copies.
        Map<String, String> employmentOf = employmentOf(rows);
        copies.forEach(copy -> copy.rows().forEach(row -> employmentOf.put(row.assignmentId(),
                copy.started().continuesEmploymentId())));
        Map<String, CutRecords> cuts = withPropagated(ended, endings.changedBy(), employmentOf);

        List<String> both = new ArrayList<>(ids);
        copies.forEach(copy -> both.add(copy.started().id()));
        Map<String, EmploymentView> views = views(store.findAll(both)).stream()
                .collect(Collectors.toMap(view -> view.employment().id(), Function.identity()));
        Function<String, String> code = RefItemLookup.codes(refItems, copies.stream()
                .flatMap(copy -> copy.roles().stream()).map(UnitRole::roleId));
        List<Transfer> transfers = new ArrayList<>();
        for (int i = 0; i < copies.size(); i++) {
            Copy copy = copies.get(i);
            transfers.add(new Transfer(views.get(ids.get(i)), views.get(copy.started().id()), copy.assignmentIds(),
                    copy.lines(), copy.roles().stream()
                            .map(role -> new UnitRoleService.View(role, code.apply(role.roleId())))
                            .toList(), cuts.get(ids.get(i))));
        }
        return transfers;
    }

    // The checks of each move come in the order of the moves, as if they were made one by one.
    private List<String> check(List<Move> moves, Employer employer, LocalDate date, Holding holding, String endReason,
            Optional<RefItem> reason) {
        // Each employer gives its own numbers, so two of them may give the same number to two people.
        Map<String, Set<String>> holders = new HashMap<>();
        store.findByStaffNumbers(moves.stream().map(Move::staffNumber).filter(Objects::nonNull).toList()).stream()
                .filter(e -> employer.equals(e.employer()))
                .forEach(e -> holders.computeIfAbsent(e.staffNumber(), any -> new HashSet<>()).add(e.personId()));
        Consumer<ValidPeriod> covers = employers.covers(employer);
        List<String> staffNumbers = new ArrayList<>();
        for (Move move : moves) {
            Employment old = move.employment();
            if (employer.equals(old.employer())) {
                throw FuhitoException.invalid("employment.same_employer",
                        Map.of("employerId", employer.legalEntityId()));
            }
            holding.terms().getOrDefault(old.id(), List.of())
                    .forEach(terms -> requireContractEnd(terms.contractEndDate(), from(date, terms.period()).from()));
            covers.accept(from(date, old.period()));
            String staffNumber = Checks.optionalCode("staffNumber", move.staffNumber());
            if (staffNumber != null) {
                Set<String> people = holders.computeIfAbsent(staffNumber, any -> new HashSet<>());
                requireOwnStaffNumber(staffNumber, old.personId(), people);
                people.add(old.personId());
            }
            staffNumbers.add(staffNumber);
            if (endReason != null) {
                usable(RefKind.END_REASON, endReason, reason, old.endReasonId());
            }
        }
        return staffNumbers;
    }

    private Holding holding(List<String> employmentIds, LocalDate date) {
        Map<String, List<Assignment>> rows = assignments.rowsOfEmployments(employmentIds).stream()
                .collect(Collectors.groupingBy(Assignment::employmentId));
        Set<String> assignmentIds = rows.values().stream()
                .flatMap(List::stream)
                .filter(row -> row.period().endsAfter(date))
                .map(Assignment::assignmentId)
                .collect(Collectors.toSet());
        return new Holding(
                store.termsOf(employmentIds).stream()
                        .filter(t -> t.period().endsAfter(date))
                        .collect(Collectors.groupingBy(EmploymentTerms::employmentId)),
                rows,
                unitRoles.findByEmployments(employmentIds).stream()
                        .filter(role -> role.period().endsAfter(date))
                        .collect(Collectors.groupingBy(UnitRole::employmentId)),
                reportingLines.findByAssignments(assignmentIds).stream()
                        .filter(line -> line.period().endsAfter(date))
                        .collect(Collectors.groupingBy(ReportingLine::assignmentId)));
    }

    private Copy copy(Employment old, Employment started, LocalDate date, Holding holding,
            Map<String, String> newAssignmentIds) {
        List<EmploymentTerms> terms = holding.terms().getOrDefault(old.id(), List.of()).stream()
                .map(t -> t.copy(newId(), started.id(), from(date, t.period())))
                .toList();
        List<Assignment> all = holding.rows().getOrDefault(old.id(), List.of());
        List<Assignment> moved = all.stream().filter(row -> row.period().endsAfter(date)).toList();
        // An assignment that started before the date stays with its history. The end removes any other one.
        Set<String> kept = all.stream()
                .filter(row -> row.period().from().isBefore(date))
                .map(Assignment::assignmentId)
                .collect(Collectors.toSet());
        Map<String, String> ofEmployment = new LinkedHashMap<>();
        moved.forEach(row -> ofEmployment.put(row.assignmentId(), newAssignmentIds.get(row.assignmentId())));
        Map<String, String> goneAssignments = new HashMap<>(ofEmployment);
        goneAssignments.keySet().removeAll(kept);
        // A copy of an assignment that the end removed takes the system that made it.
        List<Assignment> rows = moved.stream().map(row -> new Assignment(newId(),
                newAssignmentIds.get(row.assignmentId()), started.id(), row.orgUnitId(), from(date, row.period()),
                row.jobTitleId(), row.occupationId(), row.kindId(), row.workLocationId(), row.costCenterId(),
                row.head(), row.primary(), row.allocationPercent(), row.displayOrder(), row.attributes(),
                kept.contains(row.assignmentId()) ? null : row.source(), 1)).toList();
        List<ReportingLine> oldLines = ofEmployment.keySet().stream()
                .flatMap(oldId -> holding.lines().getOrDefault(oldId, List.of()).stream())
                .toList();
        List<ReportingLine> lines = oldLines.stream()
                .map(line -> new ReportingLine(newId(), newAssignmentIds.get(line.assignmentId()),
                        line.managerPersonId(), line.managerUserId(), line.kind(), from(date, line.period()), 1))
                .toList();
        List<UnitRole> oldRoles = holding.roles().getOrDefault(old.id(), List.of());
        List<UnitRole> roles = oldRoles.stream()
                .map(role -> new UnitRole(newId(), started.id(), started.personId(), started.userId(),
                        role.orgUnitId(), role.roleId(), role.includesDescendants(), from(date, role.period()), 1))
                .toList();
        return new Copy(started, terms, rows, List.copyOf(ofEmployment.values()), lines, roles, Map.of(
                ExternalId.Kind.ASSIGNMENT, goneAssignments,
                ExternalId.Kind.REPORTING_LINE, gone(oldLines, lines, ReportingLine::id, ReportingLine::period, date),
                ExternalId.Kind.UNIT_ROLE, gone(oldRoles, roles, UnitRole::id, UnitRole::period, date)));
    }

    // The end removes what starts on the date or later. A line and a role that hold before it stay, with their
    // external IDs.
    private static <T> Map<String, String> gone(List<T> old, List<T> copies, Function<T, String> idOf,
            Function<T, ValidPeriod> periodOf, LocalDate date) {
        Map<String, String> gone = new HashMap<>();
        for (int i = 0; i < old.size(); i++) {
            if (!periodOf.apply(old.get(i)).from().isBefore(date)) {
                gone.put(idOf.apply(old.get(i)), idOf.apply(copies.get(i)));
            }
        }
        return gone;
    }

    // What holds on the date starts on the date. What was stored for later keeps its own start.
    private static ValidPeriod from(LocalDate date, ValidPeriod period) {
        return new ValidPeriod(period.from().isAfter(date) ? period.from() : date, period.to());
    }

    /**
     * Removes the end of an employment, for example to take back a resignation.
     * The last terms get no end either. Assignments stay as they are.
     * An employment that another one continues keeps its end.
     *
     * @param id the ID of the employment
     * @return the employment with all its terms
     * @throws FuhitoException when the employment does not exist, or another employment continues it
     */
    public EmploymentView removeEnd(String id) {
        Employment employment = get(id).employment();
        requireEndsByNext(employment, null);
        setEnd(List.of(employment), null, any -> null);
        return get(id);
    }

    private Map<String, CutRecords> setEnd(List<Employment> employments, LocalDate to,
            Function<Employment, String> endReasonId) {
        checkEnd(employments, to);
        List<Assignment> rows = to == null ? List.of()
                : assignments.rowsOfEmployments(employments.stream().map(Employment::id).toList());
        EndedOnStartChanges endings = new EndedOnStartChanges(assignments);
        Map<String, CutRecords> cuts = writeEnd(employments, to, endReasonId, rows, endings);
        return withPropagated(cuts, endings.changedBy(), employmentOf(rows));
    }

    private static Map<String, String> employmentOf(List<Assignment> rows) {
        Map<String, String> employmentOf = new HashMap<>();
        rows.forEach(row -> employmentOf.put(row.assignmentId(), row.employmentId()));
        return employmentOf;
    }

    // The records of each end get the propagated changes that the assignments of its employment caused.
    private static Map<String, CutRecords> withPropagated(Map<String, CutRecords> cuts,
            Map<String, List<PropagatedChange>> changed, Map<String, String> employmentOf) {
        if (changed.isEmpty()) {
            return cuts;
        }
        Map<String, List<PropagatedChange>> byEmployment = new HashMap<>();
        changed.forEach((assignmentId, propagated) -> byEmployment.computeIfAbsent(employmentOf.get(assignmentId),
                any -> new ArrayList<>()).addAll(propagated));
        Map<String, CutRecords> all = new HashMap<>();
        cuts.forEach((id, cut) -> all.put(id, new CutRecords(cut.assignmentIds(), cut.others(),
                List.copyOf(byEmployment.getOrDefault(id, List.of())))));
        return all;
    }

    // Every check of an end comes before its first write.
    private void checkEnd(List<Employment> employments, LocalDate to) {
        // Only the end of the period counts, and it is the same for every employment.
        Set<Employer> checked = new HashSet<>();
        for (Employment employment : employments) {
            if (checked.add(employment.employer())) {
                employers.requireCovers(employment.employer(), employment.period().endingAt(to));
            }
        }
    }

    // The records that the end changed, by the ID of their employment. Without an end, there are none.
    private Map<String, CutRecords> writeEnd(List<Employment> employments, LocalDate to,
            Function<Employment, String> endReasonId, List<Assignment> rows, EndedOnStartChanges endings) {
        for (Employment employment : employments) {
            store.update(new Employment(employment.id(), employment.personId(), employment.userId(),
                    employment.employer(), employment.period().endingAt(to), employment.staffNumber(),
                    endReasonId.apply(employment), employment.source(), employment.continuesEmploymentId(),
                    employment.version()));
        }
        List<String> ids = employments.stream().map(Employment::id).toList();
        endTerms(ids, to);
        if (to == null) {
            return Map.of();
        }
        Map<String, List<Write>> others = new HashMap<>();
        ids.forEach(id -> others.put(id, new ArrayList<>()));
        List<String> removedRoles = new ArrayList<>();
        List<UnitRole> endedRoles = new ArrayList<>();
        Set<String> endedRoleIds = new HashSet<>();
        for (UnitRole role : unitRoles.findByEmployments(ids)) {
            if (!role.period().from().isBefore(to)) {
                removedRoles.add(role.id());
                others.get(role.employmentId()).add(Write.Removed.unitRole(role.id()));
            } else if (role.period().endsAfter(to)) {
                endedRoles.add(role.withPeriod(role.period().endingAt(to)));
                endedRoleIds.add(role.id());
            }
        }
        unitRoles.deleteAll(removedRoles);
        unitRoles.updateAll(endedRoles);
        if (!endedRoleIds.isEmpty()) {
            // The read gives the versions that the write counted up.
            List<UnitRole> read = unitRoles.findByEmployments(ids).stream()
                    .filter(role -> endedRoleIds.contains(role.id()))
                    .toList();
            Function<String, String> code = RefItemLookup.codes(refItems, read.stream().map(UnitRole::roleId));
            read.forEach(role -> others.get(role.employmentId()).add(new Write.OfUnitRole(false, "/end",
                    new UnitRoleService.View(role, code.apply(role.roleId())))));
        }
        Map<String, List<Assignment>> rowsById = rows.stream()
                .collect(Collectors.groupingBy(Assignment::assignmentId, LinkedHashMap::new, Collectors.toList()));
        CutRecords.cutLines(reportingLines, rowsById.keySet(), to).forEach((assignmentId, lines) ->
                others.get(rowsById.get(assignmentId).getFirst().employmentId()).addAll(lines));
        List<String> removedRows = new ArrayList<>();
        List<Assignment> endedRows = new ArrayList<>();
        for (Assignment row : rows) {
            if (!row.period().from().isBefore(to)) {
                removedRows.add(row.rowId());
            } else if (row.period().endsAfter(to)) {
                endedRows.add(row.withPeriod(row.period().endingAt(to)));
            }
        }
        endings.note(rows);
        assignments.deleteAll(removedRows);
        assignments.updateAll(endedRows);
        // An assignment that had a row on the date or later changed. With no row before the date, it is gone.
        Map<String, List<String>> cutAssignments = new HashMap<>();
        rowsById.forEach((assignmentId, ofAssignment) -> {
            String employmentId = ofAssignment.getFirst().employmentId();
            if (ofAssignment.stream().allMatch(row -> !row.period().from().isBefore(to))) {
                others.get(employmentId).add(Write.Removed.assignment(assignmentId));
            } else if (ofAssignment.stream().anyMatch(row -> row.period().endsAfter(to))) {
                cutAssignments.computeIfAbsent(employmentId, any -> new ArrayList<>()).add(assignmentId);
            }
        });
        Map<String, CutRecords> cuts = new HashMap<>();
        ids.forEach(id -> cuts.put(id, new CutRecords(cutAssignments.getOrDefault(id, List.of()), others.get(id),
                List.of())));
        return cuts;
    }

    private void endTerms(List<String> employmentIds, LocalDate to) {
        Map<String, List<EmploymentTerms>> terms = store.termsOf(employmentIds).stream()
                .collect(Collectors.groupingBy(EmploymentTerms::employmentId));
        List<String> removed = new ArrayList<>();
        List<EmploymentTerms> ended = new ArrayList<>();
        for (String id : employmentIds) {
            List<EmploymentTerms> of = terms.getOrDefault(id, List.of());
            if (to != null) {
                of.stream().filter(t -> !t.period().from().isBefore(to)).forEach(t -> removed.add(t.id()));
            }
            EmploymentTerms last = of.stream()
                    .filter(t -> to == null || t.period().from().isBefore(to))
                    .reduce((first, second) -> second)
                    .orElseThrow();
            ended.add(last.withPeriod(last.period().endingAt(to)));
        }
        store.deleteAllTerms(removed);
        store.updateAllTerms(ended);
    }

    /**
     * Returns an employment with all its terms over time.
     *
     * @param id the ID
     * @return the employment
     * @throws FuhitoException when the employment does not exist
     */
    public EmploymentView get(String id) {
        Employment employment = store.find(id)
                .orElseThrow(() -> FuhitoException.notFound("employment.not_found", Map.of("id", id)));
        return views(List.of(employment), Map.of(id, store.terms(id))).getFirst();
    }

    /**
     * Returns several employments with all their terms over time, as {@link #get} does for each, with one read
     * for all of them.
     *
     * @param ids the IDs of the employments
     * @return the employments that the realm has, by ID
     */
    Map<String, EmploymentView> getAll(Collection<String> ids) {
        Map<String, EmploymentView> found = new HashMap<>();
        views(store.findAll(ids)).forEach(view -> found.put(view.employment().id(), view));
        return found;
    }

    /**
     * The values of a list of employments. They are not checked yet. A value that is null keeps everything.
     *
     * @param staffNumber the staff number
     * @param employerId the ID of the org unit that employs
     * @param externalEmployer the code of the external employer that employs. An item that is no longer active
     *        counts too, because stored employments may still name it.
     * @param asOf a date as {@code YYYY-MM-DD} on which the employment holds
     * @param contractEndFrom the first date of a range as {@code YYYY-MM-DD}. The contract end in the terms of
     *        {@code asOf} is on it or later.
     * @param contractEndTo the first date after that range as {@code YYYY-MM-DD}
     * @param today the date of the terms when {@code asOf} is null
     */
    public record Search(String staffNumber, String employerId, String externalEmployer, String asOf,
            String contractEndFrom, String contractEndTo, LocalDate today) {

        /**
         * Makes a search that does not look at contracts.
         *
         * @param staffNumber the staff number
         * @param employerId the ID of the org unit that employs
         * @param asOf a date as {@code YYYY-MM-DD} on which the employment holds
         */
        public Search(String staffNumber, String employerId, String asOf) {
            this(staffNumber, employerId, null, asOf, null, null, null);
        }

        EmploymentStore.Search toStore(RefItemStore refItems) {
            LocalDate date = Checks.optionalDate("asOf", asOf);
            LocalDate from = Checks.optionalDate("contractEndFrom", contractEndFrom);
            LocalDate to = Checks.optionalDate("contractEndTo", contractEndTo);
            if (from != null && to != null && !to.isAfter(from)) {
                throw FuhitoException.invalid("invalid.period", Map.of("validFrom", contractEndFrom,
                        "validTo", contractEndTo));
            }
            String externalEmployerId = externalEmployer == null ? null
                    : refItems.findByCode(RefKind.EXTERNAL_EMPLOYER, externalEmployer).map(RefItem::id)
                            .orElseThrow(() -> FuhitoException.invalid("ref_item.unknown",
                                    Map.of("kind", RefKind.EXTERNAL_EMPLOYER.name(), "code", externalEmployer)));
            return new EmploymentStore.Search(staffNumber, employerId, externalEmployerId, date,
                    date == null ? today : date, from, to);
        }
    }

    /**
     * Lists a page of the employments that match a search, by ID, each with all its terms.
     *
     * @param search what to keep
     * @param page the part of the list to return
     * @param after the cursor after which the page starts, or null
     * @return the employments of the page
     * @throws FuhitoException when a value is bad, or the request gives a cursor and {@code first}
     */
    public List<EmploymentView> list(Search search, Page page, String after) {
        String afterId = after == null ? null : Cursor.decode(Cursor.EMPLOYMENTS, after).getFirst();
        return views(store.search(search.toStore(refItems), afterId, page.first(), page.max()));
    }

    private List<EmploymentView> views(List<Employment> employments) {
        return views(employments, store.termsOf(employments.stream().map(Employment::id).toList()).stream()
                .collect(Collectors.groupingBy(EmploymentTerms::employmentId)));
    }

    private List<EmploymentView> views(List<Employment> employments, Map<String, List<EmploymentTerms>> terms) {
        Function<String, String> code = RefItemLookup.codes(refItems, Stream.concat(
                employments.stream().flatMap(e -> Stream.of(e.employer().externalEmployerId(), e.endReasonId())),
                terms.values().stream().flatMap(List::stream)
                        .flatMap(t -> Stream.of(t.employmentTypeId(), t.gradeId(), t.leaveReasonId()))));
        return employments.stream()
                .map(e -> new EmploymentView(e, code.apply(e.employer().externalEmployerId()),
                        code.apply(e.endReasonId()), terms.getOrDefault(e.id(), List.of()).stream()
                                .map(t -> new EmploymentView.TermsView(t, code.apply(t.employmentTypeId()),
                                        code.apply(t.gradeId()), code.apply(t.leaveReasonId())))
                                .toList()))
                .toList();
    }

    /**
     * Counts the employments that match a search.
     *
     * @param search what to keep
     * @return the number of employments
     * @throws FuhitoException when a value is bad
     */
    public long count(Search search) {
        return store.count(search.toStore(refItems));
    }

    private RefItem usableItem(RefKind kind, String code, String currentId) {
        return code == null ? null : usable(kind, code, refItems.findByCode(kind, code), currentId);
    }

    private static RefItem usable(RefKind kind, String code, Optional<RefItem> found, String currentId) {
        return found.filter(item -> item.active() || item.id().equals(currentId))
                .orElseThrow(() -> FuhitoException.invalid("ref_item.unknown",
                        Map.of("kind", kind.name(), "code", code)));
    }

    private static String idOf(RefItem item) {
        return item == null ? null : item.id();
    }

    private static String newId() {
        return UUID.randomUUID().toString();
    }
}
