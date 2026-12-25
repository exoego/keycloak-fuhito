package net.exoego.keycloak.fuhito.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import org.junit.jupiter.api.Test;

class RequestWithMethodsTest {

    private static final LocalDate FROM = LocalDate.parse("2026-04-01");
    private static final LocalDate TO = LocalDate.parse("2027-04-01");
    private static final LocalDate CONTRACT_END = LocalDate.parse("2026-09-30");
    private static final Locale JAPANESE = TestIds.languageOf("ja");
    private static final Map<Locale, OrgUnitName> NAMES = Map.of(JAPANESE, new OrgUnitName("病棟", "病", null));
    private static final Map<String, Object> ATTRIBUTES = Map.of("floor", 3);

    @Test
    void termsChangeTakesEachValueByName() {
        assertEquals(
                new TermsChange(FROM, TestCodes.employmentTypeCode("full-time"), TestCodes.gradeCode("g1"),
                        EmploymentStatus.ON_LEAVE, TestCodes.leaveReasonCode("care"), BigDecimal.TEN, CONTRACT_END,
                        ATTRIBUTES),
                TermsChange.startingOn(FROM)
                        .withEmploymentType(TestCodes.employmentTypeCode("full-time"))
                        .withGrade(TestCodes.gradeCode("g1"))
                        .withStatus(EmploymentStatus.ON_LEAVE)
                        .withLeaveReason(TestCodes.leaveReasonCode("care"))
                        .withWorkPercent(BigDecimal.TEN)
                        .withContractEndDate(CONTRACT_END)
                        .withAttributes(ATTRIBUTES));
    }

    @Test
    void orgUnitChangeTakesEachValueByName() {
        assertEquals(
                new OrgUnitChange(FROM, TestIds.orgUnitCode("W1"), JAPANESE, NAMES, TestCodes.unitTypeCode("ward"),
                        TestCodes.workLocationCode("tokyo"), TestCodes.costCenterCode("cc"), 4, ATTRIBUTES),
                OrgUnitChange.startingOn(FROM, JAPANESE, NAMES)
                        .withCode(TestIds.orgUnitCode("W1"))
                        .withUnitType(TestCodes.unitTypeCode("ward"))
                        .withWorkLocation(TestCodes.workLocationCode("tokyo"))
                        .withCostCenter(TestCodes.costCenterCode("cc"))
                        .withDisplayOrder(4)
                        .withAttributes(ATTRIBUTES));
    }

    @Test
    void newOrgUnitTakesEachValueByName() {
        assertEquals(
                new NewOrgUnit(TestIds.orgUnitCode("W1"), JAPANESE, NAMES, TestCodes.unitTypeCode("ward"),
                        TestCodes.workLocationCode("tokyo"), TestCodes.costCenterCode("cc"), TestIds.unitId("parent"),
                        FROM, 4, ATTRIBUTES, TestIds.externalId("u-1"), TestIds.sourceSystem("hr")),
                NewOrgUnit.startingOn(FROM, JAPANESE, NAMES)
                        .withCode(TestIds.orgUnitCode("W1"))
                        .withUnitType(TestCodes.unitTypeCode("ward"))
                        .withWorkLocation(TestCodes.workLocationCode("tokyo"))
                        .withCostCenter(TestCodes.costCenterCode("cc"))
                        .withParentId(TestIds.unitId("parent"))
                        .withDisplayOrder(4)
                        .withAttributes(ATTRIBUTES)
                        .withExternalId(TestIds.externalId("u-1"))
                        .withSource(TestIds.sourceSystem("hr")));
    }

    @Test
    void newPeriodOfServiceTakesEachValueByName() {
        assertEquals(
                new NewPeriodOfService(TestIds.personId("p1"), FROM, TO, TestIds.staffNumber("E1"),
                        TestCodes.employmentTypeCode("full-time"), TestCodes.gradeCode("g1"),
                        EmploymentStatus.ON_LEAVE, TestCodes.leaveReasonCode("care"), BigDecimal.TEN, CONTRACT_END,
                        ATTRIBUTES, TestIds.externalId("e-1"), TestIds.sourceSystem("hr"), TestIds.unitId("employer"),
                        TestCodes.externalEmployerCode("agency")),
                NewPeriodOfService.startingOn(TestIds.personId("p1"), FROM)
                        .withValidTo(TO)
                        .withStaffNumber(TestIds.staffNumber("E1"))
                        .withEmploymentType(TestCodes.employmentTypeCode("full-time"))
                        .withGrade(TestCodes.gradeCode("g1"))
                        .withStatus(EmploymentStatus.ON_LEAVE)
                        .withLeaveReason(TestCodes.leaveReasonCode("care"))
                        .withWorkPercent(BigDecimal.TEN)
                        .withContractEndDate(CONTRACT_END)
                        .withAttributes(ATTRIBUTES)
                        .withExternalId(TestIds.externalId("e-1"))
                        .withSource(TestIds.sourceSystem("hr"))
                        .withEmployerId(TestIds.unitId("employer"))
                        .withExternalEmployer(TestCodes.externalEmployerCode("agency")));
    }

