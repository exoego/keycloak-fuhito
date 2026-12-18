package net.exoego.keycloak.fuhito.store;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;

/**
 * Storage of the change orders of one realm.
 */
public interface ChangeOrderStore {

    /**
     * Finds a change order by ID.
     *
     * @param id the ID
     * @return the order, or empty when the realm has no such order
     */
    Optional<ChangeOrder> findById(ChangeOrderId id);

    /**
     * Finds a change order by number.
     *
     * @param number the number
     * @return the order, or empty when the realm has no such order
     */
    Optional<ChangeOrder> findByNumber(String number);

    /**
     * Lists the change orders with an effective date in a range, newest effective date first.
     *
     * @param from the first effective date to return, or null for no lower bound
     * @param to the first effective date not to return, or null for no upper bound
     * @return the orders
     */
    List<ChangeOrder> listPage(LocalDate from, LocalDate to, int first, int max);

    /**
     * Counts the change orders that {@link #listPage} lists on all pages together.
     *
     * @param from the first effective date to count, or null for no lower bound
     * @param to the first effective date not to count, or null for no upper bound
     * @return the number of orders
     */
    long countMatching(LocalDate from, LocalDate to);

    /**
     * Stores a new change order.
     *
     * @param order the order
     */
    void insertNew(ChangeOrder order);

    /**
     * Stores the new state of an existing change order.
     *
     * @param order the order
     */
    void updateExisting(ChangeOrder order);

    /**
     * Removes a change order.
     *
     * @param id the ID
     */
    void deleteById(ChangeOrderId id);
}
