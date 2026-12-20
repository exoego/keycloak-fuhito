package net.exoego.keycloak.fuhito.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.ExternalIdRow.ResourceKind;
import net.exoego.keycloak.fuhito.domain.PersonId;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class MaskedPeopleTest {

    private static final PersonId LEFT = personId("left");
    private final MaskedPeople masked = new MaskedOnly("left").withRecord(ResourceKind.PERIOD_OF_SERVICE, "old", "left")
            .withRecord(ResourceKind.PERIOD_OF_SERVICE, "new", "stays");

    @Test
    void aMaskedPersonTakesNoValueAndAnotherPersonTakesAny() {
        assertEquals("left staffNumber",
                MaskedOnly.refusedField(() -> masked.requireNone(LEFT, "staffNumber", "N-1")));
        assertEquals("left attributes",
                MaskedOnly.refusedField(() -> masked.requireNone(LEFT, "attributes", Map.of("desk", "3F"))));
        assertEquals("left names", MaskedOnly.refusedField(() -> masked.requireNone(LEFT, "names", List.of("山田"))));

        masked.requireNone(LEFT, "staffNumber", null);
        masked.requireNone(LEFT, "attributes", Map.of());
        masked.requireNone(LEFT, "names", List.of());
        masked.requireNone(personId("stays"), "staffNumber", "N-2");
    }

    @Test
    void aRecordOfAMaskedPersonTakesNoValueAndAnotherRecordTakesAny() {
        assertEquals("left externalId",
                MaskedOnly.refusedField(() -> masked.requireNone(ResourceKind.PERIOD_OF_SERVICE, "old", "externalId",
                        "E-1")));
        assertEquals("left externalId",
                MaskedOnly.refusedField(() -> masked.requireNone(ResourceKind.PERSON, "left", "externalId", "P-1")));

        masked.requireNone(ResourceKind.PERIOD_OF_SERVICE, "old", "externalId", null);
        masked.requireNone(ResourceKind.PERIOD_OF_SERVICE, "new", "externalId", "E-2");
        masked.requireNone(ResourceKind.PERIOD_OF_SERVICE, "unknown", "externalId", "E-3");
        masked.requireNone(ResourceKind.ORG_UNIT, "old", "externalId", "U-1");
    }

    @Test
    void noneKnowsNoMaskedPerson() {
        assertFalse(MaskedPeople.NONE.isMasked(LEFT));
        assertEquals(Optional.empty(), MaskedPeople.NONE.ownerOf(ResourceKind.PERIOD_OF_SERVICE, "old"));
        MaskedPeople.NONE.requireNone(LEFT, "staffNumber", "N-1");
        MaskedPeople.NONE.requireNone(ResourceKind.PERSON, "left", "externalId", "P-1");
    }
}
