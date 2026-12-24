package net.exoego.keycloak.fuhito.jpa;

import java.sql.SQLException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;

import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.UserId;
import org.keycloak.models.jpa.entities.UserEntity;

/**
 * Keeps two writes of one resource apart. It locks the stored rows of resources until the end of the transaction,
 * and sends the writes of a request before the commit, so that a conflict fails the request.
 *
 * <p>Every write locks in one order. A write that changes a Keycloak user locks the row of the user first. The row
 * of the realm comes next. Then the kinds come in the order in which an import applies its lists, and the resources
 * of one kind in the order of their IDs. So two writes that change the same resources never wait for each other at
 * once.
 */
public final class RowLocks {

    private record Rows(Class<?> entity, String key) {
    }

    // The first part of the path of each resource, with its table and the field that the path names, in the order
    // of the locks. Each kind comes after the kinds that it refers to.
    private static final SequencedMap<String, Rows> ROWS = new LinkedHashMap<>();

    static {
        ROWS.put("change-orders", new Rows(ChangeOrderEntity.class, "id"));
        // The path names a kind of the realm by its code.
        ROWS.put("ref-kinds", new Rows(RealmKindEntity.class, "code"));
        ROWS.put("attribute-definitions", new Rows(AttributeDefinitionEntity.class, "id"));
        ROWS.put("ref-items", new Rows(RefItemEntity.class, "id"));
        ROWS.put("hierarchies", new Rows(HierarchyEntity.class, "id"));
        ROWS.put("org-units", new Rows(OrgUnitEntity.class, "id"));
        ROWS.put("people", new Rows(PersonEntity.class, "id"));
        ROWS.put("qualifications", new Rows(QualificationEntity.class, "id"));
        ROWS.put("periods-of-service", new Rows(PeriodOfServiceEntity.class, "id"));
        ROWS.put("unit-roles", new Rows(UnitRoleEntity.class, "id"));
        ROWS.put("assignments", new Rows(AssignmentVersionEntity.class, "id"));
        ROWS.put("reporting-lines", new Rows(ReportingLineEntity.class, "id"));
    }

    // Oracle takes at most 1,000 values after in.
    private static final int IDS_AT_A_TIME = 1000;

    private RowLocks() {
    }

    /**
     * Locks the row of the realm for writes until the end of the transaction. A bulk write, such as an import,
     * locks it alone, and every other write shares it. So the other writes of the realm wait while a bulk write
     * runs, and a bulk write waits for the writes that run. A read that must not run during a bulk write shares it
     * too, such as the plan of the attribute sync. A write calls it once, before it locks or reads anything that it
     * changes. Only the row of a Keycloak user that {@link #lockUser} locks comes before it.
     * The first write of a realm adds the row.
     * The removal of the realm makes a write wait too. The write then finds the realm gone, and fails.
     *
     * @param em the entity manager of the transaction
     * @param realmId the ID of the realm
     * @param alone true for a bulk write
     * @throws FuhitoException with {@code realm.not_found} when Keycloak removed the realm
     */
    public static void lockRealm(EntityManager em, RealmId realmId, boolean alone) {
        TypedQuery<RealmWriteEntity> row = em.createQuery(
                        "select r from RealmWriteEntity r where r.realmId = :realmId", RealmWriteEntity.class)
                .setParameter("realmId", realmId.value())
                .setLockMode(alone ? LockModeType.PESSIMISTIC_WRITE : LockModeType.PESSIMISTIC_READ);
        if (row.getResultList().isEmpty()) {
            // A second first write waits here until the first one ends, and then adds nothing. A write during the
            // removal of the realm waits above or here, and then finds the realm gone.
            addRow(em, realmId);
            if (!realmExists(em, realmId)) {
                throw realmNotFound(realmId);
            }
            row.getSingleResult();
        }
    }

    /**
     * Shares the lock of the realm as {@link #lockRealm} does, and gives up when a bulk write holds it for longer
     * than the wait. A shorter {@code lock_timeout} of the database stays. The setting is as before when the lock
     * is taken. When the wait ran out, PostgreSQL has ended the transaction, so the caller must fail.
     *
     * @param em the entity manager of the transaction
     * @param realmId the ID of the realm
     * @param waitSeconds the longest wait in seconds
     * @return false when the wait ran out
     * @throws FuhitoException with {@code realm.not_found} when Keycloak removed the realm
     */
    public static boolean lockRealmWithin(EntityManager em, RealmId realmId, int waitSeconds) {
        long wait = waitSeconds * 1000L;
        // pg_settings gives the limit in milliseconds, and 0 for no limit.
        long before = Long.parseLong((String) em.createNativeQuery(
                        "select setting from pg_settings where name = 'lock_timeout'")
                .setFlushMode(FlushModeType.COMMIT)
                .getSingleResult());
        boolean shorter = before == 0 || before > wait;
        if (shorter) {
            setLockTimeout(em, wait);
        }
        try {
            lockRealm(em, realmId, false);
        } catch (PersistenceException e) {
            if (waitRanOut(e)) {
                return false;
            }
            throw e;
        }
        if (shorter) {
            setLockTimeout(em, before);
        }
        return true;
    }

    private static void setLockTimeout(EntityManager em, long milliseconds) {
        em.createNativeQuery("select set_config('lock_timeout', cast(?1 as text), true)")
                .setParameter(1, milliseconds)
                .setFlushMode(FlushModeType.COMMIT)
                .getSingleResult();
    }

