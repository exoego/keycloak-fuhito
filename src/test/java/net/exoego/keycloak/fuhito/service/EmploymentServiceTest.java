package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.EmploymentTerms;
import net.exoego.keycloak.fuhito.domain.EmploymentTermsId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.assignmentId;
import static net.exoego.keycloak.fuhito.service.TestIds.assignmentRowId;
import static net.exoego.keycloak.fuhito.service.TestIds.assignmentRowName;
import static net.exoego.keycloak.fuhito.service.TestIds.employmentId;
import static net.exoego.keycloak.fuhito.service.TestIds.externalId;
import static net.exoego.keycloak.fuhito.service.TestIds.externalIdRowId;
import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.TestIds.lineId;
import static net.exoego.keycloak.fuhito.service.TestIds.periodOfServiceId;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static net.exoego.keycloak.fuhito.service.TestIds.sourceSystem;
import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static net.exoego.keycloak.fuhito.service.TestIds.unitRoleId;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmploymentServiceTest {

    private static final PersonId ALICE = personId("alice");
    private static final PersonId BOB = personId("bob");
    private static final OrgUnitId COMPANY_A = unitId("company-a");
    private static final OrgUnitId COMPANY_B = unitId("company-b");
    private static final OrgUnitId COMPANY_Q = unitId("company-q");
    private static final OrgUnitId COMPANY_W = unitId("company-w");
    private static final OrgUnitId COMPANY_X = unitId("company-x");
    private static final OrgUnitId COMPANY_Y = unitId("company-y");
    private static final OrgUnitId COMPANY_Z = unitId("company-z");

    private final MemoryPeriodOfServiceStore store = new MemoryPeriodOfServiceStore();
    private final MemoryAssignmentStore assignments = new MemoryAssignmentStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final MemoryReportingLineStore lines = new MemoryReportingLineStore();
    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private final MemoryUnitRoleStore roles = new MemoryUnitRoleStore();
    private final EmploymentService service =
            new EmploymentService(
                    new EmploymentStores(store, externalIds, assignments, refItems,
                            MemoryPersonStore.linkedTo(Set.of("alice", "bob", "carol")), lines, roles),
                    new AnyEmployer(refItems));
    private final TransferService transferService = service.transferService();

    private static NewPeriodOfService minimalRequest(String userId, LocalDate validFrom) {
        return new NewPeriodOfService(personId(userId), validFrom, null, null, null, null, null, null, null, null,
                null);
    }

    private RefItem createItem(RefKind kind, String code, boolean active) {
        RefItem item = new RefItem(itemId(kind + "-" + code), kind, TestIds.anyRefItemCode(code),
                ItemNames.localizedEnglish(code), 0, Map.of(), active);
        refItems.insertItem(item);
        return item;
    }

    private FuhitoException failureOf(NewPeriodOfService request) {
        return assertThrows(FuhitoException.class, () -> service.startPeriodOfService(request));
    }

    @Test
    void startsAPeriodOfServiceWithOnlyAUserAndADate() {
        PeriodOfServiceView view = service.startPeriodOfService(minimalRequest("alice", LocalDate.parse("2026-04-01")));

        assertEquals(36, view.periodOfService().id().value().length());
        assertEquals(userId("alice"), view.periodOfService().userId());
        assertEquals(ValidPeriod.startingAt(LocalDate.of(2026, 4, 1)), view.periodOfService().period());
        assertNull(view.periodOfService().staffNumber());
        assertNull(view.periodOfService().endReasonId());
        assertNull(view.endReason());
        assertEquals(1, view.terms().size());
        EmploymentTerms terms = view.terms().getFirst().terms();
        assertEquals(view.periodOfService().id(), terms.periodOfServiceId());
        assertEquals(view.periodOfService().period(), terms.period());
        assertEquals(EmploymentStatus.ACTIVE, terms.status());
        assertNull(terms.employmentTypeId());
        assertNull(terms.gradeId());
        assertNull(terms.workPercent());
        assertEquals(Map.of(), terms.attributes());
        assertNull(view.terms().getFirst().employmentType());
        assertNull(view.terms().getFirst().grade());
        assertEquals(view, service.getPeriodOfService(view.periodOfService().id()));
    }

    @Test
    void startsAFixedTermPeriodOfServiceWithEveryValue() {
        RefItem temporary = createItem(RefKind.EMPLOYMENT_TYPE, "temporary", true);
        RefItem grade = createItem(RefKind.GRADE, "g3", true);

        PeriodOfServiceView view = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-04-01"), TestIds.staffNumber("000123"), TestCodes.employmentTypeCode("temporary"),
                TestCodes.gradeCode("g3"),
                EmploymentStatus.ON_LEAVE, new BigDecimal("60.5"),
                Map.of("union", true),
                externalId("E-1"), sourceSystem("hr")));

        assertEquals(new ValidPeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 4, 1)), view.periodOfService().period(
                ));
        assertEquals(TestIds.staffNumber("000123"), view.periodOfService().staffNumber());
        assertEquals(Optional.of(view.periodOfService().id().value()),
                externalIds.idOf(ExternalIdRow.ResourceKind.PERIOD_OF_SERVICE, "hr", "E-1"));
        assertEquals(sourceSystem("hr"), view.periodOfService().source());
        PeriodOfServiceView.TermsView terms = view.terms().getFirst();
        assertEquals(temporary.id(), terms.terms().employmentTypeId());
        assertEquals(TestCodes.employmentTypeCode("temporary"), terms.employmentType());
        assertEquals(grade.id(), terms.terms().gradeId());
        assertEquals(TestCodes.gradeCode("g3"), terms.grade());
        assertEquals(EmploymentStatus.ON_LEAVE, terms.terms().status());
        assertEquals(new BigDecimal("60.5"), terms.terms().workPercent());
        assertEquals(Map.of("union", true), terms.terms().attributes());
        assertEquals(view.periodOfService().period(), terms.terms().period());
    }

    @Test
    void aUserCanBeRehiredAndHoldsOnePeriodOfServiceAtOneEmployerOnADate() {
        PeriodOfServiceId first = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"), LocalDate.parse("2024-04-01"), TestIds.staffNumber("000123"), null, null,
                null, null, null,
                null, null)).periodOfService().id();

        // A rehire keeps the staff number. A second contract at the same employer would share dates with it.
        PeriodOfServiceId rehire = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2026-04-01"), null, TestIds.staffNumber("000123"), null, null, null, null, null, null,
                null)).periodOfService().id();
        FuhitoException second = failureOf(minimalRequest("alice", LocalDate.parse("2026-10-01")));
        assertEquals("period_of_service.overlap", second.errorCode());
        assertEquals(Map.of("id", rehire.value()), second.messageParams());
        // A later end or no end of the first one would share dates with the rehire.value() too.
        assertEquals("period_of_service.overlap", assertThrows(FuhitoException.class,
                () -> service.endPeriodOfService(first, LocalDate.parse("2027-04-01"), null)).errorCode());
        assertEquals("period_of_service.overlap", assertThrows(FuhitoException.class,
                () -> service.removeEnd(first)).errorCode());
        // Another employer may hold a second contract.
        service.startPeriodOfService(new NewPeriodOfService(ALICE, LocalDate.parse("2026-10-01"), null, null, null,
                null, null, null,
                null, null, null, null, COMPANY_A));

        assertEquals(3, store.periodsOfService.size());
    }

    @Test
    void listsPeriodsOfServiceByStaffNumberEmployerAndDate() {
        PeriodOfServiceId a = service.startPeriodOfService(new NewPeriodOfService(ALICE, LocalDate.parse("2020-04-01"),
                LocalDate.parse("2025-04-01"), TestIds.staffNumber("1001"),
                null, null, null, null, null, null, null, null, COMPANY_A)).periodOfService().id();
        PeriodOfServiceId b = service.startPeriodOfService(new NewPeriodOfService(BOB, LocalDate.parse("2024-04-01"),
                null, TestIds.staffNumber("1002"), null, null, null, null, null, null, null, null,
                COMPANY_A)).periodOfService().id();
        PeriodOfServiceId c = service.startPeriodOfService(new NewPeriodOfService(BOB, LocalDate.parse("2024-04-01"),
                null, TestIds.staffNumber("1001"), null, null, null, null, null, null, null, null,
                COMPANY_B)).periodOfService().id();
        Page all = Page.ofRequest(null, null);

        assertEquals(Stream.of(a, c).sorted(Comparator.comparing(PeriodOfServiceId::value)).toList(),
                service.listPeriodsOfService(new PeriodOfServiceQuery(TestIds.staffNumber("1001"), null, null), all,
                null)
                        .stream()
                        .map(view -> view.periodOfService().id()).toList());
        assertEquals(List.of(b), service.listPeriodsOfService(new PeriodOfServiceQuery(null,
                COMPANY_A, LocalDate.parse("2025-06-01")), all,
                null).stream().map(view -> view.periodOfService().id()).toList());
        assertEquals(2,
                service.countPeriodsOfService(new PeriodOfServiceQuery(null, null, LocalDate.parse("2025-06-01"))));
        PeriodOfServiceView first = service.listPeriodsOfService(new PeriodOfServiceQuery(null, null,
                null), Page.ofRequest(null, 1), null)
                .getFirst();
        assertEquals(1, first.terms().size());
        assertEquals(2, service.listPeriodsOfService(new PeriodOfServiceQuery(null, null, null), all,
                Cursor.encodeValues(Cursor.PERIODS_OF_SERVICE, first.periodOfService().id().value())).size());
        createItem(RefKind.GRADE, "g9", true);
        service.changeTerms(b,
                new TermsChange(LocalDate.parse("2025-04-01"), null, TestCodes.gradeCode("g9"), null, null, null));
        assertEquals(List.of(TestCodes.gradeCode("g9")), service.listPeriodsOfService(new PeriodOfServiceQuery(null,
                COMPANY_A, LocalDate.parse("2025-06-01")), all, null).getFirst().terms().stream()
                        .map(PeriodOfServiceView.TermsView::grade)
                        .filter(g -> g != null)
                .toList());
    }

    private PeriodOfServiceId fixedTerm(PersonId personId, LocalDate validFrom, LocalDate contractEnd) {
        return service.startPeriodOfService(new NewPeriodOfService(personId, validFrom, null, null, null, null, null,
                null, null, contractEnd, null, null, null, null)).periodOfService().id();
    }

    private static TermsChange contractChange(LocalDate validFrom, LocalDate contractEnd) {
        return new TermsChange(validFrom, null, null, null, null, null, contractEnd, null);
    }

    @Test
    void aFixedTermContractHasAnEndThatARenewalMovesWithoutEndingThePeriodOfService() {
        PeriodOfServiceId id = fixedTerm(ALICE, LocalDate.parse("2025-04-01"), LocalDate.parse("2026-03-31"));
        assertEquals(LocalDate.of(2026, 3, 31),
                service.getPeriodOfService(id).terms().getFirst().terms().contractEndDate());

        PeriodOfServiceView renewed = service.changeTerms(id, contractChange(LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-03-31")));

        assertEquals(List.of(LocalDate.of(2026, 3, 31), LocalDate.of(2027, 3, 31)),
                renewed.terms().stream().map(t -> t.terms().contractEndDate()).toList());
        assertNull(renewed.periodOfService().period().to());
        // A conversion to an indefinite contract is terms with no end.
        PeriodOfServiceView converted = service.changeTerms(id, new TermsChange(LocalDate.parse("2030-04-01"), null,
                null, null, null,
                null));
        assertNull(converted.terms().getLast().terms().contractEndDate());
    }

    @Test
    void aContractEndIsNotBeforeTheStartOfItsTerms() {
        PeriodOfServiceId id = service.startPeriodOfService(minimalRequest("alice",
                LocalDate.parse("2025-04-01"))).periodOfService().id();

        // A contract can end on its first day.
        service.changeTerms(id, contractChange(LocalDate.parse("2025-04-01"), LocalDate.parse("2025-04-01")));
        FuhitoException early = assertThrows(FuhitoException.class,
                () -> service.changeTerms(id, contractChange(LocalDate.parse("2025-05-01"),
                LocalDate.parse("2025-04-30"))));
        assertEquals("period_of_service.contract_end_before_terms", early.errorCode());
        assertEquals(Map.of("contractEndDate", "2025-04-30", "validFrom", "2025-05-01"), early.messageParams());
        assertEquals(1, service.getPeriodOfService(id).terms().size());
    }

    @Test
    void listsThePeriodsOfServiceWhoseContractEndsInARange() {
        PeriodOfServiceId a = fixedTerm(ALICE, LocalDate.parse("2025-04-01"), LocalDate.parse("2026-03-31"));
        PeriodOfServiceId b = fixedTerm(BOB, LocalDate.parse("2025-04-01"), LocalDate.parse("2026-04-30"));
        service.startPeriodOfService(minimalRequest("carol", LocalDate.parse("2025-04-01")));
        service.changeTerms(a, contractChange(LocalDate.parse("2026-04-01"), LocalDate.parse("2027-03-31")));
        LocalDate today = LocalDate.of(2026, 3, 1);
        Page all = Page.ofRequest(null, null);

        assertEquals(List.of(a), listIds(new PeriodOfServiceQuery(null, null, null, null,
                LocalDate.parse("2026-03-01"), LocalDate.parse("2026-04-01"), today), all));
        assertEquals(List.of(b), listIds(new PeriodOfServiceQuery(null, null, null, null,
                LocalDate.parse("2026-04-01"), null, today), all));
        assertEquals(List.of(a), listIds(new PeriodOfServiceQuery(null, null, null, null, null,
                LocalDate.parse("2026-04-01"), today), all));
        // The terms of asOf decide. The renewal of the first one ends in 2027, and the second one has passed.
        assertEquals(List.of(a), listIds(new PeriodOfServiceQuery(null, null, null, LocalDate.parse("2026-06-01"),
                LocalDate.parse("2027-01-01"), null, today), all));
        assertEquals(2, service.countPeriodsOfService(new PeriodOfServiceQuery(null, null, null, null,
                LocalDate.parse("2026-01-01"), LocalDate.parse("2027-01-01"), today)));
        assertEquals("invalid.period", assertThrows(FuhitoException.class,
                () -> service.countPeriodsOfService(new PeriodOfServiceQuery(null, null, null, null,
                        LocalDate.parse("2026-04-01"), LocalDate.parse("2026-04-01"), today))).errorCode());
    }

    private List<PeriodOfServiceId> listIds(PeriodOfServiceQuery search, Page page) {
        return service.listPeriodsOfService(search, page, null).stream().map(view -> view.periodOfService().id())
                .toList();
    }

    @Test
    void aPeriodOfServiceKeepsItsEmployerAndEachEmployerGivesItsOwnStaffNumbers() {
        PeriodOfServiceView atA = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"), null,
                TestIds.staffNumber("1001"), null, null, null, null, null, null, null, null, COMPANY_A));
        PeriodOfServiceView unnamed = service.startPeriodOfService(minimalRequest("bob",
                LocalDate.parse("2010-04-01")));

        assertEquals(Employer.legalEntity(COMPANY_A), atA.periodOfService().employer());
        assertEquals(Employer.legalEntity(AnyEmployer.DEFAULT), unnamed.periodOfService().employer());
        assertEquals(Employer.legalEntity(COMPANY_A),
                service.endPeriodOfService(atA.periodOfService().id(), LocalDate.parse("2030-04-01"),
                null).view().periodOfService()
                        .employer());

        // Another company may give the same number to another person. The same company may not.
        PeriodOfServiceView atB = service.startPeriodOfService(new NewPeriodOfService(BOB,
                LocalDate.parse("2020-04-01"), null, TestIds.staffNumber("1001"),
                null, null, null, null, null, null, null, null, COMPANY_B));
        assertEquals(Employer.legalEntity(COMPANY_B), atB.periodOfService().employer());
        assertEquals("employment.staff_number_taken", failureOf(new NewPeriodOfService(BOB,
                LocalDate.parse("2021-04-01"), null,
                TestIds.staffNumber("1001"), null, null, null, null, null, null, null, null, COMPANY_A)).errorCode());
        // The same person keeps the number in a second period of service at the same company.
        service.startPeriodOfService(new NewPeriodOfService(ALICE, LocalDate.parse("2031-04-01"), null,
                TestIds.staffNumber("1001"), null, null, null, null, null, null, null, null, COMPANY_A));
    }

    // A period of service joins the employment of its person with its staff number at its employer.
    @Test
    void aStaffNumberNamesOneEmploymentOfThePersonAtTheEmployer() {
        EmploymentId first = employmentOf(service.startPeriodOfService(atCompanyA(ALICE, LocalDate.parse("2010-04-01"),
                LocalDate.parse("2015-04-01"),
                "1001")));
        EmploymentId back = employmentOf(service.startPeriodOfService(atCompanyA(ALICE, LocalDate.parse("2018-04-01"),
                LocalDate.parse("2020-04-01"),
                "1001")));
        EmploymentId newNumber = employmentOf(service.startPeriodOfService(atCompanyA(ALICE,
                LocalDate.parse("2021-04-01"), LocalDate.parse("2022-04-01"),
                "2002")));
        EmploymentId noNumber = employmentOf(service.startPeriodOfService(atCompanyA(ALICE,
                LocalDate.parse("2023-04-01"), LocalDate.parse("2024-04-01"),
                null)));
        EmploymentId noNumberAgain = employmentOf(service.startPeriodOfService(atCompanyA(ALICE,
                LocalDate.parse("2025-04-01"), null,
                null)));

        assertEquals(first, back);
        assertNotEquals(first, newNumber);
        assertNotEquals(noNumber, noNumberAgain);
        assertEquals(4, store.employments.size());
        EmploymentView view = service.getEmployment(first);
        assertEquals(TestIds.staffNumber("1001"), view.employment().staffNumber());
        assertEquals(List.of("2010-04-01", "2018-04-01"), view.periodsOfService().stream()
                .map(p -> p.period().from().toString()).toList());
        assertEquals(List.of(first),
                service.listEmployments(new EmploymentSearch(TestIds.staffNumber("1001"), COMPANY_A, null, null),
                Page.ofRequest(null, null), null).stream().map(v -> v.employment().id()).toList());
        assertEquals(4, service.listEmployments(new EmploymentSearch(null, null, null, ALICE),
                Page.ofRequest(null, null), null).size());
        assertEquals("employment.not_found", assertThrows(FuhitoException.class,
                () -> service.getEmployment(employmentId("none"))).errorCode());
    }

    // A transfer back to an employer with the old staff number joins the old employment there.
    @Test
    void aTransferBackWithTheOldStaffNumberJoinsTheOldEmployment() {
        PeriodOfServiceView atA = service.startPeriodOfService(atCompanyA(ALICE, LocalDate.parse("2010-04-01"), null,
                "1001"));
        PeriodOfServiceView atB = transferService.transferPeriodOfService(atA.periodOfService().id(),
                new TransferRequest(COMPANY_B, LocalDate.parse("2015-04-01"), TestIds.staffNumber("B-1"),
                null)).started();
        PeriodOfServiceView again = transferService.transferPeriodOfService(atB.periodOfService().id(),
                new TransferRequest(COMPANY_A, LocalDate.parse("2020-04-01"), TestIds.staffNumber("1001"),
                null)).started();

        assertEquals(employmentOf(atA), employmentOf(again));
        assertNotEquals(employmentOf(atA), employmentOf(atB));
        assertEquals(atB.periodOfService().id(), again.periodOfService().continuesPeriodOfServiceId());
    }

    @Test
    void aTransferToAnEmployerWhereThePersonIsFails() {
        PeriodOfServiceId atA = service.startPeriodOfService(atCompanyA(ALICE, LocalDate.parse("2020-04-01"), null,
                null)).periodOfService().id();
        PeriodOfServiceId atB = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2021-04-01"), null, null, null, null, null, null, null, null, null, null,
                COMPANY_B)).periodOfService().id();

        FuhitoException e = assertThrows(FuhitoException.class,
                () -> transferService.transferPeriodOfService(atA,
                        new TransferRequest(COMPANY_B, LocalDate.parse("2027-04-01"), null, null)));
        assertEquals("period_of_service.overlap", e.errorCode());
        assertEquals(Map.of("id", atB.value()), e.messageParams());
        assertNull(service.getPeriodOfService(atA).periodOfService().period().to());
    }

    private static EmploymentId employmentOf(PeriodOfServiceView view) {
        return view.periodOfService().employmentId();
    }

    private static NewPeriodOfService atCompanyA(PersonId personId, LocalDate validFrom, LocalDate validTo,
            String staffNumber) {
        return new NewPeriodOfService(personId, validFrom, validTo, TestIds.staffNumber(staffNumber), null, null, null,
                null, null, null, null, null, COMPANY_A);
    }

    private static NewPeriodOfService atAgency(PersonId personId, LocalDate validFrom, String staffNumber,
            String agency) {
        return new NewPeriodOfService(personId, validFrom, null, TestIds.staffNumber(staffNumber), null, null, null,
                null, null, null, null, null, null, null, TestCodes.externalEmployerCode(agency));
    }

    @Test
    void aPeriodOfServiceCanNameAnExternalEmployer() {
        RefItem staffing = createItem(RefKind.EXTERNAL_EMPLOYER, "staffing", true);
        RefItem closed = createItem(RefKind.EXTERNAL_EMPLOYER, "closed", true);
        PeriodOfServiceView atAgency = service.startPeriodOfService(atAgency(ALICE, LocalDate.parse("2026-04-01"),
                "S-1", "staffing"));
        PeriodOfServiceView atClosed = service.startPeriodOfService(atAgency(BOB, LocalDate.parse("2026-04-01"),
                null, "closed"));
        PeriodOfServiceView direct = service.startPeriodOfService(minimalRequest("bob", LocalDate.parse("2026-04-01")));
        refItems.updateExisting(new RefItem(closed.id(), RefKind.EXTERNAL_EMPLOYER, TestIds.anyRefItemCode("closed"),
                ItemNames.localizedEnglish("closed"), 0, Map.of(), false));

        assertEquals(Employer.externalEmployer(staffing.id()), atAgency.periodOfService().employer());
        assertEquals(TestCodes.externalEmployerCode("staffing"), atAgency.externalEmployer());
        assertEquals(atAgency, service.getPeriodOfService(atAgency.periodOfService().id()));
        assertNull(direct.externalEmployer());
        Page all = Page.ofRequest(null, null);
        assertEquals(List.of(atAgency), service.listPeriodsOfService(new PeriodOfServiceQuery(null,
                null, TestCodes.externalEmployerCode("staffing"), null, null, null, null), all, null));
        // A list may name an item that is no longer active, because stored periods of service may still name it.
        assertEquals(1,
                service.countPeriodsOfService(new PeriodOfServiceQuery(null, null,
                TestCodes.externalEmployerCode("closed"), null, null, null, null)));
        assertEquals(TestCodes.externalEmployerCode("closed"),
                service.getPeriodOfService(atClosed.periodOfService().id()).externalEmployer());
        FuhitoException unknown = assertThrows(FuhitoException.class, () -> service.countPeriodsOfService(
                new PeriodOfServiceQuery(null, null, TestCodes.externalEmployerCode("nope"), null, null, null, null)));
        assertEquals("ref_item.unknown", unknown.errorCode());
        assertEquals(Map.of("kind", "EXTERNAL_EMPLOYER", "code", "nope"), unknown.messageParams());
        // A period of service has one employer, so a list by an org unit and an external employer is empty.
        assertEquals(0, service.countPeriodsOfService(new PeriodOfServiceQuery(null,
                AnyEmployer.DEFAULT, TestCodes.externalEmployerCode("staffing"), null, null, null, null)));
    }

    @Test
    void aNewPeriodOfServiceNeedsAKnownAndActiveExternalEmployerAndNoOrgUnitBeside() {
        createItem(RefKind.EXTERNAL_EMPLOYER, "closed", false);
        createItem(RefKind.EXTERNAL_EMPLOYER, "staffing", true);
        createItem(RefKind.GRADE, "g1", true);

        assertEquals("period_of_service.external_employer_unknown",
                failureOf(atAgency(ALICE, LocalDate.parse("2026-04-01"), null, "nope")).errorCode());
        assertEquals("period_of_service.external_employer_unknown",
                failureOf(atAgency(ALICE, LocalDate.parse("2026-04-01"), null, "g1")).errorCode());
        assertEquals("period_of_service.external_employer_inactive",
                failureOf(atAgency(ALICE, LocalDate.parse("2026-04-01"), null, "closed")).errorCode());
        assertEquals("period_of_service.employer_twice", failureOf(new NewPeriodOfService(ALICE,
                LocalDate.parse("2026-04-01"), null,
                null, null, null, null, null, null, null, null, null, null, COMPANY_A,
                TestCodes.externalEmployerCode("staffing"))).errorCode());
        assertTrue(store.periodsOfService.isEmpty());
    }

    @Test
    void eachExternalEmployerGivesItsOwnStaffNumbers() {
        createItem(RefKind.EXTERNAL_EMPLOYER, "staffing", true);
        createItem(RefKind.EXTERNAL_EMPLOYER, "contracting", true);
        PeriodOfServiceId first = service.startPeriodOfService(atAgency(ALICE, LocalDate.parse("2026-04-01"), "1001",
                "staffing"))
                .periodOfService().id();

        // Another agency and a legal entity may give the same number to another person. The same agency may not.
        service.startPeriodOfService(atAgency(BOB, LocalDate.parse("2026-04-01"), "1001", "contracting"));
        service.startPeriodOfService(new NewPeriodOfService(BOB, LocalDate.parse("2026-04-01"), null,
                TestIds.staffNumber("1001"), null, null, null, null, null, null, null, null, COMPANY_A));
        FuhitoException taken = failureOf(atAgency(BOB, LocalDate.parse("2027-04-01"), "1001", "staffing"));
        assertEquals("employment.staff_number_taken", taken.errorCode());
        assertEquals(Map.of("staffNumber", "1001"), taken.messageParams());
        // The same person keeps the number in a later period of service at the same agency.
        service.endPeriodOfService(first, LocalDate.parse("2027-04-01"), null);
        service.startPeriodOfService(atAgency(ALICE, LocalDate.parse("2028-04-01"), "1001", "staffing"));
        assertEquals(4, store.periodsOfService.size());
    }

    @Test
    void aPeriodOfServiceWithAnExternalEmployerIsNotTransferredButEndsAndStartsAnother() {
        RefItem staffing = createItem(RefKind.EXTERNAL_EMPLOYER, "staffing", true);
        PeriodOfServiceId id = service.startPeriodOfService(atAgency(ALICE, LocalDate.parse("2026-04-01"), "S-1",
                "staffing")).periodOfService().id();
        insertAssignment(assignmentRowId("ward-row"), assignmentId("ward"), id, "2026-04-01", null);

        FuhitoException e = assertThrows(FuhitoException.class,
                () -> transferService.transferPeriodOfService(id,
                        new TransferRequest(COMPANY_X, LocalDate.parse("2027-04-01"), null, null)));
        assertEquals(FuhitoException.Reason.INVALID, e.failureReason());
        assertEquals("period_of_service.transfer_external", e.errorCode());
        assertEquals(Map.of("id", id.value()), e.messageParams());
        // A merger reads the periods of service of an org unit, so it never finds one of an agency.
        assertEquals(List.of(), transferService.transferAll(new TransferAllRequest(
                new OrgUnitId(staffing.id().value()), COMPANY_X, LocalDate.parse("2027-04-01"), null, true, null)));
        assertNull(service.getPeriodOfService(id).periodOfService().period().to());
        assertNull(assignments.rowsOf(assignmentId("ward")).getFirst().period().to());

        // The agency has no end, so the period of service can end on any date.
        assertEquals(LocalDate.of(2027, 4, 1), service.endPeriodOfService(id, LocalDate.parse("2027-04-01"),
                null).view().periodOfService().period().to(
                ));
        PeriodOfServiceView direct = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2027-04-01"), null,
                TestIds.staffNumber("S-1"), null, null, null, null, null, null, null, null, COMPANY_X));
        assertEquals(Employer.legalEntity(COMPANY_X), direct.periodOfService().employer());
    }

    @Test
    void rejectsAStaffNumberOfAnotherUser() {
        service.startPeriodOfService(new NewPeriodOfService(ALICE, LocalDate.parse("2020-04-01"),
                LocalDate.parse("2024-04-01"), TestIds.staffNumber("000123"), null, null,
                null, null, null, null, null));

        FuhitoException e = failureOf(new NewPeriodOfService(BOB, LocalDate.parse("2026-04-01"), null,
                TestIds.staffNumber("000123"), null, null, null, null, null, null, null));

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("employment.staff_number_taken", e.errorCode());
        assertEquals(Map.of("staffNumber", "000123"), e.messageParams());
    }

    @Test
    void rejectsAnUnknownPerson() {
        FuhitoException e = failureOf(minimalRequest("mallory", LocalDate.parse("2026-04-01")));

        assertEquals(FuhitoException.Reason.INVALID, e.failureReason());
        assertEquals("period_of_service.person_unknown", e.errorCode());
        assertEquals(Map.of("personId", personId("mallory").value()), e.messageParams());
    }

    @Test
    void rejectsUnknownOrInactiveReferenceItems() {
        createItem(RefKind.EMPLOYMENT_TYPE, "retired-type", false);
        createItem(RefKind.GRADE, "full-time", true);

        for (String type : new String[] {"nope", "retired-type", "full-time"}) {
            FuhitoException e = failureOf(new NewPeriodOfService(ALICE, LocalDate.parse("2026-04-01"), null, null,
                    TestCodes.employmentTypeCode(type), null, null,
                    null, null, null, null));
            assertEquals("ref_item.unknown", e.errorCode());
            assertEquals(Map.of("kind", "EMPLOYMENT_TYPE", "code", type), e.messageParams());
        }
        assertEquals(Map.of("kind", "GRADE", "code", "nope"), failureOf(new NewPeriodOfService(ALICE,
                LocalDate.parse("2026-04-01"),
                null, null, null, TestCodes.gradeCode("nope"), null, null, null, null, null)).messageParams());
    }

    @Test
    void rejectsBadValues() {
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.startPeriodOfService(null)).errorCode());
        assertEquals("invalid.required", failureOf(minimalRequest(null, LocalDate.parse("2026-04-01"))).errorCode());
        assertEquals("invalid.required", failureOf(minimalRequest("alice", null)).errorCode());
        assertEquals("invalid.period", failureOf(new NewPeriodOfService(ALICE, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2026-04-01"), null, null,
                null, null, null, null, null, null)).errorCode());
        assertEquals("invalid.percent", failureOf(new NewPeriodOfService(ALICE, LocalDate.parse("2026-04-01"), null,
                null, null, null,
                null, new BigDecimal("120"), null, null, null)).errorCode());
        assertTrue(store.periodsOfService.isEmpty());
        assertTrue(store.terms.isEmpty());
    }

    private static TermsChange statusChange(LocalDate validFrom, EmploymentStatus status) {
        return new TermsChange(validFrom, null, null, status, null, null);
    }

    private static List<String> statusesOf(PeriodOfServiceView view) {
        return view.terms().stream()
                .map(t -> t.terms().period().from() + " " + t.terms().period().to() + " " + t.terms().status())
                .toList();
    }

    @Test
    void aLeaveAndAReturnSplitTheTerms() {
        PeriodOfServiceId id = service.startPeriodOfService(minimalRequest("alice",
                LocalDate.parse("2026-04-01"))).periodOfService().id();

        service.changeTerms(id, statusChange(LocalDate.parse("2026-10-01"), EmploymentStatus.ON_LEAVE));
        PeriodOfServiceView view = service.changeTerms(id,
                statusChange(LocalDate.parse("2027-04-01"), EmploymentStatus.ACTIVE));

        assertEquals(List.of(
                "2026-04-01 2026-10-01 ACTIVE",
                "2026-10-01 2027-04-01 ON_LEAVE",
                "2027-04-01 null ACTIVE"), statusesOf(view));
        assertEquals(ValidPeriod.startingAt(LocalDate.of(2026, 4, 1)), view.periodOfService().period());
    }

    @Test
    void aChangeInsideOlderTermsKeepsTheLaterOnes() {
        PeriodOfServiceId id = service.startPeriodOfService(minimalRequest("alice",
                LocalDate.parse("2026-04-01"))).periodOfService().id();
        service.changeTerms(id, statusChange(LocalDate.parse("2027-04-01"), EmploymentStatus.SUSPENDED));

        PeriodOfServiceView view = service.changeTerms(id,
                statusChange(LocalDate.parse("2026-10-01"), EmploymentStatus.ON_LEAVE));

        assertEquals(List.of(
                "2026-04-01 2026-10-01 ACTIVE",
                "2026-10-01 2027-04-01 ON_LEAVE",
                "2027-04-01 null SUSPENDED"), statusesOf(view));
    }

    @Test
    void aChangeOnTheFirstDateOfTermsCorrectsThem() {
        PeriodOfServiceId id = service.startPeriodOfService(minimalRequest("alice",
                LocalDate.parse("2026-04-01"))).periodOfService().id();
        EmploymentTermsId termsId = store.termsOf(id).getFirst().id();

        PeriodOfServiceView view = service.changeTerms(id,
                statusChange(LocalDate.parse("2026-04-01"), EmploymentStatus.ON_LEAVE));

        assertEquals(List.of("2026-04-01 null ON_LEAVE"), statusesOf(view));
        assertEquals(termsId, view.terms().getFirst().terms().id());
    }

    @Test
    void aChangeReplacesAllTerms() {
        createItem(RefKind.EMPLOYMENT_TYPE, "part-time", true);
        RefItem fullTime = createItem(RefKind.EMPLOYMENT_TYPE, "full-time", true);
        RefItem grade = createItem(RefKind.GRADE, "g4", true);
        PeriodOfServiceId id = service.startPeriodOfService(new NewPeriodOfService(ALICE, LocalDate.parse("2026-04-01"),
                null, null, TestCodes.employmentTypeCode("part-time"), null, null, new BigDecimal("50"),
                Map.of("note", "x"), null,
                null)).periodOfService().id();

        PeriodOfServiceView view = service.changeTerms(id,
                new TermsChange(LocalDate.parse("2026-10-01"), TestCodes.employmentTypeCode("full-time"),
                TestCodes.gradeCode("g4"), null, new BigDecimal("100"), Map.of("union", true)));

        PeriodOfServiceView.TermsView changed = view.terms().get(1);
        assertEquals(fullTime.id(), changed.terms().employmentTypeId());
        assertEquals(TestCodes.employmentTypeCode("full-time"), changed.employmentType());
        assertEquals(grade.id(), changed.terms().gradeId());
        assertEquals(EmploymentStatus.ACTIVE, changed.terms().status());
        assertEquals(new BigDecimal("100"), changed.terms().workPercent());
        assertEquals(Map.of("union", true), changed.terms().attributes());
        assertEquals(TestCodes.employmentTypeCode("part-time"), view.terms().getFirst().employmentType());

        PeriodOfServiceView.TermsView cleared = service.changeTerms(id, statusChange(LocalDate.parse("2027-04-01"),
                null)).terms()
                .get(2);
        assertNull(cleared.terms().employmentTypeId());
        assertNull(cleared.terms().gradeId());
        assertNull(cleared.terms().workPercent());
        assertEquals(Map.of(), cleared.terms().attributes());
    }

    @Test
    void termsOfAFixedTermPeriodOfServiceEndWithIt() {
        PeriodOfServiceId id = service.startPeriodOfService(new NewPeriodOfService(ALICE, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-04-01"), null, null,
                null, null, null, null, null, null)).periodOfService().id();

        PeriodOfServiceView view = service.changeTerms(id,
                statusChange(LocalDate.parse("2026-10-01"), EmploymentStatus.ON_LEAVE));

        assertEquals(List.of("2026-04-01 2026-10-01 ACTIVE", "2026-10-01 2027-04-01 ON_LEAVE"), statusesOf(view));
        for (LocalDate outside : List.of(LocalDate.parse("2026-03-31"), LocalDate.parse("2027-04-01"))) {
            FuhitoException e = assertThrows(FuhitoException.class,
                    () -> service.changeTerms(id, statusChange(outside, EmploymentStatus.ACTIVE)));
            assertEquals(FuhitoException.Reason.NOT_FOUND, e.failureReason());
            assertEquals("period_of_service.not_valid_on", e.errorCode());
            assertEquals(Map.of("id", id.value(), "date", outside.toString()), e.messageParams());
        }
    }

    @Test
    void termsMayKeepADeactivatedItemButNotTakeANewOne() {
        RefItem old = createItem(RefKind.EMPLOYMENT_TYPE, "old-type", true);
        createItem(RefKind.GRADE, "retired-grade", false);
        PeriodOfServiceId id = service.startPeriodOfService(new NewPeriodOfService(ALICE, LocalDate.parse("2026-04-01"),
                null, null, TestCodes.employmentTypeCode("old-type"), null, null, null, null, null,
                null)).periodOfService().id();
        refItems.updateExisting(
                new RefItem(old.id(), RefKind.EMPLOYMENT_TYPE, TestIds.anyRefItemCode("old-type"),
                ItemNames.localizedEnglish("old"), 0, Map.of(), false));

        PeriodOfServiceView view = service.changeTerms(id,
                new TermsChange(LocalDate.parse("2026-10-01"), TestCodes.employmentTypeCode("old-type"), null,
                EmploymentStatus.ON_LEAVE,
                null, null));
        assertEquals(TestCodes.employmentTypeCode("old-type"), view.terms().get(1).employmentType());

        assertEquals("ref_item.unknown", assertThrows(FuhitoException.class, () -> service.changeTerms(id,
                new TermsChange(LocalDate.parse("2027-04-01"), null, TestCodes.gradeCode("retired-grade"), null, null,
                null))).errorCode());
    }

    @Test
    void rejectsABadChangeOfTermsAndWritesNothing() {
        PeriodOfServiceId id = service.startPeriodOfService(minimalRequest("alice",
                LocalDate.parse("2026-04-01"))).periodOfService().id();

        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.changeTerms(id, null)).errorCode());
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class,
                () -> service.changeTerms(id, statusChange(null, EmploymentStatus.ACTIVE)))
                        .errorCode());
        assertEquals("period_of_service.not_found", assertThrows(FuhitoException.class,
                () -> service.changeTerms(periodOfServiceId("nope"),
                        statusChange(LocalDate.parse("2026-10-01"), EmploymentStatus.ACTIVE))).errorCode());
        assertEquals("invalid.percent", assertThrows(FuhitoException.class, () -> service.changeTerms(id,
                new TermsChange(LocalDate.parse("2026-10-01"), null, null, null, new BigDecimal("0"),
                null))).errorCode());
        assertEquals(List.of("2026-04-01 null ACTIVE"), statusesOf(service.getPeriodOfService(id)));
    }

    @Test
    void aTransferEndsOnePeriodOfServiceAndStartsTheNextWithWhatHoldsOnTheDate() {
        createItem(RefKind.EMPLOYMENT_TYPE, "full-time", true);
        createItem(RefKind.END_REASON, "transfer", true);
        PeriodOfServiceId old = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"), LocalDate.parse("2030-04-01"), TestIds.staffNumber("Y-1001"),
                TestCodes.employmentTypeCode("full-time"), null, null, null,
                new BigDecimal("80"), LocalDate.parse("2030-03-31"), Map.of("desk", "3F"), externalId("HR-1"),
                sourceSystem("hr"),
                COMPANY_Y)).periodOfService().id();
        service.changeTerms(old, statusChange(LocalDate.parse("2029-04-01"), EmploymentStatus.ON_LEAVE));
        insertAssignment(assignmentRowId("ward-row"), assignmentId("ward"), old, "2020-04-01", null);
        insertAssignment(assignmentRowId("past-row"), assignmentId("past"), old, "2020-04-01", "2025-04-01");
        insertAssignment(assignmentRowId("future-row"), assignmentId("future"), old, "2028-04-01", null);
        lines.insertNew(new ReportingLine(lineId("solid"), assignmentId("ward"), BOB, userId("bob"),
                ReportingLine.LineKind.SOLID, new ValidPeriod(LocalDate.of(2020, 4, 1), LocalDate.of(2029, 4, 1)), 1));
        lines.insertNew(new ReportingLine(lineId("old-line"), assignmentId("ward"), BOB, userId("bob"),
                ReportingLine.LineKind.DOTTED, new ValidPeriod(LocalDate.of(2020, 4, 1), LocalDate.of(2021, 4, 1)), 1));

        TransferService.Transfer transfer = transferService.transferPeriodOfService(old,
                new TransferRequest(COMPANY_X, LocalDate.parse("2027-04-01"), TestIds.staffNumber("X-2040"),
                TestCodes.endReasonCode("transfer")));

        PeriodOfService ended = transfer.ended().periodOfService();
        assertEquals(LocalDate.of(2027, 4, 1), ended.period().to());
        assertEquals(Employer.legalEntity(COMPANY_Y), ended.employer());
        assertEquals(TestCodes.endReasonCode("transfer"), transfer.ended().endReason());
        PeriodOfService started = transfer.started().periodOfService();
        assertEquals(ALICE, started.personId());
        assertEquals(Employer.legalEntity(COMPANY_X), started.employer());
        assertEquals(TestIds.staffNumber("X-2040"), started.staffNumber());
        assertEquals(old, started.continuesPeriodOfServiceId());
        assertNull(started.source());
        assertEquals(List.of(),
                externalIds.ofResource(started.id()));
        // The new period of service lasts as long as the old one would have. It keeps the leave that was stored for
        // 2029.
        assertEquals(new ValidPeriod(LocalDate.of(2027, 4, 1), LocalDate.of(2030, 4, 1)), started.period());
        assertEquals(List.of("2027-04-01 2029-04-01 ACTIVE", "2029-04-01 2030-04-01 ON_LEAVE"),
                statusesOf(transfer.started()));
        assertEquals(TestCodes.employmentTypeCode("full-time"), transfer.started().terms().getFirst().employmentType());
        EmploymentTerms terms = store.termsOf(started.id()).getFirst();
        assertEquals(new BigDecimal("80"), terms.workPercent());
        assertEquals(LocalDate.of(2030, 3, 31), terms.contractEndDate());
        assertEquals(Map.of("desk", "3F"), terms.attributes());

        // The assignment of the date and the one for 2028 move over. The one that ended in 2025 stays.
        assertEquals(2, transfer.assignmentIds().size());
        Assignment moved = assignments.rowsOf(transfer.assignmentIds().get(0)).getFirst();
        assertEquals(started.id(), moved.periodOfServiceId());
        assertEquals(unitId("unit"), moved.orgUnitId());
        assertEquals(ValidPeriod.startingAt(LocalDate.of(2027, 4, 1)), moved.period());
        assertEquals(ValidPeriod.startingAt(LocalDate.of(2028, 4, 1)),
                assignments.rowsOf(transfer.assignmentIds().get(1)).getFirst().period());
        assertEquals(LocalDate.of(2027, 4, 1), assignments.rowsOf(assignmentId("ward")).getFirst().period().to());
        assertEquals(List.of(), assignments.rowsOf(assignmentId("future")));
        assertEquals(1, assignments.rowsOf(assignmentId("past")).size());

        // The line of the date moves over with its own end. The line that ended in 2021 stays.
        assertEquals(1, transfer.reportingLines().size());
        ReportingLine line = transfer.reportingLines().getFirst();
        assertEquals(transfer.assignmentIds().get(0), line.assignmentId());
        assertEquals(BOB, line.managerPersonId());
        assertEquals(ReportingLine.LineKind.SOLID, line.kind());
        assertEquals(new ValidPeriod(LocalDate.of(2027, 4, 1), LocalDate.of(2029, 4, 1)), line.period());
        assertEquals(LocalDate.of(2027, 4, 1), lines.findById(lineId("solid")).orElseThrow().period().to());
    }

    @Test
    void aMergerMovesEveryPersonOfOneEmployerToAnother() {
        PeriodOfServiceId alice = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"), null, TestIds.staffNumber("1001"), null, null, null, null, null, null,
                null, null,
                COMPANY_Y)).periodOfService().id();
        PeriodOfServiceId bob = service.startPeriodOfService(new NewPeriodOfService(BOB, LocalDate.parse("2021-04-01"),
                null, TestIds.staffNumber("1002"), null, null, null, null, null, null, null, null,
                COMPANY_Y)).periodOfService().id();
        // These stay. One left before the date, one starts on the date, and one has another employer.
        PeriodOfServiceId left = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2010-04-01"), LocalDate.parse("2015-04-01"), TestIds.staffNumber("0900"), null, null,
                null, null, null,
                null, null, null, COMPANY_Y)).periodOfService().id();
        PeriodOfServiceId starting = service.startPeriodOfService(new NewPeriodOfService(personId("carol"),
                LocalDate.parse("2027-04-01"), null, TestIds.staffNumber("1003"), null, null, null, null, null, null,
                null, null,
                COMPANY_Y)).periodOfService().id();
        PeriodOfServiceId elsewhere = service.startPeriodOfService(new NewPeriodOfService(BOB,
                LocalDate.parse("2020-04-01"), null, TestIds.staffNumber("5000"), null, null, null, null, null, null,
                null, null,
                COMPANY_Z)).periodOfService().id();

        List<TransferService.Transfer> transfers = transferService.transferAll(new TransferAllRequest(
                COMPANY_Y, COMPANY_X, LocalDate.parse("2027-04-01"), null, true,
                Map.of(bob.value(), TestIds.staffNumber("X-2"))));

        assertEquals(List.of(alice, bob), transfers.stream().map(t -> t.ended().periodOfService().id()).toList());
        assertEquals(List.of(COMPANY_X, COMPANY_X),
                transfers.stream().map(t -> t.started().periodOfService().employer().legalEntityId()).toList());
        // Alice keeps her number, and Bob gets the one that the request names.
        assertEquals(List.of("1001", "X-2"),
                transfers.stream().map(t -> t.started().periodOfService().staffNumber()).map(StaffNumber::textOf)
                        .toList());
        for (PeriodOfServiceId untouched : List.of(left, starting, elsewhere)) {
            assertEquals(store.periodsOfService.get(untouched).period(),
                    service.getPeriodOfService(untouched).periodOfService()
                    .period());
        }
        assertNull(store.periodsOfService.get(starting).period().to());
        assertEquals(7, store.periodsOfService.size());

        // Without the wish to keep them, the people get no staff number.
        PeriodOfServiceId carol = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2028-04-01"), null, TestIds.staffNumber("7001"), null, null, null, null, null, null,
                null, null,
                COMPANY_Z)).periodOfService().id();
        assertNull(transferService.transferAll(new TransferAllRequest(COMPANY_Z, COMPANY_W,
                LocalDate.parse("2029-04-01"), null,
                false, null)).stream().filter(t -> t.ended().periodOfService().id().equals(carol)).findFirst()
                .orElseThrow().started().periodOfService().staffNumber());
    }

    @Test
    void aMergerIsRejectedAsAWholeWhenOnePartCannotHappen() {
        PeriodOfServiceId alice = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"), null, TestIds.staffNumber("1001"), null, null, null, null, null, null,
                null, null,
                COMPANY_Y)).periodOfService().id();
        service.startPeriodOfService(new NewPeriodOfService(BOB, LocalDate.parse("2020-04-01"), null,
                TestIds.staffNumber("1001"), null, null, null, null, null, null, null, null, COMPANY_X));

        assertEquals("employment.staff_number_taken", assertThrows(FuhitoException.class,
                () -> transferService.transferAll(new TransferAllRequest(COMPANY_Y, COMPANY_X,
                LocalDate.parse("2027-04-01"), null,
                        true, null))).errorCode());
        assertEquals("period_of_service.not_transferred", assertThrows(FuhitoException.class,
                () -> transferService.transferAll(new TransferAllRequest(COMPANY_Y, COMPANY_X,
                LocalDate.parse("2027-04-01"), null,
                        false, Map.of("nope", TestIds.staffNumber("1"))))).errorCode());
        // An earlier part of the same merger takes the number first.
        PeriodOfServiceId bob = service.startPeriodOfService(new NewPeriodOfService(BOB, LocalDate.parse("2021-04-01"),
                null, TestIds.staffNumber("1002"), null, null, null, null, null, null, null, null,
                COMPANY_Y)).periodOfService().id();
        assertEquals("employment.staff_number_taken", assertThrows(FuhitoException.class,
                () -> transferService.transferAll(new TransferAllRequest(COMPANY_Y, COMPANY_W,
                LocalDate.parse("2027-04-01"), null,
                        false,
                        Map.of(alice.value(), TestIds.staffNumber("W-1"), bob.value(),
                        TestIds.staffNumber("W-1"))))).errorCode());
        assertEquals("invalid.required", assertThrows(FuhitoException.class,
                () -> transferService.transferAll(new TransferAllRequest(null, COMPANY_X,
                LocalDate.parse("2027-04-01"), null, false,
                        null))).errorCode());
        assertEquals("invalid.required", assertThrows(FuhitoException.class,
                () -> transferService.transferAll(new TransferAllRequest(COMPANY_Y, null,
                LocalDate.parse("2027-04-01"), null, false,
                        null))).errorCode());
        // Nobody of an employer with no period of service moves, and that is no error.
        assertEquals(List.of(),
                transferService.transferAll(new TransferAllRequest(COMPANY_Q, COMPANY_X,
                LocalDate.parse("2027-04-01"), null, false, null)));
        assertNull(store.periodsOfService.get(alice).period().to());
        // Such a merger still checks its values.
        assertEquals("period_of_service.same_employer", assertThrows(FuhitoException.class,
                () -> transferService.transferAll(new TransferAllRequest(COMPANY_Q, COMPANY_Q,
                LocalDate.parse("2027-04-01"), null,
                        false, null))).errorCode());
        createItem(RefKind.END_REASON, "closed", false);
        for (String reason : List.of("nope", "closed")) {
            assertEquals("ref_item.unknown", assertThrows(FuhitoException.class,
                    () -> transferService.transferAll(new TransferAllRequest(COMPANY_Q, COMPANY_X,
                    LocalDate.parse("2027-04-01"),
                            TestCodes.endReasonCode(reason), false, null))).errorCode(), reason);
        }
    }

    @Test
    void aMergerFailsForAPersonWhoIsAtBothEmployers() {
        service.startPeriodOfService(new NewPeriodOfService(ALICE, LocalDate.parse("2020-04-01"), null,
                TestIds.staffNumber("1001"), null, null, null, null, null, null, null, null, COMPANY_Y));
        PeriodOfServiceId atX = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2021-04-01"), null, TestIds.staffNumber("2001"), null, null, null, null, null, null,
                null, null,
                COMPANY_X)).periodOfService().id();

        FuhitoException e = assertThrows(FuhitoException.class,
                () -> transferService.transferAll(new TransferAllRequest(COMPANY_Y, COMPANY_X,
                LocalDate.parse("2027-04-01"), null,
                        true, null)));
        assertEquals("period_of_service.overlap", e.errorCode());
        assertEquals(Map.of("id", atX.value()), e.messageParams());
        assertEquals(2, store.periodsOfService.size());
    }


    @Test
    void aTransferIsRejectedWhenItCannotHappen() {
        PeriodOfServiceId old = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"), LocalDate.parse("2030-04-01"), TestIds.staffNumber("1001"), null, null,
                null, null, null,
                null, null, null, COMPANY_Y)).periodOfService().id();
        service.startPeriodOfService(new NewPeriodOfService(BOB, LocalDate.parse("2020-04-01"), null,
                TestIds.staffNumber("2040"), null, null, null, null, null, null, null, null, COMPANY_X));

        assertEquals("period_of_service.same_employer", assertThrows(FuhitoException.class,
                () -> transferService.transferPeriodOfService(old,
                        new TransferRequest(COMPANY_Y, LocalDate.parse("2027-04-01"), null, null)))
                        .errorCode());
        assertEquals("employment.staff_number_taken", assertThrows(FuhitoException.class,
                () -> transferService.transferPeriodOfService(old,
                        new TransferRequest(COMPANY_X, LocalDate.parse("2027-04-01"), TestIds.staffNumber("2040"),
                        null))).errorCode());
        // The person must be employed on the day before and on the date.
        for (LocalDate date : List.of(LocalDate.parse("2020-04-01"), LocalDate.parse("2019-04-01"),
                LocalDate.parse("2030-04-01"))) {
            assertEquals("period_of_service.not_valid_on", assertThrows(FuhitoException.class,
                    () -> transferService.transferPeriodOfService(old,
                            new TransferRequest(COMPANY_X, date, null, null)))
                            .errorCode(), date.toString());
        }
        assertEquals("invalid.required", assertThrows(FuhitoException.class,
                () -> transferService.transferPeriodOfService(old, new TransferRequest(null,
                LocalDate.parse("2027-04-01"), null, null)))
                        .errorCode());
        assertEquals("period_of_service.not_found", assertThrows(FuhitoException.class,
                () -> transferService.transferPeriodOfService(periodOfServiceId("nope"),
                        new TransferRequest(COMPANY_X, LocalDate.parse("2027-04-01"), null, null))).errorCode());
        assertEquals(2, store.periodsOfService.size());
        assertEquals(LocalDate.of(2030, 4, 1), store.periodsOfService.get(old).period().to());
    }

    @Test
    void aMoveThatIsPlannedAfterATransferStaysAMoveBetweenTheCopies() {
        PeriodOfServiceId old = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"), null, null, null, null, null, null, null, null, null, null,
                COMPANY_Y)).periodOfService().id();
        insertAssignment(assignmentRowId("first-row"), assignmentId("first"), old, "2020-04-01", "2027-07-01");
        // The move to the ward is planned for July, and the transfer comes in April.
        assignments.insertNew(new Assignment(assignmentRowId("moved-row"), assignmentId("moved"), old, unitId("ward"),
                ValidPeriod.startingAt(LocalDate.of(2027, 7, 1)), null, null, null, itemId("home"), itemId("cc"), false,
                false, null, 0, Map.of(), sourceSystem("hr"), 1));
        externalIds.insertNew(new ExternalIdRow(externalIdRowId("x-moved"),
                assignmentId("moved"), sourceSystem("hr"), externalId("M-1"), 1));

        TransferService.Transfer transfer = transferService.transferPeriodOfService(old,
                new TransferRequest(COMPANY_Z, LocalDate.parse("2027-04-01"), null, null));

        AssignmentId first = transfer.assignmentIds().get(0);
        Assignment moved = assignments.rowsOf(transfer.assignmentIds().get(1)).getFirst();
        // Each copy starts on the end of the one before it, in the old period of service or in the new one.
        assignments.periodsOfService = store;
        Map<AssignmentId, List<AssignmentId>> ended = new HashMap<>();
        assignments.endedOnStart(List.of(first, moved.assignmentId())).forEach((id, rows) -> ended.put(id,
                rows.stream().map(Assignment::assignmentId).toList()));
        assertEquals(Map.of(first, List.of(assignmentId("first")), moved.assignmentId(), List.of(first)), ended);
        // The old assignment of July is gone, so its copy takes its IDs of other systems.
        assertEquals(List.of(), assignments.rowsOf(assignmentId("moved")));
        assertEquals(Optional.of(moved.assignmentId().value()),
                externalIds.idOf(ExternalIdRow.ResourceKind.ASSIGNMENT, "hr", "M-1"));
        assertEquals(List.of(),
                externalIds.ofResource(assignmentId("moved")));
        // A transfer keeps the work location and the cost center.
        assertEquals(itemId("home"), moved.workLocationId());
        assertEquals(itemId("cc"), moved.costCenterId());
        assertEquals(sourceSystem("hr"), moved.source());
        assertEquals(List.of(), externalIds.ofResource(first));
    }

    @Test
    void aLineAndARoleThatTheTransferRemovesGiveTheirIdsToTheirCopies() {
        PeriodOfServiceId old = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"), null, null, null, null, null, null, null, null, null, null,
                COMPANY_Y)).periodOfService().id();
        insertAssignment(assignmentRowId("ward-row"), assignmentId("ward"), old, "2020-04-01", null);
        lines.insertNew(new ReportingLine(lineId("held"), assignmentId("ward"), BOB, userId("bob"),
                ReportingLine.LineKind.SOLID, ValidPeriod.startingAt(LocalDate.of(2020, 4, 1)), 1));
        lines.insertNew(new ReportingLine(lineId("planned"), assignmentId("ward"), BOB, userId("bob"),
                ReportingLine.LineKind.DOTTED, ValidPeriod.startingAt(LocalDate.of(2027, 7, 1)), 1));
        roles.insertNew(new UnitRole(unitRoleId("holds"), old, ALICE, userId("alice"), unitId("unit"),
                itemId("approver"), false, ValidPeriod.startingAt(LocalDate.of(2020, 4, 1)), 1));
        roles.insertNew(new UnitRole(unitRoleId("starts"), old, ALICE, userId("alice"), unitId("unit"),
                itemId("approver"), false, ValidPeriod.startingAt(LocalDate.of(2027, 4, 1)), 1));
        externalIds.insertNew(new ExternalIdRow(externalIdRowId("x-held"),
                lineId("held"), sourceSystem("hr"), externalId("L-1"), 1));
        externalIds.insertNew(new ExternalIdRow(externalIdRowId("x-planned"),
                lineId("planned"), sourceSystem("hr"), externalId("L-2"), 1));
        externalIds.insertNew(new ExternalIdRow(externalIdRowId("x-holds"),
                unitRoleId("holds"), sourceSystem("hr"), externalId("R-1"), 1));
        externalIds.insertNew(new ExternalIdRow(externalIdRowId("x-starts"),
                unitRoleId("starts"), sourceSystem("hr"), externalId("R-2"), 1));

        TransferService.Transfer transfer = transferService.transferPeriodOfService(old,
                new TransferRequest(COMPANY_Z, LocalDate.parse("2027-04-01"), null, null));

        List<ReportingLineId> lineCopies = transfer.reportingLines().stream().map(ReportingLine::id).toList();
        List<UnitRoleId> roleCopies = transfer.unitRoles().stream().map(view -> view.role().id()).toList();
        // A line and a role that hold before the date are only ended. They keep their IDs, and their copies get none.
        assertEquals(Optional.of(lineId("held").value()),
                externalIds.idOf(ExternalIdRow.ResourceKind.REPORTING_LINE, "hr", "L-1"));
        assertEquals(Optional.of(unitRoleId("holds").value()),
                externalIds.idOf(ExternalIdRow.ResourceKind.UNIT_ROLE, "hr", "R-1"));
        assertEquals(List.of(),
                externalIds.ofResource(lineCopies.get(0)));
        assertEquals(List.of(), externalIds.ofResource(roleCopies.get(0)));
        // The end removes the ones that start on the date or later, so their copies take their IDs.
        assertTrue(lines.findById(lineId("planned")).isEmpty());
        assertTrue(roles.findById(unitRoleId("starts")).isEmpty());
        assertEquals(new ExternalIdRow(externalIdRowId("x-planned"),
                lineCopies.get(1), sourceSystem("hr"), externalId("L-2"), 2),
                externalIds.findByExternalId(ExternalIdRow.ResourceKind.REPORTING_LINE, sourceSystem("hr"),
                externalId("L-2")).orElseThrow());
        assertEquals(new ExternalIdRow(externalIdRowId("x-starts"),
                roleCopies.get(1), sourceSystem("hr"), externalId("R-2"), 2),
                externalIds.findByExternalId(ExternalIdRow.ResourceKind.UNIT_ROLE, sourceSystem("hr"),
                externalId("R-2")).orElseThrow());
        // Each old record that the end changed gets a write of its own.
        assertEquals(List.of(assignmentId("ward")), transfer.cut().assignmentIds());
        assertEquals(List.of("DELETE fuhito/unit-roles/" + unitRoleId("starts"),
                "UPDATE fuhito/unit-roles/" + unitRoleId("holds") + "/end",
                "DELETE fuhito/reporting-lines/" + lineId("planned"),
                "UPDATE fuhito/reporting-lines/" + lineId("held") + "/end"), describeWrites(transfer.cut()));
    }

    // A write of a record that an end changed, by its operation and its path.
    private static List<String> describeWrites(CutRecords cut) {
        return cut.others().stream().map(write -> (write.isRemoval() ? "DELETE " : "UPDATE ") + write.resourcePath())
                .toList();
    }

    @Test
    void anEndGivesTheRecordsOfThePeriodOfServiceThatItEndsOrRemoves() {
        PeriodOfServiceId id = service.startPeriodOfService(minimalRequest("alice",
                LocalDate.parse("2026-04-01"))).periodOfService().id();
        insertAssignment(assignmentRowId("open-row"), assignmentId("open"), id, "2026-04-01", null);
        insertAssignment(assignmentRowId("later-row"), assignmentId("later"), id, "2028-04-01", null);
        insertAssignment(assignmentRowId("ended-row"), assignmentId("ended"), id, "2026-04-01", "2026-10-01");
        lines.insertNew(new ReportingLine(lineId("held"), assignmentId("open"), BOB, userId("bob"),
                ReportingLine.LineKind.SOLID, ValidPeriod.startingAt(LocalDate.of(2026, 4, 1)), 1));
        lines.insertNew(new ReportingLine(lineId("planned"), assignmentId("open"), BOB, userId("bob"),
                ReportingLine.LineKind.DOTTED, ValidPeriod.startingAt(LocalDate.of(2027, 4, 1)), 1));
        lines.insertNew(new ReportingLine(lineId("of-later"), assignmentId("later"), BOB, userId("bob"),
                ReportingLine.LineKind.SOLID, ValidPeriod.startingAt(LocalDate.of(2028, 4, 1)), 1));
        lines.insertNew(new ReportingLine(lineId("past"), assignmentId("ended"), BOB, userId("bob"),
                ReportingLine.LineKind.SOLID, new ValidPeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 10, 1)), 1));
        roles.insertNew(new UnitRole(unitRoleId("holds"), id, ALICE, userId("alice"), unitId("unit"),
                itemId("approver"), false, ValidPeriod.startingAt(LocalDate.of(2026, 4, 1)), 1));
        roles.insertNew(new UnitRole(unitRoleId("starts"), id, ALICE, userId("alice"), unitId("unit"),
                itemId("approver"), false, ValidPeriod.startingAt(LocalDate.of(2027, 4, 1)), 1));
        roles.insertNew(new UnitRole(unitRoleId("held"), id, ALICE, userId("alice"), unitId("unit"), itemId("approver"),
                false, new ValidPeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 10, 1)), 1));

        CutRecords cut = service.endPeriodOfService(id, LocalDate.parse("2027-04-01"), null).cut();

        // What ended before the date stays as it is, and gets no write.
        assertEquals(List.of(assignmentId("open")), cut.assignmentIds());
        assertEquals(List.of("DELETE fuhito/unit-roles/" + unitRoleId("starts"),
                "UPDATE fuhito/unit-roles/" + unitRoleId("holds") + "/end",
                "DELETE fuhito/reporting-lines/" + lineId("planned"),
                "UPDATE fuhito/reporting-lines/" + lineId("held") + "/end",
                "DELETE fuhito/reporting-lines/" + lineId("of-later"),
                "DELETE fuhito/assignments/" + assignmentId("later")), describeWrites(cut));
        // A later end changes no record.
        assertEquals(CutRecords.NONE, service.endPeriodOfService(id, LocalDate.parse("2029-04-01"), null).cut());
    }

    private Assignment insertAssignment(AssignmentRowId rowId, AssignmentId assignmentId,
            PeriodOfServiceId periodOfServiceId, String from, String to) {
        Assignment row = new Assignment(rowId, assignmentId, periodOfServiceId, unitId("unit"), new ValidPeriod(
                LocalDate.parse(from), to == null ? null : LocalDate.parse(to)), null, null, null, null, null, false,
                false, null, 0, Map.of(), null, 1);
        assignments.insertNew(row);
        return row;
    }

    private List<String> assignmentPeriods() {
        return assignments.rows.stream()
                .map(r -> assignmentRowName(r.rowId()) + " " + r.period().from() + " " + r.period().to())
                .sorted()
                .toList();
    }

    @Test
    void leavingEndsThePeriodOfServiceItsTermsAndItsAssignments() {
        RefItem resignation = createItem(RefKind.END_REASON, "resignation", true);
        PeriodOfServiceId id = service.startPeriodOfService(minimalRequest("alice",
                LocalDate.parse("2026-04-01"))).periodOfService().id();
        service.changeTerms(id, statusChange(LocalDate.parse("2026-10-01"), EmploymentStatus.ON_LEAVE));
        service.changeTerms(id, statusChange(LocalDate.parse("2028-04-01"), EmploymentStatus.ACTIVE));
        insertAssignment(assignmentRowId("open"), assignmentId("a1"), id, "2026-04-01", null);
        insertAssignment(assignmentRowId("ended-before"), assignmentId("a2"), id, "2026-04-01", "2026-10-01");
        insertAssignment(assignmentRowId("ends-later"), assignmentId("a3"), id, "2026-04-01", "2029-04-01");
        insertAssignment(assignmentRowId("changed-1"), assignmentId("a4"), id, "2026-04-01", "2027-10-01");
        insertAssignment(assignmentRowId("changed-2"), assignmentId("a4"), id, "2027-10-01", null);
        insertAssignment(assignmentRowId("future"), assignmentId("a5"), id, "2028-04-01", null);
        PeriodOfServiceId other = service.startPeriodOfService(minimalRequest("bob",
                LocalDate.parse("2026-04-01"))).periodOfService().id();
        insertAssignment(assignmentRowId("other"), assignmentId("a6"), other, "2026-04-01", null);

        PeriodOfServiceView view = service.endPeriodOfService(id, LocalDate.parse("2027-04-01"),
                TestCodes.endReasonCode("resignation")).view();

        assertEquals(new ValidPeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 4, 1)), view.periodOfService().period(
                ));
        assertEquals(resignation.id(), view.periodOfService().endReasonId());
        assertEquals(TestCodes.endReasonCode("resignation"), view.endReason());
        assertEquals(List.of("2026-04-01 2026-10-01 ACTIVE", "2026-10-01 2027-04-01 ON_LEAVE"), statusesOf(view));
        assertEquals(List.of(
                "changed-1 2026-04-01 2027-04-01",
                "ended-before 2026-04-01 2026-10-01",
                "ends-later 2026-04-01 2027-04-01",
                "open 2026-04-01 2027-04-01",
                "other 2026-04-01 null"), assignmentPeriods());
    }

    @Test
    void aLaterEndExtendsAFixedTermPeriodOfServiceAndItsLastTerms() {
        PeriodOfServiceId id = service.startPeriodOfService(new NewPeriodOfService(ALICE, LocalDate.parse("2026-04-01"),
                LocalDate.parse("2027-04-01"), null, null,
                null, null, null, null, null, null)).periodOfService().id();
        service.changeTerms(id, statusChange(LocalDate.parse("2026-10-01"), EmploymentStatus.ON_LEAVE));
        insertAssignment(assignmentRowId("bound"), assignmentId("a1"), id, "2026-04-01", "2027-04-01");

        PeriodOfServiceView view = service.endPeriodOfService(id, LocalDate.parse("2028-04-01"), null).view();

        assertEquals(LocalDate.of(2028, 4, 1), view.periodOfService().period().to());
        assertNull(view.endReason());
        assertEquals(List.of("2026-04-01 2026-10-01 ACTIVE", "2026-10-01 2028-04-01 ON_LEAVE"), statusesOf(view));
        // Assignments are not extended.
        assertEquals(List.of("bound 2026-04-01 2027-04-01"), assignmentPeriods());
    }

    @Test
    void removingTheEndTakesBackAResignation() {
        createItem(RefKind.END_REASON, "resignation", true);
        PeriodOfServiceId id = service.startPeriodOfService(minimalRequest("alice",
                LocalDate.parse("2026-04-01"))).periodOfService().id();
        insertAssignment(assignmentRowId("open"), assignmentId("a1"), id, "2026-04-01", null);
        service.endPeriodOfService(id, LocalDate.parse("2027-04-01"), TestCodes.endReasonCode("resignation"));

        PeriodOfServiceView view = service.removeEnd(id);

        assertNull(view.periodOfService().period().to());
        assertNull(view.periodOfService().endReasonId());
        assertEquals(List.of("2026-04-01 null ACTIVE"), statusesOf(view));
        assertEquals(List.of("open 2026-04-01 2027-04-01"), assignmentPeriods());
        assertEquals("period_of_service.not_found",
                assertThrows(FuhitoException.class, () -> service.removeEnd(periodOfServiceId("nope"))).errorCode());
    }

    @Test
    void anEndDoesNotPassTheStartOfThePeriodOfServiceThatContinuesIt() {
        PeriodOfServiceId old = service.startPeriodOfService(minimalRequest("alice",
                LocalDate.parse("2026-04-01"))).periodOfService().id();
        PeriodOfServiceId next = transferService.transferPeriodOfService(old,
                new TransferRequest(COMPANY_X, LocalDate.parse("2027-04-01"), null, null))
                .started()
                .periodOfService().id();

        for (LocalDate date : List.of(LocalDate.parse("2027-04-02"), LocalDate.parse("2028-04-01"))) {
            FuhitoException e = assertThrows(FuhitoException.class, () -> service.endPeriodOfService(old, date, null));
            assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
            assertEquals("period_of_service.continues_holds", e.errorCode());
            assertEquals(Map.of("id", old.value(), "date", "2027-04-01"), e.messageParams());
        }
        assertEquals("period_of_service.continues_holds",
                assertThrows(FuhitoException.class, () -> service.removeEnd(old)).errorCode());
        assertEquals(LocalDate.of(2027, 4, 1), service.getPeriodOfService(old).periodOfService().period().to());

        // An end before the start of the next one leaves a gap, which is fine. So is an end on that start.
        assertEquals(LocalDate.of(2027, 3, 1),
                service.endPeriodOfService(old, LocalDate.parse("2027-03-01"), null).view().periodOfService().period()
                .to());
        assertEquals(LocalDate.of(2027, 4, 1),
                service.endPeriodOfService(old, LocalDate.parse("2027-04-01"), null).view().periodOfService().period()
                .to());
        // The next one is continued by none.
        assertEquals(LocalDate.of(2030, 4, 1),
                service.endPeriodOfService(next, LocalDate.parse("2030-04-01"), null).view().periodOfService().period()
                .to());
        assertNull(service.removeEnd(next).periodOfService().period().to());
    }

    @Test
    void aSecondEndMayKeepADeactivatedReason() {
        RefItem reason = createItem(RefKind.END_REASON, "old-reason", true);
        PeriodOfServiceId id = service.startPeriodOfService(minimalRequest("alice",
                LocalDate.parse("2026-04-01"))).periodOfService().id();
        service.endPeriodOfService(id, LocalDate.parse("2027-04-01"), TestCodes.endReasonCode("old-reason"));
        refItems.updateExisting(
                new RefItem(reason.id(), RefKind.END_REASON, TestIds.anyRefItemCode("old-reason"),
                ItemNames.localizedEnglish("old"), 0, Map.of(), false));

        assertEquals(TestCodes.endReasonCode("old-reason"),
                service.endPeriodOfService(id, LocalDate.parse("2027-03-01"),
                TestCodes.endReasonCode("old-reason")).view().endReason());
        assertNull(service.endPeriodOfService(id, LocalDate.parse("2027-02-01"), null).view().endReason());
    }

    @Test
    void rejectsABadEnd() {
        createItem(RefKind.END_REASON, "retired-reason", false);
        PeriodOfServiceId id = service.startPeriodOfService(minimalRequest("alice",
                LocalDate.parse("2026-04-01"))).periodOfService().id();

        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> service.endPeriodOfService(id, null, null)).errorCode());
        assertEquals("period_of_service.not_found",
                assertThrows(FuhitoException.class, () -> service.endPeriodOfService(periodOfServiceId("nope"),
                LocalDate.parse("2027-04-01"), null))
                        .errorCode());
        for (LocalDate date : List.of(LocalDate.parse("2026-04-01"), LocalDate.parse("2026-03-01"))) {
            FuhitoException e = assertThrows(FuhitoException.class, () -> service.endPeriodOfService(id, date, null));
            assertEquals(FuhitoException.Reason.NOT_FOUND, e.failureReason());
            assertEquals("period_of_service.not_valid_on", e.errorCode());
        }
        for (String reason : new String[] {"nope", "retired-reason"}) {
            assertEquals("ref_item.unknown",
                    assertThrows(FuhitoException.class, () -> service.endPeriodOfService(id,
                    LocalDate.parse("2027-04-01"), TestCodes.endReasonCode(reason)))
                            .errorCode());
        }
        assertNull(service.getPeriodOfService(id).periodOfService().period().to());
    }

    @Test
    void rejectsAnUnknownPeriodOfService() {
        FuhitoException e = assertThrows(FuhitoException.class,
                () -> service.getPeriodOfService(periodOfServiceId("nope")));

        assertEquals(FuhitoException.Reason.NOT_FOUND, e.failureReason());
        assertEquals("period_of_service.not_found", e.errorCode());
    }

    @Test
    void readsAPeriodOfServiceWhoseReferenceItemWasRemoved() {
        RefItem type = createItem(RefKind.EMPLOYMENT_TYPE, "temporary", true);
        PeriodOfServiceId id = service.startPeriodOfService(new NewPeriodOfService(ALICE, LocalDate.parse("2026-04-01"),
                null, null, TestCodes.employmentTypeCode("temporary"), null, null, null, null, null,
                null)).periodOfService().id();
        refItems.deleteById(type.id());

        assertNull(service.getPeriodOfService(id).terms().getFirst().employmentType());
    }

    private static List<AssignmentId> propagatedIds(CutRecords cut) {
        cut.propagated().forEach(change -> assertEquals(DerivedValue.ASSIGNMENT_ENDED_ON_START, change.value()));
        return cut.propagated().stream().map(change -> new AssignmentId(change.resourceId())).toList();
    }

    // Alice has a second period of service, and its assignments start on the old and on the new end of the first one.
    @Test
    void anEndChangesTheListsOfTheAssignmentsOfAnotherPeriodOfServiceOfThePerson() {
        assignments.periodsOfService = store;
        PeriodOfServiceId first = service.startPeriodOfService(minimalRequest("alice",
                LocalDate.parse("2020-04-01"))).periodOfService().id();
        // A second contract at another employer.
        PeriodOfServiceId second = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"), null, null, null, null, null, null, null, null, null, null,
                COMPANY_B)).periodOfService().id();
        insertAssignment(assignmentRowId("ward-row"), assignmentId("ward"), first, "2020-04-01", "2028-04-01");
        insertAssignment(assignmentRowId("early-row"), assignmentId("early"), second, "2027-04-01", null);
        insertAssignment(assignmentRowId("next-row"), assignmentId("next"), second, "2028-04-01", null);
        insertAssignment(assignmentRowId("other-row"), assignmentId("other"),
                service.startPeriodOfService(minimalRequest("bob",
                LocalDate.parse("2020-04-01"))).periodOfService().id(),
                "2027-04-01", null);

        assertEquals(List.of(assignmentId("early"), assignmentId("next")),
                propagatedIds(service.endPeriodOfService(first, LocalDate.parse("2027-04-01"), null).cut()));
        assertEquals(List.of(2L, 2L, 1L), List.of(assignments.rowsOf(assignmentId("early")).getFirst().version(),
                assignments.rowsOf(assignmentId("next")).getFirst().version(),
                        assignments.rowsOf(assignmentId("other")).getFirst().version()));
    }

    // The copy of the transfer ends on the start of the assignment of the later period of service, as the old one did.
    @Test
    void aTransferGivesTheAssignmentThatStartsOnTheOldEndTheCopy() {
        assignments.periodsOfService = store;
        PeriodOfServiceId old = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"), LocalDate.parse("2028-04-01"), null, null, null, null, null, null, null,
                null, null, null, COMPANY_Y)).periodOfService().id();
        PeriodOfServiceId later = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2028-04-01"), null, null, null, null, null, null, null, null, null, null, null,
                COMPANY_Y)).periodOfService().id();
        insertAssignment(assignmentRowId("ward-row"), assignmentId("ward"), old, "2020-04-01", "2028-04-01");
        insertAssignment(assignmentRowId("next-row"), assignmentId("next"), later, "2028-04-01", null);

        TransferService.Transfer transfer = transferService.transferPeriodOfService(old,
                new TransferRequest(COMPANY_X, LocalDate.parse("2027-04-01"), null, null));

        assertEquals(List.of(assignmentId("next")), propagatedIds(transfer.cut()));
        assertEquals(transfer.assignmentIds(), assignments.endedOnStart(List.of(assignmentId("next")))
                .get(assignmentId("next")).stream()
                .map(Assignment::assignmentId).toList());
    }

    @Test
    void aWriteAsksForTheSystemThatItUses() {
        List<String> asked = new ArrayList<>();
        EmploymentService checking = service.withGuards(Guards.NONE.withCaller(source -> asked.add(source.value()),
                OrgUnitAccess.ANY));

        checking.startPeriodOfService(new NewPeriodOfService(ALICE, LocalDate.parse("2026-04-01"), null, null, null,
                null, null, null,
                null, externalId("E-1"), sourceSystem("hr")));
        checking.rememberingReads().startPeriodOfService(new NewPeriodOfService(BOB, LocalDate.parse("2026-04-01"),
                null, null, null,
                null, null, null, null, null, sourceSystem("sheet")));
        checking.newPeriodsOfService((source, value) -> Optional.empty()).startPeriodOfService(new NewPeriodOfService(
                BOB, LocalDate.parse("2027-04-01"), LocalDate.parse("2027-05-01"), null, null, null, null, null,
                null, externalId("E-2"), sourceSystem("payroll")), null);
        service.startPeriodOfService(new NewPeriodOfService(personId("carol"), LocalDate.parse("2028-04-01"),
                LocalDate.parse("2028-05-01"), null, null, null, null,
                null, null, externalId("E-3"), sourceSystem("budget")));

        assertEquals(List.of("hr", "sheet", "payroll"), asked);
    }

    @Test
    void aTransferGivesTheIdsToTheCopiesAndAsksForNoSystem() {
        List<String> asked = new ArrayList<>();
        PeriodOfServiceId old = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"), null, null, null, null, null, null, null, null, null, externalId("HR-1"),
                sourceSystem("hr"),
                COMPANY_Y)).periodOfService().id();
        insertAssignment(assignmentRowId("ward-row"), assignmentId("ward"), old, "2020-04-01", null);
        externalIds.insertNew(new ExternalIdRow(externalIdRowId("row-a"),
                assignmentId("ward"), sourceSystem("hr"), externalId("A-1"), 1));

        TransferService.Transfer transfer = service
                .withGuards(Guards.NONE.withCaller(source -> asked.add(source.value()), OrgUnitAccess.ANY))
                .transferService()
                .transferPeriodOfService(old,
                        new TransferRequest(COMPANY_X, LocalDate.parse("2027-04-01"), null,
                null));

        assertEquals(List.of(), asked);
        assertEquals(1, transfer.assignmentIds().size());
    }

    @Test
    void aMaskedPersonTakesNoStaffNumberNoReasonNoAttributeAndNoIdOfAPeriodOfService() {
        createItem(RefKind.LEAVE_REASON, "sick", true);
        createItem(RefKind.END_REASON, "resignation", true);
        PeriodOfServiceId old = service.startPeriodOfService(new NewPeriodOfService(ALICE,
                LocalDate.parse("2020-04-01"), null, null, null, null, null, null, null, null, null, null, null,
                COMPANY_Y)).periodOfService().id();
        EmploymentService guarding = service.withGuards(new MaskedOnly("alice").toGuards());

        assertEquals("alice staffNumber",
                MaskedOnly.refusedField(() -> guarding.startPeriodOfService(new NewPeriodOfService(ALICE,
                        LocalDate.parse("2030-04-01"), null, TestIds.staffNumber("N-1"), null, null, null, null, null,
                        null, null))));
        assertEquals("alice leaveReason",
                MaskedOnly.refusedField(() -> guarding.startPeriodOfService(new NewPeriodOfService(ALICE,
                        LocalDate.parse("2030-04-01"), null, null, null, null, EmploymentStatus.ON_LEAVE,
                        TestCodes.leaveReasonCode("sick"), null, null, null,
                        null, null))));
        assertEquals("alice attributes",
                MaskedOnly.refusedField(() -> guarding.startPeriodOfService(new NewPeriodOfService(ALICE,
                        LocalDate.parse("2030-04-01"), null, null, null, null, null, null, null, Map.of("desk", "3F"),
                        null, null,
                        null))));
        assertEquals("alice externalId",
                MaskedOnly.refusedField(() -> guarding.startPeriodOfService(new NewPeriodOfService(ALICE,
                        LocalDate.parse("2030-04-01"), null, null, null, null, null, null, null, externalId("E-1"),
                        sourceSystem("hr")))));
        // A change of the first date of the terms, and one of a later date.
        assertEquals("alice leaveReason", MaskedOnly.refusedField(() -> guarding.changeTerms(old,
                new TermsChange(LocalDate.parse("2020-04-01"), null, null, EmploymentStatus.ON_LEAVE,
                TestCodes.leaveReasonCode("sick"),
                null, null))));
        assertEquals("alice attributes", MaskedOnly.refusedField(() -> guarding.changeTerms(old,
                new TermsChange(LocalDate.parse("2021-04-01"), null, null, null, null, Map.of("desk", "3F")))));
        assertEquals("alice staffNumber",
                MaskedOnly.refusedField(() -> guarding.transferService()
                        .transferPeriodOfService(old,
                                new TransferRequest(COMPANY_X, LocalDate.parse("2027-04-01"),
                        TestIds.staffNumber("X-1"), null))));
        assertEquals("alice endReason",
                MaskedOnly.refusedField(() -> guarding.transferService().transferPeriodOfService(old,
                        new TransferRequest(COMPANY_X, LocalDate.parse("2027-04-01"), null,
                        TestCodes.endReasonCode("resignation")))));
        assertEquals("alice endReason",
                MaskedOnly.refusedField(() -> guarding.transferService().transferAll(new TransferAllRequest(COMPANY_Y,
                        COMPANY_X, LocalDate.parse("2027-04-01"), TestCodes.endReasonCode("resignation"), false,
                        null))));
        assertEquals("alice endReason",
                MaskedOnly.refusedField(() -> guarding.endPeriodOfService(old, LocalDate.parse("2027-04-01"),
                TestCodes.endReasonCode("resignation"))));

        // A write that gives none of them passes, and so does a write of another person.
        guarding.changeTerms(old, statusChange(LocalDate.parse("2021-04-01"), EmploymentStatus.ON_LEAVE));
        guarding.changeTerms(old, statusChange(LocalDate.parse("2021-04-01"), EmploymentStatus.ACTIVE));
        guarding.transferService()
                .transferPeriodOfService(old,
                        new TransferRequest(COMPANY_X, LocalDate.parse("2027-04-01"), null,
                null));
        guarding.startPeriodOfService(new NewPeriodOfService(BOB, LocalDate.parse("2030-04-01"), null,
                TestIds.staffNumber("N-2"), null, null, EmploymentStatus.ON_LEAVE, TestCodes.leaveReasonCode("sick"), null,
                Map.of("desk", "4F"), externalId("E-2"), sourceSystem("hr"), null));
        assertEquals(List.of(), store.employmentsWithStaffNumbers(List.of(TestIds.staffNumber("N-1"))));
        assertEquals(2, store.findByPerson(ALICE).size());
    }
}
