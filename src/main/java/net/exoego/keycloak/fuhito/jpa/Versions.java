package net.exoego.keycloak.fuhito.jpa;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.RealmId;

/**
 * Counts up the version of a resource whose writes can change several rows, such as an org unit with its periods
 * and its parents, a reference item with its names, or any resource with its IDs of other systems. Each write counts
 * it up once, however many rows it changes.
 */
public final class Versions {

    private Versions() {
    }

    /**
     * Counts up a version by one.
     *
     * @param version the version
     * @return the next version
     * @throws ArithmeticException when the version is the largest long. A version that wraps around would be one
     *         that the resource had long before, so a caller that read it then could write again.
     */
    static long nextAfter(long version) {
        return Math.addExact(version, 1);
    }

    static void countUpOrgUnit(EntityManager em, RealmId realmId, String id) {
        Rows.requireInRealm(em, OrgUnitEntity.class, id, realmId, row -> row.realmId).countUp();
    }

    static void countUpRefItem(EntityManager em, RealmId realmId, String id) {
        Rows.requireInRealm(em, RefItemEntity.class, id, realmId, row -> row.realmId).countUp();
    }

    /**
     * Counts up the version of a person whose read changed with no write of it. The caller locked the person, and
     * records a propagated change of it.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param id the ID of the person
     * @throws ArithmeticException when the person has the largest version
     */
    public static void countUpPerson(EntityManager em, RealmId realmId, String id) {
        Rows.requireInRealm(em, PersonEntity.class, id, realmId, row -> row.realmId).countUp();
    }

    static void countUpPeriodOfService(EntityManager em, RealmId realmId, String id) {
        Rows.requireInRealm(em, PeriodOfServiceEntity.class, id, realmId, row -> row.realmId).countUp();
    }

    static void countUpQualification(EntityManager em, RealmId realmId, String id) {
        Rows.requireInRealm(em, QualificationEntity.class, id, realmId, row -> row.realmId).countUp();
    }

    static void countUpReportingLine(EntityManager em, RealmId realmId, String id) {
        Rows.requireInRealm(em, ReportingLineEntity.class, id, realmId, row -> row.realmId).countUp();
    }

    static void countUpUnitRole(EntityManager em, RealmId realmId, String id) {
        Rows.requireInRealm(em, UnitRoleEntity.class, id, realmId, row -> row.realmId).countUp();
    }

    static void countUpChangeOrder(EntityManager em, RealmId realmId, String id) {
        Rows.requireInRealm(em, ChangeOrderEntity.class, id, realmId, row -> row.realmId).countUp();
    }

    static void countUpRefKind(EntityManager em, RealmId realmId, String id) {
        Rows.requireInRealm(em, RealmKindEntity.class, id, realmId, row -> row.realmId).countUp();
    }

    static void countUpHierarchy(EntityManager em, RealmId realmId, String id) {
        Rows.requireInRealm(em, HierarchyEntity.class, id, realmId, HierarchyEntity::getRealmId).countUp();
    }

    static void countUpAttributeDefinition(EntityManager em, RealmId realmId, String id) {
        Rows.requireInRealm(em, AttributeDefinitionEntity.class, id, realmId, row -> row.realmId).countUp();
    }

    /**
     * Counts up the version of an assignment, once in a transaction.
     *
     * @param em the entity manager of the transaction
     * @param realmId the ID of the realm
     * @param assignmentId the ID of the assignment
     */
    static void countUpAssignment(EntityManager em, RealmId realmId, String assignmentId) {
        countUpAssignments(em, realmId, List.of(assignmentId));
    }

