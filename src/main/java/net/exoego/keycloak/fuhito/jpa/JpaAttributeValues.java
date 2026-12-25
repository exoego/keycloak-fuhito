package net.exoego.keycloak.fuhito.jpa;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.errorprone.annotations.CompileTimeConstant;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition.Target;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.store.AttributeValueStore;

/**
 * Stores the values of one name of free attributes in every row of a kind of resource of one realm, with a few
 * statements for the whole realm. They are native SQL of PostgreSQL, because JPQL cannot change a value inside JSON
 * text, and a loop over the entities would load every row of the realm into the session. The other values of a row
 * keep their text as it is stored.
 */
public class JpaAttributeValues implements AttributeValueStore {

    // The table of the rows with attributes and its column that names the resource of a row. The table that holds
    // the version of the resource and its column that names the resource. The entities of the two tables.
    private record Table(QueryText rows, QueryText resource, QueryText versions, QueryText versionOf,
            Class<?> rowEntity, Class<?> versionEntity) {

        static Table ofNames(@CompileTimeConstant final String rows, @CompileTimeConstant final String resource,
                @CompileTimeConstant final String versions, @CompileTimeConstant final String versionOf,
                Class<?> rowEntity, Class<?> versionEntity) {
            return new Table(QueryText.ofConstant(rows), QueryText.ofConstant(resource),
                    QueryText.ofConstant(versions), QueryText.ofConstant(versionOf), rowEntity, versionEntity);
        }
    }

    private static final Map<Target, Table> TABLES = new EnumMap<>(Map.of(
            Target.ORG_UNIT, Table.ofNames("FUHITO_ORG_UNIT_VERSION", "ORG_UNIT_ID", "FUHITO_ORG_UNIT", "ID",
                    OrgUnitVersionEntity.class, OrgUnitEntity.class),
            Target.PERSON, Table.ofNames("FUHITO_PERSON", "ID", "FUHITO_PERSON", "ID", PersonEntity.class,
                    PersonEntity.class),
            Target.PERIOD_OF_SERVICE_TERMS, Table.ofNames("FUHITO_PERIOD_OF_SERVICE_TERMS", "PERIOD_OF_SERVICE_ID",
            "FUHITO_PERIOD_OF_SERVICE", "ID",
                    PeriodOfServiceTermsEntity.class, PeriodOfServiceEntity.class),
            Target.ASSIGNMENT, Table.ofNames("FUHITO_ASSIGNMENT", "ASSIGNMENT_ID", "FUHITO_ASSIGNMENT_VERSION", "ID",
                    AssignmentEntity.class, AssignmentVersionEntity.class),
            Target.QUALIFICATION, Table.ofNames("FUHITO_QUALIFICATION", "ID", "FUHITO_QUALIFICATION", "ID",
                    QualificationEntity.class, QualificationEntity.class),
            Target.REF_ITEM, Table.ofNames("FUHITO_REF_ITEM", "ID", "FUHITO_REF_ITEM", "ID", RefItemEntity.class,
                    RefItemEntity.class)));

    // The type json keeps the text of a value. The type jsonb would write a number such as 1E+300 with all its digits.
    private static final QueryText MISSING = QueryText.ofConstant("""
            coalesce(json_typeof(cast(r.ATTRIBUTES as json) -> cast(:name as text)), 'null') = 'null'""");

    private static final QueryText PRESENT = QueryText.ofConstant("""
            coalesce(json_typeof(cast(r.ATTRIBUTES as json) -> cast(:name as text)), 'null') <> 'null'""");

    // The other pairs of the row in their order, and the new pair last.
    private static final QueryText FILLED = QueryText.ofConstant("""
            coalesce((select '{' || string_agg(e.k || ':' || e.v, ',' order by e.n) || '}' from (
              select cast(to_json(p.key) as text) as k, cast(p.value as text) as v, p.n
              from json_each(cast(r.ATTRIBUTES as json)) with ordinality as p(key, value, n)
              where p.key <> cast(:name as text)
              union all
              select cast(to_json(cast(:name as text)) as text), cast(:value as text), 9223372036854775807) e), \
            '{}')""");

