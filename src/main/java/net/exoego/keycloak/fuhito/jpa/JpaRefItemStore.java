package net.exoego.keycloak.fuhito.jpa;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import com.google.errorprone.annotations.CompileTimeConstant;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.AnyRefItemCode;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefItemPeriod;
import net.exoego.keycloak.fuhito.domain.RefItemPeriodId;
import net.exoego.keycloak.fuhito.domain.RefKindCode;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * Stores the reference items of one realm in the database of Keycloak.
 */
public class JpaRefItemStore implements RefItemStore {

    // One count for every column that holds the ID of a reference item. The column of external employers has an index
    // of its own, so the realm of that count comes from the item, for the reason in Rows.ofUnit.
    private static final List<QueryText> REFERENCES = List.of(
            QueryText.ofConstant(
                    "select count(e) from OrgUnitVersionEntity e where e.unitTypeId = :id and e.realmId = :realmId"),
            QueryText.ofConstant(
                    "select count(e) from PeriodOfServiceEntity e where e.endReasonId = :id and e.realmId = :realmId"),
            QueryText.ofConstant("select count(e) from PeriodOfServiceEntity e where e.externalEmployerId = :id and ")
                    .followedBy(Rows.ofRecord("e.realmId", "RefItemEntity", "id", "id")),
            QueryText.ofConstant("select count(e) from PeriodOfServiceTermsEntity e where e.employmentTypeId = :id"
                    + " and e.realmId = :realmId"),
            QueryText.ofConstant(
                    "select count(e) from PeriodOfServiceTermsEntity e where e.gradeId = :id and e.realmId = :realmId"),
            QueryText.ofConstant("select count(e) from PeriodOfServiceTermsEntity e where e.leaveReasonId = :id"
                    + " and e.realmId = :realmId"),
            QueryText.ofConstant(
                    "select count(e) from AssignmentEntity e where e.jobTitleId = :id and e.realmId = :realmId"),
            QueryText.ofConstant(
                    "select count(e) from AssignmentEntity e where e.occupationId = :id and e.realmId = :realmId"),
            QueryText.ofConstant(
                    "select count(e) from AssignmentEntity e where e.kindId = :id and e.realmId = :realmId"),
            QueryText.ofConstant(
                    "select count(e) from AssignmentEntity e where e.workLocationId = :id and e.realmId = :realmId"),
            QueryText.ofConstant(
                    "select count(e) from AssignmentEntity e where e.costCenterId = :id and e.realmId = :realmId"),
            QueryText.ofConstant("select count(e) from OrgUnitVersionEntity e where e.workLocationId = :id"
                    + " and e.realmId = :realmId"),
            QueryText.ofConstant(
                    "select count(e) from OrgUnitVersionEntity e where e.costCenterId = :id and e.realmId = :realmId"),
            QueryText.ofConstant(
                    "select count(e) from QualificationEntity e where e.kindId = :id and e.realmId = :realmId"),
            QueryText.ofConstant(
                    "select count(e) from UnitRoleEntity e where e.roleId = :id and e.realmId = :realmId"));

    // Each item with the rows of the names of one period, one row for each language.
    private static final String ITEMS = "select r, n from RefItemEntity r join RefItemNameEntity n"
            + " on n.refItemId = r.id where r.realmId = :realmId";

    private static final String ENTITIES = "select r from RefItemEntity r where r.realmId = :realmId";

    // The names of the last period, which has no end.
    private static final String LAST_NAMES = " and n.validTo is null";

    // The names of the date. A date before the first period gets the first names.
    private static final String NAMES_ON_DATE = " and (n.validTo is null or n.validTo > :date)"
            + " and (n.validFrom is null or n.validFrom <= :date or not exists (select 1 from RefItemNameEntity o"
            + " where o.refItemId = n.refItemId and (o.validFrom is null or o.validFrom < n.validFrom)))";

    private static final String OF_KIND = " and r.kind = :kind and (r.active = true or :includeInactive = true)";
    private static final String ORDER = " order by r.displayOrder, r.code";
    private static final String COUNT = "select count(r) from RefItemEntity r where r.realmId = :realmId" + OF_KIND;

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaRefItemStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public List<RefItem> listByKind(RefKindCode kind, boolean includeInactive) {
        return toItems(ofKind(ITEMS + OF_KIND + LAST_NAMES + ORDER, Object[].class, kind, includeInactive)
                .getResultList());
    }

