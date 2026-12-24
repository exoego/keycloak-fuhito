package net.exoego.keycloak.fuhito.jpa;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.MemberCursor;
import net.exoego.keycloak.fuhito.domain.MemberFilter;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.store.AssignmentStore;

/**
 * Stores the assignments of one realm in the database of Keycloak.
 */
public class JpaAssignmentStore implements AssignmentStore {

    // The rows come as values, so that a read of every row of a source keeps no entity in the session.
    private static final QueryText ROWS_BY_SOURCE = QueryText.ofTemplate("""
            select %s from AssignmentEntity a where a.realmId = :realmId and a.source = :source
            and a.validFrom <= :date and (a.validTo is null or a.validTo > :date) order by a.id""",
                    AssignmentReads.VALUES);

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaAssignmentStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public List<Assignment> rowsOf(AssignmentId assignmentId) {
        return AssignmentReads.ofRows(em, em.createQuery("""
                        select a from AssignmentEntity a where a.assignmentId = :assignmentId
                        order by a.validFrom""", AssignmentEntity.class)
                .setParameter("assignmentId", assignmentId.value())
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, a -> a.realmId))
                .toList());
    }

    @Override
    public List<Assignment> rowsOf(Collection<AssignmentId> assignmentIds) {
        if (assignmentIds.isEmpty()) {
            return List.of();
        }
        return AssignmentReads.ofRows(em, em.createQuery(QueryText.ofTemplate("""
                        select a from AssignmentEntity a where %s
                        order by a.assignmentId, a.validFrom""",
                                ManyIds.isOneOf("a.assignmentId", "assignmentIds")).toQueryString(),
                        AssignmentEntity.class)
                .setParameter("assignmentIds", ManyIds.textsOf(assignmentIds))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, a -> a.realmId))
                .toList());
    }

    @Override
    public List<Assignment> rowsOfPeriodOfService(PeriodOfServiceId periodOfServiceId) {
        return rowsOfPeriodsOfService(List.of(periodOfServiceId));
    }

    @Override
    public List<Assignment> rowsOfPeriodsOfService(Collection<PeriodOfServiceId> periodOfServiceIds) {
        return AssignmentReads.ofRows(em, em.createQuery(QueryText.ofTemplate("""
                        select a from AssignmentEntity a where %s
                        order by a.periodOfServiceId, a.validFrom, a.id""",
                                ManyIds.isOneOf("a.periodOfServiceId", "periodOfServiceIds")).toQueryString(),
                        AssignmentEntity.class)
                .setParameter("periodOfServiceIds", ManyIds.textsOf(periodOfServiceIds))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, a -> a.realmId))
                .toList());
    }

    @Override
    public List<Assignment> rowsOfPeriodsOfService(Collection<PeriodOfServiceId> periodOfServiceIds, LocalDate first,
            LocalDate last) {
        return AssignmentReads.ofRows(em, em.createQuery(QueryText.ofTemplate("""
                        select a from AssignmentEntity a where %s
                        and a.validFrom <= :last and (a.validTo is null or a.validTo > :first)
                        order by a.periodOfServiceId, a.validFrom, a.id""",
                                ManyIds.isOneOf("a.periodOfServiceId", "periodOfServiceIds")).toQueryString(),
                        AssignmentEntity.class)
                .setParameter("periodOfServiceIds", ManyIds.textsOf(periodOfServiceIds))
                .setParameter("first", first)
                .setParameter("last", last)
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, a -> a.realmId))
                .toList());
    }

    @Override
    public Map<AssignmentId, List<Assignment>> endedOnStart(Collection<AssignmentId> assignmentIds) {
        if (assignmentIds.isEmpty()) {
            return Map.of();
        }
        // The last row is the one with the latest start, which the unique key gives in one step. With not exists,
        // PostgreSQL took the GiST index of the periods, and a read of 1,000 assignments took 14 ms in place of 10.
        return AssignmentReads.byKey(em, em.createQuery(QueryText.ofTemplate("""
                        select x.assignmentId, x.realmId, y from AssignmentEntity x
                        join PeriodOfServiceEntity ex on ex.id = x.periodOfServiceId
                        join PeriodOfServiceEntity ey on ey.personId = ex.personId
                        join AssignmentEntity y on y.periodOfServiceId = ey.id and y.validTo = x.validFrom
                        and y.primary = x.primary
                        where %s
                        and not exists (select 1 from AssignmentEntity older where older.assignmentId = x.assignmentId
                        and older.validFrom < x.validFrom)
                        and y.validFrom = (select max(latest.validFrom) from AssignmentEntity latest
                        where latest.assignmentId = y.assignmentId)
                        order by x.assignmentId, y.assignmentId""",
                                ManyIds.isOneOf("x.assignmentId", "assignmentIds")).toQueryString(), Object[].class)
                .setParameter("assignmentIds", ManyIds.textsOf(assignmentIds))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, row -> (String) row[1]))
                .toList(), 2, AssignmentId::new);
    }

    @Override
    public Map<PeriodOfServiceId, List<Assignment>> firstRowsOfPeople(
            Collection<PeriodOfServiceId> periodOfServiceIds) {
        if (periodOfServiceIds.isEmpty()) {
            return Map.of();
        }
        return AssignmentReads.byKey(em, em.createQuery(QueryText.ofTemplate("""
                        select e.id, x from AssignmentEntity x
                        join PeriodOfServiceEntity ex on ex.id = x.periodOfServiceId
                        join PeriodOfServiceEntity e on e.personId = ex.personId
                        where %s
                        and not exists (select 1 from AssignmentEntity older where older.assignmentId = x.assignmentId
                        and older.validFrom < x.validFrom)
                        order by e.id, x.assignmentId""",
                                ManyIds.isOneOf("e.id", "periodOfServiceIds")).toQueryString(), Object[].class)
                .setParameter("periodOfServiceIds", ManyIds.textsOf(periodOfServiceIds))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, row -> ((AssignmentEntity) row[1]).realmId))
                .toList(), 1, PeriodOfServiceId::new);
    }

    @Override
    public void countUp(Collection<AssignmentId> assignmentIds) {
        Versions.countUpAssignments(em, realmId, assignmentIds.stream().map(AssignmentId::value).toList());
    }

    @Override
    public long assignmentsHoldingFrom(OrgUnitId orgUnitId, LocalDate date) {
        return em.createQuery("""
                        select a.realmId, count(distinct a.assignmentId) from AssignmentEntity a
                        where a.orgUnitId = :orgUnitId and (a.validTo is null or a.validTo > :date)
                        group by a.realmId""", Object[].class)
                .setParameter("orgUnitId", orgUnitId.value())
                .setParameter("date", date)
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, row -> (String) row[0]))
                .mapToLong(row -> (Long) row[1])
                .sum();
    }

    @Override
    public List<Assignment> rowsOn(Collection<OrgUnitId> orgUnitIds, LocalDate date) {
        return AssignmentReads.ofRows(em, em.createQuery(QueryText.ofTemplate("""
                        select a from AssignmentEntity a where %s
                        and a.validFrom <= :date and (a.validTo is null or a.validTo > :date)""",
                                ManyIds.isOneOf("a.orgUnitId", "orgUnitIds")).toQueryString(),
                        AssignmentEntity.class)
                .setParameter("orgUnitIds", ManyIds.textsOf(orgUnitIds))
                .setParameter("date", date)
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, a -> a.realmId))
                .toList());
    }

    @Override
    public List<Assignment> membersOn(MemberFilter filter, MemberCursor after, int first, int max) {
        var query = em.createQuery(MemberQueries.queryText(filter, after, false).toQueryString(),
                AssignmentEntity.class);
        MemberQueries.bindParameters(query, realmId, filter, after);
        return AssignmentReads.ofRows(em, query.setFirstResult(first).setMaxResults(max).getResultList());
    }

    @Override
    public long countMembersOn(MemberFilter filter) {
        var query = em.createQuery(MemberQueries.queryText(filter, null, true).toQueryString(), Long.class);
        MemberQueries.bindParameters(query, realmId, filter, null);
        return query.getSingleResult();
    }

    // Each piece is a fixed text. The values of the search go in as parameters.
    private <T> TypedQuery<T> searchQuery(AssignmentStore.AssignmentFilter search, String afterId, boolean count,
            Class<T> type) {
        QueryText ofRealm = count ? QueryText.ofConstant("a.realmId = :realmId") : Rows.ofPage("a.realmId");
        QueryText text = QueryText.ofConstant(count ? "select count(a)" : "select a")
                .followedBy(" from AssignmentEntity a where ")
                .followedBy(search.orgUnitId() != null
                        ? QueryText.ofConstant("a.orgUnitId = :orgUnitId and ")
                                .followedBy(Rows.ofUnit("a.realmId", "orgUnitId"))
                        : ofRealm)
                .followedBy(" and a.").followedBy(TreeQuery.onDate("a"))
                .followedBy(search.jobTitleId() != null ? " and a.jobTitleId = :jobTitleId" : "")
                .followedBy(search.occupationId() != null ? " and a.occupationId = :occupationId" : "")
                .followedBy(search.kindId() != null ? " and a.kindId = :kindId" : "")
                .followedBy(afterId != null ? " and a.assignmentId > :afterId" : "")
                .followedBy(count ? "" : " order by a.assignmentId");
        TypedQuery<T> query = em.createQuery(text.toQueryString(), type)
                .setParameter("realmId", realmId.value())
                .setParameter("date", search.date());
        if (search.orgUnitId() != null) {
            query.setParameter("orgUnitId", search.orgUnitId().value());
        }
        if (search.jobTitleId() != null) {
            query.setParameter("jobTitleId", search.jobTitleId().value());
        }
        if (search.occupationId() != null) {
            query.setParameter("occupationId", search.occupationId().value());
        }
        if (search.kindId() != null) {
            query.setParameter("kindId", search.kindId().value());
        }
        if (afterId != null) {
            query.setParameter("afterId", afterId);
        }
        return query;
    }

    @Override
    public List<Assignment> searchOn(AssignmentStore.AssignmentFilter search, String afterAssignmentId, int first,
            int max) {
        return AssignmentReads.ofRows(em, searchQuery(search, afterAssignmentId, false, AssignmentEntity.class)
                .setFirstResult(first).setMaxResults(max)
                .getResultList());
    }

    @Override
    public long countSearchOn(AssignmentStore.AssignmentFilter search) {
        return searchQuery(search, null, true, Long.class).getSingleResult();
    }

    @Override
    public List<Assignment> rowsBySourceOn(SourceSystem source, LocalDate date) {
        return AssignmentReads.ofValues(em.createQuery(ROWS_BY_SOURCE.toQueryString(), Object[].class)
                .setParameter("realmId", realmId.value())
                .setParameter("source", source.value())
                .setParameter("date", date)
                .getResultList());
    }

    @Override
    public void insertAll(List<Assignment> rows) {
        Set<String> stored = new HashSet<>(Versions.countUpAssignments(em, realmId,
                rows.stream().map(row -> row.assignmentId().value()).collect(Collectors.toSet())).keySet());
        for (Assignment row : rows) {
            // The row of the version goes first, as the rows of the periods refer to it.
            if (stored.add(row.assignmentId().value())) {
                em.persist(new AssignmentVersionEntity(row.assignmentId().value(), realmId.value(), row.version()));
            }
            AssignmentEntity entity = new AssignmentEntity();
            entity.id = row.rowId().value();
            entity.realmId = realmId.value();
            entity.assignmentId = row.assignmentId().value();
            entity.periodOfServiceId = row.periodOfServiceId().value();
            entity.orgUnitId = row.orgUnitId().value();
            entity.source = SourceSystem.textOf(row.source());
            copyToEntity(row, entity);
            em.persist(entity);
        }
    }

    @Override
    public void updateAll(List<Assignment> rows) {
        Versions.countUpAssignments(em, realmId,
                rows.stream().map(row -> row.assignmentId().value()).collect(Collectors.toSet()));
        // The session then has every row, so the lookups below read nothing.
        em.createQuery(QueryText.ofTemplate("select a from AssignmentEntity a where %s",
                ManyIds.isOneOf("a.id", "ids")).toQueryString(),
                        AssignmentEntity.class)
                .setParameter("ids", ManyIds.arrayOf(rows.stream().map(row -> row.rowId().value()).toList()))
                .getResultList();
        for (Assignment row : rows) {
            copyToEntity(row,
                    Rows.requireInRealm(em, AssignmentEntity.class, row.rowId().value(), realmId,
                            found -> found.realmId));
        }
        // A split shortens this row and then inserts the next one. The database must see the shorter row first.
        em.flush();
    }

    @Override
    public void deleteAll(Collection<AssignmentRowId> rowIds) {
        Set<String> assignmentIds = new LinkedHashSet<>();
        for (AssignmentRowId rowId : rowIds) {
            AssignmentEntity entity = Rows.requireInRealm(em, AssignmentEntity.class, rowId.value(), realmId,
                    found -> found.realmId);
            em.remove(entity);
            assignmentIds.add(entity.assignmentId);
        }
        em.flush();
        // The rows are found by their assignments alone, for the reason in Rows.inRealm.
        Set<String> kept = new HashSet<>(em.createQuery(QueryText.ofTemplate("""
                        select distinct a.assignmentId from AssignmentEntity a where %s""",
                                ManyIds.isOneOf("a.assignmentId", "ids")).toQueryString(), String.class)
                .setParameter("ids", ManyIds.arrayOf(assignmentIds))
                .getResultList());
        Versions.countUpAssignments(em, realmId, kept);
        List<String> gone = assignmentIds.stream().filter(id -> !kept.contains(id)).toList();
        ExternalIds.deleteOfGoneAssignments(em, realmId, gone);
        // A row of the version of a gone assignment would give a later assignment with its ID the old version.
        for (String id : gone) {
            em.remove(Rows.requireInRealm(em, AssignmentVersionEntity.class, id, realmId, found -> found.realmId));
        }
    }

    private static void copyToEntity(Assignment row, AssignmentEntity entity) {
        entity.validFrom = row.period().from();
        entity.validTo = row.period().to();
        entity.jobTitleId = ExtensionId.textOf(row.jobTitleId());
        entity.occupationId = ExtensionId.textOf(row.occupationId());
        entity.kindId = ExtensionId.textOf(row.kindId());
        entity.workLocationId = ExtensionId.textOf(row.workLocationId());
        entity.costCenterId = ExtensionId.textOf(row.costCenterId());
        entity.head = row.head();
        entity.primary = row.primary();
        entity.allocationPercent = row.allocationPercent();
        entity.displayOrder = row.displayOrder();
        entity.attributes = row.attributes();
    }
}
