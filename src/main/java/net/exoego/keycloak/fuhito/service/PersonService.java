package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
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
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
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

    /**
     * Creates the service.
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
     * Creates the service with a check of free attributes.
     *
     * @param store the storage of people of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param users the users of the realm
     * @param inUse tells whether a period of service, a qualification, or a reporting line names the person with an ID
     * @param attributeRules the check of free attributes against the definitions of the realm
     */
    public PersonService(PersonStore store, ExternalIdStore externalIds, UserDirectory users,
            Predicate<PersonId> inUse, AttributeRules attributeRules) {
        this(store, externalIds, users, inUse, attributeRules, Guards.NONE);
    }

    private PersonService(PersonStore store, ExternalIdStore externalIds, UserDirectory users,
            Predicate<PersonId> inUse, AttributeRules attributeRules, Guards guards) {
        this.attributeRules = attributeRules;
        this.store = store;
        this.externalIdStore = externalIds;
        this.guards = guards;
        this.externalIds = new ExternalIdWrites<>(externalIds, IdKind.PERSON, guards);
        this.users = users;
        this.inUse = inUse;
    }

    /**
     * Returns the same operations with the checks of a caller.
     *
     * @param checks the checks of a write
     * @return the operations
     */
    public PersonService withGuards(Guards checks) {
        return new PersonService(store, externalIdStore, users, inUse, attributeRules, checks);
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
        return new PersonService(store, externalIdStore, users, inUse, attributeRules.rememberingReads(), guards);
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
     * Finds a person by ID.
     *
     * @param id the ID of the person
     * @return the person, or empty when the realm has none with the ID
     */
    // sloplint-allow(slop/passthrough-wrapper): the callers would get the store, whose writes skip the checks here
    public Optional<Person> findPerson(PersonId id) {
        return store.findById(id);
    }

    /**
     * Finds several people by ID, with one read.
     *
     * @param ids the IDs of the people
     * @return the people that the realm has, by ID
     */
    Map<PersonId, Person> findAll(Collection<PersonId> ids) {
        Map<PersonId, Person> found = new HashMap<>();
        store.findAll(ids).forEach(person -> found.put(person.id(), person));
        return found;
    }

    /**
     * Creates a person.
     *
     * @param request the values of the request. The person keeps the source as the system that made it.
     * @return the new person
     * @throws FuhitoException when a value is bad, the user or the ID is taken, or the person of the user was erased
     */
    public PersonView createPerson(PersonValues request) {
        NewPeople people = new NewPeople(externalIds);
        PersonView created = people.createPerson(request);
        people.insertNew();
        return created;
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
         * Checks a new person as {@link PersonService#createPerson} does, and keeps it for {@link #insertNew}.
         *
         * @param request the values of the request
         * @return the new person
         */
        PersonView createPerson(PersonValues request) {
            Checks.requiredValue("body", request);
            guards.units().requireAnyUnit();
            ExternalIdRow.Pair externalId = ids.checkPair(null, request.source(), request.externalId());
            Person person = checkedPerson(ExtensionId.randomId(PersonId::new), request,
                    request.source(), 1, this::ofUser);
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
            people.forEach(store::insertNew);
            externalIdStore.insertAll(List.copyOf(rows));
            people.clear();
            rows.clear();
        }
    }

    /**
     * Replaces the names, the attributes, and the link to a Keycloak user. An external ID of the request is stored
     * as the ID that the system of its source has for the person. The person keeps the system that made it.
     * A link, an unlink, or another user changes the read of each record of the person, so their versions count up.
     *
     * @param id the ID
     * @param request the new values
     * @return the changed person, and the records whose read changed
     * @throws FuhitoException when the person does not exist, a value is bad, or the external ID belongs to another
     *         person
     */
    public Replaced replacePerson(PersonId id, PersonValues request) {
        Checks.requiredValue("body", request);
        Person current = getPerson(id).person();
        guards.units().requireResource(id);
        ExternalIdRow.Pair externalId = externalIds.checkPair(id, request.source(), request.externalId());
        Person replaced = checkedPerson(id, request, current.source(), current.version(), store::findByUser);
        guards.masked().requireNone(id, "names", replaced.names());
        guards.masked().requireNone(id, "attributes", replaced.attributes());
        store.updateExisting(replaced);
        externalIds.storePair(id, externalId);
        List<PropagatedChange> propagated = Objects.equals(current.userId(), replaced.userId()) ? List.of()
                : store.countUpReadsOfUser(id);
        return new Replaced(getPerson(id), propagated);
    }

    /**
     * Returns a person.
     *
     * @param id the ID
     * @return the person
     * @throws FuhitoException when the realm has no such person
     */
    public PersonView getPerson(PersonId id) {
        return store.findById(id).map(this::toView)
                .orElseThrow(() -> FuhitoException.notFound("person.not_found", Map.of("id", id)));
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
     * Lists the people of the realm, ordered by ID.
     *
     * @param userId the ID of a Keycloak user, to return only the person linked to it, or null for everyone
     * @param first the number of people to skip, or null for 0
     * @param max the largest number of people to return, or null for 100. At most 1000 are returned.
     * @return the people
     */
    public List<PersonView> listPeople(UserId userId, Integer first, Integer max) {
        return listPeople(userId, first, max, null);
    }

    /**
     * Lists the people of the realm, ordered by ID, from a cursor on.
     *
     * @param userId the ID of a Keycloak user, to return only the person linked to it, or null for everyone
     * @param first the number of people to skip, or null for 0
     * @param max the largest number of people to return, or null for 100. At most 1000 are returned.
     * @param after the cursor of the page before, or null to start at the first person
     * @return the people
     * @throws FuhitoException when the cursor is bad, or the request has a cursor and a number to skip
     */
    public List<PersonView> listPeople(UserId userId, Integer first, Integer max, String after) {
        return listPeople(userId, null, null, first, max, after);
    }

    /**
     * Lists the people of the realm, ordered by ID, after a person, without the names of their Keycloak users.
     *
     * @param afterId the ID of the person before the page, or null to start at the first person
     * @param max the largest number of people to return
     * @return the people
     */
    public List<Person> listAfter(String afterId, int max) {
        return store.listPage(afterId, 0, max);
    }

    /**
     * Finds people of the realm, ordered by ID, from a cursor on.
     *
     * @param userId the ID of the Keycloak user that the person is linked to, or null for any
     * @param text a text that a name of the person or of its Keycloak user has, in any case, or null for any
     * @param staffNumber a staff number that a period of service of the person has, or null for any
     * @param first the number of people to skip, or null for 0
     * @param max the largest number of people to return, or null for 100. At most 1000 are returned.
     * @param after the cursor of the page before, or null to start at the first person
     * @return the people
     * @throws FuhitoException when the cursor is bad, or the request has a cursor and a number to skip
     */
    public List<PersonView> listPeople(UserId userId, String text, StaffNumber staffNumber, Integer first, Integer max,
            String after) {
        Cursor.requireAlone(after, first);
        Page page = Page.ofRequest(first, max);
        String afterId = after == null ? null : Cursor.decodeValues(Cursor.PEOPLE, after).getFirst();
        String search = stripToNull(text);
        List<Person> people = userId == null && search == null && staffNumber == null
                ? store.listPage(afterId, page.first(), page.max())
                : store.searchPage(userId, search, staffNumber, afterId, page.first(), page.max());
        Map<UserId, String> names = users.displayNames(people.stream()
                .filter(person -> person.names() == null && person.userId() != null)
                .map(Person::userId)
                .toList());
        return people.stream().map(person -> new PersonView(person,
                person.names() == null ? names.get(person.userId()) : null)).toList();
    }

    /**
     * Counts the people that {@link #listPeople(UserId, String, StaffNumber, Integer, Integer, String)} finds on all
     * pages together.
     *
     * @param userId the ID of the Keycloak user that the person is linked to, or null for any
     * @param text a text that a name of the person or of its Keycloak user has, in any case, or null for any
     * @param staffNumber a staff number that a period of service of the person has, or null for any
     * @return the number of people
     */
    public long countPeople(UserId userId, String text, StaffNumber staffNumber) {
        return store.countMatching(userId, stripToNull(text), staffNumber);
    }

    private static String stripToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private Person checkedPerson(PersonId id, PersonValues request, SourceSystem source, long version,
            Function<UserId, Optional<Person>> ofUser) {
        Localized<PersonName> names = PersonName.checkedNames(request.primaryLanguage(), request.names());
        UserId userId = request.userId();
        if (userId == null && names == null) {
            throw FuhitoException.invalidValue("person.name_required", Map.of());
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
                attributeRules.checkAttributes(AttributeDefinition.Target.PERSON, request.attributes()), source,
                version);
    }

    private PersonView toView(Person person) {
        if (person.names() != null || person.userId() == null) {
            return new PersonView(person, null);
        }
        return new PersonView(person, users.displayName(person.userId()).orElse(null));
    }
}
