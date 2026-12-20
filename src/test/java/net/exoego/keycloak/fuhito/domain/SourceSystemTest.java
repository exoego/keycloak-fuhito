package net.exoego.keycloak.fuhito.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SourceSystemTest {

    private static FuhitoException failureOf(String text) {
        return assertThrows(FuhitoException.class, () -> SourceSystem.ofField("source", text));
    }

    @Test
    void aFieldGivesASystemOnlyAsACode() {
        assertEquals(new SourceSystem("hr"), SourceSystem.ofField("source", "hr"));
        assertEquals("invalid.required", failureOf(null).errorCode());
        for (String text : new String[] {"a b", " hr", "x".repeat(65), "-hr"}) {
            FuhitoException refused = failureOf(text);
            assertEquals("invalid.code", refused.errorCode(), text);
            assertEquals("source", refused.messageParams().get("field"));
        }
        assertNull(SourceSystem.ofOptionalField("source", null));
        assertEquals("invalid.code",
                assertThrows(FuhitoException.class, () -> SourceSystem.ofOptionalField("source", "a b")).errorCode());
    }

    @Test
    void codeOutsideARequestMustAlreadyBeACode() {
        assertThrows(IllegalArgumentException.class, () -> new SourceSystem("a b"));
        assertThrows(IllegalArgumentException.class, () -> new SourceSystem(null));
        assertEquals("hr", new SourceSystem("hr").toString());
        assertEquals("hr", SourceSystem.textOf(SourceSystem.ofStored("hr")));
        assertNull(SourceSystem.textOf(SourceSystem.ofStored(null)));
    }
}
