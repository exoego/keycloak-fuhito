package net.exoego.keycloak.fuhito.jpa;

import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;

/**
 * Limits how long one statement of a transaction may run. PostgreSQL stops a statement that runs longer, so a
 * statement that never ends cannot hold a connection of the pool that Keycloak shares with every realm.
 */
public final class StatementTimeout {

    // pg_settings gives the limit in milliseconds, and 0 for no limit.
    private static final QueryText LIMIT = QueryText.ofConstant("""
            select set_config('statement_timeout', cast(?1 as text), true) from pg_settings
            where name = 'statement_timeout' and (cast(setting as bigint) = 0 or cast(setting as bigint) > ?1)""");

    private StatementTimeout() {
    }

    /**
     * Sets the limit until the end of the transaction. A shorter limit of the database stays, so the setting of an
     * operator is never made longer.
     *
     * @param em the entity manager of the transaction
     * @param seconds the limit in seconds
     */
    public static void limitTransaction(EntityManager em, int seconds) {
        em.createNativeQuery(LIMIT.toQueryString())
                .setParameter(1, seconds * 1000L)
                .setFlushMode(FlushModeType.COMMIT)
                .getResultList();
    }
}
