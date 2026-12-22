package net.exoego.keycloak.fuhito.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Optional;

/**
 * The code of a reference item of any kind, such as {@code nurse}. The kind of the item says what the code means. A
 * code of a fixed kind is also a {@link RefItemCode} of that kind.
 *
 * @param value the code
 */
public record AnyRefItemCode(String value) {

    /**
     * Takes the code of an item.
     *
     * @param value the code
     * @throws IllegalArgumentException when the value is not a code
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public AnyRefItemCode {
        if (!Checks.isCode(value)) {
            throw new IllegalArgumentException("Not the code of an item");
        }
    }

    /**
     * Makes the code of an item from the text that a field of a request gives.
     *
     * @param field the name of the field, for the error
     * @param text the text
     * @return the code
     * @throws FuhitoException when the text is missing or is not a code
     */
    public static AnyRefItemCode ofField(String field, String text) {
        return new AnyRefItemCode(Checks.requiredCode(field, text));
    }

    /**
     * Makes the code of an item from the text that a field of a request may give.
     *
     * @param field the name of the field, for the error
     * @param text the text, or null
     * @return the code, or null for none
     * @throws FuhitoException when the text is not a code
     */
    public static AnyRefItemCode ofOptionalField(String field, String text) {
        return text == null ? null : ofField(field, text);
    }

    /**
     * Reads the code that a value of an attribute of the type {@code REF_ITEM} gives.
     *
     * @param value the value of the attribute
     * @return the code, or empty when the value is no text in the form of a code
     */
    public static Optional<AnyRefItemCode> inAttributeValue(Object value) {
        return value instanceof String text && Checks.isCode(text) ? Optional.of(new AnyRefItemCode(text))
                : Optional.empty();
    }

    /**
     * Makes the code of an item from stored text, which a write checked.
     *
     * @param text the stored text, or null
     * @return the code, or null for none
     */
    public static AnyRefItemCode ofStored(String text) {
        return text == null ? null : new AnyRefItemCode(text);
    }

    /**
     * Gives the text of the code of an item for a response or a column.
     *
     * @param code the code, or null
     * @return the code, or null for none
     */
    public static String textOf(AnyRefItemCode code) {
        return code == null ? null : code.value();
    }

    @Override
    @JsonValue
    public String value() {
        return value;
    }

    // A message or a log line joins the code as its text.
    @Override
    public String toString() {
        return value;
    }
}
