package net.exoego.keycloak.fuhito.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HierarchyCodeTest {

    @Test
    void aFieldGivesAHierarchyCodeOnlyInTheFormOfACode() {
        assertEquals(new HierarchyCode("matrix"), HierarchyCode.ofField("hierarchy", "matrix"));
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> HierarchyCode.ofField("hierarchy", null)).errorCode());
        for (String text : new String[] {"no spaces", " E-1", "x".repeat(65), "-E1"}) {
            FuhitoException refused = assertThrows(FuhitoException.class,
                    () -> HierarchyCode.ofOptionalField("hierarchy", text));
            assertEquals("invalid.code", refused.errorCode(), text);
            assertEquals("hierarchy", refused.messageParams().get("field"));
        }
        assertNull(HierarchyCode.ofOptionalField("hierarchy", null));
    }

    @Test
    void aStoredCodeMustAlreadyBeInTheFormOfACode() {
        assertThrows(IllegalArgumentException.class, () -> new HierarchyCode("a b"));
        assertEquals("E-1", new HierarchyCode("E-1").toString());
        assertEquals("E-1", HierarchyCode.textOf(HierarchyCode.ofStored("E-1")));
        assertNull(HierarchyCode.textOf(HierarchyCode.ofStored(null)));
        assertEquals("default", HierarchyCode.DEFAULT.value());
        assertEquals("E-1", new FuhitoException(FuhitoException.Reason.CONFLICT, "x",
                java.util.Map.of("hierarchy", new HierarchyCode("E-1"))).messageParams().get("hierarchy"));
    }
}
