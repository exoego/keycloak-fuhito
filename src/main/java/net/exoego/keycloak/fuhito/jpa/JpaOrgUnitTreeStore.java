package net.exoego.keycloak.fuhito.jpa;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.PlacedOrgUnit;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.UnitCategories;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import net.exoego.keycloak.fuhito.domain.UnitDefaults;
import net.exoego.keycloak.fuhito.store.OrgUnitTreeStore;

/**
 * Reads the tree of the org units of one realm from the database of Keycloak.
 */
final class JpaOrgUnitTreeStore implements OrgUnitTreeStore {

    // A sub-select finds the hierarchy by its key, as in Rows.ofUnit. While the statistics did not know a new
    // hierarchy, its value made its links look like one row, and PostgreSQL read them all for each version.
    private static final String NO_PARENT = """
            not exists (select 1 from OrgUnitLinkEntity l where l.realmId = :realmId
            and l.hierarchyId = (select h.id from HierarchyEntity h where h.id = :hierarchyId)
            and l.childId = v.orgUnitId and l.%s)""".formatted(TreeQuery.onDate("l"));

    // A hierarchy other than the default one has only the units that are linked in it.
    private static final String LINKED_ROOT = NO_PARENT + """
             and exists (select 1 from OrgUnitLinkEntity c where c.realmId = :realmId
            and c.hierarchyId = :hierarchyId and c.parentId = v.orgUnitId and c.%s)""".formatted(TreeQuery.onDate("c"));

    // A rollup unit is not in the default hierarchy.
    private static final String DEFAULT_ROOT = NO_PARENT
            + categoryCondition(UnitCategories.allExcept(UnitCategory.ROLLUP_UNIT));

    // The versions are found by their units alone, for the reason in Rows.inRealm.
    private static final String PLACED = """
            select u, v, (select l.parentId from OrgUnitLinkEntity l where l.realmId = :realmId
                and l.hierarchyId = :hierarchyId and l.childId = v.orgUnitId and l.%s)
            from OrgUnitVersionEntity v join OrgUnitEntity u on u.id = v.orgUnitId
            where %s and v.%s""".formatted(TreeQuery.onDate("l"),
            ManyIds.isOneOf("v.orgUnitId", "ids"), TreeQuery.onDate("v"));

    // The walks up look up each step with TreeQuery.parentOf. The last row of a walk has no unit. The first units
    // are found without the realm, for the reason in Rows.inRealm, so a walk checks the realm of its rows.
    private static final String ANCESTORS = """
            with Above as (
                select v.orgUnitId as unitId, v.orgUnitId as ancestorId, v.realmId as realmId
                from OrgUnitVersionEntity v
                where %2$s and v.%1$s
                union all
                select a.unitId as unitId, %3$s as ancestorId, a.realmId as realmId
                from Above a where a.ancestorId is not null
            ) cycle ancestorId set looped
            select a.unitId, a.ancestorId from Above a
            where a.realmId = :realmId and a.ancestorId is not null and a.looped = false"""
            .formatted(TreeQuery.onDate("v"), ManyIds.isOneOf("v.orgUnitId", "ids"),
                    TreeQuery.parentOf("a.ancestorId", "hierarchyId"));

    // Each unit reads its own version and the versions above it, nearest first. Each step looks up the version of
    // one unit in the select, for the same reason as the parent.
    private static final String DEFAULTS = """
            with Above as (
                select v.orgUnitId as unitId, v.orgUnitId as ancestorId, 0 as depth, v.realmId as realmId
                from OrgUnitVersionEntity v
                where %2$s and v.%3$s
                union all
                select a.unitId as unitId, %4$s as ancestorId, a.depth + 1 as depth, a.realmId as realmId
                from Above a where a.ancestorId is not null
            ) cycle ancestorId set looped
            select a.unitId,
                (select w.workLocationId from OrgUnitVersionEntity w where w.orgUnitId = a.ancestorId and w.%1$s),
                (select w.costCenterId from OrgUnitVersionEntity w where w.orgUnitId = a.ancestorId and w.%1$s)
            from Above a where a.realmId = :realmId and a.ancestorId is not null and a.looped = false
            order by a.unitId, a.depth""".formatted(TreeQuery.onDate("w"), ManyIds.isOneOf("v.orgUnitId", "ids"),
            TreeQuery.onDate("v"), TreeQuery.parentOf("a.ancestorId", "hierarchyId"));

