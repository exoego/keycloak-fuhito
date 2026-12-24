package net.exoego.keycloak.fuhito.jpa;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.MemberCursor;
import net.exoego.keycloak.fuhito.domain.MemberFilter;
import net.exoego.keycloak.fuhito.domain.RealmId;

/**
 * The queries of the members of an org unit on a date, as {@link JpaAssignmentStore#membersOn} reads them.
 */
final class MemberQueries {

    // For a secondment, a list of one unit walks up from it, and a list with the units below from each of them.
    private static final QueryText ROOT_LEGAL_ENTITIES = TreeQuery.legalEntities(QueryText.ofTemplate("""
            from OrgUnitVersionEntity v where v.orgUnitId = :rootId and %s and v.%s""",
            Rows.ofUnit("v.realmId", "rootId"), TreeQuery.onDate("v")), "entityHierarchyId");

    private static final QueryText TREE_LEGAL_ENTITIES = TreeQuery.legalEntities(QueryText.ofConstant(
            "from Tree t join OrgUnitVersionEntity v on v.id = t.versionId and t.looped = false"), "entityHierarchyId");

    private static final QueryText ROOT_PLACES = TreeQuery.placesClause(QueryText.ofTemplate("""
            from OrgUnitVersionEntity v where v.orgUnitId = :rootId and %s and v.%s""",
            Rows.ofUnit("v.realmId", "rootId"), TreeQuery.onDate("v")));

    private static final QueryText TREE_PLACES = TreeQuery.placesClause(QueryText.ofConstant(
            "from Tree t join OrgUnitVersionEntity v on v.id = t.versionId and t.looped = false"));

    private MemberQueries() {
    }

    private static QueryText withClause(MemberFilter filter, boolean carried, boolean carriedEntity) {
        boolean below = filter.includeDescendants();
        List<QueryText> tables = new ArrayList<>();
        if (filter.places() != null && (carried || !below)) {
            tables.add(ROOT_PLACES);
        }
        if (filter.seconded() != null && (carriedEntity || !below)) {
            tables.add(ROOT_LEGAL_ENTITIES);
        }
        if (below) {
            tables.add(TreeQuery.treeCarrying(carried, carriedEntity));
        }
        if (filter.places() != null && below && !carried) {
            tables.add(TREE_PLACES);
        }
        if (filter.seconded() != null && below && !carriedEntity) {
            tables.add(TREE_LEGAL_ENTITIES);
        }
        return tables.isEmpty() ? QueryText.EMPTY : QueryText.ofConstant("with ").followedBy(QueryText.joinedBy(", ", tables));
    }

