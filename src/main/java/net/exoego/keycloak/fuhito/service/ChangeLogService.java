package net.exoego.keycloak.fuhito.service;

import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.ChangeLogEntry;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.store.ChangeLogStore;
import net.exoego.keycloak.fuhito.store.ChangeOrderStore;

/**
 * Reads of the change log of one realm.
 */
public class ChangeLogService {

    private final ChangeLogStore store;
    private final ChangeOrderStore changeOrders;

    /**
     * Creates the service.
     *
     * @param store the storage of the change log of the realm
     * @param changeOrders the storage of change orders of the realm
     */
    public ChangeLogService(ChangeLogStore store, ChangeOrderStore changeOrders) {
        this.store = store;
        this.changeOrders = changeOrders;
    }

    /**
     * Lists the entries of the realm, oldest first.
     *
     * @param after the sequence number that the entries come after, or null or 0 for all that are kept
     * @param resourceType the type of the resource, for example {@code FUHITO_ORG_UNIT}, or null for every type
     * @param resourceId the ID of the resource, or null for every resource
     * @param kind {@code WRITE} or {@code PROPAGATED}, or null for both kinds
     * @param first the number of entries to skip, or null for 0
     * @param max the largest number of entries to return, or null for 100. At most 1000 are returned.
     * @return the entries
     * @throws FuhitoException when the change log has no such type or kind, when no entry has the number
     *         {@code after}, or when a propagated change after it is removed
     */
    public List<ChangeLogEntry> listEntries(Long after, String resourceType, String resourceId, String kind,
            Integer first, Integer max) {
        Page page = Page.ofRequest(first, max);
        ResourceType type = parseType(resourceType);
        ChangeLogEntry.EntryKind of = parseKind(kind);
        List<ChangeLogEntry> entries = store.listPage(after == null ? 0 : after, type, resourceId, of, page.first(),
                page.max());
        if (after != null && after > 0) {
            requireKept(after, of);
        }
        return entries;
    }

    // The numbers are read after the entries. So a removal that ends between the two reads fails the read, and no read
    // leaves out a removed entry with no error.
    private void requireKept(long after, ChangeLogEntry.EntryKind kind) {
        ChangeLogStore.Bounds bounds = store.sequenceBounds();
        if (after > bounds.lastSequence()) {
            throw FuhitoException.invalidValue("invalid.out_of_range", Map.of("field", "after", "min", "0",
                    "max", Long.toString(bounds.lastSequence())));
        }
        if (kind != ChangeLogEntry.EntryKind.WRITE && after < bounds.expiredSequence()) {
            throw FuhitoException.goneTarget("change_log.cursor_expired", Map.of("after", Long.toString(after),
                    "keptAfter", Long.toString(bounds.expiredSequence())));
        }
    }

    /**
     * Counts the entries of the realm.
     *
     * @param resourceType the type of the resource, for example {@code FUHITO_ORG_UNIT}, or null for every type
     * @param resourceId the ID of the resource, or null for every resource
     * @param kind {@code WRITE} or {@code PROPAGATED}, or null for both kinds
     * @return the number of entries
     * @throws FuhitoException when the change log has no such type or kind
     */
    public long countEntries(String resourceType, String resourceId, String kind) {
        return store.countMatching(parseType(resourceType), resourceId, parseKind(kind));
    }

    private static ResourceType parseType(String resourceType) {
        return Checks.optionalEnum("resourceType", ResourceType.class, resourceType, null);
    }

    private static ChangeLogEntry.EntryKind parseKind(String kind) {
        return Checks.optionalEnum("kind", ChangeLogEntry.EntryKind.class, kind, null);
    }

    /**
     * Lists the writes that belong to one change order, oldest first.
     *
     * @param changeOrderId the ID of the change order
     * @param first the number of entries to skip, or null for 0
     * @param max the largest number of entries to return, or null for 100. At most 1000 are returned.
     * @return the entries
     * @throws FuhitoException when the realm has no such change order
     */
    public List<ChangeLogEntry> ofChangeOrder(ChangeOrderId changeOrderId, Integer first, Integer max) {
        requireChangeOrder(changeOrderId);
        Page page = Page.ofRequest(first, max);
        return store.listByChangeOrder(changeOrderId, page.first(), page.max());
    }

    /**
     * Counts the writes that belong to one change order.
     *
     * @param changeOrderId the ID of the change order
     * @return the number of entries
     * @throws FuhitoException when the realm has no such change order
     */
    public long countOfChangeOrder(ChangeOrderId changeOrderId) {
        requireChangeOrder(changeOrderId);
        return store.countByChangeOrder(changeOrderId);
    }

    private void requireChangeOrder(ChangeOrderId changeOrderId) {
        if (changeOrders.findById(changeOrderId).isEmpty()) {
            throw FuhitoException.notFound("change_order.not_found", Map.of("id", changeOrderId.value()));
        }
    }
}
