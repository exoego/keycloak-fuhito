package net.exoego.keycloak.fuhito.domain;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ExternalIdTest {

    private static FuhitoException failureOf(String field, String text) {
        return assertThrows(FuhitoException.class, () -> ExternalId.ofField(field, text));
    }

    @Test
    void anIdHasNoSpacesAroundIt() {
        for (String padded : List.of(" P-1", "P-1 ", "P-1\u3000", "P-1\n")) {
            FuhitoException e = failureOf("parentExternalId", padded);
            assertEquals("invalid.surrounding_space", e.errorCode());
            assertEquals(Map.of("field", "parentExternalId"), e.messageParams());
        }
        assertEquals("P 1", ExternalId.ofField("externalId", "P 1").value());
    }

    @Test
    void anIdFitsItsColumnByCharacters() {
        String fits = "\uD83D\uDE00".repeat(255);
        assertEquals(fits, ExternalId.ofField("externalId", fits).value());
        FuhitoException tooLong = failureOf("successorExternalIds", fits + "x");
        assertEquals("external_id.bad_value", tooLong.errorCode());
        assertEquals("successorExternalIds", tooLong.messageParams().get("field"));
        assertEquals("external_id.bad_value", failureOf("externalId", " ").errorCode());
        assertEquals("invalid.required", failureOf("externalId", null).errorCode());
        assertNull(ExternalId.ofOptionalField("externalId", null));
    }

    @Test
    void anIdOutsideARequestMustAlreadyHaveTheForm() {
        assertThrows(IllegalArgumentException.class, () -> new ExternalId(" P-1"));
        assertThrows(IllegalArgumentException.class, () -> new ExternalId(null));
        assertEquals("P-1", new ExternalId("P-1").toString());
        assertEquals("P-1", ExternalId.textOf(ExternalId.ofStored("P-1")));
        assertNull(ExternalId.textOf(ExternalId.ofStored(null)));
    }
}
