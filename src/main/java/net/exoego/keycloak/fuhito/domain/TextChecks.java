package net.exoego.keycloak.fuhito.domain;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * Checks for the characters of a text that comes from a request.
 */
public final class TextChecks {

    private TextChecks() {
    }

    /**
     * Requires a text with no hidden character. These are the control characters with the line breaks, and the format
     * characters, such as a zero-width space or a character that turns the direction of the text. Two texts that
     * differ only in them look the same.
     *
     * @param field the name of the field, for the error
     * @param value the text, or null
     * @return the text, or null
     * @throws FuhitoException when the text has a hidden character. The error names the code point.
     */
    public static String visible(String field, String value) {
        return without(field, value, TextChecks::hidden, "invalid.hidden_character");
    }

    /**
     * Requires an ID that another system gives, with no spaces around it and no hidden character, and in the Unicode
     * form NFC. Two IDs match only when they are the same text, so one ID in two forms would name two things.
     *
     * @param field the name of the field, for the error
     * @param value the ID, or null
     * @return the ID, or null
     * @throws FuhitoException when the ID has another form
     */
    public static String externalId(String field, String value) {
        visible(field, Checks.unpadded(field, value));
        if (value != null && !Normalizer.isNormalized(value, Normalizer.Form.NFC)) {
            throw FuhitoException.invalid("invalid.not_nfc", Map.of("field", field));
        }
        return value;
    }

    // Names in Persian and in scripts of India need the two joiners.
    static String visibleName(String field, String value) {
        return without(field, value, c -> hidden(c) && c != 0x200C && c != 0x200D, "invalid.hidden_character");
    }

    private static boolean hidden(int codePoint) {
        return switch (Character.getType(codePoint)) {
            case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> true;
            default -> false;
        };
    }

    static String without(String field, String value, IntPredicate refused, String code) {
        if (value != null) {
            value.codePoints().filter(refused).findFirst().ifPresent(c -> {
                throw FuhitoException.invalid(code,
                        Map.of("field", field, "codePoint", String.format(Locale.ROOT, "U+%04X", c)));
            });
        }
        return value;
    }
}
