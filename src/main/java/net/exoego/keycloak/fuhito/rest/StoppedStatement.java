package net.exoego.keycloak.fuhito.rest;

import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import jakarta.ws.rs.core.Response;

/**
 * A statement of a request that PostgreSQL stopped. The same request can succeed when it is sent again later.
 *
 * <p>A statement that lost a deadlock, that waited for a lock past {@code lock_timeout}, or that could not be
 * serialized fails with 409 and {@code write.aborted}. So does a statement that broke a rule of the database, such as
 * a unique key. A write checks such a rule first, so it breaks one only together with another write.
 *
 * <p>A statement that ran past {@code statement_timeout}, also while it waited for a lock, or that an administrator
 * stopped, fails with 503 and {@code request.timed_out}.
 *
 * @param status the status of the response
 * @param code the error code
 * @param sqlState the SQL state of PostgreSQL
 * @param message the first line of the message of PostgreSQL, without its severity. The next lines can have values of
 *        a row.
 */
public record StoppedStatement(Response.Status status, String code, String sqlState, String message) {

    /**
     * The class of the SQL states of a broken rule of the database.
     */
    static final String BROKEN_RULE = "23";

    private static final Set<String> ABORTED = Set.of("40P01", "55P03", "40001");

    /**
     * Finds the statement that PostgreSQL stopped, in the causes of an error.
     *
     * @param error the error of the request
     * @return the stopped statement, or empty when PostgreSQL stopped none
     */
    public static Optional<StoppedStatement> findInCauses(Throwable error) {
        // Hibernate turns each state into another exception, so only the state tells them apart.
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                String state = sql.getSQLState();
                if (state.equals("57014")) {
                    return Optional.of(new StoppedStatement(Response.Status.SERVICE_UNAVAILABLE, "request.timed_out",
                            state, messageOf(sql)));
                }
                if (ABORTED.contains(state) || state.startsWith(BROKEN_RULE)) {
                    return Optional.of(new StoppedStatement(Response.Status.CONFLICT, "write.aborted", state,
                            messageOf(sql)));
                }
            }
        }
        return Optional.empty();
    }

    // PgJDBC starts the text with the severity, as in "ERROR: deadlock detected", and puts the details on more lines.
    // A batch has the error of PostgreSQL in the next exception.
    private static String messageOf(SQLException sql) {
        String text = String.valueOf(Objects.requireNonNullElse(sql.getNextException(), sql).getMessage());
        String line = text.lines().findFirst().orElse("");
        int severity = line.indexOf(": ");
        return (severity < 0 ? line : line.substring(severity + 2)).strip();
    }
}
