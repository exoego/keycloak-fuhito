package net.exoego.keycloak.fuhito.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.ExternalId.Kind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class MaskedPeopleTest {

    private final MaskedPeople masked = new MaskedOnly("left").with(Kind.PERIOD_OF_SERVICE, "old", "left")
            .with(Kind.PERIOD_OF_SERVICE, "new", "stays");

    @Test
    void aMaskedPersonTakesNoValueAndAnotherPersonTakesAny() {
        assertEquals("left staffNumber", MaskedOnly.refused(() -> masked.requireNone("left", "staffNumber", "N-1")));
        assertEquals("left attributes",
                MaskedOnly.refused(() -> masked.requireNone("left", "attributes", Map.of("desk", "3F"))));
        assertEquals("left names", MaskedOnly.refused(() -> masked.requireNone("left", "names", List.of("山田"))));

        masked.requireNone("left", "staffNumber", null);
        masked.requireNone("left", "attributes", Map.of());
        masked.requireNone("left", "names", List.of());
        masked.requireNone("stays", "staffNumber", "N-2");
    }

    @Test
    void aRecordOfAMaskedPersonTakesNoValueAndAnotherRecordTakesAny() {
        assertEquals("left externalId",
                MaskedOnly.refused(() -> masked.requireNone(Kind.PERIOD_OF_SERVICE, "old", "externalId", "E-1")));
        assertEquals("left externalId",
                MaskedOnly.refused(() -> masked.requireNone(Kind.PERSON, "left", "externalId", "P-1")));

        masked.requireNone(Kind.PERIOD_OF_SERVICE, "old", "externalId", null);
        masked.requireNone(Kind.PERIOD_OF_SERVICE, "new", "externalId", "E-2");
        masked.requireNone(Kind.PERIOD_OF_SERVICE, "unknown", "externalId", "E-3");
        masked.requireNone(Kind.ORG_UNIT, "old", "externalId", "U-1");
    }

    @Test
    void noneKnowsNoMaskedPerson() {
        assertFalse(MaskedPeople.NONE.has("left"));
        assertEquals(Optional.empty(), MaskedPeople.NONE.ownerOf(Kind.PERIOD_OF_SERVICE, "old"));
        MaskedPeople.NONE.requireNone("left", "staffNumber", "N-1");
        MaskedPeople.NONE.requireNone(Kind.PERSON, "left", "externalId", "P-1");
    }
}
