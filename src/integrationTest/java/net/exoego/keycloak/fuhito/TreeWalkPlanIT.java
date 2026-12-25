package net.exoego.keycloak.fuhito;

import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.OldStatistics.freshStatistics;
import static net.exoego.keycloak.fuhito.OldStatistics.planOf;
import static net.exoego.keycloak.fuhito.OldStatistics.realmOfUnit;
import static net.exoego.keycloak.fuhito.OldStatistics.realmsWithOldStatistics;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.fail;

// The plans of the walks of JpaOrgUnitStore and TreeQuery, while the statistics do not know a new realm, and after
// they do.
class TreeWalkPlanIT {

    private static final String LINK_OF_CHILD = "uk_fuhito_org_unit_link_from";

    static final String VERSION_OF_UNIT = "uk_fuhito_org_unit_version_from";

    private static final String IDS = "any('{ex-new-unit-2999,ex-new-unit-777}')";

    // Each step looks up the parent of one unit, with or without a version on the date.
    @Test
    void eachWalkUpTheTreeLooksUpItsStepsByTheUnitAlsoWhileTheStatisticsAreOld() throws Exception {
        try (Connection connection = KeycloakEnvironment.openConnection();
                Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            realmsWithOldStatistics(statement);

            String ancestors = analyzedPlan(statement, ancestorsQuery());
            assertIndexFinds(ancestors, LINK_OF_CHILD, "child_id", "\\(a(_\\d+)?\\.ancestor_id\\)");
            assertIndexFinds(ancestors, VERSION_OF_UNIT, "org_unit_id", "ANY");

            String defaults = analyzedPlan(statement, defaultsQuery());
            assertIndexFinds(defaults, LINK_OF_CHILD, "child_id", "\\(a(_\\d+)?\\.ancestor_id\\)");
            assertIndexFinds(defaults, VERSION_OF_UNIT, "org_unit_id", "\\(a(_\\d+)?\\.ancestor_id\\)");

            String line = analyzedPlan(statement, lineQuery());
            assertIndexFinds(line, "pk_fuhito_org_unit", "'ex-new-unit-2999'");
            assertIndexFinds(line, LINK_OF_CHILD, "child_id", "\\(a(_\\d+)?\\.id\\)");

            String paths = analyzedPlan(statement, pathsQuery());
            assertIndexFinds(paths, LINK_OF_CHILD, "child_id", "\\(a(_\\d+)?\\.id\\)");
            assertIndexFinds(paths, VERSION_OF_UNIT, "org_unit_id", "\\(l(_\\d+)?\\.parent_id\\)");
            // The unit of the row and its version join by the same ID.
            assertIndexFinds(paths, VERSION_OF_UNIT, "org_unit_id", "\\((a|u)(_\\d+)?\\.id\\)");

            String places = analyzedPlan(statement, membersOfOneUnitByPlace());
            assertIndexFinds(places, LINK_OF_CHILD, "child_id", "\\(u(_\\d+)?\\.above_id\\)");
            assertIndexFinds(places, VERSION_OF_UNIT, "org_unit_id", "\\(u(_\\d+)?\\.above_id\\)");
            assertIndexFinds(places, "idx_fuhito_assignment_org_unit", "'ex-new-unit-15'");

            assertWalksUpToTheLegalEntity(statement);
            connection.rollback();
        }
    }

    // The two employers are legal entities, so a walk up stops at one of them.
    private static void employersAreLegalEntities(Statement statement) throws Exception {
        statement.execute("""
                insert into fuhito_ref_item (id, realm_id, kind, code, attributes, unit_category)
                values ('ex-new-company', 'ex-new-realm', 'UNIT_TYPE', 'company', '{}', 'LEGAL_ENTITY')""");
        statement.execute("""
                update fuhito_org_unit_version set unit_type_id = 'ex-new-company'
                where org_unit_id in ('ex-new-unit-1', 'ex-new-unit-2')""");
    }

