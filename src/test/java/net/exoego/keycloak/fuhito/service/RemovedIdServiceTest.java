package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UserId;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.externalId;
import static net.exoego.keycloak.fuhito.service.TestIds.sourceSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RemovedIdServiceTest {

    private final Map<String, String> removed = new HashMap<>(Map.of("hr P-1", "entry-1", "user-1", "entry-2"));
    private final List<String> asked = new ArrayList<>();
    private final RemovedIdService.Store store = new RemovedIdService.Store() {
        @Override
        public Optional<String> forgetId(SourceSystem source, ExternalId externalId) {
            return Optional.ofNullable(removed.remove(source.value() + " " + externalId.value()));
        }

        @Override
        public Optional<String> forgetUser(UserId userId) {
            return Optional.ofNullable(removed.remove(userId.value()));
        }
    };
    private final RemovedIdService service = new RemovedIdService(store, source -> asked.add(source.value()),
            OrgUnitAccess.ANY);

    private FuhitoException failureOf(String source, String externalId, String userId) {
        return assertThrows(FuhitoException.class,
                () -> service.allowAgain(sourceSystem(source), externalId(externalId), userId));
    }

    @Test
    void anIdIsAllowedAgainOnce() {
        assertEquals("entry-1", service.allowAgain(sourceSystem("hr"), externalId("P-1"), null));

        FuhitoException gone = failureOf("hr", "P-1", null);
        assertEquals("external_id.not_removed", gone.errorCode());
        assertEquals(FuhitoException.Reason.NOT_FOUND, gone.failureReason());
        assertEquals(Map.of("source", "hr", "externalId", "P-1"), gone.messageParams());
        assertEquals(List.of("hr", "hr"), asked);
        assertEquals(Map.of("user-1", "entry-2"), removed);
    }

    @Test
    void aUserIsAllowedAgainOnceAndAsksForNoSystem() {
        assertEquals("entry-2", service.allowAgain(null, null, "user-1"));

        FuhitoException gone = failureOf(null, null, "user-1");
        assertEquals("person.user_not_erased", gone.errorCode());
        assertEquals(FuhitoException.Reason.NOT_FOUND, gone.failureReason());
        assertEquals(Map.of("userId", "user-1"), gone.messageParams());
        assertEquals(List.of(), asked);
        assertEquals(Map.of("hr P-1", "entry-1"), removed);
    }

    @Test
    void aCallerThatMayNotWriteForTheSystemAllowsNothing() {
        RemovedIdService denying = new RemovedIdService(store, source -> {
            throw new IllegalStateException(source.value());
        }, OrgUnitAccess.ANY);

        assertEquals("hr",
                assertThrows(IllegalStateException.class,
                () -> denying.allowAgain(sourceSystem("hr"), externalId("P-1"), null)).getMessage());
        assertEquals(2, removed.size());
    }

    @Test
    void aBadValueAsksForNoSystemAndAllowsNothing() {
        assertEquals("invalid.required", failureOf(null, "P-1", null).errorCode());
        assertEquals("invalid.required", failureOf("hr", null, null).errorCode());
        assertEquals("invalid.blank", failureOf(null, null, " ").errorCode());
        assertEquals("invalid.surrounding_space", failureOf(null, null, " user-1").errorCode());

        assertEquals(List.of(), asked);
        assertEquals(2, removed.size());
    }

    @Test
    void aRequestNamesAnIdOrAUserAndNotBoth() {
        FuhitoException withSource = failureOf("hr", null, "user-1");
        assertEquals("invalid.not_together", withSource.errorCode());
        assertEquals(Map.of("field", "userId", "otherField", "source"), withSource.messageParams());
        assertEquals(Map.of("field", "userId", "otherField", "externalId"),
                failureOf(null, "P-1", "user-1").messageParams());

        assertEquals(List.of(), asked);
        assertEquals(2, removed.size());
    }
}
