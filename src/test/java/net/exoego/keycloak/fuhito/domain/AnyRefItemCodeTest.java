package net.exoego.keycloak.fuhito.domain;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AnyRefItemCodeTest {

    @Test
    void aFieldGivesTheCodeOfAnItemOnlyInTheFormOfACode() {
        assertEquals(new AnyRefItemCode("nurse"), AnyRefItemCode.ofField("code", "nurse"));
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> AnyRefItemCode.ofField("code", null)).errorCode());
        for (String text : new String[] {"no spaces", " E-1", "x".repeat(65), "-E1"}) {
            FuhitoException refused = assertThrows(FuhitoException.class,
                    () -> AnyRefItemCode.ofOptionalField("code", text));
            assertEquals("invalid.code", refused.errorCode(), text);
            assertEquals("code", refused.messageParams().get("field"));
        }
        assertNull(AnyRefItemCode.ofOptionalField("code", null));
    }

    @Test
    void aStoredCodeMustAlreadyBeInTheFormOfACode() {
        assertThrows(IllegalArgumentException.class, () -> new AnyRefItemCode("a b"));
        assertEquals("E-1", new AnyRefItemCode("E-1").toString());
        assertEquals("E-1", AnyRefItemCode.textOf(AnyRefItemCode.ofStored("E-1")));
        assertNull(AnyRefItemCode.textOf(AnyRefItemCode.ofStored(null)));
        assertEquals("E-1", new FuhitoException(FuhitoException.Reason.CONFLICT, "x",
                java.util.Map.of("code", new AnyRefItemCode("E-1"))).messageParams().get("code"));
    }

    @Test
    void anAttributeValueNamesAnItemOnlyAsATextInTheFormOfACode() {
        assertEquals(Optional.of(new AnyRefItemCode("E-1")), AnyRefItemCode.inAttributeValue("E-1"));
        assertEquals(Optional.empty(), AnyRefItemCode.inAttributeValue("a b"));
        assertEquals(Optional.empty(), AnyRefItemCode.inAttributeValue(1));
    }
}