    private static final QueryText CLEARED = QueryText.ofConstant("""
            coalesce((select '{' || string_agg(cast(to_json(p.key) as text) || ':' || cast(p.value as text), ','
                order by p.n) || '}'
              from json_each(cast(r.ATTRIBUTES as json)) with ordinality as p(key, value, n)
              where p.key <> cast(:name as text)), '{}')""");

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaAttributeValues(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public long countMissing(Target target, String name) {
        return countRows(target, name, MISSING);
    }

    @Override
    public long countPresent(Target target, String name) {
        return countRows(target, name, PRESENT);
    }

    private long countRows(Target target, String name, QueryText condition) {
        return ((Number) bindRealmAndName(em.createNativeQuery(QueryText.ofTemplate("""
                select count(*) from %s r where r.REALM_ID = :realmId and %s""",
                        TABLES.get(target).rows(), condition).toQueryString()), name).getSingleResult()).longValue();
    }

    @Override
    public long largestAfterFill(Target target, String name, Object value) {
        return ((Number) bindRealmAndName(em.createNativeQuery(QueryText.ofTemplate("""
                select coalesce(max(octet_length(%s)), 0) from %s r where r.REALM_ID = :realmId and %s""",
                        FILLED, TABLES.get(target).rows(), MISSING).toQueryString()), name)
                .setParameter("value", JsonConverters.jsonText(value))
                .getSingleResult()).longValue();
    }

    @Override
    public List<String> fillMissing(Target target, String name, Object value) {
        return writeAttributes(target, name, MISSING, FILLED, Map.of("value", JsonConverters.jsonText(value)));
    }

    @Override
    public List<String> clearValues(Target target, String name) {
        return writeAttributes(target, name, PRESENT, CLEARED, Map.of());
    }

    // Counts up the version of the resource of each row that the condition picks, once in the transaction, and then
    // writes the new attributes of those rows.
    private List<String> writeAttributes(Target target, String name, QueryText condition, QueryText attributes,
            Map<String, Object> values) {
        Table table = TABLES.get(target);
        // The session must not keep a copy of a row that the statements change.
        JpaLongWrite.flushAndDetach(em, entity -> entity.getClass() == table.rowEntity()
                || entity.getClass() == table.versionEntity());
        QueryText resources = QueryText.ofTemplate("""
                select r.%s from %s r where r.REALM_ID = :realmId and %s""",
                        table.resource(), table.rows(), condition);
        Map<String, List<String>> versionRows = new LinkedHashMap<>();
        for (Object row : bindRealmAndName(em.createNativeQuery(QueryText.ofTemplate("""
                select v.ID as ROW_ID, v.%1$s as RESOURCE_ID from %2$s v
                where v.REALM_ID = :realmId and v.%1$s in (%3$s) order by v.%1$s, v.ID""",
                        table.versionOf(), table.versions(), resources).toQueryString()), name).getResultList()) {
            Object[] ids = (Object[]) row;
            versionRows.computeIfAbsent((String) ids[1], any -> new ArrayList<>()).add((String) ids[0]);
        }
        if (versionRows.isEmpty()) {
            return List.of();
        }
        List<String> counted = versionRows.entrySet().stream()
                .filter(resource -> resource.getValue().stream()
                        .anyMatch(id -> JpaLongWrite.isMarkedCounted(table.versionEntity(), id)))
                .map(Map.Entry::getKey)
                .toList();
        Query versions = bindRealmAndName(em.createNativeQuery(QueryText.ofTemplate("""
                update %1$s v set VERSION = v.VERSION + 1
                where v.REALM_ID = :realmId and v.%2$s in (%3$s)
                and v.%2$s not in (select unnest(cast(:counted as varchar[])))""",
                        table.versions(), table.versionOf(), resources).toQueryString()), name);
        versions.setParameter("counted", ManyIds.arrayOf(counted)).executeUpdate();
        Query rows = bindRealmAndName(em.createNativeQuery(QueryText.ofTemplate("""
                update %s r set ATTRIBUTES = %s where r.REALM_ID = :realmId and %s""",
                        table.rows(), attributes, condition).toQueryString()), name);
        values.forEach(rows::setParameter);
        rows.executeUpdate();
        JpaLongWrite.markCounted(table.versionEntity(),
                versionRows.values().stream().flatMap(List::stream).toList());
        return List.copyOf(versionRows.keySet());
    }

    private Query bindRealmAndName(Query query, String name) {
        return query.setParameter("realmId", realmId.value()).setParameter("name", name);
    }
}
