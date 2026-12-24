package net.exoego.keycloak.fuhito.jpa;

import com.google.errorprone.annotations.CompileTimeConstant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.HolderFilter;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.UnitRoleStore;

/**
 * Stores the roles over org units of one realm in the database of Keycloak.
 */
public class JpaUnitRoleStore implements UnitRoleStore {

    private static final String FROM_PERSON = """
             from UnitRoleEntity r
            join PeriodOfServiceEntity e on e.id = r.periodOfServiceId
            join PersonEntity p on p.id = e.personId
            where r.realmId = :realmId and %s""";

    private static final String WITH_PERSON = "select r, e.personId, p.userId" + FROM_PERSON;

    // With "|| ''", PostgreSQL cannot find the roles by IDX_FUHITO_UNIT_ROLE_ROLE, so a read that names the org unit
    // finds them by the unit. While the statistics did not know a new realm, a plain comparison took that index and
    // read every unit role of the role.
    private static final String ROLE_OF_UNIT = "r.roleId || '' = :roleId";

    // The database goes up from the unit, so a read does not load the tree. The walk looks up each step as
    // JpaOrgUnitStore.LINE does, and the last row has no unit.
    // The nearest unit of each role comes from the roles that the read finds. PostgreSQL expects about 100 units in
    // the walk, so a second read of the roles found them by the role in every realm, or read the whole table.
    private static final QueryText HOLDERS = QueryText.ofTemplate("""
            with Above as (
                select u.id as id, 0 as depth, u.realmId as realmId
                from OrgUnitEntity u
                where u.id = :orgUnitId
                union all
                select %1$s as id, a.depth + 1 as depth, a.realmId as realmId
                from Above a where a.id is not null
            ) cycle id set looped,
            Holders as (
                select r.id as id, r.periodOfServiceId as periodOfServiceId, e.personId as personId, p.userId as userId,
                    r.orgUnitId as orgUnitId, r.roleId as roleId, r.includesDescendants as includesDescendants,
                    r.validFrom as validFrom, r.validTo as validTo, r.version as version, k.code as code,
                    a.depth as depth, min(a.depth) over (partition by r.roleId) as nearest
                from Above a
                join UnitRoleEntity r on r.orgUnitId = a.id and r.realmId = :realmId and r.%2$s
                join PeriodOfServiceEntity e on e.id = r.periodOfServiceId
                join PersonEntity p on p.id = e.personId
                join RefItemEntity k on k.id = r.roleId
                where a.realmId = :realmId and a.looped = false and (a.depth = 0 or r.includesDescendants = true)%%s
            )
            select %%s from Holders h%%s""", TreeQuery.parentOf("a.id", "hierarchyId"), TreeQuery.onDate("r"));

    private static final String HOLDER = "h.id, h.periodOfServiceId, h.personId, h.userId, h.orgUnitId, h.roleId,"
            + " h.includesDescendants, h.validFrom, h.validTo, h.version";

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaUnitRoleStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public Optional<UnitRole> findById(UnitRoleId id) {
        return listByQuery(em.createQuery(
                        QueryText.ofTemplate(WITH_PERSON, QueryText.ofConstant("r.id = :id")).toQueryString(),
                        Object[].class)
                .setParameter("id", id.value()))
                .stream().findFirst();
    }

    @Override
    public List<UnitRole> findByPeriodOfService(PeriodOfServiceId periodOfServiceId) {
        QueryText text = QueryText.ofTemplate(WITH_PERSON,
                QueryText.ofConstant("r.periodOfServiceId = :periodOfServiceId order by r.validFrom, r.id"));
        return listByQuery(em.createQuery(text.toQueryString(), Object[].class)
                .setParameter("periodOfServiceId", periodOfServiceId.value()));
    }

