package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.CostCenterCode;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.WorkLocationCode;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RefItemLookupTest {

    private static final RefItemId TOKYO = itemId("tokyo");
    private static final RefItemId SALES = itemId("sales");
    private static final RefItemId GONE = itemId("gone");

    private final MemoryRefItemStore refItems = new MemoryRefItemStore();

    RefItemLookupTest() {
        refItems.insertItem(new RefItem(TOKYO, RefKind.WORK_LOCATION, TestIds.anyRefItemCode("TYO"),
                ItemNames.localizedEnglish("Tokyo"), 0, Map.of(), true));
        refItems.insertItem(new RefItem(SALES, RefKind.COST_CENTER, TestIds.anyRefItemCode("C100"),
                ItemNames.localizedEnglish("Sales"), 0, Map.of(), true));
    }

    @Test
    void givesTheCodesOfTheItemsThatItReadAsTheTypesOfTheirKinds() {
        CodeLookup codes = RefItemLookup.codeLookup(refItems, Stream.of(TOKYO, null, SALES, TOKYO, GONE));

        assertEquals(new WorkLocationCode("TYO"), codes.codeOf(CodeKind.WORK_LOCATION, TOKYO));
        assertEquals(new CostCenterCode("C100"), codes.codeOf(CodeKind.COST_CENTER, SALES));
        assertNull(codes.codeOf(CodeKind.WORK_LOCATION, null));
        assertNull(codes.codeOf(CodeKind.WORK_LOCATION, GONE));
    }

    // A list that reads the ID of one kind as another fails, and does not show a code of the wrong kind.
    @Test
    void failsForAnItemOfAnotherKind() {
        CodeLookup codes = RefItemLookup.codeLookup(refItems, Stream.of(TOKYO));

        assertThrows(IllegalArgumentException.class, () -> codes.codeOf(CodeKind.COST_CENTER, TOKYO));
    }

    @Test
    void givesTheItemsThatItRead() {
        Function<RefItemId, RefItem> item = RefItemLookup.itemLookup(refItems, Stream.of(TOKYO, null, GONE));

        assertEquals(TestIds.anyRefItemCode("TYO"), item.apply(TOKYO).code());
        assertNull(item.apply(GONE));
        assertNull(item.apply(null));
        assertThrows(IllegalArgumentException.class, () -> item.apply(SALES));
    }

    // A list that forgets an ID of its rows fails, and does not show the row without the code.
    @Test
    void failsForAnItemThatItDidNotRead() {
        CodeLookup codes = RefItemLookup.codeLookup(refItems, Stream.of(TOKYO));

        assertThrows(IllegalArgumentException.class, () -> codes.codeOf(CodeKind.COST_CENTER, SALES));
    }
}
