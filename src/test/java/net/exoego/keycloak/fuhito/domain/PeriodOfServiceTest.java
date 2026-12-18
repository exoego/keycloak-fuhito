package net.exoego.keycloak.fuhito.domain;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PeriodOfServiceTest {

    private static final RefItemId AGENCY = new RefItemId("00000000-0000-4000-8000-00000000000a");
    private static final OrgUnitId COMPANY_A = new OrgUnitId("00000000-0000-4000-8000-0000000000a1");
    private static final OrgUnitId COMPANY_B = new OrgUnitId("00000000-0000-4000-8000-0000000000b1");
    private static final PersonId PERSON = new PersonId("00000000-0000-4000-8000-0000000000e1");
    private static final PeriodOfServiceId ID = new PeriodOfServiceId("00000000-0000-4000-8000-0000000000e2");
    private static final EmploymentId EMPLOYMENT = new EmploymentId("00000000-0000-4000-8000-0000000000e3");

    private static PeriodOfService serviceWith(Employer employer) {
        return new PeriodOfService(ID, EMPLOYMENT, PERSON, null, employer,
                ValidPeriod.startingAt(LocalDate.of(2026, 4, 1)), null, null, null, null, 1);
    }

    @Test
    void aPersonIsSecondedInAUnitOfAnotherLegalEntity() {
        PeriodOfService ofA = serviceWith(Employer.legalEntity(COMPANY_A));
        assertTrue(ofA.secondedTo(COMPANY_B));
        assertFalse(ofA.secondedTo(COMPANY_A));
        // A unit that belongs to no legal entity gives no secondment.
        assertFalse(ofA.secondedTo(null));
    }

    @Test
    void aPeriodOfServiceWithAnExternalEmployerIsNeverASecondment() {
        PeriodOfService ofAgency = serviceWith(Employer.externalEmployer(AGENCY));
        assertFalse(ofAgency.secondedTo(COMPANY_A));
        assertFalse(ofAgency.secondedTo(new OrgUnitId(AGENCY.value())));
        assertFalse(ofAgency.secondedTo(null));
    }

    @Test
    void anEmployerIsALegalEntityOrAnExternalEmployer() {
        Employer company = Employer.legalEntity(COMPANY_A);
        Employer agency = Employer.externalEmployer(AGENCY);
        assertEquals(COMPANY_A, company.legalEntityId());
        assertNull(company.externalEmployerId());
        assertFalse(company.isExternal());
        assertNull(agency.legalEntityId());
        assertEquals(AGENCY, agency.externalEmployerId());
        assertTrue(agency.isExternal());
        // An org unit and a reference item with the same ID are two employers.
        assertNotEquals(Employer.legalEntity(new OrgUnitId(AGENCY.value())), Employer.externalEmployer(AGENCY));
        assertThrows(IllegalArgumentException.class, () -> new Employer(null, null));
        assertThrows(IllegalArgumentException.class, () -> new Employer(COMPANY_A, AGENCY));
    }
}
