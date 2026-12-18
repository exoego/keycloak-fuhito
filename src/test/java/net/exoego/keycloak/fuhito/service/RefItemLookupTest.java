package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKind;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.ItemIds.itemId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RefItemLookupTest {

    private static final RefItemId TOKYO = itemId("tokyo");
    private static final RefItemId SALES = itemId("sales");
    private static final RefItemId GONE = itemId("gone");

    private final MemoryRefItemStore refItems = new MemoryRefItemStore();

    RefItemLookupTest() {
        refItems.insertItem(new RefItem(TOKYO, RefKind.WORK_LOCATION, "TYO", ItemNames.localizedEnglish("Tokyo"), 0,
                Map.of(), true));
        refItems.insertItem(new RefItem(SALES, RefKind.COST_CENTER, "C100", ItemNames.localizedEnglish("Sales"), 0,
                Map.of(), true));
    }

    @Test
    void givesTheCodesOfTheItemsThatItRead() {
        Function<RefItemId, String> code = RefItemLookup.codeLookup(refItems, Stream.of(TOKYO, null, SALES, TOKYO));

        assertEquals("TYO", code.apply(TOKYO));
        assertEquals("C100", code.apply(SALES));
        assertNull(code.apply(null));
    }

    @Test
    void givesTheItemsThatItRead() {
        Function<RefItemId, RefItem> item = RefItemLookup.itemLookup(refItems, Stream.of(TOKYO, null, GONE));

        assertEquals("TYO", item.apply(TOKYO).code());
        assertNull(item.apply(GONE));
        assertNull(item.apply(null));
        assertThrows(IllegalArgumentException.class, () -> item.apply(SALES));
    }

    // A list that forgets an ID of its rows fails, and does not show the row without the code.
    @Test
    void failsForAnItemThatItDidNotRead() {
        Function<RefItemId, String> code = RefItemLookup.codeLookup(refItems, Stream.of(TOKYO));

        assertThrows(IllegalArgumentException.class, () -> code.apply(SALES));
    }
}
