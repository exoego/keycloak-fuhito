package net.exoego.keycloak.fuhito.jpa;

import java.time.LocalDate;
import java.util.Collection;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import org.hibernate.Session;

/**
 * Limits what the rest of a transaction reads to some org units. The entities carry the conditions as filters of
 * Hibernate, so a new query is limited too. The org units and the date are settings of the transaction, because a
 * filter would bind a list of units once for each table of a query. With enabled filters and no such settings, a query
 * fails.
 */
public final class ReadLimit {

    /**
     * The filter of everything but the people and their periods of service.
     */
    static final String RECORDS = "fuhitoVisibleRecords";

    /**
     * The filter of the people and their periods of service. It is apart, so that a read of the holders of a role can
     * give the IDs of a hidden person.
     */
    static final String PEOPLE = "fuhitoVisiblePeople";

    // Each setting is a JSON object with the IDs as its keys, because a client can have thousands of org units and
    // PostgreSQL searches an array from its start for each row. The sub-select parses the text once for each query.
    private static final String ALLOWED_1 =
            "((SELECT CAST(CURRENT_SETTING('fuhito.allowed_units') AS JSONB)) -> ";
    private static final String SHOWN_1 = "((SELECT CAST(CURRENT_SETTING('fuhito.shown_units') AS JSONB)) -> ";
    private static final String LISTED = ") IS NOT NULL";
    private static final String TODAY = "CAST(CURRENT_SETTING('fuhito.read_date') AS DATE)";

    // A person is visible with an assignment in the range that holds today or later, or with no such assignment at all.
    private static final String LATER_ROWS = "SELECT 1 FROM FUHITO_PERIOD_OF_SERVICE pe JOIN FUHITO_ASSIGNMENT pa"
            + " ON pa.PERIOD_OF_SERVICE_ID = pe.ID WHERE (pa.VALID_TO IS NULL OR pa.VALID_TO > " + TODAY + ")";
    private static final String PERSON_1 = "(EXISTS (" + LATER_ROWS + " AND " + ALLOWED_1 + "pa.ORG_UNIT_ID" + LISTED
            + " AND pe.PERSON_ID = ";
    private static final String PERSON_2 = ") OR NOT EXISTS (" + LATER_ROWS + " AND pe.PERSON_ID = ";
    private static final String PERSON_3 = "))";

    private static final String PERIOD_1 = " AND (EXISTS (SELECT 1 FROM FUHITO_ASSIGNMENT ea WHERE "
            + ALLOWED_1 + "ea.ORG_UNIT_ID" + LISTED + " AND ea.PERIOD_OF_SERVICE_ID = ";
    private static final String PERIOD_2 = ") OR NOT EXISTS (SELECT 1 FROM FUHITO_ASSIGNMENT ea"
            + " WHERE ea.PERIOD_OF_SERVICE_ID = ";
    private static final String PERIOD_3 = "))";

    private static final String VISIBLE_PERIOD = PERSON_1 + "ep.PERSON_ID" + PERSON_2 + "ep.PERSON_ID" + PERSON_3
            + PERIOD_1 + "ep.ID" + PERIOD_2 + "ep.ID" + PERIOD_3;

    // Most rows hold today, and such a row in the range makes its person visible.
    private static final String PERSON_OF_ROW =
            "(SELECT pp.PERSON_ID FROM FUHITO_PERIOD_OF_SERVICE pp WHERE pp.ID = va.PERIOD_OF_SERVICE_ID)";
    private static final String VISIBLE_ROW = ALLOWED_1 + "va.ORG_UNIT_ID" + LISTED
            + " AND (va.VALID_TO IS NULL OR va.VALID_TO > " + TODAY + " OR " + PERSON_1 + PERSON_OF_ROW + PERSON_2
            + PERSON_OF_ROW + PERSON_3 + ")";
    private static final String ROW_OF_ASSIGNMENT = "EXISTS (SELECT 1 FROM FUHITO_ASSIGNMENT va WHERE " + VISIBLE_ROW
            + " AND va.ASSIGNMENT_ID = ";

