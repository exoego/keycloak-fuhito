package net.exoego.keycloak.fuhito.jpa;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitLinkId;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccession;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccessionId;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersionId;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.OrgUnitTreeStore;

/**
 * Stores the org units of one realm in the database of Keycloak.
 */
public class JpaOrgUnitStore implements OrgUnitStore {

    private static final QueryText CODES_AND_NAMES = QueryText.ofTemplate("""
            select v.orgUnitId, v.code, p.name from OrgUnitVersionEntity v%s
            where v.realmId = :realmId and v.%s""", QueryText.ofConstant(OrgUnitNames.JOIN_PRIMARY),
            TreeQuery.onDate("v"));

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaOrgUnitStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public OrgUnitTreeStore treeStore() {
        return new JpaOrgUnitTreeStore(em, realmId);
    }

    @Override
    public HierarchyId defaultHierarchyId() {
        return new JpaHierarchyStore(em, realmId).defaultId();
    }

    @Override
    public Map<HierarchyId, HierarchyCode> hierarchyCodes() {
        return new JpaHierarchyStore(em, realmId).listPage(0, Integer.MAX_VALUE).stream()
                .collect(Collectors.toMap(Hierarchy::id, Hierarchy::code));
    }

    @Override
    public Optional<OrgUnit> findUnit(OrgUnitId id) {
        OrgUnitEntity entity = Rows.findByKey(em, OrgUnitEntity.class, id.value());
        // The realm filter keeps one realm from reaching the rows of another by ID.
        return entity != null && entity.realmId.equals(realmId.value())
                ? Optional.of(toDomain(entity)) : Optional.empty();
    }

