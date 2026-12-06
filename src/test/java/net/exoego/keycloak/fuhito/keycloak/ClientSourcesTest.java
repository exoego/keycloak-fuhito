package net.exoego.keycloak.fuhito.keycloak;

import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientSourcesTest {

    @Test
    void aMissingOrEmptyValueListsNoSystem() {
        assertEquals(Optional.of(Set.of()), ClientSources.parse(null));
        assertEquals(Optional.of(Set.of()), ClientSources.parse(""));
        assertEquals(Optional.of(Set.of()), ClientSources.parse(" \t\n"));
    }

    @Test
    void theNamesHaveWhiteSpaceBetweenThem() {
        assertEquals(Optional.of(Set.of("hr")), ClientSources.parse("hr"));
        assertEquals(Optional.of(Set.of("hr", "payroll", "x-1", "A.b_c")),
                ClientSources.parse(" hr  payroll\tx-1\nA.b_c hr "));
    }

    @Test
    void aPartThatIsNoNameOfASystemMakesTheValueBad() {
        assertEquals(Optional.empty(), ClientSources.parse("hr,payroll"));
        assertEquals(Optional.empty(), ClientSources.parse("hr *"));
        assertEquals(Optional.empty(), ClientSources.parse("hr -payroll"));
        assertEquals(Optional.empty(), ClientSources.parse("hr　payroll"));
        assertEquals(Optional.of(Set.of("a".repeat(64))), ClientSources.parse("a".repeat(64)));
        assertEquals(Optional.empty(), ClientSources.parse("a".repeat(65)));
    }
}
