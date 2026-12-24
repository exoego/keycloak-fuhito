package net.exoego.keycloak.fuhito.jpa;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.RealmId;

/**
 * The names of people, with one row for each language.
 */
final class PersonNames {

    private PersonNames() {
    }

    /**
     * Reads the names of many people in one query.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param personIds the IDs of the people
     * @return the names by the ID of the person. A person with no names is not in it.
     */
    static Map<PersonId, Localized<PersonName>> readByIds(EntityManager em, RealmId realmId,
            Collection<PersonId> personIds) {
        return personIds.isEmpty() ? Map.of() : toNames(rowsOfNames(em, realmId, personIds));
    }

    /**
     * Stores the names of a new person.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param personId the ID of the person
     * @param names the names, or null for none
     */
    static void insertNames(EntityManager em, RealmId realmId, PersonId personId, Localized<PersonName> names) {
        if (names == null) {
            return;
        }
        names.byLanguage().forEach((language, name) -> {
            PersonNameEntity row = new PersonNameEntity();
            row.personId = personId.value();
            row.language = language.toLanguageTag();
            row.realmId = realmId.value();
            row.primary = language.equals(names.primaryLanguage());
            row.name = name.name();
            row.phoneticName = name.phoneticName();
            em.persist(row);
        });
    }

    /**
     * Stores the names of a stored person in place of the ones it has.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param personId the ID of the person
     * @param names the names, or null to remove them all
     */
    static void replaceNames(EntityManager em, RealmId realmId, PersonId personId, Localized<PersonName> names) {
        List<PersonNameEntity> stored = rowsOfNames(em, realmId, List.of(personId));
        if (Objects.equals(names, toNames(stored).get(personId))) {
            return;
        }
        stored.forEach(em::remove);
        // A new row can have the key of an old one, and only one row of a person is primary.
        em.flush();
        insertNames(em, realmId, personId, names);
    }

    private static Map<PersonId, Localized<PersonName>> toNames(List<PersonNameEntity> rows) {
        Map<String, Map<Locale, PersonName>> byPerson = new HashMap<>();
        Map<String, Locale> primary = new HashMap<>();
        for (PersonNameEntity row : rows) {
            byPerson.computeIfAbsent(row.personId, id -> new HashMap<>())
                    .put(LanguageTags.ofStored(row.language), new PersonName(row.name, row.phoneticName));
            if (row.primary) {
                primary.put(row.personId, LanguageTags.ofStored(row.language));
            }
        }
        Map<PersonId, Localized<PersonName>> result = new HashMap<>();
        byPerson.forEach((personId, names) -> result.put(new PersonId(personId),
                new Localized<>(primary.get(personId), names)));
        return result;
    }

    private static List<PersonNameEntity> rowsOfNames(EntityManager em, RealmId realmId,
            Collection<PersonId> personIds) {
        return em.createQuery(QueryText.ofTemplate("""
                        select n from PersonNameEntity n where n.realmId = :realmId and %s""",
                                ManyIds.isOneOf("n.personId", "ids")).toQueryString(), PersonNameEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("ids", ManyIds.textsOf(personIds))
                .getResultList();
    }
}
