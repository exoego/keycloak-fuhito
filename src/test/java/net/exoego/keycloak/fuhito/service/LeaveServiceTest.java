package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.service.PeriodOfServiceView.TermsView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.TestIds.periodOfServiceId;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LeaveServiceTest {

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private final MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final EmploymentService periodsOfService = new EmploymentService(
            new EmploymentStores(periodOfServiceStore, externalIds, new MemoryAssignmentStore(), refItems,
                    MemoryPersonStore.linkedTo(Set.of("nurse")), new MemoryReportingLineStore(),
                    new MemoryUnitRoleStore()),
            new AnyEmployer());
    private final LeaveService service = new LeaveService(periodsOfService);

    private PeriodOfServiceId periodOfService;

    @BeforeEach
    void employTheNurse() {
        for (String[] item : new String[][] {{"EMPLOYMENT_TYPE", "part-time"}, {"GRADE", "g1"}, {"GRADE", "g2"},
                {"LEAVE_REASON", "parental"}}) {
            refItems.insertItem(RefItem
                    .ofKind(itemId(item[0] + "-" + item[1]), RefKind.valueOf(item[0]), TestIds.anyRefItemCode(item[1]),
                            ItemNames.localizedEnglish(item[1])));
        }
        periodOfService = periodsOfService.startPeriodOfService(NewPeriodOfService
                .startingOn(personId("nurse"), LocalDate.parse("2026-04-01")).withValidTo(LocalDate.parse("2028-04-01"))
                .withEmploymentType(TestCodes.employmentTypeCode("part-time")).withGrade(TestCodes.gradeCode("g1"))
                .withStatus(EmploymentStatus.SUSPENDED).withWorkPercent(new BigDecimal("50"))
                .withContractEndDate(LocalDate.parse("2028-03-31"))
                .withAttributes(Map.of("shift", "night"))).periodOfService().id();
    }

    private static List<String> statusesOf(PeriodOfServiceView view) {
        return view.terms().stream()
                .map(terms -> terms.terms().period().from() + " " + terms.terms().status())
                .toList();
    }

    private static String errorCodeOf(Runnable call) {
        return assertThrows(FuhitoException.class, call::run).errorCode();
    }

    @Test
    void aLeaveWithAnEndBringsBackTheStatusOfBefore() {
        PeriodOfServiceView view = service.startLeave(periodOfService, LocalDate.parse("2026-10-01"),
                LocalDate.parse("2027-01-01"), null);

        assertEquals(List.of("2026-04-01 SUSPENDED", "2026-10-01 ON_LEAVE", "2027-01-01 SUSPENDED"), statusesOf(view));
        // Every other value of the terms stays, during the leave and after it.
        for (TermsView terms : view.terms()) {
            assertEquals(TestCodes.employmentTypeCode("part-time"), terms.employmentType());
            assertEquals(TestCodes.gradeCode("g1"), terms.grade());
            assertEquals(new BigDecimal("50"), terms.terms().workPercent());
            assertEquals(LocalDate.of(2028, 3, 31), terms.terms().contractEndDate());
            assertEquals(Map.of("shift", "night"), terms.terms().attributes());
        }
    }

    @Test
    void aLeaveWithNoEndLastsUntilAReturn() {
        assertEquals(List.of("2026-04-01 SUSPENDED", "2026-10-01 ON_LEAVE"),
                statusesOf(service.startLeave(periodOfService, LocalDate.parse("2026-10-01"), null, null)));

        PeriodOfServiceView back = service.endLeave(periodOfService, LocalDate.parse("2027-02-01"));

        assertEquals(List.of("2026-04-01 SUSPENDED", "2026-10-01 ON_LEAVE", "2027-02-01 ACTIVE"), statusesOf(back));
        assertEquals(TestCodes.gradeCode("g1"), back.terms().getLast().grade());
        assertEquals(EmploymentStatus.ACTIVE, back.terms().getLast().terms().status());
    }

    @Test
    void anEarlyReturnKeepsTheReturnThatWasStored() {
        service.startLeave(periodOfService, LocalDate.parse("2026-10-01"), LocalDate.parse("2027-01-01"), null);

        assertEquals(List.of("2026-04-01 SUSPENDED", "2026-10-01 ON_LEAVE", "2026-12-01 ACTIVE",
                "2027-01-01 SUSPENDED"), statusesOf(service.endLeave(periodOfService, LocalDate.parse("2026-12-01"))));
    }

    @Test
    void aLeaveCanLastToTheEndOfThePeriodOfService() {
        assertEquals(List.of("2026-04-01 SUSPENDED", "2026-10-01 ON_LEAVE"),
                statusesOf(service.startLeave(periodOfService, LocalDate.parse("2026-10-01"),
                LocalDate.parse("2028-04-01"), null)));
    }

    @Test
    void aReasonHoldsForTheLeaveOnly() {
        PeriodOfServiceView view = service.startLeave(periodOfService, LocalDate.parse("2026-10-01"),
                LocalDate.parse("2027-01-01"), TestCodes.leaveReasonCode("parental"));

        assertEquals(Arrays.asList(null, "parental", null),
                view.terms().stream().map(TermsView::leaveReason).map(RefItemCode::textOf).toList());
        service.startLeave(periodOfService, LocalDate.parse("2027-06-01"), null, TestCodes.leaveReasonCode("parental"));
        assertEquals(null, service.endLeave(periodOfService,
                LocalDate.parse("2027-09-01")).terms().getLast().leaveReason());
    }

    @Test
    void aReasonNeedsALeave() {
        assertEquals("ref_item.unknown",
                errorCodeOf(() -> service.startLeave(periodOfService, LocalDate.parse("2026-10-01"), null,
                TestCodes.leaveReasonCode("sabbatical"))));
        assertEquals("period_of_service.leave_reason_not_on_leave", errorCodeOf(() -> periodsOfService.changeTerms(
                periodOfService,
                TermsChange.startingOn(LocalDate.parse("2026-10-01")).withStatus(EmploymentStatus.ACTIVE)
                        .withLeaveReason(TestCodes.leaveReasonCode("parental")))));
        assertEquals(1, periodsOfService.getPeriodOfService(periodOfService).terms().size());
    }

    @Test
    void rejectsALeaveOrAReturnThatDoesNotFit() {
        assertEquals("period_of_service.not_found",
                errorCodeOf(() -> service.startLeave(periodOfServiceId("nope"), LocalDate.parse("2026-10-01"), null,
                        null)));
        assertEquals("period_of_service.not_valid_on", errorCodeOf(() -> service.startLeave(periodOfService,
                LocalDate.parse("2026-03-01"), null, null)));
        assertEquals("period_of_service.not_valid_on", errorCodeOf(() -> service.startLeave(periodOfService,
                LocalDate.parse("2026-10-01"), LocalDate.parse("2028-05-01"), null)));
        assertEquals("invalid.period",
                errorCodeOf(() -> service.startLeave(periodOfService, LocalDate.parse("2026-10-01"),
                LocalDate.parse("2026-10-01"), null)));
        assertEquals("period_of_service.not_on_leave",
                errorCodeOf(() -> service.endLeave(periodOfService, LocalDate.parse("2026-10-01"))));
        assertEquals("period_of_service.not_valid_on",
                errorCodeOf(() -> service.endLeave(periodOfService, LocalDate.parse("2028-04-01"))));
        assertEquals(1, periodsOfService.getPeriodOfService(periodOfService).terms().size());

        service.startLeave(periodOfService, LocalDate.parse("2026-10-01"), LocalDate.parse("2027-01-01"), null);
        assertEquals("period_of_service.already_on_leave", errorCodeOf(() -> service.startLeave(periodOfService,
                LocalDate.parse("2026-11-01"), null, null)));
        // The return of January is a change that is stored for later.
        FuhitoException stored = assertThrows(FuhitoException.class,
                () -> service.startLeave(periodOfService, LocalDate.parse("2026-06-01"), null, null));
        assertEquals("period_of_service.terms_change_stored", stored.errorCode());
        assertEquals("2027-01-01", stored.messageParams().get("date"));
        // After the return, a new leave is fine.
        assertEquals(5, service.startLeave(periodOfService, LocalDate.parse("2027-06-01"),
                LocalDate.parse("2027-07-01"), null).terms().size());
    }
}
