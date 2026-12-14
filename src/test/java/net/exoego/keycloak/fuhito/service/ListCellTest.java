package net.exoego.keycloak.fuhito.service;

import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ListCellTest {

    private static FuhitoException failureOf(String cell) {
        return assertThrows(FuhitoException.class, () -> ListCell.readItems("successorExternalIds", cell));
    }

    @Test
    void readsTheItemsBetweenVerticalBars() {
        assertEquals(List.of("W1", "W2", "W3"), ListCell.readItems("successorIds", "W1|W2|W3"));
        assertEquals(List.of("W1"), ListCell.readItems("successorIds", "W1"));
        assertEquals(List.of("#CLEAR", "W1"), ListCell.readItems("successorIds", "#CLEAR|W1"));
    }

    @Test
    void keepsTheSpacesAroundAnItem() {
        assertEquals(List.of("  W1 ", "\tnight shift  "), ListCell.readItems("successorIds", "  W1 |\tnight shift  "));
        assertEquals(List.of(" a | "), ListCell.readItems("successorIds", " a \\| "));
        assertEquals(List.of("W1", " ", "W2"), ListCell.readItems("successorIds", "W1| |W2"));
    }

    @Test
    void readsAnEscapedVerticalBarAndBackslashInAnItem() {
        assertEquals(List.of("100|2024", "200|2024"),
                ListCell.readItems("successorExternalIds", "100\\|2024|200\\|2024"));
        assertEquals(List.of("C:\\ward", "b"), ListCell.readItems("successorExternalIds", "C:\\\\ward|b"));
        assertEquals(List.of("a\\", "b"), ListCell.readItems("successorExternalIds", "a\\\\|b"));
        assertEquals(List.of("a\\|b"), ListCell.readItems("successorExternalIds", "a\\\\\\|b"));
    }

    @Test
    void aBackslashBeforeAnyOtherCharacterFails() {
        FuhitoException e = failureOf("W1|C:\\ward");

        assertEquals(FuhitoException.Reason.INVALID, e.failureReason());
        assertEquals("csv.bad_escape", e.errorCode());
        assertEquals(Map.of("field", "successorExternalIds", "value", "W1|C:\\ward"), e.messageParams());
        assertEquals("csv.bad_escape", failureOf("W1\\").errorCode());
        assertEquals("csv.bad_escape", failureOf("W1\\ |W2").errorCode());
    }

    @Test
    void anEmptyItemFails() {
        FuhitoException e = failureOf("W1||W2");

        assertEquals(FuhitoException.Reason.INVALID, e.failureReason());
        assertEquals("csv.empty_item", e.errorCode());
        assertEquals(Map.of("field", "successorExternalIds", "value", "W1||W2"), e.messageParams());
        assertEquals("csv.empty_item", failureOf("|W1").errorCode());
        assertEquals("csv.empty_item", failureOf("W1|").errorCode());
        assertEquals("csv.empty_item", failureOf("|").errorCode());
    }

    @Test
    void anEmptyCellHasNoItems() {
        assertNull(ListCell.readItems("successorIds", ""));
        assertEquals(List.of("#CLEAR"), ListCell.readItems("successorIds", "#CLEAR"));
        assertEquals(List.of(" #CLEAR "), ListCell.readItems("successorIds", " #CLEAR "));
    }

    @Test
    void writesItemsThatReadBackTheSame() {
        List<String> items = List.of("100|2024", "C:\\ward", "a\\|b", "plain");

        String cell = ListCell.writeItems(items);

        assertEquals("100\\|2024|C:\\\\ward|a\\\\\\|b|plain", cell);
        assertEquals(items, ListCell.readItems("attributes.tags", cell));
        assertEquals("W1", ListCell.writeItems(List.of("W1")));
        assertEquals("30|2.5|true", ListCell.writeItems(List.of(30, 2.5, true)));
        assertEquals("", ListCell.writeItems(List.of()));
    }
}
