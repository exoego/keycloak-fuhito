package net.exoego.keycloak.fuhito.service;

import java.util.Locale;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.RefItemName;

/**
 * Names of reference items for the tests.
 */
final class ItemNames {

    private ItemNames() {
    }

    /**
     * Makes the names of an item with one name, in the language {@code en}.
     *
     * @param name the name
     * @return the names
     */
    static Localized<RefItemName> localizedEnglish(String name) {
        return Localized.ofLanguage(TestIds.languageOf("en"), new RefItemName(name));
    }

    /**
     * Makes the names of a request with one name, in the language {@code en}.
     *
     * @param name the name
     * @return the names by language
     */
    static Map<Locale, RefItemName> englishNames(String name) {
        return Map.of(Locale.forLanguageTag("en"), new RefItemName(name));
    }

    /**
     * Makes the names of a request with one name, in the language {@code ja}.
     *
     * @param name the name
     * @return the names by language
     */
    static Map<Locale, RefItemName> japaneseNames(String name) {
        return Map.of(Locale.forLanguageTag("ja"), new RefItemName(name));
    }
}
