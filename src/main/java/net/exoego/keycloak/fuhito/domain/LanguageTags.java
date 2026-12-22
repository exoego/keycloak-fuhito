package net.exoego.keycloak.fuhito.domain;

import java.util.Comparator;
import java.util.IllformedLocaleException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Reads and writes language tags, which the extension holds as {@link Locale}. A tag is taken only in the form that
 * {@link Locale#toLanguageTag()} gives back, such as {@code ja}, {@code en-US}, or {@code zh-Hant}. So a stored tag
 * is the same text as the tag that the write sent.
 */
public final class LanguageTags {

    /**
     * Orders languages by their tags, as the responses and the files list them.
     */
    public static final Comparator<Locale> BY_TAG = Comparator.comparing(Locale::toLanguageTag);

    private LanguageTags() {
    }

    /**
     * Reads the language tag that a field of a request gives.
     *
     * @param field the name of the field, for the error
     * @param text the tag
     * @return the language
     * @throws FuhitoException when the tag is missing, bad, {@code und}, too long, or in another form than the one
     *         that {@link Locale#toLanguageTag()} gives back, such as {@code JA}, {@code en-us}, or {@code iw}
     */
    public static Locale ofField(String field, String text) {
        FuhitoException bad = FuhitoException.invalidValue("invalid.language_tag",
                Map.of("field", field, "value", String.valueOf(text)));
        if (text == null || !Checks.fitsColumn(text, Checks.MAX_LANGUAGE_TAG_LENGTH)) {
            throw bad;
        }
        try {
            // An empty tag gives "und", with no exception.
            Locale language = new Locale.Builder().setLanguageTag(text).build();
            String tag = language.toLanguageTag();
            if (tag.equals("und") || !tag.equals(text)) {
                throw bad;
            }
            return language;
        } catch (IllformedLocaleException e) {
            throw bad.causedBy(e);
        }
    }

    /**
     * Reads the language tag that a field of a request may give.
     *
     * @param field the name of the field, for the error
     * @param text the tag, or null
     * @return the language, or null for none
     * @throws FuhitoException when the tag is bad, as {@link #ofField(String, String)} says
     */
    public static Locale ofOptionalField(String field, String text) {
        return text == null ? null : ofField(field, text);
    }

    /**
     * Reads the keys of values by language tag that a field of a request gives, such as {@code names}.
     *
     * @param <T> the type of a value
     * @param field the name of the field, for the error
     * @param byTag the values by tag, or null
     * @return the values by language in the same order, or null for none
     * @throws FuhitoException when a tag is bad, as {@link #ofField(String, String)} says
     */
    public static <T> Map<Locale, T> keysOfField(String field, Map<String, T> byTag) {
        if (byTag == null) {
            return null;
        }
        Map<Locale, T> byLanguage = new LinkedHashMap<>();
        byTag.forEach((tag, value) -> byLanguage.put(ofField(field, tag), value));
        return byLanguage;
    }

    /**
     * Reads a stored language tag, which a write checked.
     *
     * @param text the stored tag, or null
     * @return the language, or null for none
     */
    public static Locale ofStored(String text) {
        return text == null ? null : Locale.forLanguageTag(text);
    }

    /**
     * Gives the tag of a language for a response or a column.
     *
     * @param language the language, or null
     * @return the tag, or null for none
     */
    public static String textOf(Locale language) {
        return language == null ? null : language.toLanguageTag();
    }

    /**
     * Gives values by language with their tags as keys, for a response.
     *
     * @param <T> the type of a value
     * @param byLanguage the values by language, or null
     * @return the values by tag in the same order, or null for none
     */
    public static <T> Map<String, T> keysAsText(Map<Locale, T> byLanguage) {
        if (byLanguage == null) {
            return null;
        }
        Map<String, T> byTag = new LinkedHashMap<>();
        byLanguage.forEach((language, value) -> byTag.put(language.toLanguageTag(), value));
        return byTag;
    }
}