    // An item has a row for each language, so the page is of the items alone. Their names come next.
    @Override
    public List<RefItem> listPage(RefKindCode kind, boolean includeInactive, LocalDate date, int first, int max) {
        return withNames(em, realmId, ofKind(ENTITIES + OF_KIND + ORDER, RefItemEntity.class, kind, includeInactive)
                .setFirstResult(first)
                .setMaxResults(max)
                .getResultList(), date);
    }

    private <T> TypedQuery<T> ofKind(@CompileTimeConstant final String query, Class<T> type, RefKindCode kind,
            boolean includeInactive) {
        return em.createQuery(QueryText.ofConstant(query).toQueryString(), type)
                .setParameter("realmId", realmId.value())
                .setParameter("kind", kind.value())
                .setParameter("includeInactive", includeInactive);
    }

    @Override
    public long countByKind(RefKindCode kind, boolean includeInactive) {
        return em.createQuery(QueryText.ofConstant(COUNT).toQueryString(), Long.class)
                .setParameter("realmId", realmId.value())
                .setParameter("kind", kind.value())
                .setParameter("includeInactive", includeInactive)
                .getSingleResult();
    }

    @Override
    public Optional<RefItem> findById(RefItemId id) {
        return findById(id, null);
    }

    @Override
    public List<RefItem> findAll(Collection<RefItemId> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return toItems(onDate(QueryText.ofConstant(ITEMS + " and ").followedBy(ManyIds.isOneOf("r.id", "ids")), null)
                .setParameter("ids", ManyIds.textsOf(ids))
                .getResultList());
    }

    @Override
    public Map<RefItemId, ItemCode> codesOf(Collection<RefItemId> ids) {
        Map<RefItemId, ItemCode> codes = new HashMap<>();
        if (ids.isEmpty()) {
            return codes;
        }
        em.createQuery(QueryText.ofTemplate("""
                        select r.id, r.kind, r.code from RefItemEntity r
                        where r.realmId = :realmId and %s""", ManyIds.isOneOf("r.id", "ids")).toQueryString(),
                        Object[].class)
                .setParameter("realmId", realmId.value())
                .setParameter("ids", ManyIds.textsOf(ids))
                .getResultList()
                .forEach(row -> codes.put(new RefItemId((String) row[0]),
                new ItemCode(RefKindCode.ofStored((String) row[1]),
                        AnyRefItemCode.ofStored((String) row[2]))));
        return codes;
    }

    @Override
    public Optional<RefItem> findById(RefItemId id, LocalDate date) {
        return firstItem(onDate(QueryText.ofConstant(ITEMS + " and r.id = :id"), date)
                .setParameter("id", id.value()));
    }

    @Override
    public Optional<RefItem> findByCode(RefKindCode kind, AnyRefItemCode code) {
        return findByCode(kind, code, null);
    }

    @Override
    public Optional<RefItem> findByCode(RefKindCode kind, AnyRefItemCode code, LocalDate date) {
        return firstItem(onDate(QueryText.ofConstant(ITEMS + " and r.kind = :kind and r.code = :code"), date)
                .setParameter("kind", kind.value())
                .setParameter("code", code.value()));
    }

    // With no date, the names of the last period.
    private TypedQuery<Object[]> onDate(QueryText query, LocalDate date) {
        QueryText text = query.followedBy(date == null ? LAST_NAMES : NAMES_ON_DATE);
        TypedQuery<Object[]> typed = em.createQuery(text.toQueryString(), Object[].class)
                .setParameter("realmId", realmId.value());
        return date == null ? typed : typed.setParameter("date", date);
    }

    private static Optional<RefItem> firstItem(TypedQuery<Object[]> query) {
        return toItems(query.getResultList()).stream().findFirst();
    }

    @Override
    public List<RefItemPeriod> namesOf(RefItemId id) {
        return periodsOf(em, realmId, List.of(id.value()));
    }

    @Override
    public boolean isTypeOfAnEmployer(RefItemId id) {
        return em.createQuery("""
                        select count(e) from PeriodOfServiceEntity e, OrgUnitVersionEntity v
                        where e.realmId = :realmId and v.realmId = :realmId and v.orgUnitId = e.employerId
                        and v.unitTypeId = :id
                        and v.validFrom <= e.validFrom and (v.validTo is null or v.validTo > e.validFrom)""",
                        Long.class)
                .setParameter("realmId", realmId.value())
                .setParameter("id", id.value())
                .getSingleResult() > 0;
    }

    @Override
    public boolean isInUse(RefItemId id) {
        return REFERENCES.stream().anyMatch(reference -> em.createQuery(reference.toQueryString(), Long.class)
                .setParameter("realmId", realmId.value())
                .setParameter("id", id.value())
                .getSingleResult() > 0);
    }

