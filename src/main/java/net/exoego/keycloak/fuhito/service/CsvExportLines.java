package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;

/**
 * The header, the cells, and the lines of an exported CSV file.
 */
final class CsvExportLines {

    // The mark that tells a spreadsheet that the file is UTF-8.
    private static final String BYTE_ORDER_MARK = "﻿";

    private CsvExportLines() {
    }

    /**
     * Requires that the header has every other language of the names of a unit.
     *
     * @param unitId the ID of the unit
     * @param names the names of the unit on the date of the file
     * @param languages the other languages that the header has
     * @throws FuhitoException when another write gave the unit a name in a new language after the header was written,
     *         as the row would leave that name out
     */
    static void requireInHeader(OrgUnitId unitId, Localized<?> names, Set<Locale> languages) {
        names.byLanguage().keySet().stream()
                .filter(language -> !language.equals(names.primaryLanguage()) && !languages.contains(language))
                .findFirst()
                .ifPresent(language -> {
                    throw FuhitoException.dataConflict("csv.export_changed",
                            Map.of("id", unitId, "language", language));
                });
    }

    // These kinds keep no system that made them, so a row has the first of their IDs by system. Any ID of the
    // thing loads again, as the file has its own ID too.
    static List<String> withIds(ExternalIdLists ids, ResourceId<?> id, String... cells) {
        List<String> row = new ArrayList<>(List.of(id.value()));
        row.addAll(firstExternalId(ids, id));
        row.addAll(List.of(cells));
        return row;
    }

    private static List<String> firstExternalId(ExternalIdLists ids, ResourceId<?> id) {
        return ids.ofResource(id, null).stream()
                .findFirst()
                .map(row -> List.of(row.externalId().value(), SourceSystem.textOf(row.source())))
                .orElse(List.of("", ""));
    }

    // The columns with no language have the primary names. The other languages have columns of their own.
    static void addOtherLanguages(Localized<?> names, Set<Locale> languages) {
        names.byLanguage().keySet().stream()
                .filter(language -> !language.equals(names.primaryLanguage()))
                .forEach(languages::add);
    }

    // A file leaves the columns of a language empty for a resource whose primary language it is.
    static <T> T otherLanguage(Localized<T> names, Locale language) {
        return language.equals(names.primaryLanguage()) ? null : names.byLanguage().get(language);
    }

    static List<String> nameCells(OrgUnitName names) {
        return names == null ? List.of("", "", "")
                : List.of(names.name(), textOf(names.shortName()), textOf(names.phoneticName()));
    }

    static List<String> nameCells(PersonName names) {
        return names == null ? List.of("", "") : List.of(names.name(), textOf(names.phoneticName()));
    }

    static String nameCell(RefItemName name) {
        return name == null ? "" : name.name();
    }

    static String nameCell(RefKindName name) {
        return name == null ? "" : name.name();
    }

    static List<String> headersOf(List<String> fields, boolean japanese) {
        List<String> header = new ArrayList<>();
        fields.forEach(field -> header.add(headerOf(field, japanese)));
        return header;
    }

    static void writeHeader(Consumer<String> csv, List<String> header) {
        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, header);
    }

    static String headerOf(String field, boolean japanese) {
        return japanese ? CsvImportService.HEADERS.getOrDefault(field, field) : field;
    }

    // The database keeps two decimals, so 80.5 reads as 80.50.
    static String plainNumber(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    static String textOf(Object value) {
        if (value instanceof List<?> list) {
            return ListCell.writeItems(list);
        }
        return Objects.toString(value, "");
    }

    // A cell with a comma, a quote, or a line break is in quotes, with each quote doubled.
    static void writeLine(Consumer<String> csv, List<String> cells) {
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                line.append(',');
            }
            String cell = CsvCell.toCellText(cells.get(i));
            if (cell.contains(",") || cell.contains("\"") || cell.contains("\n") || cell.contains("\r")) {
                line.append('"').append(cell.replace("\"", "\"\"")).append('"');
            } else {
                line.append(cell);
            }
        }
        csv.accept(line.append("\r\n").toString());
    }
}
