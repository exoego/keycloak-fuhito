package net.exoego.keycloak.fuhito.domain;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LocalizedTest {

    private static final Localized<String> NAMES = new Localized<>("ja", Map.of("ja", "営業部", "en", "Sales",
            "en-GB", "Sales (UK)", "zh-Hant", "營業部"));

    @Test
    void aReaderGetsTheTagThenTheLanguageThenThePrimaryValue() {
        assertEquals("Sales (UK)", NAMES.valueIn("en-GB"));
        assertEquals("Sales", NAMES.valueIn("en-US"));
        assertEquals("Sales", NAMES.valueIn("en"));
        assertEquals("營業部", NAMES.valueIn("zh-Hant"));
        assertEquals("営業部", NAMES.valueIn("zh-Hans"));
        assertEquals("営業部", NAMES.valueIn("fr"));
        assertEquals("営業部", NAMES.valueIn(null));
        assertEquals("営業部", NAMES.primaryValue());
    }

    @Test
    void aReaderMatchesATagWithCaseIgnored() {
        Localized<String> names = new Localized<>("JA", Map.of("JA", "営業部", "en-us", "Sales (US)", "EN", "Sales"));
        assertEquals("営業部", names.valueIn("ja"));
        assertEquals("Sales (US)", names.valueIn("EN-US"));
        assertEquals("Sales", names.valueIn("en-GB"));
        assertEquals("Sales", names.valueIn("en"));
    }

    @Test
    void aReaderMatchesNoOtherFormOfATag() {
        Localized<String> names = new Localized<>("ja", Map.of("ja", "営業部", "iw", "מחלקת מכירות"));
        assertEquals("מחלקת מכירות", names.valueIn("iw"));
        assertEquals("מחלקת מכירות", names.valueIn("IW-IL"));
        assertEquals("営業部", names.valueIn("he"));
        assertEquals("営業部", names.valueIn("he-IL"));
    }

    @Test
    void theValuesFollowTheTags() {
        assertEquals(List.of("en", "en-GB", "ja", "zh-Hant"), List.copyOf(NAMES.byLanguage().keySet()));
        assertEquals(new Localized<>("en", Map.of("en", "Sales")), Localized.ofLanguage("en", "Sales"));
    }

    @Test
    void thePrimaryLanguageNeedsAValue() {
        assertThrows(IllegalArgumentException.class, () -> new Localized<>("fr", Map.of("ja", "営業部")));
    }

    @Test
    void keepsTheTagsOfARequestAsSent() {
        Map<String, OrgUnitName> names = new LinkedHashMap<>();
        names.put("JA", new OrgUnitName("営業部", "営業", "えいぎょうぶ"));
        names.put("en-us", new OrgUnitName("Sales", null, null));
        names.put("iw", new OrgUnitName("מכירות", null, null));

        Localized<OrgUnitName> checked = Localized.checkedValues("JA", names, (field, name) -> name.checkedAt(field));

        assertEquals(new Localized<>("JA", Map.of("JA", new OrgUnitName("営業部", "営業", "えいぎょうぶ"),
                "en-us", new OrgUnitName("Sales", null, null), "iw", new OrgUnitName("מכירות", null, null))),
                checked);
    }

    @Test
    void rejectsBadNames() {
        assertEquals(Map.of("field", "primaryLanguage"), paramsOfFailure(null, Map.of("ja", "x"), "invalid.required"));
        assertEquals(Map.of("field", "primaryLanguage", "value", "ja_JP"),
                paramsOfFailure("ja_JP", Map.of("ja", "x"), "invalid.language_tag"));
        assertEquals(Map.of("field", "names"), paramsOfFailure("ja", null, "invalid.required"));
        assertEquals(Map.of("field", "names", "value", "??"),
                paramsOfFailure("ja", Map.of("??", "x"), "invalid.language_tag"));
        Map<String, OrgUnitName> missing = new LinkedHashMap<>();
        missing.put("en-us", null);
        assertEquals(Map.of("field", "names.en-us"), paramsOfFailure("en", missing, "invalid.required"));
        assertEquals(Map.of("value", "FR"), paramsOfFailure("FR", Map.of("ja", new OrgUnitName("x", null, null)),
                "invalid.primary_language"));
    }

    @Test
    void thePrimaryLanguageIsTheSameTextAsAKey() {
        assertEquals(Map.of("value", "ja"), paramsOfFailure("ja", Map.of("JA", new OrgUnitName("営業部", null, null)),
                "invalid.primary_language"));
        assertEquals(Map.of("value", "EN-us"), paramsOfFailure("EN-us", Map.of("en-us", new OrgUnitName("Sales", null,
                null)), "invalid.primary_language"));
    }

    @Test
    void rejectsTwoTagsThatDifferOnlyInCase() {
        Map<String, OrgUnitName> names = new LinkedHashMap<>();
        names.put("ja", new OrgUnitName("営業部", null, null));
        names.put("JA", new OrgUnitName("販売部", null, null));
        assertEquals(Map.of("field", "names.JA", "value", "JA"),
                paramsOfFailure("ja", names, "invalid.duplicate_language"));

        Map<String, OrgUnitName> regions = new LinkedHashMap<>();
        regions.put("en-us", new OrgUnitName("Sales", null, null));
        regions.put("en-US", new OrgUnitName("Sales", null, null));
        assertEquals(Map.of("field", "names.en-US", "value", "en-US"),
                paramsOfFailure("en-US", regions, "invalid.duplicate_language"));
    }

    @Test
    void takesTwoTagsThatNameOneLanguageInTwoWays() {
        Map<String, OrgUnitName> names = new LinkedHashMap<>();
        names.put("iw", new OrgUnitName("מכירות", null, null));
        names.put("he", new OrgUnitName("מכירות", null, null));
        assertEquals(List.of("he", "iw"), List.copyOf(Localized.checkedValues("iw", names,
                (field, name) -> name.checkedAt(field)).byLanguage().keySet()));
    }

    @Test
    void checksTheTagsOfAMerge() {
        Map<String, OrgUnitName> removing = new LinkedHashMap<>();
        removing.put("JA", new OrgUnitName("営業部", null, null));
        removing.put("en-us", null);
        Localized.checkLanguages(removing);

        removing.put("ja", null);
        FuhitoException e = assertThrows(FuhitoException.class, () -> Localized.checkLanguages(removing));
        assertEquals("invalid.duplicate_language", e.errorCode());
        assertEquals(Map.of("field", "names.ja", "value", "ja"), e.messageParams());

        e = assertThrows(FuhitoException.class, () -> Localized.checkLanguages(Map.of("en_US", "x")));
        assertEquals("invalid.language_tag", e.errorCode());
    }

    @Test
    void rejectsBadNamesOfALanguage() {
        assertEquals(Map.of("field", "names.ja.name"),
                paramsOfFailure("ja", Map.of("ja", new OrgUnitName(null, null, null)), "invalid.required"));
        assertEquals(Map.of("field", "names.ja.shortName"),
                paramsOfFailure("ja", Map.of("ja", new OrgUnitName("x", " ", null)), "invalid.name"));
        assertEquals(Map.of("field", "names.ja.phoneticName"),
                paramsOfFailure("ja", Map.of("ja", new OrgUnitName("x", null, "x".repeat(256))), "invalid.name"));
    }

    private static Map<String, String> paramsOfFailure(String primaryLanguage, Map<String, ?> names, String code) {
        FuhitoException e = assertThrows(FuhitoException.class, () -> Localized.checkedValues(primaryLanguage, names,
                (field, name) -> ((OrgUnitName) name).checkedAt(field)));
        assertEquals(code, e.errorCode());
        return e.messageParams();
    }
}
