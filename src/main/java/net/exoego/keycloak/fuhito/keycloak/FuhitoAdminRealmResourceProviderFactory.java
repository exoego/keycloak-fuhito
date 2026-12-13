package net.exoego.keycloak.fuhito.keycloak;

import java.util.List;

import org.keycloak.Config;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;
import org.keycloak.models.utils.PostMigrationEvent;
import org.keycloak.provider.ProviderConfigProperty;
import org.keycloak.provider.ProviderConfigurationBuilder;
import org.keycloak.services.resources.admin.ext.AdminRealmResourceProvider;
import org.keycloak.services.resources.admin.ext.AdminRealmResourceProviderFactory;

/**
 * Serves the admin REST API of this extension under {@code /admin/realms/{realm}/fuhito}.
 */
public class FuhitoAdminRealmResourceProviderFactory implements AdminRealmResourceProviderFactory {

    /**
     * The provider ID. It is also the path segment of the API.
     */
    public static final String ID = "fuhito";

    /**
     * The option with the number of seconds between two runs of the cleanup of the change log.
     */
    static final String CLEANUP_INTERVAL_OPTION = "change-log-cleanup-interval";

    /**
     * The option with the number of seconds that one statement of a request of the API may run.
     */
    static final String STATEMENT_TIMEOUT_OPTION = "statement-timeout";

    // The transaction of a request of Keycloak times out after 300 seconds. A request with a longer statement fails
    // at its end, so the limit stops no request that would succeed.
    private static final int DEFAULT_STATEMENT_TIMEOUT_SECONDS = 300;

    // PostgreSQL keeps the limit as a number of milliseconds in 32 bits.
    private static final int MAX_STATEMENT_TIMEOUT_SECONDS = Integer.MAX_VALUE / 1000;

    // A realm keeps a propagated change for a number of days, so a run a day is enough.
    private static final int DEFAULT_CLEANUP_SECONDS = 86_400;

    private int cleanupSeconds = DEFAULT_CLEANUP_SECONDS;

    private int statementTimeoutSeconds = DEFAULT_STATEMENT_TIMEOUT_SECONDS;

    /**
     * Creates the factory.
     */
    public FuhitoAdminRealmResourceProviderFactory() {
    }

    @Override
    public AdminRealmResourceProvider create(KeycloakSession session) {
        return new FuhitoAdminRealmResourceProvider(statementTimeoutSeconds);
    }

    @Override
    public void init(Config.Scope config) {
        cleanupSeconds = secondsOption(config, CLEANUP_INTERVAL_OPTION, DEFAULT_CLEANUP_SECONDS);
        statementTimeoutSeconds = secondsOption(config, STATEMENT_TIMEOUT_OPTION, DEFAULT_STATEMENT_TIMEOUT_SECONDS);
        if (statementTimeoutSeconds > MAX_STATEMENT_TIMEOUT_SECONDS) {
            throw new IllegalArgumentException("The option " + STATEMENT_TIMEOUT_OPTION
                    + " must be a number of seconds of " + MAX_STATEMENT_TIMEOUT_SECONDS + " or less, not "
                    + statementTimeoutSeconds + ".");
        }
    }

    private static int secondsOption(Config.Scope config, String option, int defaultSeconds) {
        int seconds = config.getInt(option, defaultSeconds);
        if (seconds < 1) {
            throw new IllegalArgumentException("The option " + option
                    + " must be a number of seconds of 1 or more, not " + seconds + ".");
        }
        return seconds;
    }

    @Override
    public void postInit(KeycloakSessionFactory factory) {
        // The tables exist only after the migration of the database.
        factory.register(event -> {
            if (event instanceof PostMigrationEvent) {
                ChangeLogSchedule.startCleanup(factory, cleanupSeconds * 1000L);
            }
        });
    }

    @Override
    public List<ProviderConfigProperty> getConfigMetadata() {
        return ProviderConfigurationBuilder.create()
                .property()
                .name(CLEANUP_INTERVAL_OPTION)
                .type(ProviderConfigProperty.INTEGER_TYPE)
                .helpText("The number of seconds between two runs of the task that removes the propagated changes"
                        + " that each realm keeps no longer. By default it runs once a day. The first run comes"
                        + " 15 minutes after the start, or after one interval when that is shorter.")
                .defaultValue(DEFAULT_CLEANUP_SECONDS)
                .add()
                .property()
                .name(STATEMENT_TIMEOUT_OPTION)
                .type(ProviderConfigProperty.INTEGER_TYPE)
                .helpText("The number of seconds that one statement of a request of the API may run. PostgreSQL"
                        + " stops a statement that runs longer, and the request fails with 503. A shorter"
                        + " statement_timeout of the database stays as it is.")
                .defaultValue(DEFAULT_STATEMENT_TIMEOUT_SECONDS)
                .add()
                .build();
    }

    @Override
    public void close() {
    }

    @Override
    public String getId() {
        return ID;
    }
}
