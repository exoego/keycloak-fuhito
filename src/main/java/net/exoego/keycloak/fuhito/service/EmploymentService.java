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
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.Employment;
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
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.PersonStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;
import net.exoego.keycloak.fuhito.store.UnitRoleStore;

/**
 * Operations on the periods of service of one realm.
 */
public class EmploymentService {

    private final AttributeRules attributeRules;
    private final Guards guards;
    private final PeriodOfServiceStore store;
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
     * @param store the storage of periods of service of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param assignments the storage of assignments of the realm
     * @param refItems the storage of reference items of the realm
     * @param people the storage of people of the realm
     * @param reportingLines the storage of reporting lines of the realm
     * @param unitRoles the storage of roles over org units of the realm
     * @param employers the rule that decides who employs a person
     */
    public EmploymentService(PeriodOfServiceStore store, ExternalIdStore externalIds, AssignmentStore assignments,
            RefItemStore refItems, PersonStore people, ReportingLineStore reportingLines, UnitRoleStore unitRoles,
            Employers employers) {
        this(store, externalIds, assignments, refItems, people, reportingLines, unitRoles, employers,
                AttributeRules.NONE);
    }

    /**
     * Creates the service with a check of free attributes.
     *
     * @param store the storage of periods of service of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param assignments the storage of assignments of the realm
     * @param refItems the storage of reference items of the realm
     * @param people the storage of people of the realm
     * @param reportingLines the storage of reporting lines of the realm
     * @param unitRoles the storage of roles over org units of the realm
     * @param employers the rule that decides who employs a person
     * @param attributeRules the check of free attributes against the definitions of the realm
     */
    public EmploymentService(PeriodOfServiceStore store, ExternalIdStore externalIds, AssignmentStore assignments,
            RefItemStore refItems, PersonStore people, ReportingLineStore reportingLines, UnitRoleStore unitRoles,
            Employers employers, AttributeRules attributeRules) {
        this(store, externalIds, assignments, refItems, people, reportingLines, unitRoles, employers, attributeRules,
                Guards.NONE);
    }

