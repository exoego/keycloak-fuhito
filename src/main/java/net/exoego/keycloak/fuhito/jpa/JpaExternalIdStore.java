package net.exoego.keycloak.fuhito.jpa;

import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRowId;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;

/**
 * Stores the IDs that systems have for the resources of one realm in the database of Keycloak.
 */
public class JpaExternalIdStore implements ExternalIdStore {

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaExternalIdStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    // Each kind has its own table. The rows of one assignment share its source. The other kinds keep no source, so
    // the query reads the ID only to find the resource. The rows come by the ID alone, for the reason in
    // Rows.inRealm.
    private static String originQuery(ExternalId.ResourceKind kind) {
        return switch (kind) {
            case ORG_UNIT -> "select x.realmId, x.source from OrgUnitEntity x where x.id = :id";
            case PERSON -> "select x.realmId, x.source from PersonEntity x where x.id = :id";
            case PERIOD_OF_SERVICE -> "select x.realmId, x.source from PeriodOfServiceEntity x where x.id = :id";
            case QUALIFICATION -> "select x.realmId, x.source from QualificationEntity x where x.id = :id";
            case ASSIGNMENT -> """
                    select x.realmId, x.source from AssignmentEntity x where x.assignmentId = :id
                    order by x.validFrom""";
            case REPORTING_LINE -> "select x.realmId, x.id from ReportingLineEntity x where x.id = :id";
            case UNIT_ROLE -> "select x.realmId, x.id from UnitRoleEntity x where x.id = :id";
            case CHANGE_ORDER -> "select x.realmId, x.id from ChangeOrderEntity x where x.id = :id";
            case REF_ITEM -> "select x.realmId, x.id from RefItemEntity x where x.id = :id";
            case REF_KIND -> "select x.realmId, x.id from RealmKindEntity x where x.id = :id";
            case HIERARCHY -> "select x.realmId, x.id from HierarchyEntity x where x.id = :id";
            case ATTRIBUTE_DEFINITION -> "select x.realmId, x.id from AttributeDefinitionEntity x where x.id = :id";
        };
    }

    private static boolean keepsSource(ExternalId.ResourceKind kind) {
        return switch (kind) {
            case ORG_UNIT, PERSON, PERIOD_OF_SERVICE, QUALIFICATION, ASSIGNMENT -> true;
            case REPORTING_LINE, UNIT_ROLE, CHANGE_ORDER, REF_ITEM, REF_KIND, HIERARCHY, ATTRIBUTE_DEFINITION -> false;
        };
    }