    @Test
    void assignmentValuesTakeEachValueByName() {
        assertEquals(
                new AssignmentValues(TestIds.periodOfServiceId("e1"), TestIds.unitId("ward"), FROM, TO,
                        TestCodes.jobTitleCode("chief"), TestCodes.occupationCode("nurse"),
                        TestCodes.assignmentKindCode("main"), TestCodes.workLocationCode("tokyo"),
                        TestCodes.costCenterCode("cc"), null, null, null, BigDecimal.TEN, 4, ATTRIBUTES,
                        TestIds.externalId("a-1"), TestIds.sourceSystem("hr")),
                AssignmentValues.startingOn(FROM)
                        .withPeriodOfServiceId(TestIds.periodOfServiceId("e1"))
                        .withOrgUnitId(TestIds.unitId("ward"))
                        .withValidTo(TO)
                        .withJobTitle(TestCodes.jobTitleCode("chief"))
                        .withOccupation(TestCodes.occupationCode("nurse"))
                        .withKind(TestCodes.assignmentKindCode("main"))
                        .withWorkLocation(TestCodes.workLocationCode("tokyo"))
                        .withCostCenter(TestCodes.costCenterCode("cc"))
                        .withAllocationPercent(BigDecimal.TEN)
                        .withDisplayOrder(4)
                        .withAttributes(ATTRIBUTES)
                        .withExternalId(TestIds.externalId("a-1"))
                        .withSource(TestIds.sourceSystem("hr")));
    }

    @Test
    void assignmentValuesTakeEachFlagByName() {
        AssignmentValues none = AssignmentValues.startingOn(FROM);

        assertEquals(flagsOf(true, null, null), none.withHead(true));
        assertEquals(flagsOf(null, true, null), none.withPrimary(true));
        assertEquals(flagsOf(null, null, true), none.withSwitchPrimary(true));
    }

    private static AssignmentValues flagsOf(Boolean head, Boolean primary, Boolean switchPrimary) {
        return new AssignmentValues(null, null, FROM, null, null, null, null, null, null, head, primary,
                switchPrimary, null, null, null, null, null);
    }

    @Test
    void memberQueryTakesEachValueByName() {
        assertEquals(
                new MemberQuery(FROM, true, TestIds.hierarchyCode("project"), 20, 10, "cursor",
                        MemberCriteria.NONE.withSeconded(false)),
                MemberQuery.onDate(FROM)
                        .withIncludeDescendants(true)
                        .withHierarchy(TestIds.hierarchyCode("project"))
                        .withFirst(20)
                        .withMax(10)
                        .withAfter("cursor")
                        .withCriteria(MemberCriteria.NONE.withSeconded(false)));
    }

    @Test
    void memberCriteriaTakeEachValueByName() {
        assertEquals(
                new MemberCriteria(TestCodes.occupationCode("nurse"), TestCodes.jobTitleCode("chief"),
                        TestCodes.assignmentKindCode("regular"), EmploymentStatus.ACTIVE, false,
                        TestCodes.workLocationCode("tokyo"), TestCodes.costCenterCode("cc")),
                MemberCriteria.NONE
                        .withOccupation(TestCodes.occupationCode("nurse"))
                        .withJobTitle(TestCodes.jobTitleCode("chief"))
                        .withKind(TestCodes.assignmentKindCode("regular"))
                        .withStatus(EmploymentStatus.ACTIVE)
                        .withSeconded(false)
                        .withWorkLocation(TestCodes.workLocationCode("tokyo"))
                        .withCostCenter(TestCodes.costCenterCode("cc")));
    }
}
