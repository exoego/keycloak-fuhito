package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.service.PersonView.NameSource;
import net.exoego.keycloak.fuhito.store.UserDirectory;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.PeopleNames.japaneseNames;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

// Today is 2026-06-15.
class PersonNamePeriodsTest {

    private static final String YAMADA = "山田 花子";
    private static final String SATO = "佐藤 花子";

    private static final UserDirectory USERS = new UserDirectory() {
        @Override
        public boolean userExists(UserId userId) {
            return userId.equals(userId("hanako"));
        }

        @Override
        public Optional<String> displayName(UserId userId) {
            return Optional.of("Hanako Keycloak");
        }
    };

    private final PersonService service = new PersonService(new MemoryPersonStore(), new MemoryExternalIdStore(),
            USERS, id -> false)
            .withToday(Today.ofClock(Clock.fixed(Instant.parse("2026-06-15T03:00:00Z"), ZoneOffset.UTC)));

    private static PersonValues valuesNamed(String user, String name) {
        return new PersonValues(user == null ? null : userId(user), TestIds.languageOf("ja"), japaneseNames(name),
                null, null, null);
    }

    private static PersonValues valuesWithNoNames(String user) {
        return new PersonValues(user == null ? null : userId(user), null, null, null, null, null);
    }

    private PersonId createYamada(LocalDate validFrom) {
        return service.createPerson(valuesNamed(null, YAMADA), validFrom).person().id();
    }

    private PersonView renamePerson(PersonId id, String name, String validFrom) {
        return service.replacePerson(id, valuesNamed(null, name), validFrom == null ? null : LocalDate.parse(validFrom))
                .view();
    }

    private List<String> periodsOf(PersonId id) {
        return service.namesOf(service.findPerson(id).orElseThrow()).stream()
                .map(n -> n.validFrom() + ".." + n.validTo() + " " + n.names().primaryValue().name())
                .toList();
    }

    private String nameOn(PersonId id, String date) {
        return service.getPerson(id, LocalDate.parse(date)).namesFor(null).name();
    }

    private List<PersonId> foundBy(String text, String asOf) {
        PersonSearch search = new PersonSearch(null, text, null, asOf == null ? null : LocalDate.parse(asOf));
        List<PersonId> found = service.listPeople(search, null, null, null).stream()
                .map(view -> view.person().id()).toList();
        assertEquals(found.size(), service.countPeople(search));
        return found;
    }

    private String failureOf(Runnable write) {
        return assertThrows(FuhitoException.class, write::run).errorCode();
    }

    @Test
    void aPersonWithoutADateHasItsNamesOnEveryDate() {
        PersonView created = service.createPerson(valuesNamed(null, YAMADA));
        PersonId id = created.person().id();

        assertNull(created.person().validFrom());
        assertNull(created.person().validTo());
        assertEquals(YAMADA, nameOn(id, "1900-01-01"));
        assertEquals(List.of("null..null " + YAMADA), periodsOf(id));
    }

    @Test
    void aRenameFromADateKeepsTheOldNameForTheDatesBefore() {
        PersonId id = createYamada(null);

        PersonView renamed = renamePerson(id, SATO, "2021-04-01");

        assertEquals(SATO, renamed.namesFor(null).name());
        assertEquals(LocalDate.of(2021, 4, 1), renamed.person().validFrom());
        assertNull(renamed.person().validTo());
        assertEquals(YAMADA, nameOn(id, "2021-03-31"));
        assertEquals(LocalDate.of(2021, 4, 1), service.getPerson(id, LocalDate.parse("2021-03-31")).person().validTo());
        assertEquals(SATO, nameOn(id, "2021-04-01"));
        assertEquals(SATO, service.getPerson(id).namesFor(null).name());
        assertEquals(List.of("null..2021-04-01 " + YAMADA, "2021-04-01..null " + SATO), periodsOf(id));
    }

    @Test
    void aSearchReadsTheNamesOfItsDateAndOfNoOtherPeriod() {
        PersonId id = createYamada(null);
        renamePerson(id, SATO, "2021-04-01");

        assertEquals(List.of(), foundBy("山田", null));
        assertEquals(List.of(id), foundBy("佐藤", null));
        assertEquals(List.of(id), foundBy("山田", "2021-03-31"));
        assertEquals(List.of(), foundBy("佐藤", "2021-03-31"));
        assertEquals(YAMADA, service.listPeople(new PersonSearch(null, null, null, LocalDate.parse("2020-01-01")),
                null, null, null).getFirst().namesFor(null).name());
    }

    @Test
    void aRenameInsideAPastPeriodLastsUntilTheNextStoredNames() {
        PersonId id = createYamada(null);
        renamePerson(id, "C", "2021-04-01");

        renamePerson(id, "B", "2018-10-01");

        assertEquals(List.of("null..2018-10-01 " + YAMADA, "2018-10-01..2021-04-01 B", "2021-04-01..null C"),
                periodsOf(id));
    }

