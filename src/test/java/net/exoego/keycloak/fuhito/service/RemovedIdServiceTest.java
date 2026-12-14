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

    private final Map<String, String> removed = new HashMap<>(Map.of("hr P-1", "entry-1", "user-1", "entry-2"));
    private final List<String> asked = new ArrayList<>();
    private final RemovedIdService.Store store = new RemovedIdService.Store() {
        @Override
        public Optional<String> forget(String source, String externalId) {
            return Optional.ofNullable(removed.remove(source + " " + externalId));
        }

        @Override
        public Optional<String> forgetUser(String userId) {
            return Optional.ofNullable(removed.remove(userId));
        }
    };
    private final RemovedIdService service = new RemovedIdService(store, asked::add);

    private FuhitoException failure(String source, String externalId, String userId) {
        return assertThrows(FuhitoException.class, () -> service.allow(source, externalId, userId));
    }

    @Test
    void anIdIsAllowedAgainOnce() {
        assertEquals("entry-1", service.allow("hr", "P-1", null));

        FuhitoException gone = failure("hr", "P-1", null);
        assertEquals("external_id.not_removed", gone.errorCode());
        assertEquals(FuhitoException.Reason.NOT_FOUND, gone.failureReason());
        assertEquals(Map.of("source", "hr", "externalId", "P-1"), gone.messageParams());
        assertEquals(List.of("hr", "hr"), asked);
        assertEquals(Map.of("user-1", "entry-2"), removed);
    }

    @Test
    void aUserIsAllowedAgainOnceAndAsksForNoSystem() {
        assertEquals("entry-2", service.allow(null, null, "user-1"));

        FuhitoException gone = failure(null, null, "user-1");
        assertEquals("person.user_not_erased", gone.errorCode());
        assertEquals(FuhitoException.Reason.NOT_FOUND, gone.failureReason());
        assertEquals(Map.of("userId", "user-1"), gone.messageParams());
        assertEquals(List.of(), asked);
        assertEquals(Map.of("hr P-1", "entry-1"), removed);
    }

    @Test
    void aCallerThatMayNotWriteForTheSystemAllowsNothing() {
        RemovedIdService denying = new RemovedIdService(store, source -> {
            throw new IllegalStateException(source);
        });

        assertEquals("hr",
                assertThrows(IllegalStateException.class, () -> denying.allow("hr", "P-1", null)).getMessage());
        assertEquals(2, removed.size());
    }

    @Test
    void aBadValueAsksForNoSystemAndAllowsNothing() {
        assertEquals("invalid.required", failure(null, "P-1", null).errorCode());
        assertEquals("invalid.code", failure("no such system", "P-1", null).errorCode());
        assertEquals("invalid.required", failure("hr", null, null).errorCode());
        assertEquals("external_id.bad_value", failure("hr", " ", null).errorCode());
        assertEquals("invalid.surrounding_space", failure("hr", " P-1 ", null).errorCode());
        assertEquals("invalid.blank", failure(null, null, " ").errorCode());
        assertEquals("invalid.surrounding_space", failure(null, null, " user-1").errorCode());

        assertEquals(List.of(), asked);
        assertEquals(2, removed.size());
    }

    @Test
    void aRequestNamesAnIdOrAUserAndNotBoth() {
        FuhitoException withSource = failure("hr", null, "user-1");
        assertEquals("invalid.not_together", withSource.errorCode());
        assertEquals(Map.of("field", "userId", "otherField", "source"), withSource.messageParams());
        assertEquals(Map.of("field", "userId", "otherField", "externalId"),
                failure(null, "P-1", "user-1").messageParams());

        assertEquals(List.of(), asked);
        assertEquals(2, removed.size());
    }
}
