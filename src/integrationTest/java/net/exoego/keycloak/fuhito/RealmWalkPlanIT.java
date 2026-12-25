package net.exoego.keycloak.fuhito;

import java.sql.Connection;
import java.sql.Statement;
import java.util.List;

import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.OldStatistics.freshStatistics;
import static net.exoego.keycloak.fuhito.OldStatistics.planOf;
import static net.exoego.keycloak.fuhito.OldStatistics.realmsWithOldStatistics;
import static net.exoego.keycloak.fuhito.TreeWalkPlanIT.VERSION_OF_UNIT;
import static net.exoego.keycloak.fuhito.TreeWalkPlanIT.assertIndexFinds;
import static net.exoego.keycloak.fuhito.TreeWalkPlanIT.assertIndexOrHashFinds;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// The plans of the list of assignments across the realm by a work location and by a secondment. Each walks down the
// default hierarchy of the whole realm, so it reads the versions of the realm once on purpose. The steps below them
// must find their rows by the parent and by the unit, as the steps of TreeWalkPlanIT do.
class RealmWalkPlanIT {

    @Test
    void theWalksDownTheRealmFindEachStepByTheParentWithOldAndWithFreshStatistics() throws Exception {
        try (Connection connection = KeycloakEnvironment.openConnection();
                Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            realmsWithOldStatistics(statement);
            // The first unit and the units below it are in one place. The first two units are legal entities.
            statement.execute("""
                    insert into fuhito_ref_item (id, realm_id, kind, code, attributes, unit_category) values
                    ('ex-new-place', 'ex-new-realm', 'WORK_LOCATION', 'place', '{}', null),
                    ('ex-new-company', 'ex-new-realm', 'UNIT_TYPE', 'company', '{}', 'LEGAL_ENTITY')""");
            statement.execute("""
                    update fuhito_org_unit_version set work_location_id = 'ex-new-place', unit_type_id =
                    case when org_unit_id = 'ex-new-unit-1' then 'ex-new-company' end
                    where org_unit_id = 'ex-new-unit-1'""");
            statement.execute("""
                    update fuhito_org_unit_version set unit_type_id = 'ex-new-company'
                    where org_unit_id = 'ex-new-unit-2'""");
            for (boolean fresh : List.of(false, true)) {
                if (fresh) {
                    freshStatistics(statement);
                }
                for (boolean count : List.of(false, true)) {
                    String placed = planOfRealmRead(statement, byWorkLocation(count));
                    assertIndexOrHashFinds(placed, "idx_fuhito_org_unit_link_parent", "parent_id",
                            "\\(p(_\\d+)?\\.unit_id\\)", "\\(p(_\\d+)?\\.hierarchy_id\\)");
                    assertIndexOrHashFinds(placed, VERSION_OF_UNIT, "org_unit_id", "\\(l(_\\d+)?\\.child_id\\)");
                    // The first unit has 1,111 units below it and itself.
                    assertEquals(1, placed.lines().filter(line -> line.contains("Recursive Union")
                            && line.contains("rows=1111.00")).count(), placed);
                    assertReadsTheWalkOnce(placed, "work_location_units");

                    String seconded = planOfRealmRead(statement, bySecondment(count));
                    assertIndexFinds(seconded, "idx_fuhito_org_unit_version_type", "unit_type_id", "ANY");
                    assertIndexOrHashFinds(seconded, "idx_fuhito_org_unit_link_parent", "parent_id",
                            "\\(e(_\\d+)?\\.unit_id\\)", "\\(e(_\\d+)?\\.hierarchy_id\\)");
                    assertIndexOrHashFinds(seconded, VERSION_OF_UNIT, "org_unit_id", "\\(l(_\\d+)?\\.child_id\\)");
                    assertIndexOrHashFinds(seconded, "pk_fuhito_period_of_service",
                            "\\(a(_\\d+)?\\.period_of_service_id\\)");
                    assertReadsTheWalkOnce(seconded, "legal_entities");
                }
            }
            connection.rollback();
        }
    }

