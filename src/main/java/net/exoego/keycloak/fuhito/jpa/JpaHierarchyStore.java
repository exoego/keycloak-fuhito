package net.exoego.keycloak.fuhito.jpa;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.store.HierarchyStore;

/**
 * Stores the hierarchies of one realm in the database of Keycloak.
 */
public class JpaHierarchyStore implements HierarchyStore {

    private static final String ALL = " from HierarchyEntity h where h.realmId = :realmId";

    private static final QueryText LIST = QueryText.ofConstant("select h" + ALL + " order by h.code");

    private static final QueryText COUNT = QueryText.ofConstant("select count(h)" + ALL);

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaHierarchyStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public HierarchyId defaultId() {
        return findByCode(HierarchyCode.DEFAULT).map(Hierarchy::id).orElseGet(() -> {
            Hierarchy created = new Hierarchy(ExtensionId.randomId(HierarchyId::new), HierarchyCode.DEFAULT, "Default",
                    1);
            insertNew(created);
            return created.id();
        });
    }

    @Override
    public List<Hierarchy> listPage(int first, int max) {
        return em.createQuery(LIST.toQueryString(), HierarchyEntity.class)
                .setParameter("realmId", realmId.value())
                .setFirstResult(first)
                .setMaxResults(max)
                .getResultList().stream()
                .map(JpaHierarchyStore::toDomain)
                .toList();
    }

    @Override
    public long countAll() {
        return em.createQuery(COUNT.toQueryString(), Long.class)
                .setParameter("realmId", realmId.value())
                .getSingleResult();
    }

    @Override
    public Optional<Hierarchy> findById(HierarchyId id) {
        HierarchyEntity entity = Rows.findByKey(em, HierarchyEntity.class, id.value());
        // The realm filter keeps one realm from reaching the rows of another by ID.
        return entity != null && entity.getRealmId().equals(realmId.value()) ? Optional.of(toDomain(entity))
                : Optional.empty();
    }

    @Override
    public Optional<Hierarchy> findByCode(HierarchyCode code) {
        return em.createQuery("select h from HierarchyEntity h where h.realmId = :realmId and h.code = :code",
                        HierarchyEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("code", code.value())
                .getResultList().stream()
                .findFirst()
                .map(JpaHierarchyStore::toDomain);
    }

    @Override
    public void insertNew(Hierarchy hierarchy) {
        HierarchyEntity entity = new HierarchyEntity();
        entity.setId(hierarchy.id().value());
        entity.setRealmId(realmId.value());
        entity.setCode(hierarchy.code().value());
        entity.setName(hierarchy.name());
        entity.setVersion(hierarchy.version());
        em.persist(entity);
        // Parent links refer to this row, so it goes to the database now.
        em.flush();
    }

    @Override
    public void updateExisting(Hierarchy hierarchy) {
        HierarchyEntity entity = Rows.requireInRealm(em, HierarchyEntity.class, hierarchy.id().value(), realmId,
                HierarchyEntity::getRealmId);
        entity.setName(hierarchy.name());
        entity.countUp();
    }

    @Override
    public void deleteById(HierarchyId id) {
        HierarchyEntity entity = Rows.requireInRealm(em, HierarchyEntity.class, id.value(), realmId,
                HierarchyEntity::getRealmId);
        ExternalIds.deleteOf(em, realmId, "HIERARCHY", id.value());
        em.remove(entity);
        // Hibernate writes inserts before deletes, so a new hierarchy with the same code would come first.
        em.flush();
    }

    @Override
    public boolean hasLinks(HierarchyId id) {
        return em.createQuery("""
                        select count(l) from OrgUnitLinkEntity l where l.realmId = :realmId
                        and l.hierarchyId = :hierarchyId""", Long.class)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", id.value())
                .getSingleResult() > 0;
    }

    static Hierarchy toDomain(HierarchyEntity entity) {
        return new Hierarchy(new HierarchyId(entity.getId()), new HierarchyCode(entity.getCode()), entity.getName(),
                entity.getVersion());
    }
}