    @Override
    public List<UnitRole> findByPeriodsOfService(Collection<PeriodOfServiceId> periodOfServiceIds) {
        QueryText text = QueryText.ofTemplate(WITH_PERSON,
                ManyIds.isOneOf("r.periodOfServiceId", "periodOfServiceIds")
                        .followedBy(" order by r.periodOfServiceId, r.validFrom, r.id"));
        return listByQuery(em.createQuery(text.toQueryString(), Object[].class)
                .setParameter("periodOfServiceIds", ManyIds.textsOf(periodOfServiceIds)));
    }

    @Override
    public List<UnitRole> holdersOn(HolderFilter filter, int first, int max) {
        return ReadLimit.readHiddenPeopleToo(em, () -> holdersQuery(filter, false, Object[].class)
                .setFirstResult(first)
                .setMaxResults(max)
                .getResultList()).stream()
                .map(row -> new UnitRole(new UnitRoleId((String) row[0]), new PeriodOfServiceId((String) row[1]),
                        new PersonId((String) row[2]),
                        StoredIds.userId((String) row[3]), new OrgUnitId((String) row[4]),
                        StoredIds.refItemId((String) row[5]),
                        (Boolean) row[6], new ValidPeriod((LocalDate) row[7], (LocalDate) row[8]), (Long) row[9]))
                .toList();
    }

    @Override
    public long countHoldersOn(HolderFilter filter) {
        return ReadLimit.readHiddenPeopleToo(em, () -> holdersQuery(filter, true, Long.class).getSingleResult());
    }

    private <T> TypedQuery<T> holdersQuery(HolderFilter filter, boolean count, Class<T> type) {
        QueryText text = HOLDERS.filledWith(
                        QueryText.ofConstant(filter.roleId() == null ? "" : " and " + ROLE_OF_UNIT),
                        QueryText.ofConstant(count ? "count(h.id)" : HOLDER),
                        QueryText.ofConstant(filter.nearest() ? " where h.depth = h.nearest" : ""))
                .followedBy(count ? "" : " order by h.depth, h.code, h.id");
        TypedQuery<T> query = em.createQuery(text.toQueryString(), type)
                .setParameter("realmId", realmId.value())
                .setParameter("hierarchyId", filter.hierarchyId().value())
                .setParameter("orgUnitId", filter.orgUnitId().value())
                .setParameter("date", filter.date());
        if (filter.roleId() != null) {
            query.setParameter("roleId", filter.roleId().value());
        }
        return query;
    }

    @Override
    public List<UnitRole> ofPersonOn(PersonId personId, LocalDate date, int first, int max) {
        return listByQuery(ofPersonQuery(WITH_PERSON, " order by r.validFrom, r.id", personId, date, Object[].class)
                .setFirstResult(first)
                .setMaxResults(max));
    }

    @Override
    public long countOfPersonOn(PersonId personId, LocalDate date) {
        return ofPersonQuery("select count(r)" + FROM_PERSON, "", personId, date, Long.class)
                .setParameter("realmId", realmId.value())
                .getSingleResult();
    }

    private <T> TypedQuery<T> ofPersonQuery(@CompileTimeConstant final String select,
            @CompileTimeConstant final String order, PersonId personId, LocalDate date, Class<T> type) {
        QueryText text = QueryText.ofTemplate(select, QueryText.ofConstant("e.personId = :personId and r.")
                .followedBy(TreeQuery.onDate("r")).followedBy(order));
        return em.createQuery(text.toQueryString(), type)
                .setParameter("personId", personId.value())
                .setParameter("date", date);
    }

    private List<UnitRole> listByQuery(TypedQuery<Object[]> query) {
        return ReadLimit.readHiddenPeopleToo(em, () -> query.setParameter("realmId", realmId.value())
                .getResultList()).stream()
                .map(row -> {
                    UnitRoleEntity e = (UnitRoleEntity) row[0];
                    return new UnitRole(new UnitRoleId(e.id), new PeriodOfServiceId(e.periodOfServiceId),
                            new PersonId((String) row[1]),
                            StoredIds.userId((String) row[2]),
                            new OrgUnitId(e.orgUnitId),
                            StoredIds.refItemId(e.roleId), e.includesDescendants,
                            new ValidPeriod(e.validFrom, e.validTo), e.version);
                })
                .toList();
    }