    static final String PERSON = PERSON_1 + "{alias}.ID" + PERSON_2 + "{alias}.ID" + PERSON_3;
    static final String OF_PERSON = PERSON_1 + "{alias}.PERSON_ID" + PERSON_2 + "{alias}.PERSON_ID" + PERSON_3;
    static final String PERIOD_OF_SERVICE = "(" + OF_PERSON + PERIOD_1 + "{alias}.ID" + PERIOD_2 + "{alias}.ID"
            + PERIOD_3 + ")";
    static final String EMPLOYMENT = "EXISTS (SELECT 1 FROM FUHITO_PERIOD_OF_SERVICE ep"
            + " WHERE ep.EMPLOYMENT_ID = {alias}.ID AND " + VISIBLE_PERIOD + ")";
    private static final String PERSON_OF_ASSIGNMENT =
            "(SELECT pp.PERSON_ID FROM FUHITO_PERIOD_OF_SERVICE pp WHERE pp.ID = {alias}.PERIOD_OF_SERVICE_ID)";
    static final String ASSIGNMENT = "(" + ALLOWED_1 + "{alias}.ORG_UNIT_ID" + LISTED
            + " AND ({alias}.VALID_TO IS NULL OR {alias}.VALID_TO > " + TODAY + " OR " + PERSON_1
            + PERSON_OF_ASSIGNMENT + PERSON_2 + PERSON_OF_ASSIGNMENT + PERSON_3 + "))";
    static final String REPORTING_LINE = ROW_OF_ASSIGNMENT + "{alias}.ASSIGNMENT_ID)";
    static final String UNIT_ROLE = SHOWN_1 + "{alias}.ORG_UNIT_ID" + LISTED;
    static final String CHANGE_ORDER = "({alias}.ORG_UNIT_ID IS NULL OR " + ALLOWED_1 + "{alias}.ORG_UNIT_ID" + LISTED
            + ")";
    static final String ORG_UNIT = SHOWN_1 + "{alias}.ID" + LISTED;
    static final String OF_ORG_UNIT = SHOWN_1 + "{alias}.ORG_UNIT_ID" + LISTED;
    static final String ORG_UNIT_LINK = "(" + SHOWN_1 + "{alias}.CHILD_ID" + LISTED + " AND " + SHOWN_1
            + "{alias}.PARENT_ID" + LISTED + ")";
    static final String ORG_UNIT_SUCCESSION = "(" + SHOWN_1 + "{alias}.PREDECESSOR_ID" + LISTED + " AND " + SHOWN_1
            + "{alias}.SUCCESSOR_ID" + LISTED + ")";
    static final String EXTERNAL_ID = "CASE {alias}.RESOURCE_KIND"
            + " WHEN 'ORG_UNIT' THEN " + SHOWN_1 + "{alias}.RESOURCE_ID" + LISTED
            + " WHEN 'PERSON' THEN " + PERSON_1 + "{alias}.RESOURCE_ID" + PERSON_2 + "{alias}.RESOURCE_ID" + PERSON_3
            + " WHEN 'PERIOD_OF_SERVICE' THEN EXISTS (SELECT 1 FROM FUHITO_PERIOD_OF_SERVICE ep"
            + " WHERE ep.ID = {alias}.RESOURCE_ID AND " + VISIBLE_PERIOD + ")"
            + " WHEN 'ASSIGNMENT' THEN " + ROW_OF_ASSIGNMENT + "{alias}.RESOURCE_ID)"
            + " WHEN 'REPORTING_LINE' THEN " + ROW_OF_ASSIGNMENT
            + "(SELECT l.ASSIGNMENT_ID FROM FUHITO_REPORTING_LINE l WHERE l.ID = {alias}.RESOURCE_ID))"
            + " WHEN 'UNIT_ROLE' THEN EXISTS (SELECT 1 FROM FUHITO_UNIT_ROLE r"
            + " WHERE r.ID = {alias}.RESOURCE_ID AND " + SHOWN_1 + "r.ORG_UNIT_ID" + LISTED + ")"
            + " WHEN 'QUALIFICATION' THEN EXISTS (SELECT 1 FROM FUHITO_QUALIFICATION q"
            + " WHERE q.ID = {alias}.RESOURCE_ID AND " + PERSON_1 + "q.PERSON_ID" + PERSON_2 + "q.PERSON_ID"
            + PERSON_3 + ")"
            + " WHEN 'CHANGE_ORDER' THEN EXISTS (SELECT 1 FROM FUHITO_CHANGE_ORDER o"
            + " WHERE o.ID = {alias}.RESOURCE_ID AND (o.ORG_UNIT_ID IS NULL OR " + ALLOWED_1 + "o.ORG_UNIT_ID"
            + LISTED + "))"
            + " ELSE TRUE END";

