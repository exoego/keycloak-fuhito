package net.exoego.keycloak.fuhito.jpa;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import net.exoego.keycloak.fuhito.domain.ChangeLogEntry;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.store.ChangeLogStore;

/**
 * Stores the change log of one realm in the database of Keycloak.
 */
public class JpaChangeLogStore implements ChangeLogStore {

    // The read pages in the database, so the realm of the change order comes from a sub-select.
    private static final QueryText OF_CHANGE_ORDER = QueryText
            .ofConstant(" from ChangeLogEntity l where l.changeOrderId = :changeOrderId and ")
            .followedBy(Rows.ofRecord("l.realmId", "ChangeOrderEntity", "id", "changeOrderId"));

    private static final QueryText LIST_OF_CHANGE_ORDER = QueryText.ofConstant("select l")
            .followedBy(OF_CHANGE_ORDER).followedBy(" order by l.sequence");

    private static final QueryText COUNT_OF_CHANGE_ORDER = QueryText.ofConstant("select count(l)")
            .followedBy(OF_CHANGE_ORDER);

    // The kind is a literal, so that PostgreSQL takes the index of the propagated changes, which has this condition.
    private static final String OLD_PROPAGATED = """
            from ChangeLogEntity l where l.realmId = :realmId and l.kind = 'PROPAGATED' and l.recordedAt < :before""";

    // With "+ 0", PostgreSQL cannot read the key of the numbers backwards for the largest one, which would pass every
    // newer entry of the realm.
    private static final QueryText LAST_OLD_PROPAGATED = QueryText.ofConstant(
            "select max(l.sequence + 0) " + OLD_PROPAGATED);

    private static final QueryText DELETE_OLD_PROPAGATED = QueryText.ofConstant("delete " + OLD_PROPAGATED);

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaChangeLogStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public List<ChangeLogEntry> appendAll(List<ChangeLogEntry> entries) {
        long sequence = lastSequence(entries.size()) - entries.size();
        List<ChangeLogEntry> stored = new ArrayList<>();
        for (ChangeLogEntry entry : entries) {
            ChangeLogEntity entity = new ChangeLogEntity();
            entity.id = entry.id();
            entity.realmId = realmId.value();
            entity.sequence = ++sequence;
            entity.recordedAt = entry.recordedAt();
            entity.kind = entry.kind().name();
            entity.actorUserId = KeycloakId.textOf(entry.actorUserId());
            entity.resourceType = entry.resourceType().name();
            entity.resourceId = entry.resourceId();
            entity.operation = entry.operation().name();
            entity.resourcePath = entry.resourcePath();
            entity.changeOrderId = ExtensionId.textOf(entry.changeOrderId());
            entity.cause = entry.cause() == null ? null : entry.cause().name();
            entity.causeSequence = entry.causeSequence();
            em.persist(entity);
            stored.add(toDomain(entity));
        }
        return stored;
    }

    /**
     * Adds a propagated change of each resource that a query finds, with one statement for all of them. The entries
     * come in the order of the IDs. No write of the API caused them, so they have no change order.
     *
     * @param recordedAt when the cause happened
     * @param value the derived value that changed
     * @param cause what changed it
     * @param resourceIds a select of the IDs as {@code id}. It may use the parameter {@code realmId}.
     * @param parameters the other parameters of the select
     * @return the sequence number before the first new entry
     */
    long appendPropagated(Instant recordedAt, DerivedValue value, ChangeLogEntry.Cause cause, QueryText resourceIds,
            Map<String, Object> parameters) {
        long last = lastSequence(0);
        Query insert = em.createQuery(QueryText.ofTemplate("""
                        insert into ChangeLogEntity (id, realmId, sequence, recordedAt, kind, resourceType, resourceId,
                          operation, resourcePath, cause)
                        select cast(sql('gen_random_uuid()') as String), :realmId,
                          :last + row_number() over (order by r.id), :recordedAt, 'PROPAGATED', :resourceType, r.id,
                          'UPDATE', :path || r.id, :cause
                        from (%s) r""", resourceIds).toQueryString())
                .setParameter("realmId", realmId.value())
                .setParameter("last", last)
                .setParameter("recordedAt", recordedAt)
                .setParameter("resourceType", value.resourceType().name())
                .setParameter("path", value.resourcePath(""))
                .setParameter("cause", cause.name());
        parameters.forEach(insert::setParameter);
        int added = insert.executeUpdate();
        if (added > 0) {
            advanceSequence(added);
        }
        return last;
    }

    // The update locks the counter of the realm until the transaction ends. So the entries of a realm become
    // visible in the order of their numbers, and a reader that goes on after the last number it saw misses none.
    private long lastSequence(int count) {
        if (advanceSequence(count) == 0) {
            em.createQuery("""
                            insert into ChangeLogCounterEntity (realmId, lastSequence) values (:realmId, 0L)
                            on conflict (realmId) do nothing""")
                    .setParameter("realmId", realmId.value())
                    .executeUpdate();
            advanceSequence(count);
        }
        return em.createQuery("select c.lastSequence from ChangeLogCounterEntity c where c.realmId = :realmId",
                        Long.class)
                .setParameter("realmId", realmId.value())
                .getSingleResult();
    }

    private int advanceSequence(int count) {
        return em.createQuery("""
                        update ChangeLogCounterEntity c set c.lastSequence = c.lastSequence + :count
                        where c.realmId = :realmId""")
                .setParameter("count", (long) count)
                .setParameter("realmId", realmId.value())
                .executeUpdate();
    }

