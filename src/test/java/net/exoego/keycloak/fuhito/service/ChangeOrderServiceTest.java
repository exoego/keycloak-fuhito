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
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.store.ChangeLogStore;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChangeOrderServiceTest {

    private static final Instant NOW = Instant.parse("2026-03-20T01:02:03.123456789Z");

    private final MemoryChangeOrderStore store = new MemoryChangeOrderStore();
    private final Set<String> ordersWithWrites = new HashSet<>();
    private final ChangeLogStore changeLog = new ChangeLogStore() {
        @Override
        public List<ChangeLogEntry> appendAll(List<ChangeLogEntry> entries) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ChangeLogEntry> listPage(long after, ResourceType resourceType, String resourceId,
                ChangeLogEntry.Kind kind, int first, int max) {
            return List.of();
        }

        @Override
        public long countMatching(ResourceType resourceType, String resourceId, ChangeLogEntry.Kind kind) {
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
        public List<ChangeLogEntry> listByChangeOrder(String changeOrderId, int first, int max) {
            return List.of();
        }

        @Override
        public long countByChangeOrder(String changeOrderId) {
            return 0;
        }

        @Override
        public boolean existsForChangeOrder(String changeOrderId) {
            return ordersWithWrites.contains(changeOrderId);
        }
    };
    private final ChangeOrderService service = new ChangeOrderService(store, changeLog,
            Set.of("director", "hr")::contains, Clock.fixed(NOW, ZoneOffset.UTC));

    private static ChangeOrderValues titled(String title, String effectiveDate) {
        return new ChangeOrderValues(null, null, title, null, null, effectiveDate, null, null, null);
    }

    private FuhitoException failure(ChangeOrderValues request) {
        return assertThrows(FuhitoException.class, () -> service.create(request));
    }

    @Test
    void createsAnOrderWithOnlyATitleAndAnEffectiveDate() {
        ChangeOrder order = service.create(titled("April transfers", "2026-04-01"));

        assertEquals(36, order.id().length());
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
        assertEquals(order, service.get(order.id()));
    }

    @Test
    void createsAnOrderWithEveryValue() {
        ChangeOrder order = service.create(new ChangeOrderValues("2026-0042", "reorganization", "Merge of two wards",
                "Board decision of March.", "2026-03-15", "2026-04-01", "director", "hr", "DOC-9"));

        assertEquals("2026-0042", order.number());
        assertEquals("reorganization", order.kind());
        assertEquals("Board decision of March.", order.note());
        assertEquals(LocalDate.of(2026, 3, 15), order.orderDate());
        assertEquals("director", order.approverUserId());
        assertEquals("hr", order.requesterUserId());
        assertEquals("DOC-9", order.externalReference());
    }

    @Test
    void updatesEverythingButTheTimeOfCreation() {
        ChangeOrder created = service.create(new ChangeOrderValues("N-1", "personnel", "Old", "note", "2026-03-15",
                "2026-04-01", "director", "hr", "DOC-1"));

        ChangeOrder changed = service.update(created.id(), new ChangeOrderValues("N-1", null, "New", null, null,
                "2026-05-01", null, null, null));

        assertEquals(created.id(), changed.id());
        assertEquals("New", changed.title());
        assertEquals(LocalDate.of(2026, 5, 1), changed.effectiveDate());
        assertNull(changed.kind());
        assertNull(changed.approverUserId());
        assertEquals(created.createdAt(), changed.createdAt());
        assertEquals(changed, service.get(created.id()));
    }

    @Test
    void anAnnouncementIsRecordedOnceAndAReplaceKeepsIt() {
        ChangeOrder created = service.create(titled("Order", "2026-04-01"));
        assertNull(created.announcedAt());
        assertNull(created.announcedByUserId());

        ChangeOrder announced = service.announce(created.id(), "hr");

        assertEquals(Instant.parse("2026-03-20T01:02:03.123Z"), announced.announcedAt());
        assertEquals("hr", announced.announcedByUserId());
        assertEquals(created.createdAt(), announced.createdAt());
        assertEquals(announced, service.get(created.id()));

        ChangeOrder changed = service.update(created.id(), titled("New title", "2026-04-01"));
        assertEquals(announced.announcedAt(), changed.announcedAt());
        assertEquals("hr", changed.announcedByUserId());

        FuhitoException again = assertThrows(FuhitoException.class, () -> service.announce(created.id(), "director"));
        assertEquals("change_order.already_announced", again.errorCode());
        assertEquals(FuhitoException.Reason.CONFLICT, again.failureReason());
        assertEquals("2026-03-20T01:02:03.123Z", again.messageParams().get("announcedAt"));
        assertEquals("change_order.not_found",
                assertThrows(FuhitoException.class, () -> service.announce("nope", "hr")).errorCode());
    }

    @Test
    void anOrderThatWasAnnouncedOrHasWritesKeepsItsDateItsApproverAndItsRequester() {
        ChangeOrderValues values = new ChangeOrderValues("N-1", "personnel", "Old", "note", "2026-03-15",
                "2026-04-01", "director", "hr", "DOC-1");
        ChangeOrder announced = service.create(values);
        ChangeOrder written = service.create(new ChangeOrderValues("N-2", "personnel", "Old", "note", "2026-03-15",
                "2026-04-01", "director", "hr", "DOC-1"));
        ChangeOrder unused = service.create(titled("Draft", "2026-04-01"));
        service.announce(announced.id(), "hr");
        ordersWithWrites.add(written.id());

        Map<String, ChangeOrderValues> changes = Map.of(
                "effectiveDate", new ChangeOrderValues(null, null, "Old", null, null, "2026-05-01", "director", "hr",
                        null),
                "approverUserId", new ChangeOrderValues(null, null, "Old", null, null, "2026-04-01", "hr", "hr",
                        null),
                "requesterUserId", new ChangeOrderValues(null, null, "Old", null, null, "2026-04-01", "director",
                        null, null));
        for (ChangeOrder order : List.of(announced, written)) {
            changes.forEach((field, change) -> {
                FuhitoException fixed = assertThrows(FuhitoException.class, () -> service.update(order.id(), change));
                assertEquals("change_order.value_fixed", fixed.errorCode());
                assertEquals(FuhitoException.Reason.CONFLICT, fixed.failureReason());
                assertEquals(Map.of("id", order.id(), "field", field), fixed.messageParams());
            });
            // Every other value still changes.
            ChangeOrder changed = service.update(order.id(), new ChangeOrderValues("N-9" + order.number(), "other",
                    "New", null, "2026-03-16", "2026-04-01", "director", "hr", "DOC-2"));
            assertEquals(List.of("other", "New", LocalDate.of(2026, 3, 16), "DOC-2"),
                    List.of(changed.kind(), changed.title(), changed.orderDate(), changed.externalReference()));
            assertNull(changed.note());
        }
        ChangeOrder changed = service.update(unused.id(), new ChangeOrderValues(null, null, "Draft", null, null,
                "2026-05-01", "director", "hr", null));
        assertEquals(List.of(LocalDate.of(2026, 5, 1), "director", "hr"),
                List.of(changed.effectiveDate(), changed.approverUserId(), changed.requesterUserId()));
    }

    @Test
    void anOrderKeepsAUserThatKeycloakRemoved() {
        Set<String> users = new HashSet<>(Set.of("director", "hr"));
        ChangeOrderService own = new ChangeOrderService(store, changeLog, users::contains,
                Clock.fixed(NOW, ZoneOffset.UTC));
        ChangeOrder order = own.create(new ChangeOrderValues(null, null, "Old", null, null, "2026-04-01", "director",
                "hr", null));
        users.clear();

        ChangeOrder changed = own.update(order.id(), new ChangeOrderValues(null, null, "New", null, null,
                "2026-04-01", "director", "hr", null));

        assertEquals(List.of("New", "director", "hr"),
                List.of(changed.title(), changed.approverUserId(), changed.requesterUserId()));
        // A user that the order does not have yet is looked up, also the other user of the order.
        FuhitoException swapped = assertThrows(FuhitoException.class, () -> own.update(order.id(),
                new ChangeOrderValues(null, null, "New", null, null, "2026-04-01", "hr", "hr", null)));
        assertEquals("change_order.user_unknown", swapped.errorCode());
        assertEquals(Map.of("field", "approverUserId", "userId", "hr"), swapped.messageParams());
    }

    @Test
    void aNoteHasAtMost4000Characters() {
        String fits = "😀".repeat(4000);
        ChangeOrder order = service.create(new ChangeOrderValues(null, null, "x", fits, null, "2026-04-01", null,
                null, null));
        assertEquals(fits, order.note());

        for (String tooLong : List.of("😀".repeat(4001), "x".repeat(4001))) {
            FuhitoException failed = failure(new ChangeOrderValues(null, null, "x", tooLong, null, "2026-04-01", null,
                    null, null));
            assertEquals("invalid.too_long", failed.errorCode());
            assertEquals(Map.of("field", "note", "max", "4000"), failed.messageParams());
            assertEquals("invalid.too_long", assertThrows(FuhitoException.class, () -> service.update(order.id(),
                    new ChangeOrderValues(null, null, "x", tooLong, null, "2026-04-01", null, null, null)))
                    .errorCode());
        }
        assertEquals("invalid.blank", failure(new ChangeOrderValues(null, null, "x", " ", null, "2026-04-01", null,
                null, null)).errorCode());
    }

    @Test
    void theNumberIsUniqueInTheRealm() {
        ChangeOrder first = service.create(new ChangeOrderValues("N-1", null, "First", null, null, "2026-04-01", null,
                null, null));
        ChangeOrder second = service.create(titled("Second", "2026-04-01"));
        ChangeOrderValues taken = new ChangeOrderValues("N-1", null, "Other", null, null, "2026-04-01", null, null,
                null);

        FuhitoException e = failure(taken);
        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("change_order.number_taken", e.errorCode());
        assertEquals(Map.of("number", "N-1"), e.messageParams());
        assertEquals("change_order.number_taken",
                assertThrows(FuhitoException.class, () -> service.update(second.id(), taken)).errorCode());
        // An order may keep its own number.
        assertEquals("Other", service.update(first.id(), taken).title());
    }

    @Test
    void listsByEffectiveDateNewestFirst() {
        service.create(titled("April", "2026-04-01"));
        service.create(titled("October", "2026-10-01"));
        service.create(titled("Next April", "2027-04-01"));

        assertEquals(List.of("Next April", "October", "April"), titles(service.list(null, null, null, null)));
        assertEquals(List.of("October"), titles(service.list("2026-04-02", "2027-04-01", null, null)));
        assertEquals(List.of("October", "April"), titles(service.list(null, "2027-04-01", null, null)));
        assertEquals(List.of("Next April"), titles(service.list("2027-04-01", null, null, null)));
        assertEquals(List.of("October"), titles(service.list(null, null, 1, 1)));
        assertEquals("invalid.date", assertThrows(FuhitoException.class, () -> service.list("x", null, null, null)).errorCode());
    }

    private static List<String> titles(List<ChangeOrder> orders) {
        return orders.stream().map(ChangeOrder::title).toList();
    }

    @Test
    void deletesAnOrder() {
        ChangeOrder order = service.create(titled("Gone", "2026-04-01"));

        service.delete(order.id());

        FuhitoException e = assertThrows(FuhitoException.class, () -> service.get(order.id()));
        assertEquals(FuhitoException.Reason.NOT_FOUND, e.failureReason());
        assertEquals("change_order.not_found", e.errorCode());
        assertEquals("change_order.not_found",
                assertThrows(FuhitoException.class, () -> service.delete(order.id())).errorCode());
        assertEquals("change_order.not_found", assertThrows(FuhitoException.class,
                () -> service.update(order.id(), titled("x", "2026-04-01"))).errorCode());
    }

    @Test
    void doesNotDeleteAnOrderWithWrites() {
        ChangeOrder order = service.create(titled("Used", "2026-04-01"));
        ordersWithWrites.add(order.id());

        FuhitoException e = assertThrows(FuhitoException.class, () -> service.delete(order.id()));

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("change_order.in_use", e.errorCode());
        assertEquals(order, service.get(order.id()));
    }

    @Test
    void rejectsBadValues() {
        assertEquals("invalid.required", assertThrows(FuhitoException.class, () -> service.create(null)).errorCode());
        assertEquals("invalid.required", failure(titled(null, "2026-04-01")).errorCode());
        assertEquals("invalid.name", failure(titled(" ", "2026-04-01")).errorCode());
        assertEquals("invalid.required", failure(titled("x", null)).errorCode());
        assertEquals("invalid.date", failure(titled("x", "April")).errorCode());
        assertEquals("invalid.date", failure(new ChangeOrderValues(null, null, "x", null, "soon", "2026-04-01", null,
                null, null)).errorCode());
        assertEquals("invalid.code", failure(new ChangeOrderValues("no spaces", null, "x", null, null, "2026-04-01",
                null, null, null)).errorCode());
        assertEquals("invalid.code", failure(new ChangeOrderValues(null, "bad kind", "x", null, null, "2026-04-01",
                null, null, null)).errorCode());
        FuhitoException approver = failure(new ChangeOrderValues(null, null, "x", null, null, "2026-04-01", "nobody",
                null, null));
        assertEquals("change_order.user_unknown", approver.errorCode());
        assertEquals(Map.of("field", "approverUserId", "userId", "nobody"), approver.messageParams());
        assertEquals("requesterUserId", failure(new ChangeOrderValues(null, null, "x", null, null, "2026-04-01",
                "director", "nobody", null)).messageParams().get("field"));
        assertTrue(store.orders.isEmpty());
    }

    @Test
    void rejectsATitleOrAReferenceWithSpacesAroundIt() {
        for (String padded : List.of(" April transfers", "異動　", "line 1\nline 2\n")) {
            FuhitoException title = failure(titled(padded, "2026-04-01"));
            assertEquals("invalid.surrounding_space", title.errorCode());
            assertEquals(Map.of("field", "title"), title.messageParams());
            FuhitoException reference = failure(new ChangeOrderValues(null, null, "x", null, null, "2026-04-01",
                    null, null, padded));
            assertEquals("invalid.surrounding_space", reference.errorCode());
            assertEquals(Map.of("field", "externalReference"), reference.messageParams());
        }
        assertTrue(store.orders.isEmpty());
        assertEquals("DOC 9", service.create(new ChangeOrderValues(null, null, "x", null, null, "2026-04-01", null,
                null, "DOC 9")).externalReference());
    }

    @Test
    void anExternalReferenceFitsItsColumnByCharacters() {
        String fits = "😀".repeat(255);
        assertEquals(fits, service.create(new ChangeOrderValues(null, null, "x", null, null, "2026-04-01", null, null,
                fits)).externalReference());

        FuhitoException tooLong = failure(new ChangeOrderValues(null, null, "x", null, null, "2026-04-01", null, null,
                "😀".repeat(256)));
        assertEquals("invalid.too_long", tooLong.errorCode());
        assertEquals(Map.of("field", "externalReference", "max", "255"), tooLong.messageParams());
    }
}