    private static void assertWalksUpToTheLegalEntity(Statement statement) throws Exception {
        employersAreLegalEntities(statement);
        String entities = analyzedPlan(statement, legalEntitiesOn());
        assertIndexFinds(entities, LINK_OF_CHILD, "child_id", "\\(e(_\\d+)?\\.above_id\\)");
        assertIndexFinds(entities, VERSION_OF_UNIT, "org_unit_id", "\\(e(_\\d+)?\\.above_id\\)");
        assertIndexFinds(entities, VERSION_OF_UNIT, "org_unit_id", "ANY");

        String seconded = analyzedPlan(statement, membersOfOneUnitBySecondment());
        assertIndexFinds(seconded, LINK_OF_CHILD, "child_id", "\\(e(_\\d+)?\\.above_id\\)");
        assertIndexFinds(seconded, VERSION_OF_UNIT, "org_unit_id", "\\(e(_\\d+)?\\.above_id\\)");
        assertIndexFinds(seconded, "idx_fuhito_assignment_org_unit", "'ex-new-unit-15'");
        assertIndexFinds(seconded, "pk_fuhito_period_of_service", "\\(a(_\\d+)?\\.period_of_service_id\\)");
    }

    // After an analyze, PostgreSQL took the indexes of the exclusion constraints for these lookups too.
    @Test
    void eachWalkLooksUpTheParentAndTheVersionOfAUnitByTheUnitAlsoWithFreshStatistics() throws Exception {
        try (Connection connection = KeycloakEnvironment.openConnection();
                Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            realmsWithOldStatistics(statement);
            freshStatistics(statement);

            String ancestors = analyzedPlan(statement, ancestorsQuery());
            assertIndexFinds(ancestors, LINK_OF_CHILD, "child_id", "\\(a(_\\d+)?\\.ancestor_id\\)");
            assertIndexFinds(ancestors, VERSION_OF_UNIT, "org_unit_id", "ANY");

            String defaults = analyzedPlan(statement, defaultsQuery());
            assertIndexFinds(defaults, LINK_OF_CHILD, "child_id", "\\(a(_\\d+)?\\.ancestor_id\\)");
            assertIndexFinds(defaults, VERSION_OF_UNIT, "org_unit_id", "\\(a(_\\d+)?\\.ancestor_id\\)");

            assertIndexFinds(analyzedPlan(statement, lineQuery()), LINK_OF_CHILD, "child_id", "\\(a(_\\d+)?\\.id\\)");

            String paths = analyzedPlan(statement, pathsQuery());
            assertIndexFinds(paths, LINK_OF_CHILD, "child_id", "\\(a(_\\d+)?\\.id\\)");
            assertIndexFinds(paths, VERSION_OF_UNIT, "org_unit_id", "\\(l(_\\d+)?\\.parent_id\\)");

            String places = analyzedPlan(statement, membersOfOneUnitByPlace());
            assertIndexFinds(places, LINK_OF_CHILD, "child_id", "\\(u(_\\d+)?\\.above_id\\)");
            assertIndexFinds(places, VERSION_OF_UNIT, "org_unit_id", "\\(u(_\\d+)?\\.above_id\\)");

            String page = analyzedPlan(statement, treePage());
            assertIndexFinds(page, LINK_OF_CHILD, "child_id", "\\(v(_\\d+)?\\.org_unit_id\\)");
            assertIndexFinds(page, VERSION_OF_UNIT, "org_unit_id", "'ex-new-unit-1'");
            assertIndexFinds(page, VERSION_OF_UNIT, "org_unit_id", "\\(l(_\\d+)?\\.child_id\\)");

            assertWalksUpToTheLegalEntity(statement);
            connection.rollback();
        }
    }

