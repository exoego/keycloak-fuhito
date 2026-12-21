package net.exoego.keycloak.fuhito.domain;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefItemPeriodTest {

    private static final LocalDate APRIL = LocalDate.of(2026, 4, 1);
    private static final LocalDate OCTOBER = LocalDate.of(2026, 10, 1);
    private static final RefItemId ITEM = new RefItemId("00000000-0000-4000-8000-000000000001");

    private static RefItemPeriodId periodId(String name) {
        return new RefItemPeriodId(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString());
    }

    private static Localized<RefItemName> englishName(String name) {
        return Localized.ofLanguage(Locale.forLanguageTag("en"), new RefItemName(name));
    }

    private static RefItemPeriod periodNamed(LocalDate from, LocalDate to, String name) {
        return new RefItemPeriod(periodId(name), ITEM, from, to, englishName(name));
    }

    @Test
    void rejectsAnEmptyOrReversedPeriod() {
        assertThrows(IllegalArgumentException.class, () -> periodNamed(APRIL, APRIL, "a"));
        assertThrows(IllegalArgumentException.class, () -> periodNamed(OCTOBER, APRIL, "a"));
    }

    @Test
    void holdsFromItsFirstDateUntilItsEnd() {
        RefItemPeriod period = periodNamed(APRIL, OCTOBER, "a");

        assertFalse(period.holdsOn(APRIL.minusDays(1)));
        assertTrue(period.holdsOn(APRIL));
        assertTrue(period.holdsOn(OCTOBER.minusDays(1)));
        assertFalse(period.holdsOn(OCTOBER));
    }

    @Test
    void namesWithNoDatesHoldOnEveryDate() {
        RefItemPeriod always = periodNamed(null, null, "a");

        assertTrue(always.holdsOn(LocalDate.of(1900, 1, 1)));
        assertTrue(always.holdsOn(LocalDate.of(2999, 1, 1)));
        assertTrue(periodNamed(null, APRIL, "a").holdsOn(APRIL.minusDays(1)));
        assertFalse(periodNamed(null, APRIL, "a").holdsOn(APRIL));
    }

    @Test
    void changesTheEndOrTheNamesAndKeepsTheRest() {
        RefItemPeriod period = periodNamed(APRIL, null, "a");
        Localized<RefItemName> renamed = new Localized<>(Locale.forLanguageTag("ja"),
                Map.of(Locale.forLanguageTag("ja"), new RefItemName("部長"), Locale.forLanguageTag("en"),
                new RefItemName("Manager")));

        assertEquals(new RefItemPeriod(periodId("a"), ITEM, APRIL, OCTOBER, englishName("a")),
                period.endingAt(OCTOBER));
        assertEquals(new RefItemPeriod(periodId("a"), ITEM, APRIL, null, renamed), period.withNames(renamed));
    }

    @Test
    void aDateBeforeTheFirstPeriodGetsTheFirstNames() {
        RefItemPeriod first = periodNamed(APRIL, OCTOBER, "a");
        RefItemPeriod second = periodNamed(OCTOBER, null, "b");
        List<RefItemPeriod> all = List.of(first, second);

        assertEquals(first, RefItemPeriod.shownOn(all, APRIL.minusYears(10)));
        assertEquals(first, RefItemPeriod.shownOn(all, APRIL));
        assertEquals(second, RefItemPeriod.shownOn(all, OCTOBER));
    }

    @Test
    void anItemTakesTheNamesAndTheirDates() {
        RefItem item = new RefItem(ITEM, RefKind.JOB_TITLE, new AnyRefItemCode("chief"), englishName("Chief"), 0,
                Map.of(), true);
        Localized<RefItemName> head = new Localized<>(Locale.forLanguageTag("ja"),
                Map.of(Locale.forLanguageTag("ja"), new RefItemName("部長"), Locale.forLanguageTag("en"),
                new RefItemName("Head")));

        RefItem renamed = item.withNames(new RefItemPeriod(periodId("n"), ITEM, APRIL, OCTOBER, head));

        assertEquals(head, renamed.names());
        assertEquals("Head", renamed.names().valueIn(Locale.forLanguageTag("en")).name());
        assertEquals(APRIL, renamed.validFrom());
        assertEquals(OCTOBER, renamed.validTo());
        assertEquals(new AnyRefItemCode("chief"), renamed.code());
    }
}
