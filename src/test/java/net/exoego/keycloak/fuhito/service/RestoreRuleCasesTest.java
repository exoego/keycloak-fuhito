package net.exoego.keycloak.fuhito.service;

import java.util.List;

import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.NAMES;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.assertEachBreaks;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.brokenBy;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.changeAt;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.refItem;

/**
 * Each rule between rows that a restore checks, by a document that breaks it. The restore runs with no realm, so a
 * case that passed a check and went on to write would fail.
 */
class RestoreRuleCasesTest {

    private static final String TERMS = "{\"id\": \"t-2\", \"validFrom\": \"2022-04-01\", \"status\": \"ACTIVE\", "
            + "\"attributes\": {}}";

    private static String parentLink(String parentId) {
        return "{\"id\": \"l-2\", \"hierarchy\": \"default\", \"parentId\": \"" + parentId + "\", "
                + "\"validFrom\": \"2020-04-01\"}";
    }

    @Test
    void aPeriodOfServiceOrTermsThatBreakARuleOfAWriteFailTheRestoreAndNothingIsWritten() {
        assertEachBreaks(List.of(
                brokenBy("periods-of-service", "e-1", "endReasonId", "period_of_service.end_reason_without_end",
                        changeAt("/refItems", refItem("quit", "END_REASON", "")),
                        changeAt("/periodsOfService/0", "{\"endReasonId\": \"quit\"}")),
                brokenBy("periods-of-service", "e-1", "validFrom", "period_of_service.employer_unknown",
                        changeAt("/periodsOfService/0", "{\"validFrom\": \"2019-04-01\"}"),
                        changeAt("/periodsOfService/0/terms/0", "{\"validFrom\": \"2019-04-01\"}")),
                brokenBy("periods-of-service", "e-1", "employerId", "period_of_service.employer_not_legal_entity",
                        changeAt("/orgUnits/0/versions/0", "{\"unitTypeId\": null}")),
                brokenBy("periods-of-service", "e-1", "externalEmployerId", "period_of_service.employer_twice",
                        changeAt("/refItems", refItem("agency", "EXTERNAL_EMPLOYER", "")),
                        changeAt("/periodsOfService/0", "{\"externalEmployerId\": \"agency\"}")),
                brokenBy("periods-of-service", "e-1", "validTo", "period_of_service.employer_ends",
                        changeAt("/orgUnits/2/versions/0", "{\"unitTypeId\": \"corp\"}"),
                        changeAt("/periodsOfService/0", "{\"employerId\": \"u-3\"}")),
                brokenBy("periods-of-service", "e-1", "validTo", "period_of_service.continues_holds",
                        changeAt("/periodsOfService", "{\"id\": \"e-2\", \"employmentId\": \"m-1\", "
                                + "\"personId\": \"p-1\", \"employerId\": \"u-1\", "
                                + "\"validFrom\": \"2022-04-01\", \"continuesPeriodOfServiceId\": \"e-1\", "
                                + "\"terms\": [" + TERMS + "]}")),
                brokenBy("periods-of-service", "e-1", "validFrom", "period_of_service.overlap",
                        changeAt("/periodsOfService", "{\"id\": \"e-2\", \"employmentId\": \"m-2\", "
                                + "\"personId\": \"p-1\", \"employerId\": \"u-1\", \"validFrom\": \"2022-04-01\", "
                                + "\"terms\": [" + TERMS + "]}")),
                brokenBy("periods-of-service", "e-1", "terms", null,
                        changeAt("/periodsOfService/0", "{\"terms\": []}")),
                brokenBy("period-of-service-terms", "t-1", "validFrom", null,
                        changeAt("/periodsOfService/0/terms/0", "{\"validFrom\": \"2019-04-01\"}")),
                brokenBy("period-of-service-terms", "t-2", "validFrom", null,
                        changeAt("/periodsOfService/0/terms/0", "{\"validTo\": \"2021-04-01\"}"),
                        changeAt("/periodsOfService/0/terms", TERMS)),
                brokenBy("period-of-service-terms", "t-1", "validTo", null,
                        changeAt("/periodsOfService/0/terms/0", "{\"validTo\": \"2021-04-01\"}")),
                brokenBy("period-of-service-terms", "t-1", "leaveReasonId",
                        "period_of_service.leave_reason_not_on_leave",
                        changeAt("/refItems", refItem("sick", "LEAVE_REASON", "")),
                        changeAt("/periodsOfService/0/terms/0", "{\"leaveReasonId\": \"sick\"}")),
                brokenBy("period-of-service-terms", "t-1", "contractEndDate",
                        "period_of_service.contract_end_before_terms",
                        changeAt("/periodsOfService/0/terms/0", "{\"contractEndDate\": \"2019-04-01\"}"))));
    }

