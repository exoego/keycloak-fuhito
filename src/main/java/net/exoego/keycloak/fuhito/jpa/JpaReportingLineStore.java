package net.exoego.keycloak.fuhito.jpa;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import com.google.errorprone.annotations.CompileTimeConstant;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.DirectReport;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;

/**
 * Stores the reporting lines of one realm in the database of Keycloak.
 */
public class JpaReportingLineStore implements ReportingLineStore {

    private static QueryText onDate(@CompileTimeConstant final String alias) {
        return QueryText.ofTemplate("validFrom <= :date and (%1$s.validTo is null or %1$s.validTo > :date)",
                QueryText.ofConstant(alias));
    }

    // The row is of the realm, and so are the terms of its period of service. With the realm, PostgreSQL could read
    // every term of a realm that the statistics do not know yet.
    private static QueryText presentOnDate(@CompileTimeConstant final String row, @CompileTimeConstant final String t) {
        return QueryText.ofTemplate("""
                exists (select 1 from PeriodOfServiceTermsEntity %2$s
                    where %2$s.periodOfServiceId = %1$s.periodOfServiceId and %2$s.status = 'ACTIVE'
                    and %2$s.%3$s)""", QueryText.ofConstant(row), QueryText.ofConstant(t), onDate(t));
    }

    private static QueryText isActingHead(@CompileTimeConstant final String row, @CompileTimeConstant final String k) {
        return QueryText.ofTemplate(
                "exists (select 1 from RefItemEntity %2$s where %2$s.id = %1$s.kindId and %2$s.actingHead = true)",
                QueryText.ofConstant(row), QueryText.ofConstant(k));
    }

    // True when the unit of the row has a present acting head. Each use gets its own aliases.
    private static QueryText actingPresent(@CompileTimeConstant final String row,
            @CompileTimeConstant final String prefix) {
        return QueryText.ofTemplate("""
                exists (select 1 from AssignmentEntity %2$s where %2$s.orgUnitId = %1$s.orgUnitId
                    and %2$s.head = true and %2$s.%3$s and %4$s and %5$s)""",
                QueryText.ofConstant(row), QueryText.ofConstant(prefix + "r"), onDate(prefix + "r"),
                presentOnDate(prefix + "r", prefix + "rt"), isActingHead(prefix + "r", prefix + "rk"));
    }

    // A head row of the date that counts as a head of its unit.
    private static QueryText leadsUnit(@CompileTimeConstant final String row) {
        return QueryText.ofTemplate("(%1$s.head = true and %2$s and (%3$s or not %4$s))", QueryText.ofConstant(row),
                presentOnDate(row, row + "1t"), isActingHead(row, row + "1k"), actingPresent(row, row + "1"));
    }

    // A head row of the date. Its person looks above the unit, also when an acting head leads it.
    private static QueryText looksAbove(@CompileTimeConstant final String row) {
        return QueryText.ofTemplate("(%1$s.head = true)", QueryText.ofConstant(row));
    }

