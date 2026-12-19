package net.exoego.keycloak.fuhito.domain;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * The ID of a Keycloak realm.
 *
 * @param value the text that Keycloak gave
 */
public record RealmId(String value) implements KeycloakId {

    /**
     * Takes the text of an ID.
     *
     * @param value the text that Keycloak gave
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public RealmId {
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