    // Each step finds the children of the units of the step before by the parent, the hierarchy, and the realm of
    // their rows. PostgreSQL takes the index of the parent, or a hash join when the table of links looks small next
    // to the walk. The units of the walk join their members in the same way.
    @Test
    void theWalkDownTheTreeFindsTheChildrenOfEachStepByTheParentAlsoWhileTheStatisticsAreOld() throws Exception {
        try (Connection connection = KeycloakEnvironment.openConnection();
                Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            realmsWithOldStatistics(statement);

            String[] children = {"parent_id", "\\(p(_\\d+)?\\.id\\)", "\\(p(_\\d+)?\\.hierarchy_id\\)"};
            String page = analyzedPlan(statement, treePage());
            assertIndexFinds(page, LINK_OF_CHILD, "child_id", "\\(v(_\\d+)?\\.org_unit_id\\)");
            assertIndexOrHashFinds(page, "idx_fuhito_org_unit_link_parent", children);
            assertIndexFinds(page, VERSION_OF_UNIT, "org_unit_id", "'ex-new-unit-1'");
            assertIndexFinds(page, VERSION_OF_UNIT, "org_unit_id", "\\(l(_\\d+)?\\.child_id\\)");

            String members = """
                     select a.* from fuhito_assignment a join tree t on t.id = a.org_unit_id where %s and %s%s
                    order by t.position, a.display_order, a.valid_from, a.assignment_id fetch first 100 rows only""";
            String[] unitsOfTheWalk = {"org_unit_id", "\\(t(_\\d+)?\\.id\\)"};
            String plain = analyzedPlan(statement, "with recursive " + treeClause()
                    + members.formatted(realmOfUnit("a", "ex-new-unit-1"), onDate("a"), ""));
            assertIndexOrHashFinds(plain, "idx_fuhito_org_unit_link_parent", children);
            assertIndexOrHashFinds(plain, "idx_fuhito_assignment_org_unit", unitsOfTheWalk);

            String withStatus = analyzedPlan(statement, "with recursive " + treeClause()
                    + members.formatted(realmOfUnit("a", "ex-new-unit-1"), onDate("a"), """
                     and exists (select 1 from fuhito_period_of_service_terms e where e.realm_id = a.realm_id
                    and e.period_of_service_id = a.period_of_service_id and e.status = 'ACTIVE' and %s)"""
                            .formatted(onDate("e"))));
            assertIndexFinds(withStatus, "uk_fuhito_period_of_service_terms_from", "period_of_service_id",
                    "\\(a(_\\d+)?\\.period_of_service_id\\)");

            // In another hierarchy, each unit of the walk walks up for its work location.
            String withPlaces = analyzedPlan(statement, "with recursive " + treeClause() + ", "
                    + placesClause("from tree t join fuhito_org_unit_version v on v.id = t.version_id")
                    + members.formatted(realmOfUnit("a", "ex-new-unit-1"), onDate("a"), """
                     and (a.work_location_id = 'ex-new-place' or (a.work_location_id is null and a.org_unit_id in
                    (select u.unit_id from places u where u.work_location_id = 'ex-new-place')))"""));
            assertIndexOrHashFinds(withPlaces, "idx_fuhito_org_unit_link_parent", children);
            assertIndexFinds(withPlaces, LINK_OF_CHILD, "child_id", "\\(u(_\\d+)?\\.above_id\\)");
            assertIndexFinds(withPlaces, VERSION_OF_UNIT, "org_unit_id", "\\(u(_\\d+)?\\.above_id\\)");

            // By a secondment, the walk down gives each unit the legal entity of its parent unless it is one. Only
            // the first unit walks up.
            employersAreLegalEntities(statement);
            String seconded = analyzedPlan(statement, "with recursive " + legalEntities("""
                    from fuhito_org_unit_version v where v.org_unit_id = 'ex-new-unit-1' and %s and %s"""
                    .formatted(realmOfUnit("v", "ex-new-unit-1"), onDate("v"))) + ", " + treeClause(true)
                    + members.formatted(realmOfUnit("a", "ex-new-unit-1"), onDate("a"), """
                     and t.entity_id <> (select m.employer_id from fuhito_period_of_service m
                    where m.id = a.period_of_service_id)"""));
            assertIndexOrHashFinds(seconded, "idx_fuhito_org_unit_link_parent", children);
            assertIndexOrHashFinds(seconded, "idx_fuhito_assignment_org_unit", unitsOfTheWalk);
            assertIndexFinds(seconded, LINK_OF_CHILD, "child_id", "\\(v(_\\d+)?\\.org_unit_id\\)");
            assertIndexFinds(seconded, "pk_fuhito_period_of_service", "\\(a(_\\d+)?\\.period_of_service_id\\)");
            connection.rollback();
        }
    }

