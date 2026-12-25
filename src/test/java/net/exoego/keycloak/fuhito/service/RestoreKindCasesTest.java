package net.exoego.keycloak.fuhito.service;

import java.util.List;

import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.assertEachBreaks;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.brokenBy;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.changeAt;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.refItem;

/**
 * Each rule of the kinds of reference data that a restore checks, by a document that breaks it. The restore runs
 * with no realm, so a case that passed a check and went on to write would fail.
 */
class RestoreKindCasesTest {

    private static final String UNKNOWN = "ref_item.unknown";

    private static final String END = "{\"validTo\": \"2030-04-01\"}";

    // role-1 is a unit role, and corp is a unit type.
    @Test
    void aFieldThatNamesAnItemOfAnotherKindFailsTheRestoreAndNothingIsWritten() {
        assertEachBreaks(List.of(
                brokenBy("org-unit-versions", "v-2", "unitTypeId", "org_unit.unit_type_unknown",
                        changeAt("/orgUnits/1/versions/0", "{\"unitTypeId\": \"role-1\"}")),
                brokenBy("org-unit-versions", "v-2", "workLocationId", UNKNOWN,
                        changeAt("/orgUnits/1/versions/0", "{\"workLocationId\": \"role-1\"}")),
                brokenBy("org-unit-versions", "v-2", "costCenterId", UNKNOWN,
                        changeAt("/orgUnits/1/versions/0", "{\"costCenterId\": \"role-1\"}")),
                brokenBy("periods-of-service", "e-1", "externalEmployerId",
                        "period_of_service.external_employer_unknown",
                        changeAt("/periodsOfService/0", "{\"employerId\": null, \"externalEmployerId\": \"role-1\"}")),
                brokenBy("periods-of-service", "e-1", "endReasonId", UNKNOWN,
                        changeAt("/periodsOfService/0", "{\"validTo\": \"2030-04-01\", \"endReasonId\": \"role-1\"}"),
                        changeAt("/periodsOfService/0/terms/0", END), changeAt("/assignments/0/periods/0", END),
                        changeAt("/unitRoles/0", END)),
                brokenBy("period-of-service-terms", "t-1", "employmentTypeId", UNKNOWN,
                        changeAt("/periodsOfService/0/terms/0", "{\"employmentTypeId\": \"role-1\"}")),
                brokenBy("period-of-service-terms", "t-1", "gradeId", UNKNOWN,
                        changeAt("/periodsOfService/0/terms/0", "{\"gradeId\": \"role-1\"}")),
                brokenBy("period-of-service-terms", "t-1", "leaveReasonId", UNKNOWN,
                        changeAt("/periodsOfService/0/terms/0",
                                "{\"status\": \"ON_LEAVE\", \"leaveReasonId\": \"role-1\"}")),
                brokenBy("assignments", "r-1", "jobTitleId", UNKNOWN,
                        changeAt("/assignments/0/periods/0", "{\"jobTitleId\": \"role-1\"}")),
                brokenBy("assignments", "r-1", "occupationId", UNKNOWN,
                        changeAt("/assignments/0/periods/0", "{\"occupationId\": \"role-1\"}")),
                brokenBy("assignments", "r-1", "kindId", UNKNOWN,
                        changeAt("/assignments/0/periods/0", "{\"kindId\": \"role-1\"}")),
                brokenBy("assignments", "r-1", "workLocationId", UNKNOWN,
                        changeAt("/assignments/0/periods/0", "{\"workLocationId\": \"role-1\"}")),
                brokenBy("assignments", "r-1", "costCenterId", UNKNOWN,
                        changeAt("/assignments/0/periods/0", "{\"costCenterId\": \"role-1\"}")),
                brokenBy("unit-roles", "ur-1", "roleId", UNKNOWN, changeAt("/unitRoles/0", "{\"roleId\": \"corp\"}")),
                brokenBy("qualifications", "q-1", "kindId", UNKNOWN,
                        changeAt("", "{\"qualifications\": [{\"id\": \"q-1\", \"personId\": \"p-1\", "
                                + "\"kindId\": \"role-1\", "
                                + "\"validFrom\": \"2020-04-01\", \"attributes\": {}}]}"))));
    }

    // The export has the kind site.
    @Test
    void anUnknownKindOfReferenceDataFailsTheRestoreAndNothingIsWritten() {
        assertEachBreaks(List.of(
                brokenBy("ref-items", "x", "kind", "invalid.kind", changeAt("/refItems", refItem("x", "BUILDING", ""))),
                brokenBy("attribute-definitions", "d-2", "refKind", "invalid.choice",
                        changeAt("/attributeDefinitions", "{\"id\": \"d-2\", \"target\": \"PERSON\", "
                                + "\"name\": \"place\", "
                                + "\"type\": \"REF_ITEM\", \"refKind\": \"BUILDING\"}")),
                brokenBy("attribute-definitions", "d-1", "refKind", "attribute.ref_kind",
                        changeAt("/attributeDefinitions/0", "{\"type\": \"REF_ITEM\"}")),
                brokenBy("attribute-definitions", "d-1", "refKind", "attribute.ref_kind",
                        changeAt("/attributeDefinitions/0", "{\"refKind\": \"site\"}"))));
    }

    // Items of the kind grade would not be the items of the fixed kind GRADE.
    @Test
    void aKindWithTheCodeOfAFixedKindInAnyCaseFailsTheRestoreAndNothingIsWritten() {
        assertEachBreaks(List.of(
                brokenBy("ref-kinds", "k-1", "code", "ref_kind.code_taken",
                        changeAt("/refKinds/0", "{\"code\": \"grade\"}")),
                brokenBy("ref-kinds", "k-1", "code", "ref_kind.code_taken",
                        changeAt("/refKinds/0", "{\"code\": \"GRADE\"}"))));
    }
}
