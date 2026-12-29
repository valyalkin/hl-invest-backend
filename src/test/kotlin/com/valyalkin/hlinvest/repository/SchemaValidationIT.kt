package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.dao.DataIntegrityViolationException
import java.util.UUID

/**
 * The context starting at all proves `ddl-auto: validate` accepts Flyway V1-V8 against the
 * entities. The rest pins 001 data-model.md's constraints to the database itself; the 002 tables
 * are pinned by [FundamentalsSchemaIT] and the 003 tables by [MarketSchemaIT].
 */
class SchemaValidationIT : AbstractIntegrationTest() {
    @Test
    fun `V1 to V11 and the repeatable fact definitions applied cleanly`() {
        val applied =
            jdbcTemplate.queryForList(
                "SELECT version, script, success FROM flyway_schema_history ORDER BY installed_rank",
            )

        assertThat(
            applied.map { it["version"] },
        ).containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", null)
        assertThat(applied.last()["script"]).isEqualTo("R__fact_definitions.sql")
        assertThat(applied).allSatisfy({ assertThat(it["success"]).isEqualTo(true) })
    }

    // ------------------------------------------------------------------------------------ users

    @Test
    fun `users has exactly the data-model columns, types and nullability`() {
        val columns = columnsOf("users")

        assertThat(columns.keys).containsExactlyInAnyOrder(
            "id",
            "auth0_subject",
            "display_name",
            "email",
            "avatar_url",
            "base_currency",
            "first_seen_at",
            "last_seen_at",
            "version",
        )
        assertThat(columns.getValue("id")["data_type"]).isEqualTo("uuid")
        assertThat(columns.getValue("auth0_subject")["character_maximum_length"]).isEqualTo(255)
        assertThat(columns.getValue("auth0_subject")["is_nullable"]).isEqualTo("NO")
        assertThat(columns.getValue("email")["character_maximum_length"]).isEqualTo(320)
        assertThat(columns.getValue("email")["is_nullable"]).isEqualTo("YES")
        assertThat(columns.getValue("avatar_url")["character_maximum_length"]).isEqualTo(2048)
        assertThat(columns.getValue("base_currency")["data_type"]).isEqualTo("character")
        assertThat(columns.getValue("base_currency")["character_maximum_length"]).isEqualTo(3)
        assertThat(columns.getValue("base_currency")["is_nullable"]).isEqualTo("NO")
        assertThat(columns.getValue("first_seen_at")["data_type"]).isEqualTo("timestamp with time zone")
        assertThat(columns.getValue("version")["data_type"]).isEqualTo("bigint")
    }

    @Test
    fun `the users constraints exist and there is no email index`() {
        val indexes =
            jdbcTemplate.queryForList("SELECT indexdef FROM pg_indexes WHERE tablename = 'users'", String::class.java)

        assertThat(constraintsOf("users")).contains(
            "pk_users",
            "uq_users_auth0_subject",
            "ck_users_auth0_subject_not_blank",
            "ck_users_base_currency",
        )
        assertThat(indexes).noneMatch { it?.contains("(email)") == true }
    }

