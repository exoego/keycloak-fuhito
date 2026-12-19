package net.exoego.keycloak.fuhito.service;

import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;
import net.exoego.keycloak.fuhito.store.UserAttributeSource;
import net.exoego.keycloak.fuhito.store.UserDirectory;

/**
 * Runs the pieces of a run of the attribute sync.
 * A run for a large realm writes too much for one transaction. Keycloak ends a transaction after some
 * minutes. A run can go again after a failure, so its pieces need not succeed or fail together.
 */
public interface SyncWork {

    /**
     * What the sync reads and writes.
     *
     * @param attributes the user attributes and the settings of the realm
     * @param users the users of the realm
     * @param orgUnits the storage of org units of the realm
     * @param refItems the storage of reference items of the realm
     * @param periodsOfService the storage of periods of service of the realm
     * @param employmentService the operations on periods of service of the realm
     * @param assignments the storage of assignments of the realm
     * @param assignmentService the operations on assignments of the realm
     * @param lines the storage of reporting lines of the realm
     * @param lineService the operations on reporting lines of the realm
     */
    record Sources(UserAttributeSource attributes, UserDirectory users, OrgUnitStore orgUnits,
            RefItemStore refItems, PeriodOfServiceStore periodsOfService, EmploymentService employmentService,
            AssignmentStore assignments, AssignmentService assignmentService, ReportingLineStore lines,
            ReportingLineService lineService, PersonService personService) {
    }

    /**
     * What one piece of a run works with. Every piece gets its own, bound to its own transaction.
     *
     * @param from what the sync reads and writes
     * @param today what today is for the realm and for each org unit
     * @param record takes each write of the piece, for the event log and the change log
     */
    record Parts(Sources from, Today today, Consumer<Write> record) {
    }

    /**
     * Runs one piece in a transaction of its own.
     *
     * @param <T> the type of the result
     * @param piece the piece
     * @return the result of the piece
     */
    <T> T inNewTransaction(Function<Parts, T> piece);

    /**
     * Runs one piece that writes nothing in a transaction of its own.
     *
     * @param <T> the type of the result
     * @param piece the piece
     * @return the result of the piece
     */
    default <T> T readInNewTransaction(Function<Parts, T> piece) {
        return inNewTransaction(piece);
    }

    /**
     * Runs a whole run, unless another run for the realm is going on.
     *
     * @param <T> the type of the result
     * @param run the run
     * @return the result of the run
     * @throws FuhitoException when another run is going on
     */
    default <T> T runAlone(Supplier<T> run) {
        return run.get();
    }

    /**
     * Gives the error code of a user whose statement the database stopped, as a request would get it, and logs
     * the stop.
     *
     * @param userId the ID of the user
     * @param error the error of the user, which has no code of its own
     * @return the code, or empty when the database stopped no statement
     */
    default Optional<String> codeOfStopped(UserId userId, RuntimeException error) {
        return Optional.empty();
    }
}
