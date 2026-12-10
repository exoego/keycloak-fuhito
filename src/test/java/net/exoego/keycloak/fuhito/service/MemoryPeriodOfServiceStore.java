package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.EmploymentTerms;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;

final class MemoryPeriodOfServiceStore implements PeriodOfServiceStore {

    final Map<String, PeriodOfService> periodsOfService = new LinkedHashMap<>();
    final List<EmploymentTerms> terms = new ArrayList<>();

    @Override
    public Optional<PeriodOfService> find(String id) {
        return Optional.ofNullable(periodsOfService.get(id));
    }

    @Override
    public List<PeriodOfService> findByStaffNumber(String staffNumber) {
        return periodsOfService.values().stream().filter(e -> staffNumber.equals(e.staffNumber())).toList();
    }

    @Override
    public List<PeriodOfService> findByUser(String userId) {
        return periodsOfService.values().stream()
                .filter(e -> userId.equals(e.userId()))
                .sorted(Comparator.comparing(e -> e.period().from()))
                .toList();
    }

    @Override
    public List<PeriodOfService> findByEmployer(String employerId) {
        return periodsOfService.values().stream().filter(e -> employerId.equals(e.employer().legalEntityId())).toList();
    }

    @Override
    public List<PeriodOfService> findByPerson(String personId) {
        return periodsOfService.values().stream().filter(e -> e.personId().equals(personId)).toList();
    }

    @Override
    public List<PeriodOfService> findByUsers(Collection<String> userIds) {
        return periodsOfService.values().stream()
                .filter(e -> userIds.contains(e.userId()))
                .sorted(Comparator.comparing(e -> e.period().from()))
                .toList();
    }

    @Override
    public List<PeriodOfService> findAll(Collection<String> ids) {
        return periodsOfService.values().stream().filter(e -> ids.contains(e.id())).toList();
    }

    @Override
    public List<EmploymentTerms> termsOn(Collection<String> periodOfServiceIds, LocalDate date) {
        return terms.stream()
                .filter(t -> periodOfServiceIds.contains(t.periodOfServiceId()) && t.period().contains(date))
                .toList();
    }

    @Override
    public void insertAll(List<PeriodOfService> added) {
        added.forEach(periodOfService -> periodsOfService.put(periodOfService.id(), periodOfService));
    }

    @Override
    public List<EmploymentTerms> terms(String periodOfServiceId) {
        return terms.stream()
                .filter(t -> t.periodOfServiceId().equals(periodOfServiceId))
                .sorted(Comparator.comparing(t -> t.period().from()))
                .toList();
    }

    @Override
    public void insertTerms(EmploymentTerms terms) {
        this.terms.add(terms);
    }

    @Override
    public void updateAllTerms(List<EmploymentTerms> changed) {
        changed.forEach(c -> terms.replaceAll(t -> t.id().equals(c.id()) ? c : t));
    }

    @Override
    public void update(PeriodOfService e) {
        periodsOfService.put(e.id(), new PeriodOfService(e.id(), e.personId(), e.userId(), e.employer(), e.period(),
                e.staffNumber(), e.endReasonId(), e.source(), periodsOfService.get(e.id()).continuesPeriodOfServiceId(),
                periodsOfService.get(e.id()).version()));
    }

    @Override
    public void delete(String id) {
        periodsOfService.remove(id);
    }

    @Override
    public void deleteAllTerms(Collection<String> termsIds) {
        terms.removeIf(t -> termsIds.contains(t.id()));
    }

    @Override
    public List<PeriodOfService> search(Search search, String afterId, int first, int max) {
        return periodsOfService.values().stream()
                .filter(e -> search.staffNumber() == null || search.staffNumber().equals(e.staffNumber()))
                .filter(e -> search.employerId() == null
                        || search.employerId().equals(e.employer().legalEntityId()))
                .filter(e -> search.externalEmployerId() == null
                        || search.externalEmployerId().equals(e.employer().externalEmployerId()))
                .filter(e -> search.date() == null || e.period().contains(search.date()))
                .filter(e -> !search.byContractEnd() || terms.stream()
                        .filter(t -> t.periodOfServiceId().equals(e.id()) && t.period().contains(search.termsDate()))
                        .map(EmploymentTerms::contractEndDate)
                        .anyMatch(end -> end != null
                                && (search.contractEndFrom() == null || !end.isBefore(search.contractEndFrom()))
                                && (search.contractEndTo() == null || end.isBefore(search.contractEndTo()))))
                .filter(e -> afterId == null || e.id().compareTo(afterId) > 0)
                .sorted(Comparator.comparing(PeriodOfService::id))
                .skip(first).limit(max).toList();
    }

    @Override
    public long count(Search search) {
        return search(search, null, 0, Integer.MAX_VALUE).size();
    }

    @Override
    public List<EmploymentTerms> termsOf(Collection<String> periodOfServiceIds) {
        return terms.stream().filter(t -> periodOfServiceIds.contains(t.periodOfServiceId()))
                .sorted(Comparator.comparing(EmploymentTerms::periodOfServiceId)
                        .thenComparing(t -> t.period().from()))
                .toList();
    }
}
