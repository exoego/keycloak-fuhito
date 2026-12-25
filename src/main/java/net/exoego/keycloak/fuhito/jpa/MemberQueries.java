package net.exoego.keycloak.fuhito.jpa;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.MemberCursor;
import net.exoego.keycloak.fuhito.domain.MemberFilter;
import net.exoego.keycloak.fuhito.domain.MemberUnits;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.RealmId;

/**
 * The queries of the members of an org unit on a date, as {@link JpaAssignmentStore#membersOn} reads them, and of
 * the assignments of a date across the realm, as {@link JpaAssignmentStore#searchOn} reads them. Both keep the
 * assignments of one filter with the same conditions.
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

    // A list across the realm walks down from the units that have the value, and from the legal entities.
    private static final QueryText REALM_WORK_LOCATION = TreeQuery.unitsThatTake("WorkLocationUnits", "workLocationId");

    private static final QueryText REALM_COST_CENTER = TreeQuery.unitsThatTake("CostCenterUnits", "costCenterId");

    private static final QueryText REALM_LEGAL_ENTITIES = TreeQuery.legalEntitiesOfRealm();

    private static final String LEGAL_ENTITY_OF_UNIT =
            " left join LegalEntities le on le.unitId = a.orgUnitId and le.entityId is not null";

    private static final String EMPLOYER_OF_PERIOD =
            " left join PeriodOfServiceEntity m on m.id = a.periodOfServiceId";

    // The rows of the walk down the realm have no index, and PostgreSQL expects about ten of them. A join to them
    // was read again for each assignment in one of the measured plans, which took 17 seconds for 50,000 people.
    // A sub-select below an "or" or a "not" is read once into a hash. A walk that met a cycle of parents has the
    // unit twice, and the second row has looped set.
    private static final String NOT_SECONDED_IN_REALM = """
            (a.orgUnitId not in (select u.unitId from LegalEntities u where u.living = true and u.looped = false)
            or m.employerId is null or (a.orgUnitId, m.employerId) in
            (select u.unitId, u.entityId from LegalEntities u where u.living = true and u.looped = false))""";

    // How a query finds the work location, the cost center, and the legal entity of the org unit of an assignment.
    private enum Walk {
        /** Up from each unit of the read. */
        UP,
        /** With the walk down the tree of the read, which is right in the default hierarchy only. */
        WITH_TREE,
        /** Down from the units of the realm that have the value, or that are legal entities. */
        DOWN_THE_REALM
    }

    // For one unit, the realm of the assignment comes from a sub-select, and the terms take it from there.
    private static final QueryText WITH_STATUS = QueryText.ofConstant("""
             and exists (select 1 from PeriodOfServiceTermsEntity e where e.realmId = a.realmId
            and e.periodOfServiceId = a.periodOfServiceId and e.status = :status and e.""")
            .followedBy(TreeQuery.onDate("e")).followedBy(")");

    // The rows after the cursor, in the order of the list. So the database does not count past the rows of the
    // pages before.
    private static final String LATER_IN_UNIT = """
            (a.displayOrder > :afterOrder or (a.displayOrder = :afterOrder and (a.validFrom > :afterFrom
            or (a.validFrom = :afterFrom and a.assignmentId > :afterId))))""";

    private static final String ORDER_IN_UNIT = "a.displayOrder, a.validFrom, a.assignmentId";

    private MemberQueries() {
    }

    private static QueryText withClause(boolean below, MemberFilter filter, boolean carried,
            boolean carriedEntity) {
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
        return withTables(tables);
    }

    private static QueryText withTables(List<QueryText> tables) {
        return tables.isEmpty() ? QueryText.EMPTY
                : QueryText.ofConstant("with ").followedBy(QueryText.joinedBy(", ", tables));
    }

    /**
     * Builds the query of a page of members, or of their count.
     *
     * @param units the unit, and whether the units below it count
     * @param filter the date and what to keep
     * @param after the last row of the page before, or null
     * @param count true for the count of all pages
     * @return the text of the query in HQL
     */
    static QueryText queryText(MemberUnits units, MemberFilter filter, MemberCursor after, boolean count) {
        MemberFilter.Places places = filter.places();
        MemberFilter.Seconded seconded = filter.seconded();
        boolean below = units.includeDescendants();
        // In the default hierarchy, the walk down carries the values. In another one, each unit walks up.
        boolean carried = places != null && below && places.hierarchyId().equals(units.hierarchyId());
        boolean carriedEntity = seconded != null && below && seconded.hierarchyId().equals(units.hierarchyId());
        Walk placesWalk = carried ? Walk.WITH_TREE : Walk.UP;
        Walk entityWalk = carriedEntity ? Walk.WITH_TREE : Walk.UP;
        return withClause(below, filter, carried, carriedEntity)
                .followedBy(count ? "select count(a)" : "select a")
                .followedBy(below ? " from AssignmentEntity a join Tree t on t.id = a.orgUnitId and t.looped = false"
                        : " from AssignmentEntity a")
                .followedBy(seconded == null || carriedEntity ? "" : LEGAL_ENTITY_OF_UNIT)
                .followedBy(below ? " where " : " where a.orgUnitId = :rootId and ")
                .followedBy(Rows.ofUnit("a.realmId", "rootId"))
                .followedBy(keptBy(filter, placesWalk, entityWalk))
                .followedBy(after == null ? "" : below ? """
                         and (t.position > (select c.position from Tree c where c.id = :afterUnit and c.looped = false)
                        or (a.orgUnitId = :afterUnit and\s""" + LATER_IN_UNIT + "))" : " and " + LATER_IN_UNIT)
                .followedBy(count ? "" : below ? " order by t.position, " + ORDER_IN_UNIT
                        : " order by " + ORDER_IN_UNIT);
    }

    /**
     * Builds the query of a page of the assignments of a date across the realm by ID, or of their count.
     *
     * @param ofUnit true to keep the assignments to the org unit of the parameter {@code rootId} only
     * @param filter the date and what to keep
     * @param afterPage true to start after the assignment of the parameter {@code afterId}
     * @param count true for the count of all pages
     * @return the text of the query in HQL
     */
    static QueryText realmQueryText(boolean ofUnit, MemberFilter filter, boolean afterPage, boolean count) {
        MemberFilter.Places places = filter.places();
        // One unit walks up from itself, as its list of members does.
        Walk walk = ofUnit ? Walk.UP : Walk.DOWN_THE_REALM;
        List<QueryText> tables = new ArrayList<>();
        if (places != null && ofUnit) {
            tables.add(ROOT_PLACES);
        }
        if (places != null && !ofUnit && places.workLocationId() != null) {
            tables.add(REALM_WORK_LOCATION);
        }
        if (places != null && !ofUnit && places.costCenterId() != null) {
            tables.add(REALM_COST_CENTER);
        }
        if (filter.seconded() != null) {
            tables.add(ofUnit ? ROOT_LEGAL_ENTITIES : REALM_LEGAL_ENTITIES);
        }
        return withTables(tables)
                .followedBy(count ? "select count(a)" : "select a")
                .followedBy(" from AssignmentEntity a")
                .followedBy(filter.seconded() == null ? "" : ofUnit ? LEGAL_ENTITY_OF_UNIT : EMPLOYER_OF_PERIOD)
                .followedBy(" where ")
                .followedBy(ofUnit
                        ? QueryText.ofConstant("a.orgUnitId = :rootId and ")
                                .followedBy(Rows.ofUnit("a.realmId", "rootId"))
                        : count ? QueryText.ofConstant("a.realmId = :realmId") : Rows.ofPage("a.realmId"))
                .followedBy(keptBy(filter, walk, walk))
                .followedBy(afterPage ? " and a.assignmentId > :afterId" : "")
                .followedBy(count ? "" : " order by a.assignmentId");
    }

    /**
     * Tells whether a query of {@link #realmQueryText} walks down from the legal entities of the realm. It then
     * needs the parameter {@code legalEntityTypes} of {@link TreeQuery#legalEntitiesOfRealm}.
     *
     * @param ofUnit true for the assignments to one org unit only
     * @param filter the date and what to keep
     * @return whether the query needs the parameter
     */
    static boolean startsAtLegalEntities(boolean ofUnit, MemberFilter filter) {
        return !ofUnit && filter.seconded() != null;
    }

    private static QueryText keptBy(MemberFilter filter, Walk placesWalk, Walk entityWalk) {
        return QueryText.ofConstant(" and a.").followedBy(TreeQuery.onDate("a"))
                .followedBy(filter.places() == null ? QueryText.EMPTY : inPlaces(filter.places(), placesWalk))
                .followedBy(filter.occupationId() == null ? "" : " and a.occupationId = :occupationId")
                .followedBy(filter.jobTitleId() == null ? "" : " and a.jobTitleId = :jobTitleId")
                .followedBy(filter.kindId() == null ? "" : " and a.kindId = :kindId")
                .followedBy(filter.status() == null ? QueryText.EMPTY : WITH_STATUS)
                .followedBy(filter.seconded() == null ? QueryText.EMPTY
                        : bySecondment(filter.seconded().wanted(), entityWalk));
    }

    // The value of the assignment wins over the one that applies to its org unit.
    private static QueryText inPlaces(MemberFilter.Places places, Walk walk) {
        return QueryText.ofConstant(places.workLocationId() == null ? ""
                        : walk == Walk.WITH_TREE
                                ? " and (coalesce(a.workLocationId, t.workLocationId) = :workLocationId)"
                        : walk == Walk.UP ? """
                         and (a.workLocationId = :workLocationId or (a.workLocationId is null and a.orgUnitId in
                        (select u.unitId from Places u where u.workLocationId = :workLocationId)))""" : """
                         and (a.workLocationId = :workLocationId or (a.workLocationId is null and a.orgUnitId in
                        (select u.unitId from WorkLocationUnits u)))""")
                .followedBy(places.costCenterId() == null ? ""
                        : walk == Walk.WITH_TREE ? " and (coalesce(a.costCenterId, t.costCenterId) = :costCenterId)"
                        : walk == Walk.UP ? """
                         and (a.costCenterId = :costCenterId or (a.costCenterId is null and a.orgUnitId in
                        (select u.unitId from Places u where u.costCenterId = :costCenterId)))""" : """
                         and (a.costCenterId = :costCenterId or (a.costCenterId is null and a.orgUnitId in
                        (select u.unitId from CostCenterUnits u)))""");
    }

    // No employer or no legal entity gives no secondment. Below a unit, a sub-select keeps the employer out of the
    // joins.
    private static QueryText bySecondment(boolean wanted, Walk walk) {
        if (walk == Walk.DOWN_THE_REALM) {
            return QueryText.ofConstant(wanted ? " and not " : " and ").followedBy(NOT_SECONDED_IN_REALM);
        }
        return QueryText.ofTemplate(
                wanted ? " and %1$s <> %2$s" : " and (%1$s is null or %1$s = coalesce(%2$s, %1$s))",
                QueryText.ofConstant(walk == Walk.WITH_TREE ? "t.entityId" : "le.entityId"), QueryText.ofConstant(
                        "(select m.employerId from PeriodOfServiceEntity m where m.id = a.periodOfServiceId)"));
    }

    /**
     * Gives a query of {@link #queryText} the values of its parameters.
     *
     * @param query the query
     * @param realmId the ID of the realm
     * @param units the unit, and whether the units below it count
     * @param filter the date and what to keep
     * @param after the last row of the page before, or null
     */
    static void bindParameters(TypedQuery<?> query, RealmId realmId, MemberUnits units, MemberFilter filter,
            MemberCursor after) {
        query.setParameter("realmId", realmId.value())
                .setParameter("rootId", units.orgUnitId().value());
        if (units.includeDescendants()) {
            query.setParameter("hierarchyId", units.hierarchyId().value());
        }
        bindFilter(query, filter);
        if (after != null) {
            query.setParameter("afterOrder", after.displayOrder())
                    .setParameter("afterFrom", after.validFrom())
                    .setParameter("afterId", after.assignmentId().value());
            if (units.includeDescendants()) {
                query.setParameter("afterUnit", after.orgUnitId().value());
            }
        }
    }

    /**
     * Gives a query of {@link #realmQueryText} the values of its parameters.
     *
     * @param query the query
     * @param realmId the ID of the realm
     * @param orgUnitId the ID of the org unit to keep, or null
     * @param filter the date and what to keep
     * @param afterId the ID of the assignment after which the page starts, or null
     */
    static void bindRealmParameters(TypedQuery<?> query, RealmId realmId, OrgUnitId orgUnitId, MemberFilter filter,
            String afterId) {
        query.setParameter("realmId", realmId.value());
        if (orgUnitId != null) {
            query.setParameter("rootId", orgUnitId.value());
        }
        bindFilter(query, filter);
        if (afterId != null) {
            query.setParameter("afterId", afterId);
        }
    }

    private static void bindFilter(TypedQuery<?> query, MemberFilter filter) {
        query.setParameter("date", filter.date());
        if (filter.occupationId() != null) {
            query.setParameter("occupationId", filter.occupationId().value());
        }
        if (filter.jobTitleId() != null) {
            query.setParameter("jobTitleId", filter.jobTitleId().value());
        }
        if (filter.kindId() != null) {
            query.setParameter("kindId", filter.kindId().value());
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
    }
}