    // Only the announcement sets announcedBy, and it sets announcedAt too. An export gives no username for an admin
    // of another realm, so announcedAt may come alone.
    @Test
    void aChangeOrderThatNamesWhoAnnouncedItButNotWhenFailsTheRestoreAndNothingIsWritten() {
        assertEachBreaks(List.of(brokenBy("change-orders", "o-1", "announcedAt", null,
                changeAt("/changeOrders/0", "{\"announcedBy\": \"nurse\"}"))));
    }

    @Test
    void anAssignmentALineOrARoleThatBreaksARuleOfAWriteFailsTheRestoreAndNothingIsWritten() {
        assertEachBreaks(List.of(
                brokenBy("assignments", "a-1", "periods", null, changeAt("/assignments/0", "{\"periods\": []}")),
                brokenBy("assignments", "r-2", "validFrom", null,
                        changeAt("/assignments/0/periods/0", "{\"validTo\": \"2021-04-01\"}"),
                        changeAt("/assignments/0/periods", "{\"rowId\": \"r-2\", \"periodOfServiceId\": \"e-1\", "
                                + "\"orgUnitId\": \"u-1\", \"validFrom\": \"2022-04-01\", \"attributes\": {}}")),
                brokenBy("assignments", "r-1", "validTo", "assignment.outside_period_of_service",
                        changeAt("/periodsOfService/0", "{\"validTo\": \"2021-04-01\"}"),
                        changeAt("/periodsOfService/0/terms/0", "{\"validTo\": \"2021-04-01\"}")),
                brokenBy("assignments", "r-1", "validTo", "assignment.org_unit_not_valid",
                        changeAt("/assignments/0/periods/0", "{\"orgUnitId\": \"u-3\"}")),
                brokenBy("reporting-lines", "rl-1", "validFrom", "reporting_line.outside_assignment",
                        changeAt("/people", "{\"id\": \"p-2\", \"attributes\": {}}"),
                        changeAt("", "{\"reportingLines\": [{\"id\": \"rl-1\", \"assignmentId\": \"a-1\", "
                                + "\"managerPersonId\": \"p-2\", \"kind\": \"SOLID\", "
                                + "\"validFrom\": \"2019-04-01\"}]}")),
                brokenBy("unit-roles", "ur-1", "validFrom", "unit_role.outside_period_of_service",
                        changeAt("/unitRoles/0", "{\"validFrom\": \"2019-04-01\"}")),
                brokenBy("unit-roles", "ur-1", "validTo", "unit_role.org_unit_not_valid",
                        changeAt("/unitRoles/0", "{\"orgUnitId\": \"u-3\"}"))));
    }

