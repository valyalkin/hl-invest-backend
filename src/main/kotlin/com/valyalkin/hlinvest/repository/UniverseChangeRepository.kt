package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.model.Money
import com.valyalkin.hlinvest.model.UniverseChange
import com.valyalkin.hlinvest.model.UniverseChangeKind
import com.valyalkin.hlinvest.model.UniverseChangeRule
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.LocalDate
import java.util.UUID

/** Read-only access to the universe runs' review lists; the worker is the only writer. */
@Repository
class UniverseChangeRepository(
    private val jdbc: JdbcClient,
) {
    /** The latest SUCCEEDED `universe-refresh` run, by finish time. */
    fun latestRunId(): UUID? =
        jdbc
            .sql(
                "SELECT id FROM job_runs WHERE job_name = 'universe-refresh' AND status = 'SUCCEEDED' " +
                    "ORDER BY finished_at DESC NULLS LAST, started_at DESC LIMIT 1",
            ).query(UUID::class.java)
            .optional()
            .orElse(null)

    fun findPage(
        jobRunId: UUID,
        kind: UniverseChangeKind?,
        offset: Long,
        limit: Int,
    ): List<UniverseChange> =
        jdbc
            .sql(
                "SELECT * FROM universe_run_changes WHERE ${where(kind)} " +
                    "ORDER BY kind, lower(name), cik, id LIMIT :limit OFFSET :offset",
            ).params(params(jobRunId, kind) + mapOf("limit" to limit, "offset" to offset))
            .query { rs, _ ->
                UniverseChange(
                    cik = rs.getInt("cik"),
                    companyId = rs.getObject("company_id", UUID::class.java),
                    name = rs.getString("name"),
                    kind = UniverseChangeKind.valueOf(rs.getString("kind")),
                    rule = rs.getString("rule")?.let { rule -> UniverseChangeRule.entries.find { it.name == rule } },
                    measuredValue = rs.getBigDecimal("measured_value")?.let { Money(it, CURRENCY) },
                    threshold = rs.getBigDecimal("threshold")?.let { Money(it, CURRENCY) },
                    belowSince = rs.getObject("below_since", LocalDate::class.java),
                )
            }.list()

    fun count(
        jobRunId: UUID,
        kind: UniverseChangeKind?,
    ): Long =
        jdbc
            .sql("SELECT count(*) FROM universe_run_changes WHERE ${where(kind)}")
            .params(params(jobRunId, kind))
            .query(Long::class.java)
            .single()

    private fun where(kind: UniverseChangeKind?): String =
        if (kind == null) "job_run_id = :run" else "job_run_id = :run AND kind = :kind"

    private fun params(
        jobRunId: UUID,
        kind: UniverseChangeKind?,
    ): Map<String, Any> = listOfNotNull("run" to jobRunId, kind?.let { "kind" to it.name }).toMap()

    private companion object {
        /** Measured values and thresholds are stored in USD. */
        const val CURRENCY = "USD"
    }
}
