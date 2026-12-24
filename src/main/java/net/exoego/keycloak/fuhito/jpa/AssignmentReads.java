package net.exoego.keycloak.fuhito.jpa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;

/**
 * Makes assignments out of the rows of their periods. A row has no version, as the version of an assignment is in
 * {@link AssignmentVersionEntity}. So each read takes the versions of its rows with one more query, and this is
 * the only way from a row to an assignment.
 */
final class AssignmentReads {

    private AssignmentReads() {
    }

    /**
     * Makes the assignments of rows.
     *
     * @param em the entity manager
     * @param rows the rows
     * @return the assignments, in the order of the rows
     */
    static List<Assignment> ofRows(EntityManager em, List<AssignmentEntity> rows) {
        Map<String, Long> versions = versionsById(em, rows);
        return rows.stream().map(row -> toAssignment(row, versions)).toList();
    }

    /**
     * Makes the assignments of the rows of a query that selects a key first and a row of an assignment after it.
     *
     * @param em the entity manager
     * @param rows the rows of the query
     * @param column the column of the row of an assignment
     * @param keyOf makes the key of its text
     * @param <K> the type of the key
     * @return the assignments by the key, each list in the order of the rows
     */
    static <K> Map<K, List<Assignment>> byKey(EntityManager em, List<Object[]> rows, int column,
            Function<String, K> keyOf) {
        Map<String, Long> versions = versionsById(em, rows.stream().map(row -> (AssignmentEntity) row[column])
                .toList());
        Map<K, List<Assignment>> found = new HashMap<>();
        rows.forEach(row -> found.computeIfAbsent(keyOf.apply((String) row[0]), key -> new ArrayList<>())
                .add(toAssignment((AssignmentEntity) row[column], versions)));
        return found;
    }

    /**
     * The values of a row of an assignment with the version of the assignment, for a query that names the row
     * {@code a}. A query that selects them keeps no entity in the session.
     */
    static final QueryText VALUES = QueryText.ofConstant("""
            a.id, a.assignmentId, a.periodOfServiceId, a.orgUnitId, a.validFrom, a.validTo, a.jobTitleId,
            a.occupationId, a.kindId, a.workLocationId, a.costCenterId, a.head, a.primary, a.allocationPercent,
            a.displayOrder, a.attributes, a.source,
            (select v.version from AssignmentVersionEntity v where v.id = a.assignmentId)""");

    /**
     * Makes the assignments of rows of {@link #VALUES}.
     *
     * @param rows the rows of the query
     * @return the assignments, in the order of the rows
     */
    @SuppressWarnings("unchecked")
    static List<Assignment> ofValues(List<Object[]> rows) {
        return rows.stream()
                .map(row -> new Assignment(new AssignmentRowId((String) row[0]), new AssignmentId((String) row[1]),
                        new PeriodOfServiceId((String) row[2]),
                        new OrgUnitId((String) row[3]),
                        new ValidPeriod((LocalDate) row[4], (LocalDate) row[5]), StoredIds.refItemId((String) row[6]),
                        StoredIds.refItemId((String) row[7]), StoredIds.refItemId((String) row[8]),
                        StoredIds.refItemId((String) row[9]), StoredIds.refItemId((String) row[10]), (Boolean) row[11],
                        (Boolean) row[12],
                        (BigDecimal) row[13], (Integer) row[14], (Map<String, Object>) row[15],
                        SourceSystem.ofStored((String) row[16]),
                        (Long) row[17]))
                .toList();
    }

    // The IDs come from rows of the realm, so the query finds the versions by their IDs alone, for the reason in
    // Rows.inRealm. With all IDs in one condition, PostgreSQL scanned the whole table while the statistics knew only a
    // few of its rows. A sub-select for each ID takes the key, as a scan there would read the table once for each ID.
    private static Map<String, Long> versionsById(EntityManager em, List<AssignmentEntity> rows) {
        Map<String, Long> versions = new HashMap<>();
        if (rows.isEmpty()) {
            return versions;
        }
        em.createQuery(QueryText.ofTemplate(
                        "select i.id, (select v.version from AssignmentVersionEntity v where v.id = i.id) from %s i",
                        ManyIds.derivedTable("ids")).toQueryString(), Object[].class)
                .setParameter("ids", ManyIds.arrayOf(rows.stream().map(row -> row.assignmentId).distinct().toList()))
                .getResultList().stream()
                .forEach(row -> versions.put((String) row[0], (Long) row[1]));
        return versions;
    }

    private static Assignment toAssignment(AssignmentEntity e, Map<String, Long> versions) {
        return new Assignment(new AssignmentRowId(e.id), new AssignmentId(e.assignmentId),
                new PeriodOfServiceId(e.periodOfServiceId),
                new OrgUnitId(e.orgUnitId),
                new ValidPeriod(e.validFrom, e.validTo), StoredIds.refItemId(e.jobTitleId),
                StoredIds.refItemId(e.occupationId), StoredIds.refItemId(e.kindId),
                StoredIds.refItemId(e.workLocationId), StoredIds.refItemId(e.costCenterId), e.head, e.primary,
                e.allocationPercent, e.displayOrder, e.attributes, SourceSystem.ofStored(e.source),
                versions.get(e.assignmentId));
    }
}
