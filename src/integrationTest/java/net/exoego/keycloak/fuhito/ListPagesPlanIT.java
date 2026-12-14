package net.exoego.keycloak.fuhito;

import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static net.exoego.keycloak.fuhito.OldStatistics.freshStatistics;
import static net.exoego.keycloak.fuhito.OldStatistics.planOf;
import static net.exoego.keycloak.fuhito.OldStatistics.realmsWithOldStatistics;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

// The plans of the lists in the order of the ID, with no filter but the date, as Hibernate writes them.
class ListPagesPlanIT {

    private static final String MORE_TABLES = "fuhito_ref_item, fuhito_qualification, fuhito_unit_role";

    private static final Pattern INDEX = Pattern.compile("(?:using|Bitmap Index Scan on) (\\w+)");

    private static final String ON = " and x.valid_from <= '2026-04-01'"
            + " and (x.valid_to is null or x.valid_to > '2026-04-01')";
    private static final String PAGE = "select x.* from %s x where (x.realm_id || '') = '%%1$s-realm'%s"
            + " and x.%s > '%%2$s' order by x.%3$s offset 10 rows fetch first 100 rows only";
    private static final String PAGE_OF_IDS = """
            select r.*, p.user_id from (select l.id from (select x.id from %1$s x
            where (x.realm_id || '') = '%%1$s-realm'%2$s and x.id > '%%2$s'
            order by x.id offset 10 rows fetch first 1000 rows only) l order by l.id fetch first 100 rows only) k
            join %1$s r on r.id = k.id %3$s order by r.id""";
    private static final String PERSON = "join fuhito_person p on p.id = r.person_id";

    // Each list with the indexes of its plan.
    private static final Map<String, Set<String>> LISTS = new LinkedHashMap<>();

    static {
        LISTS.put(PAGE.formatted("fuhito_person", "", "id"), Set.of("idx_fuhito_person_export"));
        LISTS.put(PAGE.formatted("fuhito_assignment", ON, "assignment_id"), Set.of("idx_fuhito_assignment_list"));
        Set<String> periodsOfService = Set.of("idx_fuhito_period_of_service_export", "pk_fuhito_period_of_service",
                "pk_fuhito_person");
        LISTS.put(PAGE_OF_IDS.formatted("fuhito_period_of_service", "", PERSON), periodsOfService);
        LISTS.put(PAGE_OF_IDS.formatted("fuhito_period_of_service", ON, PERSON), periodsOfService);
        LISTS.put(PAGE_OF_IDS.formatted("fuhito_qualification", ON, PERSON), Set.of("idx_fuhito_qualification_export",
                "pk_fuhito_qualification", "pk_fuhito_person"));
        LISTS.put(PAGE_OF_IDS.formatted("fuhito_unit_role", ON, """
                join fuhito_period_of_service e on e.id = r.period_of_service_id
                join fuhito_person p on p.id = e.person_id"""), Set.of("idx_fuhito_unit_role_export",
                "pk_fuhito_unit_role", "pk_fuhito_period_of_service", "pk_fuhito_person"));
    }

    // The checks run at the end, so a failure shows every list. A large realm may also take the primary key with fresh
    // statistics, so only the small one is checked with them.
    @Test
    void aPageReadsOnlyTheRowsOfItsRealm() throws Exception {
        try (Connection connection = KeycloakEnvironment.openConnection();
                Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            realmsWithOldStatistics(statement, MORE_TABLES);
            moreRows(statement, "ex-old", 20);
            statement.execute("analyze %s".formatted(MORE_TABLES));
            moreRows(statement, "ex-new", 3000);
            List<Executable> checks = new ArrayList<>(planChecks(statement, "ex-new"));
            freshStatistics(statement);
            statement.execute("analyze %s".formatted(MORE_TABLES));
            checks.addAll(planChecks(statement, "ex-old"));
            connection.rollback();
            assertAll(checks);
        }
    }

    private static List<Executable> planChecks(Statement statement, String prefix) throws Exception {
        List<Executable> checks = new ArrayList<>();
        for (Map.Entry<String, Set<String>> list : LISTS.entrySet()) {
            for (String after : List.of("", prefix)) {
                String plan = planOf(statement, "explain " + list.getKey().formatted(prefix, after));
                Set<String> found = new TreeSet<>();
                Matcher index = INDEX.matcher(plan);
                while (index.find()) {
                    found.add(index.group(1));
                }
                checks.add(() -> assertEquals(new TreeSet<>(list.getValue()), found, prefix + "\n" + plan));
            }
        }
        return checks;
    }

    // A qualification and a unit role for each person of OldStatistics.
    private static void moreRows(Statement statement, String prefix, int count) throws Exception {
        for (String insert : List.of("""
                insert into fuhito_ref_item (id, realm_id, kind, code, attributes)
                values ('%1$s-kind', '%1$s-realm', 'QUALIFICATION', 'q', '{}'),
                ('%1$s-role', '%1$s-realm', 'UNIT_ROLE', 'r', '{}')""", """
                insert into fuhito_qualification (id, realm_id, kind_id, valid_from, attributes, person_id)
                select '%1$s-qualification-' || i, '%1$s-realm', '%1$s-kind', '2026-04-01', '{}', '%1$s-person-' || i
                from generate_series(1, %2$d) i""", """
                insert into fuhito_unit_role (id, realm_id, period_of_service_id, org_unit_id, role_id,
                includes_descendants,
                valid_from) select '%1$s-unit-role-' || i, '%1$s-realm', '%1$s-employment-' || i, '%1$s-unit-' || i,
                '%1$s-role', false, '2026-04-01' from generate_series(1, %2$d) i""")) {
            statement.execute(insert.formatted(prefix, count));
        }
    }
}
