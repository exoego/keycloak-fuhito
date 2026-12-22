package net.exoego.keycloak.fuhito.domain;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LocalizedTest {

    private static final Locale JA = Locale.forLanguageTag("ja");
    private static final Locale EN = Locale.forLanguageTag("en");
    private static final Locale EN_GB = Locale.forLanguageTag("en-GB");
    private static final Locale ZH_HANT = Locale.forLanguageTag("zh-Hant");
    private static final Localized<String> NAMES = new Localized<>(JA, Map.of(JA, "営業部", EN, "Sales",
            EN_GB, "Sales (UK)", ZH_HANT, "營業部"));

    @Test
    void aReaderGetsTheLanguageThenTheLanguageAloneThenThePrimaryValue() {
        assertEquals("Sales (UK)", NAMES.valueIn(EN_GB));
        assertEquals("Sales", NAMES.valueIn(Locale.forLanguageTag("en-US")));
        assertEquals("Sales", NAMES.valueIn(EN));
        assertEquals("營業部", NAMES.valueIn(ZH_HANT));
        assertEquals("営業部", NAMES.valueIn(Locale.forLanguageTag("zh-Hans")));
        assertEquals("営業部", NAMES.valueIn(Locale.forLanguageTag("fr")));
        assertEquals("営業部", NAMES.valueIn(Locale.forLanguageTag("x-private")));
        assertEquals("営業部", NAMES.valueIn(null));
        assertEquals("営業部", NAMES.primaryValue());
    }

    @Test
    void theValuesFollowTheTags() {
        assertEquals(List.of(EN, EN_GB, JA, ZH_HANT), List.copyOf(NAMES.byLanguage().keySet()));
        assertEquals(new Localized<>(EN, Map.of(EN, "Sales")), Localized.ofLanguage(EN, "Sales"));
    }

    @Test
    void thePrimaryLanguageNeedsAValue() {
        assertThrows(IllegalArgumentException.class,
                () -> new Localized<>(Locale.forLanguageTag("fr"), Map.of(JA, "営業部")));
    }

    @Test
    void checksTheValuesOfARequest() {
        Map<Locale, OrgUnitName> names = new LinkedHashMap<>();
        names.put(JA, new OrgUnitName("営業部", "営業", "えいぎょうぶ"));
        names.put(Locale.forLanguageTag("en-US"), new OrgUnitName("Sales", null, null));

        Localized<OrgUnitName> checked = Localized.checkedValues(JA, names, (field, name) -> name.checkedAt(field));

        assertEquals(new Localized<>(JA, names), checked);
    }

    @Test
    void rejectsBadNames() {
        assertEquals(Map.of("field", "primaryLanguage"), paramsOfFailure(null, Map.of(JA, "x"), "invalid.required"));
        assertEquals(Map.of("field", "names"), paramsOfFailure(JA, null, "invalid.required"));
        Map<Locale, OrgUnitName> missing = new LinkedHashMap<>();
        missing.put(Locale.forLanguageTag("en-US"), null);
        assertEquals(Map.of("field", "names.en-US"), paramsOfFailure(EN, missing, "invalid.required"));
        assertEquals(Map.of("value", "fr"), paramsOfFailure(Locale.forLanguageTag("fr"),
                Map.of(JA, new OrgUnitName("x", null, null)), "invalid.primary_language"));
    }

    @Test
    void rejectsBadNamesOfALanguage() {
        assertEquals(Map.of("field", "names.ja.name"),
                paramsOfFailure(JA, Map.of(JA, new OrgUnitName(null, null, null)), "invalid.required"));
        assertEquals(Map.of("field", "names.ja.shortName"),
                paramsOfFailure(JA, Map.of(JA, new OrgUnitName("x", " ", null)), "invalid.name"));
        assertEquals(Map.of("field", "names.ja.phoneticName"),
                paramsOfFailure(JA, Map.of(JA, new OrgUnitName("x", null, "x".repeat(256))), "invalid.name"));
    }

    private static Map<String, String> paramsOfFailure(Locale primaryLanguage, Map<Locale, ?> names, String code) {
        FuhitoException e = assertThrows(FuhitoException.class, () -> Localized.checkedValues(primaryLanguage, names,
                (field, name) -> ((OrgUnitName) name).checkedAt(field)));
        assertEquals(code, e.errorCode());
        return e.messageParams();
    }
}