    // An index scan with only the realm or only the hierarchy reads every row of the new realm, or every link of its
    // hierarchy. The indexes of the exclusion constraints on the versions and the links are slower than their unique
    // keys.
    static String analyzedPlan(Statement statement, String query) throws Exception {
        // Without analyze, PostgreSQL does not show the lookups in the recursive part.
        String plan = planOf(statement, "explain (analyze, costs off) " + query);
        String onlyOne = "Index Cond: \\(+\\((realm|hierarchy)_id\\)::text = '[^']*'::text\\)"
                + "( AND \\(valid_\\w+ [^)]*\\))?\\)?";
        assertFalse(plan.lines().map(String::strip).anyMatch(line -> line.matches(onlyOne)), plan);
        assertFalse(plan.contains("ex_fuhito_org_unit_version_period"), plan);
        assertFalse(plan.contains("ex_fuhito_org_unit_link_period"), plan);
        return plan;
    }

    static void assertIndexFinds(String plan, String index, String... parts) {
        if (!indexFinds(plan, index, parts)) {
            fail(plan);
        }
    }

    static void assertIndexOrHashFinds(String plan, String index, String... parts) {
        if (!indexFinds(plan, index, parts) && plan.lines().map(String::strip)
                .noneMatch(line -> line.startsWith("Hash Cond:") && hasAll(line, parts))) {
            fail(plan);
        }
    }

