package net.exoego.keycloak.fuhito.domain;

import java.util.Objects;

/**
 * The ID of a Keycloak organization.
 *
 * @param value the text that Keycloak gave
 */
public record OrganizationId(String value) implements KeycloakId {

    /**
     * Takes the text of an ID.
     *
     * @param value the text that Keycloak gave
     */
    public OrganizationId {
        Objects.requireNonNull(value);
    }

    // A path or a message joins the ID as its text.
    @Override
    public String toString() {
        return value;
    }
}
