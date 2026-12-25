package net.exoego.keycloak.fuhito.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Compares the tables under "Columns" in docs/import.md with the columns that a CSV file of each list can have, in
 * English and in Japanese.
 */
class CsvColumnsDocumentTest {

    // The line above each table, and the list of the table.
    private static final Map<String, String> LISTS = Map.ofEntries(
            Map.entry("Kinds of reference data.", "refKinds"),
            Map.entry("Attribute definitions.", "attributeDefinitions"),
            Map.entry("Hierarchies.", "hierarchies"),
            Map.entry("Reference items.", "refItems"),
            Map.entry("Org units.", "orgUnits"),
            Map.entry("Parents in hierarchies.", "orgUnitParents"),
            Map.entry("People.", "people"),
            Map.entry("Periods of service.", "periodsOfService"),
            Map.entry("Assignments.", "assignments"),
            Map.entry("Reporting lines.", "reportingLines"),
            Map.entry("Roles over org units.", "unitRoles"),
            Map.entry("Qualifications.", "qualifications"),
            Map.entry("IDs of other systems.", "externalIds"),
            Map.entry("Change orders.", "changeOrders"));
    private static final Pattern ROW = Pattern.compile("\\| `([^`]+)` \\| `([^`]+)` \\|");

    @Test
    void eachTableHasTheColumnsOfItsListInBothLanguages() throws IOException {
        Map<String, Map<String, String>> taken = new TreeMap<>();
        CsvImportService.FIELDS.forEach((kind, fields) -> {
            Map<String, String> columns = new TreeMap<>();
            fields.forEach(field -> columns.put(field, CsvImportService.HEADERS.get(field)));
            taken.put(kind.list, columns);
        });
        List<String> problems = new ArrayList<>();

        Map<String, Map<String, String>> tables = tablesOf(Path.of("docs/import.md"), problems);

        assertEquals(List.of(), problems);
        assertEquals(taken, tables);
    }

    private static Map<String, Map<String, String>> tablesOf(Path document, List<String> problems)
            throws IOException {
        List<String> lines = Files.readAllLines(document, StandardCharsets.UTF_8);
        Map<String, Map<String, String>> tables = new TreeMap<>();
        Map<String, String> table = null;
        for (int i = lines.indexOf("### Columns") + 1; !lines.get(i).startsWith("## "); i++) {
            String line = lines.get(i);
            Matcher row = ROW.matcher(line);
            if (LISTS.containsKey(line)) {
                table = new TreeMap<>();
                tables.put(LISTS.get(line), table);
            } else if (!row.matches()) {
                // An empty line and the two lines of the head of a table keep it open.
                table = line.isEmpty() || line.startsWith("|") ? table : null;
            } else if (table == null) {
                problems.add("line " + (i + 1) + " is a row of a table with no list");
            } else if (table.put(row.group(1), row.group(2)) != null) {
                problems.add("line " + (i + 1) + " names the column " + row.group(1) + " again");
            }
        }
        return tables;
    }
}
