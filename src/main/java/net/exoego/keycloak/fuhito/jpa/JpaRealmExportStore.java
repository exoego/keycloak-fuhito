package net.exoego.keycloak.fuhito.jpa;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.persistence.Column;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Selection;
import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTerms;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccession;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonNamePeriod;
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.RealmKind;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemPeriod;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.RealmExportStore;

/**
 * Reads every stored row of one realm page by page from the database of Keycloak, for an export.
 */
public class JpaRealmExportStore implements RealmExportStore {

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaRealmExportStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    // The criteria API names the entity by its class, so no query text is put together. Only pages compare
    // REALM_ID || '', here and in Rows.ofPage, so only they take the index of the export of each table, for the reason
    // at IDX_FUHITO_REF_KIND_EXPORT in changelog.xml.
    private <E, R> List<R> pageRows(Class<E> entity, Class<R> result,
            BiFunction<CriteriaBuilder, Root<E>, Selection<R>> select, String afterId, int max) {
        CriteriaBuilder builder = em.getCriteriaBuilder();
        // sloplint-allow(custom/query-text-source): a criteria query has no text
        CriteriaQuery<R> query = builder.createQuery(result);
        Root<E> row = query.from(entity);
        query.select(select.apply(builder, row));
        query.where(builder.equal(builder.concat(row.get("realmId"), builder.literal("")), realmId.value()),
                builder.greaterThan(row.get("id"), afterId == null ? "" : afterId));
        query.orderBy(builder.asc(row.get("id")));
        // sloplint-allow(custom/query-text-source): a criteria query has no text
        return em.createQuery(query).setMaxResults(max).getResultList();
    }

    private <E, T> Page<T> pageOf(Class<E> entity, Function<E, T> toDomain) {
        return (afterId, max) -> pageRows(entity, entity, (builder, row) -> row, afterId, max).stream()
                .map(toDomain)
                .toList();
    }

    // Only the user of the person comes with each row. Loading the persons was slower, as #885 measured.
    private <E, T> Page<T> pageWithUser(Class<E> entity, String person, BiFunction<E, UserId, T> toDomain) {
        return (afterId, max) -> pageRows(entity, Object[].class,
                (builder, row) -> builder.array(row, row.join(person).get("userId")), afterId, max).stream()
                .map(row -> toDomain.apply(entity.cast(row[0]), StoredIds.userId((String) row[1])))
                .toList();
    }

    @Override
    public Page<RealmKind> refKinds() {
        Page<RealmKindEntity> rows = pageOf(RealmKindEntity.class, Function.identity());
        return (afterId, max) -> JpaRealmKindStore.withNames(em, realmId, rows.readPage(afterId, max));
    }

    @Override
    public Page<RefItem> refItems() {
        Page<RefItemEntity> rows = pageOf(RefItemEntity.class, Function.identity());
        return (afterId, max) -> JpaRefItemStore.withNames(em, realmId, rows.readPage(afterId, max), null);
    }

    @Override
    public List<RefItemPeriod> namesOf(Collection<RefItemId> refItemIds) {
        return JpaRefItemStore.periodsOf(em, realmId, refItemIds.stream().map(RefItemId::value).toList());
    }

    @Override
    public Page<AttributeDefinition> attributeDefinitions() {
        return pageOf(AttributeDefinitionEntity.class, JpaAttributeDefinitionStore::toDomain);
    }

    @Override
    public Page<Hierarchy> otherHierarchies() {
        return pageOf(HierarchyEntity.class, JpaHierarchyStore::toDomain);
    }

    @Override
    public Page<OrgUnit> orgUnits() {
        return pageOf(OrgUnitEntity.class, JpaOrgUnitStore::toDomain);
    }

