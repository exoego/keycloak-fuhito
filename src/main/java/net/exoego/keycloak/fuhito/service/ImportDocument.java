package net.exoego.keycloak.fuhito.service;

import java.util.List;
import java.util.Map;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(
        name = "ImportDocument",
        description = "The data of one import. The document describes the state from the effective date. A new "
                + "thing starts on that date, and a change to an existing thing takes effect on that date. A row "
                + "of a stored thing changes the values that it gives. A key that a row leaves out keeps the "
                + "stored value, and `null` clears it. An empty text, a text of only spaces, and an empty array "
                + "fail. So does a text with spaces around it, where a REST write rejects one.",
        requiredProperties = {"effectiveDate"})
public record ImportDocument(
        @Schema(description = "The date of the state.", format = "date")
        String effectiveDate,
        @Schema(description = "True to do all checks and write nothing.", defaultValue = "false")
        boolean dryRun,
        @Schema(
                description = "The name of the system that the rows come from. A row can give its own `source`. A "
                        + "row that leaves it out, or gives `null`, takes this one. A row matches "
                        + "a stored record that has the ID of the row in that system, whichever system made the "
                        + "record. A new org unit, person, period of service, assignment, or qualification keeps it "
                        + "as the " + "system that made it.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$",
                defaultValue = "import")
        String source,
        List<ImportRefItemRow> refItems,
        List<ImportOrgUnitRow> orgUnits,
        List<ImportPeriodOfServiceRow> periodsOfService,
        List<ImportAssignmentRow> assignments,
        @Schema(description = "The people. They come before the periods of service, which can name them.")
        List<ImportPersonRow> people,
        @Schema(description = "The kinds of reference data that the realm adds. They come first, so that the "
                + "reference items can name them.")
        List<ImportRefKindRow> refKinds,
        @Schema(description = "The definitions of free attributes. They come after the kinds and before the "
                + "reference items, whose attributes they check.")
        List<ImportAttributeDefinitionRow> attributeDefinitions,
        @Schema(description = "The hierarchies. They come before the org units.")
        List<ImportHierarchyRow> hierarchies,
        @Schema(description = "The parents of org units in hierarchies. They come after the org units.")
        List<ImportOrgUnitParentRow> orgUnitParents,
        @Schema(description = "The reporting lines. They come after the assignments.")
        List<ImportReportingLineRow> reportingLines,
        @Schema(description = "The roles over org units. They come after the periods of service.")
        List<ImportUnitRoleRow> unitRoles,
        @Schema(description = "The qualifications. They come after the people.")
        List<ImportQualificationRow> qualifications,
        @Schema(description = "The IDs of other systems. They come after every list of resources.")
        List<ImportExternalIdRow> externalIds,
        @Schema(description = "The change orders. They come first.")
        List<ImportChangeOrderRow> changeOrders) {

    /**
     * Makes a document with no list of kinds.
     *
     * @param effectiveDate the date of the state, as {@code YYYY-MM-DD}
     * @param dryRun true to do all checks and write nothing
     * @param source the name of the system that the rows come from, or null
     * @param refItems the reference items, or null
     * @param orgUnits the org units, or null
     * @param periodsOfService the periods of service, or null
     * @param assignments the assignments, or null
     * @param people the people, or null
     */
    public ImportDocument(String effectiveDate, boolean dryRun, String source, List<ImportRefItemRow> refItems,
            List<ImportOrgUnitRow> orgUnits, List<ImportPeriodOfServiceRow> periodsOfService,
            List<ImportAssignmentRow> assignments, List<ImportPersonRow> people) {
        this(effectiveDate, dryRun, source, refItems, orgUnits, periodsOfService, assignments, people, null, null, null,
                null, null, null, null, null, null);
    }

    /**
     * Makes a document with no list of people.
     *
     * @param effectiveDate the date of the state, as {@code YYYY-MM-DD}
     * @param dryRun true to do all checks and write nothing
     * @param source the name of the system that the rows come from, or null
     * @param refItems the reference items, or null
     * @param orgUnits the org units, or null
     * @param periodsOfService the periods of service, or null
     * @param assignments the assignments, or null
     */
    public ImportDocument(String effectiveDate, boolean dryRun, String source, List<ImportRefItemRow> refItems,
            List<ImportOrgUnitRow> orgUnits, List<ImportPeriodOfServiceRow> periodsOfService,
            List<ImportAssignmentRow> assignments) {
        this(effectiveDate, dryRun, source, refItems, orgUnits, periodsOfService, assignments, null, null, null, null,
                null, null, null, null, null, null);
    }

    /**
     * Makes a document with one list.
     *
     * @param effectiveDate the date of the state, as {@code YYYY-MM-DD}
     * @param dryRun true to do all checks and write nothing
     * @param source the name of the system that the rows come from, or null
     * @param list the name of the list, as the document names it, for example {@code orgUnits}
     * @param rows the rows of the list
     * @return the document
     */
    static ImportDocument ofList(String effectiveDate, boolean dryRun, String source, String list, List<?> rows) {
        Map<String, List<?>> lists = Map.of(list, rows);
        return new ImportDocument(effectiveDate, dryRun, source, rowsOf(lists, "refItems"), rowsOf(lists, "orgUnits"),
                rowsOf(lists, "periodsOfService"), rowsOf(lists, "assignments"), rowsOf(lists, "people"),
                rowsOf(lists, "refKinds"), rowsOf(lists, "attributeDefinitions"), rowsOf(lists, "hierarchies"),
                rowsOf(lists, "orgUnitParents"), rowsOf(lists, "reportingLines"), rowsOf(lists, "unitRoles"),
                rowsOf(lists, "qualifications"), rowsOf(lists, "externalIds"), rowsOf(lists, "changeOrders"));
    }

    // The name of the list tells the type of its rows.
    @SuppressWarnings("unchecked")
    private static <R> List<R> rowsOf(Map<String, List<?>> lists, String list) {
        return (List<R>) lists.get(list);
    }
}