    @Test
    void anOrgUnitThatBreaksARuleOfAWriteFailsTheRestoreAndNothingIsWritten() {
        String region = refItem("region", "UNIT_TYPE", "\"unitCategory\": \"ROLLUP_UNIT\", ");
        assertEachBreaks(List.of(
                brokenBy("org-units", "u-2", "versions", null, changeAt("/orgUnits/1", "{\"versions\": []}")),
                brokenBy("org-unit-versions", "v-4", "validFrom", null,
                        changeAt("/orgUnits/1/versions/0", "{\"validTo\": \"2021-04-01\"}"),
                        changeAt("/orgUnits/1/versions", "{\"id\": \"v-4\", \"validFrom\": \"2022-04-01\", " + NAMES
                                + ", \"attributes\": {}}")),
                brokenBy("org-unit-parents", "l-2", "validTo", null,
                        changeAt("/orgUnits/2/parents", parentLink("u-1"))),
                brokenBy("org-unit-parents", "l-1", "validFrom", "org_unit.parent_not_valid",
                        changeAt("/orgUnits/1/versions/0", "{\"validFrom\": \"2019-04-01\"}"),
                        changeAt("/orgUnits/1/parents/0", "{\"validFrom\": \"2019-04-01\"}")),
                brokenBy("org-unit-parents", "l-2", "parentId", "org_unit.cycle",
                        changeAt("/orgUnits/0/parents", parentLink("u-2"))),
                brokenBy("org-unit-parents", "l-1", "parentId", "org_unit.rollup_has_parent",
                        changeAt("/refItems", region),
                        changeAt("/orgUnits/1/versions/0", "{\"unitTypeId\": \"region\"}")),
                brokenBy("org-unit-parents", "l-1", "parentId", "org_unit.rollup_has_child",
                        changeAt("/refItems", region),
                        changeAt("/orgUnits/0/versions/0", "{\"unitTypeId\": \"region\"}")),
                brokenBy("org-unit-parents", "l-1", "parentId", "org_unit.line_below_lateral",
                        changeAt("/refItems", refItem("team", "UNIT_TYPE", "\"unitCategory\": \"LATERAL_UNIT\", ")),
                        changeAt("/orgUnits/0/versions/0", "{\"unitTypeId\": \"team\"}")),
                brokenBy("org-unit-versions", "v-9", "validTo", "org_unit.has_successors",
                        changeAt("/orgUnits/2/versions/0", "{\"validTo\": null}")),
                brokenBy("org-unit-successions", "s-1", "effectiveDate", "org_unit.has_successors",
                        changeAt("/orgUnits/2/successors/0", "{\"effectiveDate\": \"2022-04-01\"}")),
                brokenBy("org-unit-successions", "s-1", "effectiveDate", "org_unit.follows_others",
                        changeAt("/orgUnits/2/successors/0", "{\"successorId\": \"u-3\"}"))));
    }

    private static final String PERSON = "{\"id\": \"p-2\", \"attributes\": {}}";

    // p-2 works at the employer of p-1 from the same date.
    private static final String PERIOD_OF_SERVICE = "{\"id\": \"e-2\", \"employmentId\": \"m-2\", \"personId\": "
            + "\"p-2\", "
            + "\"employerId\": \"u-1\", "
            + "\"validFrom\": \"2020-04-01\", \"terms\": [{\"id\": \"t-2\", \"validFrom\": \"2020-04-01\", "
            + "\"status\": \"ACTIVE\", \"attributes\": {}}]}";

    private static final String END = "{\"validTo\": \"2022-04-01\"}";

    private static String assignmentRow(String periodOfServiceId, String orgUnitId, String continues) {
        return "{\"rowId\": \"r-2\", \"periodOfServiceId\": \"" + periodOfServiceId + "\", \"orgUnitId\": \""
                + orgUnitId + "\", \"validFrom\": \"2022-04-01\", " + continues + "\"attributes\": {}}";
    }

    private static String reportingLine(String id, String managerPersonId, String validFrom) {
        return "{\"id\": \"" + id + "\", \"assignmentId\": \"a-1\", \"managerPersonId\": \"" + managerPersonId
                + "\", \"kind\": \"SOLID\", \"validFrom\": \"" + validFrom + "\"}";
    }

