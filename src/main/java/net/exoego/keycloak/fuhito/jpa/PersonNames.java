package net.exoego.keycloak.fuhito.jpa;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.google.errorprone.annotations.CompileTimeConstant;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.PersonNamePeriod;
import net.exoego.keycloak.fuhito.domain.PersonNamePeriodId;
import net.exoego.keycloak.fuhito.domain.RealmId;

/**
 * The names of people, with one row for each language of each period.
 */
final class PersonNames {

    // The names of the last period, which has no end.
    static final String OF_LAST_PERIOD = " and n.validTo is null";

    // The names of the date. A date before the first period gets the first names.
    static final String ON_DATE = " and (n.validTo is null or n.validTo > :date)"
            + " and (n.validFrom is null or n.validFrom <= :date or not exists (select 1 from PersonNameEntity o"
            + " where o.personId = n.personId and (o.validFrom is null or o.validFrom < n.validFrom)))";

    private PersonNames() {
    }

    /**
     * Reads the names of many people for one date in one query.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param personIds the IDs of the people
     * @param date the date of the names, or null for the names of the last period
     * @return the names by the ID of the person. A person with no names is not in it.
     */
    static Map<PersonId, PersonNamePeriod> readByIds(EntityManager em, RealmId realmId,
            Collection<PersonId> personIds, LocalDate date) {
        if (personIds.isEmpty()) {
            return Map.of();
        }
        TypedQuery<PersonNameEntity> query = rowsQuery(em, realmId, personIds, date == null ? OF_LAST_PERIOD : ON_DATE);
        if (date != null) {
            query.setParameter("date", date);
        }
        Map<PersonId, PersonNamePeriod> byPerson = new HashMap<>();
        toPeriods(query.getResultList()).forEach(period -> byPerson.put(period.personId(), period));
        return byPerson;
    }

    /**
     * Reads every period of the names of some people in one query.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param personIds the IDs of the people
     * @return the periods, oldest first
     */
    static List<PersonNamePeriod> periodsOf(EntityManager em, RealmId realmId, Collection<PersonId> personIds) {
        return personIds.isEmpty() ? List.of() : toPeriods(rowsQuery(em, realmId, personIds, "").getResultList());
    }

    /**
     * Stores the names of a new period.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param period the names and their dates
     */
    static void insertRows(EntityManager em, RealmId realmId, PersonNamePeriod period) {
        period.names().byLanguage().forEach((language, name) -> {
            PersonNameEntity row = new PersonNameEntity();
            row.periodId = period.id().value();
            row.language = language.toLanguageTag();
            row.realmId = realmId.value();
            row.personId = period.personId().value();
            row.validFrom = period.validFrom();
            row.validTo = period.validTo();
            row.primary = language.equals(period.names().primaryLanguage());
            row.name = name.name();
            row.phoneticName = name.phoneticName();
            em.persist(row);
        });
    }

    /**
     * Stores the names and the dates of a stored period in place of the ones it has.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param period the names and their dates
     */
    static void replaceRows(EntityManager em, RealmId realmId, PersonNamePeriod period) {
        em.createQuery("""
                        select n from PersonNameEntity n where n.realmId = :realmId and n.personId = :personId
                        and n.periodId = :periodId""", PersonNameEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("personId", period.personId().value())
                .setParameter("periodId", period.id().value())
                .getResultList()
                .forEach(em::remove);
        // A new row can have the key of an old one, and only one row of a period is primary.
        em.flush();
        insertRows(em, realmId, period);
        // A split shortens this period and then inserts the next one. The database must see the shorter one
        // first.
        em.flush();
    }

    /**
     * Removes the names of every period of a person.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param personId the ID of the person
     */
    static void deleteOf(EntityManager em, RealmId realmId, PersonId personId) {
        em.createQuery("delete from PersonNameEntity n where n.realmId = :realmId and n.personId = :personId")
                .setParameter("realmId", realmId.value())
                .setParameter("personId", personId.value())
                .executeUpdate();
    }

    private static TypedQuery<PersonNameEntity> rowsQuery(EntityManager em, RealmId realmId,
            Collection<PersonId> personIds, @CompileTimeConstant final String filter) {
        QueryText text = QueryText.ofTemplate("""
                select n from PersonNameEntity n where n.realmId = :realmId and %s%s""",
                ManyIds.isOneOf("n.personId", "ids"), QueryText.ofConstant(filter));
        return em.createQuery(text.toQueryString(), PersonNameEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("ids", ManyIds.textsOf(personIds));
    }

    // The rows of one period share its ID. A database puts a missing date first or last by its own rule.
    private static List<PersonNamePeriod> toPeriods(List<PersonNameEntity> rows) {
        Map<String, Map<Locale, PersonName>> names = new LinkedHashMap<>();
        Map<String, PersonNameEntity> primary = new HashMap<>();
        for (PersonNameEntity row : rows) {
            names.computeIfAbsent(row.periodId, id -> new HashMap<>())
                    .put(LanguageTags.ofStored(row.language), new PersonName(row.name, row.phoneticName));
            if (row.primary) {
                primary.put(row.periodId, row);
            }
        }
        return names.entrySet().stream()
                .map(period -> {
                    PersonNameEntity row = primary.get(period.getKey());
                    return new PersonNamePeriod(new PersonNamePeriodId(row.periodId), new PersonId(row.personId),
                            row.validFrom, row.validTo, new Localized<>(LanguageTags.ofStored(row.language),
                            period.getValue()));
                })
                .sorted(Comparator.comparing(PersonNamePeriod::validFrom,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
    }
}
