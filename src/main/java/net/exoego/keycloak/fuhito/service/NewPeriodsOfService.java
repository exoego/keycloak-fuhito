package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.Employment;
import net.exoego.keycloak.fuhito.domain.EmploymentTerms;
import net.exoego.keycloak.fuhito.domain.EmploymentTermsId;
import net.exoego.keycloak.fuhito.domain.EndReasonCode;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.PersonStore;

import static net.exoego.keycloak.fuhito.service.EmploymentRules.requireSamePerson;

/**
 * The new periods of service of one list of writes. Each one is checked against the stored periods of service and
 * the new ones before it. All of them are stored together.
 */
final class NewPeriodsOfService {

    private final EmploymentService service;
    private final EmploymentRules rules;
    private final ExternalIdWrites<PeriodOfServiceId> ids;
    private final PeriodOfServiceStore store;
    private final ExternalIdStore externalIds;
    private final PersonStore people;
    private final Employers employers;
    private final Guards guards;
    private final Map<PersonId, Optional<Person>> persons = new HashMap<>();
    private final EmploymentsByStaffNumber employments;
    private final Map<PeriodOfServiceId, PeriodOfService> started = new LinkedHashMap<>();
    private final List<EmploymentTerms> terms = new ArrayList<>();
    private final List<ExternalIdRow> rows = new ArrayList<>();
    private final List<PeriodOfServiceId> inserted = new ArrayList<>();

    NewPeriodsOfService(EmploymentService service, EmploymentRules rules, ExternalIdWrites<PeriodOfServiceId> ids,
            PeriodOfServiceStore store, ExternalIdStore externalIds, PersonStore people, Employers employers,
            Guards guards) {
        this.service = service;
        this.rules = rules;
        this.ids = ids;
        this.store = store;
        this.externalIds = externalIds;
        this.people = people;
        this.employers = employers;
        this.guards = guards;
        this.employments = new EmploymentsByStaffNumber(store);
    }

    /**
     * Reads some people and the employments with some staff numbers, with one read for each.
     *
     * @param personIds the IDs of the people
     * @param staffNumbers the staff numbers
     */
    void readAhead(Collection<PersonId> personIds, Collection<StaffNumber> staffNumbers) {
        List<PersonId> unreadPeople = personIds.stream().distinct().filter(id -> !persons.containsKey(id)).toList();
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
    Optional<Person> findPerson(PersonId id) {
        return persons.computeIfAbsent(id, people::findById);
    }

    /**
     * Checks a new period of service as
     * {@link EmploymentService#startPeriodOfService(NewPeriodOfService, PeriodOfServiceId)} does, and keeps it for
     * {@link #insertNew}.
     *
     * @param request the values of the request
     * @param continuesPeriodOfServiceId the ID of the period of service that the new one continues, or null
     * @return the new period of service
     */
    PeriodOfService startPeriodOfService(NewPeriodOfService request, PeriodOfServiceId continuesPeriodOfServiceId) {
        Checks.requiredValue("body", request);
        PersonId personId = Checks.requiredValue("personId", request.personId());
        LocalDate from = Checks.requiredValue("validFrom", request.validFrom());
        ValidPeriod period = Checks.validPeriod(from, request.validTo());
        StaffNumber staffNumber = request.staffNumber();
        TermsChange firstTerms = new TermsChange(request.validFrom(), request.employmentType(), request.grade(),
                request.status(), request.leaveReason(), request.workPercent(), request.contractEndDate(),
                request.attributes());
        EmploymentTerms first = rules.buildTerms(ExtensionId.randomId(EmploymentTermsId::new), null, period,
                firstTerms, null);
        Person person = findPerson(personId).orElseThrow(
                () -> FuhitoException.invalidValue("period_of_service.person_unknown",
                        Map.of("personId", personId)));
        Employer employer = employers.employerOf(request.employerId(), request.externalEmployer(), from);
        employers.requireCovers(employer, period);
        Employment employment = employments.employmentOf(personId, employer, staffNumber);
        ExternalIdRow.Pair externalId = ids.checkPair(null, request.source(), request.externalId());
        guards.units().requireResource(personId);
        guards.masked().requireNone(personId, "staffNumber", staffNumber);
        guards.masked().requireNone(personId, "externalId", externalId);
        rules.requireUnmasked(personId, first);
        if (continuesPeriodOfServiceId != null) {
            PeriodOfService previous = Optional.ofNullable(started.get(continuesPeriodOfServiceId))
                    .or(() -> store.findById(continuesPeriodOfServiceId))
                    .orElseThrow(() -> FuhitoException.invalidValue("period_of_service.continues_unknown",
                            Map.of("id", continuesPeriodOfServiceId)));
            requireSamePerson(continuesPeriodOfServiceId, previous.personId(), personId);
        }

        employments.keepNew(employment);
        PeriodOfService periodOfService = new PeriodOfService(ExtensionId.randomId(PeriodOfServiceId::new),
                employment.id(), personId, person.userId(),
                employer, period, staffNumber, null, request.source(),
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
    void endReason(PeriodOfServiceId id, EndReasonCode endReason) {
        PeriodOfService periodOfService = started.get(id);
        RefItemId reasonId = rules.usableItem(endReason, null).id();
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
    Map<PeriodOfServiceId, PeriodOfServiceView> readViews() {
        return service.getAll(inserted);
    }
}
