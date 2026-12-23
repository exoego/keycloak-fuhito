package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.store.ChangeLogStore;
import net.exoego.keycloak.fuhito.store.ChangeOrderStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.UserDirectory;

/**
 * Operations on the change orders of one realm.
 */
public class ChangeOrderService {

    private static final int MAX_EXTERNAL_REFERENCE_LENGTH = 255;
    private static final int MAX_NOTE_LENGTH = 4000;

    private final ChangeOrderStore store;
    private final ChangeLogStore changeLog;
    private final UserDirectory users;
    private final OrgUnitStore orgUnits;
    private final OrgUnitAccess access;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param store the storage of change orders of the realm
     * @param changeLog the storage of the change log of the realm
     * @param users the users of the realm
     * @param orgUnits the storage of org units of the realm
     * @param clock the clock for the time of creation
     * @param access tells whether the caller may write for an org unit
     */
    public ChangeOrderService(ChangeOrderStore store, ChangeLogStore changeLog, UserDirectory users,
            OrgUnitStore orgUnits, Clock clock,
            OrgUnitAccess access) {
        this.store = store;
        this.changeLog = changeLog;
        this.users = users;
        this.orgUnits = orgUnits;
        this.access = access;
        this.clock = clock;
    }

    /**
     * Creates a change order.
     *
     * @param request the values of the request
     * @return the new order
     * @throws FuhitoException when a value is bad, a user or the org unit does not exist, or the number is taken
     */
    public ChangeOrder createChangeOrder(ChangeOrderValues request) {
        // The database keeps microseconds, so the returned time is cut to what a later read returns.
        ChangeOrder order = checkedOrder(ExtensionId.randomId(ChangeOrderId::new), request,
                Instant.now(clock).truncatedTo(ChronoUnit.MILLIS), null);
        store.insertNew(order);
        return order;
    }

    /**
     * Replaces the values of a change order.
     *
     * @param id the ID
     * @param request the new values
     * @return the changed order
     * @throws FuhitoException when the order does not exist, a value is bad, the number is taken, or the request
     *         changes the effective date, the approver, or the requester of an order that was announced or that an
     *         entry of the change log names
     */
    public ChangeOrder updateChangeOrder(ChangeOrderId id, ChangeOrderValues request) {
        ChangeOrder before = getChangeOrder(id);
        ChangeOrder after = checkedOrder(id, request, before.createdAt(), before);
        changedFixedValue(before, after)
                .filter(field -> before.announcedAt() != null || changeLog.existsForChangeOrder(id))
                .ifPresent(field -> {
                    throw FuhitoException.dataConflict("change_order.value_fixed",
                            Map.of("id", id, "field", field));
                });
        store.updateExisting(after);
        return getChangeOrder(id);
    }

    // An announcement and an entry of the change log say under which approval and for which date something was
    // done. A later change of these values would change what they say.
    private static Optional<String> changedFixedValue(ChangeOrder before, ChangeOrder after) {
        if (!before.effectiveDate().equals(after.effectiveDate())) {
            return Optional.of("effectiveDate");
        }
        if (!Objects.equals(before.approverUserId(), after.approverUserId())) {
            return Optional.of("approverUserId");
        }
        return Objects.equals(before.requesterUserId(), after.requesterUserId()) ? Optional.empty()
                : Optional.of("requesterUserId");
    }

    /**
     * Checks the note of a change order.
     *
     * @param note the note, or null
     * @return the note
     * @throws FuhitoException when the note is empty or too long
     */
    static String checkedNote(String note) {
        return Checks.optionalText("note", note, MAX_NOTE_LENGTH);
    }

    /**
     * Records that a change order was announced, now. This cannot be taken back.
     * It is a fact and not a planned date. So a step that someone forgot leaves the order as not announced.
     *
     * @param id the ID
     * @param byUserId the ID of the Keycloak user who records the announcement
     * @return the changed order
     * @throws FuhitoException when the order does not exist or was announced before
     */
    public ChangeOrder announceChangeOrder(ChangeOrderId id, UserId byUserId) {
        ChangeOrder before = getChangeOrder(id);
        if (before.announcedAt() != null) {
            throw FuhitoException.dataConflict("change_order.already_announced",
                    Map.of("id", id, "announcedAt", before.announcedAt().toString()));
        }
        access.requireResource(id);
        store.updateExisting(new ChangeOrder(id, before.number(), before.kind(), before.title(), before.note(),
                before.orderDate(), before.effectiveDate(), before.approverUserId(), before.requesterUserId(),
                before.externalReference(), before.orgUnitId(), before.createdAt(),
                Instant.now(clock).truncatedTo(ChronoUnit.MILLIS), byUserId, before.version()));
        return getChangeOrder(id);
    }

