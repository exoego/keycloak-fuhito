package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLinkId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The real time is 01:00 on April 1 in Tokyo. It is 12:00 on March 31 in New York.
 */
class UnitDaysTest {

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private static final Clock BASE = Clock.fixed(Instant.parse("2026-03-31T16:00:00Z"), ZoneOffset.UTC);
    private static final BusinessDay.Rule TOKYO = BusinessDay.realmRule("Asia/Tokyo", null);
    private static final LocalDate APRIL_1 = LocalDate.of(2026, 4, 1);
    private static final LocalDate MARCH_31 = LocalDate.of(2026, 3, 31);
    private static final LocalDate MARCH_30 = LocalDate.of(2026, 3, 30);

    private final MemoryOrgUnitStore store = new MemoryOrgUnitStore();
    private final OrgUnitService orgUnits = new OrgUnitService(
            new OrgUnitStores(store, externalIds, new MemoryAssignmentStore(), new MemoryRefItemStore()),
            Today.ofClock(BASE));

    private OrgUnitId createUnit(String name, OrgUnitId parentId) {
        return orgUnits.createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames(name), null, parentId,
                LocalDate.parse("2020-04-01"), null,
                null, null, null)).unit().id();
    }

    private UnitDays newDays() {
        return new UnitDays(store, TOKYO, BASE);
    }

    @Test
    void withNoSettingsEveryUnitIsOnTheDateOfTheRealm() {
        OrgUnitId root = createUnit("Corporation", null);
        OrgUnitId child = createUnit("Office", root);

        assertEquals(APRIL_1, newDays().ofRealm());
        assertEquals(APRIL_1, newDays().ofUnit(root));
        assertEquals(APRIL_1, newDays().ofUnit(child));
        assertEquals(APRIL_1, newDays().ofUnit(unitId("no-such-unit")));
        assertEquals(Set.of(APRIL_1), newDays().datesEverywhere());
    }

    @Test
    void aRealmWithNoUnitOfItsOwnTimeReadsNoTree() {
        OrgUnitId root = createUnit("Root", null);
        OrgUnitId child = createUnit("Child", root);
        UnitDays days = newDays();

        assertEquals(APRIL_1, days.ofUnit(child));
        assertEquals(APRIL_1, days.ofUnit(root));
        assertEquals(0, store.lineReads);

        // With one unit that sets its own time, a unit is looked up once, and then remembered.
        orgUnits.setTime(root, BusinessDay.unitZoneOf("UTC"), null);
        UnitDays again = newDays();
        assertEquals(MARCH_31, again.ofUnit(child));
        assertEquals(MARCH_31, again.ofUnit(child));
        assertEquals(1, store.lineReads);
    }

    @Test
    void theNearestSettingWinsAndEachSettingIsLookedUpOnItsOwn() {
        OrgUnitId japan = createUnit("Japan", null);
        OrgUnitId america = createUnit("America", null);
        OrgUnitId sales = createUnit("Sales", america);
        OrgUnitId team = createUnit("Team", sales);
        OrgUnitId desk = createUnit("Desk", team);
        orgUnits.setTime(america, BusinessDay.unitZoneOf("America/New_York"), null);
        // After 13:00 the date changes, so 12:00 on March 31 in New York is still March 30.
        orgUnits.setTime(sales, null, "13:00");
        // 01:00 on April 1 in Tokyo is March 31 with the day start of 13:00 from above.
        orgUnits.setTime(team, BusinessDay.unitZoneOf("Asia/Tokyo"), null);

        UnitDays days = newDays();

        assertEquals(APRIL_1, days.ofRealm());
        assertEquals(APRIL_1, days.ofUnit(japan));
        assertEquals(MARCH_31, days.ofUnit(america));
        assertEquals(MARCH_30, days.ofUnit(sales));
        assertEquals(MARCH_31, days.ofUnit(team));
        assertEquals(MARCH_31, days.ofUnit(desk));
        assertEquals(Set.of(APRIL_1, MARCH_31, MARCH_30), days.datesEverywhere());
        assertEquals(ZoneId.of("Asia/Tokyo"), store.units.get(team).timeZone());
        assertNull(store.units.get(team).dayStart());
    }

    @Test
    void theDatesOfManyUnitsComeWithOneReadOfTheirLines() {
        OrgUnitId america = createUnit("America", null);
        OrgUnitId sales = createUnit("Sales", america);
        OrgUnitId japan = createUnit("Japan", null);
        orgUnits.setTime(america, BusinessDay.unitZoneOf("America/New_York"), null);
        UnitDays days = newDays();
        assertEquals(MARCH_31, days.ofUnit(america));

        assertEquals(Map.of(america, MARCH_31, sales, MARCH_31, japan, APRIL_1, unitId("no-such-unit"), APRIL_1),
                days.ofUnits(List.of(america, sales, japan, sales, unitId("no-such-unit"))));
        assertEquals(1, store.lineReads);
        assertEquals(1, store.linesReads);

        // A unit that a read gave is remembered.
        days.ofUnits(List.of(sales, japan));
        assertEquals(MARCH_31, days.ofUnit(sales));
        assertEquals(1, store.lineReads);
        assertEquals(1, store.linesReads);
    }

    @Test
    void aUnitFollowsTheParentItHasToday() {
        OrgUnitId america = createUnit("America", null);
        OrgUnitId japan = createUnit("Japan", null);
        OrgUnitId office = createUnit("Office", america);
        orgUnits.setTime(america, BusinessDay.unitZoneOf("America/New_York"), null);
        assertEquals(MARCH_31, newDays().ofUnit(office));

        // The move starts on April 1, which is today for the realm.
        orgUnits.moveOrgUnit(office, japan, LocalDate.parse("2026-04-01"));

        assertEquals(APRIL_1, newDays().ofUnit(office));
    }

    @Test
    void clearingTheSettingsPutsTheUnitBackOnTheDateFromAbove() {
        OrgUnitId america = createUnit("America", null);
        orgUnits.setTime(america, BusinessDay.unitZoneOf("America/New_York"), "13:00");
        assertEquals(MARCH_30, newDays().ofUnit(america));

        orgUnits.setTime(america, null, null);

        assertEquals(APRIL_1, newDays().ofUnit(america));
        assertEquals(Set.of(APRIL_1), newDays().datesEverywhere());
    }

    @Test
    void rejectsBadSettingsAndKeepsTheOldOnes() {
        OrgUnitId america = createUnit("America", null);
        orgUnits.setTime(america, BusinessDay.unitZoneOf("America/New_York"), "04:00");

        FuhitoException zone = assertThrows(FuhitoException.class,
                () -> orgUnits.setTime(america, BusinessDay.unitZoneOf("New York"), null));
        assertEquals(FuhitoException.Reason.INVALID, zone.failureReason());
        assertEquals("org_unit.time_zone_invalid", zone.errorCode());
        FuhitoException start = assertThrows(FuhitoException.class, () -> orgUnits.setTime(america, null, "4am"));
        assertEquals(FuhitoException.Reason.INVALID, start.failureReason());
        assertEquals("org_unit.day_start_invalid", start.errorCode());
        assertEquals("org_unit.not_found",
                assertThrows(FuhitoException.class, () -> orgUnits.setTime(unitId("nope"), null, null)).errorCode());
        assertEquals(ZoneId.of("America/New_York"), store.units.get(america).timeZone());
        assertEquals("04:00", store.units.get(america).dayStart());
    }

    @Test
    void rejectsSettingsWithSpacesAroundThem() {
        OrgUnitId america = createUnit("America", null);
        orgUnits.setTime(america, BusinessDay.unitZoneOf("America/New_York"), "04:00");

        for (String zone : List.of(" Asia/Tokyo", "Asia/Tokyo　", "Asia/Tokyo\n")) {
            FuhitoException e = assertThrows(FuhitoException.class,
                    () -> orgUnits.setTime(america, BusinessDay.unitZoneOf(zone), null));
            assertEquals("invalid.surrounding_space", e.errorCode());
            assertEquals(Map.of("field", "timeZone"), e.messageParams());
        }
        FuhitoException start = assertThrows(FuhitoException.class, () -> orgUnits.setTime(america, null, "04:00\t"));
        assertEquals("invalid.surrounding_space", start.errorCode());
        assertEquals(Map.of("field", "dayStart"), start.messageParams());
        assertEquals(ZoneId.of("America/New_York"), store.units.get(america).timeZone());
        assertEquals("04:00", store.units.get(america).dayStart());
    }

    @Test
    void aReadWithNoDateUsesTheDateOfTheUnit() {
        OrgUnitId america = createUnit("America", null);
        orgUnits.setTime(america, BusinessDay.unitZoneOf("America/New_York"), null);
        OrgUnitId opensInApril = orgUnits.createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"),
                jaNames("New Office"), null, america, LocalDate.parse("2026-04-01"), null, null, null,
                null)).unit().id();
        OrgUnitReadService reads = new OrgUnitService(
                new OrgUnitStores(store, externalIds, new MemoryAssignmentStore(), new MemoryRefItemStore()), newDays())
                .readService();

        // The new office opens on April 1. America is still on March 31, and the realm is on April 1.
        assertEquals(1, reads.listSubtree(america, null, null, null, Page.ofRequest(null, null)).size());
        assertEquals(0, reads.listChildren(america, null, null, null, Page.ofRequest(null, null)).size());
        assertEquals(2, reads.listSubtree(america, LocalDate.parse("2026-04-01"), null, null, Page.ofRequest(null,
                null)).size());
        // The roots are a read about the realm, so they are on the date of the realm.
        assertEquals(List.of(america),
                reads.listOrgUnits(new OrgUnitQuery(null, null, null, null, true, null,
                        null), Page.ofRequest(null, null), null).stream().map(state -> state.unit().id()).toList());
        assertEquals("org_unit.not_valid_on",
                assertThrows(FuhitoException.class, () -> reads.getOrgUnit(opensInApril, null)).errorCode());
    }

    @Test
    void aMissingTimeZoneMeansNone() {
        OrgUnitId america = createUnit("America", null);

        orgUnits.setTime(america, null, "13:00");

        assertNull(store.units.get(america).timeZone());
        assertEquals("13:00", store.units.get(america).dayStart());
        // 01:00 on April 1 in Tokyo, the zone of the realm, is before the day start of the unit.
        assertEquals(MARCH_31, newDays().ofUnit(america));
    }

    @Test
    void anEmptyTimeSettingFails() {
        OrgUnitId america = createUnit("America", null);
        orgUnits.setTime(america, BusinessDay.unitZoneOf("America/New_York"), "04:00");

        for (String blank : List.of("", "  ")) {
            FuhitoException zone = assertThrows(FuhitoException.class,
                    () -> orgUnits.setTime(america, BusinessDay.unitZoneOf(blank), "13:00"));
            assertEquals("invalid.blank", zone.errorCode());
            assertEquals(Map.of("field", "timeZone"), zone.messageParams());
            FuhitoException start = assertThrows(FuhitoException.class,
                    () -> orgUnits.setTime(america, BusinessDay.unitZoneOf("Asia/Tokyo"), blank));
            assertEquals(Map.of("field", "dayStart"), start.messageParams());
        }
        assertEquals(ZoneId.of("America/New_York"), store.units.get(america).timeZone());
        assertEquals("04:00", store.units.get(america).dayStart());
    }

    // The service refuses a cycle. This is the tree as only broken data could make it.
    @Test
    void aCycleOfParentsDoesNotHangTheLookup() {
        OrgUnitId a = createUnit("A", null);
        OrgUnitId b = createUnit("B", a);
        orgUnits.setTime(b, BusinessDay.unitZoneOf("America/New_York"), null);
        store.links.add(new OrgUnitLink(ExtensionId.randomId(OrgUnitLinkId::new), store.defaultHierarchyId(), a, b,
                ValidPeriod.startingAt(LocalDate.of(2020, 4, 1))));

        assertEquals(MARCH_31, newDays().ofUnit(a));
    }
}