    // The versions are found by their units alone, for the reason in Rows.inRealm.
    @Override
    public List<OrgUnitVersion> versionsOf(Collection<OrgUnitId> orgUnitIds) {
        return JpaOrgUnitStore.withNames(em, realmId, em.createQuery(QueryText.ofTemplate("""
                        select v from OrgUnitVersionEntity v where %s
                        order by v.orgUnitId, v.validFrom""",
                                ManyIds.isOneOf("v.orgUnitId", "ids")).toQueryString(),
                        OrgUnitVersionEntity.class)
                .setParameter("ids", ManyIds.textsOf(orgUnitIds))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, v -> v.realmId))
                .toList());
    }

    @Override
    public List<OrgUnitLink> parentLinksOf(Collection<OrgUnitId> orgUnitIds) {
        return em.createQuery(QueryText.ofTemplate("""
                        select l from OrgUnitLinkEntity l where l.realmId = :realmId and %s
                        order by l.childId, l.hierarchyId, l.validFrom""",
                                ManyIds.isOneOf("l.childId", "ids")).toQueryString(), OrgUnitLinkEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("ids", ManyIds.textsOf(orgUnitIds))
                .getResultList().stream()
                .map(JpaOrgUnitStore::toDomain)
                .toList();
    }

    @Override
    public List<OrgUnitSuccession> successionsOf(Collection<OrgUnitId> orgUnitIds) {
        return em.createQuery(QueryText.ofTemplate("""
                        select s from OrgUnitSuccessionEntity s where s.realmId = :realmId and %s
                        order by s.predecessorId, s.successorId""",
                                ManyIds.isOneOf("s.predecessorId", "ids")).toQueryString(),
                        OrgUnitSuccessionEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("ids", ManyIds.textsOf(orgUnitIds))
                .getResultList().stream()
                .map(JpaOrgUnitStore::toDomain)
                .toList();
    }

    @Override
    public Page<Person> allPeople() {
        return pageOf(PersonEntity.class, JpaPersonStore::withNoNames);
    }

    @Override
    public List<PersonNamePeriod> namesOfPeople(Collection<PersonId> personIds) {
        return PersonNames.periodsOf(em, realmId, personIds);
    }

    @Override
    public Map<PersonId, Instant> maskedAt(Collection<PersonId> personIds) {
        Map<PersonId, Instant> result = new HashMap<>();
        em.createQuery(QueryText.ofTemplate("""
                        select m from PersonMaskEntity m where m.realmId = :realmId and %s""",
                                ManyIds.isOneOf("m.personId", "ids")).toQueryString(), PersonMaskEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("ids", ManyIds.textsOf(personIds))
                .getResultList().stream()
                .forEach(mask -> result.put(new PersonId(mask.personId), mask.maskedAt));
        return result;
    }

    @Override
    public Page<PeriodOfService> periodsOfService() {
        return pageWithUser(PeriodOfServiceEntity.class, "person", JpaPeriodOfServiceStore::toDomain);
    }

    @Override
    public List<PeriodOfServiceTerms> termsOf(Collection<PeriodOfServiceId> periodOfServiceIds) {
        return new JpaPeriodOfServiceStore(em, realmId).termsOf(periodOfServiceIds);
    }

    // An assignment has one row of its version as long as it has rows. The page takes the index of the export of
    // that table, for the reason in page.
    @Override
    public Page<String> assignmentIds() {
        return (afterId, max) -> em.createQuery("""
                        select v.id from AssignmentVersionEntity v where (v.realmId || '') = :realmId
                        and v.id > :after order by v.id""", String.class)
                .setParameter("realmId", realmId.value())
                .setParameter("after", afterId == null ? "" : afterId)
                .setMaxResults(max)
                .getResultList();
    }

    // The rows are found by their assignments alone, for the reason in Rows.inRealm.
    @Override
    public List<Assignment> rowsOf(Collection<AssignmentId> assignmentIds) {
        return AssignmentReads.ofRows(em, em.createQuery(QueryText.ofTemplate("""
                        select a from AssignmentEntity a where %s
                        order by a.assignmentId, a.validFrom""",
                                ManyIds.isOneOf("a.assignmentId", "ids")).toQueryString(),
                        AssignmentEntity.class)
                .setParameter("ids", ManyIds.textsOf(assignmentIds))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, a -> a.realmId))
                .toList());
    }

    @Override
    public Page<ReportingLine> reportingLines() {
        return pageWithUser(ReportingLineEntity.class, "manager", JpaReportingLineStore::toDomain);
    }

    @Override
    public Page<UnitRole> unitRoles() {
        return pageOf(UnitRoleEntity.class,
                e -> new UnitRole(new UnitRoleId(e.id), new PeriodOfServiceId(e.periodOfServiceId), null, null,
                new OrgUnitId(e.orgUnitId), StoredIds.refItemId(e.roleId), e.includesDescendants,
                new ValidPeriod(e.validFrom, e.validTo), e.version));
    }

    @Override
    public Page<Qualification> allQualifications() {
        return pageWithUser(QualificationEntity.class, "person", JpaQualificationStore::toDomain);
    }

    @Override
    public Page<ExternalIdRow> externalIds() {
        return pageOf(ExternalIdEntity.class, JpaExternalIdStore::toDomain);
    }

    @Override
    public Page<ChangeOrder> changeOrders() {
        return pageOf(ChangeOrderEntity.class, JpaChangeOrderStore::toDomain);
    }

    // The last runs of the jobs are not data, and an export has none of them. A job can run in a new realm before
    // the restore.
    private static final Set<Class<?>> NOT_DATA = Set.of(HierarchyEntity.class, JobRunEntity.class);

    // The table of each list of an export.
    private static final Map<String, Class<?>> TABLES = Map.ofEntries(
            Map.entry("ref-kinds", RealmKindEntity.class),
            Map.entry("ref-items", RefItemEntity.class),
            Map.entry("ref-item-names", RefItemNameEntity.class),
            Map.entry("attribute-definitions", AttributeDefinitionEntity.class),
            Map.entry("hierarchies", HierarchyEntity.class),
            Map.entry("org-units", OrgUnitEntity.class),
            Map.entry("org-unit-versions", OrgUnitVersionEntity.class),
            Map.entry("org-unit-parents", OrgUnitLinkEntity.class),
            Map.entry("org-unit-successions", OrgUnitSuccessionEntity.class),
            Map.entry("people", PersonEntity.class),
            Map.entry("person-names", PersonNameEntity.class),
            Map.entry("periods-of-service", PeriodOfServiceEntity.class),
            Map.entry("period-of-service-terms", PeriodOfServiceTermsEntity.class),
            Map.entry("assignments", AssignmentEntity.class),
            Map.entry("reporting-lines", ReportingLineEntity.class),
            Map.entry("unit-roles", UnitRoleEntity.class),
            Map.entry("qualifications", QualificationEntity.class),
            Map.entry("external-ids", ExternalIdEntity.class),
            Map.entry("change-orders", ChangeOrderEntity.class),
            Map.entry("erasures", ErasureEntity.class));

    // The fields of an export whose field in the entity has another name. The rows of the names of one period share
    // the ID of the period.
    private static final Map<String, Map<String, String>> RENAMED = Map.of(
            "ref-item-names", Map.of("id", "periodId"),
            "person-names", Map.of("id", "periodId"),
            "assignments", Map.of("rowId", "id"),
            "external-ids", Map.of("resourceType", "kind"));

    // A CLOB takes a text of any length, but @Column gives it the default length.
    private static final Set<String> CLOBS = Set.of("note");

    private static final Map<String, Map<String, Integer>> LENGTHS = TABLES.keySet().stream()
            .collect(Collectors.toUnmodifiableMap(Function.identity(), JpaRealmExportStore::lengthsOf));

    private static Map<String, Integer> lengthsOf(String list) {
        Map<String, Integer> lengths = columnLengths(TABLES.get(list));
        RENAMED.getOrDefault(list, Map.of()).forEach((exported, stored) -> lengths.put(exported,
                lengths.remove(stored)));
        // A period of service has the staff number of its employment.
        if (TABLES.get(list) == PeriodOfServiceEntity.class) {
            lengths.put("staffNumber", columnLengths(EmploymentEntity.class).get("staffNumber"));
        }
        return Map.copyOf(lengths);
    }

    private static Map<String, Integer> columnLengths(Class<?> entity) {
        Map<String, Integer> lengths = new HashMap<>();
        for (Field field : entity.getDeclaredFields()) {
            Column column = field.getAnnotation(Column.class);
            if (column != null && field.getType() == String.class && !CLOBS.contains(field.getName())) {
                lengths.put(field.getName(), column.length());
            }
        }
        return lengths;
    }

    @Override
    public Map<String, Integer> fieldLengths(String list) {
        return LENGTHS.get(list);
    }

    @Override
    public boolean anyTaken(String list, String field, Collection<String> ids) {
        Class<?> table = TABLES.get(list);
        if (table == null || ids.isEmpty()) {
            return false;
        }
        QueryText id = QueryText.ofConstant("x.").followedBy(QueryText.fieldName(
                declaredField(table, RENAMED.getOrDefault(list, Map.of()).getOrDefault(field, field))));
        return !em.createQuery(QueryText.ofTemplate("select %s from %s x where %s",
                id, QueryText.entityName(table), ManyIds.isOneOf(id, "ids")).toQueryString(), String.class)
                .setParameter("ids", ManyIds.arrayOf(ids))
                .setMaxResults(1)
                .getResultList().isEmpty();
    }

    private static Field declaredField(Class<?> entity, String name) {
        return Arrays.stream(entity.getDeclaredFields())
                .filter(field -> field.getName().equals(name))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "No field " + name + " in " + entity.getSimpleName()));
    }

    @Override
    public boolean isEmpty() {
        for (Class<?> entity : RealmData.ENTITIES) {
            if (!NOT_DATA.contains(entity) && countRows(entity) > 0) {
                return false;
            }
        }
        return em.createQuery("""
                        select count(h) from HierarchyEntity h where h.realmId = :realmId and h.code <> :code""",
                        Long.class)
                .setParameter("realmId", realmId.value())
                .setParameter("code", HierarchyCode.DEFAULT.value())
                .getSingleResult() == 0;
    }

    private <E> long countRows(Class<E> entity) {
        CriteriaBuilder builder = em.getCriteriaBuilder();
        CriteriaQuery<Long> query = builder.createQuery(Long.class);
        Root<E> row = query.from(entity);
        query.select(builder.count(row)).where(builder.equal(row.get("realmId"), realmId.value()));
        // sloplint-allow(custom/query-text-source): a criteria query has no text
        return em.createQuery(query).getSingleResult();
    }

    @Override
    public List<OrganizationId> linkedOrganizations() {
        return em.createQuery("""
                        select u.keycloakOrganizationId from OrgUnitEntity u
                        where u.realmId = :realmId and u.keycloakOrganizationId is not null""", String.class)
                .setParameter("realmId", realmId.value())
                .getResultList().stream().map(OrganizationId::new).toList();
    }

    @Override
    public void deleteData() {
        RealmData.deleteForRestore(em, realmId);
    }

    // The unique key of the realm and the person gives the page in its order, also while the statistics are old.
    @Override
    public Page<Erasure> recordedErasures() {
        return (afterId, max) -> em.createQuery("""
                        select e from ErasureEntity e where e.realmId = :realmId and e.personId > :after
                        order by e.personId""", ErasureEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("after", afterId == null ? "" : afterId)
                .setMaxResults(max)
                .getResultList().stream()
                .map(e -> new Erasure(new PersonId(e.personId), e.erasedAt))
                .toList();
    }

    @Override
    public void restoreErasure(Erasure erasure) {
        RealmData.recordErasure(em, realmId, erasure.personId(), erasure.erasedAt());
    }

    @Override
    public void eraseAgain() {
        em.flush();
        em.createQuery("""
                        select e.personId from ErasureEntity e where e.realmId = :realmId
                        and e.personId in (select p.id from PersonEntity p where p.realmId = :realmId)""",
                        String.class)
                .setParameter("realmId", realmId.value())
                .getResultList()
                .forEach(personId -> RealmData.deletePerson(em, realmId, new PersonId(personId)));
    }

    @Override
    public void restoreMask(PersonId personId, Instant maskedAt) {
        PersonMaskEntity mark = new PersonMaskEntity();
        mark.id = UUID.randomUUID().toString();
        mark.realmId = realmId.value();
        mark.personId = personId.value();
        mark.maskedAt = maskedAt;
        em.persist(mark);
    }
}
