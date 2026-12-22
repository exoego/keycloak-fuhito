package net.exoego.keycloak.fuhito.store;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

/**
 * Storage of the last run of each long job of one realm.
 */
public interface JobRunStore {

    /**
     * A long job.
     */
    enum Job {
        /**
         * The sync from user attributes.
         */
        SYNC;

        /**
         * Gives the name of the job, as the API and the database have it. It is also the start of the error codes of
         * the job.
         *
         * @return the name
         */
        public String apiName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * The state of a run as stored.
     */
    enum State {
        /**
         * The run goes on, or its node stopped.
         */
        RUNNING,
        /**
         * The run ended with a report.
         */
        DONE,
        /**
         * The run ended with an error.
         */
        FAILED
    }

    /**
     * The last run of a long job, such as a sync from user attributes.
     *
     * @param job the name of the job
     * @param state the state
     * @param startedAt when the run started
     * @param endedAt when the run ended, or null while it runs
     * @param report the counts of the report as JSON, or null
     * @param errorCode the code of the error of a failed run, or null
     */
    record JobRun(Job job, State state, Instant startedAt, Instant endedAt, String report, String errorCode) {
    }

    /**
     * Returns the last run of a job.
     *
     * @param job the name of the job
     * @return the run, or empty when the job never ran
     */
    Optional<JobRun> lastRun(Job job);

    /**
     * Records the start of a run, in place of the run before.
     *
     * @param job the name of the job
     * @param at when it started
     */
    void recordStart(Job job, Instant at);

    /**
     * Records the end of the run that started last.
     *
     * @param job the name of the job
     * @param at when it ended
     * @param state {@link State#DONE} or {@link State#FAILED}
     * @param report the counts of the report as JSON, or null
     * @param errorCode the code of the error, or null
     */
    void recordEnd(Job job, Instant at, State state, String report, String errorCode);
}
