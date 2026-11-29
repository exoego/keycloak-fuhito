package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * Reads the reference items that a list names with one read, before the list gives them to its rows.
 */
final class RefItemLookup {

    private RefItemLookup() {
    }

    /**
     * Returns a lookup of the code of a reference item that reads the given items with one read.
     *
     * @param refItems the storage of reference items of the realm
     * @param ids the IDs of the items that the lookup gives, with nulls too
     * @return the lookup, which gives null for a null ID
     * @throws IllegalArgumentException from the lookup, for an ID that it did not read
     */
    static Function<String, String> codes(RefItemStore refItems, Stream<String> ids) {
        Set<String> read = ids.filter(Objects::nonNull).collect(Collectors.toSet());
        return of(read, refItems.codesOf(read));
    }

    /**
     * Returns a lookup of a reference item that reads the given items with one read.
     *
     * @param refItems the storage of reference items of the realm
     * @param ids the IDs of the items that the lookup gives, with nulls too
     * @return the lookup, which gives null for a null ID
     * @throws IllegalArgumentException from the lookup, for an ID that it did not read
     */
    static Function<String, RefItem> items(RefItemStore refItems, Stream<String> ids) {
        Set<String> read = ids.filter(Objects::nonNull).collect(Collectors.toSet());
        return of(read, refItems.findAll(read).stream().collect(Collectors.toMap(RefItem::id, item -> item)));
    }

    private static <T> Function<String, T> of(Set<String> read, Map<String, T> found) {
        return id -> {
            if (id == null) {
                return null;
            }
            if (!read.contains(id)) {
                throw new IllegalArgumentException("The item " + id + " was not read");
            }
            return found.get(id);
        };
    }
}