    @Override
    public Optional<ExternalId.Origin> originOf(ExternalId.ResourceKind kind, ExtensionId resourceId) {
        return em.createQuery(originQuery(kind), Object[].class)
                .setParameter("id", resourceId.value())
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, row -> (String) row[0]))
                .findFirst()
                .map(row -> new ExternalId.Origin(keepsSource(kind) ? (String) row[1] : null));
    }

    @Override
    public List<ExternalId> ofResource(ExternalId.ResourceKind kind, ExtensionId resourceId) {
        return em.createQuery("""
                        select x from ExternalIdEntity x where x.realmId = :realmId and x.kind = :kind
                        and x.resourceId = :resourceId order by x.source""", ExternalIdEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("kind", kind.name())
                .setParameter("resourceId", resourceId.value())
                .getResultList().stream()
                .map(JpaExternalIdStore::toDomain)
                .toList();
    }

    @Override
    public List<ExternalId> ofResources(ExternalId.ResourceKind kind, Collection<? extends ExtensionId> resourceIds) {
        if (resourceIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery("""
                        select x from ExternalIdEntity x where x.realmId = :realmId and x.kind = :kind
                        and %s""".formatted(ManyIds.isOneOf("x.resourceId", "ids")), ExternalIdEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("kind", kind.name())
                .setParameter("ids", ManyIds.textsOf(resourceIds))
                .getResultList().stream()
                .map(JpaExternalIdStore::toDomain)
                .toList();
    }

    @Override
    public List<ExternalId> listPage(String afterId, int max) {
        return em.createQuery("""
                        select x from ExternalIdEntity x where x.realmId = :realmId and x.id > :after
                        order by x.id""", ExternalIdEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("after", afterId == null ? "" : afterId)
                .setMaxResults(max)
                .getResultList().stream()
                .map(JpaExternalIdStore::toDomain)
                .toList();
    }

    @Override
    public Optional<ExternalId> findByExternalId(ExternalId.ResourceKind kind, String source, String externalId) {
        return em.createQuery("""
                        select x from ExternalIdEntity x where x.realmId = :realmId and x.kind = :kind
                        and x.source = :source and x.externalId = :externalId""", ExternalIdEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("kind", kind.name())
                .setParameter("source", source)
                .setParameter("externalId", externalId)
                .getResultList().stream()
                .findFirst()
                .map(JpaExternalIdStore::toDomain);
    }

    @Override
    public List<ExternalId> findAll(ExternalId.ResourceKind kind, String source, Collection<String> externalIds) {
        if (externalIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery("""
                        select x from ExternalIdEntity x where x.realmId = :realmId and x.kind = :kind
                        and x.source = :source and %s""".formatted(ManyIds.isOneOf("x.externalId", "values")),
                        ExternalIdEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("kind", kind.name())
                .setParameter("source", source)
                .setParameter("values", ManyIds.arrayOf(externalIds))
                .getResultList().stream()
                .map(JpaExternalIdStore::toDomain)
                .toList();
    }

    @Override
    public void insertNew(ExternalId externalId) {
        insertAll(List.of(externalId));
    }

    @Override
    public void insertAll(List<ExternalId> externalIds) {
        if (externalIds.isEmpty()) {
            return;
        }
        for (ExternalId externalId : externalIds) {
            ExternalIdEntity entity = new ExternalIdEntity();
            entity.id = externalId.id().value();
            entity.realmId = realmId.value();
            entity.kind = externalId.kind().name();
            entity.resourceId = externalId.resourceId().value();
            entity.source = externalId.source();
            entity.externalId = externalId.externalId();
            entity.version = externalId.version();
            em.persist(entity);
        }
        em.flush();
        Map<ExternalId.ResourceKind, Set<String>> resources = new EnumMap<>(ExternalId.ResourceKind.class);
        externalIds.forEach(row -> resources.computeIfAbsent(row.kind(), kind -> new LinkedHashSet<>())
                .add(row.resourceId().value()));
        resources.forEach((kind, ids) -> Versions.countUpResources(em, realmId, kind, ids));
    }

    @Override
    public void updateExisting(ExternalId externalId) {
        ExternalIdEntity entity = Rows.requireInRealm(em, ExternalIdEntity.class, externalId.id().value(), realmId,
                found -> found.realmId);
        entity.externalId = externalId.externalId();
        // JPA counts up the version when it writes the row. A read after the write gives the new one.
        em.flush();
        Versions.countUpResource(em, realmId, ExternalId.ResourceKind.valueOf(entity.kind), entity.resourceId);
    }

    @Override
    public void moveAll(Map<ExternalId.ResourceKind, Map<ExtensionId, ExtensionId>> newResourceIds) {
        Set<ExtensionId> ids = new HashSet<>();
        newResourceIds.values().forEach(of -> ids.addAll(of.keySet()));
        if (ids.isEmpty()) {
            return;
        }
        // An ID of one kind can also be an ID of another kind, so each row looks in the map of its own kind.
        em.createQuery("""
                        select x from ExternalIdEntity x where x.realmId = :realmId and x.kind in :kinds
                        and %s""".formatted(ManyIds.isOneOf("x.resourceId", "ids")), ExternalIdEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("kinds", newResourceIds.keySet().stream().map(Enum::name).toList())
                .setParameter("ids", ManyIds.textsOf(ids))
                .getResultList()
                .forEach(entity -> {
                    ExternalId.ResourceKind kind = ExternalId.ResourceKind.valueOf(entity.kind);
                    ExtensionId moved = newResourceIds.get(kind)
                            .get(IdKind.ofResourceKind(kind).idOf(entity.resourceId));
                    if (moved != null) {
                        entity.resourceId = moved.value();
                    }
                });
        // JPA counts up the version of each row that it writes.
        em.flush();
    }

    @Override
    public void deleteById(ExternalIdRowId id) {
        ExternalIdEntity entity = em.find(ExternalIdEntity.class, id.value());
        if (entity != null && entity.realmId.equals(realmId.value())) {
            em.remove(entity);
            em.flush();
            Versions.countUpResource(em, realmId, ExternalId.ResourceKind.valueOf(entity.kind), entity.resourceId);
        }
    }

    static ExternalId toDomain(ExternalIdEntity e) {
        ExternalId.ResourceKind kind = ExternalId.ResourceKind.valueOf(e.kind);
        return new ExternalId(new ExternalIdRowId(e.id), kind, IdKind.ofResourceKind(kind).idOf(e.resourceId),
                e.source, e.externalId, e.version);
    }
}
