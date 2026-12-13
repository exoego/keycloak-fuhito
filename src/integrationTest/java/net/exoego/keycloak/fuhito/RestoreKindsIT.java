package net.exoego.keycloak.fuhito;

import java.util.List;

import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreRulesIT.assertEachBreaks;
import static net.exoego.keycloak.fuhito.RestoreRulesIT.at;
import static net.exoego.keycloak.fuhito.RestoreRulesIT.breaks;

class RestoreKindsIT {

    // The unit tests have a case for each field and each kind. This one shows what the endpoint answers. corp is a
    // unit type.
    @Test
    void aFieldThatNamesAnItemOfAnotherKindFailsTheRestoreAndNothingIsWritten() throws Exception {
        assertEachBreaks("restore-item-kinds", List.of(
                breaks("unit-roles", "ur-1", "roleId", "ref_item.unknown",
                        at("/unitRoles/0", "{\"roleId\": \"corp\"}"))));
    }
}