    private EmploymentService(PeriodOfServiceStore store, ExternalIdStore externalIds, AssignmentStore assignments,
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
    public EmploymentService withGuards(Guards checks) {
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
    EmploymentService rememberingReads() {
        return new EmploymentService(store, externalIds, assignments, refItems, people, reportingLines, unitRoles,
                new RememberedEmployers(employers), attributeRules.rememberingReads(), guards);
    }

    /**
     * Starts a period of service of a person.
     * A person can have several periods of service. A new one after an old one ended is a rehire.
     * A person has at most one period of service at one employer on a date.
     *
     * @param request the values of the request
     * @return the new period of service with its first terms
     * @throws FuhitoException when a value is bad, the person does not exist, the employer is not a legal entity or
     *         an active external employer, the request names both, or another person has the staff number at the
     *         same employer
     */
    public PeriodOfServiceView startPeriodOfService(NewPeriodOfService request) {
        return startPeriodOfService(request, null);
    }

    /**
     * Starts a period of service of a person that continues another period of service of the person, as a transfer
     * between employers does. The link is written with the new period of service, and it never changes.
     *
     * @param request the values of the request
     * @param continuesPeriodOfServiceId the ID of the period of service that the new one continues, or null
     * @return the new period of service with its first terms
     * @throws FuhitoException as {@link #startPeriodOfService(NewPeriodOfService)} does, and when the period of
     *         service to continue does not exist or is of another person
     */
    PeriodOfServiceView startPeriodOfService(NewPeriodOfService request, String continuesPeriodOfServiceId) {
        NewPeriodsOfService starts = new NewPeriodsOfService(
                new ExternalIdWrites(externalIds, ExternalId.ResourceKind.PERIOD_OF_SERVICE, guards));
        PeriodOfService started = starts.startPeriodOfService(request, continuesPeriodOfServiceId);
        findOverlap(store.findByPerson(started.personId()), started).ifPresent(e -> {
            throw e;
        });
        starts.insertNew();
        return getPeriodOfService(started.id());
    }

    /**
     * Starts new periods of service of one list of writes.
     *
     * @param ids finds the period of service that an ID of a system names
     * @return the new periods of service
     */
    NewPeriodsOfService newPeriodsOfService(ExternalIdWrites.Lookup ids) {
        return new NewPeriodsOfService(new ExternalIdWrites(externalIds, ExternalId.ResourceKind.PERIOD_OF_SERVICE, ids,
                guards));
    }

    /**
     * The new periods of service of one list of writes. Each one is checked against the stored periods of service and
     * the new ones before it. All of them are stored together.
     */
    final class NewPeriodsOfService {

        private final ExternalIdWrites ids;
        private final Map<String, Optional<Person>> persons = new HashMap<>();
        private final Employments employments = new Employments();
        private final Map<String, PeriodOfService> started = new LinkedHashMap<>();
        private final List<EmploymentTerms> terms = new ArrayList<>();
        private final List<ExternalId> rows = new ArrayList<>();
        private final List<String> inserted = new ArrayList<>();

        private NewPeriodsOfService(ExternalIdWrites ids) {
            this.ids = ids;
        }

        /**
         * Reads some people and the employments with some staff numbers, with one read for each.
         *
         * @param personIds the IDs of the people
         * @param staffNumbers the staff numbers
         */
        void readAhead(Collection<String> personIds, Collection<String> staffNumbers) {
            List<String> unreadPeople = personIds.stream().distinct().filter(id -> !persons.containsKey(id)).toList();
            unreadPeople.forEach(id -> persons.put(id, Optional.empty()));
            people.findAll(unreadPeople).forEach(person -> persons.put(person.id(), Optional.of(person)));
            employments.readAhead(staffNumbers);
        }

        /**
         * Finds a person.
         *
         * @param id the ID of the person
         * @return the person, or empty when the realm has none with the ID
         */
        Optional<Person> findPerson(String id) {
            return persons.computeIfAbsent(id, people::findById);
        }

        /**
         * Checks a new period of service as
         * {@link EmploymentService#startPeriodOfService(NewPeriodOfService, String)} does, and keeps it for
         * {@link #insertNew}.
         *
         * @param request the values of the request
         * @param continuesPeriodOfServiceId the ID of the period of service that the new one continues, or null
         * @return the new period of service
         */
        PeriodOfService startPeriodOfService(NewPeriodOfService request, String continuesPeriodOfServiceId) {
            Checks.requiredValue("body", request);
            String personId = Checks.requiredValue("personId", request.personId());
            LocalDate from = Checks.requiredDate("validFrom", request.validFrom());
            ValidPeriod period = Checks.validPeriod(from, Checks.optionalDate("validTo", request.validTo()));
            String staffNumber = Checks.optionalCode("staffNumber", request.staffNumber());
            TermsChange firstTerms = new TermsChange(request.validFrom(), request.employmentType(), request.grade(),
                    request.status(), request.leaveReason(), request.workPercent(), request.contractEndDate(),
                    request.attributes());
            EmploymentTerms first = buildTerms(newId(), null, period, firstTerms, null);
            Person person = findPerson(personId).orElseThrow(
                    () -> FuhitoException.invalidValue("period_of_service.person_unknown",
                            Map.of("personId", personId)));
            Employer employer = employers.employerOf(request.employerId(), request.externalEmployer(), from);
            employers.requireCovers(employer, period);
            Employment employment = employments.employmentOf(personId, employer, staffNumber);
            ExternalId.Pair externalId = ids.checkPair(null, request.source(), request.externalId());
            guards.masked().requireNone(personId, "staffNumber", staffNumber);
            guards.masked().requireNone(personId, "externalId", externalId);
            requireUnmasked(personId, first);
            if (continuesPeriodOfServiceId != null) {
                PeriodOfService previous = Optional.ofNullable(started.get(continuesPeriodOfServiceId))
                        .or(() -> store.findById(continuesPeriodOfServiceId))
                        .orElseThrow(() -> FuhitoException.invalidValue("period_of_service.continues_unknown",
                                Map.of("id", continuesPeriodOfServiceId)));
                requireSamePerson(continuesPeriodOfServiceId, previous.personId(), personId);
            }

            employments.keepNew(employment);
            PeriodOfService periodOfService = new PeriodOfService(newId(), employment.id(), personId, person.userId(),
                    employer, period, staffNumber, null, Checks.optionalCode("source", request.source()),
                    continuesPeriodOfServiceId, 1);
            started.put(periodOfService.id(), periodOfService);
            terms.add(first.copyForPeriod(first.id(), periodOfService.id(), first.period()));
            ids.forNew(periodOfService.id(), externalId).ifPresent(rows::add);
            return periodOfService;
        }

        /**
         * Gives a new period of service that is not stored yet the reason of its end. The period of service keeps its
         * period, as {@link EmploymentService#endPeriodOfService} keeps it on the last date of the period.
         *
         * @param id the ID of the new period of service
         * @param endReason the code of the end reason
         * @throws FuhitoException when the realm has no active end reason with the code
         */
        void endReason(String id, String endReason) {
            PeriodOfService periodOfService = started.get(id);
            String reasonId = usableItem(RefKind.END_REASON, endReason, null).id();
            started.put(id, new PeriodOfService(id, periodOfService.employmentId(), periodOfService.personId(),
                    periodOfService.userId(), periodOfService.employer(), periodOfService.period(),
                    periodOfService.staffNumber(), reasonId, periodOfService.source(),
                    periodOfService.continuesPeriodOfServiceId(), periodOfService.version()));
        }

        /**
         * Stores the new periods of service that are not stored yet, with their terms and their IDs of other systems.
         */
        void insertNew() {
            employments.insertNew();
            store.insertAll(List.copyOf(started.values()));
            terms.forEach(store::insertTerms);
            externalIds.insertAll(List.copyOf(rows));
            inserted.addAll(started.keySet());
            started.clear();
            terms.clear();
            rows.clear();
        }

        /**
         * Reads the new periods of service that {@link #insertNew} stored, with one read for all of them.
         *
         * @return the periods of service, by ID
         */
        Map<String, PeriodOfServiceView> readViews() {
            return getAll(inserted);
        }
    }

    /**
     * Replaces the terms of a period of service from a date. The period of service itself does not change.
     * The change lasts until the next change that is already stored, or until the period of service ends.
     * A change on the first date of stored terms corrects those terms.
     * A leave of absence is a change of the status to {@code ON_LEAVE}, and the return is a change back.
     *
     * @param id the ID of the period of service
     * @param request the new terms and their first date
     * @return the period of service with all its terms
     * @throws FuhitoException when the period of service does not exist on the date or a value is bad
     */
    public PeriodOfServiceView changeTerms(String id, TermsChange request) {
        Checks.requiredValue("body", request);
        LocalDate from = Checks.requiredDate("validFrom", request.validFrom());
        String personId = getPeriodOfService(id).periodOfService().personId();
        EmploymentTerms current = store.termsOf(id).stream()
                .filter(t -> t.period().containsDate(from))
                .findFirst()
                .orElseThrow(() -> FuhitoException.notFound("period_of_service.not_valid_on",
                        Map.of("id", id, "date", from.toString())));

        if (current.period().from().equals(from)) {
            EmploymentTerms corrected = buildTerms(current.id(), id, current.period(), request, current);
            requireUnmasked(personId, corrected);
            store.updateTerms(corrected);
        } else {
            List<ValidPeriod> parts = current.period().splitAt(from);
            // Build the new terms first, so that a bad value fails before anything is written.
            EmploymentTerms next = buildTerms(newId(), id, parts.get(1), request, current);
            requireUnmasked(personId, next);
            store.updateTerms(current.withPeriod(parts.getFirst()));
            store.insertTerms(next);
        }
        return getPeriodOfService(id);
    }

    private void requireUnmasked(String personId, EmploymentTerms terms) {
        guards.masked().requireNone(personId, "leaveReason", terms.leaveReasonId());
        guards.masked().requireNone(personId, "attributes", terms.attributes());
    }

    // Terms may keep a reference item that was deactivated after they got it.
    private EmploymentTerms buildTerms(String termsId, String periodOfServiceId, ValidPeriod period, TermsChange values,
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
        return new EmploymentTerms(termsId, periodOfServiceId, period, idOf(employmentType), idOf(grade), status,
                idOf(leaveReason), Checks.optionalPercent("workPercent", values.workPercent()), contractEnd,
                attributeRules.checkAttributes(AttributeDefinition.Target.EMPLOYMENT_TERMS, values.attributes()));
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
            throw FuhitoException.dataConflict("employment.staff_number_taken", Map.of("staffNumber", staffNumber));
        }
    }

    /**
     * Requires that a row of an import gives the staff number of a stored period of service. The number belongs to
     * the employment, which a period of service keeps.
     *
     * @param periodOfService the stored period of service
     * @param staffNumber the staff number of the row, or null for a row that clears it
     * @param externalId the external ID of the row, for the error
     * @throws FuhitoException when the number differs. For a masked person, the error is the one of the mask.
     */
    void requireStaffNumber(PeriodOfService periodOfService, String staffNumber, String externalId) {
        String number = Checks.optionalCode("staffNumber", staffNumber);
        if (!Objects.equals(number, periodOfService.staffNumber())) {
            guards.masked().requireNone(periodOfService.personId(), "staffNumber", number);
            throw FuhitoException.dataConflict("import.staff_number_mismatch", Map.of("externalId", externalId));
        }
    }

    /**
     * The employments that new periods of service join, found by the staff number. A period of service with the
     * number of an employment of its person at its employer joins that employment. A period of service with no number
     * gets a new employment.
     */
    private final class Employments {

        // Each employer gives its own numbers, so two of them may give the same number to two people.
        private final Map<String, List<Employment>> byNumber = new HashMap<>();
        private final Map<String, Employment> made = new LinkedHashMap<>();

        void readAhead(Collection<String> staffNumbers) {
            List<String> unread = staffNumbers.stream().filter(Objects::nonNull).distinct()
                    .filter(number -> !byNumber.containsKey(number)).toList();
            unread.forEach(number -> byNumber.put(number, new ArrayList<>()));
            store.employmentsWithStaffNumbers(unread).forEach(e -> byNumber.get(e.staffNumber()).add(e));
        }

        // Fails when another person has the number at the employer.
        Employment employmentOf(String personId, Employer employer, String staffNumber) {
            if (staffNumber == null) {
                return new Employment(newId(), personId, employer, null);
            }
            readAhead(List.of(staffNumber));
            List<Employment> holders = byNumber.get(staffNumber);
            Optional<Employment> found = holders.stream().filter(e -> employer.equals(e.employer())).findFirst();
            requireOwnStaffNumber(staffNumber, personId, found.map(Employment::personId).stream().toList());
            return found.orElseGet(() -> new Employment(newId(), personId, employer, staffNumber));
        }

        // A new employment is stored once a period of service that passed its checks joins it.
        void keepNew(Employment employment) {
            boolean known = employment.staffNumber() != null && byNumber.get(employment.staffNumber()).stream()
                    .anyMatch(e -> e.id().equals(employment.id()));
            if (!known && made.putIfAbsent(employment.id(), employment) == null && employment.staffNumber() != null) {
                byNumber.get(employment.staffNumber()).add(employment);
            }
        }

        void insertNew() {
            store.insertEmployments(List.copyOf(made.values()));
            made.clear();
        }
    }

    /**
     * Requires that a period of service continues only a period of service of the same person.
     *
     * @param continuesPeriodOfServiceId the ID of the period of service that it continues
     * @param previousPersonId the ID of the person of that period of service
     * @param personId the ID of the person of the period of service that continues it
     * @throws FuhitoException when they are two people
     */
    static void requireSamePerson(String continuesPeriodOfServiceId, String previousPersonId, String personId) {
        if (!previousPersonId.equals(personId)) {
            throw FuhitoException.invalidValue("period_of_service.continues_other", Map.of("id",
                    continuesPeriodOfServiceId));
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
            throw FuhitoException.invalidValue("period_of_service.leave_reason_not_on_leave",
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
            throw FuhitoException.invalidValue("period_of_service.contract_end_before_terms",
                    Map.of("contractEndDate", contractEnd.toString(), "validFrom", from.toString()));
        }
    }

    /**
     * A period of service after an end, and the records of it that the end changed.
     *
     * @param view the period of service with all its terms
     * @param cut the assignments, the roles over org units, and the reporting lines of the period of service that the
     *        end ended on its date or removed
     */
    public record Ended(PeriodOfServiceView view, CutRecords cut) {
    }

    /**
     * Sets the end of a period of service.
     * An earlier end is how a person leaves. It also ends the terms, the assignments, and the roles over org units
     * on that date, and removes stored changes that would start on or after it.
     * A later end extends a fixed-term period of service and its last terms. It does not extend assignments.
     * A later end cannot pass the start of a period of service that continues this one.
     *
     * @param id the ID of the period of service
     * @param validTo the first date on which the period of service no longer holds, as {@code YYYY-MM-DD}
     * @param endReason the code of the end reason, or null
     * @return the period of service with all its terms, and the records of it that the end changed
     * @throws FuhitoException when the date is not after the start of the period of service, a value is bad, the period
     *         of service would hold on the start of a period of service that continues it or share a date with
     *         another period of service of the person at the same employer, or the request gives a masked person a
     *         reason
     */
    public Ended endPeriodOfService(String id, String validTo, String endReason) {
        return endPeriodOfService(id, validTo, endReason, true);
    }

    /**
     * Sets the end of a period of service, as {@link #endPeriodOfService(String, String, String)} does.
     *
     * @param id the ID of the period of service
     * @param validTo the first date on which the period of service no longer holds, as {@code YYYY-MM-DD}
     * @param endReason the code of the end reason, or null
     * @param checkOthers false when the caller checks the other periods of service of the person itself, those that
     *        continue this one and those at the same employer
     * @return the period of service with all its terms, and the records of it that the end changed
     * @throws FuhitoException as {@link #endPeriodOfService(String, String, String)} does
     */
    Ended endPeriodOfService(String id, String validTo, String endReason, boolean checkOthers) {
        LocalDate to = Checks.requiredDate("validTo", validTo);
        PeriodOfService periodOfService = getPeriodOfService(id).periodOfService();
        if (!to.isAfter(periodOfService.period().from())) {
            throw FuhitoException.notFound("period_of_service.not_valid_on", Map.of("id", id, "date", validTo));
        }
        RefItem reason = usableItem(RefKind.END_REASON, endReason, periodOfService.endReasonId());
        guards.masked().requireNone(periodOfService.personId(), "endReason", reason);
        if (checkOthers) {
            requireEndsByNext(periodOfService, to);
            requireNoOverlap(periodOfService, to);
        }
        CutRecords cut = setEnd(List.of(periodOfService), to, any -> idOf(reason)).get(id);
        return new Ended(getPeriodOfService(id), cut);
    }

    /**
     * Ends some periods of service on one date in one write, as
     * {@link #endPeriodOfService(String, String, String)} does for each. Each keeps its end reason.
     *
     * @param ids the IDs of periods of service that start before the date and hold on it
     * @param to the date
     * @return the periods of service with all their terms, and the records of each that the end changed, in the order
     *         of the IDs
     * @throws FuhitoException when an employer does not exist until the end
     */
    List<Ended> endAll(List<String> ids, LocalDate to) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<String, CutRecords> cuts = setEnd(store.findAll(ids), to, PeriodOfService::endReasonId);
        Map<String, PeriodOfServiceView> ended = getAll(ids);
        return ids.stream().map(id -> new Ended(ended.get(id), cuts.get(id))).toList();
    }

    /**
     * Finds the periods of service that continue some periods of service. Such a period of service is of the same
     * person.
     *
     * @param periodsOfService the periods of service that others may continue
     * @return the periods of service that continue one of them
     */
    List<PeriodOfService> findContinuing(Collection<PeriodOfService> periodsOfService) {
        Set<String> ids = periodsOfService.stream().map(PeriodOfService::id).collect(Collectors.toSet());
        Set<String> personIds = periodsOfService.stream().map(PeriodOfService::personId).collect(Collectors.toSet());
        return store.findByPeople(personIds).stream()
                .filter(periodOfService -> ids.contains(periodOfService.continuesPeriodOfServiceId()))
                .toList();
    }

    /**
     * Finds another period of service of the same person at the same employer that shares a date with one. A person
     * has at most one period of service at one employer on a date. Two periods of service of which one continues the
     * other do not count, as their own rule {@code period_of_service.continues_holds} covers them.
     *
     * @param periodsOfService the periods of service of the person, with or without the one
     * @param periodOfService the period of service with its new dates
     * @return the error that names the other period of service, or empty
     */
    static Optional<FuhitoException> findOverlap(Collection<PeriodOfService> periodsOfService,
            PeriodOfService periodOfService) {
        return periodsOfService.stream()
                .filter(other -> !other.id().equals(periodOfService.id())
                        && !other.id().equals(periodOfService.continuesPeriodOfServiceId())
                        && !periodOfService.id().equals(other.continuesPeriodOfServiceId())
                        && other.personId().equals(periodOfService.personId())
                        && other.employer().equals(periodOfService.employer())
                        && other.period().overlapsPeriod(periodOfService.period()))
                .findFirst()
                .map(other -> FuhitoException.dataConflict("period_of_service.overlap", Map.of("id", other.id())));
    }

    /**
     * Checks that a period of service ends by the start of a period of service that continues it.
     *
     * @param id the ID of the period of service
     * @param period the period of the period of service
     * @param from the start of the period of service that continues it
     * @return the error when the period of service still holds on that start
     */
    static Optional<FuhitoException> stillHolds(String id, ValidPeriod period, LocalDate from) {
        if (!period.endsAfter(from)) {
            return Optional.empty();
        }
        return Optional.of(FuhitoException.dataConflict("period_of_service.continues_holds",
                Map.of("id", id, "date", from.toString())));
    }

    // Only a later end or no end can make the period of service hold on the start of one that continues it.
    private void requireEndsByNext(PeriodOfService periodOfService, LocalDate to) {
        LocalDate stored = periodOfService.period().to();
        if (stored == null || (to != null && !to.isAfter(stored))) {
            return;
        }
        ValidPeriod period = periodOfService.period().endingAt(to);
        for (PeriodOfService next : findContinuing(List.of(periodOfService))) {
            stillHolds(periodOfService.id(), period, next.period().from()).ifPresent(e -> {
                throw e;
            });
        }
    }

    /**
     * What a transfer wrote.
     *
     * @param ended the period of service at the old employer, with its end
     * @param started the period of service at the new employer
     * @param assignmentIds the IDs of the assignments that the new period of service got
     * @param reportingLines the reporting lines that the new assignments got
     * @param unitRoles the roles over org units that the new period of service got
     * @param cut the records of the old period of service that the end ended on the date or removed
     */
    public record Transfer(PeriodOfServiceView ended, PeriodOfServiceView started, List<String> assignmentIds,
            List<ReportingLine> reportingLines, List<UnitRoleService.View> unitRoles, CutRecords cut) {
    }

    /**
     * Moves a person to another employer on a date, in one write.
     * The period of service ends on the date, and a new period of service at the new employer starts on the same date.
     * The new period of service gets the terms, the assignments, the reporting lines, and the roles over org units of
     * the old one from the date on. These are the ones that hold on the date and the ones that were stored for a later
     * date.
     * It names the old period of service as the one that it continues. It keeps the end of the old one, and the new
     * employer must exist until that end. The new terms keep their contract end, which must not be before their
     * start.
     *
     * @param id the ID of the period of service to end
     * @param request the new employer, the date, and the new staff number
     * @return the two periods of service and what the new one got
     * @throws FuhitoException when the period of service has an external employer or does not hold on the day before
     *         and on the date, its terms of the date have a contract that ends before the date, the new employer is not
     *         a legal entity, is the old one, or ends before the new period of service, or a value is bad
     */
    public Transfer transferPeriodOfService(String id, TransferRequest request) {
        Checks.requiredValue("body", request);
        LocalDate date = Checks.requiredDate("validFrom", request.validFrom());
        PeriodOfService old = getPeriodOfService(id).periodOfService();
        // A move from an agency to direct employment is the end of one period of service and the start of another.
        if (old.employer().isExternal()) {
            throw FuhitoException.invalidValue("period_of_service.transfer_external", Map.of("id", id));
        }
        if (!old.period().containsDate(date) || date.equals(old.period().from())) {
            throw FuhitoException.notFound("period_of_service.not_valid_on", Map.of("id", id, "date", request.validFrom(
                    )));
        }
        Employer employer = employers.employerOf(Checks.requiredValue("employerId", request.employerId()), null, date);
        return transferMoves(List.of(new Move(old, request.staffNumber())), employer, date, request.endReason())
                .getFirst();
    }

    /**
     * Moves every person of one employer to another employer on a date, in one write.
     * It is a transfer of each period of service that holds on the day before and on the date.
     * A period of service that starts on the date or later is not moved. Both employers are legal entities, so an
     * period of service with an external employer is never moved. A request that moves nobody gets the same checks.
     *
     * @param request the two employers, the date, and the staff numbers
     * @return what each transfer wrote, in the order of the first dates of the old periods of service
     * @throws FuhitoException when a value is bad, an employer is not a legal entity on the date, both employers are
     *         the same, the realm has no active end reason with the code, a staff number names a period of service that
     *         is not moved, or one transfer cannot happen
     */
    public List<Transfer> transferAll(TransferAllRequest request) {
        Checks.requiredValue("body", request);
        String fromEmployerId = Checks.requiredValue("fromEmployerId", request.fromEmployerId());
        String toEmployerId = Checks.requiredValue("toEmployerId", request.toEmployerId());
        LocalDate date = Checks.requiredDate("validFrom", request.validFrom());
        Employer from = employers.employerOf(fromEmployerId, null, date);
        Employer to = employers.employerOf(toEmployerId, null, date);
        if (from.equals(to)) {
            throw FuhitoException.invalidValue("period_of_service.same_employer", Map.of("employerId", toEmployerId));
        }
        List<PeriodOfService> moving = store.findByEmployer(fromEmployerId).stream()
                .filter(e -> e.period().containsDate(date) && e.period().from().isBefore(date))
                .toList();
        Map<String, String> staffNumbers = request.staffNumbers() == null ? Map.of() : request.staffNumbers();
        Set<String> movingIds = moving.stream().map(PeriodOfService::id).collect(Collectors.toSet());
        for (String id : staffNumbers.keySet()) {
            if (!movingIds.contains(id)) {
                throw FuhitoException.invalidValue("period_of_service.not_transferred",
                        Map.of("id", id, "date", request.validFrom()));
            }
        }
        if (moving.isEmpty()) {
            // Each move checks the reason itself, as a period of service may keep an inactive reason that it has.
            usableItem(RefKind.END_REASON, request.endReason(), null);
            return List.of();
        }
        List<Move> moves = moving.stream()
                .map(periodOfService -> new Move(periodOfService, staffNumbers.containsKey(periodOfService.id())
                        ? staffNumbers.get(periodOfService.id())
                        : request.keepStaffNumbers() ? periodOfService.staffNumber() : null))
                .toList();
        return transferMoves(moves, to, date, request.endReason());
    }

    private record Move(PeriodOfService periodOfService, String staffNumber) {
    }

    // What the periods of service have from the date on, read before the end cuts it and removes what would start
    // later. The rows of an assignment are all there, also the ones that end before the date.
    private record Holding(Map<String, List<EmploymentTerms>> terms, Map<String, List<Assignment>> rows,
            Map<String, List<UnitRole>> roles, Map<String, List<ReportingLine>> lines) {
    }

    // What the new period of service of a transfer gets. Gone has each old resource that the end removes, with its
    // copy, by kind.
    private record Copy(PeriodOfService started, List<EmploymentTerms> terms, List<Assignment> rows,
            List<String> assignmentIds, List<ReportingLine> lines, List<UnitRole> roles,
            Map<ExternalId.ResourceKind, Map<String, String>> gone) {
    }

    // Every check comes before the first write.
    private List<Transfer> transferMoves(List<Move> moves, Employer employer, LocalDate date, String endReason) {
        Optional<RefItem> reason = Optional.ofNullable(endReason)
                .flatMap(code -> refItems.findByCode(RefKind.END_REASON, code));
        List<String> ids = moves.stream().map(move -> move.periodOfService().id()).toList();
        Holding holding = readHolding(ids, date);
        Employments employments = new Employments();
        List<Employment> joined = checkMoves(moves, employer, date, holding, endReason, reason, employments);
        String reasonId = reason.map(RefItem::id).orElse(null);
        moves.forEach(move -> {
            guards.masked().requireNone(move.periodOfService().personId(), "staffNumber", move.staffNumber());
            guards.masked().requireNone(move.periodOfService().personId(), "endReason", reasonId);
        });
        // Each old assignment becomes one new assignment, with every period from the date on.
        Map<String, String> newAssignmentIds = new HashMap<>();
        holding.rows().values().stream()
                .flatMap(List::stream)
                .filter(row -> row.period().endsAfter(date))
                .forEach(row -> newAssignmentIds.computeIfAbsent(row.assignmentId(), oldId -> newId()));
        List<Copy> copies = new ArrayList<>();
        for (int i = 0; i < moves.size(); i++) {
            PeriodOfService old = moves.get(i).periodOfService();
            copies.add(copyHolding(old, new PeriodOfService(newId(), joined.get(i).id(), old.personId(), old.userId(),
                    employer, periodFrom(date, old.period()), joined.get(i).staffNumber(), null, null, old.id(), 1),
                    date, holding, newAssignmentIds));
        }

        List<PeriodOfService> olds = moves.stream().map(Move::periodOfService).toList();
        List<Assignment> rows = holding.rows().values().stream().flatMap(List::stream).toList();
        checkEnd(olds, date);

        // The end removes these old resources, so their copies take their external IDs and an import still finds them.
        Map<ExternalId.ResourceKind, Map<String, String>> gone = new EnumMap<>(ExternalId.ResourceKind.class);
        copies.forEach(copy -> copy.gone().forEach((kind, copyIds) ->
                gone.computeIfAbsent(kind, any -> new HashMap<>()).putAll(copyIds)));
        externalIds.moveAll(gone);
        EndedOnStartChanges endings = new EndedOnStartChanges(assignments);
        Map<String, CutRecords> ended = writeEnd(olds, date, any -> reasonId, rows, endings);
        employments.insertNew();
        store.insertAll(copies.stream().map(Copy::started).toList());
        copies.forEach(copy -> copy.terms().forEach(store::insertTerms));
        List<Assignment> copiedRows = copies.stream().flatMap(copy -> copy.rows().stream()).toList();
        assignments.insertAll(copiedRows);
        endings.noteNew(copiedRows);
        copies.forEach(copy -> copy.lines().forEach(reportingLines::insertNew));
        unitRoles.insertAll(copies.stream().flatMap(copy -> copy.roles().stream()).toList());
        // A copy belongs to the transfer of the period of service that it copies.
        Map<String, String> periodOfServiceOf = periodOfServiceOf(rows);
        copies.forEach(copy -> copy.rows().forEach(row -> periodOfServiceOf.put(row.assignmentId(),
                copy.started().continuesPeriodOfServiceId())));
        Map<String, CutRecords> cuts = withPropagated(ended, endings.changedBy(), periodOfServiceOf);

        List<String> both = new ArrayList<>(ids);
        copies.forEach(copy -> both.add(copy.started().id()));
        Map<String, PeriodOfServiceView> views = toViews(store.findAll(both)).stream()
                .collect(Collectors.toMap(view -> view.periodOfService().id(), Function.identity()));
        Function<String, String> code = RefItemLookup.codeLookup(refItems, copies.stream()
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
    private List<Employment> checkMoves(List<Move> moves, Employer employer, LocalDate date, Holding holding,
            String endReason, Optional<RefItem> reason, Employments employments) {
        employments.readAhead(moves.stream().map(Move::staffNumber).filter(Objects::nonNull).toList());
        Consumer<ValidPeriod> covers = employers.coverageCheck(employer);
        List<Employment> joined = new ArrayList<>();
        // The new periods of service join the others of their people, so two moves of one person count too.
        List<PeriodOfService> held = new ArrayList<>(store.findByPeople(moves.stream()
                .map(move -> move.periodOfService().personId()).toList()));
        for (Move move : moves) {
            PeriodOfService old = move.periodOfService();
            if (employer.equals(old.employer())) {
                throw FuhitoException.invalidValue("period_of_service.same_employer",
                        Map.of("employerId", employer.legalEntityId()));
            }
            holding.terms().getOrDefault(old.id(), List.of())
                    .forEach(terms -> requireContractEnd(terms.contractEndDate(),
                            periodFrom(date, terms.period()).from()));
            covers.accept(periodFrom(date, old.period()));
            PeriodOfService moved = new PeriodOfService(old.id() + "-moved", null, old.personId(), null, employer,
                    periodFrom(date, old.period()), null, null, null, null, 1);
            findOverlap(held, moved).ifPresent(e -> {
                throw e;
            });
            held.add(moved);
            Employment employment = employments.employmentOf(old.personId(), employer,
                    Checks.optionalCode("staffNumber", move.staffNumber()));
            employments.keepNew(employment);
            joined.add(employment);
            if (endReason != null) {
                requireUsable(RefKind.END_REASON, endReason, reason, old.endReasonId());
            }
        }
        return joined;
    }

    private Holding readHolding(List<String> periodOfServiceIds, LocalDate date) {
        Map<String, List<Assignment>> rows = assignments.rowsOfPeriodsOfService(periodOfServiceIds).stream()
                .collect(Collectors.groupingBy(Assignment::periodOfServiceId));
        Set<String> assignmentIds = rows.values().stream()
                .flatMap(List::stream)
                .filter(row -> row.period().endsAfter(date))
                .map(Assignment::assignmentId)
                .collect(Collectors.toSet());
        return new Holding(
                store.termsOf(periodOfServiceIds).stream()
                        .filter(t -> t.period().endsAfter(date))
                        .collect(Collectors.groupingBy(EmploymentTerms::periodOfServiceId)),
                rows,
                unitRoles.findByPeriodsOfService(periodOfServiceIds).stream()
                        .filter(role -> role.period().endsAfter(date))
                        .collect(Collectors.groupingBy(UnitRole::periodOfServiceId)),
                reportingLines.findByAssignments(assignmentIds).stream()
                        .filter(line -> line.period().endsAfter(date))
                        .collect(Collectors.groupingBy(ReportingLine::assignmentId)));
    }

    private Copy copyHolding(PeriodOfService old, PeriodOfService started, LocalDate date, Holding holding,
            Map<String, String> newAssignmentIds) {
        List<EmploymentTerms> terms = holding.terms().getOrDefault(old.id(), List.of()).stream()
                .map(t -> t.copyForPeriod(newId(), started.id(), periodFrom(date, t.period())))
                .toList();
        List<Assignment> all = holding.rows().getOrDefault(old.id(), List.of());
        List<Assignment> moved = all.stream().filter(row -> row.period().endsAfter(date)).toList();
        // An assignment that started before the date stays with its history. The end removes any other one.
        Set<String> kept = all.stream()
                .filter(row -> row.period().from().isBefore(date))
                .map(Assignment::assignmentId)
                .collect(Collectors.toSet());
        Map<String, String> ofPeriodOfService = new LinkedHashMap<>();
        moved.forEach(row -> ofPeriodOfService.put(row.assignmentId(), newAssignmentIds.get(row.assignmentId())));
        Map<String, String> goneAssignments = new HashMap<>(ofPeriodOfService);
        goneAssignments.keySet().removeAll(kept);
        // A copy of an assignment that the end removed takes the system that made it.
        List<Assignment> rows = moved.stream().map(row -> new Assignment(newId(),
                newAssignmentIds.get(row.assignmentId()), started.id(), row.orgUnitId(), periodFrom(date, row.period()),
                row.jobTitleId(), row.occupationId(), row.kindId(), row.workLocationId(), row.costCenterId(),
                row.head(), row.primary(), row.allocationPercent(), row.displayOrder(), row.attributes(),
                kept.contains(row.assignmentId()) ? null : row.source(), 1)).toList();
        List<ReportingLine> oldLines = ofPeriodOfService.keySet().stream()
                .flatMap(oldId -> holding.lines().getOrDefault(oldId, List.of()).stream())
                .toList();
        List<ReportingLine> lines = oldLines.stream()
                .map(line -> new ReportingLine(newId(), newAssignmentIds.get(line.assignmentId()),
                        line.managerPersonId(), line.managerUserId(), line.kind(), periodFrom(date, line.period()), 1))
                .toList();
        List<UnitRole> oldRoles = holding.roles().getOrDefault(old.id(), List.of());
        List<UnitRole> roles = oldRoles.stream()
                .map(role -> new UnitRole(newId(), started.id(), started.personId(), started.userId(),
                        role.orgUnitId(), role.roleId(), role.includesDescendants(), periodFrom(date, role.period()),
                        1))
                .toList();
        return new Copy(started, terms, rows, List.copyOf(ofPeriodOfService.values()), lines, roles, Map.of(
                ExternalId.ResourceKind.ASSIGNMENT, goneAssignments,
                ExternalId.ResourceKind.REPORTING_LINE,
                goneIds(oldLines, lines, ReportingLine::id, ReportingLine::period, date),
                ExternalId.ResourceKind.UNIT_ROLE, goneIds(oldRoles, roles, UnitRole::id, UnitRole::period, date)));
    }

    // The end removes what starts on the date or later. A line and a role that hold before it stay, with their
    // external IDs.
    private static <T> Map<String, String> goneIds(List<T> old, List<T> copies, Function<T, String> idOf,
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
    private static ValidPeriod periodFrom(LocalDate date, ValidPeriod period) {
        return new ValidPeriod(period.from().isAfter(date) ? period.from() : date, period.to());
    }

    /**
     * Removes the end of a period of service, for example to take back a resignation.
     * The last terms get no end either. Assignments stay as they are.
     * A period of service that another one continues keeps its end.
     *
     * @param id the ID of the period of service
     * @return the period of service with all its terms
     * @throws FuhitoException when the period of service does not exist, another period of service continues it, or
     *         it would share a date with another period of service of the person at the same employer
     */
    public PeriodOfServiceView removeEnd(String id) {
        return removeEnd(id, true);
    }

    /**
     * Removes the end of a period of service, as {@link #removeEnd(String)} does.
     *
     * @param id the ID of the period of service
     * @param checkOthers false when the caller checks the periods of service of the person at the same employer
     *        itself
     * @return the period of service with all its terms
     * @throws FuhitoException as {@link #removeEnd(String)} does
     */
    PeriodOfServiceView removeEnd(String id, boolean checkOthers) {
        PeriodOfService periodOfService = getPeriodOfService(id).periodOfService();
        requireEndsByNext(periodOfService, null);
        if (checkOthers) {
            requireNoOverlap(periodOfService, null);
        }
        setEnd(List.of(periodOfService), null, any -> null);
        return getPeriodOfService(id);
    }

    // Only a later end or no end can make the period of service share a date with another one.
    private void requireNoOverlap(PeriodOfService periodOfService, LocalDate to) {
        LocalDate stored = periodOfService.period().to();
        if (stored == null || (to != null && !to.isAfter(stored))) {
            return;
        }
        PeriodOfService longer = new PeriodOfService(periodOfService.id(), periodOfService.employmentId(),
                periodOfService.personId(), periodOfService.userId(), periodOfService.employer(),
                periodOfService.period().endingAt(to), periodOfService.staffNumber(), periodOfService.endReasonId(),
                periodOfService.source(), periodOfService.continuesPeriodOfServiceId(), periodOfService.version());
        findOverlap(store.findByPerson(periodOfService.personId()), longer).ifPresent(e -> {
            throw e;
        });
    }

    private Map<String, CutRecords> setEnd(List<PeriodOfService> periodsOfService, LocalDate to,
            Function<PeriodOfService, String> endReasonId) {
        checkEnd(periodsOfService, to);
        List<Assignment> rows = to == null ? List.of()
                : assignments.rowsOfPeriodsOfService(periodsOfService.stream().map(PeriodOfService::id).toList());
        EndedOnStartChanges endings = new EndedOnStartChanges(assignments);
        Map<String, CutRecords> cuts = writeEnd(periodsOfService, to, endReasonId, rows, endings);
        return withPropagated(cuts, endings.changedBy(), periodOfServiceOf(rows));
    }

    private static Map<String, String> periodOfServiceOf(List<Assignment> rows) {
        Map<String, String> periodOfServiceOf = new HashMap<>();
        rows.forEach(row -> periodOfServiceOf.put(row.assignmentId(), row.periodOfServiceId()));
        return periodOfServiceOf;
    }

    // The records of each end get the propagated changes that the assignments of its period of service caused.
    private static Map<String, CutRecords> withPropagated(Map<String, CutRecords> cuts,
            Map<String, List<PropagatedChange>> changed, Map<String, String> periodOfServiceOf) {
        if (changed.isEmpty()) {
            return cuts;
        }
        Map<String, List<PropagatedChange>> byPeriodOfService = new HashMap<>();
        changed.forEach((assignmentId, propagated) -> byPeriodOfService.computeIfAbsent(periodOfServiceOf.get(
                assignmentId), any -> new ArrayList<>()).addAll(propagated));
        Map<String, CutRecords> all = new HashMap<>();
        cuts.forEach((id, cut) -> all.put(id, new CutRecords(cut.assignmentIds(), cut.others(),
                List.copyOf(byPeriodOfService.getOrDefault(id, List.of())))));
        return all;
    }

    // Every check of an end comes before its first write.
    private void checkEnd(List<PeriodOfService> periodsOfService, LocalDate to) {
        // Only the end of the period counts, and it is the same for every period of service.
        Set<Employer> checked = new HashSet<>();
        for (PeriodOfService periodOfService : periodsOfService) {
            if (checked.add(periodOfService.employer())) {
                employers.requireCovers(periodOfService.employer(), periodOfService.period().endingAt(to));
            }
        }
    }

    // The records that the end changed, by the ID of their period of service. Without an end, there are none.
    private Map<String, CutRecords> writeEnd(List<PeriodOfService> periodsOfService, LocalDate to,
            Function<PeriodOfService, String> endReasonId, List<Assignment> rows, EndedOnStartChanges endings) {
        for (PeriodOfService periodOfService : periodsOfService) {
            store.updateExisting(new PeriodOfService(periodOfService.id(), periodOfService.employmentId(),
                    periodOfService.personId(), periodOfService.userId(), periodOfService.employer(),
                    periodOfService.period().endingAt(to), periodOfService.staffNumber(),
                    endReasonId.apply(periodOfService), periodOfService.source(),
                    periodOfService.continuesPeriodOfServiceId(), periodOfService.version()));
        }
        List<String> ids = periodsOfService.stream().map(PeriodOfService::id).toList();
        endTerms(ids, to);
        if (to == null) {
            return Map.of();
        }
        Map<String, List<Write>> others = new HashMap<>();
        ids.forEach(id -> others.put(id, new ArrayList<>()));
        List<String> removedRoles = new ArrayList<>();
        List<UnitRole> endedRoles = new ArrayList<>();
        Set<String> endedRoleIds = new HashSet<>();
        for (UnitRole role : unitRoles.findByPeriodsOfService(ids)) {
            if (!role.period().from().isBefore(to)) {
                removedRoles.add(role.id());
                others.get(role.periodOfServiceId()).add(Write.Removed.ofUnitRole(role.id()));
            } else if (role.period().endsAfter(to)) {
                endedRoles.add(role.withPeriod(role.period().endingAt(to)));
                endedRoleIds.add(role.id());
            }
        }
        unitRoles.deleteAll(removedRoles);
        unitRoles.updateAll(endedRoles);
        if (!endedRoleIds.isEmpty()) {
            // The read gives the versions that the write counted up.
            List<UnitRole> read = unitRoles.findByPeriodsOfService(ids).stream()
                    .filter(role -> endedRoleIds.contains(role.id()))
                    .toList();
            Function<String, String> code = RefItemLookup.codeLookup(refItems, read.stream().map(UnitRole::roleId));
            read.forEach(role -> others.get(role.periodOfServiceId()).add(new Write.OfUnitRole(false, "/end",
                    new UnitRoleService.View(role, code.apply(role.roleId())))));
        }
        Map<String, List<Assignment>> rowsById = rows.stream()
                .collect(Collectors.groupingBy(Assignment::assignmentId, LinkedHashMap::new, Collectors.toList()));
        CutRecords.cutLines(reportingLines, rowsById.keySet(), to).forEach((assignmentId, lines) ->
                others.get(rowsById.get(assignmentId).getFirst().periodOfServiceId()).addAll(lines));
        List<String> removedRows = new ArrayList<>();
        List<Assignment> endedRows = new ArrayList<>();
        for (Assignment row : rows) {
            if (!row.period().from().isBefore(to)) {
                removedRows.add(row.rowId());
            } else if (row.period().endsAfter(to)) {
                endedRows.add(row.withPeriod(row.period().endingAt(to)));
            }
        }
        endings.noteRows(rows);
        assignments.deleteAll(removedRows);
        assignments.updateAll(endedRows);
        // An assignment that had a row on the date or later changed. With no row before the date, it is gone.
        Map<String, List<String>> cutAssignments = new HashMap<>();
        rowsById.forEach((assignmentId, ofAssignment) -> {
            String periodOfServiceId = ofAssignment.getFirst().periodOfServiceId();
            if (ofAssignment.stream().allMatch(row -> !row.period().from().isBefore(to))) {
                others.get(periodOfServiceId).add(Write.Removed.ofAssignment(assignmentId));
            } else if (ofAssignment.stream().anyMatch(row -> row.period().endsAfter(to))) {
                cutAssignments.computeIfAbsent(periodOfServiceId, any -> new ArrayList<>()).add(assignmentId);
            }
        });
        Map<String, CutRecords> cuts = new HashMap<>();
        ids.forEach(id -> cuts.put(id, new CutRecords(cutAssignments.getOrDefault(id, List.of()), others.get(id),
                List.of())));
        return cuts;
    }

    private void endTerms(List<String> periodOfServiceIds, LocalDate to) {
        Map<String, List<EmploymentTerms>> terms = store.termsOf(periodOfServiceIds).stream()
                .collect(Collectors.groupingBy(EmploymentTerms::periodOfServiceId));
        List<String> removed = new ArrayList<>();
        List<EmploymentTerms> ended = new ArrayList<>();
        for (String id : periodOfServiceIds) {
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
     * Returns a period of service with all its terms over time.
     *
     * @param id the ID
     * @return the period of service
     * @throws FuhitoException when the period of service does not exist
     */
    public PeriodOfServiceView getPeriodOfService(String id) {
        PeriodOfService periodOfService = store.findById(id)
                .orElseThrow(() -> FuhitoException.notFound("period_of_service.not_found", Map.of("id", id)));
        return toViews(List.of(periodOfService), Map.of(id, store.termsOf(id))).getFirst();
    }

    /**
     * Returns several periods of service with all their terms over time, as {@link #getPeriodOfService} does for
     * each, with one read for all of them.
     *
     * @param ids the IDs of the periods of service
     * @return the periods of service that the realm has, by ID
     */
    Map<String, PeriodOfServiceView> getAll(Collection<String> ids) {
        Map<String, PeriodOfServiceView> found = new HashMap<>();
        toViews(store.findAll(ids)).forEach(view -> found.put(view.periodOfService().id(), view));
        return found;
    }

    /**
     * The values of a list of periods of service. They are not checked yet. A value that is null keeps everything.
     *
     * @param staffNumber the staff number
     * @param employerId the ID of the org unit that employs
     * @param externalEmployer the code of the external employer that employs. An item that is no longer active
     *        counts too, because stored periods of service may still name it.
     * @param asOf a date as {@code YYYY-MM-DD} on which the period of service holds
     * @param contractEndFrom the first date of a range as {@code YYYY-MM-DD}. The contract end in the terms of
     *        {@code asOf} is on it or later.
     * @param contractEndTo the first date after that range as {@code YYYY-MM-DD}
     * @param today the date of the terms when {@code asOf} is null
     */
    public record PeriodOfServiceQuery(String staffNumber, String employerId, String externalEmployer, String asOf,
            String contractEndFrom, String contractEndTo, LocalDate today) {

        /**
         * Makes a search that does not look at contracts.
         *
         * @param staffNumber the staff number
         * @param employerId the ID of the org unit that employs
         * @param asOf a date as {@code YYYY-MM-DD} on which the period of service holds
         */
        public PeriodOfServiceQuery(String staffNumber, String employerId, String asOf) {
            this(staffNumber, employerId, null, asOf, null, null, null);
        }

        PeriodOfServiceStore.PeriodOfServiceFilter toStore(RefItemStore refItems) {
            LocalDate date = Checks.optionalDate("asOf", asOf);
            LocalDate from = Checks.optionalDate("contractEndFrom", contractEndFrom);
            LocalDate to = Checks.optionalDate("contractEndTo", contractEndTo);
            if (from != null && to != null && !to.isAfter(from)) {
                throw FuhitoException.invalidValue("invalid.period", Map.of("validFrom", contractEndFrom,
                        "validTo", contractEndTo));
            }
            String externalEmployerId = externalEmployer == null ? null
                    : refItems.findByCode(RefKind.EXTERNAL_EMPLOYER, externalEmployer).map(RefItem::id)
                            .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                                    Map.of("kind", RefKind.EXTERNAL_EMPLOYER.name(), "code", externalEmployer)));
            return new PeriodOfServiceStore.PeriodOfServiceFilter(staffNumber, employerId, externalEmployerId, date,
                    date == null ? today : date, from, to);
        }
    }

    /**
     * Lists a page of the periods of service that match a search, by ID, each with all its terms.
     *
     * @param search what to keep
     * @param page the part of the list to return
     * @param after the cursor after which the page starts, or null
     * @return the periods of service of the page
     * @throws FuhitoException when a value is bad, or the request gives a cursor and {@code first}
     */
    public List<PeriodOfServiceView> listPeriodsOfService(PeriodOfServiceQuery search, Page page, String after) {
        String afterId = after == null ? null : Cursor.decodeValues(Cursor.PERIODS_OF_SERVICE, after).getFirst();
        return toViews(store.searchPage(search.toStore(refItems), afterId, page.first(), page.max()));
    }

    private List<PeriodOfServiceView> toViews(List<PeriodOfService> periodsOfService) {
        return toViews(periodsOfService, store.termsOf(periodsOfService.stream().map(PeriodOfService::id).toList())
                .stream()
                .collect(Collectors.groupingBy(EmploymentTerms::periodOfServiceId)));
    }

    private List<PeriodOfServiceView> toViews(List<PeriodOfService> periodsOfService, Map<String,
            List<EmploymentTerms>> terms) {
        Function<String, String> code = RefItemLookup.codeLookup(refItems, Stream.concat(
                periodsOfService.stream().flatMap(e -> Stream.of(e.employer().externalEmployerId(), e.endReasonId())),
                terms.values().stream().flatMap(List::stream)
                        .flatMap(t -> Stream.of(t.employmentTypeId(), t.gradeId(), t.leaveReasonId()))));
        return periodsOfService.stream()
                .map(e -> new PeriodOfServiceView(e, code.apply(e.employer().externalEmployerId()),
                        code.apply(e.endReasonId()), terms.getOrDefault(e.id(), List.of()).stream()
                                .map(t -> new PeriodOfServiceView.TermsView(t, code.apply(t.employmentTypeId()),
                                        code.apply(t.gradeId()), code.apply(t.leaveReasonId())))
                                .toList()))
                .toList();
    }

    /**
     * Counts the periods of service that match a search.
     *
     * @param search what to keep
     * @return the number of periods of service
     * @throws FuhitoException when a value is bad
     */
    public long countPeriodsOfService(PeriodOfServiceQuery search) {
        return store.countMatching(search.toStore(refItems));
    }

    /**
     * An employment with its periods of service.
     *
     * @param employment the employment
     * @param userId the ID of the Keycloak user of the person, or null
     * @param externalEmployer the code of the external employer, or null
     * @param periodsOfService the periods of service, oldest first
     */
    public record EmploymentView(Employment employment, String userId, String externalEmployer,
            List<PeriodOfService> periodsOfService) {
    }

    /**
     * The filters of a list of employments. A filter that is null keeps every employment.
     *
     * @param staffNumber the staff number
     * @param employerId the ID of the org unit that employs
     * @param externalEmployer the code of the external employer
     * @param personId the ID of the person
     */
    public record EmploymentSearch(String staffNumber, String employerId, String externalEmployer, String personId) {

        PeriodOfServiceStore.EmploymentSearch toStore(RefItemStore refItems) {
            String externalEmployerId = externalEmployer == null ? null
                    : refItems.findByCode(RefKind.EXTERNAL_EMPLOYER, externalEmployer).map(RefItem::id)
                            .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                                    Map.of("kind", RefKind.EXTERNAL_EMPLOYER.name(), "code", externalEmployer)));
            return new PeriodOfServiceStore.EmploymentSearch(staffNumber, employerId, externalEmployerId, personId);
        }
    }

    /**
     * Returns an employment with its periods of service.
     *
     * @param id the ID of the employment
     * @return the employment
     * @throws FuhitoException when the realm has no employment with the ID
     */
    public EmploymentView getEmployment(String id) {
        return employmentViews(store.findEmployments(List.of(id))).stream().findFirst()
                .orElseThrow(() -> FuhitoException.notFound("employment.not_found", Map.of("id", id)));
    }

    /**
     * Lists the employments that match the filters, ordered by ID, each with its periods of service.
     *
     * @param search the filters
     * @param page the part of the list
     * @param after the cursor of the page before, or null
     * @return the employments
     */
    public List<EmploymentView> listEmployments(EmploymentSearch search, Page page, String after) {
        String afterId = after == null ? null : Cursor.decodeValues(Cursor.EMPLOYMENTS, after).getFirst();
        return employmentViews(store.searchEmployments(search.toStore(refItems), afterId, page.first(), page.max()));
    }

    private List<EmploymentView> employmentViews(List<Employment> employments) {
        Map<String, List<PeriodOfService>> periods = store.findByEmployments(employments.stream()
                .map(Employment::id).toList()).stream()
                .collect(Collectors.groupingBy(PeriodOfService::employmentId));
        Function<String, String> code = RefItemLookup.codeLookup(refItems, employments.stream()
                .map(e -> e.employer().externalEmployerId()));
        return employments.stream().map(e -> {
            List<PeriodOfService> held = periods.getOrDefault(e.id(), List.of());
            return new EmploymentView(e, held.isEmpty() ? null : held.getFirst().userId(),
                    code.apply(e.employer().externalEmployerId()), held);
        }).toList();
    }

    private RefItem usableItem(RefKind kind, String code, String currentId) {
        return code == null ? null : requireUsable(kind, code, refItems.findByCode(kind, code), currentId);
    }

    private static RefItem requireUsable(RefKind kind, String code, Optional<RefItem> found, String currentId) {
        return found.filter(item -> item.active() || item.id().equals(currentId))
                .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                        Map.of("kind", kind.name(), "code", code)));
    }

    private static String idOf(RefItem item) {
        return item == null ? null : item.id();
    }

    private static String newId() {
        return UUID.randomUUID().toString();
    }
}
