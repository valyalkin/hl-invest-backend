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

/** Detail on a `SUCCEEDED` run (003 R-219, analysis G5). */
enum class RunOutcomeDetail {
    /** The daily call budget ran out; the next run continues where this one stopped. */
    BUDGET_REACHED,

    /** No provider key is configured, so the job skipped its provider work. */
    NO_PROVIDER_KEY,

    /** A normal daily run spent more than half the call budget: a warning. */
    OVER_HALF_BUDGET,
}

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
    /** Why a `SUCCEEDED` run stopped early or warned (003 R-219); null otherwise and for older runs. */
    val outcomeDetail: RunOutcomeDetail? = null,
    /** Calls charged by a paid data provider (EODHD); null for jobs that make none. */
    val providerCalls: Int? = null,
) {
    /** Start to finish; null while the run has not finished. */
    val duration: Duration? get() = finishedAt?.let { Duration.between(startedAt, it) }
}
