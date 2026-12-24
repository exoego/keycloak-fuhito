package net.exoego.keycloak.fuhito.jpa;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.RefKindName;

/**
 * The names of the kinds of reference data of a realm, with one row for each language.
 */
final class RefKindNames {

    private RefKindNames() {
    }

    /**
     * Reads the names of many kinds in one query.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param kindIds the IDs of the kinds
     * @return the names by the ID of the kind
     */
    static Map<String, Localized<RefKindName>> readByIds(EntityManager em, RealmId realmId,
            Collection<String> kindIds) {
        return kindIds.isEmpty() ? Map.of() : toNames(rowsOfNames(em, realmId, kindIds));
    }

    /**
     * Stores the names of a new kind.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param kindId the ID of the kind
     * @param names the names
     */
    static void insertNames(EntityManager em, RealmId realmId, String kindId, Localized<RefKindName> names) {
        names.byLanguage().forEach((language, name) -> {
            RefKindNameEntity row = new RefKindNameEntity();
            row.kindId = kindId;
            row.language = language.toLanguageTag();
            row.realmId = realmId.value();
            row.primary = language.equals(names.primaryLanguage());
            row.name = name.name();
            em.persist(row);
        });
    }

    /**
     * Stores the names of a stored kind in place of the ones it has.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param kindId the ID of the kind
     * @param names the names
     */
    static void replaceNames(EntityManager em, RealmId realmId, String kindId, Localized<RefKindName> names) {
        List<RefKindNameEntity> stored = rowsOfNames(em, realmId, List.of(kindId));
        if (names.equals(toNames(stored).get(kindId))) {
            return;
        }
        stored.forEach(em::remove);
        // A new row can have the key of an old one, and only one row of a kind is primary.
        em.flush();
        insertNames(em, realmId, kindId, names);
    }

    /**
     * Removes the names of a kind.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param kindId the ID of the kind
     */
    static void deleteNames(EntityManager em, RealmId realmId, String kindId) {
        rowsOfNames(em, realmId, List.of(kindId)).forEach(em::remove);
    }

    private static Map<String, Localized<RefKindName>> toNames(List<RefKindNameEntity> rows) {
        Map<String, Map<Locale, RefKindName>> byKind = new HashMap<>();
        Map<String, Locale> primary = new HashMap<>();
        for (RefKindNameEntity row : rows) {
            byKind.computeIfAbsent(row.kindId, id -> new HashMap<>())
                    .put(LanguageTags.ofStored(row.language), new RefKindName(row.name));
            if (row.primary) {
                primary.put(row.kindId, LanguageTags.ofStored(row.language));
            }
        }
        Map<String, Localized<RefKindName>> result = new HashMap<>();
        byKind.forEach((kindId, names) -> result.put(kindId, new Localized<>(primary.get(kindId), names)));
        return result;
    }

    private static List<RefKindNameEntity> rowsOfNames(EntityManager em, RealmId realmId, Collection<String> kindIds) {
        return em.createQuery(QueryText.ofTemplate("""
                        select n from RefKindNameEntity n where n.realmId = :realmId and %s""",
                                ManyIds.isOneOf("n.kindId", "ids")).toQueryString(), RefKindNameEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("ids", ManyIds.arrayOf(kindIds))
                .getResultList();
    }
}