    // The units are found by their IDs alone, for the reason in Rows.inRealm.
    @Override
    public List<OrgUnit> findUnits(Collection<OrgUnitId> ids) {
        return em.createQuery(QueryText.ofTemplate("select u from OrgUnitEntity u where %s",
                ManyIds.isOneOf("u.id", "ids")).toQueryString(),
                        OrgUnitEntity.class)
                .setParameter("ids", ManyIds.textsOf(ids))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, u -> u.realmId))
                .map(JpaOrgUnitStore::toDomain)
                .toList();
    }

    @Override
    public Optional<OrgUnit> findUnitByCode(OrgUnitCode code, LocalDate date) {
        return em.createQuery(QueryText.ofTemplate("""
                        select u from OrgUnitEntity u join OrgUnitVersionEntity v on v.orgUnitId = u.id
                        where u.realmId = :realmId and v.realmId = :realmId and v.code = :code and v.%s""",
                                TreeQuery.onDate("v")).toQueryString(), OrgUnitEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("code", code.value())
                .setParameter("date", date)
                .getResultList().stream()
                .findFirst()
                .map(JpaOrgUnitStore::toDomain);
    }

    @Override
    public List<OrgUnitVersion> versionsWithCodes(Collection<OrgUnitCode> codes) {
        if (codes.isEmpty()) {
            return List.of();
        }
        return withNames(em.createQuery(QueryText.ofTemplate("""
                        select v from OrgUnitVersionEntity v where v.realmId = :realmId and %s
                        order by v.validFrom, v.orgUnitId""",
                                ManyIds.isOneOf("v.code", "codes")).toQueryString(),
                        OrgUnitVersionEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("codes", ManyIds.arrayOf(codes.stream().map(OrgUnitCode::value).toList()))
                .getResultList());
    }

    @Override
    public Optional<OrgUnit> findUnitByOrganizationId(OrganizationId organizationId) {
        return em.createQuery("""
                        select u from OrgUnitEntity u where u.realmId = :realmId
                        and u.keycloakOrganizationId = :organizationId""", OrgUnitEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("organizationId", organizationId.value())
                .getResultList().stream()
                .findFirst()
                .map(JpaOrgUnitStore::toDomain);
    }

    @Override
    public void updateUnit(OrgUnit unit) {
        OrgUnitEntity entity = Rows.requireInRealm(em, OrgUnitEntity.class, unit.id().value(), realmId,
                found -> found.realmId);
        entity.keycloakOrganizationId = KeycloakId.textOf(unit.keycloakOrganizationId());
        entity.timeZone = BusinessDay.textOf(unit.timeZone());
        entity.dayStart = unit.dayStart();
        entity.countUp();
    }

    @Override
    public List<OrgUnit> allUnits() {
        return em.createQuery("select u from OrgUnitEntity u where u.realmId = :realmId", OrgUnitEntity.class)
                .setParameter("realmId", realmId.value())
                .getResultList().stream()
                .map(JpaOrgUnitStore::toDomain)
                .toList();
    }

    @Override
    public List<OrgUnitVersion> versionsOn(LocalDate date) {
        return withNames(em.createQuery("""
                        select v from OrgUnitVersionEntity v where v.realmId = :realmId
                        and v.validFrom <= :date and (v.validTo is null or v.validTo > :date)""",
                        OrgUnitVersionEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("date", date)
                .getResultList());
    }

    @Override
    public List<CodeAndName> codesAndNamesOn(LocalDate date) {
        return em.createQuery(CODES_AND_NAMES.toQueryString(), Object[].class)
                .setParameter("realmId", realmId.value())
                .setParameter("date", date)
                .getResultList().stream()
                .map(row -> new CodeAndName(new OrgUnitId((String) row[0]),
                        OrgUnitCode.ofStored((String) row[1]), (String) row[2]))
                .toList();
    }

    // One row of a version is primary, the one of its primary language. So the other rows have the other languages.
    @Override
    public Set<Locale> otherLanguagesOn(LocalDate date) {
        return Set.copyOf(em.createQuery(QueryText.ofConstant("""
                        select distinct n.language from OrgUnitVersionNameEntity n
                        join OrgUnitVersionEntity v on v.id = n.versionId
                        where v.realmId = :realmId and n.primary = false and v.""")
                        .followedBy(TreeQuery.onDate("v")).toQueryString(), String.class)
                .setParameter("realmId", realmId.value())
                .setParameter("date", date)
                .getResultList().stream()
                .map(LanguageTags::ofStored)
                .toList());
    }

    @Override
    public List<OrgUnitLink> linksOn(HierarchyId hierarchyId, LocalDate date) {
        return em.createQuery("""
                        select l from OrgUnitLinkEntity l where l.realmId = :realmId
                        and l.hierarchyId = :hierarchyId
                        and l.validFrom <= :date and (l.validTo is null or l.validTo > :date)""",
                        OrgUnitLinkEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", hierarchyId.value())
                .setParameter("date", date)
                .getResultList().stream()
                .map(JpaOrgUnitStore::toDomain)
                .toList();
    }

    @Override
    public List<OrgUnitLink> linksOn(Collection<HierarchyId> hierarchyIds, LocalDate date) {
        if (hierarchyIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery(QueryText.ofTemplate("""
                        select l from OrgUnitLinkEntity l where l.realmId = :realmId
                        and %s
                        and l.validFrom <= :date and (l.validTo is null or l.validTo > :date)""",
                                ManyIds.isOneOf("l.hierarchyId", "ids")).toQueryString(), OrgUnitLinkEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("ids", ManyIds.textsOf(hierarchyIds))
                .setParameter("date", date)
                .getResultList().stream()
                .map(JpaOrgUnitStore::toDomain)
                .toList();
    }

    // The periods of service are found by the employer alone and counted for each realm, for the reason in
    // Rows.inRealm. No date stands in for a missing end. The end is not in the range, so a stand-in leaves out the last
    // date.
    @Override
    public long periodsOfServiceStartingIn(OrgUnitId employerId, LocalDate from, LocalDate to) {
        TypedQuery<Object[]> counts = em.createQuery(QueryText.ofTemplate("""
                        select e.realmId, count(e) from PeriodOfServiceEntity e where e.employerId = :employerId
                        and e.validFrom >= :from%s group by e.realmId""",
                        QueryText.ofConstant(to == null ? "" : " and e.validFrom < :to")).toQueryString(),
                        Object[].class)
                .setParameter("employerId", employerId.value())
                .setParameter("from", from);
        return countInRealm(to == null ? counts : counts.setParameter("to", to));
    }

    @Override
    public long periodsOfServiceHoldingFrom(OrgUnitId employerId, LocalDate date) {
        return countInRealm(em.createQuery("""
                        select e.realmId, count(e) from PeriodOfServiceEntity e where e.employerId = :employerId
                        and (e.validTo is null or e.validTo > :date) group by e.realmId""", Object[].class)
                .setParameter("employerId", employerId.value())
                .setParameter("date", date));
    }

    private long countInRealm(TypedQuery<Object[]> counts) {
        return counts.getResultList().stream()
                .filter(Rows.inRealm(realmId, row -> (String) row[0]))
                .mapToLong(row -> (Long) row[1])
                .sum();
    }

    @Override
    public long unitRolesHoldingFrom(OrgUnitId orgUnitId, LocalDate date) {
        return em.createQuery("""
                        select count(r) from UnitRoleEntity r where r.realmId = :realmId
                        and r.orgUnitId = :orgUnitId and (r.validTo is null or r.validTo > :date)""", Long.class)
                .setParameter("realmId", realmId.value())
                .setParameter("orgUnitId", orgUnitId.value())
                .setParameter("date", date)
                .getSingleResult();
    }

    // The versions are found by their units alone, for the reason in Rows.inRealm.
    @Override
    public Map<OrgUnitId, ValidPeriod> livesOf(Collection<OrgUnitId> ids) {
        Map<OrgUnitId, ValidPeriod> lives = new HashMap<>();
        if (ids.isEmpty()) {
            return lives;
        }
        em.createQuery(QueryText.ofTemplate("""
                        select v.realmId, v.orgUnitId, v.validFrom, v.validTo from OrgUnitVersionEntity v
                        where %s order by v.validFrom""", ManyIds.isOneOf("v.orgUnitId", "ids")).toQueryString(),
                        Object[].class)
                .setParameter("ids", ManyIds.textsOf(ids))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, row -> (String) row[0]))
                .forEach(row -> lives.merge(new OrgUnitId((String) row[1]),
                        new ValidPeriod((LocalDate) row[2], (LocalDate) row[3]),
                        (first, later) -> new ValidPeriod(first.from(), later.to())));
        return lives;
    }

    @Override
    public List<OrgUnit> unitsWithOwnTime() {
        return em.createQuery("""
                        select u from OrgUnitEntity u where u.realmId = :realmId
                        and (u.timeZone is not null or u.dayStart is not null)""", OrgUnitEntity.class)
                .setParameter("realmId", realmId.value())
                .getResultList().stream()
                .map(JpaOrgUnitStore::toDomain)
                .toList();
    }

    @Override
    public void insertUnit(OrgUnit unit) {
        insertUnits(List.of(unit));
    }

    @Override
    public void insertUnits(List<OrgUnit> units) {
        if (units.isEmpty()) {
            return;
        }
        for (OrgUnit unit : units) {
            OrgUnitEntity entity = new OrgUnitEntity();
            entity.id = unit.id().value();
            entity.realmId = realmId.value();
            entity.source = SourceSystem.textOf(unit.source());
            entity.keycloakOrganizationId = KeycloakId.textOf(unit.keycloakOrganizationId());
            entity.timeZone = BusinessDay.textOf(unit.timeZone());
            entity.dayStart = unit.dayStart();
            entity.version = unit.version();
            entity.counted = true;
            em.persist(entity);
        }
        // Other rows refer to these. Hibernate groups inserts by entity type, so these rows go to the
        // database now, before a row that needs them.
        em.flush();
    }

    @Override
    public List<OrgUnitVersion> versionsOf(OrgUnitId orgUnitId) {
        return withNames(em.createQuery("""
                        select v from OrgUnitVersionEntity v where v.orgUnitId = :orgUnitId
                        order by v.validFrom""", OrgUnitVersionEntity.class)
                .setParameter("orgUnitId", orgUnitId.value())
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, v -> v.realmId))
                .toList());
    }

    // The versions are found by their units alone, for the reason in Rows.inRealm.
    @Override
    public Map<OrgUnitId, List<OrgUnitVersion>> versionsOf(Collection<OrgUnitId> orgUnitIds) {
        Map<OrgUnitId, List<OrgUnitVersion>> found = new HashMap<>();
        withNames(em.createQuery(QueryText.ofTemplate("""
                        select v from OrgUnitVersionEntity v where %s
                        order by v.validFrom""", ManyIds.isOneOf("v.orgUnitId", "ids")).toQueryString(),
                        OrgUnitVersionEntity.class)
                .setParameter("ids", ManyIds.textsOf(orgUnitIds))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, v -> v.realmId))
                .toList())
                .forEach(version -> found.computeIfAbsent(version.orgUnitId(), id -> new ArrayList<>()).add(version));
        return found;
    }

    @Override
    public void insertVersion(OrgUnitVersion version) {
        OrgUnitVersionEntity entity = new OrgUnitVersionEntity();
        entity.id = version.id().value();
        entity.realmId = realmId.value();
        entity.orgUnitId = version.orgUnitId().value();
        copyToEntity(version, entity);
        em.persist(entity);
        OrgUnitNames.insertNames(em, realmId, version.id().value(), version.names());
        Versions.countUpOrgUnit(em, realmId, version.orgUnitId().value());
    }

    @Override
    public void updateVersion(OrgUnitVersion version) {
        OrgUnitVersionEntity entity = Rows.requireInRealm(em, OrgUnitVersionEntity.class, version.id().value(), realmId,
                found -> found.realmId);
        copyToEntity(version, entity);
        OrgUnitNames.replaceNames(em, realmId, version.id().value(), version.names());
        // A split shortens this row and then inserts the next one. The database must see the shorter row first.
        em.flush();
        Versions.countUpOrgUnit(em, realmId, version.orgUnitId().value());
    }

    private static void copyToEntity(OrgUnitVersion version, OrgUnitVersionEntity entity) {
        entity.validFrom = version.period().from();
        entity.validTo = version.period().to();
        entity.code = OrgUnitCode.textOf(version.code());
        entity.unitTypeId = ExtensionId.textOf(version.unitTypeId());
        entity.workLocationId = ExtensionId.textOf(version.workLocationId());
        entity.costCenterId = ExtensionId.textOf(version.costCenterId());
        entity.displayOrder = version.displayOrder();
        entity.attributes = version.attributes();
    }

    @Override
    public List<OrgUnitLink> parentLinks(HierarchyId hierarchyId, OrgUnitId childId) {
        return em.createQuery("""
                        select l from OrgUnitLinkEntity l where l.realmId = :realmId
                        and l.hierarchyId = :hierarchyId and l.childId = :childId order by l.validFrom""",
                        OrgUnitLinkEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", hierarchyId.value())
                .setParameter("childId", childId.value())
                .getResultList().stream()
                .map(JpaOrgUnitStore::toDomain)
                .toList();
    }

    // The links are found by the hierarchy and their units, for the reason in Rows.inRealm.
    @Override
    public Map<OrgUnitId, List<OrgUnitLink>> parentLinksOf(HierarchyId hierarchyId, Collection<OrgUnitId> childIds) {
        Map<OrgUnitId, List<OrgUnitLink>> found = new HashMap<>();
        em.createQuery(QueryText.ofTemplate("""
                        select l from OrgUnitLinkEntity l where l.hierarchyId = :hierarchyId and %s
                        order by l.validFrom""", ManyIds.isOneOf("l.childId", "ids")).toQueryString(),
                        OrgUnitLinkEntity.class)
                .setParameter("hierarchyId", hierarchyId.value())
                .setParameter("ids", ManyIds.textsOf(childIds))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, l -> l.realmId))
                .map(JpaOrgUnitStore::toDomain)
                .forEach(link -> found.computeIfAbsent(link.childId(), id -> new ArrayList<>()).add(link));
        return found;
    }

    // The hierarchy comes from a sub-select, for the reason in CHILDREN. This one reads no table, so with fresh
    // statistics the read takes no more time than with the hierarchy as a value.
    @Override
    public List<OrgUnitLink> childLinks(HierarchyId hierarchyId, OrgUnitId parentId) {
        return em.createQuery("""
                        select l from OrgUnitLinkEntity l where l.realmId = :realmId
                        and l.hierarchyId = (select :hierarchyId) and l.parentId = :parentId
                        order by l.validFrom, l.childId""", OrgUnitLinkEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", hierarchyId.value())
                .setParameter("parentId", parentId.value())
                .getResultList().stream()
                .map(JpaOrgUnitStore::toDomain)
                .toList();
    }

    @Override
    public List<OrgUnitLink> parentLinks(OrgUnitId childId) {
        return em.createQuery("""
                        select l from OrgUnitLinkEntity l where l.realmId = :realmId
                        and l.childId = :childId order by l.validFrom, l.hierarchyId""", OrgUnitLinkEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("childId", childId.value())
                .getResultList().stream()
                .map(JpaOrgUnitStore::toDomain)
                .toList();
    }

    @Override
    public long childrenHoldingFrom(OrgUnitId parentId, LocalDate date) {
        return em.createQuery("""
                        select count(distinct l.childId) from OrgUnitLinkEntity l where l.realmId = :realmId
                        and l.parentId = :parentId and (l.validTo is null or l.validTo > :date)""", Long.class)
                .setParameter("realmId", realmId.value())
                .setParameter("parentId", parentId.value())
                .setParameter("date", date)
                .getSingleResult();
    }

    static OrgUnitLink toDomain(OrgUnitLinkEntity e) {
        return new OrgUnitLink(new OrgUnitLinkId(e.id), new HierarchyId(e.hierarchyId), new OrgUnitId(e.childId),
                StoredIds.orgUnitId(e.parentId),
                new ValidPeriod(e.validFrom, e.validTo));
    }

    @Override
    public void insertLink(OrgUnitLink link) {
        OrgUnitLinkEntity entity = new OrgUnitLinkEntity();
        entity.id = link.id().value();
        entity.realmId = realmId.value();
        entity.hierarchyId = link.hierarchyId().value();
        entity.childId = link.childId().value();
        copyToEntity(link, entity);
        em.persist(entity);
        Versions.countUpOrgUnit(em, realmId, link.childId().value());
    }

    @Override
    public void updateLink(OrgUnitLink link) {
        OrgUnitLinkEntity entity = findLink(link.id().value());
        copyToEntity(link, entity);
        // A split shortens this row and then inserts the next one. The database must see the shorter row first.
        em.flush();
        Versions.countUpOrgUnit(em, realmId, entity.childId);
    }

    @Override
    public void deleteLink(OrgUnitLinkId id) {
        OrgUnitLinkEntity entity = findLink(id.value());
        em.remove(entity);
        em.flush();
        Versions.countUpOrgUnit(em, realmId, entity.childId);
    }

    @Override
    public void insertSuccession(OrgUnitSuccession succession) {
        OrgUnitSuccessionEntity entity = new OrgUnitSuccessionEntity();
        entity.id = succession.id().value();
        entity.realmId = realmId.value();
        entity.predecessorId = succession.predecessorId().value();
        entity.successorId = succession.successorId().value();
        entity.effectiveDate = succession.effectiveDate();
        em.persist(entity);
    }

    @Override
    public List<OrgUnitSuccession> successionsOf(OrgUnitId orgUnitId) {
        return em.createQuery("""
                        select s from OrgUnitSuccessionEntity s where s.realmId = :realmId
                        and (s.predecessorId = :id or s.successorId = :id)
                        order by s.effectiveDate, s.predecessorId, s.successorId""", OrgUnitSuccessionEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("id", orgUnitId.value())
                .getResultList().stream()
                .map(JpaOrgUnitStore::toDomain)
                .toList();
    }

    private OrgUnitLinkEntity findLink(String id) {
        OrgUnitLinkEntity entity = Rows.requireInRealm(em, OrgUnitLinkEntity.class, id, realmId,
                found -> found.realmId);
        return entity;
    }

    private static void copyToEntity(OrgUnitLink link, OrgUnitLinkEntity entity) {
        entity.parentId = ExtensionId.textOf(link.parentId());
        entity.validFrom = link.period().from();
        entity.validTo = link.period().to();
    }

    static OrgUnitSuccession toDomain(OrgUnitSuccessionEntity e) {
        return new OrgUnitSuccession(new OrgUnitSuccessionId(e.id), new OrgUnitId(e.predecessorId),
                new OrgUnitId(e.successorId),
                e.effectiveDate);
    }

    static OrgUnit toDomain(OrgUnitEntity e) {
        return new OrgUnit(new OrgUnitId(e.id), SourceSystem.ofStored(e.source),
                KeycloakId.ofText(e.keycloakOrganizationId, OrganizationId::new),
                e.timeZone == null ? null : ZoneId.of(e.timeZone), e.dayStart, e.version);
    }

    private List<OrgUnitVersion> withNames(List<OrgUnitVersionEntity> entities) {
        return withNames(em, realmId, entities);
    }

    /**
     * Reads the names of versions in one query, and gives each version its names.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param entities the rows of the versions
     * @return the versions in the same order
     */
    static List<OrgUnitVersion> withNames(EntityManager em, RealmId realmId, List<OrgUnitVersionEntity> entities) {
        Map<String, Localized<OrgUnitName>> names = OrgUnitNames.readByIds(em, realmId,
                entities.stream().map(e -> e.id).toList());
        return entities.stream().map(e -> toDomain(e, names.get(e.id))).toList();
    }

    private static OrgUnitVersion toDomain(OrgUnitVersionEntity e, Localized<OrgUnitName> names) {
        return new OrgUnitVersion(new OrgUnitVersionId(e.id), new OrgUnitId(e.orgUnitId),
                new ValidPeriod(e.validFrom, e.validTo), OrgUnitCode.ofStored(e.code),
                names, StoredIds.refItemId(e.unitTypeId), StoredIds.refItemId(e.workLocationId),
                StoredIds.refItemId(e.costCenterId), e.displayOrder, e.attributes);
    }
}
