package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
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
    static Function<RefItemId, String> codeLookup(RefItemStore refItems, Stream<RefItemId> ids) {
        return codeLookupOfKinds(refItems, ids)::anyCodeOf;
    }

    /**
     * Returns a lookup of the code of a reference item that reads the given items with one read. The lookup gives
     * the code as the type of its kind.
     *
     * @param refItems the storage of reference items of the realm
     * @param ids the IDs of the items that the lookup gives, with nulls too
     * @return the lookup, which gives null for a null ID
     */
    static CodeLookup codeLookupOfKinds(RefItemStore refItems, Stream<RefItemId> ids) {
        Set<RefItemId> read = ids.filter(Objects::nonNull).collect(Collectors.toSet());
        return new CodeLookup(lookupOf(read, refItems.codesOf(read)));
    }

    /**
     * Returns a lookup of a reference item that reads the given items with one read.
     *
     * @param refItems the storage of reference items of the realm
     * @param ids the IDs of the items that the lookup gives, with nulls too
     * @return the lookup, which gives null for a null ID
     * @throws IllegalArgumentException from the lookup, for an ID that it did not read
     */
    static Function<RefItemId, RefItem> itemLookup(RefItemStore refItems, Stream<RefItemId> ids) {
        Set<RefItemId> read = ids.filter(Objects::nonNull).collect(Collectors.toSet());
        return lookupOf(read, refItems.findAll(read).stream().collect(Collectors.toMap(RefItem::id, item -> item)));
    }

    private static <T> Function<RefItemId, T> lookupOf(Set<RefItemId> read, Map<RefItemId, T> found) {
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