    // A value is a code or a list of codes, and the operator @> of jsonb finds the code in both. The text search
    // comes first because it is cheaper, so only a row with the code somewhere in its text is read as JSON. A code
    // has no character that JSON escapes.
    @Override
    public boolean isInAttribute(RefItem item, AttributeDefinition definition) {
        boolean ofItems = definition.target() == AttributeDefinition.Target.REF_ITEM;
        TypedQuery<String> query = em.createQuery(QueryText.ofTemplate("""
                        select e.id from %s e where e.realmId = :realmId%s and cast(sql('case when ? like ? \
                        then (cast(? as jsonb) -> cast(? as text)) @> to_jsonb(cast(? as text)) else false end', \
                        e.attributes, :pattern, e.attributes, :name, :code) as boolean)""",
                                holderOf(definition.target()),
                                QueryText.ofConstant(ofItems ? " and e.id <> :id" : "")).toQueryString(), String.class)
                .setParameter("realmId", realmId.value())
                .setParameter("pattern", "%\"" + item.code().value() + "\"%")
                .setParameter("name", definition.name())
                .setParameter("code", item.code().value());
        if (ofItems) {
            query.setParameter("id", item.id().value());
        }
        return !query.setMaxResults(1).getResultList().isEmpty();
    }

    private static QueryText holderOf(AttributeDefinition.Target target) {
        return QueryText.entityName(switch (target) {
            case ORG_UNIT -> OrgUnitVersionEntity.class;
            case PERSON -> PersonEntity.class;
            case PERIOD_OF_SERVICE_TERMS -> PeriodOfServiceTermsEntity.class;
            case ASSIGNMENT -> AssignmentEntity.class;
            case QUALIFICATION -> QualificationEntity.class;
            case REF_ITEM -> RefItemEntity.class;
        });
    }

    @Override
    public void insertNew(RefItem item, List<RefItemPeriod> names) {
        RefItemEntity entity = new RefItemEntity();
        entity.id = item.id().value();
        entity.realmId = realmId.value();
        entity.kind = item.kind().value();
        entity.code = item.code().value();
        entity.version = item.version();
        entity.counted = true;
        copyChangeable(item, entity);
        em.persist(entity);
        // Other rows refer to this one. Hibernate groups inserts by entity type, so this row goes to the
        // database now, before a row that needs it.
        em.flush();
        names.forEach(this::insertRows);
    }

    @Override
    public void updateExisting(RefItem item) {
        RefItemEntity entity = findEntity(item.id().value()).orElseThrow();
        copyChangeable(item, entity);
        entity.countUp();
    }

    @Override
    public void insertNames(RefItemPeriod names) {
        Versions.countUpRefItem(em, realmId, names.refItemId().value());
        insertRows(names);
    }

