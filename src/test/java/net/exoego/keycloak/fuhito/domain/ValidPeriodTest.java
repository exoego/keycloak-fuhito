package net.exoego.keycloak.fuhito.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ValidPeriodTest {

    private static LocalDate aprilDay(int dayOfApril) {
        return LocalDate.of(2026, 4, dayOfApril);
    }

    private static ValidPeriod aprilPeriod(int from, int to) {
        return new ValidPeriod(aprilDay(from), aprilDay(to));
    }

    private static ValidPeriod openFrom(int from) {
        return ValidPeriod.startingAt(aprilDay(from));
    }

    @Test
    void rejectsAMissingStart() {
        assertThrows(NullPointerException.class, () -> new ValidPeriod(null, aprilDay(2)));
    }

    @Test
    void rejectsAnEmptyOrReversedRange() {
        assertThrows(IllegalArgumentException.class, () -> aprilPeriod(5, 5));
        assertThrows(IllegalArgumentException.class, () -> aprilPeriod(5, 4));
    }

    @Test
    void acceptsASingleDay() {
        assertEquals(aprilDay(6), aprilPeriod(5, 6).to());
    }

    @Test
    void knowsWhetherItHasAnEnd() {
        assertTrue(openFrom(5).isOpenEnded());
        assertNull(openFrom(5).to());
        assertFalse(aprilPeriod(5, 10).isOpenEnded());
    }

    @Test
    void containsItsStartAndNotItsEnd() {
        ValidPeriod p = aprilPeriod(5, 10);
        assertFalse(p.containsDate(aprilDay(4)));
        assertTrue(p.containsDate(aprilDay(5)));
        assertTrue(p.containsDate(aprilDay(9)));
        assertFalse(p.containsDate(aprilDay(10)));
    }

    @Test
    void containsEveryLaterDateWhenOpenEnded() {
        assertFalse(openFrom(5).containsDate(aprilDay(4)));
        assertTrue(openFrom(5).containsDate(LocalDate.of(2999, 1, 1)));
    }

    @Test
    void adjacentPeriodsDoNotOverlap() {
        assertFalse(aprilPeriod(5, 10).overlapsPeriod(aprilPeriod(10, 15)));
        assertFalse(aprilPeriod(10, 15).overlapsPeriod(aprilPeriod(5, 10)));
    }

    @Test
    void periodsThatShareADateOverlap() {
        assertTrue(aprilPeriod(5, 10).overlapsPeriod(aprilPeriod(9, 15)));
        assertTrue(aprilPeriod(9, 15).overlapsPeriod(aprilPeriod(5, 10)));
        assertTrue(aprilPeriod(5, 10).overlapsPeriod(aprilPeriod(6, 7)));
    }

    @Test
    void openEndedPeriodsOverlapEverythingLater() {
        assertTrue(openFrom(5).overlapsPeriod(aprilPeriod(20, 25)));
        assertTrue(aprilPeriod(20, 25).overlapsPeriod(openFrom(5)));
        assertTrue(openFrom(5).overlapsPeriod(openFrom(20)));
        assertFalse(openFrom(10).overlapsPeriod(aprilPeriod(5, 10)));
        assertFalse(aprilPeriod(5, 10).overlapsPeriod(openFrom(10)));
    }

    @Test
    void enclosesAPeriodInside() {
        ValidPeriod p = aprilPeriod(5, 10);
        assertTrue(p.enclosesPeriod(aprilPeriod(5, 10)));
        assertTrue(p.enclosesPeriod(aprilPeriod(6, 9)));
        assertFalse(p.enclosesPeriod(aprilPeriod(4, 9)));
        assertFalse(p.enclosesPeriod(aprilPeriod(6, 11)));
        assertFalse(p.enclosesPeriod(openFrom(6)));
    }

    @Test
    void openEndedPeriodEnclosesEverythingLater() {
        assertTrue(openFrom(5).enclosesPeriod(aprilPeriod(5, 10)));
        assertTrue(openFrom(5).enclosesPeriod(openFrom(6)));
        assertFalse(openFrom(5).enclosesPeriod(openFrom(4)));
    }

    @Test
    void intersectsOverlappingPeriods() {
        assertEquals(Optional.of(aprilPeriod(7, 10)), aprilPeriod(5, 10).sharedPeriod(aprilPeriod(7, 15)));
        assertEquals(Optional.of(aprilPeriod(7, 10)), aprilPeriod(7, 15).sharedPeriod(aprilPeriod(5, 10)));
        assertEquals(Optional.of(aprilPeriod(6, 8)), aprilPeriod(5, 10).sharedPeriod(aprilPeriod(6, 8)));
        assertEquals(Optional.of(aprilPeriod(7, 10)), aprilPeriod(5, 10).sharedPeriod(openFrom(7)));
        assertEquals(Optional.of(aprilPeriod(7, 10)), openFrom(7).sharedPeriod(aprilPeriod(5, 10)));
        assertEquals(Optional.of(openFrom(9)), openFrom(5).sharedPeriod(openFrom(9)));
        assertEquals(Optional.empty(), aprilPeriod(5, 10).sharedPeriod(aprilPeriod(10, 15)));
    }

    @Test
    void changesTheEnd() {
        assertEquals(aprilPeriod(5, 8), aprilPeriod(5, 10).endingAt(aprilDay(8)));
        assertEquals(aprilPeriod(5, 8), openFrom(5).endingAt(aprilDay(8)));
        assertEquals(openFrom(5), aprilPeriod(5, 10).endingAt(null));
        assertThrows(IllegalArgumentException.class, () -> aprilPeriod(5, 10).endingAt(aprilDay(5)));
    }

    @Test
    void splitsInTwo() {
        assertEquals(List.of(aprilPeriod(5, 7), aprilPeriod(7, 10)), aprilPeriod(5, 10).splitAt(aprilDay(7)));
        assertEquals(List.of(aprilPeriod(5, 7), openFrom(7)), openFrom(5).splitAt(aprilDay(7)));
    }

    @Test
    void doesNotSplitAtItsEdgesOrOutside() {
        ValidPeriod p = aprilPeriod(5, 10);
        assertThrows(IllegalArgumentException.class, () -> p.splitAt(aprilDay(4)));
        assertThrows(IllegalArgumentException.class, () -> p.splitAt(aprilDay(5)));
        assertThrows(IllegalArgumentException.class, () -> p.splitAt(aprilDay(10)));
        assertThrows(IllegalArgumentException.class, () -> p.splitAt(aprilDay(11)));
    }

    @Test
    void tellsWhetherItStillRunsAfterADate() {
        ValidPeriod closed = new ValidPeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 5, 1));

        assertTrue(closed.endsAfter(LocalDate.of(2026, 4, 30)));
        assertFalse(closed.endsAfter(LocalDate.of(2026, 5, 1)));
        assertTrue(closed.endsAfter(LocalDate.of(2026, 3, 1)));
        assertTrue(ValidPeriod.startingAt(LocalDate.of(2026, 4, 1)).endsAfter(LocalDate.of(2099, 1, 1)));
    }

    @Test
    void findsItsDateNearestToADate() {
        ValidPeriod closed = new ValidPeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 5, 1));

        assertEquals(LocalDate.of(2026, 4, 1), closed.nearestDate(LocalDate.of(2026, 1, 1)));
        assertEquals(LocalDate.of(2026, 4, 15), closed.nearestDate(LocalDate.of(2026, 4, 15)));
        assertEquals(LocalDate.of(2026, 4, 30), closed.nearestDate(LocalDate.of(2026, 5, 1)));
        assertEquals(LocalDate.of(2099, 1, 1),
                ValidPeriod.startingAt(LocalDate.of(2026, 4, 1)).nearestDate(LocalDate.of(2099, 1, 1)));
    }
}
