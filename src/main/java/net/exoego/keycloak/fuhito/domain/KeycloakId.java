package net.exoego.keycloak.fuhito.domain;

import java.util.function.Function;

/**
 * The ID of something that Keycloak keeps, such as a user. Keycloak gives its form, so the type takes any
 * text. Each kind has its own type, so that a caller cannot pass the ID of one kind for another.
 */
public sealed interface KeycloakId permits OrganizationId, RealmId, UserId {

    /**
     * Returns the text of the ID.
     *
     * @return the text that Keycloak gave
     */
    // sloplint-allow(custom/one-word-method): a record of an ID implements it with its component
    String value();

    /**
     * Returns the text of an ID that may be missing.
     *
     * @param id the ID, or null
     * @return its text, or null for no ID
     */
    static String textOf(KeycloakId id) {
        return id == null ? null : id.value();
    }

    /**
     * Takes the text of an ID that may be missing.
     *
     * @param text the text that Keycloak gave, or null
     * @param kind the constructor of the type of the ID
     * @param <T> the type of the ID
     * @return the ID, or null for no text
     */
    static <T extends KeycloakId> T ofText(String text, Function<String, T> kind) {
        return text == null ? null : kind.apply(text);
    }
}
