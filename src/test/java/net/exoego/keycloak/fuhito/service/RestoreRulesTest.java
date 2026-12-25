package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLinkId;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersionId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTermsId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemPeriodId;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.idNamed;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.uuidOf;
import static net.exoego.keycloak.fuhito.service.TestIds.assignmentId;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RestoreRulesTest {

    private static RealmExport.Unit newUnit(String id, RealmExport.Parent... parents) {
        return new RealmExport.Unit(idNamed(id, OrgUnitId::new), 1L, null, null, null,
                List.of(new RealmExport.Version(idNamed("v-" + id, OrgUnitVersionId::new),
                LocalDate.parse("2020-04-01"), null, null, "ja", Map.of(), null, null, null, 0, Map.of())),
                List.of(parents), List.of(), null);
    }

    private static RealmExport.Parent newParent(String id, String parentId, LocalDate from, LocalDate to) {
        return new RealmExport.Parent(idNamed(id, OrgUnitLinkId::new), "default", idNamed(parentId, OrgUnitId::new),
                from, to);
    }

    private static RealmExport unitsExport(RealmExport.Unit... units) {
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, List.of(units), null, null, null, null,
                null, null, null, null, null);
    }

    @Test
    void aCycleAboveALinkFailsAtALinkOfTheCycle() {
        FuhitoException e = assertThrows(FuhitoException.class, () -> RestoreRules.checkDocument(unitsExport(
                newUnit("a", newParent("l-a", "b", LocalDate.parse("2020-04-01"), null)),
                newUnit("b", newParent("l-b", "c", LocalDate.parse("2020-04-01"), null)),
                newUnit("c", newParent("l-c", "b", LocalDate.parse("2020-04-01"), null)))));

        assertEquals("restore.bad_value", e.errorCode());
        assertEquals(Map.of("list", "org-unit-parents", "id", uuidOf("l-b"), "field", "parentId", "rule",
                "org_unit.cycle"), e.messageParams());
    }

    @Test
    void twoLinksWithNoSharedDateMakeNoCycle() {
        assertDoesNotThrow(() -> RestoreRules.checkDocument(unitsExport(
                newUnit("a", newParent("l-a", "b", LocalDate.parse("2020-04-01"), LocalDate.parse("2021-04-01"))),
                newUnit("b", newParent("l-b", "a", LocalDate.parse("2021-04-01"), null)))));
    }

    private static RealmExport.PeriodOfServiceRow periodOfService(String id, String personId, String employerId,
            String externalEmployerId) {
        // One person has one employment at an employer with one staff number.
        String employmentId = personId + "-" + Objects.requireNonNullElse(employerId, externalEmployerId);
        return new RealmExport.PeriodOfServiceRow(idNamed(id, PeriodOfServiceId::new), 1L,
                idNamed(employmentId, EmploymentId::new), idNamed(personId, PersonId::new),
                idNamed(employerId, OrgUnitId::new), idNamed(externalEmployerId, RefItemId::new),
                LocalDate.parse("2020-04-01"), null, "S-1", null, null, null,
                List.of(new RealmExport.Terms(idNamed("t-" + id, PeriodOfServiceTermsId::new),
                        LocalDate.parse("2020-04-01"), null, null, null, "ACTIVE", null, null, null, Map.of())));
    }

    private static RealmExport.AssignmentRows newAssignment(String id) {
        return new RealmExport.AssignmentRows(idNamed(id, AssignmentId::new), 1L,
                List.of(new RealmExport.Period(idNamed("r-" + id, AssignmentRowId::new),
                idNamed("e-1", PeriodOfServiceId::new), idNamed("u-1", OrgUnitId::new), LocalDate.parse("2020-04-01"),
                null, null, null, null, null, null, false, false, null, 0, Map.of(), null)));
    }

    private static RealmExport.Line newLine(String id, AssignmentId assignmentId, String kind) {
        return new RealmExport.Line(idNamed(id, ReportingLineId::new), 1L, assignmentId,
                idNamed("p-2", PersonId::new), kind, LocalDate.parse("2020-04-01"), null);
    }

    // u-1 is a legal entity.
    private static RealmExport documentWith(List<RealmExport.PeriodOfServiceRow> periodsOfService,
            List<RealmExport.AssignmentRows> assignments, List<RealmExport.Line> lines) {
        RealmExport.Unit employer = new RealmExport.Unit(idNamed("u-1", OrgUnitId::new), 1L, null, null, null,
                List.of(new RealmExport.Version(idNamed("v-1", OrgUnitVersionId::new), LocalDate.parse("2020-04-01"),
                null, null, "ja", Map.of(), idNamed("corp", RefItemId::new), null, null, 0, Map.of())), List.of(),
                List.of(), null);
        RealmExport.Item corp = new RealmExport.Item(idNamed("corp", RefItemId::new), 1L, "UNIT_TYPE", "corp", 0,
                Map.of(), true, false, "LEGAL_ENTITY",
                List.of(new RealmExport.ItemNames(idNamed("n-1", RefItemPeriodId::new), null, null, "ja", Map.of())));
        return new RealmExport(RealmExport.FORMAT, null, List.of(corp), null, null, List.of(employer), null,
                periodsOfService, assignments, lines, null, null, null, null, null);
    }

    @Test
    void twoEmployersMayGiveOneStaffNumberToTwoPeople() {
        assertDoesNotThrow(() -> RestoreRules.checkDocument(documentWith(List.of(periodOfService("e-1", "p-1", "u-1",
                null), periodOfService("e-2", "p-2", null, "agency")), null, null)));
    }

    private static RealmExport.PeriodOfServiceRow datedPeriodOfService(String id, LocalDate from, LocalDate to,
            String continues) {
        return new RealmExport.PeriodOfServiceRow(idNamed(id, PeriodOfServiceId::new), 1L,
                idNamed("m-" + id, EmploymentId::new), idNamed("p-1", PersonId::new), idNamed("u-1", OrgUnitId::new),
                null, from, to, null, null, null, idNamed(continues, PeriodOfServiceId::new),
                List.of(new RealmExport.Terms(idNamed("t-" + id, PeriodOfServiceTermsId::new), from, to, null, null,
                "ACTIVE", null, null, null, Map.of())));
    }

    @Test
    void aPersonHasOnePeriodOfServiceAtOneEmployerOnADate() {
        RealmExport.PeriodOfServiceRow first = datedPeriodOfService("e-1", LocalDate.parse("2020-04-01"),
                LocalDate.parse("2022-04-01"), null);

        assertDoesNotThrow(() -> RestoreRules.checkDocument(documentWith(List.of(first, datedPeriodOfService("e-2",
                LocalDate.parse("2022-04-01"), null, null)), null, null)));
        FuhitoException overlap = assertThrows(FuhitoException.class,
                () -> RestoreRules.checkDocument(documentWith(List.of(first,
                        datedPeriodOfService("e-2", LocalDate.parse("2021-04-01"), null, null)), null, null)));
        assertEquals(Map.of("list", "periods-of-service", "id", uuidOf("e-1"), "field", "validFrom", "rule",
                "period_of_service.overlap"), overlap.messageParams());
        // A period of service that continues another one has its own rule.
        FuhitoException continued = assertThrows(FuhitoException.class,
                () -> RestoreRules.checkDocument(documentWith(List.of(first,
                        datedPeriodOfService("e-2", LocalDate.parse("2021-04-01"), null, "e-1")), null, null)));
        assertEquals("period_of_service.continues_holds", continued.messageParams().get("rule"));
    }

    private static RealmExport ordersExport(String announcedAt, String announcedBy) {
        return new RealmExport(RealmExport.FORMAT, null, null, null, null, null, null, null, null, null, null, null,
                null, List.of(new RealmExport.Order(idNamed("o-1", ChangeOrderId::new), 1L, null, null, "April", null,
                        null,
                LocalDate.parse("2024-04-01"), null,
                        null, null, null, "2024-03-01T00:00:00Z", announcedAt, announcedBy)), null);
    }

    // An export gives no username for a user of another realm.
    @Test
    void aChangeOrderNamesWhoAnnouncedItOnlyWithTheTime() {
        FuhitoException e = assertThrows(FuhitoException.class,
                () -> RestoreRules.checkDocument(ordersExport(null, "nurse")));

        assertEquals("restore.bad_value", e.errorCode());
        assertEquals(Map.of("list", "change-orders", "id", uuidOf("o-1"), "field", "announcedAt"), e.messageParams());
        assertDoesNotThrow(() -> RestoreRules.checkDocument(ordersExport("2024-03-02T00:00:00Z", "nurse")));
        assertDoesNotThrow(() -> RestoreRules.checkDocument(ordersExport("2024-03-02T00:00:00Z", null)));
    }

    @Test
    void aSolidLineMayShareDatesWithADottedLineOrALineOfAnotherAssignment() {
        assertDoesNotThrow(() -> RestoreRules.checkDocument(documentWith(List.of(periodOfService("e-1", "p-1", "u-1",
                null)), List.of(newAssignment("a-1"), newAssignment("a-2")),
                List.of(newLine("rl-1", assignmentId("a-1"), "SOLID"), newLine("rl-2", assignmentId("a-1"), "DOTTED"),
                        newLine("rl-3", assignmentId("a-2"), "SOLID")))));
    }
}
