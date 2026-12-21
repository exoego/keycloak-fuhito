package net.exoego.keycloak.fuhito.service;

import java.util.Set;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.RefItemCode;

/**
 * A row of an import document. A row that leaves a key out keeps the stored value, and a key with null clears it.
 * A new thing has nothing stored, so both mean no value there.
 */
interface ImportRow {

    /**
     * Returns the keys that the row gives as null. A key in an object of the row has a path, such as
     * {@code names.en.shortName}.
     *
     * @return the keys with null
     */
    Set<String> nullKeys();

    /**
     * Tells whether the row gives a key, with a value or with null.
     *
     * @param key the key
     * @param value the value of the row, or null
     * @return false when the row leaves the key out
     */
    default boolean givesKey(String key, Object value) {
        return value != null || nullKeys().contains(key);
    }

    /**
     * Tells whether the row gives null for a key.
     *
     * @param key the key
     * @return true for null, false for a value and for a key that the row leaves out
     */
    default boolean isNull(String key) {
        return nullKeys().contains(key);
    }

    /**
     * Returns the value that a row of a stored thing gives.
     *
     * @param <T> the type of the value
     * @param key the key
     * @param value the value of the row, or null
     * @param stored the stored value, or null
     * @return the stored value when the row leaves the key out, or else the value of the row
     */
    default <T> T givenOr(String key, T value, T stored) {
        return givesKey(key, value) ? value : stored;
    }

    /**
     * Returns the code that a row of a stored thing gives.
     *
     * @param <T> the type of the code
     * @param key the key
     * @param kind the kind of the code
     * @param text the text of the row, or null
     * @param stored the stored code, or null
     * @return the stored code when the row leaves the key out, or else the code of the row
     * @throws net.exoego.keycloak.fuhito.domain.FuhitoException when the text of the row is not a code
     */
    default <T extends RefItemCode<T>> T givenCodeOr(String key, CodeKind<T> kind, String text, T stored) {
        return givenOr(key, kind.ofOptionalField(key, text), stored);
    }
}
