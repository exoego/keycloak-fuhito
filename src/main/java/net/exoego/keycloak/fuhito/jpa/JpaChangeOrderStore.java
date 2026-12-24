package net.exoego.keycloak.fuhito.jpa;

import com.google.errorprone.annotations.CompileTimeConstant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.store.ChangeOrderStore;

/**
 * Stores the change orders of one realm in the database of Keycloak.
 */
public class JpaChangeOrderStore implements ChangeOrderStore {

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaChangeOrderStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public Optional<ChangeOrder> findById(ChangeOrderId id) {
        return findEntity(id.value()).map(JpaChangeOrderStore::toDomain);
    }

    @Override
    public Optional<ChangeOrder> findByNumber(String number) {
        return em.createQuery("select o from ChangeOrderEntity o where o.realmId = :realmId and o.number = :number",
                        ChangeOrderEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("number", number)
                .getResultList().stream()
                .findFirst()
                .map(JpaChangeOrderStore::toDomain);
    }

    @Override
    public List<ChangeOrder> listPage(LocalDate from, LocalDate to, int first, int max) {
        return inRange("select o", " order by o.effectiveDate desc, o.createdAt desc, o.id", from, to,
                        ChangeOrderEntity.class)
                .setFirstResult(first)
                .setMaxResults(max)
                .getResultList().stream()
                .map(JpaChangeOrderStore::toDomain)
                .toList();
    }

    @Override
    public long countMatching(LocalDate from, LocalDate to) {
        return inRange("select count(o)", "", from, to, Long.class).getSingleResult();
    }

    // No date stands in for a missing bound. The end is not in the range, so a stand-in leaves out the last date.
    private <T> TypedQuery<T> inRange(@CompileTimeConstant final String select,
            @CompileTimeConstant final String order, LocalDate from, LocalDate to, Class<T> type) {
        QueryText text = QueryText.ofConstant(select)
                .followedBy(" from ChangeOrderEntity o where o.realmId = :realmId")
                .followedBy(from == null ? "" : " and o.effectiveDate >= :from")
                .followedBy(to == null ? "" : " and o.effectiveDate < :to")
                .followedBy(order);
        TypedQuery<T> query = em.createQuery(text.toQueryString(), type)
                .setParameter("realmId", realmId.value());
        if (from != null) {
            query.setParameter("from", from);
        }
        return to == null ? query : query.setParameter("to", to);
    }

    @Override
    public void insertNew(ChangeOrder order) {
        ChangeOrderEntity entity = new ChangeOrderEntity();
        entity.id = order.id().value();
        entity.realmId = realmId.value();
        entity.createdAt = order.createdAt();
        entity.version = order.version();
        entity.counted = true;
        copyToEntity(order, entity);
        em.persist(entity);
        // Other rows refer to this one. Hibernate groups inserts by entity type, so this row goes to the
        // database now, before a row that needs it.
        em.flush();
    }

    @Override
    public void updateExisting(ChangeOrder order) {
        ChangeOrderEntity entity = findEntity(order.id().value()).orElseThrow();
        copyToEntity(order, entity);
        entity.countUp();
    }

    @Override
    public void deleteById(ChangeOrderId id) {
        findEntity(id.value()).ifPresent(entity -> {
            ExternalIds.deleteOf(em, realmId, "CHANGE_ORDER", id.value());
            em.remove(entity);
        });
    }

    // The realm filter keeps one realm from reaching the rows of another by ID.
    private Optional<ChangeOrderEntity> findEntity(String id) {
        ChangeOrderEntity entity = Rows.findByKey(em, ChangeOrderEntity.class, id);
        return entity != null && entity.realmId.equals(realmId.value()) ? Optional.of(entity) : Optional.empty();
    }

    private static void copyToEntity(ChangeOrder order, ChangeOrderEntity entity) {
        entity.number = order.number();
        entity.kind = order.kind();
        entity.title = order.title();
        entity.note = order.note();
        entity.orderDate = order.orderDate();
        entity.effectiveDate = order.effectiveDate();
        entity.approverUserId = KeycloakId.textOf(order.approverUserId());
        entity.requesterUserId = KeycloakId.textOf(order.requesterUserId());
        entity.externalReference = order.externalReference();
        entity.orgUnitId = ExtensionId.textOf(order.orgUnitId());
        entity.announcedAt = order.announcedAt();
        entity.announcedByUserId = KeycloakId.textOf(order.announcedByUserId());
    }

    static ChangeOrder toDomain(ChangeOrderEntity e) {
        return new ChangeOrder(new ChangeOrderId(e.id), e.number, e.kind, e.title, e.note, e.orderDate, e.effectiveDate,
                StoredIds.userId(e.approverUserId), StoredIds.userId(e.requesterUserId), e.externalReference,
                StoredIds.orgUnitId(e.orgUnitId), e.createdAt, e.announcedAt, StoredIds.userId(e.announcedByUserId), e.version);
    }
}
