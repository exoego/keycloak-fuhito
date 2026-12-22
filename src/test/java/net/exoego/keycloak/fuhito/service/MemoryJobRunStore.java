package net.exoego.keycloak.fuhito.service;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.store.JobRunStore;

final class MemoryJobRunStore implements JobRunStore {

    private final Map<Job, JobRun> runs = new EnumMap<>(Job.class);

    @Override
    public Optional<JobRun> lastRun(Job job) {
        return Optional.ofNullable(runs.get(job));
    }

    @Override
    public void recordStart(Job job, Instant at) {
        runs.put(job, new JobRun(job, State.RUNNING, at, null, null, null));
    }

    @Override
    public void recordEnd(Job job, Instant at, State state, String report, String errorCode) {
        runs.computeIfPresent(job, (name, run) -> new JobRun(name, state, run.startedAt(), at, report, errorCode));
    }
}
