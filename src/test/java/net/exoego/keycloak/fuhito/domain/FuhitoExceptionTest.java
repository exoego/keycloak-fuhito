package net.exoego.keycloak.fuhito.domain;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class FuhitoExceptionTest {

    @Test
    void carriesTheReasonTheCodeAndTheValues() {
        FuhitoException notFound = FuhitoException.notFound("x.not_found", Map.of("id", "1"));
        assertEquals(FuhitoException.Reason.NOT_FOUND, notFound.failureReason());
        assertEquals("x.not_found", notFound.errorCode());
        assertEquals(Map.of("id", "1"), notFound.messageParams());
        assertEquals("x.not_found {id=1}", notFound.getMessage());

        assertEquals(FuhitoException.Reason.CONFLICT, FuhitoException.dataConflict("x", Map.of()).failureReason());
        assertEquals(FuhitoException.Reason.INVALID, FuhitoException.invalidValue("x", Map.of()).failureReason());
    }

    @Test
    void namesEveryReasonAndKind() {
        assertEquals(5, FuhitoException.Reason.values().length);
        assertEquals(FuhitoException.Reason.FORBIDDEN, FuhitoException.forbiddenTarget("x", Map.of()).failureReason());
        assertEquals(FuhitoException.Reason.GONE, FuhitoException.goneTarget("x", Map.of()).failureReason());
        assertEquals(List.of("UNIT_TYPE", "JOB_TITLE", "OCCUPATION", "EMPLOYMENT_TYPE", "GRADE", "END_REASON",
                "ASSIGNMENT_KIND", "QUALIFICATION", "LEAVE_REASON", "UNIT_ROLE", "WORK_LOCATION",
                "COST_CENTER", "EXTERNAL_EMPLOYER"), Arrays.stream(RefKind.values()).map(RefKind::name).toList());
    }

    @Test
    void keepsWhatLedToIt() {
        var cause = new IllegalArgumentException("bad");

        FuhitoException e = FuhitoException.invalidValue("invalid.choice", Map.of()).causedBy(cause);

        assertSame(cause, e.getCause());
        assertEquals("invalid.choice", e.errorCode());
    }
}
