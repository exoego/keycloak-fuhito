package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTermsId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemPeriodId;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.idNamed;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.uuidOf;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RestoreKeysTest {

    private static RealmExport termsExport(LocalDate... periods) {
        List<RealmExport.Terms> terms = new ArrayList<>();
        for (int i = 0; i < periods.length; i += 2) {
            terms.add(new RealmExport.Terms(idNamed("t-" + i, PeriodOfServiceTermsId::new), periods[i], periods[i + 1],
                    null, null, "ACTIVE", null, null, null, Map.of()));
        }
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, null,
                List.of(new RealmExport.PeriodOfServiceRow(idNamed("e-1", PeriodOfServiceId::new), 1L,
                        idNamed("e-1", EmploymentId::new), idNamed("p-1", PersonId::new),
                        idNamed("u-1", OrgUnitId::new), null, LocalDate.parse("2020-04-01"), null, null, null, null,
                        null, terms)),
                null, null, null, null, null, null, null);
    }

    private static RealmExport namesExport(LocalDate firstTo, LocalDate secondFrom) {
        return new RealmExport(RealmExport.FORMAT, null,
                List.of(new RealmExport.Item(idNamed("i-1", RefItemId::new), 1L, "JOB_TITLE", "chief", 0, Map.of(),
                true, false, null,
                List.of(new RealmExport.ItemNames(idNamed("n-1", RefItemPeriodId::new), null, firstTo, "ja", Map.of()),
                new RealmExport.ItemNames(idNamed("n-2", RefItemPeriodId::new), secondFrom, null, "ja", Map.of())))),
                null, null, null, null, null, null, null, null, null, null, null, null);
    }

    private static RealmExport ordersExport(String first, String second) {
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, null, null, null, null, null, null,
                null, List.of(newOrder("o-1", first), newOrder("o-2", second)), null);
    }

    private static RealmExport.Order newOrder(String id, String number) {
        return new RealmExport.Order(idNamed(id, ChangeOrderId::new), 1L, number, null, "X", null, null,
                LocalDate.parse("2024-04-01"), null, null, null, null, "2024-03-01T00:00:00Z", null, null);
    }

    private static void assertError(String code, RealmExport document, String list, String id, String field,
            String other) {
        FuhitoException e = assertThrows(FuhitoException.class, () -> RestoreKeys.checkDocument(document));
        assertEquals(code, e.errorCode());
        assertEquals(Map.of("list", list, "id", uuidOf(id), "field", field, "other", uuidOf(other)), e.messageParams());
    }

    @Test
    void aRowThatEndsWhenTheNextStartsDoesNotOverlapIt() {
        assertDoesNotThrow(() -> RestoreKeys.checkDocument(termsExport(LocalDate.parse("2020-04-01"),
                LocalDate.parse("2021-04-01"), LocalDate.parse("2021-04-01"),
                null)));
        assertError("restore.overlap", termsExport(LocalDate.parse("2020-04-01"), LocalDate.parse("2021-04-02"),
                LocalDate.parse("2021-04-01"), null), "period-of-service-terms",
                "t-2", "validFrom", "t-0");
    }

    @Test
    void theRowThatStartsLaterIsTheOneThatFails() {
        assertError("restore.overlap", termsExport(LocalDate.parse("2021-04-01"), null, LocalDate.parse("2020-04-01"),
                LocalDate.parse("2022-04-01")), "period-of-service-terms",
                "t-0", "validFrom", "t-2");
        assertError("restore.overlap", termsExport(LocalDate.parse("2020-04-01"), null, LocalDate.parse("2020-04-01"),
                null), "period-of-service-terms", "t-2",
                "validFrom", "t-0");
    }

    @Test
    void namesWithNoStartHoldFromTheStart() {
        assertDoesNotThrow(() -> RestoreKeys.checkDocument(namesExport(LocalDate.parse("2021-04-01"),
                LocalDate.parse("2021-04-01"))));
        assertError("restore.overlap", namesExport(LocalDate.parse("2021-04-01"), LocalDate.parse("1900-01-01")),
                "ref-item-names", "n-2", "validFrom",
                "n-1");
    }

    @Test
    void aMissingKeyIsNoKey() {
        assertDoesNotThrow(() -> RestoreKeys.checkDocument(ordersExport(null, null)));
        assertError("restore.duplicate", ordersExport("N-1", "N-1"), "change-orders", "o-2", "number", "o-1");
    }
}
