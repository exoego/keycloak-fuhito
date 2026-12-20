package net.exoego.keycloak.fuhito.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The ID of a period of service.
 *
 * @param value the text of a UUID in lower case
 */
@Schema(type = SchemaType.STRING, format = "uuid")
public record PeriodOfServiceId(String value) implements ResourceId<PeriodOfServiceId> {

    /**
     * Takes the text of an ID.
     *
     * @param value the text of a UUID in lower case
     * @throws IllegalArgumentException when the text has another form
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public PeriodOfServiceId {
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

    @Override
    public IdKind<PeriodOfServiceId> idKind() {
        return IdKind.PERIOD_OF_SERVICE;
    }
}
