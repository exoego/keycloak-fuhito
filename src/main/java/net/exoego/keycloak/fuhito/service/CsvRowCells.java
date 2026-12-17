package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.JsonNumbers;
import net.exoego.keycloak.fuhito.domain.NumberText;

/**
 * The cells of one row by column. An empty cell is a key that the row leaves out, and {@code #CLEAR} is a key
 * with null, as in a JSON row. A cell of only spaces fails, as such a text in a JSON row does.
 */
record CsvRowCells(Map<String, String> values, Map<String, String> headers, List<AttributeDefinition> defined,
        Set<String> cleared, Set<String> clears) {

    // The key of the row for a column with another name.
    private static final Map<String, String> KEYS = Map.of("assignmentKind", "kind");
    private static final Set<String> TRUE = Set.of("true", "1", "yes", "y", "はい", "○", "〇");
    private static final Set<String> FALSE = Set.of("false", "0", "no", "n", "いいえ", "×");

    // The names of one language with one field set. Null names stand for names with no field set.
    @FunctionalInterface
    interface NameSetter<T> {
        T withField(T names, String field, String text);
    }

    static CsvRowCells ofCsvRow(Map<String, String> columns, List<String> cells, List<AttributeDefinition> defined) {
        // A comma that should have been in quotes moves every later value one column to the right.
        if (cells.subList(Math.min(columns.size(), cells.size()), cells.size()).stream()
                .anyMatch(cell -> !cell.isEmpty())) {
            throw FuhitoException.invalidValue("csv.too_many_cells",
                    Map.of("columns", Integer.toString(columns.size()), "cells", Integer.toString(cells.size())));
        }
        Map<String, String> values = new LinkedHashMap<>();
        Set<String> cleared = new HashSet<>();
        Set<String> clears = new HashSet<>();
        int i = 0;
        for (String column : columns.keySet()) {
            // A row reads stored data by its cells, before the import checks the row.
            String cell = Checks.storableText(column, i < cells.size() ? cells.get(i) : "");
            String value = CsvCell.fromCellText(cell);
            i++;
            if (!value.isEmpty()) {
                Checks.optionalText(column, value);
            }
            values.put(column, value);
            if (cell.equals(CsvImportService.CLEAR)) {
                clears.add(column);
                if (column.indexOf(':') < 0 && !column.startsWith(CsvImportService.ATTRIBUTE_COLUMN)) {
                    cleared.add(KEYS.getOrDefault(column, column));
                }
            }
        }
        return new CsvRowCells(values, columns, defined, cleared, clears);
    }

    Set<String> nullKeys() {
        return Set.copyOf(cleared);
    }

    // A column of a defined attribute sets it, and #CLEAR removes it. A row with no such column keeps every
    // stored attribute.
    Map<String, Object> readAttributes() {
        if (defined.stream().noneMatch(
                definition -> values.containsKey(CsvImportService.ATTRIBUTE_COLUMN + definition.name()))) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (AttributeDefinition definition : defined) {
            String column = CsvImportService.ATTRIBUTE_COLUMN + definition.name();
            if (clears.contains(column)) {
                result.put(definition.name(), null);
            } else if (definition.multiple()) {
                List<String> items = listOf(column);
                if (items != null) {
                    result.put(definition.name(), items.stream().map(item -> toTypedValue(definition, column, item))
                            .toList());
                }
            } else {
                String text = textOf(column);
                if (text != null) {
                    result.put(definition.name(), toTypedValue(definition, column, text));
                }
            }
        }
        return result;
    }

    // A stored attribute reads back from JSON as Integer, Long, BigInteger, or Double. A value of the same
    // type compares equal to it, so a row that matches what is stored changes nothing. A number must be one
    // that a double gives back the same, as in a JSON row. So a cell such as 1e999999999 fails before its
    // digits are made.
    private static Object asJson(String column, String text) {
        BigDecimal value = parseNumber(column, text);
        if (!JsonNumbers.fitsDouble(value)) {
            throw badNumber(column, text);
        }
        BigDecimal stripped = value.stripTrailingZeros();
        if (stripped.scale() > 0) {
            return value.doubleValue();
        }
        BigInteger whole = stripped.toBigIntegerExact();
        if (whole.bitLength() < Integer.SIZE) {
            return whole.intValue();
        }
        return whole.bitLength() < Long.SIZE ? (Object) whole.longValue() : whole;
    }

    // A cell of a value of a type that a row names, such as the value to fill of a definition. A type that is
    // not one of the types keeps the text, and the import rejects the type.
    Object valueOfType(String column, String type, boolean multiple) {
        AttributeDefinition.Type of = Arrays.stream(AttributeDefinition.Type.values())
                .filter(each -> each.name().equals(type))
                .findFirst()
                .orElse(AttributeDefinition.Type.STRING);
        if (multiple) {
            List<String> items = listOf(column);
            return items == null ? null : items.stream().map(item -> toTypedValue(of, column, item)).toList();
        }
        String text = textOf(column);
        return text == null ? null : toTypedValue(of, column, text);
    }

    private static Object toTypedValue(AttributeDefinition definition, String column, String text) {
        return toTypedValue(definition.type(), column, text);
    }

    // The definition checks a text later, as it does for a JSON import.
    private static Object toTypedValue(AttributeDefinition.Type type, String column, String text) {
        return switch (type) {
            case NUMBER -> asJson(column, text);
            case BOOLEAN -> parseBoolean(column, text);
            case STRING, DATE, REF_ITEM -> text;
        };
    }

    List<String> listOf(String field) {
        return clears.contains(field) ? null : ListCell.readItems(field, values.getOrDefault(field, ""));
    }

    boolean isBlank(String field) {
        return values.getOrDefault(field, "").isEmpty();
    }

    String textOf(String field) {
        String value = values.getOrDefault(field, "");
        return value.isEmpty() || clears.contains(field) ? null : value;
    }

    // A number has the form of a number of JSON, as in a JSON row. Java would also read ５ and +5.
    Integer integerOf(String field) {
        return parseField(field, value -> (int) NumberText.wholeNumber(value, Integer.MIN_VALUE, Integer.MAX_VALUE)
                .orElseThrow(() -> badNumber(field, value)));
    }

    BigDecimal decimalOf(String field) {
        return parseField(field, value -> parseNumber(field, value));
    }

    private static BigDecimal parseNumber(String field, String value) {
        return NumberText.decimalNumber(value).orElseThrow(() -> badNumber(field, value));
    }

    private static FuhitoException badNumber(String field, String value) {
        return FuhitoException.invalidValue("csv.bad_number", Map.of("field", field, "value", value));
    }

    // A cell of only spaces is blank, as in a JSON row.
    LocalDate dateOf(String field) {
        return parseField(field, value -> Checks.optionalDate(field, Checks.optionalText(field, value)));
    }

    // An ID is the text of a UUID in lower case, as in a JSON row.
    <T extends ExtensionId> T idOf(String field, Function<String, T> kind) {
        return parseField(field, value -> kind.apply(checkedId(field, value)));
    }

    <T extends ExtensionId> List<T> idsOf(String field, Function<String, T> kind) {
        List<String> items = listOf(field);
        return items == null ? null : items.stream().map(item -> kind.apply(checkedId(field, item))).toList();
    }

    private static String checkedId(String field, String value) {
        if (!ExtensionId.hasForm(value)) {
            throw FuhitoException.invalidValue("invalid.id", Map.of("field", field, "value", value));
        }
        return value;
    }

    Boolean booleanOf(String field) {
        return parseField(field, value -> parseBoolean(field, value));
    }

    private static Boolean parseBoolean(String field, String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        if (TRUE.contains(lower)) {
            return true;
        }
        if (FALSE.contains(lower)) {
            return false;
        }
        throw FuhitoException.invalidValue("csv.bad_boolean", Map.of("field", field, "value", value));
    }

    private <T> T parseField(String field, Function<String, T> parse) {
        String value = textOf(field);
        return value == null ? null : parse.apply(value);
    }

    // The primary language of the cell, or else the stored one, which places the cells of the primary names.
    String primaryLanguage(Supplier<Optional<String>> stored) {
        String language = textOf("primaryLanguage");
        if (language == null && CsvImportService.UNIT_NAMES.stream().anyMatch(field -> !isBlank(field))) {
            language = stored.get().orElse(null);
        }
        return language == null ? null : Checks.languageTag("primaryLanguage", language);
    }

    // The columns with no language set the primary names. A column like "name:en" sets the names of one
    // language, and "name:en" with #CLEAR removes them, so the other names of that language stay blank. The
    // import keeps the other names that are stored. The cells of a row give each language in one text.
    <T> Map<String, T> readNames(String primaryLanguage, List<String> fields, NameSetter<T> set) {
        List<String> given = fields.stream().filter(field -> !isBlank(field)).toList();
        Map<String, T> result = new LinkedHashMap<>();
        Set<String> removed = new HashSet<>();
        Map<String, String> others = new LinkedHashMap<>();
        Map<String, String> texts = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        if (!given.isEmpty() && primaryLanguage != null) {
            texts.put(primaryLanguage, primaryLanguage);
        }
        values.forEach((column, value) -> {
            int colon = column.indexOf(':');
            if (colon < 0 || value.isEmpty() || column.startsWith(CsvImportService.ATTRIBUTE_COLUMN)) {
                return;
            }
            String field = column.substring(0, colon);
            String language = Checks.languageTag(column, column.substring(colon + 1));
            if (!texts.computeIfAbsent(language, text -> language).equals(language)
                    || (language.equals(primaryLanguage) && given.contains(field))) {
                throw FuhitoException.invalidValue("invalid.duplicate_language",
                        Map.of("field", headers.get(column), "value", language));
            }
            if (field.equals("name") && clears.contains(column)) {
                removed.add(language);
                result.put(language, null);
            } else {
                others.put(column, language);
                result.put(language, setName(result.get(language), language, field, column, set));
            }
        });
        given.forEach(field -> others.put(field, primaryLanguage));
        others.forEach((column, language) -> {
            if (removed.contains(language)) {
                throw FuhitoException.invalidValue("csv.clear_conflict",
                        Map.of("field", headers.get(column), "value", language));
            }
        });
        if (given.isEmpty()) {
            return result.isEmpty() ? null : result;
        }
        if (primaryLanguage == null) {
            throw FuhitoException.invalidValue("invalid.required", Map.of("field", "primaryLanguage"));
        }
        T primary = result.get(primaryLanguage);
        for (String field : given) {
            primary = setName(primary, primaryLanguage, field, field, set);
        }
        result.put(primaryLanguage, primary);
        return result;
    }

    private <T> T setName(T names, String language, String field, String column, NameSetter<T> set) {
        if (clears.contains(column)) {
            cleared.add("names." + language + "." + field);
        }
        return set.withField(names, field, textOf(column));
    }
}
