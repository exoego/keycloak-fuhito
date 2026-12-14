package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.UnitNames.ja;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LegalEntityEmployersTest {

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private static final LocalDate DAY = LocalDate.of(2026, 4, 1);

    private final MemoryOrgUnitStore store = new MemoryOrgUnitStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final OrgUnitService orgUnits = new OrgUnitService(store, externalIds, new MemoryAssignmentStore(), refItems,
            Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC));
    private final LegalEntityEmployers employers = new LegalEntityEmployers(store, refItems);

    @BeforeEach
    void defineTheUnitTypes() {
        refItems.insert(new RefItem("type-company", RefKind.UNIT_TYPE, "company", ItemNames.of("Company"), 0, Map.of(),
                true, true));
        refItems.insert(new RefItem("type-ward", RefKind.UNIT_TYPE, "ward", ItemNames.of("Ward"), 0, Map.of(), true));
        store.legalEntityTypes.add("type-company");
    }

    private String unit(String name, String unitType, String validFrom) {
        return orgUnits.create(new NewOrgUnit(null, "ja", ja(name), unitType, null, validFrom, null,
                null, null, null)).unit().id();
    }

    private String legalEntityOf(String requestedId, LocalDate date) {
        return employers.of(requestedId, null, date).legalEntityId();
    }

    private FuhitoException rejected(String requestedId, LocalDate date) {
        return rejected(requestedId, null, date);
    }

    private FuhitoException rejected(String requestedId, String externalEmployer, LocalDate date) {
        FuhitoException e = assertThrows(FuhitoException.class,
                () -> employers.of(requestedId, externalEmployer, date));
        assertEquals(FuhitoException.Reason.INVALID, e.failureReason());
        return e;
    }

    @Test
    void aPeriodOfServiceEndsByTheEndOfItsEmployer() {
        Employer open = Employer.legalEntity(unit("Open", "company", "2020-04-01"));
        String closingId = unit("Closing", "company", "2020-04-01");
        Employer closing = Employer.legalEntity(closingId);
        orgUnits.end(closingId, "2027-04-01");

        employers.requireCovers(open, ValidPeriod.startingAt(DAY));
        employers.requireCovers(closing, new ValidPeriod(DAY, LocalDate.of(2027, 4, 1)));
        for (ValidPeriod tooLong : List.of(ValidPeriod.startingAt(DAY), new ValidPeriod(DAY, LocalDate.of(2027, 4, 2)))) {
            FuhitoException e = assertThrows(FuhitoException.class, () -> employers.requireCovers(closing, tooLong));
            assertEquals("period_of_service.employer_ends", e.errorCode());
            assertEquals(Map.of("employerId", closingId, "date", "2027-04-01"), e.messageParams());
        }
    }

    @Test
    void aRequestThatNamesNoEmployerGetsTheOnlyLegalEntity() {
        unit("Ward", "ward", "2020-04-01");
        unit("Untyped", null, "2020-04-01");
        assertEquals("period_of_service.no_legal_entity", rejected(null, DAY).errorCode());

        String company = unit("Company", "company", "2020-04-01");
        assertEquals(company, legalEntityOf(null, DAY));
        // The company does not exist yet on this date.
        assertEquals("period_of_service.no_legal_entity", rejected(null, LocalDate.of(2019, 4, 1)).errorCode());

        unit("Second", "company", "2027-04-01");
        assertEquals(company, legalEntityOf(null, DAY));
        assertEquals("period_of_service.employer_required", rejected(null, LocalDate.of(2027, 4, 1)).errorCode());
    }

    @Test
    void aNamedEmployerMustBeALegalEntityOnTheDate() {
        String company = unit("Company", "company", "2020-04-01");
        String second = unit("Second", "company", "2020-04-01");
        String ward = unit("Ward", "ward", "2020-04-01");
        String untyped = unit("Untyped", null, "2020-04-01");

        assertEquals(company, legalEntityOf(company, DAY));
        assertEquals(second, legalEntityOf(second, DAY));
        FuhitoException notOne = rejected(ward, DAY);
        assertEquals("period_of_service.employer_not_legal_entity", notOne.errorCode());
        assertEquals("Ward", notOne.messageParams().get("name"));
        assertEquals("period_of_service.employer_not_legal_entity", rejected(untyped, DAY).errorCode());
        assertEquals("period_of_service.employer_unknown", rejected("nope", DAY).errorCode());
        assertEquals("period_of_service.employer_unknown", rejected(company, LocalDate.of(2019, 4, 1)).errorCode());

        // The ward becomes a company of its own in 2027.
        orgUnits.changeDetails(ward, new OrgUnitChange("2027-04-01", null, "ja", ja("Ward Inc."), "company",
                null, null));
        assertEquals(ward, legalEntityOf(ward, LocalDate.of(2027, 4, 1)));
        assertEquals("period_of_service.employer_not_legal_entity",
                rejected(ward, LocalDate.of(2027, 3, 31)).errorCode());
    }

    // The realm has no legal entity here, so the rule never looks at the org units for an external employer.
    @Test
    void aNamedExternalEmployerMustBeAnActiveItemOfItsKind() {
        refItems.insert(new RefItem("agency", RefKind.EXTERNAL_EMPLOYER, "staffing", ItemNames.of("Staffing"), 0,
                Map.of(), true));
        refItems.insert(new RefItem("closed", RefKind.EXTERNAL_EMPLOYER, "closed", ItemNames.of("Closed"), 0,
                Map.of(), false));
        refItems.insert(new RefItem("grade", RefKind.GRADE, "g1", ItemNames.of("G1"), 0, Map.of(), true));

        assertEquals(Employer.externalEmployer("agency"), employers.of(null, "staffing", DAY));
        FuhitoException unknown = rejected(null, "nope", DAY);
        assertEquals("period_of_service.external_employer_unknown", unknown.errorCode());
        assertEquals(Map.of("externalEmployer", "nope"), unknown.messageParams());
        assertEquals("period_of_service.external_employer_unknown", rejected(null, "g1", DAY).errorCode());
        FuhitoException inactive = rejected(null, "closed", DAY);
        assertEquals("period_of_service.external_employer_inactive", inactive.errorCode());
        assertEquals(Map.of("externalEmployer", "closed"), inactive.messageParams());
        FuhitoException twice = rejected("company", "staffing", DAY);
        assertEquals("period_of_service.employer_twice", twice.errorCode());
        assertEquals(Map.of("externalEmployer", "staffing"), twice.messageParams());

        // An external employer has no end.
        employers.requireCovers(Employer.externalEmployer("agency"), ValidPeriod.startingAt(DAY));
    }
}