    @Test
    void aRenameOnTheFirstDateOfStoredNamesCorrectsThem() {
        PersonId id = createYamada(null);
        renamePerson(id, "C", "2021-04-01");

        renamePerson(id, "D", "2021-04-01");

        assertEquals(List.of("null..2021-04-01 " + YAMADA, "2021-04-01..null D"), periodsOf(id));
    }

    @Test
    void aRenameWithoutADateChangesTheNamesOfToday() {
        PersonId id = createYamada(null);
        renamePerson(id, "C", "2027-04-01");

        PersonView renamed = renamePerson(id, "Head", null);

        assertEquals("Head", renamed.namesFor(null).name());
        assertEquals(List.of("null..2027-04-01 Head", "2027-04-01..null C"), periodsOf(id));
    }

    @Test
    void namesFromADateStartThere() {
        PersonView created = service.createPerson(valuesNamed(null, YAMADA), LocalDate.parse("2015-04-01"));
        PersonId id = created.person().id();

        assertEquals(LocalDate.of(2015, 4, 1), created.person().validFrom());
        // The person has no dates of its own, so an earlier date gets the first names.
        assertEquals(YAMADA, nameOn(id, "2010-01-01"));
        assertEquals(List.of(id), foundBy("山田", "2010-01-01"));
        assertEquals(List.of("2015-04-01..null " + YAMADA), periodsOf(id));
    }

    @Test
    void aRenameBeforeTheFirstNamesLastsUntilThem() {
        PersonId id = createYamada(LocalDate.parse("2015-04-01"));

        renamePerson(id, "旧姓 花子", "2010-04-01");

        assertEquals(List.of("2010-04-01..2015-04-01 旧姓 花子", "2015-04-01..null " + YAMADA), periodsOf(id));
        assertEquals("旧姓 花子", nameOn(id, "2009-01-01"));
    }

    @Test
    void theSameNamesMakeNoNewPeriod() {
        PersonId id = createYamada(null);

        renamePerson(id, YAMADA, "2021-04-01");

        assertEquals(List.of("null..null " + YAMADA), periodsOf(id));
    }

    @Test
    void aWriteWithNoNamesRemovesEveryPeriodOfAPersonWithAUser() {
        PersonId id = service.createPerson(valuesNamed("hanako", YAMADA)).person().id();
        service.replacePerson(id, valuesNamed("hanako", SATO), LocalDate.parse("2021-04-01"));

        PersonView unnamed = service.replacePerson(id, valuesWithNoNames("hanako")).view();

        assertNull(unnamed.person().names());
        assertEquals(NameSource.KEYCLOAK, unnamed.nameSource());
        assertEquals(List.of(), periodsOf(id));
        // Keycloak keeps no old names, so every date gets the name of today.
        assertEquals("Hanako Keycloak", nameOn(id, "2020-01-01"));
        assertEquals("Hanako Keycloak", nameOn(id, "2026-06-15"));
    }

    @Test
    void aFirstDateWithNoNamesFails() {
        PersonId id = service.createPerson(valuesNamed("hanako", YAMADA)).person().id();

        assertEquals("person.valid_from_needs_names",
                failureOf(() -> service.replacePerson(id, valuesWithNoNames("hanako"), LocalDate.parse("2021-04-01"))));
        assertEquals(List.of("null..null " + YAMADA), periodsOf(id));
        assertEquals("person.valid_from_needs_names",
                failureOf(() -> service.createPerson(valuesWithNoNames("hanako"), LocalDate.parse("2021-04-01"))));
    }

    @Test
    void aPersonWithNoNamesGetsItsFirstNamesFromADateOrForEveryDate() {
        PersonId dated = service.createPerson(valuesWithNoNames("hanako")).person().id();

        PersonView named = service.replacePerson(dated, valuesNamed("hanako", YAMADA),
                LocalDate.parse("2015-04-01")).view();

        assertEquals(NameSource.RECORD, named.nameSource());
        assertEquals(List.of("2015-04-01..null " + YAMADA), periodsOf(dated));
        assertEquals(YAMADA, nameOn(dated, "2010-01-01"));

        service.replacePerson(dated, valuesWithNoNames("hanako"));
        service.replacePerson(dated, valuesNamed("hanako", SATO));

        assertEquals(List.of("null..null " + SATO), periodsOf(dated));
    }

    @Test
    void aPersonWithNoUserKeepsItsNamesWhenAWriteHasNone() {
        PersonId id = createYamada(null);
        renamePerson(id, SATO, "2021-04-01");

        assertEquals("person.name_required", failureOf(() -> service.replacePerson(id, valuesWithNoNames(null))));

        assertEquals(List.of("null..2021-04-01 " + YAMADA, "2021-04-01..null " + SATO), periodsOf(id));
    }
}
