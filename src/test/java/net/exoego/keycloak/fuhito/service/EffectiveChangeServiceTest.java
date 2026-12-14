package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import net.exoego.keycloak.fuhito.domain.EffectiveChange;
import net.exoego.keycloak.fuhito.domain.EffectiveChange.DatedResource;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.store.EffectiveChangeStore;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EffectiveChangeServiceTest {

    // 2026-04-01 in Tokyo, and still 2026-03-31 in UTC.
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-03-31T16:00:00Z"), ZoneId.of("Asia/Tokyo"));

    private final List<String> asked = new ArrayList<>();
    private final EffectiveChange found = new EffectiveChange(LocalDate.of(2026, 4, 1), DatedResource.ASSIGNMENT, "a1");
    private final EffectiveChangeService service = new EffectiveChangeService(new EffectiveChangeStore() {
        @Override
        public List<EffectiveChange> listPage(LocalDate from, LocalDate to, int first, int max) {
            asked.add(from + " " + to + " " + first + " " + max);
            return List.of(found);
        }

        @Override
        public long countMatching(LocalDate from, LocalDate to) {
            asked.add(from + " " + to);
            return 1;
        }
    }, CLOCK);

    @Test
    void asksForTodayOfTheRealmWhenTheRequestNamesNoDate() {
        assertEquals(List.of(found), service.listChanges(null, null, Page.ofRequest(null, null)));

        assertEquals(List.of("2026-04-01 2026-04-02 0 100"), asked);
    }

    @Test
    void asksForTheRangeAndThePageOfTheRequest() {
        service.listChanges("2026-04-01", "2026-05-01", Page.ofRequest(20, 10));
        service.listChanges("2026-06-30", null, Page.ofRequest(null, null));

        assertEquals(List.of("2026-04-01 2026-05-01 20 10", "2026-06-30 2026-07-01 0 100"), asked);
    }

    @Test
    void countsTheSameRangeAsTheList() {
        assertEquals(1, service.countChanges(null, null));
        assertEquals(1, service.countChanges("2026-04-01", "2026-05-01"));

        assertEquals(List.of("2026-04-01 2026-04-02", "2026-04-01 2026-05-01"), asked);
        assertEquals("invalid.period",
                assertThrows(FuhitoException.class, () -> service.countChanges("2026-04-01", "2026-04-01"))
                        .errorCode());
    }

    @Test
    void rejectsABadDateAndAnEmptyRange() {
        assertEquals("invalid.date",
                assertThrows(FuhitoException.class, () -> service.listChanges("x", null, Page.ofRequest(null, null)))
                        .errorCode());
        assertEquals("invalid.date",
                assertThrows(FuhitoException.class, () -> service.listChanges(null, "x", Page.ofRequest(null, null)))
                        .errorCode());
        assertEquals("invalid.period", assertThrows(FuhitoException.class,
                () -> service.listChanges("2026-04-01", "2026-04-01", Page.ofRequest(null, null))).errorCode());
        assertEquals(List.of(), asked);
    }
}