    // The first units are found without the realm, for the reason in Rows.inRealm, so the walk checks the realm of
    // its rows.
    private static final String LEGAL_ENTITIES = "with " + TreeQuery.legalEntities("""
            from OrgUnitVersionEntity v where %s and v.%s""".formatted(ManyIds.isOneOf("v.orgUnitId", "ids"),
            TreeQuery.onDate("v")), "hierarchyId") + """
            select e.unitId, e.entityId from LegalEntities e where e.realmId = :realmId and e.entityId is not null""";

    // A path ends below a parent with no version on the date.
    private static final String PATHS = """
            with Above as (
                select v.orgUnitId as startId, v.orgUnitId as id, 0 as depth, v.realmId as realmId
                from OrgUnitVersionEntity v
                where %2$s and v.%1$s
                union all
                select a.startId as startId, %3$s as id, a.depth + 1 as depth, a.realmId as realmId
                from Above a where a.id is not null
            ) cycle id set looped
            select u, v, %4$s, a.startId
            from Above a
            join OrgUnitVersionEntity v on v.orgUnitId = a.id and v.%1$s
            join OrgUnitEntity u on u.id = a.id
            where a.realmId = :realmId and a.id is not null and a.looped = false
            order by a.startId, a.depth desc""".formatted(TreeQuery.onDate("v"), ManyIds.isOneOf("v.orgUnitId", "ids"),
            TreeQuery.livingParentOf("a.id", "hierarchyId"), TreeQuery.parentOf("v.orgUnitId", "hierarchyId"));

    private static final String LINE = """
            with Above as (
                select u.id as id, 0 as depth, u.realmId as realmId
                from OrgUnitEntity u
                where u.id = :id
                union all
                select %s as id, a.depth + 1 as depth, a.realmId as realmId
                from Above a where a.id is not null
            ) cycle id set looped
            select a.id from Above a where a.realmId = :realmId and a.id is not null and a.looped = false
            order by a.depth"""
            .formatted(TreeQuery.parentOf("a.id", "hierarchyId"));

    private static final String LINES = """
            with Above as (
                select u.id as startId, u.id as id, 0 as depth, u.realmId as realmId
                from OrgUnitEntity u
                where %s
                union all
                select a.startId as startId, %s as id, a.depth + 1 as depth, a.realmId as realmId
                from Above a where a.id is not null
            ) cycle id set looped
            select a.startId, a.id from Above a where a.realmId = :realmId and a.id is not null and a.looped = false
            order by a.startId, a.depth""".formatted(ManyIds.isOneOf("u.id", "ids"),
            TreeQuery.parentOf("a.id", "hierarchyId"));

    // The condition that keeps the categories, for the version v. A unit with no unit type is an ordinary one, so a
    // search that keeps those leaves the other marks out. A mark is a field name in the code, never a value of a
    // request.
    private static String categoryCondition(UnitCategories categories) {
        if (categories == null) {
            return "";
        }
        boolean ordinary = categories.kept().contains(UnitCategory.ORDINARY_UNIT);
        String marks = Arrays.stream(UnitCategory.values())
                .flatMap(category -> markOf(category)
                        .filter(mark -> categories.kept().contains(category) != ordinary)
                        .stream())
                .map(mark -> "g." + mark + " = true")
                .collect(Collectors.joining(" or "));
        return marks.isEmpty() ? "" : (ordinary ? " and not" : " and")
                + " exists (select 1 from RefItemEntity g where g.id = v.unitTypeId and (" + marks + "))";
    }

