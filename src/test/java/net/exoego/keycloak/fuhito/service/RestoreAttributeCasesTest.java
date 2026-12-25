package net.exoego.keycloak.fuhito.service;

import java.util.List;

import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.assertEachBreaks;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.brokenBy;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.changeAt;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.refItem;

/**
 * Each rule of the attributes that a restore checks, by a document that breaks it. The restore runs with no realm,
 * so a case that passed a check and went on to write would fail.
 */
class RestoreAttributeCasesTest {

    private static final String TOO_LARGE = "attribute.too_large";

    // More than 64 KiB as JSON.
    private static final String LARGE = "{\"attributes\": {\"note\": \"" + "x".repeat(70_000) + "\"}}";

    @Test
    void attributesOfMoreThan64KiBFailTheRestoreAndNothingIsWritten() {
        assertEachBreaks(List.of(
                brokenBy("ref-items", "role-1", "attributes", TOO_LARGE, changeAt("/refItems/0", LARGE)),
                brokenBy("org-unit-versions", "v-1", "attributes", TOO_LARGE,
                        changeAt("/orgUnits/0/versions/0", LARGE)),
                brokenBy("people", "p-1", "attributes", TOO_LARGE, changeAt("/people/0", LARGE)),
                brokenBy("period-of-service-terms", "t-1", "attributes", TOO_LARGE,
                        changeAt("/periodsOfService/0/terms/0", LARGE)),
                brokenBy("assignments", "r-1", "attributes", TOO_LARGE, changeAt("/assignments/0/periods/0", LARGE)),
                brokenBy("qualifications", "q-1", "attributes", TOO_LARGE,
                        changeAt("/refItems", refItem("lic", "QUALIFICATION", "")),
                        changeAt("", "{\"qualifications\": [{\"id\": \"q-1\", \"personId\": \"p-1\", \"kindId\": "
                                + "\"lic\", \"validFrom\": \"2020-04-01\"}]}"),
                        changeAt("/qualifications/0", LARGE))));
    }

    private static String attributeDefinition(String id, String target, String name, String rest) {
        return "{\"id\": \"" + id + "\", \"target\": \"" + target + "\", \"name\": \"" + name + "\", " + rest + "}";
    }

    private static String withAttributes(String attributes) {
        return "{\"attributes\": " + attributes + "}";
    }

    // The document defines only the attribute note of a person, of the type STRING.
    @Test
    void attributesThatBreakARuleOfAWriteFailTheRestoreAndNothingIsWritten() {
        String unknown = "attribute.unknown";
        String bad = "attribute.bad_value";
        String required = "attribute.required";
        String tags = attributeDefinition("d-2", "PERSON", "tags", "\"type\": \"STRING\", \"multiple\": true");
        String role = attributeDefinition("d-2", "PERSON", "role",
                "\"type\": \"REF_ITEM\", \"refKind\": \"UNIT_ROLE\"");
        String beds = attributeDefinition("d-2", "ORG_UNIT", "beds", "\"type\": \"NUMBER\"");
        assertEachBreaks(List.of(
                brokenBy("people", "p-1", "attributes.beds", unknown,
                        changeAt("/people/0", withAttributes("{\"beds\": 1}"))),
                brokenBy("ref-items", "role-1", "attributes.note", unknown,
                        changeAt("/refItems/0", withAttributes("{\"note\": \"a\"}"))),
                brokenBy("assignments", "r-1", "attributes.note", unknown,
                        changeAt("/assignments/0/periods/0", withAttributes("{\"note\": \"a\"}"))),
                brokenBy("people", "p-1", "attributes.note", bad,
                        changeAt("/people/0", withAttributes("{\"note\": 1}"))),
                brokenBy("people", "p-1", "attributes.note", bad,
                        changeAt("/people/0", withAttributes("{\"note\": [\"a\"]}"))),
                brokenBy("people", "p-1", "attributes.tags", bad, changeAt("/attributeDefinitions", tags),
                        changeAt("/people/0", withAttributes("{\"tags\": \"a\"}"))),
                brokenBy("people", "p-1", "attributes.role", bad, changeAt("/attributeDefinitions", role),
                        changeAt("/people/0", withAttributes("{\"role\": \"nobody\"}"))),
                brokenBy("people", "p-1", "attributes.role", bad, changeAt("/attributeDefinitions", role),
                        changeAt("/people/0", withAttributes("{\"role\": \"corp\"}"))),
                brokenBy("period-of-service-terms", "t-1", "attributes.rank", required,
                        changeAt("/attributeDefinitions", attributeDefinition("d-2", "PERIOD_OF_SERVICE_TERMS", "rank",
                                "\"type\": \"STRING\", \"required\": true"))),
                // v-9 is the past version of an org unit that ended.
                brokenBy("org-unit-versions", "v-9", "attributes.beds", bad, changeAt("/attributeDefinitions", beds),
                        changeAt("/orgUnits/0/versions/0", withAttributes("{\"beds\": 1}")),
                        changeAt("/orgUnits/2/versions/0", withAttributes("{\"beds\": \"ten\"}"))),
                brokenBy("org-unit-versions", "v-9", "attributes.beds", required, changeAt("/attributeDefinitions",
                        attributeDefinition("d-2", "ORG_UNIT", "beds", "\"type\": \"NUMBER\", \"required\": true")),
                        changeAt("/orgUnits/0/versions/0", withAttributes("{\"beds\": 1}")),
                        changeAt("/orgUnits/1/versions/0", withAttributes("{\"beds\": 2}")))));
    }
}
