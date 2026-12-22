package net.exoego.keycloak.fuhito.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The code of a hierarchy, such as {@code default}. It is unique in the realm and never changes.
 *
 * @param value the code
 */
@Schema(type = SchemaType.STRING, maxLength = 64, pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
public record HierarchyCode(String value) {

    /**
     * The code of the hierarchy that every realm has.
     */
    public static final HierarchyCode DEFAULT = new HierarchyCode("default");

    /**
     * Takes the code of a hierarchy.
     *
     * @param value the code
     * @throws IllegalArgumentException when the value is not a code
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public HierarchyCode {
        if (!Checks.isCode(value)) {
            throw new IllegalArgumentException("Not the code of a hierarchy");
        }
    }

    /**
     * Makes the code of a hierarchy from the text that a field of a request gives.
     *
     * @param field the name of the field, for the error
     * @param text the text
     * @return the code
     * @throws FuhitoException when the text is missing or is not a code
     */
    public static HierarchyCode ofField(String field, String text) {
        return new HierarchyCode(Checks.requiredCode(field, text));
    }

    /**
     * Makes the code of a hierarchy from the text that a field of a request may give.
     *
     * @param field the name of the field, for the error
     * @param text the text, or null
     * @return the code, or null for none
     * @throws FuhitoException when the text is not a code
     */
    public static HierarchyCode ofOptionalField(String field, String text) {
        return text == null ? null : ofField(field, text);
    }

    /**
     * Makes the code of a hierarchy from stored text, which a write checked.
     *
     * @param text the stored text, or null
     * @return the code, or null for none
     */
    public static HierarchyCode ofStored(String text) {
        return text == null ? null : new HierarchyCode(text);
    }

    /**
     * Gives the text of the code of a hierarchy for a response or a column.
     *
     * @param code the code, or null
     * @return the code, or null for none
     */
    public static String textOf(HierarchyCode code) {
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
