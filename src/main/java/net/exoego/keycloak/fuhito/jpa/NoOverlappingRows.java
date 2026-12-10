package net.exoego.keycloak.fuhito.jpa;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import liquibase.database.Database;
import liquibase.database.jvm.JdbcConnection;
import liquibase.exception.CustomPreconditionErrorException;
import liquibase.exception.CustomPreconditionFailedException;
import liquibase.exception.DatabaseException;
import liquibase.precondition.CustomPrecondition;
import org.jboss.logging.Logger;

/**
 * Lets a change set add exclusion constraints only to a database that can take them. The database needs btree_gist,
 * and no stored rows may break a rule. Writes at the same moment can store such rows while the database has no
 * btree_gist. Keycloak must still start then, as the API is the way to change the rows.
 */
public final class NoOverlappingRows implements CustomPrecondition {

    private static final Logger LOG = Logger.getLogger(NoOverlappingRows.class);

    private static final int SHOWN = 20;

    private static final String EXTENSION = "SELECT NULL, NULL FROM pg_extension WHERE extname = 'btree_gist'";

    private static final String PERIOD_OF_SERVICE = """
            SELECT NULL, NULL FROM information_schema.columns WHERE table_schema = current_schema()
            AND table_name = 'fuhito_assignment' AND column_name = 'period_of_service_id'""";

    // Each query has the columns and the condition of its constraint, and gives one row more than the log shows.
    // The queries have the names of before 0.1.0-period-of-service. A database that gets btree_gist late runs the
    // check after that change set, so the check takes the new name of the column then.
    private enum Rule {
        EX_FUHITO_ORG_UNIT_VERSION_PERIOD("org units", """
                SELECT DISTINCT a.ORG_UNIT_ID, a.REALM_ID FROM FUHITO_ORG_UNIT_VERSION a
                JOIN FUHITO_ORG_UNIT_VERSION b ON b.ORG_UNIT_ID = a.ORG_UNIT_ID AND b.ctid <> a.ctid
                AND daterange(a.VALID_FROM, a.VALID_TO) && daterange(b.VALID_FROM, b.VALID_TO)
                ORDER BY 1 LIMIT 21"""),
        EX_FUHITO_ORG_UNIT_VERSION_CODE("org units", """
                SELECT DISTINCT a.ORG_UNIT_ID, a.REALM_ID FROM FUHITO_ORG_UNIT_VERSION a
                JOIN FUHITO_ORG_UNIT_VERSION b ON b.REALM_ID = a.REALM_ID AND b.CODE = a.CODE AND b.ctid <> a.ctid
                AND daterange(a.VALID_FROM, a.VALID_TO) && daterange(b.VALID_FROM, b.VALID_TO)
                ORDER BY 1 LIMIT 21"""),
        EX_FUHITO_ORG_UNIT_LINK_PERIOD("org units", """
                SELECT DISTINCT a.CHILD_ID, a.REALM_ID FROM FUHITO_ORG_UNIT_LINK a
                JOIN FUHITO_ORG_UNIT_LINK b ON b.HIERARCHY_ID = a.HIERARCHY_ID AND b.CHILD_ID = a.CHILD_ID
                AND b.ctid <> a.ctid
                AND daterange(a.VALID_FROM, a.VALID_TO) && daterange(b.VALID_FROM, b.VALID_TO)
                ORDER BY 1 LIMIT 21"""),
        EX_FUHITO_EMPLOYMENT_TERMS_PERIOD("periods of service", """
                SELECT DISTINCT a.EMPLOYMENT_ID, a.REALM_ID FROM FUHITO_EMPLOYMENT_TERMS a
                JOIN FUHITO_EMPLOYMENT_TERMS b ON b.EMPLOYMENT_ID = a.EMPLOYMENT_ID AND b.ctid <> a.ctid
                AND daterange(a.VALID_FROM, a.VALID_TO) && daterange(b.VALID_FROM, b.VALID_TO)
                ORDER BY 1 LIMIT 21"""),
        EX_FUHITO_ASSIGNMENT_PERIOD("assignments", """
                SELECT DISTINCT a.ASSIGNMENT_ID, a.REALM_ID FROM FUHITO_ASSIGNMENT a
                JOIN FUHITO_ASSIGNMENT b ON b.ASSIGNMENT_ID = a.ASSIGNMENT_ID AND b.ctid <> a.ctid
                AND daterange(a.VALID_FROM, a.VALID_TO) && daterange(b.VALID_FROM, b.VALID_TO)
                ORDER BY 1 LIMIT 21"""),
        EX_FUHITO_ASSIGNMENT_PRIMARY("periods of service", """
                SELECT DISTINCT a.EMPLOYMENT_ID, a.REALM_ID FROM FUHITO_ASSIGNMENT a
                JOIN FUHITO_ASSIGNMENT b ON b.EMPLOYMENT_ID = a.EMPLOYMENT_ID AND b.IS_PRIMARY AND b.ctid <> a.ctid
                AND daterange(a.VALID_FROM, a.VALID_TO) && daterange(b.VALID_FROM, b.VALID_TO)
                WHERE a.IS_PRIMARY
                ORDER BY 1 LIMIT 21"""),
        EX_FUHITO_UNIT_ROLE_PERIOD("periods of service", """
                SELECT DISTINCT a.EMPLOYMENT_ID, a.REALM_ID FROM FUHITO_UNIT_ROLE a
                JOIN FUHITO_UNIT_ROLE b ON b.EMPLOYMENT_ID = a.EMPLOYMENT_ID AND b.ORG_UNIT_ID = a.ORG_UNIT_ID
                AND b.ROLE_ID = a.ROLE_ID AND b.ctid <> a.ctid
                AND daterange(a.VALID_FROM, a.VALID_TO) && daterange(b.VALID_FROM, b.VALID_TO)
                ORDER BY 1 LIMIT 21"""),
        EX_FUHITO_REF_ITEM_NAME_PERIOD("reference items", """
                SELECT DISTINCT a.REF_ITEM_ID, a.REALM_ID FROM FUHITO_REF_ITEM_NAME a
                JOIN FUHITO_REF_ITEM_NAME b ON b.REF_ITEM_ID = a.REF_ITEM_ID AND b.IS_PRIMARY AND b.ctid <> a.ctid
                AND daterange(a.VALID_FROM, a.VALID_TO) && daterange(b.VALID_FROM, b.VALID_TO)
                WHERE a.IS_PRIMARY
                ORDER BY 1 LIMIT 21""");