    /**
     * Builds the query of a page of members, or of their count.
     *
     * @param filter which assignments to take
     * @param after the last row of the page before, or null
     * @param count true for the count of all pages
     * @return the text of the query in HQL
     */
    static QueryText queryText(MemberFilter filter, MemberCursor after, boolean count) {
        MemberFilter.Places places = filter.places();
        MemberFilter.Seconded seconded = filter.seconded();
        boolean below = filter.includeDescendants();
        // In the default hierarchy, the walk down carries the values. In another one, each unit walks up.
        boolean carried = places != null && below && places.hierarchyId().equals(filter.hierarchyId());
        boolean carriedEntity = seconded != null && below && seconded.hierarchyId().equals(filter.hierarchyId());
        QueryText text = withClause(filter, carried, carriedEntity)
                .followedBy(count ? "select count(a)" : "select a")
                .followedBy(below ? " from AssignmentEntity a join Tree t on t.id = a.orgUnitId and t.looped = false"
                        : " from AssignmentEntity a")
                .followedBy(seconded == null || carriedEntity ? ""
                        : " left join LegalEntities le on le.unitId = a.orgUnitId and le.entityId is not null")
                .followedBy(below ? " where " : " where a.orgUnitId = :rootId and ")
                .followedBy(Rows.ofUnit("a.realmId", "rootId"))
                .followedBy(" and a.").followedBy(TreeQuery.onDate("a"));
        if (places != null) {
            // The value of the assignment wins over the one that applies to its org unit.
            if (places.workLocationId() != null) {
                text = text.followedBy(carried ? " and (coalesce(a.workLocationId, t.workLocationId) = :workLocationId)"
                        : """
                         and (a.workLocationId = :workLocationId or (a.workLocationId is null and a.orgUnitId in
                        (select u.unitId from Places u where u.workLocationId = :workLocationId)))""");
            }
            if (places.costCenterId() != null) {
                text = text.followedBy(carried ? " and (coalesce(a.costCenterId, t.costCenterId) = :costCenterId)"
                        : """
                         and (a.costCenterId = :costCenterId or (a.costCenterId is null and a.orgUnitId in
                        (select u.unitId from Places u where u.costCenterId = :costCenterId)))""");
            }
        }
        if (filter.occupationId() != null) {
            text = text.followedBy(" and a.occupationId = :occupationId");
        }
        if (filter.jobTitleId() != null) {
            text = text.followedBy(" and a.jobTitleId = :jobTitleId");
        }
        // For one unit, the realm of the assignment comes from a sub-select, and the terms take it from there.
        if (filter.status() != null) {
            text = text.followedBy("""
                     and exists (select 1 from EmploymentTermsEntity e where e.realmId = a.realmId
                    and e.periodOfServiceId = a.periodOfServiceId and e.status = :status and e.""")
                    .followedBy(TreeQuery.onDate("e")).followedBy(")");
        }
        if (seconded != null) {
            // No employer or no legal entity gives no secondment. A sub-select keeps the employer out of the joins.
            text = text.followedBy(QueryText.ofTemplate(
                    seconded.wanted() ? " and %1$s <> %2$s" : " and (%1$s is null or %1$s = coalesce(%2$s, %1$s))",
                    QueryText.ofConstant(carriedEntity ? "t.entityId" : "le.entityId"), QueryText.ofConstant(
                            "(select m.employerId from PeriodOfServiceEntity m where m.id = a.periodOfServiceId)")));
        }
        if (after != null) {
            // The rows after the cursor, in the order of the list. So the database does not count past the
            // rows of the pages before.
            final String laterInUnit = """
                    (a.displayOrder > :afterOrder or (a.displayOrder = :afterOrder and (a.validFrom > :afterFrom
                    or (a.validFrom = :afterFrom and a.assignmentId > :afterId))))""";
            if (below) {
                text = text.followedBy("""
                         and (t.position > (select c.position from Tree c where c.id = :afterUnit and c.looped = false)
                        or (a.orgUnitId = :afterUnit and\s""").followedBy(laterInUnit).followedBy("))");
            } else {
                text = text.followedBy(" and ").followedBy(laterInUnit);
            }
        }
        if (!count) {
            text = text.followedBy(" order by ").followedBy(below ? "t.position, " : "")
                    .followedBy("a.displayOrder, a.validFrom, a.assignmentId");
        }
        return text;
    }

    /**
     * Gives a query of {@link #queryText} the values of its parameters.
     *
     * @param query the query
     * @param realmId the ID of the realm
     * @param filter which assignments to take
     * @param after the last row of the page before, or null
     */
    static void bindParameters(TypedQuery<?> query, RealmId realmId, MemberFilter filter, MemberCursor after) {
        query.setParameter("realmId", realmId.value())
                .setParameter("rootId", filter.orgUnitId().value())
                .setParameter("date", filter.date());
        if (filter.includeDescendants()) {
            query.setParameter("hierarchyId", filter.hierarchyId().value());
        }
        if (filter.occupationId() != null) {
            query.setParameter("occupationId", filter.occupationId().value());
        }
        if (filter.jobTitleId() != null) {
            query.setParameter("jobTitleId", filter.jobTitleId().value());
        }
        if (filter.status() != null) {
            query.setParameter("status", filter.status().name());
        }
        if (filter.seconded() != null) {
            query.setParameter("entityHierarchyId", filter.seconded().hierarchyId().value());
        }
        if (filter.places() != null) {
            query.setParameter("placesHierarchyId", filter.places().hierarchyId().value());
            if (filter.places().workLocationId() != null) {
                query.setParameter("workLocationId", filter.places().workLocationId().value());
            }
            if (filter.places().costCenterId() != null) {
                query.setParameter("costCenterId", filter.places().costCenterId().value());
            }
        }
        if (after != null) {
            query.setParameter("afterOrder", after.displayOrder())
                    .setParameter("afterFrom", after.validFrom())
                    .setParameter("afterId", after.assignmentId().value());
            if (filter.includeDescendants()) {
                query.setParameter("afterUnit", after.orgUnitId().value());
            }
        }
    }
}
