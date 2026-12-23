package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.ChangeLogEntry;
import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.store.ChangeLogStore;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.idNamed;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChangeOrderServiceTest {

    private static final Instant NOW = Instant.parse("2026-03-20T01:02:03.123456789Z");

    private final MemoryChangeOrderStore store = new MemoryChangeOrderStore();
    private final MemoryOrgUnitStore orgUnits = new MemoryOrgUnitStore();
    private final Set<ChangeOrderId> ordersWithWrites = new HashSet<>();
    private final ChangeLogStore changeLog = new ChangeLogStore() {
        @Override
        public List<ChangeLogEntry> appendAll(List<ChangeLogEntry> entries) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ChangeLogEntry> listPage(long after, ResourceType resourceType, String resourceId,
                ChangeLogEntry.EntryKind kind, int first, int max) {
            return List.of();
        }

        @Override
        public long countMatching(ResourceType resourceType, String resourceId, ChangeLogEntry.EntryKind kind) {
            return 0;
        }

        @Override
        public Bounds sequenceBounds() {
            return new Bounds(0, 0);
        }

        @Override
        public boolean lockRealmAgainstRemoval() {
            return true;
        }

        @Override
        public long removePropagated(Instant before) {
            return 0;
        }

        @Override
        public List<ChangeLogEntry> listByChangeOrder(ChangeOrderId changeOrderId, int first, int max) {
            return List.of();
        }

        @Override
        public long countByChangeOrder(ChangeOrderId changeOrderId) {
            return 0;
        }

        @Override
        public boolean existsForChangeOrder(ChangeOrderId changeOrderId) {
            return ordersWithWrites.contains(changeOrderId);
        }
    };
    private final ChangeOrderService service = new ChangeOrderService(store, changeLog,
            Set.of(userId("director"), userId("hr"))::contains, orgUnits, Clock.fixed(NOW, ZoneOffset.UTC),
            OrgUnitAccess.ANY);

    private static ChangeOrderValues titledOrder(String title, LocalDate effectiveDate) {
        return new ChangeOrderValues(null, null, title, null, null, effectiveDate, null, null, null, null);
    }

    private FuhitoException failureOf(ChangeOrderValues request) {
        return assertThrows(FuhitoException.class, () -> service.createChangeOrder(request));
    }

    @Test
    void createsAnOrderWithOnlyATitleAndAnEffectiveDate() {
        ChangeOrder order = service.createChangeOrder(titledOrder("April transfers", LocalDate.parse("2026-04-01")));

        assertEquals(36, order.id().value().length());
        assertEquals("April transfers", order.title());
        assertEquals(LocalDate.of(2026, 4, 1), order.effectiveDate());
        assertNull(order.number());
        assertNull(order.kind());
        assertNull(order.note());
        assertNull(order.orderDate());
        assertNull(order.approverUserId());
        assertNull(order.requesterUserId());
        assertNull(order.externalReference());
        assertEquals(Instant.parse("2026-03-20T01:02:03.123Z"), order.createdAt());
        assertEquals(order, service.getChangeOrder(order.id()));
    }

    @Test
    void createsAnOrderWithEveryValue() {
        ChangeOrder order = service.createChangeOrder(new ChangeOrderValues("2026-0042", "reorganization",
                "Merge of two wards", "Board decision of March.", LocalDate.parse("2026-03-15"),
                LocalDate.parse("2026-04-01"), userId("director"), userId("hr"),
                "DOC-9", null));

        assertEquals("2026-0042", order.number());
        assertEquals("reorganization", order.kind());
        assertEquals("Board decision of March.", order.note());
        assertEquals(LocalDate.of(2026, 3, 15), order.orderDate());
        assertEquals(userId("director"), order.approverUserId());
        assertEquals(userId("hr"), order.requesterUserId());
        assertEquals("DOC-9", order.externalReference());
    }

    @Test
    void updatesEverythingButTheTimeOfCreation() {
        ChangeOrder created = service.createChangeOrder(new ChangeOrderValues("N-1", "personnel", "Old", "note",
                LocalDate.parse("2026-03-15"), LocalDate.parse("2026-04-01"), userId("director"), userId("hr"),
                "DOC-1", null));

        ChangeOrder changed = service.updateChangeOrder(created.id(), new ChangeOrderValues("N-1", null, "New", null,
                null, LocalDate.parse("2026-05-01"), null, null, null, null));

        assertEquals(created.id(), changed.id());
        assertEquals("New", changed.title());
        assertEquals(LocalDate.of(2026, 5, 1), changed.effectiveDate());
        assertNull(changed.kind());
        assertNull(changed.approverUserId());
        assertEquals(created.createdAt(), changed.createdAt());
        assertEquals(changed, service.getChangeOrder(created.id()));
    }

    @Test
    void anAnnouncementIsRecordedOnceAndAReplaceKeepsIt() {
        ChangeOrder created = service.createChangeOrder(titledOrder("Order", LocalDate.parse("2026-04-01")));
        assertNull(created.announcedAt());
        assertNull(created.announcedByUserId());

        ChangeOrder announced = service.announceChangeOrder(created.id(), userId("hr"));

        assertEquals(Instant.parse("2026-03-20T01:02:03.123Z"), announced.announcedAt());
        assertEquals(userId("hr"), announced.announcedByUserId());
        assertEquals(created.createdAt(), announced.createdAt());
        assertEquals(announced, service.getChangeOrder(created.id()));

        ChangeOrder changed = service.updateChangeOrder(created.id(), titledOrder("New title",
                LocalDate.parse("2026-04-01")));
        assertEquals(announced.announcedAt(), changed.announcedAt());
        assertEquals(userId("hr"), changed.announcedByUserId());

        FuhitoException again = assertThrows(FuhitoException.class,
                () -> service.announceChangeOrder(created.id(), userId("director")));
        assertEquals("change_order.already_announced", again.errorCode());
        assertEquals(FuhitoException.Reason.CONFLICT, again.failureReason());
        assertEquals("2026-03-20T01:02:03.123Z", again.messageParams().get("announcedAt"));
        assertEquals("change_order.not_found",
                assertThrows(FuhitoException.class,
                        () -> service.announceChangeOrder(idNamed("nope", ChangeOrderId::new), userId("hr")))
                        .errorCode());
    }

    @Test
    void anOrderThatWasAnnouncedOrHasWritesKeepsItsDateItsApproverAndItsRequester() {
        ChangeOrderValues values = new ChangeOrderValues("N-1", "personnel", "Old", "note",
                LocalDate.parse("2026-03-15"),
                LocalDate.parse("2026-04-01"), userId("director"), userId("hr"), "DOC-1", null);
        ChangeOrder announced = service.createChangeOrder(values);
        ChangeOrder written = service.createChangeOrder(new ChangeOrderValues("N-2", "personnel", "Old", "note",
                LocalDate.parse("2026-03-15"), LocalDate.parse("2026-04-01"), userId("director"), userId("hr"),
                "DOC-1", null));
        ChangeOrder unused = service.createChangeOrder(titledOrder("Draft", LocalDate.parse("2026-04-01")));
        service.announceChangeOrder(announced.id(), userId("hr"));
        ordersWithWrites.add(written.id());

        Map<String, ChangeOrderValues> changes = Map.of(
                "effectiveDate", new ChangeOrderValues(null, null, "Old", null, null, LocalDate.parse("2026-05-01"),
                userId("director"), userId("hr"),
                        null, null),
                "approverUserId", new ChangeOrderValues(null, null, "Old", null, null, LocalDate.parse("2026-04-01"),
                userId("hr"), userId("hr"),
                        null, null),
                "requesterUserId", new ChangeOrderValues(null, null, "Old", null, null, LocalDate.parse("2026-04-01"),
                userId("director"),
                        null, null, null));
        for (ChangeOrder order : List.of(announced, written)) {
            changes.forEach((field, change) -> {
                FuhitoException fixed = assertThrows(FuhitoException.class,
                        () -> service.updateChangeOrder(order.id(), change));
                assertEquals("change_order.value_fixed", fixed.errorCode());
                assertEquals(FuhitoException.Reason.CONFLICT, fixed.failureReason());
                assertEquals(Map.of("id", order.id().value(), "field", field), fixed.messageParams());
            });
            // Every other value still changes.
            ChangeOrder changed = service.updateChangeOrder(order.id(), new ChangeOrderValues("N-9" + order.number(),
                    "other", "New", null, LocalDate.parse("2026-03-16"), LocalDate.parse("2026-04-01"),
                    userId("director"),
                    userId("hr"), "DOC-2", null));
            assertEquals(List.of("other", "New", LocalDate.of(2026, 3, 16), "DOC-2"),
                    List.of(changed.kind(), changed.title(), changed.orderDate(), changed.externalReference()));
            assertNull(changed.note());
        }
        ChangeOrder changed = service.updateChangeOrder(unused.id(), new ChangeOrderValues(null, null, "Draft", null,
                null, LocalDate.parse("2026-05-01"), userId("director"), userId("hr"), null, null));
        assertEquals(List.of(LocalDate.of(2026, 5, 1), userId("director"), userId("hr")),
                List.of(changed.effectiveDate(), changed.approverUserId(), changed.requesterUserId()));
    }

    private static ChangeOrderValues orderOfUnit(OrgUnitId orgUnitId) {
        return new ChangeOrderValues(null, null, "Order", null, null, LocalDate.parse("2026-04-01"), null, null, null,
                orgUnitId);
    }

    @Test
    void anOrderIsForAnOrgUnitThatExistsAndCanMoveToAnotherOneWhileInUse() {
        OrgUnitId ward = idNamed("ward", OrgUnitId::new);
        OrgUnitId clinic = idNamed("clinic", OrgUnitId::new);
        orgUnits.insertUnit(new OrgUnit(ward, null, null));
        orgUnits.insertUnit(new OrgUnit(clinic, null, null));

        ChangeOrder order = service.createChangeOrder(orderOfUnit(ward));
        assertEquals(ward, order.orgUnitId());
        assertEquals(ward, service.announceChangeOrder(order.id(), userId("hr")).orgUnitId());
        assertEquals(ward, service.updateChangeOrder(order.id(), orderOfUnit(ward)).orgUnitId());
        assertEquals(clinic, service.updateChangeOrder(order.id(), orderOfUnit(clinic)).orgUnitId());
        assertNull(service.updateChangeOrder(order.id(), orderOfUnit(null)).orgUnitId());

        OrgUnitId nowhere = idNamed("nowhere", OrgUnitId::new);
        FuhitoException unknown = failureOf(orderOfUnit(nowhere));
        assertEquals("change_order.org_unit_unknown", unknown.errorCode());
        assertEquals(Map.of("orgUnitId", nowhere.value()), unknown.messageParams());
        assertEquals("change_order.org_unit_unknown", assertThrows(FuhitoException.class,
                () -> service.updateChangeOrder(order.id(), orderOfUnit(nowhere))).errorCode());
    }

    @Test
    void anOrderKeepsAUserThatKeycloakRemoved() {
        Set<String> users = new HashSet<>(Set.of("director", "hr"));
        ChangeOrderService own = new ChangeOrderService(store, changeLog, id -> users.contains(id.value()),
                orgUnits, Clock.fixed(NOW, ZoneOffset.UTC), OrgUnitAccess.ANY);
        ChangeOrder order = own.createChangeOrder(new ChangeOrderValues(null, null, "Old", null, null,
                LocalDate.parse("2026-04-01"),
                userId("director"), userId("hr"), null, null));
        users.clear();

        ChangeOrder changed = own.updateChangeOrder(order.id(), new ChangeOrderValues(null, null, "New", null, null,
                LocalDate.parse("2026-04-01"), userId("director"), userId("hr"), null, null));

        assertEquals(List.of("New", userId("director"), userId("hr")),
                List.of(changed.title(), changed.approverUserId(), changed.requesterUserId()));
        // A user that the order does not have yet is looked up, also the other user of the order.
        FuhitoException swapped = assertThrows(FuhitoException.class, () -> own.updateChangeOrder(order.id(),
                new ChangeOrderValues(null, null, "New", null, null, LocalDate.parse("2026-04-01"), userId("hr"),
                userId("hr"), null, null)));
        assertEquals("change_order.user_unknown", swapped.errorCode());
        assertEquals(Map.of("field", "approverUserId", "userId", "hr"), swapped.messageParams());
    }

    @Test
    void aNoteHasAtMost4000Characters() {
        String fits = "😀".repeat(4000);
        ChangeOrder order = service.createChangeOrder(new ChangeOrderValues(null, null, "x", fits, null,
                LocalDate.parse("2026-04-01"),
                null, null, null, null));
        assertEquals(fits, order.note());

        for (String tooLong : List.of("😀".repeat(4001), "x".repeat(4001))) {
            FuhitoException failed = failureOf(new ChangeOrderValues(null, null, "x", tooLong, null,
                    LocalDate.parse("2026-04-01"), null,
                    null, null, null));
            assertEquals("invalid.too_long", failed.errorCode());
            assertEquals(Map.of("field", "note", "max", "4000"), failed.messageParams());
            assertEquals("invalid.too_long", assertThrows(FuhitoException.class,
                    () -> service.updateChangeOrder(order.id(),
                            new ChangeOrderValues(null, null, "x", tooLong, null, LocalDate.parse("2026-04-01"), null,
                            null, null, null)))
                    .errorCode());
        }
        assertEquals("invalid.blank", failureOf(new ChangeOrderValues(null, null, "x", " ", null,
                LocalDate.parse("2026-04-01"), null,
                null, null, null)).errorCode());
    }

    @Test
    void theNumberIsUniqueInTheRealm() {
        ChangeOrder first = service.createChangeOrder(new ChangeOrderValues("N-1", null, "First", null, null,
                LocalDate.parse("2026-04-01"), null, null, null, null));
        ChangeOrder second = service.createChangeOrder(titledOrder("Second", LocalDate.parse("2026-04-01")));
        ChangeOrderValues taken = new ChangeOrderValues("N-1", null, "Other", null, null,
                LocalDate.parse("2026-04-01"), null, null,
                null, null);

        FuhitoException e = failureOf(taken);
        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("change_order.number_taken", e.errorCode());
        assertEquals(Map.of("number", "N-1"), e.messageParams());
        assertEquals("change_order.number_taken",
                assertThrows(FuhitoException.class, () -> service.updateChangeOrder(second.id(), taken)).errorCode());
        // An order may keep its own number.
        assertEquals("Other", service.updateChangeOrder(first.id(), taken).title());
    }

    @Test
    void listsByEffectiveDateNewestFirst() {
        service.createChangeOrder(titledOrder("April", LocalDate.parse("2026-04-01")));
        service.createChangeOrder(titledOrder("October", LocalDate.parse("2026-10-01")));
        service.createChangeOrder(titledOrder("Next April", LocalDate.parse("2027-04-01")));

        assertEquals(List.of("Next April", "October", "April"),
                titlesOf(service.listChangeOrders(null, null, null, null)));
        assertEquals(List.of("October"), titlesOf(service.listChangeOrders(LocalDate.parse("2026-04-02"),
                LocalDate.parse("2027-04-01"), null, null)));
        assertEquals(List.of("October", "April"), titlesOf(service.listChangeOrders(null,
                LocalDate.parse("2027-04-01"), null, null)));
        assertEquals(List.of("Next April"), titlesOf(service.listChangeOrders(LocalDate.parse("2027-04-01"), null,
                null, null)));
        assertEquals(List.of("October"), titlesOf(service.listChangeOrders(null, null, 1, 1)));
    }

    private static List<String> titlesOf(List<ChangeOrder> orders) {
        return orders.stream().map(ChangeOrder::title).toList();
    }

    @Test
    void deletesAnOrder() {
        ChangeOrder order = service.createChangeOrder(titledOrder("Gone", LocalDate.parse("2026-04-01")));

        service.deleteChangeOrder(order.id());

        FuhitoException e = assertThrows(FuhitoException.class, () -> service.getChangeOrder(order.id()));
        assertEquals(FuhitoException.Reason.NOT_FOUND, e.failureReason());
        assertEquals("change_order.not_found", e.errorCode());
        assertEquals("change_order.not_found",
                assertThrows(FuhitoException.class, () -> service.deleteChangeOrder(order.id())).errorCode());
        assertEquals("change_order.not_found", assertThrows(FuhitoException.class,
                () -> service.updateChangeOrder(order.id(), titledOrder("x",
                LocalDate.parse("2026-04-01")))).errorCode());
    }

    @Test
    void doesNotDeleteAnOrderWithWrites() {
        ChangeOrder order = service.createChangeOrder(titledOrder("Used", LocalDate.parse("2026-04-01")));
        ordersWithWrites.add(order.id());

        FuhitoException e = assertThrows(FuhitoException.class, () -> service.deleteChangeOrder(order.id()));

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("change_order.in_use", e.errorCode());
        assertEquals(order, service.getChangeOrder(order.id()));
    }

    @Test
    void rejectsBadValues() {
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.createChangeOrder(null)).errorCode());
        assertEquals("invalid.required", failureOf(titledOrder(null, LocalDate.parse("2026-04-01"))).errorCode());
        assertEquals("invalid.name", failureOf(titledOrder(" ", LocalDate.parse("2026-04-01"))).errorCode());
        assertEquals("invalid.required", failureOf(titledOrder("x", null)).errorCode());
        assertEquals("invalid.code", failureOf(new ChangeOrderValues("no spaces", null, "x", null, null,
                LocalDate.parse("2026-04-01"),
                null, null, null, null)).errorCode());
        assertEquals("invalid.code", failureOf(new ChangeOrderValues(null, "bad kind", "x", null, null,
                LocalDate.parse("2026-04-01"),
                null, null, null, null)).errorCode());
        FuhitoException approver = failureOf(new ChangeOrderValues(null, null, "x", null, null,
                LocalDate.parse("2026-04-01"), userId("nobody"),
                null, null, null));
        assertEquals("change_order.user_unknown", approver.errorCode());
        assertEquals(Map.of("field", "approverUserId", "userId", "nobody"), approver.messageParams());
        assertEquals("requesterUserId", failureOf(new ChangeOrderValues(null, null, "x", null, null,
                LocalDate.parse("2026-04-01"),
                userId("director"), userId("nobody"), null, null)).messageParams().get("field"));
        assertTrue(store.orders.isEmpty());
    }

    @Test
    void rejectsATitleOrAReferenceWithSpacesAroundIt() {
        for (String padded : List.of(" April transfers", "異動　", "line 1\nline 2\n")) {
            FuhitoException title = failureOf(titledOrder(padded, LocalDate.parse("2026-04-01")));
            assertEquals("invalid.surrounding_space", title.errorCode());
            assertEquals(Map.of("field", "title"), title.messageParams());
            FuhitoException reference = failureOf(new ChangeOrderValues(null, null, "x", null, null,
                    LocalDate.parse("2026-04-01"),
                    null, null, padded, null));
            assertEquals("invalid.surrounding_space", reference.errorCode());
            assertEquals(Map.of("field", "externalReference"), reference.messageParams());
        }
        assertTrue(store.orders.isEmpty());
        assertEquals("DOC 9", service.createChangeOrder(new ChangeOrderValues(null, null, "x", null, null,
                LocalDate.parse("2026-04-01"),
                null, null, "DOC 9", null)).externalReference());
    }

    @Test
    void anExternalReferenceFitsItsColumnByCharacters() {
        String fits = "😀".repeat(255);
        assertEquals(fits, service.createChangeOrder(new ChangeOrderValues(null, null, "x", null, null,
                LocalDate.parse("2026-04-01"),
                null, null, fits, null)).externalReference());

        FuhitoException tooLong = failureOf(new ChangeOrderValues(null, null, "x", null, null,
                LocalDate.parse("2026-04-01"), null, null,
                "😀".repeat(256), null));
        assertEquals("invalid.too_long", tooLong.errorCode());
        assertEquals(Map.of("field", "externalReference", "max", "255"), tooLong.messageParams());
    }
}
