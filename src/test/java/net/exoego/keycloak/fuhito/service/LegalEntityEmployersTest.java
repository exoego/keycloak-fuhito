package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LegalEntityEmployersTest {

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private static final LocalDate DAY = LocalDate.of(2026, 4, 1);

    private final MemoryOrgUnitStore store = new MemoryOrgUnitStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final OrgUnitService orgUnits = new OrgUnitService(
            new OrgUnitStores(store, externalIds, new MemoryAssignmentStore(), refItems),
            Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC));
    private final LegalEntityEmployers employers = new LegalEntityEmployers(store, refItems);

    @BeforeEach
    void defineTheUnitTypes() {
        refItems.insertItem(MarkedItems.legalEntityType(itemId("type-company"), "company", "Company"));
        refItems.insertItem(RefItem
                .ofKind(itemId("type-ward"), RefKind.UNIT_TYPE, TestIds.anyRefItemCode("ward"),
                        ItemNames.localizedEnglish("Ward")));
        store.legalEntityTypes.add(itemId("type-company"));
    }

    private OrgUnitId createUnit(String name, String unitType, LocalDate validFrom) {
        return orgUnits.createOrgUnit(NewOrgUnit.startingOn(validFrom, TestIds.languageOf("ja"), jaNames(name))
                .withUnitType(TestCodes.unitTypeCode(unitType))).unit().id();
    }

    private OrgUnitId legalEntityOf(OrgUnitId requestedId, LocalDate date) {
        return employers.employerOf(requestedId, null, date).legalEntityId();
    }

    private FuhitoException rejectionOf(OrgUnitId requestedId, LocalDate date) {
        return rejectionOf(requestedId, null, date);
    }

    private FuhitoException rejectionOf(OrgUnitId requestedId, String externalEmployer, LocalDate date) {
        FuhitoException e = assertThrows(FuhitoException.class,
                () -> employers.employerOf(requestedId, TestCodes.externalEmployerCode(externalEmployer), date));
        assertEquals(FuhitoException.Reason.INVALID, e.failureReason());
        return e;
    }

    @Test
    void aPeriodOfServiceEndsByTheEndOfItsEmployer() {
        Employer open = Employer.legalEntity(createUnit("Open", "company", LocalDate.parse("2020-04-01")));
        OrgUnitId closingId = createUnit("Closing", "company", LocalDate.parse("2020-04-01"));
        Employer closing = Employer.legalEntity(closingId);
        orgUnits.endOrgUnit(closingId, LocalDate.parse("2027-04-01"));

        employers.requireCovers(open, ValidPeriod.startingAt(DAY));
        employers.requireCovers(closing, new ValidPeriod(DAY, LocalDate.of(2027, 4, 1)));
        for (ValidPeriod tooLong : List.of(ValidPeriod.startingAt(DAY), new ValidPeriod(DAY, LocalDate.of(2027, 4, 2)))) {
            FuhitoException e = assertThrows(FuhitoException.class, () -> employers.requireCovers(closing, tooLong));
            assertEquals("period_of_service.employer_ends", e.errorCode());
            assertEquals(Map.of("employerId", closingId.value(), "date", "2027-04-01"), e.messageParams());
        }
    }

    @Test
    void aRequestThatNamesNoEmployerGetsTheOnlyLegalEntity() {
        createUnit("Ward", "ward", LocalDate.parse("2020-04-01"));
        createUnit("Untyped", null, LocalDate.parse("2020-04-01"));
        assertEquals("period_of_service.no_legal_entity", rejectionOf(null, DAY).errorCode());

        OrgUnitId company = createUnit("Company", "company", LocalDate.parse("2020-04-01"));
        assertEquals(company, legalEntityOf(null, DAY));
        // The company does not exist yet on this date.
        assertEquals("period_of_service.no_legal_entity", rejectionOf(null, LocalDate.of(2019, 4, 1)).errorCode());

        createUnit("Second", "company", LocalDate.parse("2027-04-01"));
        assertEquals(company, legalEntityOf(null, DAY));
        assertEquals("period_of_service.employer_required", rejectionOf(null, LocalDate.of(2027, 4, 1)).errorCode());
    }

    @Test
    void aNamedEmployerMustBeALegalEntityOnTheDate() {
        OrgUnitId company = createUnit("Company", "company", LocalDate.parse("2020-04-01"));
        OrgUnitId second = createUnit("Second", "company", LocalDate.parse("2020-04-01"));
        OrgUnitId ward = createUnit("Ward", "ward", LocalDate.parse("2020-04-01"));
        OrgUnitId untyped = createUnit("Untyped", null, LocalDate.parse("2020-04-01"));

        assertEquals(company, legalEntityOf(company, DAY));
        assertEquals(second, legalEntityOf(second, DAY));
        FuhitoException notOne = rejectionOf(ward, DAY);
        assertEquals("period_of_service.employer_not_legal_entity", notOne.errorCode());
        assertEquals("Ward", notOne.messageParams().get("name"));
        assertEquals("period_of_service.employer_not_legal_entity", rejectionOf(untyped, DAY).errorCode());
        assertEquals("period_of_service.employer_unknown", rejectionOf(unitId("nope"), DAY).errorCode());
        assertEquals("period_of_service.employer_unknown", rejectionOf(company, LocalDate.of(2019, 4, 1)).errorCode());

        // The ward becomes a company of its own in 2027.
        orgUnits.changeDetails(ward,
                OrgUnitChange.startingOn(LocalDate.parse("2027-04-01"), TestIds.languageOf("ja"), jaNames("Ward Inc."))
                        .withUnitType(TestCodes.unitTypeCode("company")));
        assertEquals(ward, legalEntityOf(ward, LocalDate.of(2027, 4, 1)));
        assertEquals("period_of_service.employer_not_legal_entity",
                rejectionOf(ward, LocalDate.of(2027, 3, 31)).errorCode());
    }

    // The realm has no legal entity here, so the rule never looks at the org units for an external employer.
    @Test
    void aNamedExternalEmployerMustBeAnActiveItemOfItsKind() {
        refItems.insertItem(RefItem
                .ofKind(itemId("agency"), RefKind.EXTERNAL_EMPLOYER, TestIds.anyRefItemCode("staffing"),
                        ItemNames.localizedEnglish("Staffing")));
        refItems.insertItem(RefItem
                .ofKind(itemId("closed"), RefKind.EXTERNAL_EMPLOYER, TestIds.anyRefItemCode("closed"),
                        ItemNames.localizedEnglish("Closed"))
                .withActive(false));
        refItems.insertItem(RefItem
                .ofKind(itemId("grade"), RefKind.GRADE, TestIds.anyRefItemCode("g1"),
                        ItemNames.localizedEnglish("G1")));

        assertEquals(Employer.externalEmployer(itemId("agency")),
                employers.employerOf(null, TestCodes.externalEmployerCode("staffing"), DAY));
        FuhitoException unknown = rejectionOf(null, "nope", DAY);
        assertEquals("period_of_service.external_employer_unknown", unknown.errorCode());
        assertEquals(Map.of("externalEmployer", "nope"), unknown.messageParams());
        assertEquals("period_of_service.external_employer_unknown", rejectionOf(null, "g1", DAY).errorCode());
        FuhitoException inactive = rejectionOf(null, "closed", DAY);
        assertEquals("period_of_service.external_employer_inactive", inactive.errorCode());
        assertEquals(Map.of("externalEmployer", "closed"), inactive.messageParams());
        FuhitoException twice = rejectionOf(unitId("company"), "staffing", DAY);
        assertEquals("period_of_service.employer_twice", twice.errorCode());
        assertEquals(Map.of("externalEmployer", "staffing"), twice.messageParams());

        // An external employer has no end.
        employers.requireCovers(Employer.externalEmployer(itemId("agency")), ValidPeriod.startingAt(DAY));
    }
}
