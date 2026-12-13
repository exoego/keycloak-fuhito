package net.exoego.keycloak.fuhito.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.service.RestoreDocument.Change;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.NAMES;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.changeAt;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.refItem;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Each rule between rows that a restore checks, by a document that breaks it. The restore runs with no realm, so a
 * case that passed a check and went on to write would fail.
 */
class RestoreRuleCasesTest {

    /**
     * Changes of the document of {@link RestoreDocument} and the row of the error that they give.
     *
     * @param list the list of the error
     * @param id the name of the ID of the row of the error
     * @param field the field of the error
     * @param rule the error of a write for the rule, or null when a write has none
     * @param changes the changes
     */
    private record Case(String list, String id, String field, String rule, List<Change> changes) {

        Map<String, String> errorParams() {
            Map<String, String> params = new HashMap<>(Map.of("list", list, "id", RestoreDocument.uuidOf(id),
                    "field", field));
            if (rule != null) {
                params.put("rule", rule);
            }
            return params;
        }
    }

    private static Case brokenBy(String list, String id, String field, String rule, Change... changes) {
        return new Case(list, id, field, rule, List.of(changes));
    }

    private static void assertEachBreaks(List<Case> cases) {
        assertAll(cases.stream().map(broken -> (Executable) () -> {
            FuhitoException e = RestoreDocument.failureOf(broken.changes());
            assertEquals(FuhitoException.Reason.INVALID, e.reason(), broken.toString());
            assertEquals("restore.bad_value", e.code(), broken.toString());
            assertEquals(broken.errorParams(), e.params(), broken.toString());
        }));
    }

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
                brokenBy("employment-terms", "t-1", "validFrom", null,
                        changeAt("/periodsOfService/0/terms/0", "{\"validFrom\": \"2019-04-01\"}")),
                brokenBy("employment-terms", "t-2", "validFrom", null,
                        changeAt("/periodsOfService/0/terms/0", "{\"validTo\": \"2021-04-01\"}"),
                        changeAt("/periodsOfService/0/terms", TERMS)),
                brokenBy("employment-terms", "t-1", "validTo", null,
                        changeAt("/periodsOfService/0/terms/0", "{\"validTo\": \"2021-04-01\"}")),
                brokenBy("employment-terms", "t-1", "leaveReasonId", "period_of_service.leave_reason_not_on_leave",
                        changeAt("/refItems", refItem("sick", "LEAVE_REASON", "")),
                        changeAt("/periodsOfService/0/terms/0", "{\"leaveReasonId\": \"sick\"}")),
                brokenBy("employment-terms", "t-1", "contractEndDate", "period_of_service.contract_end_before_terms",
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
        String region = refItem("region", "UNIT_TYPE", "\"rollup\": true, ");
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
                        changeAt("/refItems", refItem("team", "UNIT_TYPE", "\"lateral\": true, ")),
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
                brokenBy("ref-items", "x", "legalEntity", "ref_item.legal_entity_kind",
                        changeAt("/refItems", refItem("x", "GRADE", "\"legalEntity\": true, "))),
                brokenBy("ref-items", "x", "actingHead", "ref_item.acting_head_kind",
                        changeAt("/refItems", refItem("x", "UNIT_TYPE", "\"actingHead\": true, "))),
                brokenBy("ref-items", "x", "lateral", "ref_item.lateral_kind",
                        changeAt("/refItems", refItem("x", "GRADE", "\"lateral\": true, "))),
                brokenBy("ref-items", "x", "rollup", "ref_item.rollup_kind",
                        changeAt("/refItems", refItem("x", "GRADE", "\"rollup\": true, "))),
                brokenBy("ref-items", "x", "lateral", "ref_item.lateral_legal_entity",
                        changeAt("/refItems", refItem("x", "UNIT_TYPE", "\"legalEntity\": true, \"lateral\": true, "))),
                brokenBy("ref-items", "x", "rollup", "ref_item.rollup_lateral",
                        changeAt("/refItems", refItem("x", "UNIT_TYPE", "\"lateral\": true, \"rollup\": true, "))),
                brokenBy("ref-items", "x", "rollup", "ref_item.rollup_legal_entity",
                        changeAt("/refItems", refItem("x", "UNIT_TYPE", "\"legalEntity\": true, \"rollup\": true, "))),
                brokenBy("ref-items", "role-1", "versions", null, changeAt("/refItems/0", "{\"versions\": []}")),
                brokenBy("ref-item-names", "n-2", "validFrom", null,
                        changeAt("/refItems/0/versions/0", "{\"validTo\": \"2021-04-01\"}"),
                        changeAt("/refItems/0/versions",
                                "{\"id\": \"n-2\", \"validFrom\": \"2022-04-01\", " + NAMES + "}")),
                brokenBy("ref-item-names", "n-1", "validTo", null,
                        changeAt("/refItems/0/versions/0", "{\"validTo\": \"2021-04-01\"}"))));
    }
}
