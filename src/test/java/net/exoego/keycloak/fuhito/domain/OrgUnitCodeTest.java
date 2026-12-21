package net.exoego.keycloak.fuhito.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OrgUnitCodeTest {

    @Test
    void aFieldGivesAOrgUnitCodeOnlyInTheFormOfACode() {
        assertEquals(new OrgUnitCode("SALES-1"), OrgUnitCode.ofField("code", "SALES-1"));
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> OrgUnitCode.ofField("code", null)).errorCode());
        for (String text : new String[] {"no spaces", " E-1", "x".repeat(65), "-E1"}) {
            FuhitoException refused = assertThrows(FuhitoException.class,
                    () -> OrgUnitCode.ofOptionalField("code", text));
            assertEquals("invalid.code", refused.errorCode(), text);
            assertEquals("code", refused.messageParams().get("field"));
        }
        assertNull(OrgUnitCode.ofOptionalField("code", null));
    }

    @Test
    void aStoredCodeMustAlreadyBeInTheFormOfACode() {
        assertThrows(IllegalArgumentException.class, () -> new OrgUnitCode("a b"));
        assertEquals("E-1", new OrgUnitCode("E-1").toString());
        assertEquals("E-1", OrgUnitCode.textOf(OrgUnitCode.ofStored("E-1")));
        assertNull(OrgUnitCode.textOf(OrgUnitCode.ofStored(null)));
        assertEquals("E-1", new FuhitoException(FuhitoException.Reason.CONFLICT, "x",
                java.util.Map.of("code", new OrgUnitCode("E-1"))).messageParams().get("code"));
    }
}
