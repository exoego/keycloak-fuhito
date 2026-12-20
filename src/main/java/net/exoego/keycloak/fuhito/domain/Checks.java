package net.exoego.keycloak.fuhito.domain;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.IllformedLocaleException;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Checks for values that come from a request.
 */
public final class Checks {

    /**
     * The longest code.
     */
    public static final int MAX_CODE_LENGTH = 64;

    /**
     * The longest name, in characters.
     */
    public static final int MAX_NAME_LENGTH = 255;

    /**
     * The longest language tag.
     */
    public static final int MAX_LANGUAGE_TAG_LENGTH = 64;

    /**
     * The first date that the extension takes.
     */
    public static final LocalDate FIRST_DATE = LocalDate.of(1, 1, 1);

    /**
     * The last date that the extension takes.
     */
    public static final LocalDate LAST_DATE = LocalDate.of(9999, 12, 31);

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private static final Pattern CODE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]*");

    private Checks() {
    }

    /**
     * Requires a value.
     *
     * @param <T> the type of the value
     * @param field the name of the field, for the error
     * @param value the value
     * @return the value
     * @throws FuhitoException when the value is missing
     */
    public static <T> T requiredValue(String field, T value) {
        if (value == null) {
            throw FuhitoException.invalidValue("invalid.required", Map.of("field", field));
        }
        return value;
    }

    /**
     * Requires at most one of two fields that name one thing in two ways, so that neither is dropped.
     *
     * @param field the name of the first field, for the error
     * @param value the value of the first field, or null
     * @param otherField the name of the other field, for the error
     * @param other the value of the other field, or null
     * @throws FuhitoException when both fields have a value
     */
    public static void notBoth(String field, Object value, String otherField, Object other) {
        if (value != null && other != null) {
            throw FuhitoException.invalidValue("invalid.twice", Map.of("field", field, "otherField", otherField));
        }
    }

    /**
     * Requires a code of ASCII letters, digits, underscores, dots, and hyphens that starts with a letter or digit.
     *
     * @param field the name of the field, for the error
     * @param value the code
     * @return the code
     * @throws FuhitoException when the code is missing or has a bad form
     */
    public static String requiredCode(String field, String value) {
        requiredValue(field, value);
        if (!isCode(value)) {
            throw FuhitoException.invalidValue("invalid.code", Map.of("field", field));
        }
        return value;
    }

    /**
     * Tells whether a text is a code, as {@link #requiredCode(String, String)} takes it.
     *
     * @param value the text, or null
     * @return true when the text is a code
     */
    public static boolean isCode(String value) {
        return value != null && fitsColumn(value, MAX_CODE_LENGTH) && CODE.matcher(value).matches();
    }

    /**
     * Requires that a write of a stored resource gives no other value of a field that never changes. A write that
     * leaves the field out keeps the stored value, and so does one that gives the stored value, as a read has it.
     *
     * @param field the name of the field, for the error
     * @param stored the stored value, or null
     * @param given the value of the write, or null
     * @throws FuhitoException when the write gives another value
     */
    public static void fixedValue(String field, Object stored, Object given) {
        if (givenDiffers(stored, given)) {
            throw FuhitoException.invalidValue("invalid.value_fixed", Map.of("field", field));
        }
    }

    /**
     * Requires that a write of a stored resource gives no value of a field but one of the stored ones. It is for a
     * field that the write does not change but that has other values on other dates, such as a parent.
     *
     * @param field the name of the field, for the error
     * @param stored the stored values
     * @param given the value of the write, or null
     * @throws FuhitoException when the write gives another value
     */
    public static void fixedAmong(String field, Collection<?> stored, Object given) {
        if (given != null && !stored.contains(given)) {
            throw FuhitoException.invalidValue("invalid.value_fixed", Map.of("field", field));
        }
    }

    /**
     * Requires that two fields that are two names of one thing name the same one, when a request gives both, as a
     * read gives them. A request that leaves out the other field agrees. The values compare as in
     * {@link #fixedValue(String, Object, Object)}.
     *
     * @param field the name of the first field, for the error
     * @param named the value of the other field that names what the first field names, or null when there is none
     * @param otherField the name of the other field, for the error
     * @param other the value of the other field, or null
     * @throws FuhitoException when the other field names another thing
     */
    public static void bothAgree(String field, Object named, String otherField, Object other) {
        if (givenDiffers(named, other)) {
            throw FuhitoException.invalidValue("invalid.mismatch", Map.of("field", field, "otherField", otherField));
        }
    }

    private static boolean givenDiffers(Object expected, Object given) {
        return given != null && !given.equals(expected);
    }

    /**
     * Requires a name that is not blank and not too long, with no spaces around it and no hidden character. Length
     * counts characters, not bytes. A name may have the two joiners U+200C and U+200D, because names in Persian and
     * in scripts of India need them.
     *
     * @param field the name of the field, for the error
     * @param value the name
     * @return the same name
     * @throws FuhitoException when the name is missing, blank, too long, has spaces around it, or has a hidden
     *         character, as {@link TextChecks#visibleText(String, String)} finds it
     */
    public static String requiredName(String field, String value) {
        requiredValue(field, value);
        if (value.isBlank() || !fitsColumn(value, MAX_NAME_LENGTH)) {
            throw FuhitoException.invalidValue("invalid.name", Map.of("field", field));
        }
        return TextChecks.visibleName(field, unpaddedText(field, value));
    }

    /**
     * Requires a text with no white space at its start or at its end, as {@link String#strip()} finds it. So a tab,
     * a line break, and the full-width space count. A write stores a text as it is sent, so that a read gives back
     * the same text.
     *
     * @param field the name of the field, for the error
     * @param value the text, or null
     * @return the text, or null
     * @throws FuhitoException when the text starts or ends with white space
     */
    public static String unpaddedText(String field, String value) {
        if (value != null && value.strip().length() != value.length()) {
            throw FuhitoException.invalidValue("invalid.surrounding_space", Map.of("field", field));
        }
        return value;
    }

    /**
     * Tells whether a text fits a column of a number of characters. The column counts one character for each code
     * point, so an emoji is one character, though Java holds it in two chars.
     *
     * @param value the text
     * @param length the number of characters of the column
     * @return true when the text has at most that many characters
     */
    public static boolean fitsColumn(String value, int length) {
        return value.codePointCount(0, value.length()) <= length;
    }

    /**
     * Checks a text that may be missing, as {@link #optionalText(String, String)} does, and requires that it fits
     * its column.
     *
     * @param field the name of the field, for the error
     * @param value the text, or null
     * @param length the number of characters of the column
     * @return the text, or null
     * @throws FuhitoException when the text is empty, only spaces, or has more characters than the column
     */
    public static String optionalText(String field, String value, int length) {
        if (optionalText(field, value) != null && !fitsColumn(value, length)) {
            throw FuhitoException.invalidValue("invalid.too_long",
                    Map.of("field", field, "max", Integer.toString(length)));
        }
        return value;
    }

    /**
     * Checks a text that may be missing. Null is the way to give no value, so an empty text fails.
     *
     * @param field the name of the field, for the error
     * @param value the text, or null
     * @return the text, or null
     * @throws FuhitoException when the text is empty or only spaces
     */
    public static String optionalText(String field, String value) {
        if (value != null && value.isBlank()) {
            throw FuhitoException.invalidValue("invalid.blank", Map.of("field", field));
        }
        return value;
    }

    /**
     * Requires a text that the database stores as it is sent. A text column cannot hold NUL, and UTF-8 has no form
     * for half of a surrogate pair.
     *
     * @param field the name of the field, for the error
     * @param value the text, or null
     * @return the text, or null
     * @throws FuhitoException when the text has NUL or half of a surrogate pair. The error names the code point.
     */
    public static String storableText(String field, String value) {
        return TextChecks.withoutRefused(field, value, c -> c == 0 || Character.getType(c) == Character.SURROGATE,
                "invalid.character");
    }

    /**
     * Checks a list that may be missing. Null is the way to give no items, so an empty list fails.
     *
     * @param <C> the type of the list
     * @param field the name of the field, for the error
     * @param value the list, or null
     * @return the list, or null
     * @throws FuhitoException when the list is empty
     */
    public static <C extends Collection<?>> C optionalList(String field, C value) {
        if (value != null && value.isEmpty()) {
            throw FuhitoException.invalidValue("invalid.blank", Map.of("field", field));
        }
        return value;
    }

    /**
     * Checks a code that may be missing.
     *
     * @param field the name of the field, for the error
     * @param value the code, or null
     * @return the code, or null
     * @throws FuhitoException when the code has a bad form
     */
    public static String optionalCode(String field, String value) {
        return value == null ? null : requiredCode(field, value);
    }

    /**
     * Checks a name that may be missing.
     *
     * @param field the name of the field, for the error
     * @param value the name, or null
     * @return the same name, or null
     * @throws FuhitoException when the name is bad, as {@link #requiredName(String, String)} says
     */
    public static String optionalName(String field, String value) {
        return value == null ? null : requiredName(field, value);
    }

    /**
     * Reads a date in the form {@code YYYY-MM-DD}, from {@link #FIRST_DATE} to {@link #LAST_DATE}.
     *
     * @param field the name of the field, for the error
     * @param value the text, or null
     * @return the date, or null when the text is null
     * @throws FuhitoException when the text is not such a date
     */
    public static LocalDate optionalDate(String field, String value) {
        if (value == null) {
            return null;
        }
        try {
            return inRange(LocalDate.parse(value));
        } catch (DateTimeException e) {
            throw FuhitoException.invalidValue("invalid.date", Map.of("field", field, "value", value)).causedBy(e);
        }
    }

    /**
     * Reads a required date in the form {@code YYYY-MM-DD}, from {@link #FIRST_DATE} to {@link #LAST_DATE}.
     *
     * @param field the name of the field, for the error
     * @param value the text
     * @return the date
     * @throws FuhitoException when the text is missing or not such a date
     */
    public static LocalDate requiredDate(String field, String value) {
        return optionalDate(field, requiredValue(field, value));
    }

    /**
     * Requires a date from {@link #FIRST_DATE} to {@link #LAST_DATE}. Java reads other dates too, but PostgreSQL
     * cannot hold some of them and gives year 0 back as year 1. These are the years that {@code YYYY-MM-DD} writes
     * with no sign, without year 0.
     *
     * @param date the date
     * @return the date
     * @throws DateTimeException when the date is outside that range
     */
    public static LocalDate inRange(LocalDate date) {
        if (date.isBefore(FIRST_DATE) || date.isAfter(LAST_DATE)) {
            throw new DateTimeException(date + " is not from " + FIRST_DATE + " to " + LAST_DATE);
        }
        return date;
    }

    /**
     * Builds a period from two dates.
     *
     * @param from the first date
     * @param to the first date after the period, or null for no end
     * @return the period
     * @throws FuhitoException when the end is not after the start
     */
    public static ValidPeriod validPeriod(LocalDate from, LocalDate to) {
        if (to != null && !to.isAfter(from)) {
            throw FuhitoException.invalidValue("invalid.period", Map.of("validFrom", from.toString(), "validTo",
                    to.toString()));
        }
        return new ValidPeriod(from, to);
    }

    /**
     * Requires that a write of a stored resource names the version that the resource has.
     *
     * @param version the version that the caller read, or null when the request has none
     * @param current the version that the resource has
     * @throws FuhitoException when the request has no version, or another one. The error of another one has the
     *         current version.
     */
    public static void currentVersion(Long version, long current) {
        if (version == null) {
            throw FuhitoException.invalidValue("version.required", Map.of());
        }
        if (version != current) {
            throw FuhitoException.dataConflict("version.conflict", Map.of("version", Long.toString(current)));
        }
    }

    /**
     * Checks a share of full-time work in percent.
     *
     * @param field the name of the field, for the error
     * @param value the percentage, or null
     * @return the percentage, or null
     * @throws FuhitoException when the value is not above 0, is above 100, or has more than 2 decimals
     */
    public static BigDecimal optionalPercent(String field, BigDecimal value) {
        if (value == null) {
            return null;
        }
        if (value.signum() <= 0 || value.compareTo(HUNDRED) > 0 || value.stripTrailingZeros().scale() > 2) {
            // 1e999999999 has a billion digits without an exponent.
            throw FuhitoException.invalidValue("invalid.percent", Map.of("field", field, "value", value.toString()));
        }
        return value;
    }

    /**
     * Reads the name of an enum constant.
     *
     * @param <E> the enum type
     * @param field the name of the field, for the error
     * @param type the enum type
     * @param value the name, or null
     * @param fallback the result when the name is null
     * @return the constant
     * @throws FuhitoException when the enum has no such constant
     */
    public static <E extends Enum<E>> E optionalEnum(String field, Class<E> type, String value, E fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw FuhitoException.invalidValue("invalid.choice", Map.of("field", field, "value", value)).causedBy(e);
        }
    }

    /**
     * Reads a language tag, for example {@code ja}, {@code en-US}, or {@code zh-Hant}. The tag stays as sent, so
     * {@code JA} stays {@code JA}.
     *
     * @param field the name of the field, for the error
     * @param tag the tag
     * @return the tag
     * @throws FuhitoException when the tag is missing, bad, {@code und}, or too long
     */
    public static String languageTag(String field, String tag) {
        FuhitoException bad =
                FuhitoException.invalidValue("invalid.language_tag",
                        Map.of("field", field, "value", String.valueOf(tag)));
        if (tag == null) {
            throw bad;
        }
        try {
            // An empty tag gives "und", with no exception.
            if (new Locale.Builder().setLanguageTag(tag).build().toLanguageTag().equals("und")
                    || !fitsColumn(tag, MAX_LANGUAGE_TAG_LENGTH)) {
                throw bad;
            }
            return tag;
        } catch (IllformedLocaleException e) {
            throw bad.causedBy(e);
        }
    }
}
