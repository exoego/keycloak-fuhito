package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RemovedIdServiceTest {

    private final Map<String, String> removed = new HashMap<>(Map.of("hr P-1", "entry-1"));
    private final List<String> asked = new ArrayList<>();
    private final RemovedIdService service = new RemovedIdService(
            (source, externalId) -> Optional.ofNullable(removed.remove(source + " " + externalId)), asked::add);

    private FuhitoException failure(String source, String externalId) {
        return assertThrows(FuhitoException.class, () -> service.allow(source, externalId));
    }

    @Test
    void anIdIsAllowedAgainOnce() {
        assertEquals("entry-1", service.allow("hr", "P-1"));

        FuhitoException gone = failure("hr", "P-1");
        assertEquals("external_id.not_removed", gone.code());
        assertEquals(FuhitoException.Reason.NOT_FOUND, gone.reason());
        assertEquals(Map.of("source", "hr", "externalId", "P-1"), gone.params());
        assertEquals(List.of("hr", "hr"), asked);
    }

    @Test
    void aCallerThatMayNotWriteForTheSystemAllowsNothing() {
        RemovedIdService denying = new RemovedIdService(
                (source, externalId) -> Optional.ofNullable(removed.remove(source + " " + externalId)), source -> {
                    throw new IllegalStateException(source);
                });

        assertEquals("hr", assertThrows(IllegalStateException.class, () -> denying.allow("hr", "P-1")).getMessage());
        assertEquals(Map.of("hr P-1", "entry-1"), removed);
    }

    @Test
    void aBadValueAsksForNoSystemAndAllowsNothing() {
        assertEquals("invalid.required", failure(null, "P-1").code());
        assertEquals("invalid.code", failure("no such system", "P-1").code());
        assertEquals("invalid.required", failure("hr", null).code());
        assertEquals("external_id.bad_value", failure("hr", " ").code());
        assertEquals("invalid.surrounding_space", failure("hr", " P-1 ").code());

        assertEquals(List.of(), asked);
        assertEquals(Map.of("hr P-1", "entry-1"), removed);
    }
}
