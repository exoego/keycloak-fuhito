package net.exoego.keycloak.fuhito.jpa;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.google.errorprone.annotations.CompileTimeConstant;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaDelete;

import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * Removal of the rows of this extension that belong to one realm or to one person.
 */
public final class RealmData {

    // Children come before the rows they refer to.
    static final List<Class<?>> ENTITIES = List.of(
            RemovedIdEntity.class,
            RemovedIdKeyEntity.class,
            ErasureEntity.class,
            PersonMaskEntity.class,
            ReportingLineEntity.class,
            UnitRoleEntity.class,
            QualificationEntity.class,
            ChangeLogEntity.class,
            ChangeLogCounterEntity.class,
            ChangeOrderEntity.class,
            AssignmentEntity.class,
            AssignmentVersionEntity.class,
            PeriodOfServiceTermsEntity.class,
            PeriodOfServiceEntity.class,
            EmploymentEntity.class,
            PersonNameEntity.class,
            PersonEntity.class,
            OrgUnitSuccessionEntity.class,
            OrgUnitLinkEntity.class,
            OrgUnitVersionNameEntity.class,
            OrgUnitVersionEntity.class,
            OrgUnitEntity.class,
            RefItemNameEntity.class,
            RefItemEntity.class,
            RefKindNameEntity.class,
            RealmKindEntity.class,
            AttributeDefinitionEntity.class,
            ExternalIdEntity.class,
            JobRunEntity.class,
            HierarchyEntity.class);

    // The record of what happened, and the state of jobs, stay over a restore. So do the records of erases, which
    // the restore does again, and the removed IDs, which no export has. The masks come back as the export has them.
    private static final Set<Class<?>> KEPT_BY_RESTORE = Set.of(ChangeLogEntity.class, ChangeLogCounterEntity.class,
            JobRunEntity.class, ErasureEntity.class, RemovedIdEntity.class, RemovedIdKeyEntity.class);

    // The rows of a person are found by the person alone. Each delete checks the realm of its rows against the realm
    // of the person.
    private static final QueryText PERIODS_OF_SERVICE = QueryText.ofConstant(
            "select e.id from PeriodOfServiceEntity e where e.personId = :personId");

    private static final QueryText ASSIGNMENTS = QueryText.ofTemplate(
            "select a.assignmentId from AssignmentEntity a where a.periodOfServiceId in (%s)", PERIODS_OF_SERVICE);

    // The order matters, because later queries read rows of earlier ones.
    private static final List<QueryText> PERSON_DELETES = List.of(
            // The IDs that systems have for the person and for the records of the person. PostgreSQL looks up each
            // pair of a kind and a record in the unique key of the IDs. A condition with "or" for each kind would
            // read the IDs of every realm.
            QueryText.ofTemplate("""
            delete from ExternalIdEntity x where %s and (x.kind, x.resourceId) in (
            select 'PERSON', p.id from PersonEntity p where p.id = :personId
            union all select 'PERIOD_OF_SERVICE', e.id from PeriodOfServiceEntity e where e.personId = :personId
            union all select 'ASSIGNMENT', a.assignmentId from AssignmentEntity a where a.periodOfServiceId in (%s)
            union all select 'QUALIFICATION', q.id from QualificationEntity q where q.personId = :personId
            union all select 'REPORTING_LINE', r.id from ReportingLineEntity r where r.managerPersonId = :personId
            union all select 'REPORTING_LINE', r.id from ReportingLineEntity r where r.assignmentId in (%s)
            union all select 'UNIT_ROLE', r.id from UnitRoleEntity r where r.periodOfServiceId in (%s))""",
                    ofPerson("x"), PERIODS_OF_SERVICE, ASSIGNMENTS, PERIODS_OF_SERVICE),
            // Lines where the person is the manager, and lines where the person reports. Each takes its own index.
            QueryText.ofConstant("delete from ReportingLineEntity r where r.managerPersonId = :personId and ")
                    .followedBy(ofPerson("r")),
            QueryText.ofTemplate("delete from ReportingLineEntity r where r.assignmentId in (%s) and %s",
                    ASSIGNMENTS, ofPerson("r")),
            QueryText.ofTemplate("delete from UnitRoleEntity r where r.periodOfServiceId in (%s) and %s",
                    PERIODS_OF_SERVICE, ofPerson("r")),
            QueryText.ofTemplate("delete from AssignmentEntity x where x.periodOfServiceId in (%s) and %s",
                    PERIODS_OF_SERVICE, ofPerson("x")),
            QueryText.ofTemplate("delete from PeriodOfServiceTermsEntity x where x.periodOfServiceId in (%s) and %s",
                    PERIODS_OF_SERVICE, ofPerson("x")),
            QueryText.ofConstant("delete from QualificationEntity q where q.personId = :personId and ")
                    .followedBy(ofPerson("q")),
            QueryText.ofConstant("""
                    delete from PersonMaskEntity m where m.realmId = :realmId and m.personId = :personId"""),
            QueryText.ofConstant("delete from PeriodOfServiceEntity e where e.personId = :personId and ")
                    .followedBy(ofPerson("e")),
            QueryText.ofConstant("delete from EmploymentEntity m where m.personId = :personId and ")
                    .followedBy(ofPerson("m")),
            QueryText.ofConstant(
                    "delete from PersonNameEntity n where n.realmId = :realmId and n.personId = :personId"),
            QueryText.ofConstant("delete from PersonEntity p where p.id = :personId and ").followedBy(ofPerson("p")));

    private RealmData() {
    }

    /**
     * Deletes every row of a realm that a restore replaces.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     */
    public static void deleteForRestore(EntityManager em, RealmId realmId) {
        ENTITIES.stream()
                .filter(entity -> !KEPT_BY_RESTORE.contains(entity))
                .forEach(entity -> deleteOfRealm(em, entity, realmId));
    }