    // Hibernate has more than one exception for it, so only the state of PostgreSQL tells.
    private static boolean waitRanOut(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && "55P03".equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Locks the row of the realm against the removal of the realm until the end of the transaction. It waits only for
     * a removal of the realm that runs. It waits for no write of the realm, and no write waits for it. The removal
     * deletes the row before the other rows of the realm. So a caller that takes the row before the rows that it
     * deletes never waits for the removal while the removal waits for it.
     *
     * @param em the entity manager of the transaction
     * @param realmId the ID of the realm
     * @return false when the realm has no row, as a realm that has written nothing yet or one that Keycloak removed
     */
    static boolean lockRealmAgainstRemoval(EntityManager em, RealmId realmId) {
        // JPA has no lock for FOR KEY SHARE.
        return !em.createNativeQuery("select realm_id from fuhito_realm_write where realm_id = ?1 for key share")
                .setParameter(1, realmId.value())
                .getResultList()
                .isEmpty();
    }

    /**
     * Locks the row of a Keycloak user for writes until the end of the transaction. A write that changes the user
     * calls it before {@link #lockRealm}. Keycloak locks the row of a user before the extension locks anything, when
     * it removes the user or its realm. So the write and such a removal wait for each other in turn.
     * A user that the realm does not have locks nothing.
     *
     * @param em the entity manager of the transaction
     * @param realmId the ID of the realm
     * @param userId the ID of the user
     */
    public static void lockUser(EntityManager em, RealmId realmId, UserId userId) {
        em.createQuery("select u from UserEntity u where u.realmId = :realmId and u.id = :id", UserEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("id", userId.value())
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
    }

    /**
     * Makes the error of a write whose realm Keycloak removed.
     *
     * @param realmId the ID of the realm
     * @return the error, with the status 404
     */
    public static FuhitoException realmNotFound(RealmId realmId) {
        return FuhitoException.notFound("realm.not_found", Map.of("id", realmId));
    }

    // Waits for a write that added the row and has not ended.
    static void addRow(EntityManager em, RealmId realmId) {
        em.createQuery("insert into RealmWriteEntity (realmId) values (:realmId) on conflict (realmId) do nothing")
                .setParameter("realmId", realmId.value())
                .executeUpdate();
    }

    private static boolean realmExists(EntityManager em, RealmId realmId) {
        return !em.createQuery("select r.id from RealmEntity r where r.id = :realmId", String.class)
                .setParameter("realmId", realmId.value())
                // Keycloak writes a new realm to the database when it creates it, so no change needs a flush here.
                .setFlushMode(FlushModeType.COMMIT)
                .getResultList()
                .isEmpty();
    }

    /**
     * Tells whether a path names a kind of resource that has stored rows to lock.
     *
     * @param collection the first part of the path, for example {@code org-units}
     * @return true for a known kind
     */
    // sloplint-allow(slop/passthrough-wrapper): the callers would get the whole map, not only this check
    public static boolean knowsCollection(String collection) {
        return ROWS.containsKey(collection);
    }

    /**
     * Locks the rows of resources, so that a second write to one of them waits until the first one ends.
     * It reads the rows, so a write calls it before it reads them itself. A row that the session holds already keeps
     * the values that it had then.
     * A resource that the realm does not have locks nothing.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     * @param ids the IDs of the resources by the first part of their path, for example {@code org-units}
     * @throws IllegalArgumentException when a kind is unknown
     */
    public static void lockRows(EntityManager em, RealmId realmId, Map<String, ? extends Collection<String>> ids) {
        for (String collection : ids.keySet()) {
            if (!knowsCollection(collection)) {
                throw new IllegalArgumentException("No rows to lock for " + collection);
            }
        }
        ROWS.forEach((collection, rows) -> {
            Collection<String> of = ids.get(collection);
            List<String> sorted = of == null ? List.of() : of.stream().distinct().sorted().toList();
            for (int start = 0; start < sorted.size(); start += IDS_AT_A_TIME) {
                lockEntityRows(em, realmId, rows.entity(), rows.key(),
                        sorted.subList(start, Math.min(start + IDS_AT_A_TIME, sorted.size())));
            }
        });
    }

    // The criteria API names the entity by its class, so no query text is put together.
    private static <T> void lockEntityRows(EntityManager em, RealmId realmId, Class<T> entity, String key,
            List<String> ids) {
        CriteriaBuilder builder = em.getCriteriaBuilder();
        // sloplint-allow(custom/query-text-source): a criteria query has no text
        CriteriaQuery<T> query = builder.createQuery(entity);
        Root<T> row = query.from(entity);
        query.select(row)
                .where(builder.equal(row.get("realmId"), realmId.value()), row.get(key).in(ids))
                .orderBy(builder.asc(row.get(key)), builder.asc(row.get("id")));
        // sloplint-allow(custom/query-text-source): a criteria query has no text
        List<T> locked = em.createQuery(query).setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
        // After the wait, PostgreSQL reads the locked row again, but not the employment that gives the staff number
        // of a period of service. So these rows leave the session, and a later read gets the number that the other
        // write left.
        if (entity == PeriodOfServiceEntity.class) {
            locked.forEach(em::detach);
        }
    }

    /**
     * Sends the changes of the transaction to the database now. A row with a version that another write changed
     * after this one read it fails here, and not at the commit.
     *
     * @param em the entity manager of the request
     * @throws jakarta.persistence.OptimisticLockException when another write changed such a row
     */
    public static void flushChanges(EntityManager em) {
        em.flush();
    }
}