    // The rows of a walk have no index. A plan that reads them again for each assignment compares every assignment
    // with every unit of the walk, so each sub-select must read them once into a hash.
    private static void assertReadsTheWalkOnce(String plan, String walk) {
        List<String> scans = plan.lines().filter(line -> line.contains("CTE Scan on " + walk)).toList();
        assertFalse(scans.isEmpty(), plan);
        assertTrue(scans.stream().allMatch(scan -> scan.contains("loops=1)")), plan);
        assertTrue(plan.contains("hashed SubPlan"), plan);
    }

    // TreeWalkPlanIT.analyzedPlan, without its check that no scan finds rows by the realm alone.
    private static String planOfRealmRead(Statement statement, String query) throws Exception {
        String plan = planOf(statement, "explain (analyze, costs off) " + query);
        assertFalse(plan.contains("ex_fuhito_org_unit_version_period"), plan);
        assertFalse(plan.contains("ex_fuhito_org_unit_link_period"), plan);
        return plan;
    }

    private static String onDate(String alias) {
        return "%1$s.valid_from <= '2026-04-01' and (%1$s.valid_to is null or %1$s.valid_to > '2026-04-01')"
                .formatted(alias);
    }

    // The store reads the unit types that mark a legal entity first, and gives their IDs as values.
    private static String legalEntity(String version) {
        return "%s.unit_type_id = any('{ex-new-company}')".formatted(version);
    }

    private static String listOfAssignments(boolean count) {
        return count ? "select count(*) from fuhito_assignment a%s where a.realm_id = 'ex-new-realm' and %s and %s"
                : """
                select a.* from fuhito_assignment a%s where (a.realm_id || '') = 'ex-new-realm' and %s and %s
                order by a.assignment_id fetch first 100 rows only""";
    }

    // TreeQuery.unitsThatTake for the work location, and the list of MemberQueries.realmQueryText.
    private static String byWorkLocation(boolean count) {
        return """
                with recursive work_location_units (unit_id, hierarchy_id, realm_id) as (
                    select v.org_unit_id, cast('ex-new-hierarchy' as varchar), v.realm_id
                    from fuhito_org_unit_version v
                    where v.realm_id = 'ex-new-realm' and %1$s and v.work_location_id = 'ex-new-place'
                    union all
                    select v.org_unit_id, p.hierarchy_id, p.realm_id from work_location_units p
                    join fuhito_org_unit_link l on l.parent_id = p.unit_id and l.hierarchy_id = p.hierarchy_id
                        and l.realm_id = p.realm_id and %2$s
                    join fuhito_org_unit_version v on v.org_unit_id = l.child_id and %1$s
                        and v.work_location_id is null
                )
                """.formatted(onDate("v"), onDate("l")) + listOfAssignments(count).formatted("", onDate("a"), """
                (a.work_location_id = 'ex-new-place' or (a.work_location_id is null and a.org_unit_id in
                (select u.unit_id from work_location_units u)))""");
    }

    // TreeQuery.legalEntitiesOfRealm, and the list of MemberQueries.realmQueryText.
    private static String bySecondment(boolean count) {
        return """
                with recursive legal_entities (unit_id, entity_id, living, hierarchy_id, realm_id) as (
                    select v.org_unit_id, v.org_unit_id, true, cast('ex-new-hierarchy' as varchar), v.realm_id
                    from fuhito_org_unit_version v
                    where %2$s and %1$s
                    union all
                    select l.child_id, e.entity_id, w.id is not null, e.hierarchy_id, e.realm_id
                    from legal_entities e
                    join fuhito_org_unit_link l on l.parent_id = e.unit_id and l.hierarchy_id = e.hierarchy_id
                        and l.realm_id = e.realm_id and %3$s
                    left join fuhito_org_unit_version w on w.org_unit_id = l.child_id and %4$s
                    where w.id is null or w.unit_type_id is null or not %5$s
                )
                """.formatted(onDate("v"), legalEntity("v"), onDate("l"), onDate("w"), legalEntity("w"))
                + listOfAssignments(count).formatted(
                        " left join fuhito_period_of_service m on m.id = a.period_of_service_id",
                        onDate("a"), """
                        not (a.org_unit_id not in (select u.unit_id from legal_entities u where u.living = true)
                        or m.employer_id is null or (a.org_unit_id, m.employer_id) in
                        (select u.unit_id, u.entity_id from legal_entities u where u.living = true))""");
    }
}
