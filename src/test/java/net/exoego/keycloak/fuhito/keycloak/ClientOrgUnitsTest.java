package net.exoego.keycloak.fuhito.keycloak;

import java.util.Optional;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientOrgUnitsTest {

    private static final String WARD = "00000000-0000-4000-8000-000000000001";
    private static final String CLINIC = "00000000-0000-4000-8000-000000000002";

    @Test
    void aMissingOrEmptyValueNamesNoOrgUnit() {
        assertEquals(Optional.of(Set.of()), ClientOrgUnits.parseIds(null));
        assertEquals(Optional.of(Set.of()), ClientOrgUnits.parseIds(""));
        assertEquals(Optional.of(Set.of()), ClientOrgUnits.parseIds(" \t\n"));
    }

    @Test
    void theIdsHaveWhiteSpaceBetweenThem() {
        assertEquals(Optional.of(Set.of(new OrgUnitId(WARD), new OrgUnitId(CLINIC))),
                ClientOrgUnits.parseIds(" " + WARD + "\t\n" + CLINIC + " " + WARD));
    }

    @Test
    void aPartThatIsNoIdMakesTheValueBad() {
        assertEquals(Optional.empty(), ClientOrgUnits.parseIds(WARD + "," + CLINIC));
        assertEquals(Optional.empty(), ClientOrgUnits.parseIds(WARD + " *"));
        assertEquals(Optional.empty(), ClientOrgUnits.parseIds("ward"));
    }
}
