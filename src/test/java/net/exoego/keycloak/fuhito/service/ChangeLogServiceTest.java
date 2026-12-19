package net.exoego.keycloak.fuhito.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.ChangeLogEntry;
import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.idNamed;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ChangeLogServiceTest {

    private final MemoryChangeLogStore store = new MemoryChangeLogStore();
    private final MemoryChangeOrderStore changeOrders = new MemoryChangeOrderStore();
    private final ChangeLogService service = new ChangeLogService(store, changeOrders);

    private static final Instant APRIL = Instant.parse("2026-04-01T00:00:00Z");
    private static final ChangeOrderId ORDER = idNamed("order", ChangeOrderId::new);

    private void appendWrite(String resourceId, String operation, ChangeOrderId changeOrderId) {
        store.appendEntry(ChangeLogEntry.ofWrite("entry-" + store.entries.size(), APRIL, userId("admin"),
                ResourceType.FUHITO_ORG_UNIT, resourceId, operation, "fuhito/org-units/" + resourceId,
                changeOrderId));
    }

    private void appendPropagated(String resourceId, Instant at) {
        store.appendEntry(ChangeLogEntry.ofPropagatedChange("entry-" + store.entries.size(), at,
                DerivedValue.KEYCLOAK_ORGANIZATION_ID, resourceId,
                ChangeLogEntry.Cause.KEYCLOAK_ORGANIZATION_REMOVED, null, null));
    }

    private static void assertError(FuhitoException.Reason reason, String code, Map<String, String> params,
            Executable read) {
        FuhitoException e = assertThrows(FuhitoException.class, read);
        assertEquals(List.of(reason, code, params), List.of(e.failureReason(), e.errorCode(), e.messageParams()));
    }

    private static List<String> summaryOf(List<ChangeLogEntry> entries) {
        return entries.stream().map(e -> e.sequence() + " " + e.resourceId() + " " + e.operation()).toList();
    }

    @Test
    void listsTheWritesToAResourceOldestFirst() {
        appendWrite("u1", "CREATE", null);
        appendWrite("u2", "CREATE", null);
        appendWrite("u1", "UPDATE", ORDER);

        List<ChangeLogEntry> entries = service.listEntries(null, "FUHITO_ORG_UNIT", "u1", null, null, null);

        assertEquals(List.of("1 u1 CREATE", "3 u1 UPDATE"), summaryOf(entries));
        ChangeLogEntry update = entries.get(1);
        assertEquals("entry-2", update.id());
        assertEquals(Instant.parse("2026-04-01T00:00:00Z"), update.recordedAt());
        assertEquals(userId("admin"), update.actorUserId());
        assertEquals(ResourceType.FUHITO_ORG_UNIT, update.resourceType());
        assertEquals("fuhito/org-units/u1", update.resourcePath());
        assertEquals(ORDER, update.changeOrderId());
        assertEquals(List.of(), service.listEntries(null, "FUHITO_REF_ITEM", "u1", null, null, null));
    }

    @Test
    void pagesTheEntries() {
        for (int i = 0; i < 3; i++) {
            appendWrite("u1", "UPDATE", null);
        }

        assertEquals(List.of("2 u1 UPDATE"), summaryOf(service.listEntries(null, "FUHITO_ORG_UNIT", "u1", null, 1, 1)));
        assertEquals(3, service.listEntries(null, "FUHITO_ORG_UNIT", "u1", null, 0, null).size());
        assertEquals(0, service.listEntries(null, "FUHITO_ORG_UNIT", "u1", null, null, 0).size());
    }

    @Test
    void listsTheWritesOfAChangeOrder() {
        changeOrders.insertNew(new ChangeOrder(ORDER, null, null, "Order", null, null,
                LocalDate.of(2026, 4, 1), null, null, null, Instant.EPOCH, null, null, 1));
        appendWrite("u1", "CREATE", ORDER);
        appendWrite("u2", "CREATE", null);
        appendWrite("u3", "UPDATE", ORDER);

        assertEquals(List.of("1 u1 CREATE", "3 u3 UPDATE"), summaryOf(service.ofChangeOrder(ORDER, null, null)));
        assertEquals(List.of("3 u3 UPDATE"), summaryOf(service.ofChangeOrder(ORDER, 1, 5)));
        FuhitoException e = assertThrows(FuhitoException.class,
                () -> service.ofChangeOrder(idNamed("nope", ChangeOrderId::new), null, null));
        assertEquals(FuhitoException.Reason.NOT_FOUND, e.failureReason());
        assertEquals("change_order.not_found", e.errorCode());
    }

    @Test
    void followsEveryWriteAfterASequenceNumber() {
        appendWrite("u1", "CREATE", null);
        appendWrite("u2", "CREATE", null);
        appendWrite("u1", "UPDATE", null);

        assertEquals(List.of("1 u1 CREATE", "2 u2 CREATE", "3 u1 UPDATE"),
                summaryOf(service.listEntries(null, null, null, null, null, null)));
        assertEquals(List.of("2 u2 CREATE", "3 u1 UPDATE"),
                summaryOf(service.listEntries(1L, null, null, null, null, null)));
        assertEquals(List.of("3 u1 UPDATE"), summaryOf(service.listEntries(1L, null, "u1", null, null, null)));
        assertEquals(List.of("2 u2 CREATE"),
                summaryOf(service.listEntries(1L, "FUHITO_ORG_UNIT", null, null, null, 1)));
        assertEquals(List.of(), service.listEntries(3L, null, null, null, null, null));
    }

    @Test
    void returnsAtMostAThousandEntries() {
        for (int i = 0; i < 1001; i++) {
            appendWrite("u1", "UPDATE", null);
        }

        assertEquals(100, service.listEntries(null, null, null, null, null, null).size());
        assertEquals(1000, service.listEntries(null, null, null, null, null, 1000).size());
        // The check of the query rejects a larger number before the service runs.
        assertThrows(IllegalArgumentException.class, () -> service.listEntries(null, null, null, null, null, 1001));
    }

    @Test
    void rejectsATypeThatTheChangeLogDoesNotWrite() {
        appendWrite("u1", "CREATE", null);

        for (String type : List.of("ORG_UNIT", "fuhito_org_unit", "FUHITO_UNKNOWN")) {
            for (Executable read : List.<Executable>of(() -> service.listEntries(null, type, null, null, null, null),
                    () -> service.countEntries(type, null, null))) {
                FuhitoException e = assertThrows(FuhitoException.class, read, type);
                assertEquals(FuhitoException.Reason.INVALID, e.failureReason());
                assertEquals("invalid.choice", e.errorCode());
                assertEquals(Map.of("field", "resourceType", "value", type), e.messageParams());
            }
        }
        assertEquals(1, service.countEntries("FUHITO_ORG_UNIT", null, null));
        assertEquals(0, service.countEntries("FUHITO_RESTORE", null, null));
        assertEquals(1, service.countEntries(null, null, null));
    }

    @Test
    void aFilterLeavesOutThePropagatedChangesOrTheWrites() {
        appendWrite("u1", "CREATE", null);
        appendPropagated("u1", APRIL);
        appendWrite("u2", "CREATE", null);

        assertEquals(List.of("1 u1 CREATE", "3 u2 CREATE"), summaryOf(service.listEntries(null, null, null, "WRITE",
                null, null)));
        List<ChangeLogEntry> propagated = service.listEntries(null, null, null, "PROPAGATED", null, null);
        assertEquals(List.of("2 u1 UPDATE"), summaryOf(propagated));
        assertEquals(List.of(2, 1, 3), List.of(service.countEntries(null, null, "WRITE"),
                service.countEntries("FUHITO_ORG_UNIT", "u1", "PROPAGATED"), service.countEntries(null, null, null))
                        .stream()
                .map(Long::intValue).toList());
        for (Executable read : List.<Executable>of(() -> service.listEntries(null, null, null, "write", null, null),
                () -> service.countEntries(null, null, "READ"))) {
            FuhitoException e = assertThrows(FuhitoException.class, read);
            assertEquals(List.of("invalid.choice", "kind"), List.of(e.errorCode(), e.messageParams().get("field")));
        }
    }

    @Test
    void aReadAfterANumberThatNoEntryHadFails() {
        appendWrite("u1", "CREATE", null);
        appendWrite("u1", "UPDATE", null);

        assertEquals(List.of(), service.listEntries(2L, null, null, null, null, null));
        assertEquals(2, service.listEntries(0L, null, null, null, null, null).size());
        assertError(FuhitoException.Reason.INVALID, "invalid.out_of_range",
                Map.of("field", "after", "min", "0", "max", "2"),
                () -> service.listEntries(3L, null, null, "WRITE", null, null));
        assertError(FuhitoException.Reason.INVALID, "invalid.out_of_range",
                Map.of("field", "after", "min", "0", "max", "0"),
                () -> new ChangeLogService(new MemoryChangeLogStore(), changeOrders).listEntries(1L, null, null, null,
                        null, null));
    }

    @Test
    void aReadAfterARemovedPropagatedChangeFailsUnlessItLeavesThemOut() {
        appendWrite("u1", "CREATE", null);
        appendPropagated("u1", APRIL);
        appendWrite("u2", "CREATE", null);
        appendPropagated("u2", APRIL.plusSeconds(60));
        appendPropagated("u1", APRIL.plusSeconds(120));

        assertEquals(2, store.removePropagated(APRIL.plusSeconds(61)));

        for (String kind : new String[] {null, "PROPAGATED"}) {
            assertError(FuhitoException.Reason.GONE, "change_log.cursor_expired",
                    Map.of("after", "3", "keptAfter", "4"),
                    () -> service.listEntries(3L, null, null, kind, null, null));
            assertError(FuhitoException.Reason.GONE, "change_log.cursor_expired",
                    Map.of("after", "1", "keptAfter", "4"),
                    () -> service.listEntries(1L, null, "u2", kind, null, null));
        }
        assertEquals(List.of("3 u2 CREATE"), summaryOf(service.listEntries(1L, null, null, "WRITE", null, null)));
        assertEquals(List.of("5 u1 UPDATE"), summaryOf(service.listEntries(4L, null, null, null, null, null)));
        assertEquals(List.of("1 u1 CREATE", "3 u2 CREATE", "5 u1 UPDATE"),
                summaryOf(service.listEntries(null, null, null, null, null, null)));
        assertEquals(3, service.listEntries(0L, null, null, null, null, null).size());
    }

    // A removal can end while the entries are read. The read then fails, as if the removal had ended first.
    @Test
    void aRemovalThatEndsDuringTheReadFailsIt() {
        MemoryChangeLogStore removing = new MemoryChangeLogStore() {
            @Override
            public List<ChangeLogEntry> listPage(long after, ResourceType resourceType, String resourceId,
                    ChangeLogEntry.EntryKind kind, int first, int max) {
                List<ChangeLogEntry> read = super.listPage(after, resourceType, resourceId, kind, first, max);
                removePropagated(APRIL.plusSeconds(1));
                return read;
            }
        };
        ChangeLogService reading = new ChangeLogService(removing, changeOrders);
        for (int i = 0; i < 3; i++) {
            removing.appendEntry(ChangeLogEntry.ofPropagatedChange("p" + i, APRIL,
                    DerivedValue.KEYCLOAK_ORGANIZATION_ID, "u1", ChangeLogEntry.Cause.KEYCLOAK_ORGANIZATION_REMOVED,
                    null, null));
        }

        assertError(FuhitoException.Reason.GONE, "change_log.cursor_expired", Map.of("after", "1", "keptAfter", "3"),
                () -> reading.listEntries(1L, null, null, null, null, null));
    }
}