    private static Optional<String> markOf(UnitCategory category) {
        return switch (category) {
            case ORDINARY_UNIT -> Optional.empty();
            case LEGAL_ENTITY -> Optional.of("legalEntity");
            case LATERAL_UNIT -> Optional.of("lateralUnit");
            case ROLLUP_UNIT -> Optional.of("rollupUnit");
        };
    }

    private static boolean keepsLegalEntitiesOnly(OrgUnitFilter search) {
        return ONLY_LEGAL_ENTITIES.equals(search.categories());
    }

    // While the statistics did not know a new hierarchy, it looked like it had no links, and PostgreSQL read every link
    // of it with UK_FUHITO_ORG_UNIT_LINK_FROM instead of the index of the parent. So a sub-select gives the hierarchy,
    // which PostgreSQL does not know when it plans. The links are of the realm of the parent, so the versions of the
    // children are found by their units alone.
    private static final String CHILDREN = """
             from OrgUnitLinkEntity l join OrgUnitVersionEntity v on v.orgUnitId = l.childId and v.%s
            join OrgUnitEntity u on u.id = v.orgUnitId%%s
            where l.parentId = :parentId
            and l.hierarchyId = (select h.id from HierarchyEntity h where h.id = :hierarchyId)
            and l.%s and %s%%s""".formatted(TreeQuery.onDate("v"), TreeQuery.onDate("l"),
            Rows.ofUnit("l.realmId", "parentId"));

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the reads.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    JpaOrgUnitTreeStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public List<PlacedOrgUnit> treeOn(HierarchyId hierarchyId, OrgUnitId rootId, UnitCategories categories,
            LocalDate date, int first, int max) {
        return toPlacedUnits(treeQuery(hierarchyId, rootId, categories, date, false, Object[].class)
                .setFirstResult(first)
                .setMaxResults(max)
                .getResultList(), row -> StoredIds.orgUnitId((String) row[2]));
    }

    @Override
    public long countTreeOn(HierarchyId hierarchyId, OrgUnitId rootId, UnitCategories categories, LocalDate date) {
        return treeQuery(hierarchyId, rootId, categories, date, true, Long.class).getSingleResult();
    }

    private <T> TypedQuery<T> treeQuery(HierarchyId hierarchyId, OrgUnitId rootId, UnitCategories categories,
            LocalDate date, boolean count, Class<T> type) {
        return em.createQuery(TreeQuery.SUBTREE + (count ? "select count(v)" : "select u, v, t.parentId") + """
                         from Tree t
                        join OrgUnitEntity u on u.id = t.id
                        join OrgUnitVersionEntity v on v.id = t.versionId
                        where t.looped = false""" + categoryCondition(categories)
                        + (count ? "" : " order by t.position"), type)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", hierarchyId.value())
                .setParameter("date", date)
                .setParameter("rootId", rootId.value());
    }

    // The order of siblings, by the primary names p of the versions v.
    private static final String SIBLING_ORDER = " order by v.displayOrder, p.phoneticName nulls last, p.name,"
            + " v.orgUnitId";

    // The units after the unit of the cursor, in the order of siblings. A unit with no phonetic name comes after
    // the ones that have it, so the cursor of such a unit needs a text of its own.
    private static final String AFTER = """
             and (v.displayOrder > :afterOrder or v.displayOrder = :afterOrder and (p.phoneticName > :afterPhonetic
            or p.phoneticName is null or p.phoneticName = :afterPhonetic and (p.name > :afterName
            or p.name = :afterName and v.orgUnitId > :afterId)))""";

    private static final String AFTER_NO_PHONETIC = """
             and (v.displayOrder > :afterOrder or v.displayOrder = :afterOrder and p.phoneticName is null
            and (p.name > :afterName or p.name = :afterName and v.orgUnitId > :afterId))""";

