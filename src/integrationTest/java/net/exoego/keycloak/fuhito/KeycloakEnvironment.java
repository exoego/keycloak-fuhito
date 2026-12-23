package net.exoego.keycloak.fuhito;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import net.exoego.keycloak.userstore.UsersWithNoRow;
import org.testcontainers.containers.Network;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One Keycloak with the provider jar and one PostgreSQL, shared by all integration tests of a run.
 * Testcontainers removes the containers when the JVM exits.
 */
final class KeycloakEnvironment {

    private static final Network NETWORK = Network.newNetwork();

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18")
            .withNetwork(NETWORK)
            .withNetworkAliases("postgres")
            .withDatabaseName("keycloak")
            .withUsername("keycloak")
            .withPassword("keycloak");

    static final KeycloakContainer KEYCLOAK = keycloakOn("keycloak")
            // The cleanup of the change log removes only what a test made old, so a test can wait for it.
            .withEnv("KC_SPI_ADMIN_REALM_RESTAPI_EXTENSION__FUHITO__CHANGE_LOG_CLEANUP_INTERVAL", "2")
            // The tests make more than 400 realms. With the default of 10,000 entries, each request of an administrator
            // of the master realm then takes seconds.
            .withEnv("KC_CACHE_EMBEDDED_REALMS_MAX_COUNT", "100000")
            // As for a large restore. With the default, Keycloak refuses a large body before the extension does.
            .withCopyToContainer(Transferable.of("quarkus.http.limits.max-body-size=40M\n"),
                    "/opt/keycloak/conf/quarkus.properties");

    static {
        POSTGRES.start();
        KEYCLOAK.start();
        // Testcontainers kills the container after the JVM exits, so the data is read before that.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> Coverage.saveCoverage(KEYCLOAK)));
    }

    private KeycloakEnvironment() {
    }

    /** Makes a Keycloak with the provider jar on a database of the shared server, for a test that starts it. */
    static KeycloakContainer keycloakOn(String database) {
        return Coverage.keycloakContainer()
                .withNetwork(NETWORK)
                .withProviderLibsFrom(List.of(new File(System.getProperty("provider.jar")), userStoreJar()))
                .withEnv("KC_DB", "postgres")
                .withEnv("KC_DB_URL", "jdbc:postgresql://postgres:5432/" + database)
                .withEnv("KC_DB_USERNAME", "keycloak")
                .withEnv("KC_DB_PASSWORD", "keycloak");
    }

    private static File userStoreJar() {
        try {
            File file = File.createTempFile("user-store", ".jar");
            file.deleteOnExit();
            String folder = UsersWithNoRow.class.getPackageName().replace('.', '/') + "/";
            try (var jar = new JarOutputStream(new FileOutputStream(file))) {
                for (String name : List.of("UsersWithNoRow", "UsersWithNoRow$Store", "UsersWithNoRow$Outsider")) {
                    jar.putNextEntry(new JarEntry(folder + name + ".class"));
                    try (var bytes = UsersWithNoRow.class.getResourceAsStream(name + ".class")) {
                        bytes.transferTo(jar);
                    }
                }
                jar.putNextEntry(new JarEntry("META-INF/services/org.keycloak.storage.UserStorageProviderFactory"));
                jar.write(UsersWithNoRow.class.getName().getBytes(StandardCharsets.UTF_8));
            }
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Opens a connection to the database of Keycloak, for a test that holds a lock. */
    static Connection openConnection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    /** Opens a connection to another database of the same server, for a test that makes its own schema. */
    static Connection openConnection(String database) throws SQLException {
        return DriverManager.getConnection("jdbc:postgresql://" + POSTGRES.getHost() + ":"
                + POSTGRES.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT) + "/" + database,
                POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    /** Runs a statement and returns the first column of its first row, or an empty text. */
    static String runSql(String sql) throws Exception {
        return runSqlOn(POSTGRES, sql);
    }

    /** Runs a statement that must fail, and returns the error of the database. */
    static String sqlError(String sql) {
        return assertThrows(SQLException.class, () -> runSqlOn(POSTGRES, sql)).getMessage();
    }

    // Starts a write, waits until the database makes it wait for the lock of the connection, and returns it.
    static <T> CompletableFuture<T> waitingFor(Connection holder, Callable<T> write) throws Exception {
        return waitingFor(backendPid(holder), write);
    }

    // The same for a lock of another backend of the database, such as one that waits itself. The cleanup of the
    // change log can wait for the removal of a realm at any time, so it does not count.
    static <T> CompletableFuture<T> waitingFor(String pid, Callable<T> write) throws Exception {
        String waiting = "select count(*) from pg_stat_activity where " + pid + " = any(pg_blocking_pids(pid))"
                + " and query not like '%for key share'";
        long before = Long.parseLong(runSql(waiting));
        CompletableFuture<T> started = inBackground(write);
        long now = readUntil(() -> Long.parseLong(runSql(waiting)), count -> count != before);
        assertNotEquals(before, now, "the write never waited");
        return started;
    }

    // The value may still not pass after the minute, so the caller asserts on it.
    static <T> T readUntil(Callable<T> read, Predicate<T> passes) throws Exception {
        long end = System.nanoTime() + Duration.ofMinutes(1).toNanos();
        T last = read.call();
        while (!passes.test(last) && System.nanoTime() < end) {
            // sloplint-allow(agent/no-sleep-in-tests): every wait of a test goes through this one sleep
            Thread.sleep(100);
            last = read.call();
        }
        return last;
    }

    // Each call gets a thread of its own. The common pool has one thread less than the machine has CPUs, and the
    // waiting writes of one test can take all of them.
    static <T> CompletableFuture<T> inBackground(Callable<T> call) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return call.call();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }, task -> Thread.ofPlatform().daemon().start(task));
    }

