package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.service.RestoreDocument.Case;
import net.exoego.keycloak.fuhito.service.RestoreDocument.Change;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.assertEachBreaks;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.changeAt;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.refItem;

/**
 * Each row with a period that a restore checks, by a document in which the period does not end after it starts. The
 * restore runs with no realm, so a case that passed a check and went on to write would fail.
 */
class RestorePeriodCasesTest {

    /**
     * A row with a period.
     *
     * @param at the JSON pointer of the row
     * @param list the list of the error
     * @param id the name of the ID of the row
     */
    private record Row(String at, String list, String id) {
    }

    private static final List<Row> ROWS = List.of(
            new Row("/refItems/0/versions/0", "ref-item-names", "n-1"),
            new Row("/people/0/versions/0", "person-names", "pn-1"),
            new Row("/orgUnits/0/versions/0", "org-unit-versions", "v-1"),
            new Row("/orgUnits/1/parents/0", "org-unit-parents", "l-1"),
            new Row("/periodsOfService/0", "periods-of-service", "e-1"),
            new Row("/periodsOfService/0/terms/0", "period-of-service-terms", "t-1"),
            new Row("/assignments/0/periods/0", "assignments", "r-1"),
            new Row("/reportingLines/0", "reporting-lines", "rl-1"),
            new Row("/unitRoles/0", "unit-roles", "ur-1"),
            new Row("/qualifications/0", "qualifications", "q-1"));

    private static final List<Change> REPORTING_LINE_AND_QUALIFICATION = List.of(
            changeAt("/refItems", refItem("license", "QUALIFICATION", "")),
            changeAt("/people", "{\"id\": \"p-2\", \"attributes\": {}}"),
            changeAt("", """
                    {"reportingLines": [{"id": "rl-1", "assignmentId": "a-1", "managerPersonId": "p-2",
                                         "kind": "SOLID", "validFrom": "2020-04-01"}],
                     "qualifications": [{"id": "q-1", "personId": "p-1", "kindId": "license",
                                         "validFrom": "2020-04-01", "attributes": {}}]}
                    """));

    // validTo is the first date after a period, so a period that ends on its start has no date.
    @Test
    void aPeriodThatDoesNotEndAfterItStartsFailsTheRestoreAndNothingIsWritten() {
        assertEachBreaks(Stream.of("2019-04-01", "2020-04-01").flatMap(validTo -> ROWS.stream().map(row -> {
            List<Change> changes = new ArrayList<>(REPORTING_LINE_AND_QUALIFICATION);
            changes.add(changeAt(row.at(), "{\"validFrom\": \"2020-04-01\", \"validTo\": \"" + validTo + "\"}"));
            return new Case(row.list(), row.id(), "validTo", null, changes);
        })).toList());
    }
}
