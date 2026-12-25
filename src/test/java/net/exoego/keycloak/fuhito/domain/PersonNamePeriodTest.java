package net.exoego.keycloak.fuhito.domain;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersonNamePeriodTest {

    private static final LocalDate APRIL = LocalDate.of(2021, 4, 1);
    private static final LocalDate OCTOBER = LocalDate.of(2021, 10, 1);
    private static final PersonId PERSON = new PersonId("00000000-0000-4000-8000-000000000001");

    private static PersonNamePeriodId periodId(String name) {
        return new PersonNamePeriodId(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString());
    }

    private static Localized<PersonName> japaneseName(String name) {
        return Localized.ofLanguage(Locale.forLanguageTag("ja"), new PersonName(name, null));
    }

    private static PersonNamePeriod periodNamed(LocalDate from, LocalDate to, String name) {
        return new PersonNamePeriod(periodId(name), PERSON, from, to, japaneseName(name));
    }

    @Test
    void rejectsAnEmptyOrReversedPeriod() {
        assertThrows(IllegalArgumentException.class, () -> periodNamed(APRIL, APRIL, "a"));
        assertThrows(IllegalArgumentException.class, () -> periodNamed(OCTOBER, APRIL, "a"));
    }

    @Test
    void holdsFromItsFirstDateUntilItsEnd() {
        PersonNamePeriod period = periodNamed(APRIL, OCTOBER, "a");

        assertFalse(period.holdsOn(APRIL.minusDays(1)));
        assertTrue(period.holdsOn(APRIL));
        assertTrue(period.holdsOn(OCTOBER.minusDays(1)));
        assertFalse(period.holdsOn(OCTOBER));
    }

    @Test
    void namesWithNoDatesHoldOnEveryDate() {
        PersonNamePeriod always = periodNamed(null, null, "a");

        assertTrue(always.holdsOn(LocalDate.of(1900, 1, 1)));
        assertTrue(always.holdsOn(LocalDate.of(2999, 1, 1)));
        assertTrue(periodNamed(null, APRIL, "a").holdsOn(APRIL.minusDays(1)));
        assertFalse(periodNamed(null, APRIL, "a").holdsOn(APRIL));
    }

    @Test
    void changesTheEndOrTheNamesAndKeepsTheRest() {
        PersonNamePeriod period = periodNamed(APRIL, null, "a");
        Localized<PersonName> renamed = new Localized<>(Locale.forLanguageTag("ja"),
                Map.of(Locale.forLanguageTag("ja"), new PersonName("佐藤 花子", "さとう はなこ"),
                        Locale.forLanguageTag("en"), new PersonName("Hanako Sato", null)));

        assertEquals(new PersonNamePeriod(periodId("a"), PERSON, APRIL, OCTOBER, japaneseName("a")),
                period.endingAt(OCTOBER));
        assertEquals(new PersonNamePeriod(periodId("a"), PERSON, APRIL, null, renamed), period.withNames(renamed));
    }

    @Test
    void aDateBeforeTheFirstPeriodGetsTheFirstNames() {
        PersonNamePeriod first = periodNamed(APRIL, OCTOBER, "a");
        PersonNamePeriod second = periodNamed(OCTOBER, null, "b");
        List<PersonNamePeriod> all = List.of(first, second);

        assertEquals(Optional.of(first), PersonNamePeriod.shownOn(all, APRIL.minusYears(10)));
        assertEquals(Optional.of(first), PersonNamePeriod.shownOn(all, APRIL));
        assertEquals(Optional.of(second), PersonNamePeriod.shownOn(all, OCTOBER));
    }

    @Test
    void aPersonWithNoNamesShowsNoneOnAnyDate() {
        assertEquals(Optional.empty(), PersonNamePeriod.shownOn(List.of(), APRIL));
    }

    @Test
    void aPersonTakesTheNamesAndTheirDates() {
        Person person = new Person(PERSON, null, japaneseName("山田 花子"), Map.of("k", "v"), null, 3);

        Person renamed = person.withNames(periodNamed(APRIL, OCTOBER, "佐藤 花子"));

        assertEquals(japaneseName("佐藤 花子"), renamed.names());
        assertEquals(APRIL, renamed.validFrom());
        assertEquals(OCTOBER, renamed.validTo());
        assertEquals(Map.of("k", "v"), renamed.attributes());
        assertEquals(3, renamed.version());
    }

    @Test
    void aPersonWithNoPeriodHasNoNamesAndNoDates() {
        Person person = new Person(PERSON, null, japaneseName("山田 花子"), Map.of(), null, 1, APRIL, OCTOBER);

        Person unnamed = person.withNames(null);

        assertNull(unnamed.names());
        assertNull(unnamed.validFrom());
        assertNull(unnamed.validTo());
    }
}
