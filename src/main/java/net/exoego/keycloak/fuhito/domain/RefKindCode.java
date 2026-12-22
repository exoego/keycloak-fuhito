package net.exoego.keycloak.fuhito.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The code of a kind of reference items. A fixed kind has the name of its {@link RefKind}, such as {@code GRADE}.
 * A kind that a realm adds has its own code, such as {@code SKILL}.
 *
 * @param value the code
 */
@Schema(type = SchemaType.STRING, maxLength = 64, pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
public record RefKindCode(String value) {

    /**
     * Takes the code of a kind.
     *
     * @param value the code
     * @throws IllegalArgumentException when the value is not a code
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public RefKindCode {
        if (!Checks.isCode(value)) {
            throw new IllegalArgumentException("Not the code of a kind");
        }
    }

    /**
     * Tells whether this is the code of a fixed kind.
     *
     * @param fixed the fixed kind
     * @return true when the code is the name of that kind
     */
    public boolean isCodeOf(RefKind fixed) {
        return value.equals(fixed.name());
    }

    /**
     * Makes the code of a kind from the text that a field of a request gives.
     *
     * @param field the name of the field, for the error
     * @param text the text
     * @return the code
     * @throws FuhitoException when the text is missing or is not a code
     */
    public static RefKindCode ofField(String field, String text) {
        return new RefKindCode(Checks.requiredCode(field, text));
    }

    /**
     * Makes the code of a kind from the text that a field of a request may give.
     *
     * @param field the name of the field, for the error
     * @param text the text, or null
     * @return the code, or null for none
     * @throws FuhitoException when the text is not a code
     */
    public static RefKindCode ofOptionalField(String field, String text) {
        return text == null ? null : ofField(field, text);
    }

    /**
     * Makes the code of a kind from stored text, which a write checked.
     *
     * @param text the stored text, or null
     * @return the code, or null for none
     */
    public static RefKindCode ofStored(String text) {
        return text == null ? null : new RefKindCode(text);
    }

    /**
     * Gives the text of the code of a kind for a response or a column.
     *
     * @param code the code, or null
     * @return the code, or null for none
     */
    public static String textOf(RefKindCode code) {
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
