package net.exoego.keycloak.fuhito;

import java.util.List;

import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.RestoreRulesIT.assertEachBreaks;
import static net.exoego.keycloak.fuhito.RestoreRulesIT.breakingRule;
import static net.exoego.keycloak.fuhito.RestoreRulesIT.changeAt;

class RestoreChoicesIT {

    // The unit tests have a case for each choice and each rule of the names. This one shows what the endpoint
    // answers.
    @Test
    void anUnknownChoiceFailsTheRestoreAndNothingIsWritten() throws Exception {
        assertEachBreaks("restore-choices", List.of(
                breakingRule("period-of-service-terms", "t-1", "status", "invalid.choice",
                        changeAt("/periodsOfService/0/terms/0", "{\"status\": \"RETIRED\"}"))));
    }
}