    private static final UnitCategories ONLY_LEGAL_ENTITIES = UnitCategories.keepOnly(UnitCategory.LEGAL_ENTITY);

    // The unit types are of the realm, so the versions are found by them alone. With the realm of the versions,
    // PostgreSQL took the index of the realm while the statistics did not know a new realm. With a join to the types,
    // it read every version before the join. So the query takes the IDs of the types as values.
    private static final String OF_LEGAL_ENTITY_TYPE = ManyIds.isOneOf("v.unitTypeId", "legalEntityTypes");

    // Each piece is a fixed text. The values of the search go in as parameters.
    private static String searchText(OrgUnitFilter search, OrgUnitVersion after, boolean count) {
        boolean legalEntities = keepsLegalEntitiesOnly(search);
        StringBuilder text = new StringBuilder(count ? "select count(v)" : """
                select u, v, (select l.parentId from OrgUnitLinkEntity l where l.realmId = :realmId
                    and l.hierarchyId = :hierarchyId and l.childId = v.orgUnitId and l.%s)""".formatted(
                TreeQuery.onDate("l")));
        text.append(" from OrgUnitVersionEntity v join OrgUnitEntity u on u.id = v.orgUnitId")
                .append(count ? "" : OrgUnitNames.JOIN_PRIMARY)
                .append(" where ").append(legalEntities ? OF_LEGAL_ENTITY_TYPE : "v.realmId = :realmId")
                .append(" and v.").append(TreeQuery.onDate("v"));
        if (search.text() != null) {
            text.append("""
                     and exists (select 1 from OrgUnitVersionNameEntity n where n.versionId = v.id
                    and (lower(n.name) like :text escape '!' or lower(n.shortName) like :text escape '!'
                    or lower(n.phoneticName) like :text escape '!'))""");
        }
        if (search.code() != null) {
            text.append(" and v.code = :code");
        }
        if (search.unitTypeId() != null) {
            text.append(" and v.unitTypeId = :unitTypeId");
        }
        if (!legalEntities) {
            text.append(categoryCondition(search.categories()));
        }
        if (search.roots() != null) {
            text.append(" and ").append(search.roots() == Roots.LINKED ? LINKED_ROOT : DEFAULT_ROOT);
        }
        if (after != null) {
            text.append(after.names().primaryValue().phoneticName() == null ? AFTER_NO_PHONETIC : AFTER);
        }
        if (!count) {
            text.append(SIBLING_ORDER);
        }
        return text.toString();
    }

    private <T> TypedQuery<T> searchQuery(HierarchyId hierarchyId, OrgUnitFilter search, LocalDate date,
            OrgUnitVersion after, boolean count, Class<T> type) {
        TypedQuery<T> query = em.createQuery(searchText(search, after, count), type)
                .setParameter("date", date);
        // A count of legal entities can leave the realm out.
        if (query.getParameters().stream().anyMatch(parameter -> "realmId".equals(parameter.getName()))) {
            query.setParameter("realmId", realmId.value());
        }
        if (!count || search.roots() != null) {
            query.setParameter("hierarchyId", hierarchyId.value());
        }
        if (search.text() != null) {
            String escaped = search.text().toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%")
                    .replace("_", "!_");
            query.setParameter("text", "%" + escaped + "%");
        }
        if (search.code() != null) {
            query.setParameter("code", search.code().value());
        }
        if (search.unitTypeId() != null) {
            query.setParameter("unitTypeId", search.unitTypeId().value());
        }
        if (keepsLegalEntitiesOnly(search)) {
            query.setParameter("legalEntityTypes", ManyIds.arrayOf(em.createQuery("""
                            select g.id from RefItemEntity g where g.realmId = :realmId and g.legalEntity = true""",
                            String.class)
                    .setParameter("realmId", realmId.value())
                    .getResultList()));
        }
        if (after != null) {
            OrgUnitName names = after.names().primaryValue();
            query.setParameter("afterOrder", after.displayOrder())
                    .setParameter("afterName", names.name())
                    .setParameter("afterId", after.orgUnitId().value());
            if (names.phoneticName() != null) {
                query.setParameter("afterPhonetic", names.phoneticName());
            }
        }
        return query;
    }