    /**
     * Counts up the version of several assignments, once in a transaction for each.
     *
     * @param em the entity manager of the transaction
     * @param realmId the ID of the realm
     * @param assignmentIds the IDs of the assignments
     * @return the version of each assignment that is stored
     */
    static Map<String, Long> countUpAssignments(EntityManager em, RealmId realmId, Collection<String> assignmentIds) {
        Map<String, Long> versions = new HashMap<>();
        if (assignmentIds.isEmpty()) {
            return versions;
        }
        em.createQuery(QueryText.ofTemplate("select v from AssignmentVersionEntity v where %s",
                ManyIds.isOneOf("v.id", "ids")).toQueryString(),
                        AssignmentVersionEntity.class)
                .setParameter("ids", ManyIds.arrayOf(assignmentIds))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, row -> row.realmId))
                .forEach(row -> versions.put(row.id, row.countUp()));
        return versions;
    }

    /**
     * Counts up the versions of org units with one statement, for a write that changed their reads without writing
     * them. A unit that a write of this transaction counted up already keeps its version. The IDs come from rows of
     * the realm, so the statement finds the units by their IDs alone, for the reason in {@link Rows#inRealm}.
     *
     * @param em the entity manager of the transaction
     * @param ids the IDs of the units
     */
    static void countUpOrgUnitsOfReads(EntityManager em, Collection<String> ids) {
        Set<String> wanted = new HashSet<>(ids);
        Set<String> counted = JpaLongWrite.releaseRows(em, OrgUnitEntity.class, row -> row.id, wanted);
        List<String> next = wanted.stream()
                .filter(id -> !counted.contains(id) && !JpaLongWrite.isMarkedCounted(OrgUnitEntity.class, id))
                .sorted()
                .toList();
        if (next.isEmpty()) {
            return;
        }
        em.createQuery(QueryText.ofTemplate("update OrgUnitEntity u set u.version = u.version + 1 where %s",
                ManyIds.isOneOf("u.id", "ids")).toQueryString())
                .setParameter("ids", ManyIds.arrayOf(next))
                .executeUpdate();
        JpaLongWrite.markCounted(OrgUnitEntity.class, next);
    }

    /**
     * Counts up the versions of assignments with one statement, as {@link #countUpOrgUnitsOfReads} does for org units.
     *
     * @param em the entity manager of the transaction
     * @param assignmentIds the IDs of the assignments
     */
    static void countUpAssignmentsOfReads(EntityManager em, Collection<String> assignmentIds) {
        Set<String> wanted = new HashSet<>(assignmentIds);
        Set<String> counted = JpaLongWrite.releaseRows(em, AssignmentVersionEntity.class, row -> row.id, wanted);
        List<String> next = wanted.stream()
                .filter(id -> !counted.contains(id) && !JpaLongWrite.isMarkedCounted(AssignmentVersionEntity.class, id))
                .sorted()
                .toList();
        if (next.isEmpty()) {
            return;
        }
        em.createQuery(QueryText.ofTemplate("update AssignmentVersionEntity v set v.version = v.version + 1 where %s",
                ManyIds.isOneOf("v.id", "ids")).toQueryString())
                .setParameter("ids", ManyIds.arrayOf(next))
                .executeUpdate();
        JpaLongWrite.markCounted(AssignmentVersionEntity.class, next);
    }

    // The IDs that systems have for a resource are part of it. The rows of many assignments are read together.
    static void countUpResources(EntityManager em, RealmId realmId, ExternalIdRow.ResourceKind kind,
            Collection<String> resourceIds) {
        if (kind == ExternalIdRow.ResourceKind.ASSIGNMENT) {
            countUpAssignments(em, realmId, resourceIds);
        } else {
            resourceIds.forEach(id -> countUpResource(em, realmId, kind, id));
        }
    }

    static void countUpResource(EntityManager em, RealmId realmId, ExternalIdRow.ResourceKind kind, String resourceId) {
        switch (kind) {
            case ORG_UNIT -> countUpOrgUnit(em, realmId, resourceId);
            case PERSON -> countUpPerson(em, realmId, resourceId);
            case PERIOD_OF_SERVICE -> countUpPeriodOfService(em, realmId, resourceId);
            case QUALIFICATION -> countUpQualification(em, realmId, resourceId);
            case ASSIGNMENT -> countUpAssignment(em, realmId, resourceId);
            case REPORTING_LINE -> countUpReportingLine(em, realmId, resourceId);
            case UNIT_ROLE -> countUpUnitRole(em, realmId, resourceId);
            case CHANGE_ORDER -> countUpChangeOrder(em, realmId, resourceId);
            case REF_ITEM -> countUpRefItem(em, realmId, resourceId);
            case REF_KIND -> countUpRefKind(em, realmId, resourceId);
            case HIERARCHY -> countUpHierarchy(em, realmId, resourceId);
            case ATTRIBUTE_DEFINITION -> countUpAttributeDefinition(em, realmId, resourceId);
        }
    }
}
