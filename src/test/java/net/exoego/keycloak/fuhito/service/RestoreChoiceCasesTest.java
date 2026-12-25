package net.exoego.keycloak.fuhito.service;

import java.util.List;

import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.assertEachBreaks;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.brokenBy;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.changeAt;

/**
 * Each choice and each rule of the names that a restore checks, by a document that breaks it. The restore runs with
 * no realm, so a case that passed a check and went on to write would fail.
 */
class RestoreChoiceCasesTest {

    private static final String CHOICE = "invalid.choice";

    private static final String PRIMARY = "invalid.primary_language";

    @Test
    void anUnknownChoiceFailsTheRestoreAndNothingIsWritten() {
        assertEachBreaks(List.of(
                brokenBy("period-of-service-terms", "t-1", "status", CHOICE,
                        changeAt("/periodsOfService/0/terms/0", "{\"status\": \"RETIRED\"}")),
                brokenBy("reporting-lines", "rl-1", "kind", CHOICE,
                        changeAt("/people", "{\"id\": \"p-2\", \"attributes\": {}}"),
                        changeAt("", "{\"reportingLines\": [{\"id\": \"rl-1\", \"assignmentId\": \"a-1\", "
                                + "\"managerPersonId\": \"p-2\", \"kind\": \"BOSS\", "
                                + "\"validFrom\": \"2020-04-01\"}]}")),
                brokenBy("attribute-definitions", "d-1", "target", CHOICE,
                        changeAt("/attributeDefinitions/0", "{\"target\": \"ROBOT\"}")),
                brokenBy("attribute-definitions", "d-1", "type", CHOICE,
                        changeAt("/attributeDefinitions/0", "{\"type\": \"TEXT\"}")),
                brokenBy("external-ids", "x-1", "resourceType", CHOICE,
                        changeAt("/externalIds/0", "{\"resourceType\": \"BUILDING\"}"))));
    }

    @Test
    void namesThatBreakARuleOfAWriteFailTheRestoreAndNothingIsWritten() {
        assertEachBreaks(List.of(
                brokenBy("person-names", "pn-1", "primaryLanguage", PRIMARY,
                        changeAt("/people/0/versions/0", "{\"primaryLanguage\": \"en\"}")),
                brokenBy("ref-kinds", "k-1", "primaryLanguage", PRIMARY,
                        changeAt("/refKinds/0", "{\"primaryLanguage\": \"en\"}")),
                brokenBy("ref-item-names", "n-1", "primaryLanguage", PRIMARY,
                        changeAt("/refItems/0/versions/0", "{\"primaryLanguage\": \"en\"}")),
                brokenBy("org-unit-versions", "v-1", "primaryLanguage", PRIMARY,
                        changeAt("/orgUnits/0/versions/0", "{\"primaryLanguage\": \"en\"}")),
                brokenBy("ref-kinds", "k-1", "primaryLanguage", "invalid.required",
                        changeAt("/refKinds/0", "{\"primaryLanguage\": null}")),
                // A person may have no names, but not a period with none.
                brokenBy("person-names", "pn-1", "primaryLanguage", "invalid.required",
                        changeAt("/people/0/versions/0", "{\"primaryLanguage\": null}")),
                brokenBy("person-names", "pn-1", "names", "invalid.required",
                        changeAt("/people/0/versions/0", "{\"names\": null}")),
                brokenBy("org-unit-versions", "v-1", "primaryLanguage", "invalid.language_tag",
                        changeAt("/orgUnits/0/versions/0", "{\"primaryLanguage\": \"x_y\"}")),
                brokenBy("person-names", "pn-1", "names", "invalid.language_tag",
                        changeAt("/people/0/versions/0", "{\"names\": {\"ja\": {\"name\": \"山田\"}, "
                                + "\"JA\": {\"name\": \"山田\"}}}")),
                brokenBy("ref-item-names", "n-1", "names", "invalid.required",
                        changeAt("/refItems/0/versions/0", "{\"names\": null}")),
                brokenBy("ref-kinds", "k-1", "names.ja", "invalid.required",
                        changeAt("/refKinds/0", "{\"names\": {\"ja\": null}}")),
                brokenBy("org-unit-versions", "v-1", "names.ja.name", "invalid.required",
                        changeAt("/orgUnits/0/versions/0", "{\"names\": {\"ja\": {}}}")),
                brokenBy("person-names", "pn-1", "names.ja.name", "invalid.name", changeAt("/people/0/versions/0",
                        "{\"names\": {\"ja\": {\"name\": \"" + "山".repeat(256) + "\"}}}"))));
    }
}