    @Override
    public List<PlacedOrgUnit> searchOn(HierarchyId hierarchyId, OrgUnitFilter search, LocalDate date,
            OrgUnitVersion after, int first, int max) {
        return toPlacedUnits(searchQuery(hierarchyId, search, date, after, false, Object[].class)
                .setFirstResult(first).setMaxResults(max).getResultList(), row -> StoredIds.orgUnitId((String) row[2]));
    }

    @Override
    public long countSearchOn(HierarchyId hierarchyId, OrgUnitFilter search, LocalDate date) {
        return searchQuery(hierarchyId, search, date, null, true, Long.class).getSingleResult();
    }

    @Override
    public Map<OrgUnitId, Set<OrgUnitId>> ancestorsOn(HierarchyId hierarchyId, Collection<OrgUnitId> ids,
            LocalDate date) {
        Map<OrgUnitId, Set<OrgUnitId>> result = new HashMap<>();
        if (ids.isEmpty()) {
            return result;
        }
        em.createQuery(ANCESTORS, Object[].class)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", hierarchyId.value())
                .setParameter("ids", ManyIds.textsOf(ids))
                .setParameter("date", date)
                .getResultList().stream()
                .forEach(row -> result.computeIfAbsent(new OrgUnitId((String) row[0]), id -> new HashSet<>())
                        .add(new OrgUnitId((String) row[1])));
        return result;
    }

    @Override
    public Map<OrgUnitId, UnitDefaults> defaultsOn(Collection<OrgUnitId> ids, LocalDate date) {
        Map<OrgUnitId, UnitDefaults> result = new HashMap<>();
        em.createQuery(DEFAULTS, Object[].class)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", new JpaHierarchyStore(em, realmId).defaultId().value())
                .setParameter("ids", ManyIds.textsOf(ids))
                .setParameter("date", date)
                .getResultList().stream()
                .filter(row -> row[1] != null || row[2] != null)
                .forEach(row -> result.merge(new OrgUnitId((String) row[0]),
                        new UnitDefaults(StoredIds.refItemId((String) row[1]), StoredIds.refItemId((String) row[2])),
                        (near, far) -> new UnitDefaults(
                                near.workLocationId() == null ? far.workLocationId() : near.workLocationId(),
                                near.costCenterId() == null ? far.costCenterId() : near.costCenterId())));
        return result;
    }

    @Override
    public Map<OrgUnitId, OrgUnitId> legalEntitiesOn(Collection<OrgUnitId> ids, LocalDate date) {
        Map<OrgUnitId, OrgUnitId> result = new HashMap<>();
        if (ids.isEmpty()) {
            return result;
        }
        em.createQuery(LEGAL_ENTITIES, Object[].class)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", new JpaHierarchyStore(em, realmId).defaultId().value())
                .setParameter("ids", ManyIds.textsOf(ids))
                .setParameter("date", date)
                .getResultList().stream()
                .forEach(row -> result.put(new OrgUnitId((String) row[0]), new OrgUnitId((String) row[1])));
        return result;
    }

