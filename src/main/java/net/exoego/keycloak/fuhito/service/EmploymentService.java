package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.EmploymentTermsId;
import net.exoego.keycloak.fuhito.domain.EndReasonCode;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.Employment;
import net.exoego.keycloak.fuhito.domain.EmploymentTerms;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.PersonStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;
import net.exoego.keycloak.fuhito.store.UnitRoleStore;

import static net.exoego.keycloak.fuhito.service.EmploymentRules.findOverlap;
import static net.exoego.keycloak.fuhito.service.EmploymentRules.idOf;
import static net.exoego.keycloak.fuhito.service.EmploymentRules.stillHolds;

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
    private final EmploymentRules rules;
    private final PeriodOfServiceEnds ends;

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
        this.rules = new EmploymentRules(refItems, attributeRules, guards);
        this.ends = new PeriodOfServiceEnds(store, assignments, refItems, employers, reportingLines, unitRoles);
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
    PeriodOfServiceView startPeriodOfService(NewPeriodOfService request, PeriodOfServiceId continuesPeriodOfServiceId) {
        NewPeriodsOfService starts = newPeriodsOfService(
                new ExternalIdWrites<>(externalIds, IdKind.PERIOD_OF_SERVICE, guards));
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
    NewPeriodsOfService newPeriodsOfService(ExternalIdWrites.Lookup<PeriodOfServiceId> ids) {
        return newPeriodsOfService(new ExternalIdWrites<>(externalIds, IdKind.PERIOD_OF_SERVICE, ids,
                guards));
    }

    private NewPeriodsOfService newPeriodsOfService(ExternalIdWrites<PeriodOfServiceId> ids) {
        return new NewPeriodsOfService(this, rules, ids, store, externalIds, people, employers, guards);
    }

    /**
     * Returns the transfers between employers, with the stores and the checks of these operations.
     *
     * @return the operations that move periods of service to another employer
     */
    public TransferService transferService() {
        return new TransferService(this, rules, ends, store, externalIds, assignments, refItems, employers,
                reportingLines, unitRoles, guards);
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
    public PeriodOfServiceView changeTerms(PeriodOfServiceId id, TermsChange request) {
        Checks.requiredValue("body", request);
        LocalDate from = Checks.requiredValue("validFrom", request.validFrom());
        PersonId personId = getPeriodOfService(id).periodOfService().personId();
        guards.units().requireResource(personId);
        EmploymentTerms current = store.termsOf(id).stream()
                .filter(t -> t.period().containsDate(from))
                .findFirst()
                .orElseThrow(() -> FuhitoException.notFound("period_of_service.not_valid_on",
                        Map.of("id", id, "date", from.toString())));

        if (current.period().from().equals(from)) {
            EmploymentTerms corrected = rules.buildTerms(current.id(), id, current.period(), request, current);
            rules.requireUnmasked(personId, corrected);
            store.updateTerms(corrected);
        } else {
            List<ValidPeriod> parts = current.period().splitAt(from);
            // Build the new terms first, so that a bad value fails before anything is written.
            EmploymentTerms next = rules.buildTerms(ExtensionId.randomId(EmploymentTermsId::new), id, parts.get(1),
                    request, current);
            rules.requireUnmasked(personId, next);
            store.updateTerms(current.withPeriod(parts.getFirst()));
            store.insertTerms(next);
        }
        return getPeriodOfService(id);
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
    void requireStaffNumber(PeriodOfService periodOfService, StaffNumber staffNumber, String externalId) {
        if (!Objects.equals(staffNumber, periodOfService.staffNumber())) {
            guards.masked().requireNone(periodOfService.personId(), "staffNumber", staffNumber);
            throw FuhitoException.dataConflict("import.staff_number_mismatch", Map.of("externalId", externalId));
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
     * @param validTo the first date on which the period of service no longer holds
     * @param endReason the code of the end reason, or null
     * @return the period of service with all its terms, and the records of it that the end changed
     * @throws FuhitoException when the date is not after the start of the period of service, a value is bad, the period
     *         of service would hold on the start of a period of service that continues it or share a date with
     *         another period of service of the person at the same employer, or the request gives a masked person a
     *         reason
     */
    public Ended endPeriodOfService(PeriodOfServiceId id, LocalDate validTo, EndReasonCode endReason) {
        return endPeriodOfService(id, validTo, endReason, true);
    }

    /**
     * Sets the end of a period of service, as
     * {@link #endPeriodOfService(PeriodOfServiceId, LocalDate, EndReasonCode)} does.
     *
     * @param id the ID of the period of service
     * @param validTo the first date on which the period of service no longer holds
     * @param endReason the code of the end reason, or null
     * @param checkOthers false when the caller checks the other periods of service of the person itself, those that
     *        continue this one and those at the same employer
     * @return the period of service with all its terms, and the records of it that the end changed
     * @throws FuhitoException as {@link #endPeriodOfService(PeriodOfServiceId, LocalDate, EndReasonCode)} does
     */
    Ended endPeriodOfService(PeriodOfServiceId id, LocalDate validTo, EndReasonCode endReason, boolean checkOthers) {
        LocalDate to = Checks.requiredValue("validTo", validTo);
        PeriodOfService periodOfService = getPeriodOfService(id).periodOfService();
        if (!to.isAfter(periodOfService.period().from())) {
            throw FuhitoException.notFound("period_of_service.not_valid_on", Map.of("id", id, "date", to.toString()));
        }
        guards.units().requireResource(periodOfService.personId());
        RefItem reason = rules.usableItem(endReason, periodOfService.endReasonId());
        guards.masked().requireNone(periodOfService.personId(), "endReason", reason);
        if (checkOthers) {
            requireEndsByNext(periodOfService, to);
            requireNoOverlap(periodOfService, to);
        }
        CutRecords cut = ends.setEnd(List.of(periodOfService), to, any -> idOf(reason)).get(id);
        return new Ended(getPeriodOfService(id), cut);
    }

    /**
     * Ends some periods of service on one date in one write, as
     * {@link #endPeriodOfService(PeriodOfServiceId, LocalDate, EndReasonCode)} does for each. Each keeps its end
     * reason.
     *
     * @param ids the IDs of periods of service that start before the date and hold on it
     * @param to the date
     * @return the periods of service with all their terms, and the records of each that the end changed, in the order
     *         of the IDs
     * @throws FuhitoException when an employer does not exist until the end
     */
    List<Ended> endAll(List<PeriodOfServiceId> ids, LocalDate to) {
        if (ids.isEmpty()) {
            return List.of();
        }
        ids.forEach(guards.units()::requireResource);
        Map<PeriodOfServiceId, CutRecords> cuts = ends.setEnd(store.findAll(ids), to, PeriodOfService::endReasonId);
        Map<PeriodOfServiceId, PeriodOfServiceView> ended = getAll(ids);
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
        Set<PeriodOfServiceId> ids = periodsOfService.stream().map(PeriodOfService::id).collect(Collectors.toSet());
        Set<PersonId> personIds = periodsOfService.stream().map(PeriodOfService::personId).collect(Collectors.toSet());
        return store.findByPeople(personIds).stream()
                .filter(periodOfService -> ids.contains(periodOfService.continuesPeriodOfServiceId()))
                .toList();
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
     * Removes the end of a period of service, for example to take back a resignation.
     * The last terms get no end either. Assignments stay as they are.
     * A period of service that another one continues keeps its end.
     *
     * @param id the ID of the period of service
     * @return the period of service with all its terms
     * @throws FuhitoException when the period of service does not exist, another period of service continues it, or
     *         it would share a date with another period of service of the person at the same employer
     */
    public PeriodOfServiceView removeEnd(PeriodOfServiceId id) {
        return removeEnd(id, true);
    }

    /**
     * Removes the end of a period of service, as {@link #removeEnd(PeriodOfServiceId)} does.
     *
     * @param id the ID of the period of service
     * @param checkOthers false when the caller checks the periods of service of the person at the same employer
     *        itself
     * @return the period of service with all its terms
     * @throws FuhitoException as {@link #removeEnd(PeriodOfServiceId)} does
     */
    PeriodOfServiceView removeEnd(PeriodOfServiceId id, boolean checkOthers) {
        PeriodOfService periodOfService = getPeriodOfService(id).periodOfService();
        guards.units().requireResource(periodOfService.personId());
        requireEndsByNext(periodOfService, null);
        if (checkOthers) {
            requireNoOverlap(periodOfService, null);
        }
        ends.setEnd(List.of(periodOfService), null, any -> null);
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

    /**
     * Returns a period of service with all its terms over time.
     *
     * @param id the ID
     * @return the period of service
     * @throws FuhitoException when the period of service does not exist
     */
    public PeriodOfServiceView getPeriodOfService(PeriodOfServiceId id) {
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
    Map<PeriodOfServiceId, PeriodOfServiceView> getAll(Collection<PeriodOfServiceId> ids) {
        Map<PeriodOfServiceId, PeriodOfServiceView> found = new HashMap<>();
        toViews(store.findAll(ids)).forEach(view -> found.put(view.periodOfService().id(), view));
        return found;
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

    private List<PeriodOfServiceView> toViews(List<PeriodOfService> periodsOfService,
            Map<PeriodOfServiceId, List<EmploymentTerms>> terms) {
        CodeLookup codes = RefItemLookup.codeLookup(refItems, Stream.concat(
                periodsOfService.stream().flatMap(e -> Stream.of(e.employer().externalEmployerId(), e.endReasonId())),
                terms.values().stream().flatMap(List::stream)
                        .flatMap(t -> Stream.of(t.employmentTypeId(), t.gradeId(), t.leaveReasonId()))));
        return periodsOfService.stream()
                .map(e -> new PeriodOfServiceView(e,
                        codes.codeOf(CodeKind.EXTERNAL_EMPLOYER, e.employer().externalEmployerId()),
                        codes.codeOf(CodeKind.END_REASON, e.endReasonId()),
                        terms.getOrDefault(e.id(), List.of()).stream()
                                .map(t -> new PeriodOfServiceView.TermsView(t,
                                        codes.codeOf(CodeKind.EMPLOYMENT_TYPE, t.employmentTypeId()),
                                        codes.codeOf(CodeKind.GRADE, t.gradeId()),
                                        codes.codeOf(CodeKind.LEAVE_REASON, t.leaveReasonId())))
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
     * Returns an employment with its periods of service.
     *
     * @param id the ID of the employment
     * @return the employment
     * @throws FuhitoException when the realm has no employment with the ID
     */
    public EmploymentView getEmployment(EmploymentId id) {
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
        Map<EmploymentId, List<PeriodOfService>> periods = store.findByEmployments(employments.stream()
                .map(Employment::id).toList()).stream()
                .collect(Collectors.groupingBy(PeriodOfService::employmentId));
        CodeLookup codes = RefItemLookup.codeLookup(refItems, employments.stream()
                .map(e -> e.employer().externalEmployerId()));
        return employments.stream().map(e -> {
            List<PeriodOfService> held = periods.getOrDefault(e.id(), List.of());
            return new EmploymentView(e, held.isEmpty() ? null : held.getFirst().userId(),
                    codes.codeOf(CodeKind.EXTERNAL_EMPLOYER, e.employer().externalEmployerId()), held);
        }).toList();
    }
}
