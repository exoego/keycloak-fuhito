package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PlaceSpan;
import net.exoego.keycloak.fuhito.domain.UnitDefaults;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaceChangesTest {

    private static final LocalDate APRIL = LocalDate.parse("2026-04-01");
    private static final LocalDate OCTOBER = LocalDate.parse("2026-10-01");

    private static ValidPeriod periodFrom(LocalDate date) {
        return ValidPeriod.startingAt(date);
    }

    private static UnitDefaults unitDefaults(String workLocation, String costCenter) {
        return new UnitDefaults(itemId(workLocation), itemId(costCenter));
    }

    private static PlaceSpan newSpan(String unit, ValidPeriod period, String workLocation, String costCenter) {
        return new PlaceSpan(unitId(unit), period, itemId(workLocation), itemId(costCenter));
    }

    // What the top unit takes from above, from each date.
    private static Supplier<NavigableMap<LocalDate, UnitDefaults>> topValues(Object... datesAndValues) {
        NavigableMap<LocalDate, UnitDefaults> top = new TreeMap<>();
        for (int i = 0; i < datesAndValues.length; i += 2) {
            top.put((LocalDate) datesAndValues[i], (UnitDefaults) datesAndValues[i + 1]);
        }
        return () -> top;
    }

    @Test
    void aUnitThatTakesAValueFromTheTopChangesOnTheDatesOnWhichTheTopChanges() {
        // The top gets another work location from October. The ward takes both values from it, and the clinic has
        // its own work location.
        ValidPeriod untilOctober = new ValidPeriod(APRIL, OCTOBER);
        List<PlaceSpan> before = List.of(newSpan("top", periodFrom(APRIL), "tokyo", "cc"),
                newSpan("ward", periodFrom(APRIL), "tokyo", "cc"), newSpan("clinic", periodFrom(APRIL), "osaka", "cc"));
        List<PlaceSpan> after = List.of(newSpan("top", untilOctober, "tokyo", "cc"),
                newSpan("top", periodFrom(OCTOBER), "kyoto", "cc"),
                newSpan("ward", untilOctober, "tokyo", "cc"), newSpan("ward", periodFrom(OCTOBER), "kyoto", "cc"),
                newSpan("clinic", untilOctober, "osaka", "cc"), newSpan("clinic", periodFrom(OCTOBER), "osaka", "cc"));
        UnitDefaults tokyo = unitDefaults("tokyo", "cc");

        Map<OrgUnitId, PlaceChanges.Changed> changed = PlaceChanges.changedUnits(
                new PlaceChanges.Applying(before, topValues(APRIL, tokyo)),
                new PlaceChanges.Applying(after, topValues(APRIL, tokyo, OCTOBER, unitDefaults("kyoto", "cc"))));

        assertEquals(Map.of(unitId("top"), new PlaceChanges.Changed(List.of(periodFrom(OCTOBER)), List.of()),
                unitId("ward"), new PlaceChanges.Changed(List.of(periodFrom(OCTOBER)), List.of())), changed);
    }

    @Test
    void aValueThatNoUnitDownFromTheTopHasComesFromTheTop() {
        // The ward has no cost center down from the top, so it takes the one that applies to the top.
        List<PlaceSpan> spans = List.of(newSpan("ward", periodFrom(APRIL), "tokyo", null));

        Map<OrgUnitId, PlaceChanges.Changed> changed = PlaceChanges.changedUnits(
                new PlaceChanges.Applying(spans, topValues(APRIL, unitDefaults("osaka", "cc"))),
                new PlaceChanges.Applying(spans, topValues(APRIL, unitDefaults("osaka", "cc"), OCTOBER,
                        unitDefaults("osaka", "cc-new"))));

        assertEquals(Map.of(unitId("ward"), new PlaceChanges.Changed(List.of(), List.of(periodFrom(OCTOBER)))),
                changed);
    }

    @Test
    void whatTheTopTakesFromAboveIsNotReadWhenEverySpanHasBothValues() {
        Supplier<NavigableMap<LocalDate, UnitDefaults>> unread = () -> {
            throw new AssertionError("read");
        };
        List<PlaceSpan> before = List.of(newSpan("ward", periodFrom(APRIL), "tokyo", "cc"));
        List<PlaceSpan> after = List.of(newSpan("ward", periodFrom(APRIL), "osaka", "cc"));

        assertEquals(Map.of(unitId("ward"), new PlaceChanges.Changed(List.of(periodFrom(APRIL)), List.of())),
                PlaceChanges.changedUnits(new PlaceChanges.Applying(before, unread),
                        new PlaceChanges.Applying(after, unread)));
    }

    @Test
    void theDatesOfOneValueThatFollowEachOtherBecomeOnePeriod() {
        List<PlaceSpan> before = List.of(newSpan("ward", new ValidPeriod(APRIL, OCTOBER), "tokyo", null),
                newSpan("ward", periodFrom(OCTOBER), "tokyo", null));
        List<PlaceSpan> after = List.of(newSpan("ward", periodFrom(APRIL), "osaka", null));
        Supplier<NavigableMap<LocalDate, UnitDefaults>> top = topValues(APRIL, unitDefaults(null, "cc"));

        assertEquals(Map.of(unitId("ward"), new PlaceChanges.Changed(List.of(periodFrom(APRIL)), List.of())),
                PlaceChanges.changedUnits(new PlaceChanges.Applying(before, top),
                        new PlaceChanges.Applying(after, top)));
    }

    @Test
    void aUnitThatIsBelowOnlyOnSomeDatesChangesOnThoseDates() {
        Supplier<NavigableMap<LocalDate, UnitDefaults>> top = topValues(APRIL, UnitDefaults.NONE);
        List<PlaceSpan> before = List.of(newSpan("ward", periodFrom(APRIL), "tokyo", "cc"));
        List<PlaceSpan> after = List.of(newSpan("ward", new ValidPeriod(APRIL, OCTOBER), "tokyo", "cc"));

        PlaceChanges.Changed ward = PlaceChanges.changedUnits(new PlaceChanges.Applying(before, top),
                new PlaceChanges.Applying(after, top)).get(unitId("ward"));

        assertEquals(new PlaceChanges.Changed(List.of(periodFrom(OCTOBER)), List.of(periodFrom(OCTOBER))), ward);
        assertEquals(List.of(periodFrom(OCTOBER)), ward.datesOf(false));
        assertEquals(Map.of(), PlaceChanges.changedUnits(new PlaceChanges.Applying(before, top),
                new PlaceChanges.Applying(before, top)));
    }

    @Test
    void anAssignmentReadsEachPeriodOnItsDateNearestToToday() {
        List<ValidPeriod> changed = List.of(new ValidPeriod(APRIL, OCTOBER));
        LocalDate today = LocalDate.parse("2026-06-15");

        // A period of today, one that ended in May, one that starts in August, and one that ended in March.
        assertTrue(PlaceChanges.readsChanged(changed, periodFrom(LocalDate.parse("2020-04-01")), today));
        assertTrue(PlaceChanges.readsChanged(changed, new ValidPeriod(LocalDate.parse("2020-04-01"),
                LocalDate.parse("2026-05-01")), today));
        assertTrue(PlaceChanges.readsChanged(changed, periodFrom(LocalDate.parse("2026-08-01")), today));
        assertFalse(PlaceChanges.readsChanged(changed, new ValidPeriod(LocalDate.parse("2020-04-01"), APRIL), today));
        // A period that starts after the change is read on its first date.
        assertFalse(PlaceChanges.readsChanged(changed, periodFrom(OCTOBER), today));
    }
}
