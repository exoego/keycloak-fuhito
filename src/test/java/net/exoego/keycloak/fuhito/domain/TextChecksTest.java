package net.exoego.keycloak.fuhito.domain;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TextChecksTest {

    private static void assertHidden(int codePoint, Runnable check) {
        FuhitoException e = assertThrows(FuhitoException.class, check::run);
        assertEquals("invalid.hidden_character", e.errorCode());
        assertEquals(Map.of("field", "f", "codePoint", "U+%04X".formatted(codePoint)), e.messageParams());
    }

    // A tab, two line breaks, DEL, NEL, a soft hyphen, a zero-width space, a mark and an override of the direction,
    // the separators of lines and paragraphs, a byte order mark, and a tag.
    @ParameterizedTest
    @ValueSource(ints = {9, 0xA, 0xD, 0x7F, 0x85, 0xAD, 0x200B, 0x200E, 0x202E, 0x2028, 0x2029, 0xFEFF, 0xE0041})
    void aNameAndAKeyHaveNoHiddenCharacter(int codePoint) {
        String text = "内" + Character.toString(codePoint) + "科";
        assertHidden(codePoint, () -> Checks.requiredName("f", text));
        assertHidden(codePoint, () -> Checks.optionalName("f", text));
        assertHidden(codePoint, () -> TextChecks.visibleText("f", text));
        assertHidden(codePoint, () -> TextChecks.externalId("f", text));
    }

    @ParameterizedTest
    @ValueSource(ints = {0x200C, 0x200D})
    void onlyANameHasAJoiner(int joiner) {
        String text = "a" + Character.toString(joiner) + "b";
        assertEquals(text, Checks.requiredName("f", text));
        assertHidden(joiner, () -> TextChecks.visibleText("f", text));
        assertHidden(joiner, () -> TextChecks.externalId("f", text));
    }

    // A variation selector, a combining mark, an emoji, and a no-break space can be seen or change what is seen.
    @Test
    void aVisibleTextIsKept() {
        String text = new String(new int[] {0x845B, 0xE0100, 0x304B, 0x3099, 0x1F600, 0xA0, 0x57CE}, 0, 7);
        assertEquals(text, TextChecks.visibleText("f", text));
        assertEquals(text, Checks.requiredName("f", text));
        assertNull(TextChecks.visibleText("f", null));
    }

    // The second form of each pair looks the same. U+FA19 is an old form of the kanji U+795E.
    @Test
    void anExternalIdIsInNfcAndANameNeedNotBe() {
        for (String[] pair : new String[][] {{"\u30D6", "\u30D5\u3099"}, {"\u795E", "\uFA19"}}) {
            assertEquals(pair[0], TextChecks.externalId("f", pair[0]));
            FuhitoException e = assertThrows(FuhitoException.class, () -> TextChecks.externalId("f", pair[1]));
            assertEquals("invalid.not_nfc", e.errorCode());
            assertEquals(Map.of("field", "f"), e.messageParams());
            assertEquals(pair[1], Checks.requiredName("f", pair[1]));
        }
        assertNull(TextChecks.externalId("f", null));
        assertEquals("invalid.surrounding_space", assertThrows(FuhitoException.class,
                () -> TextChecks.externalId("f", " a")).errorCode());
    }
}