    // A unit that the manager leads below another one is reached twice in Down. Units counts it once, from the top.
    // The database goes down from the line units that the manager leads. It does not go below an org unit that
    // has a head of its own, nor into a lateral unit. So a read of one page does not load the tree or the people of
    // the whole realm.
    // Each step takes the hierarchy and the realm from the row of the parent, for the reason in TreeQuery.treeClause.
    // The other rows are found by the manager, a unit, or an assignment of the realm, so they are of the realm too.
    private static QueryText reportsQuery(@CompileTimeConstant final String beforeRows,
            @CompileTimeConstant final String afterRows) {
        return QueryText.ofTemplate("""
                with Down as (
                    select a.orgUnitId as id, 0 as depth, 1 as open, cast(:hierarchyId as String) as hierarchyId,
                        e.realmId as realmId
                    from PeriodOfServiceEntity e join AssignmentEntity a on a.periodOfServiceId = e.id
                    where e.personId = :managerId and %12$s and a.%1$s and %6$s
                    and not exists (select 1 from OrgUnitVersionEntity gv, RefItemEntity g
                        where gv.orgUnitId = a.orgUnitId and gv.%9$s and g.id = gv.unitTypeId
                        and g.unitCategory = 'LATERAL_UNIT')
                    union all
                    select l.childId as id, d.depth + 1 as depth,
                        case when exists (select 1 from AssignmentEntity h join PeriodOfServiceEntity he
                                on he.id = h.periodOfServiceId
                            where h.orgUnitId = l.childId and he.personId <> :managerId
                            and h.%2$s and %7$s) then 0 else 1 end as open,
                        d.hierarchyId as hierarchyId, d.realmId as realmId
                    from Down d
                    join OrgUnitLinkEntity l on l.parentId = d.id and l.hierarchyId = d.hierarchyId
                        and l.realmId = d.realmId and l.%3$s
                    join OrgUnitVersionEntity v on v.orgUnitId = l.childId and v.%4$s
                    where d.open = 1 and not exists (select 1 from RefItemEntity g where g.id = v.unitTypeId
                        and g.unitCategory = 'LATERAL_UNIT')
                ) cycle id set looped,
                Units as (select d.id as id, min(d.depth) as depth, max(d.open) as open from Down d group by d.id)%10$s
                select 0 as derived, 0 as depth, a.orgUnitId as orgUnitId, a.assignmentId as assignmentId,
                    l.id as lineId, l.kind as kind, e.personId as personId, p.userId as userId
                from ReportingLineEntity l
                join AssignmentEntity a on a.assignmentId = l.assignmentId and a.%1$s
                join PeriodOfServiceEntity e on e.id = a.periodOfServiceId
                join PersonEntity p on p.id = e.personId
                where l.managerPersonId = :managerId and %12$s and l.%3$s
                union all
                select 1 as derived, d.depth as depth, a.orgUnitId as orgUnitId, a.assignmentId as assignmentId,
                    cast(null as String) as lineId, 'SOLID' as kind, e.personId as personId, p.userId as userId
                from Units d
                join AssignmentEntity a on a.orgUnitId = d.id and a.%1$s
                join PeriodOfServiceEntity e on e.id = a.periodOfServiceId
                join PersonEntity p on p.id = e.personId
                where e.personId <> :managerId
                and ((d.depth = 0 and not %8$s) or (d.depth > 0 and d.open = 1) or (d.depth > 0 and d.open = 0
                    and %8$s))
                and not exists (select 1 from ReportingLineEntity s
                    where s.assignmentId = a.assignmentId and s.kind = 'SOLID' and s.%5$s)%11$s""",
                onDate("a"), onDate("h"), onDate("l"), onDate("v"), onDate("s"), leadsUnit("a"), leadsUnit("h"),
                looksAbove("a"), onDate("gv"), QueryText.ofConstant(beforeRows), QueryText.ofConstant(afterRows),
                QueryText.ofConstant(MANAGER_IN_REALM));
    }

    // The manager is found by the ID alone, for the reason in Rows.inRealm. With the realm of the manager on the rows,
    // as Rows.ofRecord gives it, PostgreSQL also read the lines of the whole realm when the statistics knew many realms.
    private static final String MANAGER_IN_REALM =
            "(select m.realmId from PersonEntity m where m.id = :managerId) = :realmId";

    // HQL binds an order by after a union to the last part only. So the rows of both parts go into one more table of
    // the with clause, and the list sorts them there.
    private static final QueryText REPORTS = reportsQuery(",\nReports as (\n", """

            )
            select r.derived, r.depth, r.orgUnitId, r.assignmentId, r.lineId, r.kind, r.personId, r.userId
            from Reports r order by r.derived, r.depth, r.orgUnitId, r.assignmentId, r.lineId""");

    // The count needs the rows of both parts of the union too.
    private static final QueryText COUNT_REPORTS =
            reportsQuery(",\nReports as (\n", "\n)\nselect count(*) from Reports r");

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaReportingLineStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public Optional<ReportingLine> findById(ReportingLineId id) {
        return findEntity(id.value()).map(JpaReportingLineStore::toDomain);
    }

    // The lines of these reads are found by an ID alone, for the reason in Rows.inRealm.
    @Override
    public List<ReportingLine> findByAssignment(AssignmentId assignmentId) {
        return listByQuery("""
                select l from ReportingLineEntity l where l.assignmentId = :value
                order by l.validFrom, l.id""", assignmentId.value());
    }

