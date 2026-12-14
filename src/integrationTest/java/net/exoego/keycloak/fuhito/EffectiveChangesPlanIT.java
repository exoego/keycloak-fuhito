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

// The plans of the parts of JpaEffectiveChangeStore that read org units and unit roles, as Hibernate writes them, while
// the statistics do not know a new realm, and after they do.
class EffectiveChangesPlanIT {

    private static final String START = "(x.realm_id || '')";
    private static final String END = "x.realm_id";

    // The table, the date that takes effect, the realm of the comparison, and the index.
    private static final List<String[]> PARTS = List.of(
            new String[] {"org_unit_version", "valid_to", END, "idx_fuhito_org_unit_version_to"},
            new String[] {"org_unit_link", "valid_from", START, "idx_fuhito_org_unit_link_from"},
            new String[] {"org_unit_link", "valid_to", END, "idx_fuhito_org_unit_link_to"},
            new String[] {"unit_role", "valid_from", START, "idx_fuhito_unit_role_from"},
            new String[] {"unit_role", "valid_to", END, "idx_fuhito_unit_role_to"});

    @Test
    void eachPartFindsItsRowsByTheRealmAndTheDateWithOldAndWithFreshStatistics() throws Exception {
        try (Connection connection = KeycloakEnvironment.openConnection();
                Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            realmsWithOldStatistics(statement, "fuhito_ref_item", "fuhito_unit_role");
            unitRoles(statement, "ex-old", 20);
            statement.execute("analyze fuhito_unit_role");
            unitRoles(statement, "ex-new", 3000);
            for (String end : List.of("""
                    update fuhito_org_unit_version set valid_to = date '2027-04-01' + length(id)
                    where realm_id = 'ex-new-realm' and id like '%7'""", """
                    update fuhito_org_unit_link set valid_to = date '2027-04-01' + length(id)
                    where realm_id = 'ex-new-realm' and id like '%7'""", """
                    update fuhito_unit_role set valid_to = date '2027-04-01' + length(id)
                    where realm_id = 'ex-new-realm' and id like '%7'""")) {
                statement.execute(end);
            }
            List<Executable> checks = new ArrayList<>(planChecks(statement));
            freshStatistics(statement);
            statement.execute("analyze fuhito_unit_role");
            checks.addAll(planChecks(statement));
            connection.rollback();
            assertAll(checks);
        }
    }

    private static List<Executable> planChecks(Statement statement) throws Exception {
        List<Executable> checks = new ArrayList<>();
        for (String[] part : PARTS) {
            String plan = planOf(statement, """
                    explain select x.%2$s, x.id from fuhito_%1$s x where %3$s = 'ex-new-realm'
                    and x.%2$s >= '2027-04-01' and x.%2$s < '2027-04-02'""".formatted(part[0], part[1], part[2]));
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
}
