package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.UnitRoleCode;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.TestIds.periodOfServiceId;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static net.exoego.keycloak.fuhito.service.TestIds.unitRoleId;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A division with a ward below it, and an HR contact of the division who is no member of it.
 */
class UnitRoleServiceTest {

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T03:00:00Z"), ZoneId.of("Asia/Tokyo"));

    private final MemoryUnitRoleStore store = new MemoryUnitRoleStore();
    private final MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
    private final MemoryOrgUnitStore orgUnitStore = new MemoryOrgUnitStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final MemoryAssignmentStore assignmentStore = new MemoryAssignmentStore();
    private final EmploymentService periodsOfService = new EmploymentService(
            new EmploymentStores(periodOfServiceStore, externalIds, assignmentStore, refItems,
                    MemoryPersonStore.linkedTo(Set.of("alice", "bob")), new MemoryReportingLineStore(), store),
            new AnyEmployer());
    private final OrgUnitService orgUnits = new OrgUnitService(
            new OrgUnitStores(orgUnitStore, externalIds, assignmentStore, refItems), CLOCK);
    private final UnitRoleService service = new UnitRoleService(store,
            new UnitRoleService.Sources(periodOfServiceStore, orgUnitStore, refItems), Today.ofClock(CLOCK),
            OrgUnitAccess.ANY);

    private OrgUnitId division;
    private OrgUnitId ward;
    private PeriodOfServiceId alice;
    private PeriodOfServiceId bob;

    @BeforeEach
    void createTheDivision() {
        store.orgUnits = orgUnitStore;
        store.refItems = refItems;
        orgUnitStore.unitRoles = store;
        for (String code : List.of("hr-contact", "approver")) {
            refItems.insertItem(RefItem
                    .ofKind(itemId(code), RefKind.UNIT_ROLE, TestIds.anyRefItemCode(code),
                            ItemNames.localizedEnglish(code)));
        }
        division = createUnit("Division", null);
        ward = createUnit("Ward", division);
        alice = employUser("alice");
        bob = employUser("bob");
    }

