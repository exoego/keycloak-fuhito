package net.exoego.keycloak.fuhito.domain;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The ID of a Keycloak user.
 *
 * @param value the text that Keycloak gave
 */
@Schema(type = SchemaType.STRING)
public record UserId(String value) implements KeycloakId {

    /**
     * Takes the text of an ID.
     *
     * @param value the text that Keycloak gave
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public UserId {
        Objects.requireNonNull(value);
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
