package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.service.PeriodOfServiceView.TermsView;
import net.exoego.keycloak.fuhito.service.PromotionService.Promotion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.assignmentId;
import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.TestIds.periodOfServiceId;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PromotionServiceTest {

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T03:00:00Z"), ZoneId.of("Asia/Tokyo"));

    private final MemoryAssignmentStore assignmentStore = new MemoryAssignmentStore();
    private final MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
    private final MemoryOrgUnitStore orgUnitStore = new MemoryOrgUnitStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final EmploymentService periodsOfService = new EmploymentService(
            new EmploymentStores(periodOfServiceStore, externalIds, assignmentStore, refItems,
                    MemoryPersonStore.linkedTo(Set.of("nurse")), new MemoryReportingLineStore(),
                    new MemoryUnitRoleStore()),
            new AnyEmployer());
    private final AssignmentService assignments = new AssignmentService(
            new AssignmentStores(assignmentStore, externalIds, periodOfServiceStore, orgUnitStore, refItems,
                    new MemoryReportingLineStore()));
    private final OrgUnitService orgUnits = new OrgUnitService(
            new OrgUnitStores(orgUnitStore, externalIds, assignmentStore, refItems), CLOCK);
    private final PromotionService service = new PromotionService(periodsOfService, assignments, assignmentStore);

    private PeriodOfServiceId periodOfService;
    private AssignmentId ward;
    private AssignmentId committee;

    @BeforeEach
    void employTheNurse() {
        assignmentStore.orgUnits = orgUnitStore;
        assignmentStore.periodsOfService = periodOfServiceStore;
        for (String[] item : new String[][] {{"OCCUPATION", "nurse"}, {"JOB_TITLE", "staff"}, {"JOB_TITLE", "chief"},
                {"EMPLOYMENT_TYPE", "part-time"}, {"GRADE", "g1"}, {"GRADE", "g2"}, {"ASSIGNMENT_KIND", "regular"},
                {"WORK_LOCATION", "home"}, {"COST_CENTER", "cc-1"}}) {
            refItems.insertItem(new RefItem(itemId(item[0] + "-" + item[1]), RefKind.valueOf(item[0]),
                    TestIds.anyRefItemCode(item[1]), ItemNames.localizedEnglish(item[1]), 0, Map.of(), true));
        }
        OrgUnitId ward = orgUnits.createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames("Ward"), null,
                null, LocalDate.parse("2026-04-01"), null, null, null, null)).unit().id();
        OrgUnitId committee = orgUnits.createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"),
                jaNames("Committee"), null, null, LocalDate.parse("2026-04-01"), null, null, null, null)).unit().id();
        periodOfService = periodsOfService.startPeriodOfService(new NewPeriodOfService(personId("nurse"),
                LocalDate.parse("2026-04-01"), null,
                TestIds.staffNumber("N-1"), TestCodes.employmentTypeCode("part-time"), TestCodes.gradeCode("g1"),
                EmploymentStatus.ON_LEAVE, null,
                new BigDecimal("50"), LocalDate.parse("2027-03-31"),
                Map.of("shift", "night"), null, null, null))
                .periodOfService().id();
        this.ward = assignments.addAssignment(new AssignmentValues(periodOfService, ward,
                LocalDate.parse("2026-04-01"), null, TestCodes.jobTitleCode("staff"),
                TestCodes.occupationCode("nurse"), TestCodes.assignmentKindCode("regular"),
                TestCodes.workLocationCode("home"), TestCodes.costCenterCode("cc-1"), false, true,
                null, new BigDecimal("80"), 3, Map.of("desk", "A"),
                null, null)).view().assignmentId();
        this.committee = assignments.addAssignment(new AssignmentValues(periodOfService, committee,
                LocalDate.parse("2026-04-01"), null,
                null, null, null, false, false, null, null, null, null, null, null)).view().assignmentId();
    }

    private static PromotionRequest newRequest(LocalDate validFrom, String grade, String jobTitle,
            AssignmentId assignmentId, Boolean head) {
        return new PromotionRequest(validFrom, TestCodes.gradeCode(grade), TestCodes.jobTitleCode(jobTitle),
                assignmentId, head);
    }

    private FuhitoException failureOf(PeriodOfServiceId periodOfServiceId, PromotionRequest request) {
        return assertThrows(FuhitoException.class, () -> service.promotePeriodOfService(periodOfServiceId, request));
    }

    @Test
    void aPromotionSetsTheGradeAndTheJobTitleAndKeepsEverythingElse() {
        Promotion promotion = service.promotePeriodOfService(periodOfService,
                newRequest(LocalDate.parse("2026-10-01"), "g2", "chief", null, true));

        List<TermsView> terms = promotion.periodOfService().terms();
        assertEquals(List.of("g1", "g2"), terms.stream().map(TermsView::grade).map(RefItemCode::textOf).toList());
        assertEquals("2026-10-01", terms.get(1).terms().period().from().toString());
        assertEquals(TestCodes.employmentTypeCode("part-time"), terms.get(1).employmentType());
        assertEquals(EmploymentStatus.ON_LEAVE, terms.get(1).terms().status());
        assertEquals(new BigDecimal("50"), terms.get(1).terms().workPercent());
        assertEquals(LocalDate.of(2027, 3, 31), terms.get(1).terms().contractEndDate());
        assertEquals(Map.of("shift", "night"), terms.get(1).terms().attributes());

        // With no assignment in the request, the primary one gets the job title.
        assertEquals(ward, promotion.assignment().assignmentId());
        List<AssignmentView.Row> rows = promotion.assignment().rows();
        assertEquals(List.of("staff", "chief"),
                rows.stream().map(AssignmentView.Row::jobTitle).map(RefItemCode::textOf).toList());
        Assignment after = rows.get(1).row();
        assertEquals("2026-10-01", after.period().from().toString());
        assertTrue(after.head());
        assertTrue(after.primary());
        assertEquals(TestCodes.occupationCode("nurse"), rows.get(1).occupation());
        assertEquals(TestCodes.assignmentKindCode("regular"), rows.get(1).kind());
        assertEquals(TestCodes.workLocationCode("home"), rows.get(1).places().workLocation());
        assertEquals(TestCodes.costCenterCode("cc-1"), rows.get(1).places().costCenter());
        assertEquals(new BigDecimal("80"), after.allocationPercent());
        assertEquals(3, after.displayOrder());
        assertEquals(Map.of("desk", "A"), after.attributes());
        assertFalse(rows.get(0).row().head());
    }

    @Test
    void aPromotionCanChangeOnlyOnePart() {
        Promotion onlyGrade = service.promotePeriodOfService(periodOfService,
                newRequest(LocalDate.parse("2026-10-01"), "g2", null, null, null));
        assertNull(onlyGrade.assignment());
        assertEquals(1, assignments.getAssignment(ward).rows().size());

        // The request can name another assignment than the primary one. The job title stays without one.
        Promotion onlyHead = service.promotePeriodOfService(periodOfService,
                newRequest(LocalDate.parse("2026-11-01"), null, null, committee, true));
        assertEquals(committee, onlyHead.assignment().assignmentId());
        assertTrue(onlyHead.assignment().rows().getLast().row().head());
        assertNull(onlyHead.assignment().rows().getLast().jobTitle());
        assertEquals(2, onlyHead.periodOfService().terms().size());

        // The head flag stays when the request has only a job title.
        Promotion onlyTitle = service.promotePeriodOfService(periodOfService,
                newRequest(LocalDate.parse("2026-12-01"), null, "chief", committee, null));
        assertTrue(onlyTitle.assignment().rows().getLast().row().head());
        assertEquals(TestCodes.jobTitleCode("chief"), onlyTitle.assignment().rows().getLast().jobTitle());
    }

    @Test
    void anAssignmentWithNoJobTitleAndNoHeadFailsAndWritesNothing() {
        PeriodOfServiceId otherPeriodOfService = periodsOfService.startPeriodOfService(new NewPeriodOfService(
                personId("nurse"), LocalDate.parse("2026-04-01"), null, null, null, null, null, null, null, null, null,
                null, unitId("company-b"))).periodOfService().id();
        AssignmentId ofOther = assignments.addAssignment(new AssignmentValues(otherPeriodOfService,
                assignments.getAssignment(ward).rows().getFirst().row().orgUnitId(), LocalDate.parse("2026-04-01"),
                null, null, null,
                null, null, false, null, null, null, null, null, null)).view().assignmentId();

        for (AssignmentId assignmentId : List.of(ward, committee, ofOther, assignmentId("nope"))) {
            for (String grade : new String[] {"g2", null}) {
                FuhitoException e = failureOf(periodOfService,
                        newRequest(LocalDate.parse("2026-10-01"), grade, null, assignmentId, null));
                assertEquals(FuhitoException.Reason.INVALID, e.failureReason());
                assertEquals("period_of_service.promotion_assignment_unused", e.errorCode());
                assertEquals(Map.of("assignmentId", assignmentId.value()), e.messageParams());
            }
        }

        assertEquals(1, periodsOfService.getPeriodOfService(periodOfService).terms().size());
        assertEquals(1, assignments.getAssignment(ward).rows().size());
        assertEquals(1, assignments.getAssignment(committee).rows().size());
        // With a job title, the assignment must be one of the period of service on the date.
        for (AssignmentId assignmentId : List.of(ofOther, assignmentId("nope"))) {
            assertEquals("period_of_service.assignment_not_on",
                    failureOf(periodOfService, newRequest(LocalDate.parse("2026-10-01"), "g2", "chief", assignmentId,
                    null))
                            .errorCode());
        }
        assertEquals(1, periodsOfService.getPeriodOfService(periodOfService).terms().size());
    }

    @Test
    void aBadPromotionWritesNothing() {
        assertEquals("period_of_service.promotion_empty", failureOf(periodOfService,
                newRequest(LocalDate.parse("2026-10-01"), null,
                null, null, null))
                .errorCode());
        assertEquals("invalid.required", failureOf(periodOfService, null).errorCode());
        assertEquals("period_of_service.not_found",
                failureOf(periodOfServiceId("nope"),
                        newRequest(LocalDate.parse("2026-10-01"), "g2", null, null, null)).errorCode());
        assertEquals("period_of_service.not_valid_on",
                failureOf(periodOfService, newRequest(LocalDate.parse("2026-03-01"), "g2", null, null,
                null)).errorCode());
        // The grade is good and the assignment is not. Nothing is written.
        FuhitoException other = failureOf(periodOfService, newRequest(LocalDate.parse("2026-10-01"), "g2", "chief",
                assignmentId("nope"), null));
        assertEquals("period_of_service.assignment_not_on", other.errorCode());
        assertEquals(assignmentId("nope").value(), other.messageParams().get("assignmentId"));
        assertEquals(1, periodsOfService.getPeriodOfService(periodOfService).terms().size());
        assertEquals("ref_item.unknown",
                failureOf(periodOfService, newRequest(LocalDate.parse("2026-10-01"), "g9", null, null,
                null)).errorCode());

        // With no primary assignment on the date, the request must name the assignment.
        assignments.endAssignment(ward, LocalDate.parse("2026-09-01"));
        assertEquals("period_of_service.no_primary_assignment",
                failureOf(periodOfService, newRequest(LocalDate.parse("2026-10-01"), null, "chief", null,
                null)).errorCode());
        assertEquals(TestCodes.jobTitleCode("chief"), service.promotePeriodOfService(periodOfService,
                newRequest(LocalDate.parse("2026-10-01"), null, "chief", committee, null))
                .assignment().rows().getLast().jobTitle());
    }
}