    /**
     * Deletes every row of a realm.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     */
    public static void deleteAllRows(EntityManager em, RealmId realmId) {
        // The row for writes goes first, so that the removal waits for the writes of the realm that run. The delete
        // does not see a row that a first write added and has not ended. Adding the row waits for that write. A
        // restore keeps the row.
        RowLocks.addRow(em, realmId);
        deleteOfRealm(em, RealmWriteEntity.class, realmId);
        ENTITIES.forEach(entity -> deleteOfRealm(em, entity, realmId));
    }

    // The criteria API names the entity by its class, so no query text is put together.
    private static <T> void deleteOfRealm(EntityManager em, Class<T> entity, RealmId realmId) {
        CriteriaBuilder builder = em.getCriteriaBuilder();
        CriteriaDelete<T> delete = builder.createCriteriaDelete(entity);
        delete.where(builder.equal(delete.from(entity).get("realmId"), realmId.value()));
        // sloplint-allow(custom/query-text-source): a criteria delete has no text
        em.createQuery(delete).executeUpdate();
    }

    /**
     * Erases every row about one person, for a request to delete personal data, and keeps the ID of the person
     * and the time. Removal of a user from Keycloak does not call this.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param personId the ID of the person
     * @param erasedAt the time of the erase
     */
    public static void erasePerson(EntityManager em, RealmId realmId, PersonId personId, Instant erasedAt) {
        deletePerson(em, realmId, personId);
        recordErasure(em, realmId, personId, erasedAt);
    }

    /**
     * Keeps the ID of an erased person and the time, unless the realm has them already.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param personId the ID of the person
     * @param erasedAt the time of the erase
     */
    static void recordErasure(EntityManager em, RealmId realmId, PersonId personId, Instant erasedAt) {
        boolean recorded = !em.createQuery("""
                        select e.id from ErasureEntity e where e.realmId = :realmId and e.personId = :personId""",
                        String.class)
                .setParameter("realmId", realmId.value())
                .setParameter("personId", personId.value())
                .getResultList()
                .isEmpty();
        if (!recorded) {
            ErasureEntity record = new ErasureEntity();
            record.id = UUID.randomUUID().toString();
            record.realmId = realmId.value();
            record.personId = personId.value();
            record.erasedAt = erasedAt;
            em.persist(record);
        }
    }

    /**
     * Deletes every row about one person. These are the periods of service of the person with their terms, assignments,
     * and roles over org units, the qualifications, the reporting lines, and the person record itself with its names.
     * The entries of the change log stay, because they hold only IDs. The realm remembers the IDs that systems
     * have for the person and the user of the person as hashes, so that a later write does not bring the person
     * back.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param personId the ID of the person
     */
    public static void deletePerson(EntityManager em, RealmId realmId, PersonId personId) {
        new JpaRemovedIds(em, realmId).rememberErased(personId);
        // The versions of the assignments go after the rows that refer to them. A version left behind would give a
        // later assignment with the same ID the old version. The IDs come from rows of the realm, so the delete finds
        // the versions by their IDs alone.
        List<String> assignmentIds = em.createQuery(QueryText.ofTemplate("""
                        select distinct a.realmId, a.assignmentId from AssignmentEntity a
                        where a.periodOfServiceId in (%s)""", PERIODS_OF_SERVICE).toQueryString(), Object[].class)
                .setParameter("personId", personId.value())
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, row -> (String) row[0]))
                .map(row -> (String) row[1])
                .toList();
        PERSON_DELETES.forEach(query -> em.createQuery(query.toQueryString())
                .setParameter("realmId", realmId.value())
                .setParameter("personId", personId.value())
                .executeUpdate());
        if (!assignmentIds.isEmpty()) {
            em.createQuery(QueryText.ofTemplate("delete from AssignmentVersionEntity v where %s",
                    ManyIds.isOneOf("v.id", "ids")).toQueryString())
                    .setParameter("ids", ManyIds.arrayOf(assignmentIds))
                    .executeUpdate();
        }
    }

    private static QueryText ofPerson(@CompileTimeConstant final String alias) {
        return Rows.ofRecord(alias + ".realmId", "PersonEntity", "id", "personId");
    }

    /**
     * Removes the link to a Keycloak organization from the org unit that has it, and counts up the version of the
     * unit. Nobody wrote the unit, so the caller records a propagated change of it.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param organizationId the ID of the organization
     * @return the IDs of the units that had the link
     * @throws ArithmeticException when a unit has the largest version
     */
    public static List<String> unlinkOrganization(EntityManager em, RealmId realmId, OrganizationId organizationId) {
        List<OrgUnitEntity> units = em.createQuery("""
                        select u from OrgUnitEntity u
                        where u.realmId = :realmId and u.keycloakOrganizationId = :organizationId""",
                        OrgUnitEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("organizationId", organizationId.value())
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
        units.forEach(unit -> {
            unit.keycloakOrganizationId = null;
            unit.countUp();
        });
        return units.stream().map(unit -> unit.id).toList();
    }

    /**
     * Finds the person of a user whose record has no names. The read of such a person gives the name of the user.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param userId the ID of the user
     * @return the ID of the person, or empty when the user has no person or the person has names
     */
    public static Optional<String> personNamedByUser(EntityManager em, RealmId realmId, UserId userId) {
        return em.createQuery("""
                        select p.id from PersonEntity p
                        where p.realmId = :realmId and p.userId = :userId
                        and not exists (select n.personId from PersonNameEntity n where n.personId = p.id)""",
                        String.class)
                .setParameter("realmId", realmId.value())
                .setParameter("userId", userId.value())
                .getResultList().stream()
                .findFirst();
    }
}
