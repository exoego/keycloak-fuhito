package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.store.UserDataMasker;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UserMaskingServiceTest {

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    // Today is 2026-06-15 in Tokyo.
    private Clock clock = Clock.fixed(Instant.parse("2026-06-15T03:00:00.123456Z"), ZoneId.of("Asia/Tokyo"));
    private final Map<String, Instant> marks = new HashMap<>();
    private final List<String> calls = new ArrayList<>();
    private final UserDataMasker masker = new UserDataMasker() {
        @Override
        public Optional<Instant> maskedAt(String userId) {
            return Optional.ofNullable(marks.get(userId));
        }

        @Override
        public void maskPerson(String userId, Instant now) {
            calls.add(userId + " " + now);
            marks.putIfAbsent(userId, now);
        }

        @Override
        public boolean unmaskPerson(String userId) {
            return marks.remove(userId) != null;
        }
    };
    private final MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
    private final EmploymentService periodsOfService = new EmploymentService(periodOfServiceStore, externalIds,
            new MemoryAssignmentStore(),
            new MemoryRefItemStore(), MemoryPersonStore.anyUser(), new MemoryReportingLineStore(), new MemoryUnitRoleStore(), new AnyEmployer());
    private UserMaskingService service() {
        return new UserMaskingService(masker, periodOfServiceStore, clock, clock);
    }

    private void employ(String userId, String from, String to) {
        periodsOfService.start(new NewPeriodOfService(userId, from, to, null, null, null, null, null, null, null,
                null));
    }

    @Test
    void masksAUserWhoLeftAndKeepsTheFirstTime() {
        employ("left", "2020-04-01", "2024-04-01");
        employ("left", "2025-04-01", "2026-06-15");

        Instant first = service().mask("left");

        assertEquals(Instant.parse("2026-06-15T03:00:00.123Z"), first);
        assertEquals(Optional.of(first), service().maskedAt("left"));
        assertEquals(Optional.empty(), service().maskedAt("other"));

        clock = Clock.offset(clock, Duration.ofDays(30));
        assertEquals(first, service().mask("left"));
        assertEquals(List.of("left " + first, "left " + first), calls);
    }

    @Test
    void aUserWithNoPeriodOfServiceCanBeMasked() {
        assertEquals(Instant.parse("2026-06-15T03:00:00.123Z"), service().mask("still-here"));
    }

    @Test
    void rejectsAUserWhoIsStillEmployedOrWillBe() {
        employ("open", "2020-04-01", null);
        employ("ends-tomorrow", "2020-04-01", "2026-06-16");
        employ("future", "2027-04-01", null);

        for (String userId : List.of("open", "ends-tomorrow", "future")) {
            FuhitoException e = assertThrows(FuhitoException.class, () -> service().mask(userId));
            assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
            assertEquals("person.still_employed", e.errorCode());
            assertEquals(Map.of("id", userId), e.messageParams());
        }
        assertEquals(List.of(), calls);
    }

    @Test
    void aMaskIsTakenAwayOnceAndAPersonWithNoneFails() {
        employ("left", "2020-04-01", "2024-04-01");
        service().mask("left");

        service().unmask("left");

        assertEquals(Optional.empty(), service().maskedAt("left"));
        FuhitoException none = assertThrows(FuhitoException.class, () -> service().unmask("left"));
        assertEquals("person.not_masked", none.errorCode());
        assertEquals(FuhitoException.Reason.NOT_FOUND, none.failureReason());
        assertEquals(Map.of("id", "left"), none.messageParams());
    }
}