    // The walk down follows the default hierarchy, as the writes do. The walk up follows each hierarchy, so that the
    // path of a unit is whole in each of them. A walk carries the dates that all of its links share. These dates only
    // get fewer, so a walk through a cycle of parents ends.
    private static final QueryText SETTINGS = QueryText.ofConstant("""
            with recursive allowed (id, valid_from, valid_to) as (
                select u.id, cast(?1 as date), cast(null as date) from fuhito_org_unit u
                where u.realm_id = ?2 and u.id = any(string_to_array(cast(?3 as text), ','))
                union
                select l.child_id, greatest(a.valid_from, l.valid_from), least(a.valid_to, l.valid_to)
                from allowed a join fuhito_org_unit_link l on l.parent_id = a.id and l.realm_id = ?2
                    and l.hierarchy_id = ?4 and (l.valid_to is null or l.valid_to > a.valid_from)
                    and (a.valid_to is null or l.valid_from < a.valid_to)
            ),
            shown (id, hierarchy_id, valid_from, valid_to) as (
                select a.id, h.id, cast(?1 as date), cast(null as date)
                from (select distinct id from allowed) a cross join fuhito_hierarchy h where h.realm_id = ?2
                union
                select l.parent_id, s.hierarchy_id, greatest(s.valid_from, l.valid_from),
                    least(s.valid_to, l.valid_to)
                from shown s join fuhito_org_unit_link l on l.child_id = s.id and l.realm_id = ?2
                    and l.hierarchy_id = s.hierarchy_id and (l.valid_to is null or l.valid_to > s.valid_from)
                    and (s.valid_to is null or l.valid_from < s.valid_to)
            )
            select set_config('fuhito.allowed_units',
                    coalesce((select cast(json_object_agg(id, 1) as text)
                        from (select distinct id from allowed) ids), '{}'), true),
                set_config('fuhito.shown_units',
                    coalesce((select cast(json_object_agg(id, 1) as text)
                        from (select distinct id from shown) ids), '{}'), true),
                set_config('fuhito.read_date', cast(?1 as text), true)""");

    private ReadLimit() {
    }

    /**
     * Limits the reads of the rest of the transaction to some org units, and to the units below them on a date from
     * today on. The org units above them are shown too.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     * @param orgUnitIds the IDs of the org units. An ID that does not exist gives nothing.
     * @param today today for the realm
     * @return false when none of the org units exists
     */
    public static boolean limitTransaction(EntityManager em, RealmId realmId, Collection<OrgUnitId> orgUnitIds,
            LocalDate today) {
        Object[] settings = (Object[]) em.createNativeQuery(SETTINGS.toQueryString())
                .setParameter(1, today.toString())
                .setParameter(2, realmId.value())
                .setParameter(3, orgUnitIds.stream().map(OrgUnitId::value).collect(Collectors.joining(",")))
                .setParameter(4, new JpaHierarchyStore(em, realmId).defaultId().value())
                .getSingleResult();
        Session session = em.unwrap(Session.class);
        session.enableFilter(RECORDS);
        session.enableFilter(PEOPLE);
        return !"{}".equals(settings[0]);
    }

    /**
     * Tells whether the reads of the transaction are limited.
     *
     * @param em the entity manager of the request
     * @return true after {@link #limitTransaction}
     */
    static boolean isLimited(EntityManager em) {
        return em.unwrap(Session.class).getEnabledFilter(PEOPLE) != null;
    }

    /**
     * Runs reads that also find what the limit hides.
     *
     * @param em the entity manager of the request
     * @param reads the reads
     * @param <T> the type of the result
     * @return the result of the reads
     */
    static <T> T readHiddenToo(EntityManager em, Supplier<T> reads) {
        return withoutFilters(em, reads, RECORDS, PEOPLE);
    }

    /**
     * Runs reads that also find the people that the limit hides, but no other hidden record.
     *
     * @param em the entity manager of the request
     * @param reads the reads
     * @param <T> the type of the result
     * @return the result of the reads
     */
    static <T> T readHiddenPeopleToo(EntityManager em, Supplier<T> reads) {
        return withoutFilters(em, reads, PEOPLE);
    }

    private static <T> T withoutFilters(EntityManager em, Supplier<T> reads, String... filters) {
        if (!isLimited(em)) {
            return reads.get();
        }
        Session session = em.unwrap(Session.class);
        for (String filter : filters) {
            session.disableFilter(filter);
        }
        try {
            return reads.get();
        } finally {
            for (String filter : filters) {
                session.enableFilter(filter);
            }
        }
    }
}
