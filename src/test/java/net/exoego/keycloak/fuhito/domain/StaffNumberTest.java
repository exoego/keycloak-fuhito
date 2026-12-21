package net.exoego.keycloak.fuhito.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StaffNumberTest {

    @Test
    void aFieldGivesAStaffNumberOnlyInTheFormOfACode() {
        assertEquals(new StaffNumber("E-1001"), StaffNumber.ofField("staffNumber", "E-1001"));
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> StaffNumber.ofField("staffNumber", null)).errorCode());
        for (String text : new String[] {"no spaces", " E-1", "x".repeat(65), "-E1"}) {
            FuhitoException refused = assertThrows(FuhitoException.class,
                    () -> StaffNumber.ofOptionalField("staffNumber", text));
            assertEquals("invalid.code", refused.errorCode(), text);
            assertEquals("staffNumber", refused.messageParams().get("field"));
        }
        assertNull(StaffNumber.ofOptionalField("staffNumber", null));
    }

    @Test
    void aStoredNumberMustAlreadyBeACode() {
        assertThrows(IllegalArgumentException.class, () -> new StaffNumber("a b"));
        assertEquals("E-1", new StaffNumber("E-1").toString());
        assertEquals("E-1", StaffNumber.textOf(StaffNumber.ofStored("E-1")));
        assertNull(StaffNumber.textOf(StaffNumber.ofStored(null)));
        assertEquals("E-1", new FuhitoException(FuhitoException.Reason.CONFLICT, "x",
                java.util.Map.of("staffNumber", new StaffNumber("E-1"))).messageParams().get("staffNumber"));
    }
}
