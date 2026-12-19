package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.store.QualificationStore;

/**
 * The qualifications of one realm, in memory.
 */
final class MemoryQualificationStore implements QualificationStore {
    final List<Qualification> rows = new ArrayList<>();

    @Override
    public Optional<Qualification> findById(QualificationId id) {
        return rows.stream().filter(q -> q.id().equals(id)).findFirst();
    }

    @Override
    public List<Qualification> findByUser(UserId userId) {
        return rows.stream().filter(q -> userId.equals(q.userId()))
                .sorted(Comparator.comparing(q -> q.period().from())).toList();
    }

    @Override
    public List<Qualification> findByPerson(PersonId personId) {
        return rows.stream().filter(q -> q.personId().equals(personId)).toList();
    }

    @Override
    public void insertNew(Qualification qualification) {
        rows.add(qualification);
    }

    @Override
    public void updateExisting(Qualification qualification) {
        rows.replaceAll(q -> q.id().equals(qualification.id()) ? qualification : q);
    }

    @Override
    public void deleteById(QualificationId id) {
        rows.removeIf(q -> q.id().equals(id));
    }

    @Override
    public List<Qualification> searchPage(QualificationFilter search, String afterId, int first, int max) {
        return rows.stream()
                .filter(q -> search.kindId() == null || search.kindId().equals(q.kindId()))
                .filter(q -> search.date() == null || q.period().containsDate(search.date()))
                .filter(q -> afterId == null || q.id().value().compareTo(afterId) > 0)
                .sorted(Comparator.comparing(q -> q.id().value()))
                .skip(first).limit(max).toList();
    }

    @Override
    public long countMatching(QualificationFilter search) {
        return searchPage(search, null, 0, Integer.MAX_VALUE).size();
    }
}
