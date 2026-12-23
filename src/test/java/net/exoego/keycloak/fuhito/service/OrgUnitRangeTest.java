package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.domain.AttributeDefinitionId;
import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitLinkId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.idNamed;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OrgUnitRangeTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-04-01");

    private final MemoryOrgUnitStore orgUnits = new MemoryOrgUnitStore();
    private final MemoryChangeOrderStore changeOrders = new MemoryChangeOrderStore();

    private static OrgUnitId unitId(String name) {
        return idNamed(name, OrgUnitId::new);
    }

    private void insertUnits(String... names) {
        Arrays.stream(names).forEach(name -> orgUnits.insertUnit(new OrgUnit(unitId(name), null, null)));
    }

    private void insertLink(String child, String parent, String from, String to) {
        orgUnits.insertLink(new OrgUnitLink(ExtensionId.randomId(OrgUnitLinkId::new), orgUnits.defaultHierarchyId(),
                unitId(child), unitId(parent), periodOf(from, to)));
    }

    private static ValidPeriod periodOf(String from, String to) {
        return new ValidPeriod(LocalDate.parse(from), to == null ? null : LocalDate.parse(to));
    }

    private OrgUnitRange rangeOf(String... names) {
        return rangeOf(false, names);
    }

    private OrgUnitRange rangeOf(boolean everywhere, String... names) {
        Set<OrgUnitId> ids = Arrays.stream(names).map(OrgUnitRangeTest::unitId).collect(Collectors.toSet());
        return new OrgUnitRange(() -> new AllowedOrgUnits("app", "fuhito.allowedOrgUnits.app", everywhere, ids),
                new OrgUnitRange.Stores(orgUnits, null, null, null, null, null, changeOrders),
                Today.ofClock(Clock.fixed(TODAY.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC)));
    }

    private static void assertDenied(String orgUnitId, Executable write) {
        FuhitoException denied = assertThrows(FuhitoException.class, write);
        assertEquals("org_unit.not_allowed", denied.errorCode());
        assertEquals(FuhitoException.Reason.FORBIDDEN, denied.failureReason());
        assertEquals(Map.of("orgUnitId", orgUnitId, "client", "app", "setting", "fuhito.allowedOrgUnits.app"),
                denied.messageParams());
    }

    @Test
    void theRangeIsTheNamedUnitsAndTheUnitsBelowThem() {
        insertUnits("hospital", "clinic", "ward", "team");
        insertLink("clinic", "hospital", "2020-04-01", null);
        insertLink("ward", "clinic", "2020-04-01", null);
        insertLink("team", "ward", "2020-04-01", null);
        ValidPeriod always = periodOf("2020-04-01", null);
        OrgUnitAccess range = rangeOf("ward");

        assertDoesNotThrow(() -> range.requireUnit(unitId("ward"), always));
        assertDoesNotThrow(() -> range.requireUnit(unitId("team"), always));
        assertDoesNotThrow(() -> range.rememberingReads().requireUnit(unitId("team"), always));
        assertDenied(unitId("clinic").value(), () -> range.requireUnit(unitId("clinic"), always));
        assertDenied(unitId("hospital").value(), () -> range.requireUnit(unitId("hospital"), always));
        assertDoesNotThrow(range::requireAnyUnit);
        assertDenied("*", range::requireWholeRealm);
    }

    @Test
    void everyDateFromTodayOnMustBeInTheRange() {
        insertUnits("ward", "clinic", "team");
        insertLink("team", "clinic", "2020-04-01", "2026-01-01");
        insertLink("team", "ward", "2026-01-01", "2027-04-01");
        insertLink("team", "clinic", "2027-04-01", null);
        OrgUnitId team = unitId("team");
        OrgUnitAccess range = rangeOf("ward");

        // The parent of the past does not count.
        assertDoesNotThrow(() -> range.requireUnit(team, periodOf("2020-04-01", "2027-04-01")));
        assertDoesNotThrow(() -> range.requireUnit(team, periodOf("2020-04-01", "2021-04-01")));
        assertDenied(team.value(), () -> range.requireUnit(team, periodOf("2020-04-01", null)));
        assertDenied(team.value(), () -> range.requireUnit(team, periodOf("2027-04-01", "2027-05-01")));
        assertDenied(team.value(), () -> rangeOf("clinic").requireUnit(team, periodOf("2020-04-01", "2021-04-01")));
        assertDoesNotThrow(() -> rangeOf("ward", "clinic").requireUnit(team, periodOf("2020-04-01", null)));
    }

    @Test
    void aDateWithNoParentIsNotInTheRange() {
        insertUnits("ward", "team");
        insertLink("team", "ward", "2026-05-01", "2026-06-01");
        insertLink("team", "ward", "2026-07-01", "2026-08-01");
        OrgUnitId team = unitId("team");
        OrgUnitAccess range = rangeOf("ward");

        assertDoesNotThrow(() -> range.requireUnit(team, periodOf("2026-05-01", "2026-06-01")));
        assertDenied(team.value(), () -> range.requireUnit(team, periodOf("2026-04-01", "2026-06-01")));
        assertDenied(team.value(), () -> range.requireUnit(team, periodOf("2026-05-01", "2026-08-01")));
        assertDenied(team.value(), () -> range.requireUnit(team, periodOf("2026-07-01", null)));
    }

    @Test
    void aClientWithNoStoredUnitWritesNowhereAndOneOfTheWholeRealmWritesEverywhere() {
        insertUnits("ward");
        ValidPeriod always = periodOf("2020-04-01", null);

        for (OrgUnitAccess nowhere : new OrgUnitAccess[] {rangeOf(), rangeOf("gone")}) {
            assertDenied("*", nowhere::requireAnyUnit);
            assertDenied("*", () -> nowhere.requireResource(unitId("ward")));
            assertDenied(unitId("ward").value(), () -> nowhere.requireUnit(unitId("ward"), always));
        }
        OrgUnitAccess everywhere = rangeOf(true);
        assertDoesNotThrow(everywhere::requireAnyUnit);
        assertDoesNotThrow(everywhere::requireWholeRealm);
        assertDoesNotThrow(() -> everywhere.requireUnit(unitId("ward"), always));
        assertDoesNotThrow(() -> everywhere.requireResource(unitId("ward")));
    }

    @Test
    void aResourceOfTheWholeRealmNeedsTheWholeRealm() {
        insertUnits("ward");
        OrgUnitAccess range = rangeOf("ward");
        ChangeOrder order = new ChangeOrder(idNamed("o", ChangeOrderId::new), null, null, "Order", null, null, TODAY,
                null, null, null, null, null, null, null, 1);
        changeOrders.insertNew(order);

        for (ResourceId<?> id : new ResourceId<?>[] {idNamed("i", RefItemId::new), idNamed("k", RefKindId::new),
                orgUnits.defaultHierarchyId(), idNamed("d", AttributeDefinitionId::new), order.id()}) {
            assertDenied("*", () -> range.requireResource(id));
        }
        // The write fails on its own.
        assertDoesNotThrow(() -> range.requireResource(idNamed("nowhere", ChangeOrderId::new)));
    }
}
