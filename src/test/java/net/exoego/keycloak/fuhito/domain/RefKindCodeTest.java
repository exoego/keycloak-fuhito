package net.exoego.keycloak.fuhito.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefKindCodeTest {

    @Test
    void aFieldGivesTheCodeOfAKindOnlyInTheFormOfACode() {
        assertEquals(new RefKindCode("SKILL"), RefKindCode.ofField("kind", "SKILL"));
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> RefKindCode.ofField("kind", null)).errorCode());
        for (String text : new String[] {"no spaces", " E-1", "x".repeat(65), "-E1"}) {
            FuhitoException refused = assertThrows(FuhitoException.class,
                    () -> RefKindCode.ofOptionalField("kind", text));
            assertEquals("invalid.code", refused.errorCode(), text);
            assertEquals("kind", refused.messageParams().get("field"));
        }
        assertNull(RefKindCode.ofOptionalField("kind", null));
    }

    @Test
    void aStoredCodeMustAlreadyBeInTheFormOfACode() {
        assertThrows(IllegalArgumentException.class, () -> new RefKindCode("a b"));
        assertEquals("E-1", new RefKindCode("E-1").toString());
        assertEquals("E-1", RefKindCode.textOf(RefKindCode.ofStored("E-1")));
        assertNull(RefKindCode.textOf(RefKindCode.ofStored(null)));
        assertEquals(new RefKindCode("GRADE"), RefKind.GRADE.kindCode());
        assertTrue(RefKind.GRADE.kindCode().isCodeOf(RefKind.GRADE));
        assertFalse(new RefKindCode("grade").isCodeOf(RefKind.GRADE));
        assertEquals("E-1", new FuhitoException(FuhitoException.Reason.CONFLICT, "x",
                java.util.Map.of("kind", new RefKindCode("E-1"))).messageParams().get("kind"));
    }
}