    @Override
    public Map<OrgUnitId, List<PlacedOrgUnit>> pathsOn(HierarchyId hierarchyId, Collection<OrgUnitId> ids,
            LocalDate date) {
        List<Object[]> rows = em.createQuery(PATHS, Object[].class)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", hierarchyId.value())
                .setParameter("ids", ManyIds.textsOf(ids))
                .setParameter("date", date)
                .getResultList();
        List<PlacedOrgUnit> placed = toPlacedUnits(rows, row -> StoredIds.orgUnitId((String) row[2]));
        Map<OrgUnitId, List<PlacedOrgUnit>> paths = new HashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            paths.computeIfAbsent(new OrgUnitId((String) rows.get(i)[3]), id -> new ArrayList<>()).add(placed.get(i));
        }
        return paths;
    }

    @Override
    public List<OrgUnitId> lineOn(HierarchyId hierarchyId, OrgUnitId id, LocalDate date) {
        return em.createQuery(LINE, String.class)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", hierarchyId.value())
                .setParameter("id", id.value())
                .setParameter("date", date)
                .getResultList().stream()
                .map(OrgUnitId::new)
                .toList();
    }

    @Override
    public Map<OrgUnitId, List<OrgUnitId>> linesOn(HierarchyId hierarchyId, Collection<OrgUnitId> ids,
            LocalDate date) {
        Map<OrgUnitId, List<OrgUnitId>> lines = new HashMap<>();
        if (ids.isEmpty()) {
            return lines;
        }
        em.createQuery(LINES, Object[].class)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", hierarchyId.value())
                .setParameter("ids", ManyIds.textsOf(ids))
                .setParameter("date", date)
                .getResultList()
                .forEach(row -> lines.computeIfAbsent(new OrgUnitId((String) row[0]), id -> new ArrayList<>())
                        .add(new OrgUnitId((String) row[1])));
        return lines;
    }

    @Override
    public List<PlacedOrgUnit> placedOn(HierarchyId hierarchyId, Collection<OrgUnitId> ids, LocalDate date) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return toPlacedUnits(em.createQuery(PLACED, Object[].class)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", hierarchyId.value())
                .setParameter("ids", ManyIds.textsOf(ids))
                .setParameter("date", date)
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, row -> ((OrgUnitVersionEntity) row[1]).realmId))
                .toList(), row -> StoredIds.orgUnitId((String) row[2]));
    }

    @Override
    public List<PlacedOrgUnit> childrenOn(HierarchyId hierarchyId, OrgUnitId parentId, UnitCategories categories,
            LocalDate date, int first, int max) {
        return toPlacedUnits(childrenQuery(hierarchyId, parentId, categories, date, false, Object[].class)
                .setFirstResult(first).setMaxResults(max).getResultList(), row -> parentId);
    }

    @Override
    public long countChildrenOn(HierarchyId hierarchyId, OrgUnitId parentId, UnitCategories categories,
            LocalDate date) {
        return childrenQuery(hierarchyId, parentId, categories, date, true, Long.class).getSingleResult();
    }

    private <T> TypedQuery<T> childrenQuery(HierarchyId hierarchyId, OrgUnitId parentId, UnitCategories categories,
            LocalDate date, boolean count, Class<T> type) {
        return em.createQuery((count ? "select count(v)" : "select u, v") + CHILDREN.formatted(
                        count ? "" : OrgUnitNames.JOIN_PRIMARY, categoryCondition(categories))
                        + (count ? "" : SIBLING_ORDER), type)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", hierarchyId.value())
                .setParameter("date", date)
                .setParameter("parentId", parentId.value());
    }

    // Each row has the unit and the version.
    private List<PlacedOrgUnit> toPlacedUnits(List<Object[]> rows, Function<Object[], OrgUnitId> parentId) {
        List<OrgUnitVersion> versions = JpaOrgUnitStore.withNames(em, realmId,
                rows.stream().map(row -> (OrgUnitVersionEntity) row[1]).toList());
        return IntStream.range(0, rows.size())
                .mapToObj(i -> new PlacedOrgUnit(JpaOrgUnitStore.toDomain((OrgUnitEntity) rows.get(i)[0]),
                        versions.get(i), parentId.apply(rows.get(i))))
                .toList();
    }
}