    @Override
    public List<ChangeLogEntry> listPage(long after, ResourceType resourceType, String resourceId,
            ChangeLogEntry.EntryKind kind, int first, int max) {
        CriteriaBuilder builder = em.getCriteriaBuilder();
        CriteriaQuery<ChangeLogEntity> query = builder.createQuery(ChangeLogEntity.class);
        Root<ChangeLogEntity> entry = query.from(ChangeLogEntity.class);
        // sloplint-allow(custom/query-text-source): a criteria query has no text
        return em.createQuery(query.select(entry)
                        .where(filterPredicates(builder, entry, after, resourceType, resourceId, kind))
                        .orderBy(builder.asc(entry.get("sequence"))))
                .setFirstResult(first)
                .setMaxResults(max)
                .getResultList().stream()
                .map(JpaChangeLogStore::toDomain)
                .toList();
    }

    @Override
    public long countMatching(ResourceType resourceType, String resourceId, ChangeLogEntry.EntryKind kind) {
        CriteriaBuilder builder = em.getCriteriaBuilder();
        CriteriaQuery<Long> query = builder.createQuery(Long.class);
        Root<ChangeLogEntity> entry = query.from(ChangeLogEntity.class);
        // sloplint-allow(custom/query-text-source): a criteria query has no text
        return em.createQuery(query.select(builder.count(entry))
                        .where(filterPredicates(builder, entry, 0, resourceType, resourceId, kind)))
                .getSingleResult();
    }

    private Predicate[] filterPredicates(CriteriaBuilder builder, Root<ChangeLogEntity> entry, long after,
            ResourceType resourceType, String resourceId, ChangeLogEntry.EntryKind kind) {
        List<Predicate> where = new ArrayList<>();
        where.add(builder.equal(entry.get("realmId"), realmId.value()));
        where.add(builder.gt(entry.get("sequence"), after));
        if (resourceType != null) {
            where.add(builder.equal(entry.get("resourceType"), resourceType.name()));
        }
        if (resourceId != null) {
            where.add(builder.equal(entry.get("resourceId"), resourceId));
        }
        if (kind != null) {
            where.add(builder.equal(entry.get("kind"), kind.name()));
        }
        return where.toArray(Predicate[]::new);
    }

    @Override
    public Bounds sequenceBounds() {
        return em.createQuery("""
                        select c.lastSequence, c.expiredSequence from ChangeLogCounterEntity c
                        where c.realmId = :realmId""", Object[].class)
                .setParameter("realmId", realmId.value())
                .getResultList().stream()
                .map(row -> new Bounds((Long) row[0], (Long) row[1]))
                .findFirst()
                .orElse(new Bounds(0, 0));
    }

    @Override
    public boolean lockRealmAgainstRemoval() {
        return RowLocks.lockRealmAgainstRemoval(em, realmId);
    }

    // The entries go first, so that the counter stays locked only for a short time. Each write of the realm waits
    // for it.
    @Override
    public long removePropagated(Instant before) {
        Long expired = em.createQuery(LAST_OLD_PROPAGATED.toQueryString(), Long.class)
                .setParameter("realmId", realmId.value())
                .setParameter("before", before)
                .getSingleResult();
        if (expired == null) {
            return 0;
        }
        int removed = em.createQuery(DELETE_OLD_PROPAGATED.toQueryString())
                .setParameter("realmId", realmId.value())
                .setParameter("before", before)
                .executeUpdate();
        em.createQuery("""
                        update ChangeLogCounterEntity c set c.expiredSequence = :expired
                        where c.realmId = :realmId and c.expiredSequence < :expired""")
                .setParameter("expired", expired)
                .setParameter("realmId", realmId.value())
                .executeUpdate();
        return removed;
    }

    @Override
    public List<ChangeLogEntry> listByChangeOrder(ChangeOrderId changeOrderId, int first, int max) {
        return em.createQuery(LIST_OF_CHANGE_ORDER.toQueryString(), ChangeLogEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("changeOrderId", changeOrderId.value())
                .setFirstResult(first)
                .setMaxResults(max)
                .getResultList().stream()
                .map(JpaChangeLogStore::toDomain)
                .toList();
    }

    @Override
    public long countByChangeOrder(ChangeOrderId changeOrderId) {
        return em.createQuery(COUNT_OF_CHANGE_ORDER.toQueryString(), Long.class)
                .setParameter("realmId", realmId.value())
                .setParameter("changeOrderId", changeOrderId.value())
                .getSingleResult();
    }

    @Override
    public boolean existsForChangeOrder(ChangeOrderId changeOrderId) {
        return countByChangeOrder(changeOrderId) > 0;
    }

    private static ChangeLogEntry toDomain(ChangeLogEntity e) {
        return new ChangeLogEntry(e.id, e.sequence, e.recordedAt, ChangeLogEntry.EntryKind.valueOf(e.kind),
                StoredIds.userId(e.actorUserId), ResourceType.valueOf(e.resourceType), e.resourceId,
                ChangeLogEntry.Change.valueOf(e.operation),
                e.resourcePath,
                StoredIds.changeOrderId(e.changeOrderId),
                e.cause == null ? null : ChangeLogEntry.Cause.valueOf(e.cause), e.causeSequence);
    }
}
