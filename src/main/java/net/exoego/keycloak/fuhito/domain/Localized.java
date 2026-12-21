package net.exoego.keycloak.fuhito.domain;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;

/**
 * The values of a resource in several languages, such as its names. One of them is the primary one.
 *
 * @param <T> the type of the value of one language
 * @param primaryLanguage the language of the primary value
 * @param byLanguage the values by language, in the order of their tags
 */
public record Localized<T>(Locale primaryLanguage, Map<Locale, T> byLanguage) {

    /**
     * Creates the values.
     *
     * @throws IllegalArgumentException when no value has the primary language
     */
    public Localized {
        TreeMap<Locale, T> sorted = new TreeMap<>(LanguageTags.BY_TAG);
        sorted.putAll(byLanguage);
        byLanguage = Collections.unmodifiableSortedMap(sorted);
        if (!byLanguage.containsKey(primaryLanguage)) {
            throw new IllegalArgumentException("No value has the primary language " + primaryLanguage);
        }
    }

    /**
     * Creates the values of one language.
     *
     * @param <T> the type of the value
     * @param language the language
     * @param value the value
     * @return the values
     */
    public static <T> Localized<T> ofLanguage(Locale language, T value) {
        return new Localized<>(language, Map.of(language, value));
    }

    /**
     * Returns the primary value.
     *
     * @return the value of the primary language
     */
    public T primaryValue() {
        return byLanguage.get(primaryLanguage);
    }

    /**
     * Returns the value for a reader of a language. It is the value of the language, else the value of the language
     * alone, for example {@code en} for {@code en-US}, else the primary value.
     *
     * @param language the language of the reader, or null for the primary value
     * @return the value
     */
    public T valueIn(Locale language) {
        if (language == null) {
            return primaryValue();
        }
        T exact = byLanguage.get(language);
        if (exact != null) {
            return exact;
        }
        T alone = byLanguage.get(Locale.forLanguageTag(language.getLanguage()));
        return alone != null ? alone : primaryValue();
    }

    /**
     * Checks the values of a request. The fields of the request are {@code primaryLanguage} and {@code names}.
     *
     * @param <V> the type of a value of the request
     * @param <T> the type of a checked value
     * @param primaryLanguage the primary language
     * @param names the values by language
     * @param check the check of one value. It takes the name of the field, for the error, and the value.
     * @return the checked values
     * @throws FuhitoException when a value or the primary language is missing or bad, or no value has the primary
     *         language
     */
    public static <V, T> Localized<T> checkedValues(Locale primaryLanguage, Map<Locale, V> names,
            BiFunction<String, V, T> check) {
        Locale primary = Checks.requiredValue("primaryLanguage", primaryLanguage);
        Map<Locale, T> checked = new TreeMap<>(LanguageTags.BY_TAG);
        Checks.requiredValue("names", names).forEach((language, value) -> {
            String field = "names." + language.toLanguageTag();
            checked.put(language, check.apply(field, Checks.requiredValue(field, value)));
        });
        if (!checked.containsKey(primary)) {
            throw FuhitoException.invalidValue("invalid.primary_language", Map.of("value", primary));
        }
        return new Localized<>(primary, checked);
    }

    /**
     * Checks the values of a document of a restore, whose tags are text, by the rules of a write.
     *
     * @param <V> the type of a value of the document
     * @param <T> the type of a checked value
     * @param primaryLanguage the tag of the primary language, or null
     * @param names the values by tag, or null
     * @param check the check of a write, such as {@code RefKindName::checkedNames}
     * @return the checked values
     * @throws FuhitoException when a tag is bad, or the check fails
     */
    public static <V, T> Localized<T> ofDocument(String primaryLanguage, Map<String, V> names,
            BiFunction<Locale, Map<Locale, V>, Localized<T>> check) {
        return check.apply(LanguageTags.ofOptionalField("primaryLanguage", primaryLanguage),
                LanguageTags.keysOfField("names", names));
    }
}