    // The backend that waits for the lock of the connection, such as a write that waitingFor started.
    static String waiterOf(Connection holder) throws Exception {
        return runSql("select pid from pg_stat_activity where " + backendPid(holder) + " = any(pg_blocking_pids(pid))");
    }

    private static String backendPid(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery("select pg_backend_pid()")) {
            row.next();
            return row.getString(1);
        }
    }

    // A connection that holds a row, as a write that has not ended does.
    static Connection holdingRow(String table, String id) throws Exception {
        Connection connection = openConnection();
        connection.setAutoCommit(false);
        lockOne(connection, "select id from " + table + " where id = ? for no key update", id);
        return connection;
    }

    // A connection that holds the lock of the writes of a realm, as a write that has not ended does. A bulk write
    // holds it alone.
    static Connection holdingRealm(String realmId, boolean alone) throws Exception {
        Connection connection = openConnection();
        connection.setAutoCommit(false);
        try (PreparedStatement statement = connection.prepareStatement(alone
                ? "select realm_id from fuhito_realm_write where realm_id = ? for no key update"
                : "select realm_id from fuhito_realm_write where realm_id = ? for share")) {
            statement.setString(1, realmId);
            try (ResultSet row = statement.executeQuery()) {
                assertTrue(row.next());
            }
        }
        return connection;
    }

    // The length of the log of Keycloak, so that a test reads only what comes after it.
    static int logLength() {
        return KEYCLOAK.getLogs().length();
    }

    // The deadlocks that PostgreSQL found since the log had the length. It ends each one with an error of one side.
    static long deadlocksSince(int logLength) {
        return KEYCLOAK.getLogs().substring(logLength).lines()
                .filter(line -> line.contains("deadlock detected"))
                .count();
    }

    // The rows of the version of an assignment. The version goes with the last row of the periods.
    static long versionRows(String assignmentId) throws SQLException {
        try (Connection connection = openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "select count(*) from fuhito_assignment_version where id = ?")) {
            statement.setString(1, assignmentId);
            try (ResultSet row = statement.executeQuery()) {
                row.next();
                return row.getLong(1);
            }
        }
    }

    // A lock and not an update. When an update ends, each write that waits for the row reads its new version again,
    // and two such writes can then go on in either order.
    static void lockOne(Connection connection, String sql, String id) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                assertTrue(rows.next());
                assertFalse(rows.next());
            }
        }
    }

    static void updateOne(Connection connection, String sql, String id) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            assertEquals(1, statement.executeUpdate());
        }
    }

    // The rows of a query, each with a space between its cells.
    static List<String> queryRows(Statement statement, String query) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (ResultSet result = statement.executeQuery(query)) {
            int columns = result.getMetaData().getColumnCount();
            while (result.next()) {
                List<String> cells = new ArrayList<>();
                for (int i = 1; i <= columns; i++) {
                    cells.add(String.valueOf(result.getObject(i)));
                }
                rows.add(String.join(" ", cells));
            }
        }
        return rows;
    }

    // JDBC, not psql in the container. A docker exec sometimes never reports that it ended.
    static String runSqlOn(PostgreSQLContainer postgres, String sql) throws SQLException {
        try (Connection connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(),
                postgres.getPassword());
                Statement statement = connection.createStatement()) {
            if (!statement.execute(sql)) {
                return "";
            }
            try (ResultSet rows = statement.getResultSet()) {
                return rows.next() ? String.valueOf(rows.getObject(1)) : "";
            }
        }
    }
}
