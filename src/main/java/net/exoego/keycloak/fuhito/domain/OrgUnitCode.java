package net.exoego.keycloak.fuhito.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The code of an org unit, such as {@code SALES-1}. No two units have one code on one date.
 *
 * @param value the code
 */
@Schema(type = SchemaType.STRING, maxLength = 64, pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
public record OrgUnitCode(String value) {

    /**
     * Takes the code of an org unit.
     *
     * @param value the code
     * @throws IllegalArgumentException when the value is not a code
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public OrgUnitCode {
        if (!Checks.isCode(value)) {
            throw new IllegalArgumentException("Not the code of an org unit");
        }
    }

    /**
     * Makes the code of an org unit from the text that a field of a request gives.
     *
     * @param field the name of the field, for the error
     * @param text the text
     * @return the code
     * @throws FuhitoException when the text is missing or is not a code
     */
    public static OrgUnitCode ofField(String field, String text) {
        return new OrgUnitCode(Checks.requiredCode(field, text));
    }

    /**
     * Makes the code of an org unit from the text that a field of a request may give.
     *
     * @param field the name of the field, for the error
     * @param text the text, or null
     * @return the code, or null for none
     * @throws FuhitoException when the text is not a code
     */
    public static OrgUnitCode ofOptionalField(String field, String text) {
        return text == null ? null : ofField(field, text);
    }

    /**
     * Makes the code of an org unit from stored text, which a write checked.
     *
     * @param text the stored text, or null
     * @return the code, or null for none
     */
    public static OrgUnitCode ofStored(String text) {
        return text == null ? null : new OrgUnitCode(text);
    }

    /**
     * Gives the text of the code of an org unit for a response or a column.
     *
     * @param code the code, or null
     * @return the code, or null for none
     */
    public static String textOf(OrgUnitCode code) {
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
