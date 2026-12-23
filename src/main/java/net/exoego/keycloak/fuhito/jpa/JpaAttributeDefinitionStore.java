package net.exoego.keycloak.fuhito.jpa;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.AttributeDefinitionId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.RefKindCode;
import net.exoego.keycloak.fuhito.store.AttributeDefinitionStore;

/**
 * Stores the definitions of free attributes of one realm in the database of Keycloak.
 */
public class JpaAttributeDefinitionStore implements AttributeDefinitionStore {

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaAttributeDefinitionStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public List<AttributeDefinition> listByTarget(AttributeDefinition.Target target) {
        return em.createQuery("""
                        select d from AttributeDefinitionEntity d where d.realmId = :realmId
                        and (d.target = :target or :all = true) order by d.target, d.name""",
                        AttributeDefinitionEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("target", target == null ? "" : target.name())
                .setParameter("all", target == null)
                .getResultList().stream()
                .map(JpaAttributeDefinitionStore::toDomain)
                .toList();
    }

    @Override
    public Optional<AttributeDefinition> findById(AttributeDefinitionId id) {
        AttributeDefinitionEntity entity = Rows.findByKey(em, AttributeDefinitionEntity.class, id.value());
        return entity != null && entity.realmId.equals(realmId.value())
                ? Optional.of(toDomain(entity)) : Optional.empty();
    }

    @Override
    public void insertNew(AttributeDefinition definition) {
        AttributeDefinitionEntity entity = new AttributeDefinitionEntity();
        entity.id = definition.id().value();
        entity.realmId = realmId.value();
        entity.target = definition.target().name();
        entity.name = definition.name();
        entity.version = definition.version();
        entity.counted = true;
        copyToEntity(definition, entity);
        em.persist(entity);
        em.flush();
    }

    @Override
    public void updateExisting(AttributeDefinition definition) {
        AttributeDefinitionEntity entity = Rows.requireInRealm(em, AttributeDefinitionEntity.class,
                definition.id().value(), realmId, found -> found.realmId);
        copyToEntity(definition, entity);
        entity.countUp();
        em.flush();
    }

    @Override
    public void deleteById(AttributeDefinitionId id) {
        AttributeDefinitionEntity entity = Rows.findByKey(em, AttributeDefinitionEntity.class, id.value());
        if (entity != null && entity.realmId.equals(realmId.value())) {
            ExternalIds.deleteOf(em, realmId, "ATTRIBUTE_DEFINITION", id.value());
            em.remove(entity);
            em.flush();
        }
    }

    private static void copyToEntity(AttributeDefinition definition, AttributeDefinitionEntity entity) {
        entity.type = definition.type().name();
        entity.refKind = RefKindCode.textOf(definition.refKind());
        entity.multiple = definition.multiple();
        entity.required = definition.required();
    }

    static AttributeDefinition toDomain(AttributeDefinitionEntity e) {
        return new AttributeDefinition(new AttributeDefinitionId(e.id), AttributeDefinition.Target.valueOf(e.target),
                e.name, AttributeDefinition.Type.valueOf(e.type), RefKindCode.ofStored(e.refKind), e.multiple,
                e.required, e.version);
    }
}
