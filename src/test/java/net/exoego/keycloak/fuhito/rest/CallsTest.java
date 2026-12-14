package net.exoego.keycloak.fuhito.rest;

import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CallsTest {

    // What the request context ends the request with.
    private static final class Failed extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final transient Response response;
        private final transient StoppedStatement stopped;

        Failed(Response response, StoppedStatement stopped) {
            this.response = response;
            this.stopped = stopped;
        }

        ErrorRepresentation errorBody() {
            return (ErrorRepresentation) response.getEntity();
        }
    }

    private static final RequestContext CONTEXT = (RequestContext) Proxy.newProxyInstance(
            CallsTest.class.getClassLoader(), new Class<?>[] {RequestContext.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "pathParts" -> List.of();
                case "messageLocale" -> Locale.ENGLISH;
                case "flushChanges" -> null;
                case "failureWith" -> args[0] instanceof StoppedStatement stopped ? new Failed(null, stopped)
                        : new Failed((Response) args[0], null);
                default -> throw new UnsupportedOperationException(method.getName());
            });

    // Hibernate wraps the error of PgJDBC, and JPA wraps that again.
    private static RuntimeException fromDatabase(String message, String state) {
        return new PersistenceException(new RuntimeException("could not execute statement",
                new SQLException(message, state)));
    }

    private static Failed failedWith(RuntimeException error) {
        return failedWith("rule.broken", error);
    }

    private static Failed failedWith(String ruleCode, RuntimeException error) {
        return assertThrows(Failed.class, () -> Calls.runOperation(CONTEXT, ruleCode, () -> {
            throw error;
        }));
    }

    @ParameterizedTest
    @CsvSource({
        "40P01, CONFLICT, write.aborted",
        "55P03, CONFLICT, write.aborted",
        "40001, CONFLICT, write.aborted",
        "57014, SERVICE_UNAVAILABLE, request.timed_out",
    })
    void aStatementThatPostgreSqlStoppedFailsWithItsCode(String state, Response.Status status, String code) {
        Failed failed = failedWith(fromDatabase("ERROR: stopped\n  Detail: why", state));

        assertNull(failed.response);
        assertEquals(new StoppedStatement(status, code, state, "stopped"), failed.stopped);
    }

    @Test
    void aBrokenRuleStillFailsWithTheCodeOfTheRule() {
        Failed failed = failedWith(fromDatabase(
                "ERROR: duplicate key value violates unique constraint \"uk_fuhito_org_unit_code\"", "23505"));

        assertEquals(409, failed.response.getStatus());
        assertEquals("rule.broken", failed.errorBody().error());
        assertEquals(Map.of("constraint", "UK_FUHITO_ORG_UNIT_CODE"), failed.errorBody().params());
    }

    // A foreign key, a unique key, an exclusion constraint, and a column that takes no null.
    @ParameterizedTest
    @ValueSource(strings = {"23503", "23505", "23P01", "23502"})
    void aBrokenRuleWithNoCodeFailsAsAWriteAtTheSameMoment(String state) {
        Failed failed = failedWith(null, fromDatabase("ERROR: broken\n  Detail: Key (value)=(N-1) exists.", state));

        assertNull(failed.response);
        assertEquals(new StoppedStatement(Response.Status.CONFLICT, "write.aborted", state, "broken"), failed.stopped);
    }

    private static Failed codeTaken(String code) {
        RuntimeException broken = fromDatabase("ERROR: conflicting key value violates exclusion constraint "
                + "\"ex_fuhito_org_unit_version_code\"", "23P01");
        return assertThrows(Failed.class, () -> Calls.runOperation(CONTEXT, () -> Calls.codeFree(CONTEXT, code, () -> {
            throw broken;
        })));
    }

    @Test
    void aCodeThatAnotherWriteStoredAtTheSameMomentFailsAsTheCheckDoes() {
        Failed failed = codeTaken("y-hospital");

        assertEquals(409, failed.response.getStatus());
        assertEquals("org_unit.code_taken", failed.errorBody().error());
        assertEquals(Map.of("code", "y-hospital"), failed.errorBody().params());
        assertEquals("write.aborted", codeTaken(null).stopped.code());
    }

    @Test
    void anotherBrokenRuleOfAWriteOfOrgUnitsStaysAsItIs() {
        RuntimeException broken = fromDatabase("ERROR: conflicting key value violates exclusion constraint "
                + "\"ex_fuhito_org_unit_version_period\"", "23P01");

        assertSame(broken, assertThrows(RuntimeException.class, () -> Calls.codeFree(CONTEXT, "a", () -> {
            throw broken;
        })));
        assertEquals("done", Calls.codeFree(CONTEXT, "a", () -> "done"));
    }

    // The check of the version comes first, also when a stopped statement led to the error.
    @Test
    void anotherWriteThatCameFirstStillFailsWithAVersionConflict() {
        Failed failed = failedWith(new OptimisticLockException(fromDatabase("ERROR: deadlock detected", "40P01")));

        assertEquals(409, failed.response.getStatus());
        assertEquals("version.conflict", failed.errorBody().error());
        assertEquals(Map.of(), failed.errorBody().params());
    }

    @ParameterizedTest
    @ValueSource(strings = {"22003", "25P02", "53300", "57P01", "XX000"})
    void anyOtherStateEscapesAsBefore(String state) {
        RuntimeException error = fromDatabase("ERROR: other", state);

        assertSame(error, assertThrows(RuntimeException.class, () -> Calls.runOperation(CONTEXT, "rule.broken", () -> {
            throw error;
        })));
    }
}