    // The manager comes in the same query, because each line reads the user of its manager.
    @Override
    public List<ReportingLine> findByAssignments(Collection<AssignmentId> assignmentIds) {
        if (assignmentIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery(QueryText.ofTemplate("""
                        select l from ReportingLineEntity l join fetch l.manager where %s
                        order by l.validFrom, l.id""", ManyIds.isOneOf("l.assignmentId", "ids")).toQueryString(),
                        ReportingLineEntity.class)
                .setParameter("ids", ManyIds.textsOf(assignmentIds))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, l -> l.realmId))
                .map(JpaReportingLineStore::toDomain)
                .toList();
    }

    @Override
    public List<ReportingLine> findByManager(PersonId managerPersonId) {
        return listByQuery("""
                select l from ReportingLineEntity l where l.managerPersonId = :value
                order by l.validFrom, l.id""", managerPersonId.value());
    }

    private List<ReportingLine> listByQuery(@CompileTimeConstant final String query, String value) {
        return em.createQuery(QueryText.ofConstant(query).toQueryString(), ReportingLineEntity.class)
                .setParameter("value", value)
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, l -> l.realmId))
                .map(JpaReportingLineStore::toDomain)
                .toList();
    }

    // Only the user of the person comes with each row. Loading the persons was slower, as #885 measured.
    @Override
    public List<ReportingLine> listOn(LocalDate date, String afterId, int max) {
        return em.createQuery("""
                        select l, m.userId from ReportingLineEntity l join l.manager m where l.realmId = :realmId
                        and l.validFrom <= :date and (l.validTo is null or l.validTo > :date) and l.id > :after
                        order by l.id""", Object[].class)
                .setParameter("realmId", realmId.value())
                .setParameter("date", date)
                .setParameter("after", afterId == null ? "" : afterId)
                .setMaxResults(max)
                .getResultList().stream()
                .map(row -> toDomain((ReportingLineEntity) row[0], StoredIds.userId((String) row[1])))
                .toList();
    }

    @Override
    public void insertNew(ReportingLine line) {
        ReportingLineEntity entity = new ReportingLineEntity();
        entity.id = line.id().value();
        entity.realmId = realmId.value();
        entity.assignmentId = line.assignmentId().value();
        entity.managerPersonId = line.managerPersonId().value();
        // The same session reads the row back, and it then needs the person.
        entity.manager = em.getReference(PersonEntity.class, line.managerPersonId().value());
        entity.kind = line.kind().name();
        entity.validFrom = line.period().from();
        entity.validTo = line.period().to();
        entity.version = line.version();
        entity.counted = true;
        em.persist(entity);
    }

    @Override
    public void updateAll(List<ReportingLine> lines) {
        for (ReportingLine line : lines) {
            ReportingLineEntity entity = findEntity(line.id().value()).orElseThrow();
            entity.validFrom = line.period().from();
            entity.validTo = line.period().to();
            entity.countUp();
        }
    }

    @Override
    public void deleteAll(Collection<ReportingLineId> ids) {
        List<ReportingLineEntity> found = ids.stream().map(id -> findEntity(id.value())).flatMap(Optional::stream)
                .toList();
        ExternalIds.deleteOfAll(em, realmId, "REPORTING_LINE", found.stream().map(entity -> entity.id).toList());
        found.forEach(em::remove);
        em.flush();
    }

    // The realm filter keeps one realm from reaching the rows of another by ID.
    private Optional<ReportingLineEntity> findEntity(String id) {
        ReportingLineEntity entity = Rows.findByKey(em, ReportingLineEntity.class, id);
        return entity != null && entity.realmId.equals(realmId.value()) ? Optional.of(entity) : Optional.empty();
    }

    static ReportingLine toDomain(ReportingLineEntity e) {
        return toDomain(e, StoredIds.userId(e.manager.userId));
    }

    static ReportingLine toDomain(ReportingLineEntity e, UserId userId) {
        return new ReportingLine(new ReportingLineId(e.id), new AssignmentId(e.assignmentId),
                new PersonId(e.managerPersonId), userId,
                ReportingLine.LineKind.valueOf(e.kind),
                new ValidPeriod(e.validFrom, e.validTo), e.version);
    }

    @Override
    public List<DirectReport> reportsOn(HierarchyId hierarchyId, PersonId managerPersonId, LocalDate date, int first,
            int max) {
        return reportsQuery(REPORTS, hierarchyId, managerPersonId, date, Object[].class)
                .setFirstResult(first)
                .setMaxResults(max)
                .getResultList().stream()
                .map(row -> new DirectReport(new PersonId((String) row[6]), StoredIds.userId((String) row[7]),
                        ReportingLine.LineKind.valueOf((String) row[5]), ((Number) row[0]).intValue() == 1,
                        StoredIds.reportingLineId((String) row[4]), new AssignmentId((String) row[3]),
                        new OrgUnitId((String) row[2])))
                .toList();
    }

    @Override
    public long countReportsOn(HierarchyId hierarchyId, PersonId managerPersonId, LocalDate date) {
        return reportsQuery(COUNT_REPORTS, hierarchyId, managerPersonId, date, Long.class).getSingleResult();
    }

    private <T> TypedQuery<T> reportsQuery(QueryText text, HierarchyId hierarchyId, PersonId managerPersonId,
            LocalDate date, Class<T> type) {
        return em.createQuery(text.toQueryString(), type)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", hierarchyId.value())
                .setParameter("managerId", managerPersonId.value())
                .setParameter("date", date);
    }

    @Override
    public <T> T readHiddenToo(Supplier<T> reads) {
        return ReadLimit.readHiddenToo(em, reads);
    }
}
