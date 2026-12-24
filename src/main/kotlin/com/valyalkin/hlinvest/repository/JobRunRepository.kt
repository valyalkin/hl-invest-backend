package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.model.JobRun
import com.valyalkin.hlinvest.model.JobRunStatus
import com.valyalkin.hlinvest.model.RunCounts
import com.valyalkin.hlinvest.model.RunOutcomeDetail
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Read-only access to `job_runs`. Only the worker writes runs; this class has no write method on
 * purpose (data-model.md). Both "latest" queries use the `(job_name, …)` indexes from V2.
 */
@Repository
class JobRunRepository(
    private val jdbc: JdbcClient,
) {
    /** The most recent run of each named job, by start time. */
    fun findLatest(jobNames: Collection<String>): Map<String, JobRun> =
        if (jobNames.isEmpty()) {
            emptyMap()
        } else {
            jdbc
                .sql(
                    "SELECT DISTINCT ON (job_name) * FROM job_runs WHERE job_name IN (:names) " +
                        "ORDER BY job_name, started_at DESC, id",
                ).param("names", jobNames)
                .query { rs, _ -> rs.toJobRun() }
                .list()
                .associateBy { it.jobName }
        }

    /** The most recent SUCCEEDED run of each named job, by finish time. */
    fun findLastSucceeded(jobNames: Collection<String>): Map<String, JobRun> =
        if (jobNames.isEmpty()) {
            emptyMap()
        } else {
            jdbc
                .sql(
                    "SELECT DISTINCT ON (job_name) * FROM job_runs " +
                        "WHERE job_name IN (:names) AND status = 'SUCCEEDED' " +
                        "ORDER BY job_name, finished_at DESC, id",
                ).param("names", jobNames)
                .query { rs, _ -> rs.toJobRun() }
                .list()
                .associateBy { it.jobName }
        }

    /** One page of a job's runs, newest first. */
    fun findPage(
        jobName: String,
        offset: Long,
        limit: Int,
    ): List<JobRun> =
        jdbc
            .sql(
                "SELECT * FROM job_runs WHERE job_name = :name " +
                    "ORDER BY started_at DESC, id LIMIT :limit OFFSET :offset",
            ).param("name", jobName)
            .param("limit", limit)
            .param("offset", offset)
            .query { rs, _ -> rs.toJobRun() }
            .list()

    fun count(jobName: String): Long =
        jdbc
            .sql("SELECT count(*) FROM job_runs WHERE job_name = :name")
            .param("name", jobName)
            .query(Long::class.java)
            .single()

    private fun ResultSet.toJobRun(): JobRun =
        JobRun(
            id = getObject("id", UUID::class.java),
            jobName = getString("job_name"),
            status = JobRunStatus.valueOf(getString("status")),
            startedAt = getObject("started_at", OffsetDateTime::class.java).toInstant(),
            finishedAt = getObject("finished_at", OffsetDateTime::class.java)?.toInstant(),
            counts = RunCounts(getInt("records_fetched"), getInt("records_rejected"), getInt("records_written")),
            failureReason = getString("failure_reason"),
            workerVersion = getString("worker_version"),
            ruleSetVersion = getString("rule_set_version"),
            outcomeDetail = getString("outcome_detail")?.let { RunOutcomeDetail.valueOf(it) },
            providerCalls = (getObject("provider_calls") as Number?)?.toInt(),
        )
}
