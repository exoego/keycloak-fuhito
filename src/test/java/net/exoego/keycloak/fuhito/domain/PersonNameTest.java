package net.exoego.keycloak.fuhito.domain;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PersonNameTest {

    @Test
    void aRequestCanHaveNoNames() {
        assertNull(PersonName.checkedNames(null, null));
        assertNull(PersonName.checkedNames(null, Map.of()));
    }

    @Test
    void checksTheNamesOfARequest() {
        Locale ja = Locale.forLanguageTag("ja");
        Locale us = Locale.forLanguageTag("en-US");
        Map<Locale, PersonName> names = Map.of(ja, new PersonName("山田 太郎", "やまだ たろう"), us,
                new PersonName("Taro Yamada", null));
        assertEquals(new Localized<>(ja, names), PersonName.checkedNames(ja, names));
    }

    @Test
    void rejectsBadNames() {
        assertEquals("invalid.required", failureCode(null, Map.of("ja", new PersonName("X", null))));
        assertEquals("invalid.primary_language", failureCode("ja", Map.of()));
        assertEquals("invalid.name", failureCode("ja", Map.of("ja", new PersonName(" ", null))));
        FuhitoException phonetic = assertThrows(FuhitoException.class,
                () -> PersonName.checkedNames(Locale.forLanguageTag("ja"),
                Map.of(Locale.forLanguageTag("ja"), new PersonName("X", "x".repeat(256)))));
        assertEquals(Map.of("field", "names.ja.phoneticName"), phonetic.messageParams());
    }

    @Test
    void rejectsANameWithSpacesAroundIt() {
        FuhitoException name = assertThrows(FuhitoException.class,
                () -> PersonName.checkedNames(Locale.forLanguageTag("ja"),
                Map.of(Locale.forLanguageTag("ja"), new PersonName("山田太郎　", null))));
        assertEquals("invalid.surrounding_space", name.errorCode());
        assertEquals(Map.of("field", "names.ja.name"), name.messageParams());
        FuhitoException phonetic = assertThrows(FuhitoException.class,
                () -> PersonName.checkedNames(Locale.forLanguageTag("ja"),
                Map.of(Locale.forLanguageTag("ja"), new PersonName("山田太郎", " やまだたろう"))));
        assertEquals("invalid.surrounding_space", phonetic.errorCode());
        assertEquals(Map.of("field", "names.ja.phoneticName"), phonetic.messageParams());
    }

    private static String failureCode(String primaryLanguage, Map<String, PersonName> names) {
        Map<Locale, PersonName> byLanguage = new LinkedHashMap<>();
        names.forEach((tag, name) -> byLanguage.put(Locale.forLanguageTag(tag), name));
        return assertThrows(FuhitoException.class, () -> PersonName.checkedNames(
                primaryLanguage == null ? null : Locale.forLanguageTag(primaryLanguage), byLanguage)).errorCode();
    }
}
