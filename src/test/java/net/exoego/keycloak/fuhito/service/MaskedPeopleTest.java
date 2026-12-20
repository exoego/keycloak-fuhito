package net.exoego.keycloak.fuhito.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.idNamed;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class MaskedPeopleTest {

    private static final PersonId LEFT = personId("left");
    private static final PeriodOfServiceId OLD = idNamed("old", PeriodOfServiceId::new);
    private static final PeriodOfServiceId NEW = idNamed("new", PeriodOfServiceId::new);

    private final MaskedPeople masked = new MaskedOnly("left").withRecord(OLD, "left").withRecord(NEW, "stays");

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
                MaskedOnly.refusedField(() -> masked.requireNone(OLD, "externalId", "E-1")));
        assertEquals("left externalId",
                MaskedOnly.refusedField(() -> masked.requireNone(LEFT, "externalId", "P-1")));

        masked.requireNone(OLD, "externalId", null);
        masked.requireNone(NEW, "externalId", "E-2");
        masked.requireNone(idNamed("unknown", PeriodOfServiceId::new), "externalId", "E-3");
        masked.requireNone(idNamed("old", OrgUnitId::new), "externalId", "U-1");
    }

    @Test
    void noneKnowsNoMaskedPerson() {
        assertFalse(MaskedPeople.NONE.isMasked(LEFT));
        assertEquals(Optional.empty(), MaskedPeople.NONE.ownerOf(OLD));
        MaskedPeople.NONE.requireNone(LEFT, "staffNumber", "N-1");
        MaskedPeople.NONE.requireNone(LEFT, "externalId", "P-1");
    }
}
