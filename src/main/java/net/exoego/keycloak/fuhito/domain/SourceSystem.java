package net.exoego.keycloak.fuhito.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The name of an outside system, such as {@code hr}. A record keeps the system that made it, and an external ID
 * keeps the system that gave it. The name is a code.
 *
 * @param value the code of the system
 */
@Schema(type = SchemaType.STRING, maxLength = 64, pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
public record SourceSystem(String value) {

    /**
     * Takes the code of a system.
     *
     * @param value the code of the system
     * @throws IllegalArgumentException when the value is not a code
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public SourceSystem {
        if (!Checks.isCode(value)) {
            throw new IllegalArgumentException("Not the code of a system");
        }
    }

    /**
     * Makes a system from the text that a field of a request gives.
     *
     * @param field the name of the field, for the error
     * @param text the text
     * @return the system
     * @throws FuhitoException when the text is missing or is not a code
     */
    public static SourceSystem ofField(String field, String text) {
        return new SourceSystem(Checks.requiredCode(field, text));
    }

    /**
     * Makes a system from the text that a field of a request may give.
     *
     * @param field the name of the field, for the error
     * @param text the text, or null
     * @return the system, or null for none
     * @throws FuhitoException when the text is not a code
     */
    public static SourceSystem ofOptionalField(String field, String text) {
        return text == null ? null : ofField(field, text);
    }

    /**
     * Makes a system from stored text, which a write checked.
     *
     * @param text the stored text, or null
     * @return the system, or null for none
     */
    public static SourceSystem ofStored(String text) {
        return text == null ? null : new SourceSystem(text);
    }

    /**
     * Gives the code of a system for a response or a column.
     *
     * @param system the system, or null
     * @return the code, or null for none
     */
    public static String textOf(SourceSystem system) {
        return system == null ? null : system.value();
    }

    @Override
    @JsonValue
    public String value() {
        return value;
    }

    // A message or a log line joins the system as its code.
    @Override
    public String toString() {
        return value;
    }
}
