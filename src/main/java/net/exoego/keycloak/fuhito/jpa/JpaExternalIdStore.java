package net.exoego.keycloak.fuhito.jpa;

import java.util.ArrayList;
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
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.ExternalIdRowId;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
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
    private static QueryText originQuery(ExternalIdRow.ResourceKind kind) {
        return switch (kind) {
            case ORG_UNIT -> QueryText.ofConstant("select x.realmId, x.source from OrgUnitEntity x where x.id = :id");
            case PERSON -> QueryText.ofConstant("select x.realmId, x.source from PersonEntity x where x.id = :id");
            case PERIOD_OF_SERVICE ->
                    QueryText.ofConstant("select x.realmId, x.source from PeriodOfServiceEntity x where x.id = :id");
            case QUALIFICATION ->
                    QueryText.ofConstant("select x.realmId, x.source from QualificationEntity x where x.id = :id");
            case ASSIGNMENT -> QueryText.ofConstant("""
                    select x.realmId, x.source from AssignmentEntity x where x.assignmentId = :id
                    order by x.validFrom""");
            case REPORTING_LINE ->
                    QueryText.ofConstant("select x.realmId, x.id from ReportingLineEntity x where x.id = :id");
            case UNIT_ROLE -> QueryText.ofConstant("select x.realmId, x.id from UnitRoleEntity x where x.id = :id");
            case CHANGE_ORDER ->
                    QueryText.ofConstant("select x.realmId, x.id from ChangeOrderEntity x where x.id = :id");
            case REF_ITEM -> QueryText.ofConstant("select x.realmId, x.id from RefItemEntity x where x.id = :id");
            case REF_KIND -> QueryText.ofConstant("select x.realmId, x.id from RealmKindEntity x where x.id = :id");
            case HIERARCHY -> QueryText.ofConstant("select x.realmId, x.id from HierarchyEntity x where x.id = :id");
            case ATTRIBUTE_DEFINITION ->
                    QueryText.ofConstant("select x.realmId, x.id from AttributeDefinitionEntity x where x.id = :id");
        };
    }

    private static boolean keepsSource(ExternalIdRow.ResourceKind kind) {
        return switch (kind) {
            case ORG_UNIT, PERSON, PERIOD_OF_SERVICE, QUALIFICATION, ASSIGNMENT -> true;
            case REPORTING_LINE, UNIT_ROLE, CHANGE_ORDER, REF_ITEM, REF_KIND, HIERARCHY, ATTRIBUTE_DEFINITION -> false;
        };
    }

    @Override
    public Optional<ExternalIdRow.Origin> originOf(ResourceId<?> resourceId) {
        ExternalIdRow.ResourceKind kind = resourceId.resourceKind();
        return em.createQuery(originQuery(kind).toQueryString(), Object[].class)
                .setParameter("id", resourceId.value())
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, row -> (String) row[0]))
                .findFirst()
                .map(row -> new ExternalIdRow.Origin(
                        keepsSource(kind) ? SourceSystem.ofStored((String) row[1]) : null));
    }

    @Override
    public List<ExternalIdRow> ofResource(ResourceId<?> resourceId) {
        return em.createQuery("""
                        select x from ExternalIdEntity x where x.realmId = :realmId and x.kind = :kind
                        and x.resourceId = :resourceId order by x.source""", ExternalIdEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("kind", resourceId.resourceKind().name())
                .setParameter("resourceId", resourceId.value())
                .getResultList().stream()
                .map(JpaExternalIdStore::toDomain)
                .toList();
    }

    @Override
    public List<ExternalIdRow> ofResources(Collection<? extends ResourceId<?>> resourceIds) {
        Map<ExternalIdRow.ResourceKind, List<ResourceId<?>>> byKind = new EnumMap<>(ExternalIdRow.ResourceKind.class);
        resourceIds.forEach(id -> byKind.computeIfAbsent(id.resourceKind(), kind -> new ArrayList<>()).add(id));
        List<ExternalIdRow> rows = new ArrayList<>();
        byKind.forEach((kind, ids) -> em.createQuery(QueryText.ofTemplate("""
                        select x from ExternalIdEntity x where x.realmId = :realmId and x.kind = :kind
                        and %s""", ManyIds.isOneOf("x.resourceId", "ids")).toQueryString(), ExternalIdEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("kind", kind.name())
                .setParameter("ids", ManyIds.textsOf(ids))
                .getResultList().stream()
                .map(JpaExternalIdStore::toDomain)
                .forEach(rows::add));
        return rows;
    }

    @Override
    public List<ExternalIdRow> listPage(String afterId, int max) {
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
    public Optional<ExternalIdRow> findByExternalId(ExternalIdRow.ResourceKind kind, SourceSystem source,
            ExternalId externalId) {
        return em.createQuery("""
                        select x from ExternalIdEntity x where x.realmId = :realmId and x.kind = :kind
                        and x.source = :source and x.externalId = :externalId""", ExternalIdEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("kind", kind.name())
                .setParameter("source", source.value())
                .setParameter("externalId", externalId.value())
                .getResultList().stream()
                .findFirst()
                .map(JpaExternalIdStore::toDomain);
    }

    @Override
    public List<ExternalIdRow> findAll(ExternalIdRow.ResourceKind kind, SourceSystem source,
            Collection<ExternalId> externalIds) {
        if (externalIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery(QueryText.ofTemplate("""
                        select x from ExternalIdEntity x where x.realmId = :realmId and x.kind = :kind
                        and x.source = :source and %s""",
                                ManyIds.isOneOf("x.externalId", "values")).toQueryString(),
                        ExternalIdEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("kind", kind.name())
                .setParameter("source", source.value())
                .setParameter("values", ManyIds.arrayOf(externalIds.stream().map(ExternalId::value).toList()))
                .getResultList().stream()
                .map(JpaExternalIdStore::toDomain)
                .toList();
    }

    @Override
    public void insertNew(ExternalIdRow externalId) {
        insertAll(List.of(externalId));
    }

    @Override
    public void insertAll(List<ExternalIdRow> externalIds) {
        if (externalIds.isEmpty()) {
            return;
        }
        for (ExternalIdRow externalId : externalIds) {
            ExternalIdEntity entity = new ExternalIdEntity();
            entity.id = externalId.id().value();
            entity.realmId = realmId.value();
            entity.kind = externalId.resourceKind().name();
            entity.resourceId = externalId.resourceId().value();
            entity.source = SourceSystem.textOf(externalId.source());
            entity.externalId = ExternalId.textOf(externalId.externalId());
            entity.version = externalId.version();
            em.persist(entity);
        }
        em.flush();
        Map<ExternalIdRow.ResourceKind, Set<String>> resources = new EnumMap<>(ExternalIdRow.ResourceKind.class);
        externalIds.forEach(row -> resources.computeIfAbsent(row.resourceKind(), kind -> new LinkedHashSet<>())
                .add(row.resourceId().value()));
        resources.forEach((kind, ids) -> Versions.countUpResources(em, realmId, kind, ids));
    }

    @Override
    public void updateExisting(ExternalIdRow externalId) {
        ExternalIdEntity entity = Rows.requireInRealm(em, ExternalIdEntity.class, externalId.id().value(), realmId,
                found -> found.realmId);
        entity.externalId = ExternalId.textOf(externalId.externalId());
        // JPA counts up the version when it writes the row. A read after the write gives the new one.
        em.flush();
        Versions.countUpResource(em, realmId, ExternalIdRow.ResourceKind.valueOf(entity.kind), entity.resourceId);
    }

    @Override
    public void moveAll(Map<ExternalIdRow.ResourceKind, Map<ExtensionId, ExtensionId>> newResourceIds) {
        Set<ExtensionId> ids = new HashSet<>();
        newResourceIds.values().forEach(of -> ids.addAll(of.keySet()));
        if (ids.isEmpty()) {
            return;
        }
        // An ID of one kind can also be an ID of another kind, so each row looks in the map of its own kind.
        em.createQuery(QueryText.ofTemplate("""
                        select x from ExternalIdEntity x where x.realmId = :realmId and x.kind in :kinds
                        and %s""", ManyIds.isOneOf("x.resourceId", "ids")).toQueryString(), ExternalIdEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("kinds", newResourceIds.keySet().stream().map(Enum::name).toList())
                .setParameter("ids", ManyIds.textsOf(ids))
                .getResultList()
                .forEach(entity -> {
                    ExternalIdRow.ResourceKind kind = ExternalIdRow.ResourceKind.valueOf(entity.kind);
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
            Versions.countUpResource(em, realmId, ExternalIdRow.ResourceKind.valueOf(entity.kind), entity.resourceId);
        }
    }

    static ExternalIdRow toDomain(ExternalIdEntity e) {
        ExternalIdRow.ResourceKind kind = ExternalIdRow.ResourceKind.valueOf(e.kind);
        return new ExternalIdRow(new ExternalIdRowId(e.id), IdKind.ofResourceKind(kind).idOf(e.resourceId),
                SourceSystem.ofStored(e.source), ExternalId.ofStored(e.externalId), e.version);
    }
}