    // Each piece is a fixed text. The values of the search go in as parameters.
    private <T> TypedQuery<T> searchQuery(UnitRoleStore.UnitRoleFilter search, String afterId, boolean count,
            Class<T> type) {
        // A search by a role or an org unit finds its unit roles by these.
        QueryText ofRole = QueryText.ofConstant(
                search.orgUnitId() == null ? " and r.roleId = :roleId" : " and " + ROLE_OF_UNIT);
        QueryText found = QueryText.ofConstant(count ? "select count(r)" : "select r.id as id")
                .followedBy(" from UnitRoleEntity r where ")
                .followedBy(count || search.roleId() != null || search.orgUnitId() != null
                        ? QueryText.ofConstant("r.realmId = :realmId") : Rows.ofPage("r.realmId"))
                .followedBy(" and r.").followedBy(TreeQuery.onDate("r"))
                .followedBy(search.roleId() == null ? QueryText.EMPTY : ofRole)
                .followedBy(search.orgUnitId() == null ? "" : " and r.orgUnitId = :orgUnitId")
                .followedBy(afterId == null ? "" : " and r.id > :afterId");
        QueryText text = count ? found
                : Rows.pageOfIds("r, e.personId, p.userId", "UnitRoleEntity",
                        "join PeriodOfServiceEntity e on e.id = r.periodOfServiceId join PersonEntity p on p.id = "
                        + "e.personId", found.followedBy(" order by r.id"));
        TypedQuery<T> query = em.createQuery(text.toQueryString(), type)
                .setParameter("realmId", realmId.value())
                .setParameter("date", search.date());
        if (search.roleId() != null) {
            query.setParameter("roleId", search.roleId().value());
        }
        if (search.orgUnitId() != null) {
            query.setParameter("orgUnitId", search.orgUnitId().value());
        }
        if (afterId != null) {
            query.setParameter("afterId", afterId);
        }
        return query;
    }

    @Override
    public List<UnitRole> searchOn(UnitRoleStore.UnitRoleFilter search, String afterId, int first, int max) {
        return listByQuery(Rows.bindPage(searchQuery(search, afterId, false, Object[].class), first, max));
    }

    @Override
    public long countSearchOn(UnitRoleStore.UnitRoleFilter search) {
        return searchQuery(search, null, true, Long.class).getSingleResult();
    }

    @Override
    public void insertAll(List<UnitRole> roles) {
        for (UnitRole role : roles) {
            UnitRoleEntity entity = new UnitRoleEntity();
            entity.id = role.id().value();
            entity.realmId = realmId.value();
            entity.periodOfServiceId = role.periodOfServiceId().value();
            entity.orgUnitId = role.orgUnitId().value();
            entity.roleId = ExtensionId.textOf(role.roleId());
            entity.includesDescendants = role.includesDescendants();
            entity.validFrom = role.period().from();
            entity.validTo = role.period().to();
            entity.version = role.version();
            entity.counted = true;
            em.persist(entity);
        }
        em.flush();
    }

    @Override
    public void updateAll(List<UnitRole> roles) {
        for (UnitRole role : roles) {
            UnitRoleEntity entity = Rows.requireInRealm(em, UnitRoleEntity.class, role.id().value(), realmId,
                    found -> found.realmId);
            entity.validFrom = role.period().from();
            entity.validTo = role.period().to();
            entity.countUp();
        }
    }

    @Override
    public void deleteAll(Collection<UnitRoleId> ids) {
        List<UnitRoleEntity> found = ids.stream()
                .map(id -> em.find(UnitRoleEntity.class, id.value()))
                .filter(entity -> entity != null && entity.realmId.equals(realmId.value()))
                .toList();
        ExternalIds.deleteOfAll(em, realmId, "UNIT_ROLE", found.stream().map(entity -> entity.id).toList());
        found.forEach(em::remove);
        em.flush();
    }
}
