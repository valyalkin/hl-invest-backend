package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.model.Job
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.Duration
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Read-only access to the `jobs` reference table, which migrations own and seed. There is no
 * write method: the backend never changes jobs (Constitution IV). Plain SQL rather than an entity,
 * because the `interval` columns read most simply as seconds.
 */
@Repository
class JobRepository(
    private val jdbc: JdbcClient,
) {
    fun findPage(
        offset: Long,
        limit: Int,
    ): List<Job> =
        jdbc
            .sql("$SELECT ORDER BY name LIMIT :limit OFFSET :offset")
            .param("limit", limit)
            .param("offset", offset)
            .query { rs, _ -> rs.toJob() }
            .list()

    fun count(): Long =
        jdbc
            .sql("SELECT count(*) FROM jobs")
            .query(Long::class.java)
            .single()

    fun findById(id: UUID): Job? =
        jdbc
            .sql("$SELECT WHERE id = :id")
            .param("id", id)
            .query { rs, _ -> rs.toJob() }
            .optional()
            .orElse(null)

    private fun ResultSet.toJob(): Job =
        Job(
            id = getObject("id", UUID::class.java),
            name = getString("name"),
            displayName = getString("display_name"),
            staleAfter = Duration.ofSeconds(getLong("stale_after_seconds")),
            maxDuration = Duration.ofSeconds(getLong("max_duration_seconds")),
            registeredAt = getObject("registered_at", OffsetDateTime::class.java).toInstant(),
        )

    private companion object {
        const val SELECT =
            "SELECT id, name, display_name, " +
                "extract(epoch FROM stale_after)::bigint AS stale_after_seconds, " +
                "extract(epoch FROM max_duration)::bigint AS max_duration_seconds, " +
                "registered_at FROM jobs "
    }
}
