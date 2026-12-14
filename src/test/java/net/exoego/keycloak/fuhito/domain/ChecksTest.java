package net.exoego.keycloak.fuhito.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChecksTest {

    private static FuhitoException thrownInvalid(Runnable check) {
        FuhitoException e = assertThrows(FuhitoException.class, check::run);
        assertEquals(FuhitoException.Reason.INVALID, e.failureReason());
        return e;
    }

    @Test
    void requiresAValue() {
        assertEquals("x", Checks.requiredValue("f", "x"));
        FuhitoException e = thrownInvalid(() -> Checks.requiredValue("f", null));
        assertEquals("invalid.required", e.errorCode());
        assertEquals(Map.of("field", "f"), e.messageParams());
    }

    @Test
    void requiresAtMostOneOfTwoWays() {
        Checks.notBoth("f", "x", "g", null);
        Checks.notBoth("f", null, "g", "y");
        Checks.notBoth("f", null, "g", null);
        FuhitoException e = thrownInvalid(() -> Checks.notBoth("f", "x", "g", "x"));
        assertEquals("invalid.twice", e.errorCode());
        assertEquals(Map.of("field", "f", "otherField", "g"), e.messageParams());
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "A1", "unit_type", "a.b-c", "9lives"})
    void acceptsACode(String code) {
        assertEquals(code, Checks.requiredCode("code", code));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "_a", "-a", ".a", "a b", "部署", "a/b"})
    void rejectsABadCode(String code) {
        assertEquals("invalid.code", thrownInvalid(() -> Checks.requiredCode("code", code)).errorCode());
    }

    @Test
    void limitsTheLengthOfACode() {
        assertEquals(64, Checks.requiredCode("code", "a".repeat(64)).length());
        assertEquals("invalid.code", thrownInvalid(() -> Checks.requiredCode("code", "a".repeat(65))).errorCode());
        assertEquals("invalid.required", thrownInvalid(() -> Checks.requiredCode("code", null)).errorCode());
    }

    @Test
    void takesNoOtherValueOfAFieldThatNeverChanges() {
        Checks.fixedValue("code", "a", "a");
        Checks.fixedValue("code", "a", null);
        Checks.fixedValue("code", null, null);
        FuhitoException e = thrownInvalid(() -> Checks.fixedValue("code", "a", "b"));
        assertEquals("invalid.value_fixed", e.errorCode());
        assertEquals(Map.of("field", "code"), e.messageParams());
        assertEquals("invalid.value_fixed", thrownInvalid(() -> Checks.fixedValue("source", null, "hr")).errorCode());
    }

    @Test
    void takesOneOfTheStoredValuesOfAFieldThatTheWriteDoesNotChange() {
        Checks.fixedAmong("parentId", Set.of("a", "b"), "b");
        Checks.fixedAmong("parentId", Set.of("a"), null);
        Checks.fixedAmong("parentId", Set.of(), null);
        FuhitoException e = thrownInvalid(() -> Checks.fixedAmong("parentId", Set.of("a", "b"), "c"));
        assertEquals("invalid.value_fixed", e.errorCode());
        assertEquals(Map.of("field", "parentId"), e.messageParams());
        assertEquals("invalid.value_fixed",
                thrownInvalid(() -> Checks.fixedAmong("parentId", Set.of(), "a")).errorCode());
    }

    @Test
    void takesTwoNamesOfOneThing() {
        Checks.bothAgree("personId", "u1", "userId", "u1");
        Checks.bothAgree("personId", "u1", "userId", null);
        Checks.bothAgree("personId", null, "userId", null);
        FuhitoException e = thrownInvalid(() -> Checks.bothAgree("personId", "u1", "userId", "u2"));
        assertEquals("invalid.mismatch", e.errorCode());
        assertEquals(Map.of("field", "personId", "otherField", "userId"), e.messageParams());
        // A person with no user has no user to agree with.
        assertEquals("invalid.mismatch",
                thrownInvalid(() -> Checks.bothAgree("personId", null, "userId", "u1")).errorCode());
    }

    // String.strip() finds the white space, so U+3000 is a space and U+00A0 is not.
    @ParameterizedTest
    @ValueSource(strings = {" 内科", "内科 ", "内科　", "\t内科", "内科\n", "line 1\nline 2\n"})
    void rejectsANameWithSpacesAroundIt(String name) {
        FuhitoException e = thrownInvalid(() -> Checks.requiredName("name", name));
        assertEquals("invalid.surrounding_space", e.errorCode());
        assertEquals(Map.of("field", "name"), e.messageParams());
    }

    @Test
    void keepsAName() {
        assertEquals("内 科", Checks.requiredName("name", "内 科"));
        assertEquals(" 内科 ", Checks.requiredName("name", " 内科 "));
    }

    @Test
    void anUnpaddedTextHasNoSpacesAroundIt() {
        assertNull(Checks.unpaddedText("ref", null));
        assertEquals("", Checks.unpaddedText("ref", ""));
        assertEquals("a b", Checks.unpaddedText("ref", "a b"));
        for (String padded : List.of(" a", "a ", "a\t", "\r\na", "　a", " ")) {
            FuhitoException e = thrownInvalid(() -> Checks.unpaddedText("ref", padded));
            assertEquals("invalid.surrounding_space", e.errorCode());
            assertEquals(Map.of("field", "ref"), e.messageParams());
        }
    }

    @Test
    void rejectsABlankOrMissingName() {
        assertEquals("invalid.name", thrownInvalid(() -> Checks.requiredName("name", " 　")).errorCode());
        assertEquals("invalid.required", thrownInvalid(() -> Checks.requiredName("name", null)).errorCode());
    }

    @Test
    void countsCharactersOfAName() {
        // One character outside the basic plane takes two Java chars.
        String kanji = "𠮷";
        assertEquals(255, Checks.requiredName("name", kanji.repeat(255)).codePointCount(0, 510));
        assertEquals("invalid.name", thrownInvalid(() -> Checks.requiredName("name", kanji.repeat(256))).errorCode());
    }

    @Test
    void aTextFitsAColumnByCharacters() {
        assertTrue(Checks.fitsColumn("😀".repeat(255), 255));
        assertFalse(Checks.fitsColumn("😀".repeat(256), 255));
        assertTrue(Checks.fitsColumn("", 0));
    }

    @Test
    void anOptionalTextFitsItsColumn() {
        assertNull(Checks.optionalText("ref", null, 255));
        assertEquals("😀".repeat(255), Checks.optionalText("ref", "😀".repeat(255), 255));
        FuhitoException e = thrownInvalid(() -> Checks.optionalText("ref", "x".repeat(256), 255));
        assertEquals("invalid.too_long", e.errorCode());
        assertEquals(Map.of("field", "ref", "max", "255"), e.messageParams());
        assertEquals("invalid.blank", thrownInvalid(() -> Checks.optionalText("ref", " ", 255)).errorCode());
    }

    @Test
    void optionalValuesMayBeMissing() {
        assertNull(Checks.optionalCode("code", null));
        assertEquals("a", Checks.optionalCode("code", "a"));
        assertEquals("invalid.code", thrownInvalid(() -> Checks.optionalCode("code", "a b")).errorCode());
        assertNull(Checks.optionalName("name", null));
        assertEquals("a", Checks.optionalName("name", "a"));
        assertEquals("invalid.surrounding_space", thrownInvalid(() -> Checks.optionalName("name", " a ")).errorCode());
        assertNull(Checks.optionalDate("date", null));
    }

    @Test
    void anOptionalTextIsNullOrHasText() {
        assertNull(Checks.optionalText("note", null));
        assertEquals(" a ", Checks.optionalText("note", " a "));
        for (String blank : List.of("", " ", "\t", "　")) {
            FuhitoException e = thrownInvalid(() -> Checks.optionalText("note", blank));
            assertEquals("invalid.blank", e.errorCode());
            assertEquals(Map.of("field", "note"), e.messageParams());
        }
    }

    @Test
    void aStorableTextHasNoNulAndNoHalfOfASurrogatePair() {
        assertNull(Checks.storableText("note", null));
        // Control characters, a whole surrogate pair, a ZWJ sequence, and a combining mark are stored as sent.
        String kept = new String(new int[] {1, 0x1F, 0x7F, 0x2028, 0x1F600, 0x1F468, 0x200D, 0x1F467, 0x304B, 0x3099},
                0, 10);
        assertEquals(kept, Checks.storableText("note", kept));
        Map<String, String> bad = Map.of("a" + (char) 0 + "b", "U+0000", "a" + (char) 0xD800 + "b", "U+D800",
                String.valueOf((char) 0xD83D), "U+D83D", (char) 0xDC00 + "a", "U+DC00");
        bad.forEach((text, codePoint) -> {
            FuhitoException e = thrownInvalid(() -> Checks.storableText("note", text));
            assertEquals("invalid.character", e.errorCode());
            assertEquals(Map.of("field", "note", "codePoint", codePoint), e.messageParams());
        });
    }

    @Test
    void anOptionalListIsNullOrHasItems() {
        assertNull(Checks.optionalList("tags", null));
        assertEquals(List.of("a"), Checks.optionalList("tags", List.of("a")));
        for (Collection<?> empty : List.of(List.of(), Set.of())) {
            FuhitoException e = thrownInvalid(() -> Checks.optionalList("tags", empty));
            assertEquals("invalid.blank", e.errorCode());
            assertEquals(Map.of("field", "tags"), e.messageParams());
        }
    }

    @Test
    void requiresTheVersionThatTheResourceHas() {
        Checks.currentVersion(3L, 3);
        assertEquals("version.required", thrownInvalid(() -> Checks.currentVersion(null, 3)).errorCode());
        FuhitoException old = assertThrows(FuhitoException.class, () -> Checks.currentVersion(2L, 3));
        assertEquals(FuhitoException.Reason.CONFLICT, old.failureReason());
        assertEquals("version.conflict", old.errorCode());
        assertEquals(Map.of("version", "3"), old.messageParams());
    }

    @Test
    void readsADate() {
        assertEquals(LocalDate.of(2026, 4, 1), Checks.requiredDate("validFrom", "2026-04-01"));
        assertEquals(Checks.FIRST_DATE, Checks.requiredDate("validFrom", "0001-01-01"));
        assertEquals(Checks.LAST_DATE, Checks.requiredDate("validFrom", "9999-12-31"));
        assertEquals("invalid.required", thrownInvalid(() -> Checks.requiredDate("validFrom", null)).errorCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "2026/04/01", "2026-4-1", "2026-02-30", "today", "-5000-01-01", "+10000-01-01",
            "0000-12-31", "+2026-04-01"})
    void rejectsABadDate(String text) {
        FuhitoException e = thrownInvalid(() -> Checks.requiredDate("validFrom", text));
        assertEquals("invalid.date", e.errorCode());
        assertEquals(Map.of("field", "validFrom", "value", text), e.messageParams());
    }

    @Test
    void buildsAPeriod() {
        LocalDate from = LocalDate.of(2026, 4, 1);
        assertEquals(ValidPeriod.startingAt(from), Checks.validPeriod(from, null));
        assertEquals(new ValidPeriod(from, from.plusDays(1)), Checks.validPeriod(from, from.plusDays(1)));
        for (LocalDate to : List.of(from, from.minusDays(1))) {
            FuhitoException e = thrownInvalid(() -> Checks.validPeriod(from, to));
            assertEquals("invalid.period", e.errorCode());
            assertEquals(Map.of("validFrom", "2026-04-01", "validTo", to.toString()), e.messageParams());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.01", "50", "80.5", "100", "100.00"})
    void acceptsAPercentage(String value) {
        assertEquals(new BigDecimal(value), Checks.optionalPercent("workPercent", new BigDecimal(value)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "100.01", "33.333", "1E+999999999", "1E-999999999"})
    void rejectsABadPercentage(String value) {
        FuhitoException e = thrownInvalid(() -> Checks.optionalPercent("workPercent", new BigDecimal(value)));
        assertEquals("invalid.percent", e.errorCode());
        assertEquals(Map.of("field", "workPercent", "value", value), e.messageParams());
    }

    @Test
    void readsAnEnumName() {
        assertNull(Checks.optionalPercent("workPercent", null));
        assertEquals(EmploymentStatus.ON_LEAVE,
                Checks.optionalEnum("status", EmploymentStatus.class, "ON_LEAVE", EmploymentStatus.ACTIVE));
        assertEquals(EmploymentStatus.ACTIVE,
                Checks.optionalEnum("status", EmploymentStatus.class, null, EmploymentStatus.ACTIVE));
        FuhitoException e = thrownInvalid(() -> Checks.optionalEnum("status", EmploymentStatus.class, "on_leave",
                null));
        assertEquals("invalid.choice", e.errorCode());
        assertEquals(Map.of("field", "status", "value", "on_leave"), e.messageParams());
        assertEquals(3, EmploymentStatus.values().length);
    }

    // Locale would give ja, en-US, zh-Hant, he, tlh, and cmn-Hans.
    @ParameterizedTest
    @ValueSource(strings = {"JA", "en-us", "zh-hant", "iw", "i-klingon", "xx", "und-US", "zh-cmn-Hans"})
    void keepsALanguageTagAsSent(String tag) {
        assertEquals(tag, Checks.languageTag("names", tag));
    }

    // The last ones are good tags of 65 characters, one more than the column of a name row has. Locale would give
    // the last one in 62.
    @ParameterizedTest
    @ValueSource(strings = {"", "ja_JP", "not a tag", "und", "UND", "Und",
        "en-x-12345678-12345678-12345678-12345678-12345678-12345678-123456",
        "zh-cmn-Hans-CN-x-12345678-12345678-12345678-12345678-12345678-123"})
    void rejectsABadLanguageTag(String tag) {
        FuhitoException e = thrownInvalid(() -> Checks.languageTag("names", tag));
        assertEquals("invalid.language_tag", e.errorCode());
        assertEquals(Map.of("field", "names", "value", tag), e.messageParams());
    }

    @Test
    void rejectsAMissingLanguageTag() {
        assertEquals("null", thrownInvalid(() -> Checks.languageTag("names", null)).messageParams().get("value"));
    }
}
