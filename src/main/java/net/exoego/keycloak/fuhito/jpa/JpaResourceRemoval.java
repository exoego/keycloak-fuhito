package net.exoego.keycloak.fuhito.jpa;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.store.ResourceRemoval;

/**
 * Removes resources that were made by mistake from the database of Keycloak.
 */
public class JpaResourceRemoval implements ResourceRemoval {

    // For each kind, the realms of the rows that refer to a resource, by the name that an error shows. The rows come
    // by the ID alone, for the reason in Rows.inRealm.
    private static final Map<RemovableResource, Map<String, QueryText>> DEPENDENTS = Map.of(
            RemovableResource.ORG_UNIT, Map.of(
                    "children",
                    QueryText.ofConstant("select distinct x.realmId from OrgUnitLinkEntity x where x.parentId = :id"),
                    "assignments",
                    QueryText.ofConstant("select distinct x.realmId from AssignmentEntity x where x.orgUnitId = :id"),
                    "periods-of-service",
                    QueryText.ofConstant(
                            "select distinct x.realmId from PeriodOfServiceEntity x where x.employerId = :id"),
                    "unitRoles",
                    QueryText.ofConstant("select distinct x.realmId from UnitRoleEntity x where x.orgUnitId = :id"),
                    "changeOrders",
                    QueryText.ofConstant("select distinct x.realmId from ChangeOrderEntity x where x.orgUnitId = :id"),
                    "successions", QueryText.ofConstant("""
                            select distinct x.realmId from OrgUnitSuccessionEntity x
                            where x.predecessorId = :id or x.successorId = :id"""),
                    "organization", QueryText.ofConstant("""
                            select distinct x.realmId from OrgUnitEntity x where x.id = :id
                            and x.keycloakOrganizationId is not null""")),
            RemovableResource.PERIOD_OF_SERVICE, Map.of(
                    "assignments",
                    QueryText.ofConstant(
                            "select distinct x.realmId from AssignmentEntity x where x.periodOfServiceId = :id"),
                    "unitRoles",
                    QueryText.ofConstant(
                            "select distinct x.realmId from UnitRoleEntity x where x.periodOfServiceId = :id"),
                    CONTINUATION, QueryText.ofConstant("""
                            select distinct x.realmId from PeriodOfServiceEntity x where x.continuesPeriodOfServiceId =
                            :id""")),
            RemovableResource.ASSIGNMENT, Map.of(
                    "reportingLines", QueryText.ofConstant("""
                            select distinct x.realmId from ReportingLineEntity x where x.assignmentId = :id""")));

    private static final QueryText OF_PERIOD_OF_SERVICE =
            Rows.ofRecord("x.realmId", "PeriodOfServiceEntity", "id", "id");

    // For each kind, the rows that go with the resource, in an order that the foreign keys allow.
    private static final Map<RemovableResource, List<QueryText>> REMOVALS = Map.of(
            RemovableResource.ORG_UNIT, List.of(
                    QueryText.ofConstant(
                            "delete from OrgUnitLinkEntity x where x.realmId = :realmId and x.childId = :id"),
                    QueryText.ofTemplate("""
                    delete from OrgUnitVersionNameEntity x where x.realmId = :realmId and x.versionId in
                    (select v.id from OrgUnitVersionEntity v where v.orgUnitId = :id and %s)""",
                            Rows.ofUnit("v.realmId", "id")),
                    QueryText.ofConstant("delete from OrgUnitVersionEntity x where x.orgUnitId = :id and ")
                            .followedBy(Rows.ofUnit("x.realmId", "id")),
                    QueryText.ofConstant("""
                    delete from ExternalIdEntity x where x.realmId = :realmId and x.kind = 'ORG_UNIT'
                    and x.resourceId = :id"""),
                    QueryText.ofConstant("delete from OrgUnitEntity x where x.id = :id and ")
                            .followedBy(Rows.ofUnit("x.realmId", "id"))),
            RemovableResource.PERIOD_OF_SERVICE, List.of(
                    QueryText.ofConstant("delete from PeriodOfServiceTermsEntity x"
                            + " where x.periodOfServiceId = :id and ").followedBy(OF_PERIOD_OF_SERVICE),
                    QueryText.ofConstant("""
                    delete from ExternalIdEntity x where x.realmId = :realmId and x.kind = 'PERIOD_OF_SERVICE'
                    and x.resourceId = :id"""),
                    QueryText.ofConstant("delete from PeriodOfServiceEntity x where x.id = :id and ")
                            .followedBy(OF_PERIOD_OF_SERVICE)),
            RemovableResource.ASSIGNMENT, List.of(
                    QueryText.ofConstant("""
                    delete from ExternalIdEntity x where x.realmId = :realmId and x.kind = 'ASSIGNMENT'
                    and x.resourceId = :id"""),
                    QueryText.ofConstant("delete from AssignmentEntity x where x.assignmentId = :id and ")
                            .followedBy(Rows.ofRecord("x.realmId", "AssignmentEntity", "assignmentId", "id")),
                    QueryText.ofConstant("delete from AssignmentVersionEntity x where x.id = :id and ")
                            .followedBy(Rows.ofRecord("x.realmId", "AssignmentVersionEntity", "id", "id"))));

    // The realms of the resource, found by the ID alone.
    private static final Map<RemovableResource, QueryText> EXISTS = Map.of(
            RemovableResource.ORG_UNIT, QueryText.ofConstant("select x.realmId from OrgUnitEntity x where x.id = :id"),
            RemovableResource.PERIOD_OF_SERVICE,
            QueryText.ofConstant("select x.realmId from PeriodOfServiceEntity x where x.id = :id"),
            RemovableResource.ASSIGNMENT,
            QueryText.ofConstant("select distinct x.realmId from AssignmentEntity x where x.assignmentId = :id"));

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the removal.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaResourceRemoval(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public boolean resourceExists(RemovableResource kind, String id) {
        return inRealm(EXISTS.get(kind), id);
    }

    @Override
    public List<String> dependentsOf(RemovableResource kind, String id) {
        List<String> found = new ArrayList<>();
        DEPENDENTS.get(kind).forEach((name, query) -> {
            if (inRealm(query, id)) {
                found.add(name);
            }
        });
        return found.stream().sorted().toList();
    }

    @Override
    public void removeResource(RemovableResource kind, String id) {
        // The session may hold the rows from the checks before. The bulk deletes do not see them.
        em.flush();
        em.clear();
        List<String> employments = kind != RemovableResource.PERIOD_OF_SERVICE ? List.of() : em.createQuery(
                        "select x.employmentId from PeriodOfServiceEntity x where x.id = :id and x.realmId = :realmId",
                        String.class)
                .setParameter("id", id)
                .setParameter("realmId", realmId.value())
                .getResultList();
        REMOVALS.get(kind).forEach(query -> em.createQuery(query.toQueryString())
                .setParameter("realmId", realmId.value())
                .setParameter("id", id)
                .executeUpdate());
        employments.forEach(employmentId -> JpaPeriodOfServiceStore.deleteUnused(em, realmId, employmentId));
    }

    private boolean inRealm(QueryText query, String id) {
        TypedQuery<String> realms = em.createQuery(query.toQueryString(), String.class).setParameter("id", id);
        if (realms.getParameters().stream().anyMatch(parameter -> "realmId".equals(parameter.getName()))) {
            realms.setParameter("realmId", realmId.value());
        }
        return realms.getResultList().contains(realmId.value());
    }
}