    @Override
    public void updateNames(RefItemPeriod names) {
        Versions.countUpRefItem(em, realmId, names.refItemId().value());
        em.createQuery("""
                        select n from RefItemNameEntity n where n.realmId = :realmId and n.refItemId = :refItemId
                        and n.periodId = :periodId""", RefItemNameEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("refItemId", names.refItemId().value())
                .setParameter("periodId", names.id().value())
                .getResultList()
                .forEach(em::remove);
        // A new row can have the key of an old one, and only one row of a period is primary.
        em.flush();
        insertRows(names);
        // A split shortens this period and then inserts the next one. The database must see the shorter one
        // first.
        em.flush();
    }

    private void insertRows(RefItemPeriod period) {
        period.names().byLanguage().forEach((language, name) -> {
            RefItemNameEntity row = new RefItemNameEntity();
            row.periodId = period.id().value();
            row.language = language.toLanguageTag();
            row.realmId = realmId.value();
            row.refItemId = period.refItemId().value();
            row.validFrom = period.validFrom();
            row.validTo = period.validTo();
            row.primary = language.equals(period.names().primaryLanguage());
            row.name = name.name();
            em.persist(row);
        });
    }

    @Override
    public void deleteById(RefItemId id) {
        findEntity(id.value()).ifPresent(entity -> {
            em.createQuery("delete from RefItemNameEntity n where n.realmId = :realmId and n.refItemId = :id")
                    .setParameter("realmId", realmId.value())
                    .setParameter("id", id.value())
                    .executeUpdate();
            ExternalIds.deleteOf(em, realmId, "REF_ITEM", id.value());
            em.remove(entity);
        });
    }

    // The realm filter keeps one realm from reaching the rows of another by ID.
    private Optional<RefItemEntity> findEntity(String id) {
        RefItemEntity entity = Rows.findByKey(em, RefItemEntity.class, id);
        return entity != null && entity.realmId.equals(realmId.value()) ? Optional.of(entity) : Optional.empty();
    }

    private static void copyChangeable(RefItem item, RefItemEntity entity) {
        entity.displayOrder = item.displayOrder();
        entity.attributes = item.attributes();
        entity.active = item.active();
        entity.actingHead = item.actingHead();
        entity.unitCategory = item.unitCategory() == null ? null : item.unitCategory().name();
    }

    /**
     * Gives items the names of a date. It reads the names of all of them in one query.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param items the items, in the order to return them
     * @param date the date of the names, or null for the names of the last period
     * @return the items with their names
     */
    static List<RefItem> withNames(EntityManager em, RealmId realmId, List<RefItemEntity> items, LocalDate date) {
        if (items.isEmpty()) {
            return List.of();
        }
        TypedQuery<RefItemNameEntity> query = nameRowsQuery(em, realmId, items.stream().map(item -> item.id).toList(),
                date == null ? LAST_NAMES : NAMES_ON_DATE);
        if (date != null) {
            query.setParameter("date", date);
        }
        return withPeriods(items, toPeriods(query.getResultList()));
    }

    private static List<RefItem> toItems(List<Object[]> rows) {
        Map<String, RefItemEntity> items = new LinkedHashMap<>();
        List<RefItemNameEntity> names = new ArrayList<>();
        for (Object[] row : rows) {
            RefItemEntity item = (RefItemEntity) row[0];
            items.putIfAbsent(item.id, item);
            names.add((RefItemNameEntity) row[1]);
        }
        return withPeriods(items.values(), toPeriods(names));
    }

    private static List<RefItem> withPeriods(Collection<RefItemEntity> items, List<RefItemPeriod> periods) {
        Map<RefItemId, RefItemPeriod> byItem = new HashMap<>();
        periods.forEach(period -> byItem.put(period.refItemId(), period));
        return items.stream()
                .map(e -> new RefItem(new RefItemId(e.id), RefKindCode.ofStored(e.kind),
                AnyRefItemCode.ofStored(e.code), null, e.displayOrder,
                e.attributes, e.active, e.actingHead,
                Checks.optionalEnum("unitCategory", UnitCategory.class, e.unitCategory, null), e.version, null, null)
                        .withNames(byItem.get(new RefItemId(e.id))))
                .toList();
    }

    /**
     * Reads every period of the names of some items in one query.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param refItemIds the IDs of the items
     * @return the periods, oldest first
     */
    static List<RefItemPeriod> periodsOf(EntityManager em, RealmId realmId, Collection<String> refItemIds) {
        return toPeriods(nameRowsQuery(em, realmId, refItemIds, "").getResultList());
    }

    private static TypedQuery<RefItemNameEntity> nameRowsQuery(EntityManager em, RealmId realmId,
            Collection<String> refItemIds, @CompileTimeConstant final String filter) {
        QueryText text = QueryText.ofTemplate("""
                select n from RefItemNameEntity n where n.realmId = :realmId and %s%s""",
                ManyIds.isOneOf("n.refItemId", "ids"), QueryText.ofConstant(filter));
        return em.createQuery(text.toQueryString(), RefItemNameEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("ids", ManyIds.arrayOf(refItemIds));
    }

    // The rows of one period share its ID. A database puts a missing date first or last by its own rule.
    private static List<RefItemPeriod> toPeriods(List<RefItemNameEntity> rows) {
        Map<String, Map<Locale, RefItemName>> names = new LinkedHashMap<>();
        Map<String, RefItemNameEntity> primary = new HashMap<>();
        for (RefItemNameEntity row : rows) {
            names.computeIfAbsent(row.periodId, id -> new HashMap<>())
                    .put(LanguageTags.ofStored(row.language), new RefItemName(row.name));
            if (row.primary) {
                primary.put(row.periodId, row);
            }
        }
        return names.entrySet().stream()
                .map(period -> {
                    RefItemNameEntity row = primary.get(period.getKey());
                    return new RefItemPeriod(new RefItemPeriodId(row.periodId), new RefItemId(row.refItemId),
                            row.validFrom, row.validTo, new Localized<>(LanguageTags.ofStored(row.language),
                            period.getValue()));
                })
                .sorted(Comparator.comparing(RefItemPeriod::validFrom,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
    }
}
