package com.valyalkin.hlinvest.model

import java.time.Duration
import java.time.Instant
import java.util.UUID

/** Records counted by one run; all zero for the heartbeat. */
data class RunCounts(
    val fetched: Int,
    val rejected: Int,
    val written: Int,
)

/**
 * One execution of a job, written only by the worker. [status] is the stored value until the
 * service applies the read-time rules (see [JobStatusRules]), after which it may be [JobRunStatus.TIMED_OUT].
 */
data class JobRun(
    val id: UUID,
    val jobName: String,
    val status: JobRunStatus,
    val startedAt: Instant,
    val finishedAt: Instant?,
    val counts: RunCounts,
    val failureReason: String?,
    val workerVersion: String,
    /** Rule file versions the run used (`universe-rules@1.0.0`); null for jobs without rules. */
    val ruleSetVersion: String? = null,
) {
    /** Start to finish; null while the run has not finished. */
    val duration: Duration? get() = finishedAt?.let { Duration.between(startedAt, it) }
}