    @Test
    void rowsOfTwoPeopleOrOfOneAssignmentThatBreakARuleOfAWriteFailTheRestoreAndNothingIsWritten() {
        assertEachBreaks(List.of(
                brokenBy("periods-of-service", "e-2", "employmentId", "period_of_service.employment_other",
                        changeAt("/people", PERSON),
                        changeAt("/periodsOfService", PERIOD_OF_SERVICE.replace("m-2", "m-1"))),
                brokenBy("periods-of-service", "e-2", "staffNumber", "employment.staff_number_taken",
                        changeAt("/people", PERSON), changeAt("/periodsOfService/0", "{\"staffNumber\": \"S-1\"}"),
                        changeAt("/periodsOfService", PERIOD_OF_SERVICE),
                        changeAt("/periodsOfService/1", "{\"staffNumber\": \"S-1\"}")),
                brokenBy("periods-of-service", "e-2", "continuesPeriodOfServiceId", "period_of_service.continues_other",
                        changeAt("/people", PERSON), changeAt("/periodsOfService/0", END),
                        changeAt("/periodsOfService/0/terms/0", END), changeAt("/assignments/0/periods/0", END),
                        changeAt("/unitRoles/0", END), changeAt("/periodsOfService", PERIOD_OF_SERVICE),
                        changeAt("/periodsOfService/1",
                                "{\"validFrom\": \"2022-04-01\", \"continuesPeriodOfServiceId\": \"e-1\"}"),
                        changeAt("/periodsOfService/1/terms/0", "{\"validFrom\": \"2022-04-01\"}")),
                brokenBy("assignments", "r-2", "periodOfServiceId", null, changeAt("/people", PERSON),
                        changeAt("/periodsOfService", PERIOD_OF_SERVICE), changeAt("/assignments/0/periods/0", END),
                        changeAt("/assignments/0/periods", assignmentRow("e-2", "u-1", ""))),
                brokenBy("assignments", "r-2", "orgUnitId", null, changeAt("/assignments/0/periods/0", END),
                        changeAt("/assignments/0/periods", assignmentRow("e-1", "u-2", ""))),
                brokenBy("reporting-lines", "rl-1", "managerPersonId", "reporting_line.self",
                        changeAt("", "{\"reportingLines\": [" + reportingLine("rl-1", "p-1", "2020-04-01") + "]}")),
                brokenBy("reporting-lines", "rl-2", "kind", "reporting_line.solid_exists", changeAt("/people", PERSON),
                        changeAt("", "{\"reportingLines\": [" + reportingLine("rl-1", "p-2", "2020-04-01") + ", "
                                + reportingLine("rl-2", "p-2", "2021-04-01") + "]}"))));
    }

    @Test
    void aReferenceItemThatBreaksARuleOfAWriteFailsTheRestoreAndNothingIsWritten() {
        assertEachBreaks(List.of(
                brokenBy("ref-items", "x", "unitCategory", "ref_item.unit_category_kind",
                        changeAt("/refItems", refItem("x", "GRADE", "\"unitCategory\": \"LEGAL_ENTITY\", "))),
                brokenBy("ref-items", "x", "actingHead", "ref_item.acting_head_kind", changeAt("/refItems",
                        refItem("x", "UNIT_TYPE", "\"actingHead\": true, \"unitCategory\": \"ORDINARY_UNIT\", "))),
                brokenBy("ref-items", "x", "unitCategory", "invalid.choice",
                        changeAt("/refItems", refItem("x", "UNIT_TYPE", "\"unitCategory\": \"LATERAL\", "))),
                brokenBy("ref-items", "x", "unitCategory", "invalid.required",
                        changeAt("/refItems", refItem("x", "UNIT_TYPE", ""))),
                brokenBy("ref-items", "role-1", "versions", null, changeAt("/refItems/0", "{\"versions\": []}")),
                brokenBy("ref-item-names", "n-2", "validFrom", null,
                        changeAt("/refItems/0/versions/0", "{\"validTo\": \"2021-04-01\"}"),
                        changeAt("/refItems/0/versions",
                                "{\"id\": \"n-2\", \"validFrom\": \"2022-04-01\", " + NAMES + "}")),
                brokenBy("ref-item-names", "n-1", "validTo", null,
                        changeAt("/refItems/0/versions/0", "{\"validTo\": \"2021-04-01\"}")),
                brokenBy("person-names", "pn-2", "validFrom", null,
                        changeAt("/people/0/versions/0", "{\"validTo\": \"2021-04-01\"}"),
                        changeAt("/people/0/versions",
                                "{\"id\": \"pn-2\", \"validFrom\": \"2022-04-01\", " + NAMES + "}")),
                brokenBy("person-names", "pn-1", "validTo", null,
                        changeAt("/people/0/versions/0", "{\"validTo\": \"2021-04-01\"}"))));
    }
}
