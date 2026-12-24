package net.exoego.keycloak.fuhito.service;

import java.util.Locale;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.RefItemName;

/**
 * The names, the position in lists, and the free values that a write gives a reference item.
 *
 * @param primaryLanguage the tag of the language of the primary name
 * @param names the names by language tag
 * @param displayOrder the position in lists, or null for 0
 * @param attributes free values, or null for none
 */
public record RefItemValues(Locale primaryLanguage, Map<Locale, RefItemName> names, Integer displayOrder,
        Map<String, Object> attributes) {
}