    @Test
    fun `a blank subject is refused by the database`() {
        assertThatThrownBy { jdbcTemplate.update("INSERT INTO users (auth0_subject) VALUES ('   ')") }
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    @Test
    fun `a new user's base currency defaults to USD and only USD or CAD are allowed`() {
        jdbcTemplate.update("INSERT INTO users (auth0_subject) VALUES ('auth0|default')")
        jdbcTemplate.update("INSERT INTO users (auth0_subject, base_currency) VALUES ('auth0|cad', 'CAD')")

        assertThat(
            jdbcTemplate.queryForObject(
                "SELECT base_currency FROM users WHERE auth0_subject = 'auth0|default'",
                String::class.java,
            ),
        ).isEqualTo("USD")
        assertThatThrownBy {
            jdbcTemplate.update("INSERT INTO users (auth0_subject, base_currency) VALUES ('auth0|eur', 'EUR')")
        }.isInstanceOf(DataIntegrityViolationException::class.java)
    }

    // ----------------------------------------------------------------------------- jobs and runs

    @Test
    fun `jobs holds the heartbeat seed row`() {
        val rows =
            jdbcTemplate.queryForList(
                "SELECT id, name, display_name, stale_after::text AS stale_after, " +
                    "max_duration::text AS max_duration FROM jobs WHERE name = 'heartbeat'",
            )

        assertThat(rows).hasSize(1)
        assertThat(rows.single())
            .containsEntry("id", HEARTBEAT_ID)
            .containsEntry("name", "heartbeat")
            .containsEntry("display_name", "Heartbeat")
            .containsEntry("stale_after", "48:00:00")
            .containsEntry("max_duration", "01:00:00")
    }

    @Test
    fun `job_runs has the data-model columns, constraints and indexes`() {
        assertThat(columnsOf("job_runs").keys).containsExactlyInAnyOrder(
            "id",
            "job_name",
            "status",
            "started_at",
            "finished_at",
            "records_fetched",
            "records_rejected",
            "records_written",
            "failure_reason",
            "worker_version",
            // Added by V5 (002).
            "rule_set_version",
            // Added by V8 (003).
            "outcome_detail",
            "provider_calls",
        )
        assertThat(columnsOf("job_runs").getValue("failure_reason")["character_maximum_length"]).isEqualTo(500)
        assertThat(constraintsOf("jobs")).contains(
            "pk_jobs",
            "uq_jobs_name",
            "ck_jobs_name_slug",
            "ck_jobs_stale_after_positive",
            "ck_jobs_max_duration_positive",
        )
        assertThat(constraintsOf("job_runs")).contains(
            "pk_job_runs",
            "fk_job_runs_job",
            "ck_job_runs_status",
            "ck_job_runs_finished_iff_not_running",
            "ck_job_runs_finished_after_start",
            "ck_job_runs_reason_iff_failed",
        )
        assertThat(
            jdbcTemplate.queryForList(
                "SELECT indexname FROM pg_indexes WHERE tablename = 'job_runs'",
                String::class.java,
            ),
        ).contains("ix_job_runs_job_started", "ix_job_runs_job_succeeded")
    }

    @Test
    fun `a valid run is accepted`() {
        assertThat(insertRun("heartbeat", "SUCCEEDED", finished = true, reason = null)).isEqualTo(1)
        assertThat(insertRun("heartbeat", "RUNNING", finished = false, reason = null)).isEqualTo(1)
        assertThat(insertRun("heartbeat", "FAILED", finished = true, reason = "Stopped by the platform")).isEqualTo(1)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "unknown job",
            "running with finished_at",
            "failed without reason",
            "succeeded without finished_at",
            "succeeded with reason",
            "unknown status",
            "negative count",
            "finished before started",
        ],
    )
    fun `a bad run is refused by the database`(case: String) {
        assertThatThrownBy { insertBadRun(case) }
            .describedAs(case)
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    private fun insertBadRun(case: String): Int =
        when (case) {
            "unknown job" -> {
                insertRun("prices", "SUCCEEDED", finished = true, reason = null)
            }

            "running with finished_at" -> {
                insertRun("heartbeat", "RUNNING", finished = true, reason = null)
            }

            "failed without reason" -> {
                insertRun("heartbeat", "FAILED", finished = true, reason = null)
            }

            "succeeded without finished_at" -> {
                insertRun("heartbeat", "SUCCEEDED", finished = false, reason = null)
            }

            "succeeded with reason" -> {
                insertRun("heartbeat", "SUCCEEDED", finished = true, reason = "x")
            }

            "unknown status" -> {
                insertRun("heartbeat", "TIMED_OUT", finished = false, reason = null)
            }

            "negative count" -> {
                insertRun("heartbeat", "SUCCEEDED", finished = true, reason = null, fetched = -1)
            }

            else -> {
                jdbcTemplate.update(
                    "INSERT INTO job_runs (id, job_name, status, started_at, finished_at, worker_version) " +
                        "VALUES (?, 'heartbeat', 'SUCCEEDED', now(), now() - interval '1 minute', 'dev')",
                    UUID.randomUUID(),
                )
            }
        }

    private fun insertRun(
        job: String,
        status: String,
        finished: Boolean,
        reason: String?,
        fetched: Int = 0,
    ): Int =
        jdbcTemplate.update(
            "INSERT INTO job_runs (id, job_name, status, started_at, finished_at, records_fetched, " +
                "failure_reason, worker_version) " +
                "VALUES (?, ?, ?, now(), ${if (finished) "now()" else "NULL"}, ?, ?, 'dev')",
            UUID.randomUUID(),
            job,
            status,
            fetched,
            reason,
        )

    private fun columnsOf(table: String): Map<String, Map<String, Any?>> =
        jdbcTemplate
            .queryForList(
                "SELECT column_name, data_type, is_nullable, character_maximum_length " +
                    "FROM information_schema.columns WHERE table_name = ?",
                table,
            ).associateBy { it["column_name"] as String }

    private fun constraintsOf(table: String): List<String?> =
        jdbcTemplate.queryForList(
            "SELECT conname FROM pg_constraint WHERE conrelid = ?::regclass",
            String::class.java,
            table,
        )

    private companion object {
        val HEARTBEAT_ID: UUID = UUID.fromString("3f6c1a9e-2b47-4d8a-9e15-7c0b2d4f6a18")
    }
}
