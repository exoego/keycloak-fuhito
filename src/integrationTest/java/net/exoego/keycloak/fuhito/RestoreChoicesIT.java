package net.exoego.keycloak.fuhito;

import java.util.List;

import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreRulesIT.assertEachBreaks;
import static net.exoego.keycloak.fuhito.RestoreRulesIT.at;
import static net.exoego.keycloak.fuhito.RestoreRulesIT.breaks;

class RestoreChoicesIT {

    // The unit tests have a case for each choice and each rule of the names. This one shows what the endpoint
    // answers.
    @Test
    void anUnknownChoiceFailsTheRestoreAndNothingIsWritten() throws Exception {
        assertEachBreaks("restore-choices", List.of(
                breaks("employment-terms", "t-1", "status", "invalid.choice",
                        at("/periodsOfService/0/terms/0", "{\"status\": \"RETIRED\"}"))));
    }
}