    // Whether a scan of the index has all the parts in its condition.
    private static boolean indexFinds(String plan, String index, String... parts) {
        List<String> lines = plan.lines().map(String::strip).toList();
        for (int i = 0; i < lines.size(); i++) {
            if (!lines.get(i).matches(".* (using|on) " + index + " .*")) {
                continue;
            }
            for (int j = i + 1; j < lines.size() && !lines.get(j).startsWith("->"); j++) {
                if (lines.get(j).startsWith("Index Cond:") && hasAll(lines.get(j), parts)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasAll(String line, String... parts) {
        return Stream.of(parts).allMatch(part -> line.matches(".*" + part + ".*"));
    }

    private static String onDate(String alias) {
        return "%1$s.valid_from <= '2026-04-01' and (%1$s.valid_to is null or %1$s.valid_to > '2026-04-01')"
                .formatted(alias);
    }

    // The sub-selects of TreeQuery.parentOf and TreeQuery.livingParentOf.
    private static String parentOf(String unit, boolean living) {
        return """
                (select l.parent_id from fuhito_org_unit_link l where l.child_id = %s and l.realm_id = 'ex-new-realm'
                and l.hierarchy_id = 'ex-new-hierarchy' and %s%s)""".formatted(unit, onDate("l"), living ? """
                 and exists (select 1 from fuhito_org_unit_version living where living.org_unit_id = l.parent_id
                and %s)""".formatted(onDate("living")) : "");
    }

    // JpaOrgUnitStore.ANCESTORS.
    private static String ancestorsQuery() {
        return """
                with recursive above (unit_id, ancestor_id, realm_id) as (
                    select v.org_unit_id, v.org_unit_id, v.realm_id from fuhito_org_unit_version v
                    where v.org_unit_id = %s and %s
                    union all
                    select a.unit_id, %s, a.realm_id from above a where a.ancestor_id is not null)
                select a.unit_id, a.ancestor_id from above a
                where a.realm_id = 'ex-new-realm' and a.ancestor_id is not null"""
                .formatted(IDS, onDate("v"), parentOf("a.ancestor_id", false));
    }

    // JpaOrgUnitStore.DEFAULTS, with the work location and the cost center of each step.
    private static String defaultsQuery() {
        String value = "(select w.%1$s from fuhito_org_unit_version w where w.org_unit_id = a.ancestor_id and %2$s)";
        return """
                with recursive above (unit_id, ancestor_id, depth, realm_id) as (
                    select v.org_unit_id, v.org_unit_id, 0, v.realm_id from fuhito_org_unit_version v
                    where v.org_unit_id = %s and %s
                    union all
                    select a.unit_id, %s, a.depth + 1, a.realm_id from above a where a.ancestor_id is not null)
                select a.unit_id, %s, %s from above a where a.realm_id = 'ex-new-realm' and a.ancestor_id is not null
                order by a.unit_id, a.depth""".formatted(IDS, onDate("v"), parentOf("a.ancestor_id", false),
                value.formatted("work_location_id", onDate("w")), value.formatted("cost_center_id", onDate("w")));
    }

    // JpaOrgUnitStore.LINE.
    private static String lineQuery() {
        return """
                with recursive above (id, depth, realm_id) as (
                    select u.id, 0, u.realm_id from fuhito_org_unit u where u.id = 'ex-new-unit-2999'
                    union all
                    select %s, a.depth + 1, a.realm_id from above a where a.id is not null)
                select a.id from above a where a.realm_id = 'ex-new-realm' and a.id is not null
                order by a.depth""".formatted(parentOf("a.id", false));
    }

    // JpaOrgUnitStore.PATHS.
    private static String pathsQuery() {
        return """
                with recursive above (start_id, id, depth, realm_id) as (
                    select v.org_unit_id, v.org_unit_id, 0, v.realm_id from fuhito_org_unit_version v
                    where v.org_unit_id = %s and %s
                    union all
                    select a.start_id, %s, a.depth + 1, a.realm_id from above a where a.id is not null)
                select u.*, v.*, %s, a.start_id from above a
                join fuhito_org_unit_version v on v.org_unit_id = a.id and %s
                join fuhito_org_unit u on u.id = a.id
                where a.realm_id = 'ex-new-realm' and a.id is not null order by a.start_id, a.depth desc"""
                .formatted(IDS, onDate("v"), parentOf("a.id", true), parentOf("v.org_unit_id", false), onDate("v"));
    }

    // The read of the members of one unit by a work location. Only the first 20 units have members.
    private static String membersOfOneUnitByPlace() {
        return "with recursive " + placesClause("""
                from fuhito_org_unit_version v where v.org_unit_id = 'ex-new-unit-15' and %s and %s"""
                .formatted(realmOfUnit("v", "ex-new-unit-15"), onDate("v"))) + """
                select a.* from fuhito_assignment a where a.org_unit_id = 'ex-new-unit-15' and %s and %s
                and (a.work_location_id = 'ex-new-place' or (a.work_location_id is null and a.org_unit_id in
                (select u.unit_id from places u where u.work_location_id = 'ex-new-place')))
                order by a.display_order, a.valid_from, a.assignment_id fetch first 100 rows only"""
                .formatted(realmOfUnit("a", "ex-new-unit-15"), onDate("a"));
    }

    // The first page of the tree from the first unit.
    private static String treePage() {
        return "with recursive " + treeClause() + """
                select u.*, v.*, t.parent_id from tree t join fuhito_org_unit u on u.id = t.id
                join fuhito_org_unit_version v on v.id = t.version_id
                order by t.position offset 0 rows fetch first 100 rows only""";
    }

    // TreeQuery.TREE from the first unit.
    private static String treeClause() {
        return treeClause(false);
    }

    // TreeQuery.treeCarrying from the first unit, with the legal entity of each unit or without it.
    private static String treeClause(boolean legalEntities) {
        return """
                tree (id, version_id, parent_id, display_order, phonetic_name, name, hierarchy_id, realm_id%s) as (
                    select v.org_unit_id, v.id, %s, v.display_order, n.phonetic_name, n.name,
                        cast('ex-new-hierarchy' as varchar), v.realm_id%s
                    from fuhito_org_unit_version v
                    join fuhito_org_unit_version_name n on n.version_id = v.id and n.is_primary = true
                    where v.org_unit_id = 'ex-new-unit-1' and %s and %s
                    union all
                    select v.org_unit_id, v.id, l.parent_id, v.display_order, n.phonetic_name, n.name, p.hierarchy_id,
                        p.realm_id%s
                    from tree p
                    join fuhito_org_unit_link l on l.parent_id = p.id and l.hierarchy_id = p.hierarchy_id
                        and l.realm_id = p.realm_id and %s
                    join fuhito_org_unit_version v on v.id = (select x.id from fuhito_org_unit_version x
                            where x.org_unit_id = l.child_id and x.valid_from <= '2026-04-01'
                            order by x.valid_from desc fetch first 1 rows only)
                        and (v.valid_to is null or v.valid_to > '2026-04-01')
                    join fuhito_org_unit_version_name n on n.version_id = v.id and n.is_primary = true
                ) search depth first by display_order, phonetic_name, name, id set position
                """.formatted(legalEntities ? ", entity_id" : "", parentOf("v.org_unit_id", false),
                legalEntities ? ", (select max(e.entity_id) from legal_entities e)" : "",
                realmOfUnit("v", "ex-new-unit-1"), onDate("v"),
                legalEntities ? ", case when %s then v.org_unit_id else p.entity_id end".formatted(legalEntity("v"))
                        : "", onDate("l"));
    }

    // TreeQuery.legalEntities from the units of the alias v.
    private static String legalEntities(String units) {
        return """
                legal_entities (unit_id, above_id, entity_id, realm_id) as (
                    select v.org_unit_id, %s, case when %s then v.org_unit_id end, v.realm_id
                    %s
                    union all
                    select e.unit_id, %s, case when exists (select 1 from fuhito_org_unit_version w
                        where w.org_unit_id = e.above_id and %s and %s) then e.above_id end, e.realm_id
                    from legal_entities e where e.entity_id is null and e.above_id is not null
                )
                """.formatted(parentOf("v.org_unit_id", false), legalEntity("v"), units,
                parentOf("e.above_id", false), onDate("w"), legalEntity("w"));
    }

    private static String legalEntity(String version) {
        return """
                exists (select 1 from fuhito_ref_item g where g.id = %s.unit_type_id
                    and g.unit_category = 'LEGAL_ENTITY')""".formatted(version);
    }

    // JpaOrgUnitStore.LEGAL_ENTITIES.
    private static String legalEntitiesOn() {
        return "with recursive " + legalEntities("from fuhito_org_unit_version v where v.org_unit_id = %s and %s"
                .formatted(IDS, onDate("v"))) + """
                select e.unit_id, e.entity_id from legal_entities e
                where e.realm_id = 'ex-new-realm' and e.entity_id is not null""";
    }

    // The read of the members of one unit by a secondment.
    private static String membersOfOneUnitBySecondment() {
        return "with recursive " + legalEntities("""
                from fuhito_org_unit_version v where v.org_unit_id = 'ex-new-unit-15' and %s and %s"""
                .formatted(realmOfUnit("v", "ex-new-unit-15"), onDate("v"))) + """
                select a.* from fuhito_assignment a left join legal_entities le on le.unit_id = a.org_unit_id
                    and le.entity_id is not null
                where a.org_unit_id = 'ex-new-unit-15' and %s and %s
                and le.entity_id <> (select m.employer_id from fuhito_period_of_service m where m.id =
                a.period_of_service_id)
                order by a.display_order, a.valid_from, a.assignment_id fetch first 100 rows only"""
                .formatted(realmOfUnit("a", "ex-new-unit-15"), onDate("a"));
    }

    // TreeQuery.placesClause from the units of the alias v.
    private static String placesClause(String units) {
        String value = "(select w.%1$s from fuhito_org_unit_version w where w.org_unit_id = u.above_id and %2$s)";
        return """
                places (unit_id, above_id, work_location_id, cost_center_id) as (
                    select v.org_unit_id, %s, v.work_location_id, v.cost_center_id
                    %s
                    union all
                    select u.unit_id, %s, coalesce(u.work_location_id, %s), coalesce(u.cost_center_id, %s)
                    from places u
                    where u.above_id is not null and (u.work_location_id is null or u.cost_center_id is null)
                )
                """.formatted(parentOf("v.org_unit_id", true), units, parentOf("u.above_id", true),
                value.formatted("work_location_id", onDate("w")), value.formatted("cost_center_id", onDate("w")));
    }
}
