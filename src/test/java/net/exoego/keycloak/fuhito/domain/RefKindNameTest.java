package net.exoego.keycloak.fuhito.domain;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RefKindNameTest {

    @Test
    void checksTheNamesOfARequest() {
        assertEquals(new Localized<>(Locale.forLanguageTag("ja"),
                Map.of(Locale.forLanguageTag("ja"), new RefKindName("勤務地"), Locale.forLanguageTag("en-US"),
                        new RefKindName("Work location"))),
                RefKindName.checkedNames(Locale.forLanguageTag("ja"),
                Map.of(Locale.forLanguageTag("ja"), new RefKindName("勤務地"), Locale.forLanguageTag("en-US"),
                new RefKindName("Work location"))));
    }

    @Test
    void rejectsBadNames() {
        assertEquals("invalid.required", failureCode(null, Map.of("ja", new RefKindName("勤務地"))));
        assertEquals("invalid.primary_language", failureCode("ja", Map.of("en", new RefKindName("Work location"))));
        FuhitoException blank = assertThrows(FuhitoException.class,
                () -> RefKindName.checkedNames(Locale.forLanguageTag("ja"),
                Map.of(Locale.forLanguageTag("ja"), new RefKindName(" "))));
        assertEquals("invalid.name", blank.errorCode());
        assertEquals(Map.of("field", "names.ja.name"), blank.messageParams());
        FuhitoException padded = assertThrows(FuhitoException.class,
                () -> RefKindName.checkedNames(Locale.forLanguageTag("ja"),
                Map.of(Locale.forLanguageTag("ja"), new RefKindName(" 勤務地"))));
        assertEquals("invalid.surrounding_space", padded.errorCode());
        assertEquals(Map.of("field", "names.ja.name"), padded.messageParams());
    }

    private static String failureCode(String primaryLanguage, Map<String, RefKindName> names) {
        Map<Locale, RefKindName> byLanguage = new LinkedHashMap<>();
        names.forEach((tag, name) -> byLanguage.put(Locale.forLanguageTag(tag), name));
        return assertThrows(FuhitoException.class, () -> RefKindName.checkedNames(
                primaryLanguage == null ? null : Locale.forLanguageTag(primaryLanguage), byLanguage)).errorCode();
    }
}
