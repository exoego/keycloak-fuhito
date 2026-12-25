package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.function.Predicate;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.PersonNamePeriod;
import net.exoego.keycloak.fuhito.domain.PersonNamePeriodId;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.PersonStore;
import net.exoego.keycloak.fuhito.store.UserDirectory;

/**
 * Operations on the people of one realm.
 */
public class PersonService {

    /**
     * The person of a user, and whether this call created it.
     *
     * @param person the person
     * @param created the new person, or null when the person was there already
     */
    public record Resolved(Person person, PersonView created) {
    }

    /**
     * A person after a write, and the records whose read the write changed.
     *
     * @param view the person after the write
     * @param propagated the records whose read gives the user of the person, when the write changed the user. Their
     *         versions are counted up. None when the write kept the user.
     */
    public record Replaced(PersonView view, List<PropagatedChange> propagated) {
    }

    private final PersonStore store;
    private final ExternalIdStore externalIdStore;
    private final ExternalIdWrites<PersonId> externalIds;
    private final UserDirectory users;
    private final Predicate<PersonId> inUse;
    private final AttributeRules attributeRules;
    private final Guards guards;
    private final Today today;

    /**
     * Creates the service. Today is the date in UTC.
     *
     * @param store the storage of people of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param users the users of the realm
     * @param inUse tells whether a period of service, a qualification, or a reporting line names the person with an ID
     */
    public PersonService(PersonStore store, ExternalIdStore externalIds, UserDirectory users,
            Predicate<PersonId> inUse) {
        this(store, externalIds, users, inUse, AttributeRules.NONE);
    }

    /**
     * Creates the service with a check of free attributes. Today is the date in UTC.
     *
     * @param store the storage of people of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param users the users of the realm
     * @param inUse tells whether a period of service, a qualification, or a reporting line names the person with an ID
     * @param attributeRules the check of free attributes against the definitions of the realm
     */
    public PersonService(PersonStore store, ExternalIdStore externalIds, UserDirectory users,
            Predicate<PersonId> inUse, AttributeRules attributeRules) {
        this.attributeRules = attributeRules;
        this.store = store;
        this.externalIdStore = externalIds;
        this.guards = Guards.NONE;
        this.today = Today.ofClock(Clock.systemUTC());
        this.externalIds = new ExternalIdWrites<>(externalIds, IdKind.PERSON, guards);
        this.users = users;
        this.inUse = inUse;
    }

    private PersonService(PersonService base, AttributeRules attributeRules, Guards guards, Today today) {
        this.attributeRules = attributeRules;
        this.store = base.store;
        this.externalIdStore = base.externalIdStore;
        this.guards = guards;
        this.today = today;
        this.externalIds = new ExternalIdWrites<>(base.externalIdStore, IdKind.PERSON, guards);
        this.users = base.users;
        this.inUse = base.inUse;
    }

    /**
     * Returns the same operations with the checks of a caller.
     *
     * @param checks the checks of a write
     * @return the operations
     */
    public PersonService withGuards(Guards checks) {
        return new PersonService(this, attributeRules, checks, today);
    }

