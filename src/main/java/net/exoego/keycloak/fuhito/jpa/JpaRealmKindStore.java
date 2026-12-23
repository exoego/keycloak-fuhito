package net.exoego.keycloak.fuhito.jpa;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.RealmKind;
import net.exoego.keycloak.fuhito.domain.RefKindCode;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.store.RealmKindStore;

/**
 * Stores the kinds of reference data that one realm added, in the database of Keycloak.
 */
public class JpaRealmKindStore implements RealmKindStore {

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaRealmKindStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public List<RealmKind> listAll() {
        return withNames(em, realmId, em.createQuery(
                        "select k from RealmKindEntity k where k.realmId = :realmId order by k.code",
                        RealmKindEntity.class)
                .setParameter("realmId", realmId.value())
                .getResultList());
    }

    @Override
    public Optional<RealmKind> findByCode(RefKindCode code) {
        return withNames(em, realmId, em.createQuery(
                        "select k from RealmKindEntity k where k.realmId = :realmId and k.code = :code",
                        RealmKindEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("code", code.value())
                .getResultList())
                .stream()
                .findFirst();
    }

    @Override
    public Optional<RefKindCode> codeOf(RefKindId id) {
        return em.createQuery("select k.code from RealmKindEntity k where k.realmId = :realmId and k.id = :id",
                        String.class)
                .setParameter("realmId", realmId.value())
                .setParameter("id", id.value())
                .getResultList().stream()
                .findFirst()
                .map(RefKindCode::ofStored);
    }

    @Override
    public void insertNew(RealmKind kind) {
        RealmKindEntity entity = new RealmKindEntity();
        entity.id = kind.id().value();
        entity.realmId = realmId.value();
        entity.code = kind.code().value();
        entity.version = kind.version();
        entity.counted = true;
        em.persist(entity);
        RefKindNames.insertNames(em, realmId, kind.id().value(), kind.names());
        em.flush();
    }

    @Override
    public void updateExisting(RealmKind kind) {
        RealmKindEntity entity = Rows.requireInRealm(em, RealmKindEntity.class, kind.id().value(), realmId,
                found -> found.realmId);
        RefKindNames.replaceNames(em, realmId, kind.id().value(), kind.names());
        entity.countUp();
    }

    @Override
    public void deleteById(RefKindId id) {
        RealmKindEntity entity = Rows.findByKey(em, RealmKindEntity.class, id.value());
        if (entity != null && entity.realmId.equals(realmId.value())) {
            RefKindNames.deleteNames(em, realmId, id.value());
            ExternalIds.deleteOf(em, realmId, "REF_KIND", id.value());
            em.remove(entity);
            em.flush();
        }
    }

    /**
     * Reads the names of kinds in one query, and gives each kind its names.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param entities the rows of the kinds
     * @return the kinds in the same order
     */
    static List<RealmKind> withNames(EntityManager em, RealmId realmId, List<RealmKindEntity> entities) {
        Map<String, Localized<RefKindName>> names = RefKindNames.readByIds(em, realmId,
                entities.stream().map(e -> e.id).toList());
        return entities.stream()
                .map(e -> new RealmKind(new RefKindId(e.id), RefKindCode.ofStored(e.code), names.get(e.id), e.version))
                .toList();
    }
}
