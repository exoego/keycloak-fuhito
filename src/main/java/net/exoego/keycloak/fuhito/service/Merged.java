package net.exoego.keycloak.fuhito.service;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefKindName;

/**
 * The objects of a row, such as {@code names} and {@code attributes}, merged with the stored ones by key. A key that
 * the row leaves out keeps the stored value, and a key with null removes it. A new thing merges with nothing.
 */
final class Merged {

    private Merged() {
    }

    /**
     * Picks each field of the names of one language from the row or from the stored names.
     *
     * @param <N> the type of the names of one language
     */
    @FunctionalInterface
    interface Fields<N> {

        /**
         * Picks a field.
         *
         * @param field the name of the field
         * @param part gives the field of some names
         * @return the stored value when the row leaves the field out, or else the value of the row
         */
        String pickValue(String field, Function<N, String> part);
    }

    static final Function<Fields<OrgUnitName>, OrgUnitName> UNIT_NAMES = fields -> new OrgUnitName(
            fields.pickValue("name", OrgUnitName::name),
            fields.pickValue("shortName", OrgUnitName::shortName),
            fields.pickValue("phoneticName", OrgUnitName::phoneticName));

    static final Function<Fields<RefItemName>, RefItemName> ITEM_NAMES =
            fields -> new RefItemName(fields.pickValue("name", RefItemName::name));

    static final Function<Fields<RefKindName>, RefKindName> KIND_NAMES =
            fields -> new RefKindName(fields.pickValue("name", RefKindName::name));

    static final Function<Fields<PersonName>, PersonName> PERSON_NAMES = fields -> new PersonName(
            fields.pickValue("name", PersonName::name),
            fields.pickValue("phoneticName", PersonName::phoneticName));

    /**
     * Merges the attributes of a row with the stored ones. Each name of the row needs a definition, also a name with
     * null, as in a REST write.
     *
     * @param row the row
     * @param given the attributes of the row, or null
     * @param stored the stored attributes, or null for a new thing
     * @param rules the rules of the attributes of the realm
     * @param target the kind of resource of the row
     * @return the attributes after the row, or null for a new thing with none
     * @throws FuhitoException when a name of the row has no definition
     */
    static Map<String, Object> mergeAttributes(ImportRow row, Map<String, Object> given, Map<String, Object> stored,
            AttributeRules rules, AttributeDefinition.Target target) {
        rules.requireDefined(target, given);
        if (given == null) {
            return stored == null || !row.nullKeys().contains("attributes") ? stored : Map.of();
        }
        Map<String, Object> merged = stored == null ? new LinkedHashMap<>() : new LinkedHashMap<>(stored);
        given.forEach((name, value) -> {
            if (value == null) {
                merged.remove(name);
            } else {
                merged.put(name, value);
            }
        });
        return merged;
    }

    /**
     * Merges the names of a row with the stored ones. The names of a language merge field by field.
     *
     * @param <N> the type of the names of one language
     * @param row the row
     * @param given the names of the row by language tag, or null
     * @param stored the stored names by language, or null for a new thing
     * @param names makes the names of one language from their fields
     * @return the names after the row, or null when there are none
     * @throws FuhitoException when a tag of the row is bad
     */
    static <N> Map<Locale, N> mergeNames(ImportRow row, Map<String, N> given, Map<Locale, N> stored,
            Function<Fields<N>, N> names) {
        if (given == null) {
            return row.nullKeys().contains("names") ? null : stored;
        }
        Map<Locale, N> merged = stored == null ? new LinkedHashMap<>() : new LinkedHashMap<>(stored);
        LanguageTags.keysOfField("names", given).forEach((language, value) -> {
            N kept = merged.remove(language);
            if (value != null) {
                String path = "names." + language.toLanguageTag() + ".";
                merged.put(language, names.apply((field, part) -> {
                    String mine = part.apply(value);
                    return mine != null || kept == null || row.nullKeys().contains(path + field) ? mine
                            : part.apply(kept);
                }));
            }
        });
        return merged;
    }
}
