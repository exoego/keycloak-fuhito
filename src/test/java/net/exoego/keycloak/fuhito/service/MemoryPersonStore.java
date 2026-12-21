package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.store.PersonStore;

final class MemoryPersonStore implements PersonStore {
    private final Map<PersonId, Person> people = new TreeMap<>(Comparator.comparing(PersonId::value));
    private boolean everyIdIsAPerson;

    /** The records of each person whose read gives the user of the person. */
    final Map<PersonId, List<PropagatedChange>> readsOfUser = new HashMap<>();

    /** The people whose records had their versions counted up, in order. */
    final List<PersonId> countedUp = new ArrayList<>();

    /** A store with one person for each user. The ID of the person is the one of the name of the user. */
    static MemoryPersonStore linkedTo(Collection<String> userIds) {
        MemoryPersonStore store = new MemoryPersonStore();
        userIds.forEach(id -> store.insertNew(personOf(TestIds.personId(id))));
        return store;
    }

    /** A store where any ID is a person that is linked to the user of its name. */
    static MemoryPersonStore anyUser() {
        MemoryPersonStore store = new MemoryPersonStore();
        store.everyIdIsAPerson = true;
        return store;
    }

    private static Person personOf(PersonId id) {
        return new Person(id, TestIds.userId(TestIds.personName(id.value())), null, Map.of(), null, 1);
    }

    @Override
    public Optional<Person> findById(PersonId id) {
        if (everyIdIsAPerson) {
            people.putIfAbsent(id, personOf(id));
        }
        return Optional.ofNullable(people.get(id));
    }

    @Override
    public Optional<Person> findByUser(UserId userId) {
        return people.values().stream().filter(p -> userId.equals(p.userId())).findFirst();
    }

    @Override
    public List<Person> listPage(String afterId, int first, int max) {
        return people.values().stream()
                .filter(person -> afterId == null || person.id().value().compareTo(afterId) > 0)
                .skip(first).limit(max).toList();
    }

    @Override
    public List<Person> searchPage(UserId userId, String text, StaffNumber staffNumber, String afterId, int first,
            int max) {
        // Only the users and the names. The staff numbers are in the store of periods of service.
        return listPage(afterId, 0, Integer.MAX_VALUE).stream()
                .filter(person -> userId == null || userId.equals(person.userId()))
                .filter(person -> text == null || (person.names() != null && person.names().byLanguage().values()
                        .stream()
                        .flatMap(names -> Stream.of(names.name(), names.phoneticName()))
                        .anyMatch(name -> name != null && name.toLowerCase(Locale.ROOT)
                                .contains(text.toLowerCase(Locale.ROOT)))))
                .skip(first).limit(max).toList();
    }

    @Override
    public long countMatching(UserId userId, String text, StaffNumber staffNumber) {
        return searchPage(userId, text, staffNumber, null, 0, Integer.MAX_VALUE).size();
    }

    @Override
    public void insertNew(Person person) {
        people.put(person.id(), person);
    }

    @Override
    public void updateExisting(Person person) {
        people.put(person.id(), person);
    }

    @Override
    public void deleteById(PersonId id) {
        people.remove(id);
    }

    @Override
    public List<PropagatedChange> countUpReadsOfUser(PersonId personId) {
        countedUp.add(personId);
        return readsOfUser.getOrDefault(personId, List.of());
    }
}
