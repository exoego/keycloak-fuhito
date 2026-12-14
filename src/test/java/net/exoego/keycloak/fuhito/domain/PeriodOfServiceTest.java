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

    private static PeriodOfService serviceWith(Employer employer) {
        return new PeriodOfService("e1", "e1", "p1", null, employer, ValidPeriod.startingAt(LocalDate.of(2026, 4, 1)),
                null,
                null, null, null, 1);
    }

    @Test
    void aPersonIsSecondedInAUnitOfAnotherLegalEntity() {
        PeriodOfService ofA = serviceWith(Employer.legalEntity("company-a"));
        assertTrue(ofA.secondedTo("company-b"));
        assertFalse(ofA.secondedTo("company-a"));
        // A unit that belongs to no legal entity gives no secondment.
        assertFalse(ofA.secondedTo(null));
    }

    @Test
    void aPeriodOfServiceWithAnExternalEmployerIsNeverASecondment() {
        PeriodOfService ofAgency = serviceWith(Employer.externalEmployer("agency"));
        assertFalse(ofAgency.secondedTo("company-a"));
        assertFalse(ofAgency.secondedTo("agency"));
        assertFalse(ofAgency.secondedTo(null));
    }

    @Test
    void anEmployerIsALegalEntityOrAnExternalEmployer() {
        Employer company = Employer.legalEntity("company-a");
        Employer agency = Employer.externalEmployer("agency");
        assertEquals("company-a", company.legalEntityId());
        assertNull(company.externalEmployerId());
        assertFalse(company.isExternal());
        assertNull(agency.legalEntityId());
        assertEquals("agency", agency.externalEmployerId());
        assertTrue(agency.isExternal());
        // An org unit and a reference item with the same ID are two employers.
        assertNotEquals(Employer.legalEntity("x"), Employer.externalEmployer("x"));
        assertThrows(IllegalArgumentException.class, () -> new Employer(null, null));
        assertThrows(IllegalArgumentException.class, () -> new Employer("company-a", "agency"));
    }
}
