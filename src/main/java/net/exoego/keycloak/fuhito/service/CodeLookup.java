package net.exoego.keycloak.fuhito.service;

import java.util.function.Function;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * The codes of the reference items that a list names, read before the list gives them to its rows.
 *
 * @param items the stored code of an item by its ID, which gives null for a null ID
 */
record CodeLookup(Function<RefItemId, RefItemStore.ItemCode> items) {

    /**
     * Gives the code of an item as the type of its kind.
     *
     * @param kind the kind of the item
     * @param id the ID of the item, or null
     * @param <T> the type of the code
     * @return the code, or null when there is no ID or no such item
     * @throws IllegalArgumentException when the lookup did not read the item, or the item is of another kind
     */
    <T extends RefItemCode<T>> T codeOf(CodeKind<T> kind, RefItemId id) {
        RefItemStore.ItemCode stored = items.apply(id);
        return stored == null ? null : kind.codeOf(stored.kind(), stored.code());
    }

    /**
     * Gives the code of an item of any kind as its text.
     *
     * @param id the ID of the item, or null
     * @return the code, or null when there is no ID or no such item
     * @throws IllegalArgumentException when the lookup did not read the item
     */
    String anyCodeOf(RefItemId id) {
        RefItemStore.ItemCode stored = items.apply(id);
        return stored == null ? null : stored.code();
    }
}
