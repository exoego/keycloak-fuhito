package net.exoego.keycloak.fuhito.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The number that an employer gives a person, such as {@code E-1001}. No two people have one number at one
 * employer. The number is a code.
 *
 * @param value the number
 */
@Schema(type = SchemaType.STRING, maxLength = 64, pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
public record StaffNumber(String value) {

    /**
     * Takes a staff number.
     *
     * @param value the number
     * @throws IllegalArgumentException when the value is not a code
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public StaffNumber {
        if (!Checks.isCode(value)) {
            throw new IllegalArgumentException("Not a staff number");
        }
    }

    /**
     * Makes a staff number from the text that a field of a request gives.
     *
     * @param field the name of the field, for the error
     * @param text the text
     * @return the staff number
     * @throws FuhitoException when the text is missing or is not a code
     */
    public static StaffNumber ofField(String field, String text) {
        return new StaffNumber(Checks.requiredCode(field, text));
    }

    /**
     * Makes a staff number from the text that a field of a request may give.
     *
     * @param field the name of the field, for the error
     * @param text the text, or null
     * @return the staff number, or null for none
     * @throws FuhitoException when the text is not a code
     */
    public static StaffNumber ofOptionalField(String field, String text) {
        return text == null ? null : ofField(field, text);
    }

    /**
     * Makes a staff number from stored text, which a write checked.
     *
     * @param text the stored text, or null
     * @return the staff number, or null for none
     */
    public static StaffNumber ofStored(String text) {
        return text == null ? null : new StaffNumber(text);
    }

    /**
     * Gives the text of a staff number for a response or a column.
     *
     * @param number the staff number, or null
     * @return the code, or null for none
     */
    public static String textOf(StaffNumber number) {
        return number == null ? null : number.value();
    }

    @Override
    @JsonValue
    public String value() {
        return value;
    }

    // A message or a log line joins the staff number as its text.
    @Override
    public String toString() {
        return value;
    }
}
