package com.valyalkin.hlinvest.model

import java.time.Instant

/** The read-time rules of data-model.md "Derived by the backend". Pure, so they are unit-tested. */
object JobStatusRules {
    const val TIMED_OUT_REASON = "Timed out"

    /** A run still RUNNING beyond the job's maximum duration is reported as TIMED_OUT. */
    fun effective(
        run: JobRun,
        job: Job,
        now: Instant,
    ): JobRun =
        if (run.status == JobRunStatus.RUNNING && run.startedAt.plus(job.maxDuration).isBefore(now)) {
            run.copy(status = JobRunStatus.TIMED_OUT, failureReason = TIMED_OUT_REASON)
        } else {
            run
        }

    /**
     * Stale: no success finished within `staleAfter`, and the job has been registered for longer
     * than `staleAfter` (so a freshly deployed job is not stale before its first run is due).
     */
    fun isStale(
        job: Job,
        lastSuccessfulRun: JobRun?,
        now: Instant,
    ): Boolean {
        val threshold = now.minus(job.staleAfter)
        val recentSuccess = lastSuccessfulRun?.finishedAt?.let { !it.isBefore(threshold) } ?: false
        return !recentSuccess && job.registeredAt.isBefore(threshold)
    }
}
