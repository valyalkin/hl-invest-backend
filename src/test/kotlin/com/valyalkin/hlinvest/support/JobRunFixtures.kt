package com.valyalkin.hlinvest.support

import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Timestamp
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** Inserts `job_runs` rows the way the worker would, for tests that read them. */
class JobRunFixtures(
    private val jdbc: JdbcTemplate,
) {
    @Suppress("LongParameterList")
    fun insert(
        status: String,
        startedAt: Instant,
        took: Duration? = Duration.ofMillis(812),
        reason: String? = null,
        job: String = "heartbeat",
        ruleSetVersion: String? = null,
        outcomeDetail: String? = null,
        providerCalls: Int? = null,
    ): UUID {
        val id = UUID.randomUUID()
        jdbc.update(
            "INSERT INTO job_runs (id, job_name, status, started_at, finished_at, failure_reason, worker_version, " +
                "rule_set_version, outcome_detail, provider_calls) VALUES (?, ?, ?, ?, ?, ?, '12-a1b2c3d', ?, ?, ?)",
            id,
            job,
            status,
            Timestamp.from(startedAt),
            took?.let { Timestamp.from(startedAt.plus(it)) },
            reason,
            ruleSetVersion,
            outcomeDetail,
            providerCalls,
        )
        return id
    }

    companion object {
        const val HEARTBEAT_ID: String = "3f6c1a9e-2b47-4d8a-9e15-7c0b2d4f6a18"
        const val UNIVERSE_REFRESH_ID: String = "b76c17a6-cf4a-489a-b32d-0579a8aa9be5"
        const val FUNDAMENTALS_REFRESH_ID: String = "218f6bd5-8777-4b65-916a-01b288574511"

        const val PRICES_DAILY_ID: String = "5b0f2c64-9d1e-4a37-8c6b-2e4f7a913d05"

        /** Jobs are listed by name: fundamentals-refresh, fx-daily, heartbeat, prices-daily, universe-refresh. */
        const val HEARTBEAT_INDEX: Int = 2
        const val PRICES_DAILY_INDEX: Int = 3
        const val UNIVERSE_REFRESH_INDEX: Int = 4
        const val JOB_COUNT: Int = 5
    }
}