    private OrgUnitId createUnit(String name, OrgUnitId parentId) {
        return orgUnits.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-04-01"), TestIds.languageOf("ja"), jaNames(name))
                .withParentId(parentId)).unit().id();
    }

    private PeriodOfServiceId employUser(String userId) {
        return periodsOfService.startPeriodOfService(NewPeriodOfService
                .startingOn(personId(userId), LocalDate.parse("2026-04-01"))).periodOfService().id();
    }

    private static List<String> summaryOf(List<UnitRoleService.Holder> holders) {
        return holders.stream().map(holder -> holder.view().role().userId() + " " + holder.view().code()).toList();
    }

    private static String errorCodeOf(Runnable call) {
        return assertThrows(FuhitoException.class, call::run).errorCode();
    }

    @Test
    void aRoleOverADivisionCoversTheWardsBelowOnlyWhenItSaysSo() {
        UnitRoleService.View hr = service.addUnitRole(alice, division, TestCodes.unitRoleCode("hr-contact"), true,
                LocalDate.parse("2026-04-01"), null);
        service.addUnitRole(bob, division, TestCodes.unitRoleCode("approver"), null, LocalDate.parse("2026-04-01"),
                null);
        service.addUnitRole(bob, ward, TestCodes.unitRoleCode("hr-contact"), null, LocalDate.parse("2026-05-01"), null);

        assertEquals(TestCodes.unitRoleCode("hr-contact"), hr.code());
        assertTrue(hr.role().includesDescendants());
        assertEquals(userId("alice"), hr.role().userId());
        assertEquals(hr, service.getUnitRole(hr.role().id()));
        assertEquals(List.of("bob hr-contact", "alice hr-contact"), summaryOf(service.listHolders(ward, null, false,
                null, Page.ofRequest(null, null))));
        assertEquals(List.of("alice hr-contact"), summaryOf(service.listHolders(ward, null, false,
                LocalDate.parse("2026-04-15"),
                Page.ofRequest(null, null))));
        assertEquals(List.of("bob approver", "alice hr-contact"), summaryOf(service.listHolders(division, null, false,
                null, Page.ofRequest(null, null))));
        assertEquals(List.of("bob approver"),
                summaryOf(service.listHolders(division, TestCodes.unitRoleCode("approver"), false, null,
                Page.ofRequest(null, null))));
        // The HR contact of the ward hides the one of the division when only the nearest are asked for.
        assertEquals(List.of("bob hr-contact"), summaryOf(service.listHolders(ward, null, true, null,
                Page.ofRequest(null, null))));
        assertEquals(List.of("alice hr-contact"), summaryOf(service.listHolders(ward, null, true,
                LocalDate.parse("2026-04-15"),
                Page.ofRequest(null, null))));
        assertEquals(List.of("bob approver", "bob hr-contact"), summaryOf(service.ofPerson(personId("bob"), null,
                Page.ofRequest(null, null))));
        // A holder of a unit above comes with the name of that unit.
        assertEquals(List.of("Ward", "Division"), service.listHolders(ward, null, false, null,
                Page.ofRequest(null, null)).stream().map(h -> h.orgUnitNames().primaryValue().name()).toList());
        assertEquals(List.of("approver", "hr-contact"), service.ofPerson(personId("bob"), null,
                Page.ofRequest(null, null)).stream().map(h -> h.roleNames().primaryValue().name()).toList());
    }

    private static List<UnitRoleId> idsOf(List<UnitRoleService.Holder> holders) {
        return holders.stream().map(holder -> holder.view().role().id()).toList();
    }

    private static List<UnitRoleId> sortedIds(UnitRoleId... ids) {
        return Stream.of(ids).sorted(Comparator.comparing(UnitRoleId::value)).toList();
    }

    @Test
    void listsTheRolesOfADateAcrossTheRealmByIdWithTheirNames() {
        refItems.insertItem(RefItem
                .ofKind(itemId("safety"), RefKind.UNIT_ROLE, TestIds.anyRefItemCode("safety-officer"),
                        ItemNames.localizedEnglish("Safety officer")));
        UnitRoleId contact = service.addUnitRole(alice, division, TestCodes.unitRoleCode("hr-contact"), true,
                LocalDate.parse("2026-04-01"), null).role().id();
        UnitRoleId officer = service.addUnitRole(bob, ward, TestCodes.unitRoleCode("safety-officer"), null,
                LocalDate.parse("2026-04-01"), null).role().id();
        UnitRoleId approver = service.addUnitRole(bob, division, TestCodes.unitRoleCode("approver"), null,
                LocalDate.parse("2026-07-01"), null).role().id();
        UnitRoleService.UnitRoleQuery today = new UnitRoleService.UnitRoleQuery(null, null, null);
        UnitRoleService.UnitRoleQuery july = new UnitRoleService.UnitRoleQuery(null, null,
                LocalDate.parse("2026-07-01"));

        List<UnitRoleService.Holder> listed = service.listUnitRoles(today, Page.ofRequest(null, null), null);
        assertEquals(sortedIds(contact, officer), idsOf(listed));
        UnitRoleService.Holder safety = listed.get(idsOf(listed).indexOf(officer));
        assertEquals(TestCodes.unitRoleCode("safety-officer"), safety.view().code());
        assertEquals("Safety officer", safety.roleNames().primaryValue().name());
        assertEquals("Ward", safety.orgUnitNames().primaryValue().name());
        assertEquals(userId("bob"), safety.view().role().userId());
        assertEquals(2, service.countUnitRoles(today));
        assertEquals(sortedIds(contact, officer, approver),
                idsOf(service.listUnitRoles(july, Page.ofRequest(null, null), null)));
        service.endUnitRole(officer, LocalDate.parse("2026-09-01"));
        assertEquals(sortedIds(contact, approver), idsOf(service.listUnitRoles(new UnitRoleService.UnitRoleQuery(null,
                null, LocalDate.parse("2026-09-01")), Page.ofRequest(null, null), null)));

        UnitRoleService.UnitRoleQuery approvers = new UnitRoleService.UnitRoleQuery(TestCodes.unitRoleCode("approver"),
                null, LocalDate.parse("2026-07-01"));
        assertEquals(List.of(approver), idsOf(service.listUnitRoles(approvers, Page.ofRequest(null, null), null)));
        assertEquals(1, service.countUnitRoles(approvers));
        // The HR contact of the division covers the ward, but it is over the division.
        assertEquals(List.of(officer), idsOf(service.listUnitRoles(new UnitRoleService.UnitRoleQuery(null, ward,
                LocalDate.parse("2026-07-01")), Page.ofRequest(null, null), null)));
        assertEquals(sortedIds(contact, approver), idsOf(service.listUnitRoles(
                new UnitRoleService.UnitRoleQuery(null, division, LocalDate.parse("2026-07-01")), Page.ofRequest(null,
                null), null)));
        assertEquals(0,
                service.countUnitRoles(new UnitRoleService.UnitRoleQuery(TestCodes.unitRoleCode("approver"), ward,
                LocalDate.parse("2026-07-01"))));

        List<UnitRoleId> pages = new ArrayList<>();
        String after = null;
        do {
            List<UnitRoleService.Holder> page = service.listUnitRoles(july, Page.ofRequest(null, 2), after);
            pages.addAll(idsOf(page));
            after = page.size() < 2 ? null : Cursor.encodeValues(Cursor.UNIT_ROLES,
                    page.getLast().view().role().id().value());
        } while (after != null);
        assertEquals(sortedIds(contact, officer, approver), pages);
        assertEquals(List.of(pages.get(1)), idsOf(service.listUnitRoles(july, Page.ofRequest(1, 1), null)));
    }

    @Test
    void theNameOfARoleIsTheNameOfTheDate() {
        UnitRoleId role = service.addUnitRole(alice, division, TestCodes.unitRoleCode("approver"), null,
                LocalDate.parse("2026-04-01"), null).role().id();
        RefItem approver = refItems.findByCode(TestCodes.unitRoleCode("approver")).orElseThrow();
        new RefItemService(refItems).updateItem(approver.id(),
                new RefItemValues(TestIds.languageOf("en"), ItemNames.englishNames("Head approver"), null, null), null,
                RefItemService.Marks.NONE, LocalDate.parse("2026-07-01"));

        assertEquals(List.of("approver"), service.listUnitRoles(new UnitRoleService.UnitRoleQuery(null, null,
                LocalDate.parse("2026-06-30")), Page.ofRequest(null, null),
                null).stream().filter(h -> h.view().role().id().equals(role))
                .map(h -> h.roleNames().primaryValue().name()).toList());
        assertEquals(List.of("Head approver"), service.listUnitRoles(new UnitRoleService.UnitRoleQuery(null, null,
                LocalDate.parse("2026-07-01")), Page.ofRequest(null, null),
                null).stream().filter(h -> h.view().role().id().equals(role))
                .map(h -> h.roleNames().primaryValue().name()).toList());
    }

    @Test
    void rejectsAListWithAnUnknownRoleOrACursorOfAnotherList() {
        assertEquals("ref_item.unknown",
                errorCodeOf(() -> service.listUnitRoles(new UnitRoleService.UnitRoleQuery(
                        TestCodes.unitRoleCode("nurse"), null, null), Page.ofRequest(null, null), null)));
        assertEquals("ref_item.unknown",
                errorCodeOf(() -> service.countUnitRoles(new UnitRoleService.UnitRoleQuery(
                        TestCodes.unitRoleCode("nurse"), null, null))));
        assertEquals("invalid.cursor", errorCodeOf(() -> service.listUnitRoles(new UnitRoleService.UnitRoleQuery(null,
                null, null), Page.ofRequest(null, null), Cursor.encodeValues(Cursor.PEOPLE, alice.value()))));
    }

    @Test
    void rejectsARoleThatDoesNotFit() {
        assertEquals("unit_role.period_of_service_unknown",
                errorCodeOf(() -> service.addUnitRole(periodOfServiceId("nope"), division,
                TestCodes.unitRoleCode("approver"), null,
                LocalDate.parse("2026-04-01"), null)));
        assertEquals("unit_role.outside_period_of_service", errorCodeOf(() -> service.addUnitRole(alice, division,
                TestCodes.unitRoleCode("approver"), null, LocalDate.parse("2026-03-01"), null)));
        assertEquals("unit_role.org_unit_unknown",
                errorCodeOf(() -> service.addUnitRole(alice, unitId("nope"), TestCodes.unitRoleCode("approver"), null,
                LocalDate.parse("2026-04-01"), null)));
        assertEquals("ref_item.unknown",
                errorCodeOf(() -> service.addUnitRole(alice, division, TestCodes.unitRoleCode("nurse"), null,
                LocalDate.parse("2026-04-01"), null)));
        assertEquals("invalid.period",
                errorCodeOf(() -> service.addUnitRole(alice, division, TestCodes.unitRoleCode("approver"), null,
                LocalDate.parse("2026-04-01"), LocalDate.parse("2026-04-01"))));
        service.addUnitRole(alice, division, TestCodes.unitRoleCode("approver"), null, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2026-10-01"));
        assertEquals("unit_role.overlap",
                errorCodeOf(() -> service.addUnitRole(alice, division, TestCodes.unitRoleCode("approver"), null,
                LocalDate.parse("2026-09-01"), null)));
        service.addUnitRole(alice, division, TestCodes.unitRoleCode("approver"), null, LocalDate.parse("2026-10-01"),
                null);
        OrgUnitId later = orgUnits.createOrgUnit(NewOrgUnit
                .startingOn(LocalDate.parse("2026-07-01"), TestIds.languageOf("ja"), jaNames("Later"))).unit().id();
        assertEquals("unit_role.org_unit_not_valid",
                errorCodeOf(() -> service.addUnitRole(alice, later, TestCodes.unitRoleCode("approver"), null,
                LocalDate.parse("2026-04-01"), null)));
        assertEquals("ref_item.unknown",
                errorCodeOf(() -> service.listHolders(ward, TestCodes.unitRoleCode("nurse"), false, null,
                Page.ofRequest(null, null))));
        assertEquals("unit_role.not_found", errorCodeOf(() -> service.getUnitRole(unitRoleId("nope"))));
        assertEquals("org_unit.not_found",
                errorCodeOf(() -> service.listHolders(unitId("nope"), null, false, null, Page.ofRequest(null, null))));
    }

    @Test
    void anEndMovesLaterAndGoesAwayUnderTheRulesOfANewRole() {
        periodsOfService.endPeriodOfService(alice, LocalDate.parse("2028-04-01"), null);
        UnitRoleCode approver = TestCodes.unitRoleCode("approver");
        UnitRole first = service.addUnitRole(alice, ward, approver, null, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2026-10-01")).role();

        assertEquals("2027-04-01", service.endUnitRole(first.id(),
                LocalDate.parse("2027-04-01")).role().period().to().toString());
        assertEquals("unit_role.outside_period_of_service", errorCodeOf(() -> service.endUnitRole(first.id(),
                LocalDate.parse("2028-04-02"))));
        // With no end of its own, the role lasts as long as its period of service.
        assertEquals("2028-04-01", service.removeEnd(first.id()).role().period().to().toString());

        service.endUnitRole(first.id(), LocalDate.parse("2027-04-01"));
        UnitRoleId next = service.addUnitRole(alice, ward, approver, null, LocalDate.parse("2027-07-01"), null)
                .role().id();
        assertEquals("unit_role.overlap", errorCodeOf(() -> service.endUnitRole(first.id(),
                LocalDate.parse("2027-07-02"))));
        assertEquals("unit_role.overlap", errorCodeOf(() -> service.removeEnd(first.id())));
        assertEquals("2027-07-01", service.endUnitRole(first.id(),
                LocalDate.parse("2027-07-01")).role().period().to().toString());
        // The same role over another unit can share its dates.
        UnitRoleId overDivision = service.addUnitRole(alice, division, approver, null, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2026-10-01")).role().id();
        assertEquals("2028-04-01", service.removeEnd(overDivision).role().period().to().toString());
        service.deleteUnitRole(next);
        service.deleteUnitRole(first.id());
        service.deleteUnitRole(overDivision);

        // A role cannot last longer than its org unit.
        UnitRoleId ofBob = service.addUnitRole(bob, ward, approver, null, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2026-10-01")).role().id();
        orgUnits.endOrgUnit(ward, LocalDate.parse("2027-04-01"));
        assertEquals("unit_role.org_unit_not_valid", errorCodeOf(() -> service.endUnitRole(ofBob,
                LocalDate.parse("2027-04-02"))));
        assertEquals("unit_role.org_unit_not_valid", errorCodeOf(() -> service.removeEnd(ofBob)));
        assertEquals("2027-04-01", service.endUnitRole(ofBob,
                LocalDate.parse("2027-04-01")).role().period().to().toString());
        assertEquals("unit_role.not_found", errorCodeOf(() -> service.removeEnd(unitRoleId("nope"))));
    }

    @Test
    void endsAndDeletesARole() {
        UnitRoleId id = service.addUnitRole(alice, ward, TestCodes.unitRoleCode("approver"), null,
                LocalDate.parse("2026-04-01"), null).role().id();

        assertEquals("invalid.period", errorCodeOf(() -> service.endUnitRole(id,
                LocalDate.parse("2026-04-01"))));
        assertEquals("2026-09-01", service.endUnitRole(id,
                LocalDate.parse("2026-09-01")).role().period().to().toString());
        assertEquals("org_unit.has_unit_roles", errorCodeOf(() -> orgUnits.endOrgUnit(ward,
                LocalDate.parse("2026-08-01"))));
        service.deleteUnitRole(id);
        assertEquals("unit_role.not_found", errorCodeOf(() -> service.getUnitRole(id)));
    }

    @Test
    void theEndOfThePeriodOfServiceEndsTheRoleAndATransferCarriesIt() {
        service.addUnitRole(alice, division, TestCodes.unitRoleCode("approver"), null, LocalDate.parse("2026-04-01"),
                null);
        service.addUnitRole(alice, ward, TestCodes.unitRoleCode("approver"), null, LocalDate.parse("2027-01-01"), null);
        service.addUnitRole(bob, division, TestCodes.unitRoleCode("approver"), null, LocalDate.parse("2026-04-01"),
                null);

        periodsOfService.endPeriodOfService(alice, LocalDate.parse("2026-10-01"), null);
        assertEquals(List.of("2026-10-01"), store.findByPeriodOfService(alice).stream()
                .map(role -> role.period().to().toString()).toList());

        TransferService.Transfer moved = periodsOfService.transferService().transferPeriodOfService(bob,
                new TransferRequest(unitId("other"), LocalDate.parse("2026-09-01"), null, null));
        PeriodOfServiceId next = moved.started().periodOfService().id();
        assertEquals("2026-09-01", store.findByPeriodOfService(bob).getFirst().period().to().toString());
        assertEquals(List.of("2026-09-01"), store.findByPeriodOfService(next).stream()
                .map(role -> role.period().from().toString()).toList());
        assertFalse(store.findByPeriodOfService(next).getFirst().includesDescendants());
        // The transfer returns the new role, so that the change log can name it.
        assertEquals(List.of(store.findByPeriodOfService(next).getFirst().id()),
                moved.unitRoles().stream().map(view -> view.role().id()).toList());
        assertEquals(TestCodes.unitRoleCode("approver"), moved.unitRoles().getFirst().code());
    }
}