        private final String owners;
        private final String query;

        Rule(String owners, String query) {
            this.owners = owners;
            this.query = query;
        }
    }

    private String constraints = "";

    /**
     * Sets the constraints that the change set adds.
     *
     * @param constraints the names of the constraints, with spaces between them
     */
    public void setConstraints(String constraints) {
        this.constraints = constraints;
    }

    @Override
    public void check(Database database) throws CustomPreconditionFailedException, CustomPreconditionErrorException {
        List<String> broken = new ArrayList<>();
        try (Statement statement = ((JdbcConnection) database.getConnection()).createStatement()) {
            if (rows(statement, EXTENSION).isEmpty()) {
                throw new CustomPreconditionFailedException("The database has no btree_gist.");
            }
            boolean renamed = !rows(statement, PERIOD_OF_SERVICE).isEmpty();
            for (String name : constraints.strip().split("\\s+", -1)) {
                Rule rule = Rule.valueOf(name);
                List<String> found = rows(statement,
                        renamed ? rule.query.replace("EMPLOYMENT_ID", "PERIOD_OF_SERVICE_ID") : rule.query);
                if (!found.isEmpty()) {
                    broken.add(name);
                    LOG.warnf("The database does not get the rule %s, because stored rows break it. They are of these "
                            + "%s: %s%s. Change them through the API. The next start of Keycloak tries again.", name,
                            rule.owners, String.join(", ", found.subList(0, Math.min(SHOWN, found.size()))),
                            found.size() > SHOWN ? ", and more" : "");
                }
            }
        } catch (SQLException | DatabaseException e) {
            throw new CustomPreconditionErrorException("The search for rows that break a rule failed.", e);
        }
        if (!broken.isEmpty()) {
            throw new CustomPreconditionFailedException("Stored rows break " + String.join(", ", broken) + ".");
        }
    }

    private static List<String> rows(Statement statement, String query) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (ResultSet result = statement.executeQuery(query)) {
            while (result.next()) {
                rows.add(result.getString(1) + " in the realm with the ID " + result.getString(2));
            }
        }
        return rows;
    }
}
