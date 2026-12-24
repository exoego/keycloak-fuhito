package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.store.UserDataMasker;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UserMaskingServiceTest {

    private static final PersonId LEFT = personId("left");
    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    // Today is 2026-06-15 in Tokyo.
    private Clock clock = Clock.fixed(Instant.parse("2026-06-15T03:00:00.123456Z"), ZoneId.of("Asia/Tokyo"));
    private final Map<PersonId, Instant> marks = new HashMap<>();
    private final List<String> calls = new ArrayList<>();
    private final UserDataMasker masker = new UserDataMasker() {
        @Override
        public Optional<Instant> maskedAt(PersonId personId) {
            return Optional.ofNullable(marks.get(personId));
        }

        @Override
        public void maskPerson(PersonId personId, Instant now) {
            calls.add(TestIds.personName(personId.value()) + " " + now);
            marks.putIfAbsent(personId, now);
        }

        @Override
        public boolean unmaskPerson(PersonId personId) {
            return marks.remove(personId) != null;
        }
    };
    private final MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
    private final EmploymentService periodsOfService = new EmploymentService(
            new EmploymentStores(periodOfServiceStore, externalIds, new MemoryAssignmentStore(),
                    new MemoryRefItemStore(), MemoryPersonStore.anyUser(), new MemoryReportingLineStore(),
                    new MemoryUnitRoleStore()),
            new AnyEmployer());
    private UserMaskingService newService() {
        return new UserMaskingService(masker, periodOfServiceStore, clock, clock);
    }

    private void employUser(String userId, LocalDate from, LocalDate to) {
        periodsOfService.startPeriodOfService(new NewPeriodOfService(personId(userId), from, to, null, null, null, null,
                null, null, null, null));
    }

    @Test
    void masksAUserWhoLeftAndKeepsTheFirstTime() {
        employUser("left", LocalDate.parse("2020-04-01"), LocalDate.parse("2024-04-01"));
        employUser("left", LocalDate.parse("2025-04-01"), LocalDate.parse("2026-06-15"));

        Instant first = newService().maskPerson(LEFT);

        assertEquals(Instant.parse("2026-06-15T03:00:00.123Z"), first);
        assertEquals(Optional.of(first), newService().maskedAt(LEFT));
        assertEquals(Optional.empty(), newService().maskedAt(personId("other")));

        clock = Clock.offset(clock, Duration.ofDays(30));
        assertEquals(first, newService().maskPerson(LEFT));
        assertEquals(List.of("left " + first, "left " + first), calls);
    }

    @Test
    void aUserWithNoPeriodOfServiceCanBeMasked() {
        assertEquals(Instant.parse("2026-06-15T03:00:00.123Z"), newService().maskPerson(personId("still-here")));
    }

    @Test
    void rejectsAUserWhoIsStillEmployedOrWillBe() {
        employUser("open", LocalDate.parse("2020-04-01"), null);
        employUser("ends-tomorrow", LocalDate.parse("2020-04-01"), LocalDate.parse("2026-06-16"));
        employUser("future", LocalDate.parse("2027-04-01"), null);

        for (String userId : List.of("open", "ends-tomorrow", "future")) {
            FuhitoException e = assertThrows(FuhitoException.class, () -> newService().maskPerson(personId(userId)));
            assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
            assertEquals("person.still_employed", e.errorCode());
            assertEquals(Map.of("id", personId(userId).value()), e.messageParams());
        }
        assertEquals(List.of(), calls);
    }

    @Test
    void aMaskIsTakenAwayOnceAndAPersonWithNoneFails() {
        employUser("left", LocalDate.parse("2020-04-01"), LocalDate.parse("2024-04-01"));
        newService().maskPerson(LEFT);

        newService().unmaskPerson(LEFT);

        assertEquals(Optional.empty(), newService().maskedAt(LEFT));
        FuhitoException none = assertThrows(FuhitoException.class, () -> newService().unmaskPerson(LEFT));
        assertEquals("person.not_masked", none.errorCode());
        assertEquals(FuhitoException.Reason.NOT_FOUND, none.failureReason());
        assertEquals(Map.of("id", LEFT.value()), none.messageParams());
    }
}
