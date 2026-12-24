package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.externalId;
import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static net.exoego.keycloak.fuhito.service.TestIds.sourceSystem;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QualificationServiceTest {

    private static final PersonId DOCTOR = personId("doctor");
    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private final MemoryQualificationStore store = new MemoryQualificationStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final QualificationService service = new QualificationService(
            new QualificationStores(store, externalIds, refItems,
                    MemoryPersonStore.linkedTo(Set.of("doctor", "nurse"))),
            Set.of(userId("doctor"), userId("nurse"))::contains,
            Clock.fixed(Instant.parse("2026-06-15T03:00:00Z"), ZoneId.of("Asia/Tokyo")));

    @BeforeEach
    void defineKinds() {
        for (String code : List.of("physician-license", "narcotics-license", "specialist")) {
            refItems.insertItem(RefItem
                    .ofKind(itemId("kind-" + code), RefKind.QUALIFICATION, TestIds.anyRefItemCode(code),
                            ItemNames.localizedEnglish(code)));
        }
    }

    private static QualificationValues valuesOf(String userId, String kind, String number, LocalDate from,
            LocalDate to) {
        return new QualificationValues(personId(userId), TestCodes.qualificationKindCode(kind), number, from, to, null,
                null, null);
    }

    private FuhitoException failureOf(QualificationValues request) {
        return assertThrows(FuhitoException.class, () -> service.addQualification(request));
    }

    @Test
    void listsQualificationsByKindAndDate() {
        refItems.insertItem(RefItem
                .ofKind(itemId("license"), RefKind.QUALIFICATION, TestIds.anyRefItemCode("license"),
                        ItemNames.localizedEnglish("License")));
        refItems.insertItem(RefItem
                .ofKind(itemId("course"), RefKind.QUALIFICATION, TestIds.anyRefItemCode("course"),
                        ItemNames.localizedEnglish("Course")));
        service.addQualification(valuesOf("doctor", "license", "1", LocalDate.parse("2010-05-01"), null));
        service.addQualification(valuesOf("nurse", "license", "2", LocalDate.parse("2020-05-01"),
                LocalDate.parse("2025-05-01")));
        service.addQualification(valuesOf("nurse", "course", "3", LocalDate.parse("2021-05-01"), null));

        assertEquals(2, service.countQualifications(TestCodes.qualificationKindCode("license"), null));
        assertEquals(1,
                service.countQualifications(TestCodes.qualificationKindCode("license"), LocalDate.parse("2026-01-01")));
        assertEquals(List.of("course"),
                service.listQualifications(null, LocalDate.parse("2026-01-01"), Page.ofRequest(null, null),
                null).stream()
                .map(QualificationView::kind).map(RefItemCode::textOf).filter("course"::equals).toList());
        assertEquals(1, service.listQualifications(null, null, Page.ofRequest(0, 1), null).size());
        assertEquals("ref_item.unknown",
                assertThrows(FuhitoException.class,
                () -> service.countQualifications(TestCodes.qualificationKindCode("degree"), null))
                .errorCode());
    }

    @Test
    void addsAQualificationWithEveryValue() {
        QualificationView view = service.addQualification(new QualificationValues(DOCTOR,
                TestCodes.qualificationKindCode("narcotics-license"), "第12345号", LocalDate.parse("2024-04-01"),
                LocalDate.parse("2027-01-01"), Map.of("issuer", "Tokyo"), externalId("Q-1"), sourceSystem("hr")));

        Qualification q = view.qualification();
        assertEquals(36, q.id().value().length());
        assertEquals(userId("doctor"), q.userId());
        assertEquals(itemId("kind-narcotics-license"), q.kindId());
        assertEquals(TestCodes.qualificationKindCode("narcotics-license"), view.kind());
        assertEquals("第12345号", q.number());
        assertEquals(new ValidPeriod(LocalDate.of(2024, 4, 1), LocalDate.of(2027, 1, 1)), q.period());
        assertEquals(Map.of("issuer", "Tokyo"), q.attributes());
        assertEquals(Optional.of(q.id().value()),
                externalIds.idOf(ExternalIdRow.ResourceKind.QUALIFICATION, "hr", "Q-1"));
        assertEquals(sourceSystem("hr"), q.source());
        assertEquals(view, service.getQualification(q.id()));
    }

    @Test
    void aUserHoldsManyQualificationsAndTheSameKindTwice() {
        service.addQualification(valuesOf("doctor", "physician-license", "123", LocalDate.parse("2010-05-01"), null));
        service.addQualification(valuesOf("doctor", "specialist", null, LocalDate.parse("2018-04-01"),
                LocalDate.parse("2023-04-01")));
        service.addQualification(valuesOf("doctor", "specialist", null, LocalDate.parse("2023-04-01"),
                LocalDate.parse("2028-04-01")));
        service.addQualification(valuesOf("doctor", "narcotics-license", null, LocalDate.parse("2027-01-01"), null));
        service.addQualification(valuesOf("nurse", "specialist", null, LocalDate.parse("2020-04-01"), null));

        // Today is 2026-06-15 in Tokyo.
        assertEquals(List.of("physician-license", "specialist"),
                kindsOf(service.ofUser(userId("doctor"), null, false)));
        assertEquals(List.of("physician-license", "specialist"),
                kindsOf(service.ofUser(userId("doctor"), LocalDate.parse("2020-01-01"), false)));
        assertEquals(List.of("physician-license", "specialist", "narcotics-license"),
                kindsOf(service.ofUser(userId("doctor"), LocalDate.parse("2027-06-01"), false)));
        assertEquals(List.of("physician-license", "specialist", "specialist", "narcotics-license"),
                kindsOf(service.ofUser(userId("doctor"), null, true)));
        assertEquals("123", service.ofUser(userId("doctor"), null, false).getFirst().qualification().number());
        // The same list is read by person.
        assertEquals(service.ofUser(userId("doctor"), LocalDate.parse("2027-06-01"), false), service.ofPerson(DOCTOR,
                LocalDate.parse("2027-06-01"), false));
        assertEquals(service.ofUser(userId("doctor"), null, true), service.ofPerson(DOCTOR, null, true));
        assertEquals(service.ofUser(userId("doctor"), null, false), service.ofPerson(DOCTOR, null, false));
    }

    @Test
    void aReadOfEveryQualificationTakesNoDate() {
        for (FuhitoException e : List.of(
                assertThrows(FuhitoException.class,
                        () -> service.ofUser(userId("doctor"), LocalDate.parse("2020-01-01"), true)),
                assertThrows(FuhitoException.class, () -> service.ofPerson(DOCTOR, LocalDate.parse("2020-01-01"),
                true)))) {
            assertEquals("invalid.not_together", e.errorCode());
            assertEquals(Map.of("field", "asOf", "otherField", "all"), e.messageParams());
        }
    }

    private static List<String> kindsOf(List<QualificationView> views) {
        return views.stream().map(QualificationView::kind).map(RefItemCode::textOf).toList();
    }

    @Test
    void replacesEverythingButTheUserAndTheSourceAndAddsTheIdOfAnotherSystem() {
        QualificationId id = service.addQualification(new QualificationValues(DOCTOR,
                TestCodes.qualificationKindCode("specialist"), "A-1", LocalDate.parse("2018-04-01"),
                LocalDate.parse("2023-04-01"), Map.of("k", "v"), externalId("Q-1"),
                sourceSystem("hr"))).qualification().id();

        QualificationView changed = service.replaceQualification(id, new QualificationValues(personId("nurse"),
                TestCodes.qualificationKindCode("narcotics-license"), null, LocalDate.parse("2019-04-01"), null, null,
                externalId("P-7"),
                sourceSystem("payroll")));

        Qualification q = changed.qualification();
        assertEquals(userId("doctor"), q.userId());
        assertEquals(TestCodes.qualificationKindCode("narcotics-license"), changed.kind());
        assertNull(q.number());
        assertEquals(ValidPeriod.startingAt(LocalDate.of(2019, 4, 1)), q.period());
        assertEquals(Map.of(), q.attributes());
        assertEquals(sourceSystem("hr"), q.source());
        assertEquals(List.of("hr Q-1", "payroll P-7"),
                externalIds.ofResource(id).stream()
                        .map(row -> row.source() + " " + row.externalId()).toList());
        assertEquals(changed, service.getQualification(id));
        // Another qualification cannot take an ID that names this one.
        QualificationId other = service.addQualification(new QualificationValues(DOCTOR,
                TestCodes.qualificationKindCode("specialist"), null, LocalDate.parse("2018-04-01"), null, null, null,
                null)).qualification().id();
        assertEquals("external_id.taken", assertThrows(FuhitoException.class, () -> service.replaceQualification(other,
                new QualificationValues(null, TestCodes.qualificationKindCode("specialist"), null,
                LocalDate.parse("2018-04-01"), null, null,
                externalId("P-7"),
                sourceSystem("payroll"))))
                .errorCode());
    }

    @Test
    void aQualificationMayKeepADeactivatedKindButNotTakeANewOne() {
        QualificationId id = service.addQualification(valuesOf("doctor", "specialist", null,
                LocalDate.parse("2018-04-01"), null)).qualification().id();
        refItems.updateExisting(RefItem
                .ofKind(itemId("kind-specialist"), RefKind.QUALIFICATION, TestIds.anyRefItemCode("specialist"),
                        ItemNames.localizedEnglish("x"))
                .withActive(false));

        assertEquals(TestCodes.qualificationKindCode("specialist"),
                service.replaceQualification(id, valuesOf(null, "specialist", "N", LocalDate.parse("2018-04-01"),
                null)).kind());
        assertEquals("ref_item.unknown",
                failureOf(valuesOf("nurse", "specialist", null, LocalDate.parse("2020-04-01"), null)).errorCode());
        refItems.deleteById(itemId("kind-specialist"));
        assertNull(service.getQualification(id).kind());
    }

    @Test
    void deletesAQualification() {
        QualificationId id = service.addQualification(valuesOf("doctor", "specialist", null,
                LocalDate.parse("2018-04-01"), null)).qualification().id();

        service.deleteQualification(id);

        FuhitoException e = assertThrows(FuhitoException.class, () -> service.getQualification(id));
        assertEquals(FuhitoException.Reason.NOT_FOUND, e.failureReason());
        assertEquals("qualification.not_found", e.errorCode());
        assertEquals("qualification.not_found",
                assertThrows(FuhitoException.class, () -> service.deleteQualification(id)).errorCode());
        assertEquals("qualification.not_found", assertThrows(FuhitoException.class,
                () -> service.replaceQualification(id, valuesOf(null, "specialist", null,
                LocalDate.parse("2018-04-01"), null)))
                        .errorCode());
    }

    @Test
    void rejectsBadValues() {
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.addQualification(null)).errorCode());
        assertEquals("invalid.required", failureOf(valuesOf(null, "specialist", null, LocalDate.parse("2018-04-01"),
                null)).errorCode());
        assertEquals("invalid.required", failureOf(valuesOf("doctor", null, null, LocalDate.parse("2018-04-01"),
                null)).errorCode());
        assertEquals("invalid.required", failureOf(valuesOf("doctor", "specialist", null, null, null)).errorCode());
        assertEquals("invalid.period",
                failureOf(valuesOf("doctor", "specialist", null, LocalDate.parse("2018-04-01"),
                LocalDate.parse("2018-04-01"))).errorCode());
        assertEquals("invalid.name", failureOf(valuesOf("doctor", "specialist", " ", LocalDate.parse("2018-04-01"),
                null)).errorCode());
        FuhitoException padded = failureOf(valuesOf("doctor", "specialist", "第12345号 ", LocalDate.parse("2018-04-01"),
                null));
        assertEquals("invalid.surrounding_space", padded.errorCode());
        assertEquals(Map.of("field", "number"), padded.messageParams());
        FuhitoException kind = failureOf(valuesOf("doctor", "nope", null, LocalDate.parse("2018-04-01"), null));
        assertEquals("ref_item.unknown", kind.errorCode());
        assertEquals(Map.of("kind", "QUALIFICATION", "code", "nope"), kind.messageParams());
        FuhitoException user = failureOf(valuesOf("nobody", "specialist", null, LocalDate.parse("2018-04-01"), null));
        assertEquals(FuhitoException.Reason.INVALID, user.failureReason());
        assertEquals("qualification.person_unknown", user.errorCode());
        assertTrue(store.rows.isEmpty());
        QualificationId id = service.addQualification(valuesOf("doctor", "specialist", null,
                LocalDate.parse("2018-04-01"), null)).qualification().id();
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.replaceQualification(id, null)).errorCode());

        FuhitoException unknownUser = assertThrows(FuhitoException.class,
                () -> service.ofUser(userId("nobody"), null, false));
        assertEquals(FuhitoException.Reason.NOT_FOUND, unknownUser.failureReason());
        assertEquals("user.not_found", unknownUser.errorCode());
    }

    @Test
    void aWriteAsksForTheSystemThatItUses() {
        List<String> asked = new ArrayList<>();
        QualificationService checking = service.withGuards(Guards.NONE.withCaller(source -> asked.add(source.value()),
                OrgUnitAccess.ANY));

        QualificationId id = checking.addQualification(new QualificationValues(DOCTOR,
                TestCodes.qualificationKindCode("specialist"), "A-1", LocalDate.parse("2018-04-01"), null, null,
                externalId("Q-1"), sourceSystem("hr"))).qualification().id();
        checking.addQualification(new QualificationValues(DOCTOR, TestCodes.qualificationKindCode("narcotics-license"),
                null, LocalDate.parse("2018-04-01"), null, null, null, sourceSystem("sheet")));
        checking.addQualification(valuesOf("nurse", "specialist", null, LocalDate.parse("2018-04-01"), null));
        // The stored system and the stored ID use no system.
        checking.replaceQualification(id,
                new QualificationValues(DOCTOR, TestCodes.qualificationKindCode("specialist"), "A-2",
                LocalDate.parse("2018-04-01"), null, null, externalId("Q-1"), sourceSystem("hr")));
        checking.replaceQualification(id,
                new QualificationValues(DOCTOR, TestCodes.qualificationKindCode("specialist"), "A-3",
                LocalDate.parse("2018-04-01"), null, null, externalId("X-9"), sourceSystem("payroll")));

        assertEquals(List.of("hr", "sheet", "payroll"), asked);
    }

    @Test
    void aMaskedPersonTakesNoNumberNoAttributeAndNoIdOfAQualification() {
        QualificationId stored = service.addQualification(valuesOf("doctor", "specialist", null,
                LocalDate.parse("2018-04-01"), null)).qualification().id();
        QualificationService guarding = service.withGuards(
                new MaskedOnly("doctor").withRecord(stored, "doctor")
                        .toGuards());

        assertEquals("doctor number", MaskedOnly.refusedField(
                () -> guarding.addQualification(valuesOf("doctor", "narcotics-license", "A-1",
                LocalDate.parse("2018-04-01"), null))));
        assertEquals("doctor attributes",
                MaskedOnly.refusedField(() -> guarding.addQualification(new QualificationValues(DOCTOR,
                        TestCodes.qualificationKindCode("narcotics-license"), null, LocalDate.parse("2018-04-01"), null,
                        Map.of("issuer", "MHLW"), null,
                        null))));
        assertEquals("doctor externalId",
                MaskedOnly.refusedField(() -> guarding.addQualification(new QualificationValues(DOCTOR,
                        TestCodes.qualificationKindCode("narcotics-license"), null, LocalDate.parse("2018-04-01"), null,
                        null, externalId("Q-1"),
                        sourceSystem("hr")))));
        assertEquals("doctor number", MaskedOnly.refusedField(
                () -> guarding.replaceQualification(stored,
                        valuesOf("doctor", "specialist", "A-2", LocalDate.parse("2018-04-01"), null))));
        assertEquals("doctor attributes", MaskedOnly.refusedField(() -> guarding.replaceQualification(stored,
                new QualificationValues(DOCTOR, TestCodes.qualificationKindCode("specialist"), null,
                LocalDate.parse("2018-04-01"), null,
                Map.of("issuer", "MHLW"),
                        null, null))));
        assertEquals("doctor externalId", MaskedOnly.refusedField(() -> guarding.replaceQualification(stored,
                new QualificationValues(DOCTOR, TestCodes.qualificationKindCode("specialist"), null,
                LocalDate.parse("2018-04-01"), null, null,
                externalId("Q-2"),
                sourceSystem("hr")))));

        // A write that gives none of them passes, and so does a write of another person.
        guarding.addQualification(valuesOf("doctor", "narcotics-license", null, LocalDate.parse("2018-04-01"), null));
        guarding.replaceQualification(stored, valuesOf("doctor", "specialist", null, LocalDate.parse("2019-04-01"),
                null));
        guarding.addQualification(new QualificationValues(personId("nurse"),
                TestCodes.qualificationKindCode("specialist"), "N-1", LocalDate.parse("2018-04-01"), null,
                Map.of("issuer", "JNA"), externalId("Q-3"), sourceSystem("hr")));
        assertEquals(1, store.findByPerson(personId("nurse")).size());
    }
}
