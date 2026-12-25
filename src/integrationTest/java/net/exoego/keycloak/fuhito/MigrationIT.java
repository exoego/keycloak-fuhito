package net.exoego.keycloak.fuhito;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

import liquibase.Scope;
import liquibase.analytics.configuration.AnalyticsArgs;
import liquibase.command.CommandScope;
import liquibase.command.core.UpdateCommandStep;
import liquibase.command.core.helpers.DbUrlConnectionArgumentsCommandStep;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.queryRows;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Runs the changelog of the provider jar on a database that Keycloak used before it had the extension.
 */
class MigrationIT {

    private static final String CHANGELOG = "META-INF/fuhito/changelog.xml";

    @Test
    void aRealmOfBeforeTheExtensionGetsItsDefaultHierarchy() throws Exception {
        KeycloakEnvironment.runSql("create database fuhito_migration");
        try (Connection connection = KeycloakEnvironment.openConnection("fuhito_migration");
                Statement statement = connection.createStatement();
                URLClassLoader jar = new URLClassLoader(
                        new URL[] {new File(System.getProperty("provider.jar")).toURI().toURL()},
                        MigrationIT.class.getClassLoader())) {
            statement.execute("create table REALM (ID varchar(36) primary key)");
            statement.execute("insert into REALM (ID) values ('realm-1'), ('realm-2')");
            Database database = DatabaseFactory.getInstance()
                    .findCorrectDatabaseImplementation(new JdbcConnection(connection));

            runChangelog(jar, database);

            // An administrator of Keycloak can choose the ID of a realm, so the hierarchy has an ID of its own.
            assertEquals(List.of("realm-1 default Default 1 true", "realm-2 default Default 1 true"),
                    queryRows(statement, """
                            select realm_id, code, name, version, id ~ '^[0-9a-f-]{36}$'
                            from fuhito_hierarchy order by realm_id"""));
        }
    }

    private static void runChangelog(ClassLoader jar, Database database) throws Exception {
        Scope.child(Map.of(Scope.Attr.resourceAccessor.name(), new ClassLoaderResourceAccessor(jar),
                AnalyticsArgs.ENABLED.getKey(), false), () -> new CommandScope(UpdateCommandStep.COMMAND_NAME)
                        .addArgumentValue(UpdateCommandStep.CHANGELOG_FILE_ARG, CHANGELOG)
                        .addArgumentValue(DbUrlConnectionArgumentsCommandStep.DATABASE_ARG, database)
                        .execute());
    }
}
