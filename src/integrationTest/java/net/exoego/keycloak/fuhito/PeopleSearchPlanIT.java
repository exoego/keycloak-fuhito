package net.exoego.keycloak.fuhito;

import java.sql.Connection;
import java.sql.Statement;
import java.util.List;

import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.OldStatistics.freshStatistics;
import static net.exoego.keycloak.fuhito.OldStatistics.planOf;
import static net.exoego.keycloak.fuhito.OldStatistics.realmsWithOldStatistics;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// The plans of the search and the count of JpaPersonStore by a text, as Hibernate writes them.
class PeopleSearchPlanIT {

    private static final String BY_TEXT = """
             from fuhito_person p where (p.realm_id || '') = 'ex-old-realm' and (p.id in (select n.person_id
            from fuhito_person_name n where (n.realm_id || '') = 'ex-old-realm'
            and (lower(n.name) like '%zzz%' escape '!' or lower(n.phonetic_name) like '%zzz%' escape '!')
            and (n.valid_to is null or n.valid_to > date '2026-06-15')
            and (n.valid_from is null or n.valid_from <= date '2026-06-15' or not exists (select 1
            from fuhito_person_name o where o.person_id = n.person_id
            and (o.valid_from is null or o.valid_from < n.valid_from))))
            or p.user_id in (select u.id from user_entity u where u.realm_id = 'ex-old-realm'
            and (lower(u.first_name) like '%zzz%' escape '!' or lower(u.last_name) like '%zzz%' escape '!')))""";

    @Test
    void aSearchInASmallRealmDoesNotReadThePeopleOfALargeOne() throws Exception {
        try (Connection connection = KeycloakEnvironment.openConnection();
                Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            realmsWithOldStatistics(statement);
            statement.execute("""
                    insert into fuhito_person_name (period_id, language, realm_id, person_id, is_primary, name)
                    select 'n-' || p.id, 'ja', p.realm_id, p.id, true, 'Person ' || p.id from fuhito_person p""");
            freshStatistics(statement);
            statement.execute("analyze fuhito_person_name");
            for (String explain : List.of(
                    "explain select p.*" + BY_TEXT + " order by p.id fetch first 100 rows only",
                    "explain select count(p.id)" + BY_TEXT)) {
                String plan = planOf(statement, explain);
                assertTrue(plan.contains("idx_fuhito_person_export"), plan);
                assertTrue(plan.contains("idx_fuhito_person_name_realm"), plan);
                assertFalse(plan.contains("Seq Scan on fuhito_person_name"), plan);
            }
            connection.rollback();
        }
    }
}
