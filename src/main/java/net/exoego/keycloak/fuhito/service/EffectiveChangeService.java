package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.EffectiveChange;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.EffectiveChangeStore;

/**
 * Reads of what takes effect on which date in one realm.
 */
public class EffectiveChangeService {

    private final EffectiveChangeStore store;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param store the reads of the realm
     * @param clock the clock that decides what "today" is
     */
    public EffectiveChangeService(EffectiveChangeStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /**
     * Lists a page of the resources with a period that starts or ends in a range of dates.
     *
     * @param from the first date of the range, or null for today
     * @param to the first date after the range, or null for the day after {@code from}
     * @param page the part of the list to return
     * @return the entries of the page, ordered by date, then kind, then ID
     * @throws FuhitoException when the range is empty
     */
    public List<EffectiveChange> listChanges(LocalDate from, LocalDate to, Page page) {
        ValidPeriod range = checkedRange(from, to);
        return store.listPage(range.from(), range.to(), page.first(), page.max());
    }

    /**
     * Counts the entries that {@link #listChanges} lists on all pages together.
     *
     * @param from the first date of the range, or null for today
     * @param to the first date after the range, or null for the day after {@code from}
     * @return the number of entries
     * @throws FuhitoException when the range is empty
     */
    public long countChanges(LocalDate from, LocalDate to) {
        ValidPeriod range = checkedRange(from, to);
        return store.countMatching(range.from(), range.to());
    }

    private ValidPeriod checkedRange(LocalDate from, LocalDate to) {
        LocalDate first = from == null ? LocalDate.now(clock) : from;
        LocalDate after = to == null ? first.plusDays(1) : to;
        return Checks.validPeriod(first, after);
    }
}
