package net.exoego.keycloak.fuhito.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The ID of an employment, which the periods of service of one person, employer, and staff number share.
 *
 * @param value the text of a UUID in lower case
 */
@Schema(type = SchemaType.STRING, format = "uuid")
public record EmploymentId(String value) implements ExtensionId {

    /**
     * Takes the text of an ID.
     *
     * @param value the text of a UUID in lower case
     * @throws IllegalArgumentException when the text has another form
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public EmploymentId {
        ExtensionId.requireForm(value);
    }

    @Override
    @JsonValue
    public String value() {
        return value;
    }

    // A path or a message joins the ID as its text.
    @Override
    public String toString() {
        return value;
    }
}
