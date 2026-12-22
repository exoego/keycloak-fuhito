package net.exoego.keycloak.fuhito.domain;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The ID that an outside system has for a resource, such as a number of an employee. Two IDs match only when they
 * are the same text.
 *
 * @param value the text of the ID
 */
@Schema(name = "ExternalIdText", type = SchemaType.STRING, maxLength = 255)
public record ExternalId(String value) {

    private static final int MAX_LENGTH = 255;

    /**
     * Takes the text of an ID.
     *
     * @param value the text of the ID
     * @throws IllegalArgumentException when the text has a form that a write never stores
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public ExternalId {
        if (value == null) {
            throw new IllegalArgumentException("No external ID");
        }
        try {
            checkedText("externalId", value);
        } catch (FuhitoException e) {
            throw new IllegalArgumentException("Not an external ID", e);
        }
    }

    /**
     * Makes an ID from the text that a field of a request gives.
     *
     * @param field the name of the field, for the error
     * @param text the text
     * @return the ID
     * @throws FuhitoException when the text is missing, blank, too long, or has a form that
     *         {@link TextChecks#externalId(String, String)} refuses
     */
    public static ExternalId ofField(String field, String text) {
        return new ExternalId(checkedText(field, Checks.requiredValue(field, text)));
    }

    /**
     * Makes an ID from the text that a field of a request may give.
     *
     * @param field the name of the field, for the error
     * @param text the text, or null
     * @return the ID, or null for none
     * @throws FuhitoException when the text is blank, too long, or has a form that
     *         {@link TextChecks#externalId(String, String)} refuses
     */
    public static ExternalId ofOptionalField(String field, String text) {
        return text == null ? null : ofField(field, text);
    }

    /**
     * Makes an ID from stored text, which a write checked.
     *
     * @param text the stored text, or null
     * @return the ID, or null for none
     */
    public static ExternalId ofStored(String text) {
        return text == null ? null : new ExternalId(text);
    }

    /**
     * Gives the text of an ID for a response or a column.
     *
     * @param id the ID, or null
     * @return the text, or null for none
     */
    public static String textOf(ExternalId id) {
        return id == null ? null : id.value();
    }

    private static String checkedText(String field, String text) {
        if (text.isBlank() || !Checks.fitsColumn(text, MAX_LENGTH)) {
            throw FuhitoException.invalidValue("external_id.bad_value", Map.of("field", field, "externalId", text));
        }
        return TextChecks.externalId(field, text);
    }

    @Override
    @JsonValue
    public String value() {
        return value;
    }

    // A message or a log line joins the ID as its text.
    @Override
    public String toString() {
        return value;
    }
}
