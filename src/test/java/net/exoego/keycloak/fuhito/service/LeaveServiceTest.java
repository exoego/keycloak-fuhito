package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.service.PeriodOfServiceView.TermsView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LeaveServiceTest {

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private final MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final EmploymentService periodsOfService = new EmploymentService(periodOfServiceStore, externalIds,
            new MemoryAssignmentStore(),
            refItems, MemoryPersonStore.linked(Set.of("nurse")), new MemoryReportingLineStore(), new MemoryUnitRoleStore(), new AnyEmployer());
    private final LeaveService service = new LeaveService(periodsOfService);

    private String periodOfService;

    @BeforeEach
    void employTheNurse() {
        for (String[] item : new String[][] {{"EMPLOYMENT_TYPE", "part-time"}, {"GRADE", "g1"}, {"GRADE", "g2"},
                {"LEAVE_REASON", "parental"}}) {
            refItems.insert(new RefItem(item[0] + "-" + item[1], RefKind.valueOf(item[0]), item[1], ItemNames.of(item[1]),
                    0, Map.of(), true));
        }
        periodOfService = periodsOfService.start(new NewPeriodOfService("nurse", "2026-04-01", "2028-04-01", null,
                "part-time",
                "g1", "SUSPENDED", null, new BigDecimal("50"), "2028-03-31", Map.of("shift", "night"), null, null,
                null)).periodOfService().id();
    }

    private static List<String> statuses(PeriodOfServiceView view) {
        return view.terms().stream()
                .map(terms -> terms.terms().period().from() + " " + terms.terms().status())
                .toList();
    }

    private static String code(Runnable call) {
        return assertThrows(FuhitoException.class, call::run).errorCode();
    }

    @Test
    void aLeaveWithAnEndBringsBackTheStatusOfBefore() {
        PeriodOfServiceView view = service.start(periodOfService, "2026-10-01", "2027-01-01", null);

        assertEquals(List.of("2026-04-01 SUSPENDED", "2026-10-01 ON_LEAVE", "2027-01-01 SUSPENDED"), statuses(view));
        // Every other value of the terms stays, during the leave and after it.
        for (TermsView terms : view.terms()) {
            assertEquals("part-time", terms.employmentType());
            assertEquals("g1", terms.grade());
            assertEquals(new BigDecimal("50"), terms.terms().workPercent());
            assertEquals(LocalDate.of(2028, 3, 31), terms.terms().contractEndDate());
            assertEquals(Map.of("shift", "night"), terms.terms().attributes());
        }
    }

    @Test
    void aLeaveWithNoEndLastsUntilAReturn() {
        assertEquals(List.of("2026-04-01 SUSPENDED", "2026-10-01 ON_LEAVE"),
                statuses(service.start(periodOfService, "2026-10-01", null, null)));

        PeriodOfServiceView back = service.end(periodOfService, "2027-02-01");

        assertEquals(List.of("2026-04-01 SUSPENDED", "2026-10-01 ON_LEAVE", "2027-02-01 ACTIVE"), statuses(back));
        assertEquals("g1", back.terms().getLast().grade());
        assertEquals(EmploymentStatus.ACTIVE, back.terms().getLast().terms().status());
    }

    @Test
    void anEarlyReturnKeepsTheReturnThatWasStored() {
        service.start(periodOfService, "2026-10-01", "2027-01-01", null);

        assertEquals(List.of("2026-04-01 SUSPENDED", "2026-10-01 ON_LEAVE", "2026-12-01 ACTIVE",
                "2027-01-01 SUSPENDED"), statuses(service.end(periodOfService, "2026-12-01")));
    }

    @Test
    void aLeaveCanLastToTheEndOfThePeriodOfService() {
        assertEquals(List.of("2026-04-01 SUSPENDED", "2026-10-01 ON_LEAVE"),
                statuses(service.start(periodOfService, "2026-10-01", "2028-04-01", null)));
    }

    @Test
    void aReasonHoldsForTheLeaveOnly() {
        PeriodOfServiceView view = service.start(periodOfService, "2026-10-01", "2027-01-01", "parental");

        assertEquals(Arrays.asList(null, "parental", null), view.terms().stream().map(TermsView::leaveReason).toList());
        service.start(periodOfService, "2027-06-01", null, "parental");
        assertEquals(null, service.end(periodOfService, "2027-09-01").terms().getLast().leaveReason());
    }

    @Test
    void aReasonNeedsALeave() {
        assertEquals("ref_item.unknown", code(() -> service.start(periodOfService, "2026-10-01", null, "sabbatical")));
        assertEquals("period_of_service.leave_reason_not_on_leave", code(() -> periodsOfService.changeTerms(
                periodOfService, new TermsChange("2026-10-01", null, null, "ACTIVE", "parental", null, null))));
        assertEquals(1, periodsOfService.get(periodOfService).terms().size());
    }

    @Test
    void rejectsALeaveOrAReturnThatDoesNotFit() {
        assertEquals("period_of_service.not_found", code(() -> service.start("nope", "2026-10-01", null, null)));
        assertEquals("period_of_service.not_valid_on", code(() -> service.start(periodOfService, "2026-03-01", null,
                null)));
        assertEquals("period_of_service.not_valid_on", code(() -> service.start(periodOfService, "2026-10-01",
                "2028-05-01", null)));
        assertEquals("invalid.period", code(() -> service.start(periodOfService, "2026-10-01", "2026-10-01", null)));
        assertEquals("invalid.date", code(() -> service.start(periodOfService, "soon", null, null)));
        assertEquals("period_of_service.not_on_leave", code(() -> service.end(periodOfService, "2026-10-01")));
        assertEquals("period_of_service.not_valid_on", code(() -> service.end(periodOfService, "2028-04-01")));
        assertEquals(1, periodsOfService.get(periodOfService).terms().size());

        service.start(periodOfService, "2026-10-01", "2027-01-01", null);
        assertEquals("period_of_service.already_on_leave", code(() -> service.start(periodOfService, "2026-11-01", null,
                null)));
        // The return of January is a change that is stored for later.
        FuhitoException stored = assertThrows(FuhitoException.class,
                () -> service.start(periodOfService, "2026-06-01", null, null));
        assertEquals("period_of_service.terms_change_stored", stored.errorCode());
        assertEquals("2027-01-01", stored.messageParams().get("date"));
        // After the return, a new leave is fine.
        assertEquals(5, service.start(periodOfService, "2027-06-01", "2027-07-01", null).terms().size());
    }
}
