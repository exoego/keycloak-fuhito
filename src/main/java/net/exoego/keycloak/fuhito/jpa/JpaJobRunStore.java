package net.exoego.keycloak.fuhito.jpa;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.store.JobRunStore.JobRun;
import net.exoego.keycloak.fuhito.store.JobRunStore;

/**
 * Stores the last run of each long job of one realm in the database of Keycloak.
 */
public class JpaJobRunStore implements JobRunStore {

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the session
     * @param realmId the ID of the realm
     */
    public JpaJobRunStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    private Optional<JobRunEntity> findEntity(String job) {
        return em.createQuery("select r from JobRunEntity r where r.realmId = :realmId and r.job = :job",
                        JobRunEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("job", job)
                .getResultList().stream()
                .findFirst();
    }

    @Override
    public Optional<JobRun> lastRun(String job) {
        return findEntity(job).map(r -> new JobRun(r.job, r.state, r.startedAt, r.endedAt, r.report, r.errorCode));
    }

    @Override
    public void recordStart(String job, Instant at) {
        RowLocks.lockRealm(em, realmId, false);
        Optional<JobRunEntity> stored = findEntity(job);
        JobRunEntity run = stored.orElseGet(JobRunEntity::new);
        run.state = "RUNNING";
        run.startedAt = at;
        run.endedAt = null;
        run.report = null;
        run.errorCode = null;
        if (stored.isEmpty()) {
            run.id = UUID.randomUUID().toString();
            run.realmId = realmId.value();
            run.job = job;
            em.persist(run);
        }
        em.flush();
    }

    @Override
    public void recordEnd(String job, Instant at, String state, String report, String errorCode) {
        RowLocks.lockRealm(em, realmId, false);
        findEntity(job).ifPresent(run -> {
            run.state = state;
            run.endedAt = at;
            run.report = report;
            run.errorCode = errorCode;
            em.flush();
        });
    }
}
