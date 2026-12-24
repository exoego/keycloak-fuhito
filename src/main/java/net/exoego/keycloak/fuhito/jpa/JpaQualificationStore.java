package net.exoego.keycloak.fuhito.jpa;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.QualificationStore;

/**
 * Stores the qualifications of one realm in the database of Keycloak.
 */
public class JpaQualificationStore implements QualificationStore {

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaQualificationStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public Optional<Qualification> findById(QualificationId id) {
        return findEntity(id.value()).map(JpaQualificationStore::toDomain);
    }

    // The realm is checked on the person, whose key has the user too.
    @Override
    public List<Qualification> findByUser(UserId userId) {
        return em.createQuery("""
                        select q from QualificationEntity q join q.person p where p.realmId = :realmId
                        and p.userId = :userId order by q.validFrom, q.id""", QualificationEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("userId", userId.value())
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, q -> q.realmId))
                .map(JpaQualificationStore::toDomain)
                .toList();
    }

    // Each piece is a fixed text. The values of the search go in as parameters.
    private <T> TypedQuery<T> searchQuery(QualificationStore.QualificationFilter search, String afterId, boolean count,
            Class<T> type) {
        QueryText filters = QueryText.ofConstant(search.kindId() == null ? "" : " and q.kindId = :kindId")
                .followedBy(search.date() == null ? ""
                        : " and q.validFrom <= :date and (q.validTo is null or q.validTo > :date)")
                .followedBy(afterId == null ? "" : " and q.id > :afterId");
        QueryText text = count
                ? QueryText.ofConstant("select count(q) from QualificationEntity q where q.realmId = :realmId")
                        .followedBy(filters)
                : Rows.pageOfIds("r, p.userId", "QualificationEntity", "join r.person p",
                        QueryText.ofConstant("select q.id as id from QualificationEntity q where ")
                                .followedBy(Rows.ofPage("q.realmId")).followedBy(filters)
                                .followedBy(" order by q.id"));
        TypedQuery<T> query = em.createQuery(text.toQueryString(), type)
                .setParameter("realmId", realmId.value());
        if (search.kindId() != null) {
            query.setParameter("kindId", search.kindId().value());
        }
        if (search.date() != null) {
            query.setParameter("date", search.date());
        }
        if (afterId != null) {
            query.setParameter("afterId", afterId);
        }
        return query;
    }

    // Only the user of the person comes with each row. Loading the persons was slower, as #885 measured.
    @Override
    public List<Qualification> searchPage(QualificationStore.QualificationFilter search, String afterId, int first,
            int max) {
        return Rows.bindPage(searchQuery(search, afterId, false, Object[].class), first, max)
                .getResultList().stream()
                .map(row -> toDomain((QualificationEntity) row[0], StoredIds.userId((String) row[1])))
                .toList();
    }

    @Override
    public long countMatching(QualificationStore.QualificationFilter search) {
        return searchQuery(search, null, true, Long.class).getSingleResult();
    }

    // The qualifications are found by the person alone, for the reason in Rows.inRealm.
    @Override
    public List<Qualification> findByPerson(PersonId personId) {
        return em.createQuery("""
                        select q from QualificationEntity q where q.personId = :personId
                        order by q.validFrom, q.id""", QualificationEntity.class)
                .setParameter("personId", personId.value())
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, q -> q.realmId))
                .map(JpaQualificationStore::toDomain)
                .toList();
    }

    @Override
    public void insertNew(Qualification qualification) {
        QualificationEntity entity = new QualificationEntity();
        entity.id = qualification.id().value();
        entity.realmId = realmId.value();
        entity.personId = qualification.personId().value();
        // The same session reads the row back, and it then needs the person.
        entity.person = em.getReference(PersonEntity.class, qualification.personId().value());
        entity.source = SourceSystem.textOf(qualification.source());
        entity.version = qualification.version();
        entity.counted = true;
        copyToEntity(qualification, entity);
        em.persist(entity);
    }

    @Override
    public void updateExisting(Qualification qualification) {
        QualificationEntity entity = findEntity(qualification.id().value()).orElseThrow();
        copyToEntity(qualification, entity);
        entity.countUp();
    }

    @Override
    public void deleteById(QualificationId id) {
        findEntity(id.value()).ifPresent(entity -> {
            ExternalIds.deleteOf(em, realmId, "QUALIFICATION", id.value());
            em.remove(entity);
        });
    }

    // The realm filter keeps one realm from reaching the rows of another by ID.
    private Optional<QualificationEntity> findEntity(String id) {
        QualificationEntity entity = Rows.findByKey(em, QualificationEntity.class, id);
        return entity != null && entity.realmId.equals(realmId.value()) ? Optional.of(entity) : Optional.empty();
    }

    private static void copyToEntity(Qualification qualification, QualificationEntity entity) {
        entity.kindId = ExtensionId.textOf(qualification.kindId());
        entity.number = qualification.number();
        entity.validFrom = qualification.period().from();
        entity.validTo = qualification.period().to();
        entity.attributes = qualification.attributes();
    }

    static Qualification toDomain(QualificationEntity e) {
        return toDomain(e, StoredIds.userId(e.person.userId));
    }

    static Qualification toDomain(QualificationEntity e, UserId userId) {
        return new Qualification(new QualificationId(e.id), new PersonId(e.personId), userId,
                StoredIds.refItemId(e.kindId), e.number,
                new ValidPeriod(e.validFrom, e.validTo), e.attributes, SourceSystem.ofStored(e.source), e.version);
    }
}
