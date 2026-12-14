package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.QualificationStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QualificationServiceTest {

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private final MemoryQualificationStore store = new MemoryQualificationStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final QualificationService service = new QualificationService(store, externalIds, refItems,
            MemoryPersonStore.linked(Set.of("doctor", "nurse")), Set.of("doctor", "nurse")::contains,
            Clock.fixed(Instant.parse("2026-06-15T03:00:00Z"), ZoneId.of("Asia/Tokyo")));

    @BeforeEach
    void defineKinds() {
        for (String code : List.of("physician-license", "narcotics-license", "specialist")) {
            refItems.insert(new RefItem("kind-" + code, RefKind.QUALIFICATION, code, ItemNames.of(code), 0, Map.of(),
                    true));
        }
    }

    private static QualificationValues of(String userId, String kind, String number, String from, String to) {
        return new QualificationValues(userId, kind, number, from, to, null, null, null);
    }

    private FuhitoException failure(QualificationValues request) {
        return assertThrows(FuhitoException.class, () -> service.add(request));
    }

    @Test
    void listsQualificationsByKindAndDate() {
        refItems.insert(new RefItem("license", RefKind.QUALIFICATION, "license", ItemNames.of("License"), 0, Map.of(),
                true));
        refItems.insert(new RefItem("course", RefKind.QUALIFICATION, "course", ItemNames.of("Course"), 0, Map.of(),
                true));
        service.add(of("doctor", "license", "1", "2010-05-01", null));
        service.add(of("nurse", "license", "2", "2020-05-01", "2025-05-01"));
        service.add(of("nurse", "course", "3", "2021-05-01", null));

        assertEquals(2, service.count("license", null));
        assertEquals(1, service.count("license", "2026-01-01"));
        assertEquals(List.of("course"), service.list(null, "2026-01-01", Page.of(null, null), null).stream()
                .map(QualificationView::kind).filter("course"::equals).toList());
        assertEquals(1, service.list(null, null, Page.of(0, 1), null).size());
        assertEquals("ref_item.unknown", assertThrows(FuhitoException.class, () -> service.count("degree", null))
                .errorCode());
    }

    @Test
    void addsAQualificationWithEveryValue() {
        QualificationView view = service.add(new QualificationValues("doctor", "narcotics-license", "第12345号",
                "2024-04-01", "2027-01-01", Map.of("issuer", "Tokyo"), "Q-1", "hr"));

        Qualification q = view.qualification();
        assertEquals(36, q.id().length());
        assertEquals("doctor", q.userId());
        assertEquals("kind-narcotics-license", q.kindId());
        assertEquals("narcotics-license", view.kind());
        assertEquals("第12345号", q.number());
        assertEquals(new ValidPeriod(LocalDate.of(2024, 4, 1), LocalDate.of(2027, 1, 1)), q.period());
        assertEquals(Map.of("issuer", "Tokyo"), q.attributes());
        assertEquals(Optional.of(q.id()), externalIds.idOf(ExternalId.Kind.QUALIFICATION, "hr", "Q-1"));
        assertEquals("hr", q.source());
        assertEquals(view, service.get(q.id()));
    }

    @Test
    void aUserHoldsManyQualificationsAndTheSameKindTwice() {
        service.add(of("doctor", "physician-license", "123", "2010-05-01", null));
        service.add(of("doctor", "specialist", null, "2018-04-01", "2023-04-01"));
        service.add(of("doctor", "specialist", null, "2023-04-01", "2028-04-01"));
        service.add(of("doctor", "narcotics-license", null, "2027-01-01", null));
        service.add(of("nurse", "specialist", null, "2020-04-01", null));

        // Today is 2026-06-15 in Tokyo.
        assertEquals(List.of("physician-license", "specialist"), kinds(service.ofUser("doctor", null, false)));
        assertEquals(List.of("physician-license", "specialist"), kinds(service.ofUser("doctor", "2020-01-01", false)));
        assertEquals(List.of("physician-license", "specialist", "narcotics-license"),
                kinds(service.ofUser("doctor", "2027-06-01", false)));
        assertEquals(List.of("physician-license", "specialist", "specialist", "narcotics-license"),
                kinds(service.ofUser("doctor", null, true)));
        assertEquals("123", service.ofUser("doctor", null, false).getFirst().qualification().number());
        // The same list is read by person.
        assertEquals(service.ofUser("doctor", "2027-06-01", false), service.ofPerson("doctor", "2027-06-01", false));
        assertEquals(service.ofUser("doctor", null, true), service.ofPerson("doctor", null, true));
        assertEquals(service.ofUser("doctor", null, false), service.ofPerson("doctor", null, false));
    }

    @Test
    void aReadOfEveryQualificationTakesNoDate() {
        for (FuhitoException e : List.of(
                assertThrows(FuhitoException.class, () -> service.ofUser("doctor", "2020-01-01", true)),
                assertThrows(FuhitoException.class, () -> service.ofPerson("doctor", "2020-01-01", true)))) {
            assertEquals("invalid.not_together", e.errorCode());
            assertEquals(Map.of("field", "asOf", "otherField", "all"), e.messageParams());
        }
        assertEquals("invalid.date",
                assertThrows(FuhitoException.class, () -> service.ofPerson("doctor", "2020-02-30", true)).errorCode());
    }

    private static List<String> kinds(List<QualificationView> views) {
        return views.stream().map(QualificationView::kind).toList();
    }

    @Test
    void replacesEverythingButTheUserAndTheSourceAndAddsTheIdOfAnotherSystem() {
        String id = service.add(new QualificationValues("doctor", "specialist", "A-1", "2018-04-01", "2023-04-01",
                Map.of("k", "v"), "Q-1", "hr")).qualification().id();

        QualificationView changed = service.replace(id, new QualificationValues("nurse", "narcotics-license", null,
                "2019-04-01", null, null, "P-7", "payroll"));

        Qualification q = changed.qualification();
        assertEquals("doctor", q.userId());
        assertEquals("narcotics-license", changed.kind());
        assertNull(q.number());
        assertEquals(ValidPeriod.startingAt(LocalDate.of(2019, 4, 1)), q.period());
        assertEquals(Map.of(), q.attributes());
        assertEquals("hr", q.source());
        assertEquals(List.of("hr Q-1", "payroll P-7"), externalIds.ofResource(ExternalId.Kind.QUALIFICATION, id)
                .stream().map(row -> row.source() + " " + row.externalId()).toList());
        assertEquals(changed, service.get(id));
        // Another qualification cannot take an ID that names this one.
        String other = service.add(new QualificationValues("doctor", "specialist", null, "2018-04-01", null, null,
                null, null)).qualification().id();
        assertEquals("external_id.taken", assertThrows(FuhitoException.class, () -> service.replace(other,
                new QualificationValues(null, "specialist", null, "2018-04-01", null, null, "P-7", "payroll")))
                .errorCode());
    }

    @Test
    void aQualificationMayKeepADeactivatedKindButNotTakeANewOne() {
        String id = service.add(of("doctor", "specialist", null, "2018-04-01", null)).qualification().id();
        refItems.updateExisting(new RefItem("kind-specialist", RefKind.QUALIFICATION, "specialist", ItemNames.of("x"),
                0, Map.of(), false));

        assertEquals("specialist", service.replace(id, of(null, "specialist", "N", "2018-04-01", null)).kind());
        assertEquals("ref_item.unknown", failure(of("nurse", "specialist", null, "2020-04-01", null)).errorCode());
        refItems.deleteById("kind-specialist");
        assertNull(service.get(id).kind());
    }

    @Test
    void deletesAQualification() {
        String id = service.add(of("doctor", "specialist", null, "2018-04-01", null)).qualification().id();

        service.delete(id);

        FuhitoException e = assertThrows(FuhitoException.class, () -> service.get(id));
        assertEquals(FuhitoException.Reason.NOT_FOUND, e.failureReason());
        assertEquals("qualification.not_found", e.errorCode());
        assertEquals("qualification.not_found",
                assertThrows(FuhitoException.class, () -> service.delete(id)).errorCode());
        assertEquals("qualification.not_found", assertThrows(FuhitoException.class,
                () -> service.replace(id, of(null, "specialist", null, "2018-04-01", null))).errorCode());
    }

    @Test
    void rejectsBadValues() {
        assertEquals("invalid.required", assertThrows(FuhitoException.class, () -> service.add(null)).errorCode());
        assertEquals("invalid.required", failure(of(null, "specialist", null, "2018-04-01", null)).errorCode());
        assertEquals("invalid.required", failure(of("doctor", null, null, "2018-04-01", null)).errorCode());
        assertEquals("invalid.required", failure(of("doctor", "specialist", null, null, null)).errorCode());
        assertEquals("invalid.period",
                failure(of("doctor", "specialist", null, "2018-04-01", "2018-04-01")).errorCode());
        assertEquals("invalid.name", failure(of("doctor", "specialist", " ", "2018-04-01", null)).errorCode());
        FuhitoException padded = failure(of("doctor", "specialist", "第12345号 ", "2018-04-01", null));
        assertEquals("invalid.surrounding_space", padded.errorCode());
        assertEquals(Map.of("field", "number"), padded.messageParams());
        FuhitoException kind = failure(of("doctor", "nope", null, "2018-04-01", null));
        assertEquals("ref_item.unknown", kind.errorCode());
        assertEquals(Map.of("kind", "QUALIFICATION", "code", "nope"), kind.messageParams());
        FuhitoException user = failure(of("nobody", "specialist", null, "2018-04-01", null));
        assertEquals(FuhitoException.Reason.INVALID, user.failureReason());
        assertEquals("qualification.person_unknown", user.errorCode());
        assertTrue(store.rows.isEmpty());
        String id = service.add(of("doctor", "specialist", null, "2018-04-01", null)).qualification().id();
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.replace(id, null)).errorCode());

        FuhitoException unknownUser = assertThrows(FuhitoException.class,
                () -> service.ofUser("nobody", null, false));
        assertEquals(FuhitoException.Reason.NOT_FOUND, unknownUser.failureReason());
        assertEquals("user.not_found", unknownUser.errorCode());
        assertEquals("invalid.date",
                assertThrows(FuhitoException.class, () -> service.ofUser("doctor", "x", false)).errorCode());
    }

    @Test
    void aWriteAsksForTheSystemThatItUses() {
        List<String> asked = new ArrayList<>();
        QualificationService checking = service.checking(Guards.NONE.with(asked::add));

        String id = checking.add(new QualificationValues("doctor", "specialist", "A-1", "2018-04-01", null, null,
                "Q-1", "hr")).qualification().id();
        checking.add(new QualificationValues("doctor", "narcotics-license", null, "2018-04-01", null, null, null,
                "sheet"));
        checking.add(of("nurse", "specialist", null, "2018-04-01", null));
        // The stored system and the stored ID use no system.
        checking.replace(id, new QualificationValues("doctor", "specialist", "A-2", "2018-04-01", null, null,
                "Q-1", "hr"));
        checking.replace(id, new QualificationValues("doctor", "specialist", "A-3", "2018-04-01", null, null,
                "X-9", "payroll"));

        assertEquals(List.of("hr", "sheet", "payroll"), asked);
    }

    @Test
    void aMaskedPersonTakesNoNumberNoAttributeAndNoIdOfAQualification() {
        String stored = service.add(of("doctor", "specialist", null, "2018-04-01", null)).qualification().id();
        QualificationService guarding = service.checking(
                new MaskedOnly("doctor").with(ExternalId.Kind.QUALIFICATION, stored, "doctor").guards());

        assertEquals("doctor number", MaskedOnly.refused(
                () -> guarding.add(of("doctor", "narcotics-license", "A-1", "2018-04-01", null))));
        assertEquals("doctor attributes", MaskedOnly.refused(() -> guarding.add(new QualificationValues("doctor",
                "narcotics-license", null, "2018-04-01", null, Map.of("issuer", "MHLW"), null, null))));
        assertEquals("doctor externalId", MaskedOnly.refused(() -> guarding.add(new QualificationValues("doctor",
                "narcotics-license", null, "2018-04-01", null, null, "Q-1", "hr"))));
        assertEquals("doctor number", MaskedOnly.refused(
                () -> guarding.replace(stored, of("doctor", "specialist", "A-2", "2018-04-01", null))));
        assertEquals("doctor attributes", MaskedOnly.refused(() -> guarding.replace(stored, new QualificationValues(
                "doctor", "specialist", null, "2018-04-01", null, Map.of("issuer", "MHLW"), null, null))));
        assertEquals("doctor externalId", MaskedOnly.refused(() -> guarding.replace(stored, new QualificationValues(
                "doctor", "specialist", null, "2018-04-01", null, null, "Q-2", "hr"))));

        // A write that gives none of them passes, and so does a write of another person.
        guarding.add(of("doctor", "narcotics-license", null, "2018-04-01", null));
        guarding.replace(stored, of("doctor", "specialist", null, "2019-04-01", null));
        guarding.add(new QualificationValues("nurse", "specialist", "N-1", "2018-04-01", null,
                Map.of("issuer", "JNA"), "Q-3", "hr"));
        assertEquals(1, store.findByPerson("nurse").size());
    }
}
