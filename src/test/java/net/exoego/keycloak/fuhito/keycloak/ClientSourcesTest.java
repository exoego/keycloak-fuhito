package net.exoego.keycloak.fuhito.keycloak;

import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientSourcesTest {

    @Test
    void aMissingOrEmptyValueListsNoSystem() {
        assertEquals(Optional.of(Set.of()), ClientSources.parseNames(null));
        assertEquals(Optional.of(Set.of()), ClientSources.parseNames(""));
        assertEquals(Optional.of(Set.of()), ClientSources.parseNames(" \t\n"));
    }

    @Test
    void theNamesHaveWhiteSpaceBetweenThem() {
        assertEquals(Optional.of(Set.of("hr")), ClientSources.parseNames("hr"));
        assertEquals(Optional.of(Set.of("hr", "payroll", "x-1", "A.b_c")),
                ClientSources.parseNames(" hr  payroll\tx-1\nA.b_c hr "));
    }

    @Test
    void aPartThatIsNoNameOfASystemMakesTheValueBad() {
        assertEquals(Optional.empty(), ClientSources.parseNames("hr,payroll"));
        assertEquals(Optional.empty(), ClientSources.parseNames("hr *"));
        assertEquals(Optional.empty(), ClientSources.parseNames("hr -payroll"));
        assertEquals(Optional.empty(), ClientSources.parseNames("hr　payroll"));
        assertEquals(Optional.of(Set.of("a".repeat(64))), ClientSources.parseNames("a".repeat(64)));
        assertEquals(Optional.empty(), ClientSources.parseNames("a".repeat(65)));
    }
}
