package net.exoego.keycloak.fuhito.jpa;

import java.util.function.Function;
import java.util.function.Predicate;

import com.google.errorprone.annotations.CompileTimeConstant;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.service.Page;

/**
 * Keeps the rows of other realms out of a write or a read.
 */
final class Rows {

    private Rows() {
    }

    /**
     * Tells whether a row is of the realm, for a read that finds rows by the ID of a record. Such a read leaves the
     * realm out of its query. While the statistics of a table do not know a new realm, PostgreSQL can take an index
     * that starts with the realm for a query with the realm, and read every row of the realm. An ID belongs to one
     * realm, so a row of another realm comes only for an ID of another realm.
     *
     * @param realmId the ID of the realm
     * @param realmOf the realm of a row
     * @param <T> the type of the rows
     * @return whether a row is of the realm
     */
    static <T> Predicate<T> inRealm(RealmId realmId, Function<T, String> realmOf) {
        return row -> realmOf.apply(row).equals(realmId.value());
    }

    /**
     * The condition in HQL that a row is of the realm, for a paged read that finds its rows by an org unit. Such a
     * read pages in the database, so it cannot drop rows after the query as {@link #inRealm} does. The realm of the
     * row must be the realm of the unit, and the unit must be of the realm of parameter {@code realmId}. A sub-select
     * finds the realm of the unit by its key. PostgreSQL does not know that value when it plans, so a realm that the
     * statistics do not know yet does not make an index of the realm look cheap.
     *
     * @param realmPath the path of the realm of the row
     * @param unitParameter the name of the parameter with the ID of the unit
     * @return the condition
     */
    static QueryText ofUnit(@CompileTimeConstant final String realmPath,
            @CompileTimeConstant final String unitParameter) {
        QueryText realmOfUnit = QueryText.ofTemplate(
                "(select realmUnit.realmId from OrgUnitEntity realmUnit where realmUnit.id = :%s)",
                QueryText.ofConstant(unitParameter));
        return QueryText.ofTemplate("%1$s = %2$s and %2$s = :realmId", QueryText.ofConstant(realmPath), realmOfUnit);
    }

    /**
     * The condition in HQL that a row is of the realm, for a write or a paged read that finds its rows by a record,
     * as {@link #ofUnit} does for an org unit. The record can be the row itself. The rows of one assignment share
     * their realm, so the sub-select reads it once.
     *
     * @param realmPath the path of the realm of the row
     * @param entity the entity of the record
     * @param keyPath the path in the entity of the key that finds the record
     * @param keyParameter the name of the parameter with the key
     * @return the condition
     */
    static QueryText ofRecord(@CompileTimeConstant final String realmPath, @CompileTimeConstant final String entity,
            @CompileTimeConstant final String keyPath, @CompileTimeConstant final String keyParameter) {
        QueryText realmOfRecord = QueryText.ofTemplate(
                "(select distinct realmRecord.realmId from %s realmRecord where realmRecord.%s = :%s)",
                QueryText.ofConstant(entity), QueryText.ofConstant(keyPath), QueryText.ofConstant(keyParameter));
        return QueryText.ofTemplate("%1$s = %2$s and %2$s = :realmId", QueryText.ofConstant(realmPath), realmOfRecord);
    }

    /**
     * The condition in HQL that a row is of the realm, for a page of the rows of a realm in the order of the ID. With
     * the plain realm, PostgreSQL read the rows of every realm in that order, so a late page of a small realm read
     * the whole table. With {@code || ''}, it takes the index on that expression and the ID, which has only the rows
     * of the realm.
     *
     * @param realmPath the path of the realm of the row
     * @return the condition
     */
    static QueryText ofPage(@CompileTimeConstant final String realmPath) {
        return QueryText.ofTemplate("(%s || '') = :realmId", QueryText.ofConstant(realmPath));
    }

    /**
     * The query in HQL of a page that also reads other tables. The page is cut from the IDs alone. Otherwise, the
     * database would look up the rows of the other tables for every skipped row too. PostgreSQL does not know the
     * parameter {@code max} when it makes a plan for all values. It then expected a tenth of the rows of the realm, and
     * read whole tables to join them. So a fixed limit, the largest page, tells it how few rows come.
     *
     * @param select what the query reads, of the row {@code r} and of the other tables
     * @param entity the entity of the rows
     * @param joins the joins from {@code r} to the other tables
     * @param ids the query of all IDs, with the name {@code id} and in the order of the ID
     * @return the query, with the parameters that {@link #bindPage} sets
     */
    static QueryText pageOfIds(@CompileTimeConstant final String select, @CompileTimeConstant final String entity,
            @CompileTimeConstant final String joins, QueryText ids) {
        return QueryText.ofTemplate("""
                select %s from (
                    select largest.id as id from (%s offset :first rows fetch first %s rows only) largest
                    order by largest.id fetch first :max rows only) k
                join %s r on r.id = k.id %s order by r.id""", QueryText.ofConstant(select), ids,
                QueryText.ofNumber(Page.LARGEST_MAX), QueryText.ofConstant(entity), QueryText.ofConstant(joins));
    }

    // The page refuses a max above the fixed limit of pageOfIds, which would lose rows.
    static <T> TypedQuery<T> bindPage(TypedQuery<T> query, int first, int max) {
        Page page = new Page(first, max);
        return query.setParameter("first", page.first()).setParameter("max", page.max());
    }

    /**
     * Finds a row by its key. Hibernate does not filter a plain lookup by the key, so a limited read asks with a query.
     *
     * @param em the entity manager
     * @param type the entity
     * @param id the key
     * @param <T> the type of the entity
     * @return the row, or null when there is none or {@link ReadLimit} hides it
     */
    static <T> T findByKey(EntityManager em, Class<T> type, String id) {
        if (!ReadLimit.isLimited(em)) {
            return em.find(type, id);
        }
        QueryText text = QueryText.ofTemplate("select x from %s x where x.id = :id", QueryText.entityName(type));
        return em.createQuery(text.toQueryString(), type)
                .setParameter("id", id)
                .getResultList().stream()
                .findFirst()
                .orElse(null);
    }

    // The services find a row through its realm before they change it, so a miss here is a bug.
    // A write to a row of another realm must still never happen.
    static <T> T requireInRealm(EntityManager em, Class<T> type, String id, RealmId realmId,
            Function<T, String> realmOf) {
        T row = em.find(type, id);
        if (row == null || !realmOf.apply(row).equals(realmId.value())) {
            throw new IllegalStateException("No such " + type.getSimpleName() + " in the realm: " + id);
        }
        return row;
    }
}
