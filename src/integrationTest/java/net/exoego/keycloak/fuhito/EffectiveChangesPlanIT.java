package net.exoego.keycloak.fuhito;

import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static net.exoego.keycloak.fuhito.OldStatistics.freshStatistics;
import static net.exoego.keycloak.fuhito.OldStatistics.planOf;
import static net.exoego.keycloak.fuhito.OldStatistics.realmsWithOldStatistics;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertTrue;

// The plans of the parts of JpaEffectiveChangeStore that read org units, unit roles, and the names of reference items
// and of people, as Hibernate writes them, while the statistics do not know a new realm, and after they do.
class EffectiveChangesPlanIT {

    private static final String ANALYZE = "analyze fuhito_unit_role, fuhito_ref_item_name, fuhito_person_name";
    private static final String START = "(x.realm_id || '')";
    private static final String END = "x.realm_id";

    // The table, the date that takes effect, the realm of the comparison, the index, and the ID of the resource.
    private static final List<String[]> PARTS = List.of(
            new String[] {"org_unit_version", "valid_to", END, "idx_fuhito_org_unit_version_to", "org_unit_id"},
            new String[] {"org_unit_link", "valid_from", START, "idx_fuhito_org_unit_link_from", "child_id"},
            new String[] {"org_unit_link", "valid_to", END, "idx_fuhito_org_unit_link_to", "child_id"},
            new String[] {"unit_role", "valid_from", START, "idx_fuhito_unit_role_from", "id"},
            new String[] {"unit_role", "valid_to", END, "idx_fuhito_unit_role_to", "id"},
            new String[] {"ref_item_name", "valid_from", END, "idx_fuhito_ref_item_name_from", "ref_item_id"},
            new String[] {"ref_item_name", "valid_to", END, "idx_fuhito_ref_item_name_to", "ref_item_id"},
            new String[] {"person_name", "valid_from", END, "idx_fuhito_person_name_from", "person_id"},
            new String[] {"person_name", "valid_to", END, "idx_fuhito_person_name_to", "person_id"});

    @Test
    void eachPartFindsItsRowsByTheRealmAndTheDateWithOldAndWithFreshStatistics() throws Exception {
        try (Connection connection = KeycloakEnvironment.openConnection();
                Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            realmsWithOldStatistics(statement, "fuhito_ref_item", "fuhito_unit_role");
            unitRoles(statement, "ex-old", 20);
            itemNames(statement, "ex-old", 20);
            personNames(statement, "ex-old", 20);
            statement.execute(ANALYZE);
            unitRoles(statement, "ex-new", 3000);
            itemNames(statement, "ex-new", 3000);
            personNames(statement, "ex-new", 3000);
            for (String end : List.of("""
                    update fuhito_org_unit_version set valid_to = date '2027-04-01' + length(id)
                    where realm_id = 'ex-new-realm' and id like '%7'""", """
                    update fuhito_org_unit_link set valid_to = date '2027-04-01' + length(id)
                    where realm_id = 'ex-new-realm' and id like '%7'""", """
                    update fuhito_unit_role set valid_to = date '2027-04-01' + length(id)
                    where realm_id = 'ex-new-realm' and id like '%7'""", """
                    update fuhito_ref_item_name set valid_to = date '2027-04-01' + length(ref_item_id)
                    where realm_id = 'ex-new-realm' and ref_item_id like '%7'""", """
                    insert into fuhito_ref_item_name (period_id, language, realm_id, ref_item_id, valid_from,
                    is_primary, name) select period_id || '-next', language, realm_id, ref_item_id, valid_to, true,
                    name || ' 2' from fuhito_ref_item_name where valid_to is not null""", """
                    update fuhito_person_name set valid_to = date '2027-04-01' + length(person_id)
                    where realm_id = 'ex-new-realm' and person_id like '%7'""", """
                    insert into fuhito_person_name (period_id, language, realm_id, person_id, valid_from,
                    is_primary, name) select period_id || '-next', language, realm_id, person_id, valid_to, true,
                    name || ' 2' from fuhito_person_name where valid_to is not null""")) {
                statement.execute(end);
            }
            List<Executable> checks = new ArrayList<>(planChecks(statement));
            freshStatistics(statement);
            statement.execute(ANALYZE);
            checks.addAll(planChecks(statement));
            connection.rollback();
            assertAll(checks);
        }
    }

    private static List<Executable> planChecks(Statement statement) throws Exception {
        List<Executable> checks = new ArrayList<>();
        for (String[] part : PARTS) {
            String plan = planOf(statement, """
                    explain select x.%2$s, x.%4$s from fuhito_%1$s x where %3$s = 'ex-new-realm'
                    and x.%2$s >= '2027-04-01' and x.%2$s < '2027-04-02'"""
                    .formatted(part[0], part[1], part[2], part[4]));
            checks.add(() -> {
                assertTrue(plan.contains(part[3]), plan);
                // The realm and both ends of the range are in the condition of the index.
                assertTrue(plan.matches("(?s).*Index Cond: [^\\n]*realm_id[^\\n]*%1$s >=[^\\n]*%1$s <.*"
                        .formatted(part[1])), plan);
            });
        }
        return checks;
    }

    private static void unitRoles(Statement statement, String prefix, int count) throws Exception {
        statement.execute("""
                insert into fuhito_ref_item (id, realm_id, kind, code, attributes)
                values ('%1$s-role', '%1$s-realm', 'UNIT_ROLE', 'r', '{}')""".formatted(prefix));
        statement.execute("""
                insert into fuhito_unit_role (id, realm_id, period_of_service_id, org_unit_id, role_id,
                includes_descendants,
                valid_from) select '%1$s-unit-role-' || i, '%1$s-realm', '%1$s-employment-' || i, '%1$s-unit-' || i,
                '%1$s-role', false, '2026-04-01' from generate_series(1, %2$d) i""".formatted(prefix, count));
    }

    // Each item has one name with no start and no end, as an item that was never renamed.
    private static void itemNames(Statement statement, String prefix, int count) throws Exception {
        statement.execute("""
                insert into fuhito_ref_item (id, realm_id, kind, code, attributes)
                select '%1$s-item-' || i, '%1$s-realm', 'JOB_TITLE', 'c' || i, '{}'
                from generate_series(1, %2$d) i""".formatted(prefix, count));
        statement.execute("""
                insert into fuhito_ref_item_name (period_id, language, realm_id, ref_item_id, is_primary, name)
                select '%1$s-names-' || i, 'ja', '%1$s-realm', '%1$s-item-' || i, true, 'Item ' || i
                from generate_series(1, %2$d) i""".formatted(prefix, count));
    }

    // Each person of the realm has one name with no start and no end, as a person that was never renamed.
    private static void personNames(Statement statement, String prefix, int count) throws Exception {
        statement.execute("""
                insert into fuhito_person_name (period_id, language, realm_id, person_id, is_primary, name)
                select '%1$s-person-names-' || i, 'ja', '%1$s-realm', '%1$s-person-' || i, true, 'Person ' || i
                from generate_series(1, %2$d) i""".formatted(prefix, count));
    }
}
