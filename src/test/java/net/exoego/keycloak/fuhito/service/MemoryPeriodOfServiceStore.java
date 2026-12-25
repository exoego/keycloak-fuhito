package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Employment;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTerms;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTermsId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;

final class MemoryPeriodOfServiceStore implements PeriodOfServiceStore {

    final Map<PeriodOfServiceId, PeriodOfService> periodsOfService = new LinkedHashMap<>();
    final Map<EmploymentId, Employment> employments = new LinkedHashMap<>();
    final List<PeriodOfServiceTerms> terms = new ArrayList<>();

    @Override
    public Optional<PeriodOfService> findById(PeriodOfServiceId id) {
        return Optional.ofNullable(periodsOfService.get(id));
    }

    @Override
    public List<Employment> employmentsWithStaffNumbers(Collection<StaffNumber> staffNumbers) {
        return employments.values().stream()
                .filter(e -> e.staffNumber() != null && staffNumbers.contains(e.staffNumber()))
                .toList();
    }

    @Override
    public List<Employment> findEmployments(Collection<EmploymentId> ids) {
        return employments.values().stream().filter(e -> ids.contains(e.id())).toList();
    }

    @Override
    public void insertEmployments(List<Employment> added) {
        added.forEach(employment -> employments.put(employment.id(), employment));
    }

    @Override
    public List<Employment> searchEmployments(EmploymentSearch search, String afterId, int first, int max) {
        return employments.values().stream()
                .filter(e -> search.staffNumber() == null || search.staffNumber().equals(e.staffNumber()))
                .filter(e -> search.employerId() == null || search.employerId().equals(e.employer().legalEntityId()))
                .filter(e -> search.externalEmployerId() == null
                        || search.externalEmployerId().equals(e.employer().externalEmployerId()))
                .filter(e -> search.personId() == null || search.personId().equals(e.personId()))
                .filter(e -> afterId == null || e.id().value().compareTo(afterId) > 0)
                .sorted(Comparator.comparing(e -> e.id().value()))
                .skip(first).limit(max).toList();
    }

    @Override
    public long countEmployments(EmploymentSearch search) {
        return searchEmployments(search, null, 0, Integer.MAX_VALUE).size();
    }

    @Override
    public List<PeriodOfService> findByEmployments(Collection<EmploymentId> employmentIds) {
        return periodsOfService.values().stream()
                .filter(e -> employmentIds.contains(e.employmentId()))
                .sorted(Comparator.comparing((PeriodOfService e) -> e.period().from())
                        .thenComparing(e -> e.id().value()))
                .toList();
    }

    @Override
    public List<PeriodOfService> findByUser(UserId userId) {
        return periodsOfService.values().stream()
                .filter(e -> userId.equals(e.userId()))
                .sorted(Comparator.comparing(e -> e.period().from()))
                .toList();
    }

    @Override
    public List<PeriodOfService> findByEmployer(OrgUnitId employerId) {
        return periodsOfService.values().stream().filter(e -> employerId.equals(e.employer().legalEntityId())).toList();
    }

    @Override
    public List<PeriodOfService> findByPerson(PersonId personId) {
        return periodsOfService.values().stream().filter(e -> e.personId().equals(personId)).toList();
    }

    @Override
    public List<PeriodOfService> findByUsers(Collection<UserId> userIds) {
        return periodsOfService.values().stream()
                .filter(e -> userIds.contains(e.userId()))
                .sorted(Comparator.comparing(e -> e.period().from()))
                .toList();
    }

    @Override
    public List<PeriodOfService> findAll(Collection<PeriodOfServiceId> ids) {
        return periodsOfService.values().stream().filter(e -> ids.contains(e.id())).toList();
    }

    @Override
    public List<PeriodOfServiceTerms> termsOn(Collection<PeriodOfServiceId> periodOfServiceIds, LocalDate date) {
        return terms.stream()
                .filter(t -> periodOfServiceIds.contains(t.periodOfServiceId()) && t.period().containsDate(date))
                .toList();
    }

    @Override
    public void insertAll(List<PeriodOfService> added) {
        added.forEach(periodOfService -> periodsOfService.put(periodOfService.id(), periodOfService));
    }

    @Override
    public List<PeriodOfServiceTerms> termsOf(PeriodOfServiceId periodOfServiceId) {
        return terms.stream()
                .filter(t -> t.periodOfServiceId().equals(periodOfServiceId))
                .sorted(Comparator.comparing(t -> t.period().from()))
                .toList();
    }

    @Override
    public void insertTerms(PeriodOfServiceTerms terms) {
        this.terms.add(terms);
    }

    @Override
    public void updateAllTerms(List<PeriodOfServiceTerms> changed) {
        changed.forEach(c -> terms.replaceAll(t -> t.id().equals(c.id()) ? c : t));
    }

    @Override
    public void updateExisting(PeriodOfService e) {
        periodsOfService.put(e.id(), new PeriodOfService(e.id(), e.employmentId(), e.personId(), e.userId(),
                e.employer(), e.period(),
                e.staffNumber(), e.endReasonId(), e.source(), periodsOfService.get(e.id()).continuesPeriodOfServiceId(),
                periodsOfService.get(e.id()).version()));
    }

    @Override
    public void deleteById(PeriodOfServiceId id) {
        PeriodOfService removed = periodsOfService.remove(id);
        if (periodsOfService.values().stream().noneMatch(e -> e.employmentId().equals(removed.employmentId()))) {
            employments.remove(removed.employmentId());
        }
    }

    @Override
    public void deleteAllTerms(Collection<PeriodOfServiceTermsId> termsIds) {
        terms.removeIf(t -> termsIds.contains(t.id()));
    }

    @Override
    public List<PeriodOfService> searchPage(PeriodOfServiceFilter search, String afterId, int first, int max) {
        return periodsOfService.values().stream()
                .filter(e -> search.staffNumber() == null || search.staffNumber().equals(e.staffNumber()))
                .filter(e -> search.employerId() == null
                        || search.employerId().equals(e.employer().legalEntityId()))
                .filter(e -> search.externalEmployerId() == null
                        || search.externalEmployerId().equals(e.employer().externalEmployerId()))
                .filter(e -> search.date() == null || e.period().containsDate(search.date()))
                .filter(e -> !search.byContractEnd() || terms.stream()
                        .filter(t -> t.periodOfServiceId().equals(e.id())
                                && t.period().containsDate(search.termsDate()))
                        .map(PeriodOfServiceTerms::contractEndDate)
                        .anyMatch(end -> end != null
                                && (search.contractEndFrom() == null || !end.isBefore(search.contractEndFrom()))
                                && (search.contractEndTo() == null || end.isBefore(search.contractEndTo()))))
                .filter(e -> afterId == null || e.id().value().compareTo(afterId) > 0)
                .sorted(Comparator.comparing(e -> e.id().value()))
                .skip(first).limit(max).toList();
    }

    @Override
    public long countMatching(PeriodOfServiceFilter search) {
        return searchPage(search, null, 0, Integer.MAX_VALUE).size();
    }

    @Override
    public List<PeriodOfServiceTerms> termsOf(Collection<PeriodOfServiceId> periodOfServiceIds) {
        return terms.stream().filter(t -> periodOfServiceIds.contains(t.periodOfServiceId()))
                .sorted(Comparator.comparing((PeriodOfServiceTerms t) -> t.periodOfServiceId().value())
                        .thenComparing(t -> t.period().from()))
                .toList();
    }
}