    /**
     * Returns the same operations with the date of the realm.
     *
     * @param dates what today is for the realm
     * @return the operations
     */
    public PersonService withToday(Today dates) {
        return new PersonService(this, attributeRules, guards, dates);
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
     * Returns the same operations that read the definitions of attributes once for each kind of resource. They
     * suit a list of writes that changes no definition.
     *
     * @return the operations
     */
    PersonService rememberingReads() {
        return new PersonService(this, attributeRules.rememberingReads(), guards, today);
    }

    /**
     * Returns the person that is linked to a Keycloak user. Creates one when the user has none yet.
     * A write that names a user by ID uses this.
     *
     * @param userId the ID of the user
     * @return the person
     * @throws FuhitoException when the user has no person, and does not exist or had its person erased
     */
    public Resolved forUser(UserId userId) {
        Checks.requiredValue("userId", userId);
        return store.findByUser(userId).map(linked -> new Resolved(linked, null)).orElseGet(() -> {
            PersonView created = createPerson(new PersonValues(userId, null, null, null, null, null));
            return new Resolved(created.person(), created);
        });
    }

    /**
     * Finds the person that is linked to a Keycloak user.
     *
     * @param userId the ID of the user
     * @return the person, or empty when no person is linked to the user
     */
    public Optional<Person> ofUser(UserId userId) {
        return store.findByUser(userId);
    }

    /**
     * Finds a person by ID, with the names of today.
     *
     * @param id the ID of the person
     * @return the person, or empty when the realm has none with the ID
     */
    public Optional<Person> findPerson(PersonId id) {
        return store.findById(id, today.ofRealm());
    }

    /**
     * Finds a person by ID, with the names of a date.
     *
     * @param id the ID of the person
     * @param asOf the date of the names
     * @return the person, or empty when the realm has none with the ID
     */
    public Optional<Person> findPerson(PersonId id, LocalDate asOf) {
        return store.findById(id, asOf);
    }

    /**
     * Finds several people by ID, with the names of today, with one read.
     *
     * @param ids the IDs of the people
     * @return the people that the realm has, by ID
     */
    Map<PersonId, Person> findAll(Collection<PersonId> ids) {
        return findAll(ids, today.ofRealm());
    }

    /**
     * Finds several people by ID, with the names of a date, with one read.
     *
     * @param ids the IDs of the people
     * @param asOf the date of the names
     * @return the people that the realm has, by ID
     */
    Map<PersonId, Person> findAll(Collection<PersonId> ids, LocalDate asOf) {
        Map<PersonId, Person> found = new HashMap<>();
        store.findAll(ids, asOf).forEach(person -> found.put(person.id(), person));
        return found;
    }

    /**
     * Reads every period of the names of several people with one read.
     *
     * @param ids the IDs of the people
     * @return the periods of each person that has names, oldest first
     */
    Map<PersonId, List<PersonNamePeriod>> namesOfAll(Collection<PersonId> ids) {
        return store.namesOfAll(ids).stream().collect(Collectors.groupingBy(PersonNamePeriod::personId));
    }

    /**
     * Creates a person with names that hold for every date, or with no names.
     *
     * @param request the values of the request. The person keeps the source as the system that made it.
     * @return the new person
     * @throws FuhitoException when a value is bad, the user or the ID is taken, or the person of the user was erased
     */
    public PersonView createPerson(PersonValues request) {
        return createPerson(request, null);
    }

    /**
     * Creates a person with the first date of its names.
     *
     * @param request the values of the request. The person keeps the source as the system that made it.
     * @param validFrom the first date of the names, or null for names that hold for every date
     * @return the new person
     * @throws FuhitoException when a value is bad, the user or the ID is taken, the person of the user was erased,
     *         or the request has a first date and no names
     */
    public PersonView createPerson(PersonValues request, LocalDate validFrom) {
        NewPeople people = new NewPeople(externalIds);
        PersonView created = people.createPerson(request, validFrom);
        people.insertNew();
        return created;
    }

    /**
     * Returns the first period of the names of a new person.
     *
     * @param person the person, with its names and their first date
     * @return the period, or none for a person with no names
     */
    static List<PersonNamePeriod> firstNamesOf(Person person) {
        return person.names() == null ? List.of() : List.of(new PersonNamePeriod(
                ExtensionId.randomId(PersonNamePeriodId::new), person.id(), person.validFrom(), null,
                person.names()));
    }

    /**
     * Starts new people of one list of writes.
     *
     * @param ids finds the person that an ID of a system names
     * @return the new people
     */
    NewPeople newPeople(ExternalIdWrites.Lookup<PersonId> ids) {
        return new NewPeople(new ExternalIdWrites<>(externalIdStore, IdKind.PERSON, ids, guards));
    }

    /**
     * The new people of one list of writes. Each one is checked against the stored people and the new people
     * before it. All of them are stored together.
     */
    final class NewPeople {

        private final ExternalIdWrites<PersonId> ids;
        private final Map<UserId, Optional<Person>> byUser = new HashMap<>();
        private final List<Person> people = new ArrayList<>();
        private final List<ExternalIdRow> rows = new ArrayList<>();

        private NewPeople(ExternalIdWrites<PersonId> ids) {
            this.ids = ids;
        }

        /**
         * Reads the people of some users with one read.
         *
         * @param userIds the IDs of the users
         */
        void readUsers(Collection<UserId> userIds) {
            List<UserId> unread = userIds.stream().distinct().filter(id -> !byUser.containsKey(id)).toList();
            unread.forEach(id -> byUser.put(id, Optional.empty()));
            store.findByUsers(unread).forEach(person -> byUser.put(person.userId(), Optional.of(person)));
        }

        /**
         * Finds the person of a user, a new one of the list included.
         *
         * @param userId the ID of the user
         * @return the person, or empty when the user has none
         */
        Optional<Person> ofUser(UserId userId) {
            return byUser.computeIfAbsent(userId, store::findByUser);
        }

        /**
         * Lets the next question about some users read the stored people again.
         *
         * @param userIds the IDs of the users, null ones included
         */
        void forgetUsers(UserId... userIds) {
            for (UserId userId : userIds) {
                if (userId != null) {
                    byUser.remove(userId);
                }
            }
        }

        /**
         * Checks a new person with names that hold for every date, and keeps it for {@link #insertNew}.
         *
         * @param request the values of the request
         * @return the new person
         */
        PersonView createPerson(PersonValues request) {
            return createPerson(request, null);
        }

        /**
         * Checks a new person as {@link PersonService#createPerson(PersonValues, LocalDate)} does, and keeps it
         * for {@link #insertNew}.
         *
         * @param request the values of the request
         * @param validFrom the first date of the names, or null for names that hold for every date
         * @return the new person
         */
        PersonView createPerson(PersonValues request, LocalDate validFrom) {
            Checks.requiredValue("body", request);
            guards.units().requireAnyUnit();
            ExternalIdRow.Pair externalId = ids.checkPair(null, request.source(), request.externalId());
            Person person = checkedPerson(new Person(ExtensionId.randomId(PersonId::new), null, null, null,
                    request.source(), 1), request, validFrom, this::ofUser);
            people.add(person);
            if (person.userId() != null) {
                byUser.put(person.userId(), Optional.of(person));
            }
            ids.forNew(person.id(), externalId).ifPresent(rows::add);
            return toView(person);
        }

        /**
         * Stores the new people that are not stored yet.
         */
        void insertNew() {
            people.forEach(person -> store.insertNew(person, firstNamesOf(person)));
            externalIdStore.insertAll(List.copyOf(rows));
            people.clear();
            rows.clear();
        }
    }

    /**
     * Replaces the names of today, the attributes, and the link to a Keycloak user.
     *
     * @param id the ID
     * @param request the new values
     * @return the changed person, and the records whose read changed
     * @throws FuhitoException when the person does not exist, a value is bad, or the external ID belongs to another
     *         person
     */
    public Replaced replacePerson(PersonId id, PersonValues request) {
        return replacePerson(id, request, null);
    }

    /**
     * Replaces the names from a date, the attributes, and the link to a Keycloak user. An external ID of the
     * request is stored as the ID that the system of its source has for the person. The person keeps the system
     * that made it. A link, an unlink, or another user changes the read of each record of the person, so their
     * versions count up.
     * New names on a date inside a stored period hold until the next stored change. New names on the first date
     * of a period correct that period. New names before the first period hold until it starts. A request with no
     * names removes the names of every period.
     *
     * @param id the ID
     * @param request the new values
     * @param validFrom the first date of the names, or null to change the names of today
     * @return the changed person with the names of that date, and the records whose read changed
     * @throws FuhitoException when the person does not exist, a value is bad, the external ID belongs to another
     *         person, or the request has a first date and no names
     */
    public Replaced replacePerson(PersonId id, PersonValues request, LocalDate validFrom) {
        Checks.requiredValue("body", request);
        Person current = getPerson(id).person();
        guards.units().requireResource(id);
        ExternalIdRow.Pair externalId = externalIds.checkPair(id, request.source(), request.externalId());
        Person replaced = checkedPerson(current, request, validFrom, store::findByUser);
        guards.masked().requireNone(id, "names", replaced.names());
        guards.masked().requireNone(id, "attributes", replaced.attributes());
        store.updateExisting(replaced);
        LocalDate date = validFrom == null ? today.ofRealm() : validFrom;
        renameFrom(id, validFrom, date, replaced.names());
        externalIds.storePair(id, externalId);
        List<PropagatedChange> propagated = Objects.equals(current.userId(), replaced.userId()) ? List.of()
                : store.countUpReadsOfUser(id);
        return new Replaced(getPerson(id, date), propagated);
    }

    // Names that are the same as the ones of the date change nothing, so they split no period.
    private void renameFrom(PersonId id, LocalDate from, LocalDate date, Localized<PersonName> names) {
        List<PersonNamePeriod> stored = store.namesOf(id);
        if (names == null) {
            if (!stored.isEmpty()) {
                store.deleteNames(id);
            }
            return;
        }
        PersonNamePeriod held = PersonNamePeriod.shownOn(stored, date).orElse(null);
        if (held == null) {
            store.insertNames(newNames(id, from, null, names));
        } else if (held.names().equals(names)) {
            return;
        } else if (from == null || from.equals(held.validFrom())) {
            store.updateNames(held.withNames(names));
        } else if (held.holdsOn(from)) {
            store.updateNames(held.endingAt(from));
            store.insertNames(newNames(id, from, held.validTo(), names));
        } else {
            store.insertNames(newNames(id, from, held.validFrom(), names));
        }
    }

    private static PersonNamePeriod newNames(PersonId id, LocalDate from, LocalDate to,
            Localized<PersonName> names) {
        return new PersonNamePeriod(ExtensionId.randomId(PersonNamePeriodId::new), id, from, to, names);
    }

    /**
     * Returns a person with the names of today.
     *
     * @param id the ID
     * @return the person
     * @throws FuhitoException when the realm has no such person
     */
    public PersonView getPerson(PersonId id) {
        return getPerson(id, null);
    }

    /**
     * Returns a person with the names of a date. A date before the first names gets the first names.
     *
     * @param id the ID
     * @param asOf the date of the names, or null for today
     * @return the person
     * @throws FuhitoException when the realm has no such person
     */
    public PersonView getPerson(PersonId id, LocalDate asOf) {
        return store.findById(id, dateOrToday(asOf)).map(this::toView)
                .orElseThrow(() -> FuhitoException.notFound("person.not_found", Map.of("id", id)));
    }

    /**
     * Returns every period of the names of a person.
     *
     * @param id the ID
     * @return the periods, oldest first. None for a person with no names.
     * @throws FuhitoException when the realm has no such person
     */
    public List<PersonNamePeriod> namesOf(PersonId id) {
        getPerson(id);
        return store.namesOf(id);
    }

    private LocalDate dateOrToday(LocalDate asOf) {
        return asOf == null ? today.ofRealm() : asOf;
    }

    /**
     * Deletes a person.
     *
     * @param id the ID
     * @throws FuhitoException when the person does not exist or something still names the person
     */
    public void deletePerson(PersonId id) {
        getPerson(id);
        guards.units().requireResource(id);
        if (inUse.test(id)) {
            throw FuhitoException.dataConflict("person.in_use", Map.of("id", id));
        }
        store.deleteById(id);
    }

    /**
     * Lists the people of the realm, ordered by ID, after a person, with the names of a date and without the names
     * of their Keycloak users.
     *
     * @param afterId the ID of the person before the page, or null to start at the first person
     * @param max the largest number of people to return
     * @param asOf the date of the names, or null for today
     * @return the people
     */
    public List<Person> listAfter(String afterId, int max, LocalDate asOf) {
        return store.listPage(afterId, 0, max, dateOrToday(asOf));
    }

    /**
     * Finds people of the realm, ordered by ID, from a cursor on, with the names of a date.
     *
     * @param search the filters, and the date of the names
     * @param first the number of people to skip, or null for 0
     * @param max the largest number of people to return, or null for 100. At most 1000 are returned.
     * @param after the cursor of the page before, or null to start at the first person
     * @return the people
     * @throws FuhitoException when the cursor is bad, or the request has a cursor and a number to skip
     */
    public List<PersonView> listPeople(PersonSearch search, Integer first, Integer max, String after) {
        Cursor.requireAlone(after, first);
        Page page = Page.ofRequest(first, max);
        String afterId = after == null ? null : Cursor.decodeValues(Cursor.PEOPLE, after).getFirst();
        PersonStore.PersonFilter filter = toFilter(search);
        List<Person> people = filter.userId() == null && filter.text() == null && filter.staffNumber() == null
                ? store.listPage(afterId, page.first(), page.max(), filter.date())
                : store.searchPage(filter, afterId, page.first(), page.max());
        Map<UserId, String> names = users.displayNames(people.stream()
                .filter(person -> person.names() == null && person.userId() != null)
                .map(Person::userId)
                .toList());
        return people.stream().map(person -> new PersonView(person,
                person.names() == null ? names.get(person.userId()) : null)).toList();
    }

    /**
     * Counts the people that {@link #listPeople} finds on all pages together.
     *
     * @param search the filters, and the date of the names
     * @return the number of people
     */
    public long countPeople(PersonSearch search) {
        return store.countMatching(toFilter(search));
    }

    private PersonStore.PersonFilter toFilter(PersonSearch search) {
        return new PersonStore.PersonFilter(search.userId(), stripToNull(search.text()), search.staffNumber(),
                dateOrToday(search.asOf()));
    }

    private static String stripToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    // The person gives the ID, the system that made it, and the version.
    private Person checkedPerson(Person person, PersonValues request, LocalDate validFrom,
            Function<UserId, Optional<Person>> ofUser) {
        PersonId id = person.id();
        Localized<PersonName> names = PersonName.checkedNames(request.primaryLanguage(), request.names());
        UserId userId = request.userId();
        if (userId == null && names == null) {
            throw FuhitoException.invalidValue("person.name_required", Map.of());
        }
        if (validFrom != null && names == null) {
            throw FuhitoException.invalidValue("person.valid_from_needs_names",
                    Map.of("validFrom", validFrom.toString()));
        }
        if (userId != null) {
            if (!users.userExists(userId)) {
                throw FuhitoException.invalidValue("person.user_unknown", Map.of("userId", userId));
            }
            Optional<Person> linked = ofUser.apply(userId);
            if (linked.isEmpty()) {
                guards.erased().requireNone(userId);
            } else if (!linked.get().id().equals(id)) {
                throw FuhitoException.dataConflict("person.user_taken",
                        Map.of("userId", userId, "personId", linked.get().id()));
            }
        }
        return new Person(id, userId, names,
                attributeRules.checkAttributes(AttributeDefinition.Target.PERSON, request.attributes()),
                person.source(), person.version(), validFrom, null);
    }

    private PersonView toView(Person person) {
        if (person.names() != null || person.userId() == null) {
            return new PersonView(person, null);
        }
        return new PersonView(person, users.displayName(person.userId()).orElse(null));
    }
}