    /**
     * Returns a change order.
     *
     * @param id the ID
     * @return the order
     * @throws FuhitoException when the realm has no such order
     */
    public ChangeOrder getChangeOrder(ChangeOrderId id) {
        return store.findById(id)
                .orElseThrow(() -> FuhitoException.notFound("change_order.not_found", Map.of("id", id)));
    }

    /**
     * Finds a change order.
     *
     * @param id the ID
     * @return the order, or empty when the realm has no such order
     */
    // sloplint-allow(slop/passthrough-wrapper): the callers would get the store, whose writes skip the checks here
    public Optional<ChangeOrder> findChangeOrder(ChangeOrderId id) {
        return store.findById(id);
    }

    /**
     * Lists the change orders with an effective date in a range, newest effective date first.
     *
     * @param from the first effective date to return, or null
     * @param to the first effective date not to return, or null
     * @param first the number of orders to skip, or null for 0
     * @param max the largest number of orders to return, or null for 100. At most 1000 are returned.
     * @return the orders
     */
    public List<ChangeOrder> listChangeOrders(LocalDate from, LocalDate to, Integer first, Integer max) {
        Page page = Page.ofRequest(first, max);
        return store.listPage(from, to, page.first(),
                page.max());
    }

    /**
     * Counts the change orders that {@link #listChangeOrders} lists on all pages together.
     *
     * @param from the first effective date to count, or null
     * @param to the first effective date not to count, or null
     * @return the number of orders
     */
    // sloplint-allow(slop/passthrough-wrapper): the callers would get the store, whose writes skip the checks here
    public long countChangeOrders(LocalDate from, LocalDate to) {
        return store.countMatching(from, to);
    }

    /**
     * Deletes a change order. A change order with writes in the change log cannot be deleted.
     *
     * @param id the ID
     * @throws FuhitoException when the order does not exist or has writes
     */
    public void deleteChangeOrder(ChangeOrderId id) {
        getChangeOrder(id);
        if (changeLog.existsForChangeOrder(id)) {
            throw FuhitoException.dataConflict("change_order.in_use", Map.of("id", id));
        }
        access.requireResource(id);
        store.deleteById(id);
    }

    // A replace keeps the announcement. Only the operation for it sets it.
    private ChangeOrder checkedOrder(ChangeOrderId id, ChangeOrderValues request, Instant createdAt,
            ChangeOrder before) {
        Checks.requiredValue("body", request);
        String number = Checks.optionalCode("number", request.number());
        ChangeOrder order = new ChangeOrder(id, number, Checks.optionalCode("kind", request.kind()),
                Checks.requiredName("title", request.title()), checkedNote(request.note()),
                request.orderDate(),
                Checks.requiredValue("effectiveDate", request.effectiveDate()),
                knownUser("approverUserId", request.approverUserId(), before == null ? null : before.approverUserId()),
                knownUser("requesterUserId", request.requesterUserId(),
                        before == null ? null : before.requesterUserId()),
                Checks.unpaddedText("externalReference", Checks.optionalText("externalReference",
                        request.externalReference(), MAX_EXTERNAL_REFERENCE_LENGTH)),
                knownUnit(request.orgUnitId(), before == null ? null : before.orgUnitId()),
                createdAt, before == null ? null : before.announcedAt(),
                before == null ? null : before.announcedByUserId(), before == null ? 1 : before.version());
        if (number != null && store.findByNumber(number).filter(other -> !other.id().equals(id)).isPresent()) {
            throw FuhitoException.dataConflict("change_order.number_taken", Map.of("number", number));
        }
        if (before != null) {
            access.requireResource(id);
        }
        if (order.orgUnitId() == null) {
            access.requireWholeRealm();
        } else {
            access.requireResource(order.orgUnitId());
        }
        return order;
    }

    // A user that the order has already is not looked up again. Keycloak may have removed the user since, and the
    // order keeps its ID.
    private UserId knownUser(String field, UserId userId, UserId stored) {
        if (userId != null && !userId.equals(stored) && !users.userExists(userId)) {
            throw FuhitoException.invalidValue("change_order.user_unknown", Map.of("field", field, "userId", userId));
        }
        return userId;
    }

    // An org unit that an order names cannot be deleted, so the unit that the order has already still exists.
    private OrgUnitId knownUnit(OrgUnitId orgUnitId, OrgUnitId stored) {
        if (orgUnitId != null && !orgUnitId.equals(stored) && orgUnits.findUnit(orgUnitId).isEmpty()) {
            throw FuhitoException.invalidValue("change_order.org_unit_unknown", Map.of("orgUnitId", orgUnitId));
        }
        return orgUnitId;
    }
}
