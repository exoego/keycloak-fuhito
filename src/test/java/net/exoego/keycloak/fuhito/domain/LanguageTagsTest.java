package net.exoego.keycloak.fuhito.domain;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LanguageTagsTest {

    @Test
    void aFieldGivesATagOnlyInTheFormThatJavaGivesBack() {
        for (String tag : new String[] {"ja", "en-US", "zh-Hant", "zh-Hant-TW", "sr-Latn-RS", "he", "x-private",
                "ja-JP-u-ca-japanese", "de-1996", "xx", "und-US"}) {
            assertEquals(tag, LanguageTags.ofField("names", tag).toLanguageTag());
        }
        // The last ones are good tags of 65 characters, one more than the column of a name row has.
        for (String tag : new String[] {"JA", "en-us", "zh-hant", "iw", "in", "ji", "i-klingon", "zh-min-nan",
                "zh-cmn-Hans", "und", "UND", "", "en_US", "not a tag", "e", "ja-",
                "en-x-12345678-12345678-12345678-12345678-12345678-12345678-123456",
                "zh-cmn-Hans-CN-x-12345678-12345678-12345678-12345678-12345678-123"}) {
            FuhitoException e = assertThrows(FuhitoException.class, () -> LanguageTags.ofField("names", tag), tag);
            assertEquals("invalid.language_tag", e.errorCode());
            assertEquals(Map.of("field", "names", "value", tag), e.messageParams());
        }
        assertEquals(Map.of("field", "primaryLanguage", "value", "null"), assertThrows(FuhitoException.class,
                () -> LanguageTags.ofField("primaryLanguage", null)).messageParams());
        assertNull(LanguageTags.ofOptionalField("primaryLanguage", null));
    }

    @Test
    void theKeysOfAFieldBecomeLanguagesInTheSameOrder() {
        Map<String, Integer> byTag = new LinkedHashMap<>();
        byTag.put("ja", 1);
        byTag.put("en", null);
        Map<Locale, Integer> byLanguage = LanguageTags.keysOfField("names", byTag);
        assertEquals(java.util.List.of(Locale.JAPANESE, Locale.ENGLISH), java.util.List.copyOf(byLanguage.keySet()));
        assertNull(byLanguage.get(Locale.ENGLISH));
        assertEquals(byTag, LanguageTags.keysAsText(byLanguage));
        assertNull(LanguageTags.keysOfField("names", null));
        assertNull(LanguageTags.keysAsText(null));
        assertEquals("invalid.language_tag", assertThrows(FuhitoException.class,
                () -> LanguageTags.keysOfField("names", Map.of("JA", 1))).errorCode());
    }

    @Test
    void aStoredTagGivesItsLanguage() {
        assertEquals(Locale.forLanguageTag("en-US"), LanguageTags.ofStored("en-US"));
        assertNull(LanguageTags.ofStored(null));
        assertEquals("en-US", LanguageTags.textOf(Locale.forLanguageTag("en-US")));
        assertNull(LanguageTags.textOf(null));
        assertEquals("en-US", new FuhitoException(FuhitoException.Reason.INVALID, "x",
                Map.of("value", Locale.forLanguageTag("en-US"))).messageParams().get("value"));
    }
}
