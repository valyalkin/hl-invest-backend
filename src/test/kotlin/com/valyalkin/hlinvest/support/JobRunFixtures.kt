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
    fun insert(
        status: String,
        startedAt: Instant,
        took: Duration? = Duration.ofMillis(812),
        reason: String? = null,
        job: String = "heartbeat",
        ruleSetVersion: String? = null,
    ): UUID {
        val id = UUID.randomUUID()
        jdbc.update(
            "INSERT INTO job_runs (id, job_name, status, started_at, finished_at, failure_reason, worker_version, " +
                "rule_set_version) VALUES (?, ?, ?, ?, ?, ?, '12-a1b2c3d', ?)",
            id,
            job,
            status,
            Timestamp.from(startedAt),
            took?.let { Timestamp.from(startedAt.plus(it)) },
            reason,
            ruleSetVersion,
        )
        return id
    }

    companion object {
        const val HEARTBEAT_ID: String = "3f6c1a9e-2b47-4d8a-9e15-7c0b2d4f6a18"
        const val UNIVERSE_REFRESH_ID: String = "b76c17a6-cf4a-489a-b32d-0579a8aa9be5"
        const val FUNDAMENTALS_REFRESH_ID: String = "218f6bd5-8777-4b65-916a-01b288574511"

        /** Jobs are listed by name: fundamentals-refresh, heartbeat, universe-refresh. */
        const val HEARTBEAT_INDEX: Int = 1
    }
}
