package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import com.valyalkin.hlinvest.support.JobRunFixtures
import com.valyalkin.hlinvest.support.JobRunFixtures.Companion.HEARTBEAT_ID
import com.valyalkin.hlinvest.support.JobRunFixtures.Companion.HEARTBEAT_INDEX
import com.valyalkin.hlinvest.support.JobRunFixtures.Companion.UNIVERSE_REFRESH_ID
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import java.time.Duration
import java.time.Instant

/** FR-027 / contracts/openapi.yaml `/api/v1/jobs` and `/api/v1/jobs/{jobId}/runs`. */
class JobControllerIT : AbstractIntegrationTest() {
    private val fixtures by lazy { JobRunFixtures(jdbcTemplate) }
    private val now: Instant get() = Instant.now()

    @Test
    fun `with no runs the heartbeat is listed with null runs and not stale`() {
        getJson(alice, "/api/v1/jobs")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items.length()")
            .isEqualTo(3)
            .jsonPath("$.items[$HEARTBEAT_INDEX].id")
            .isEqualTo(HEARTBEAT_ID)
            .jsonPath("$.items[$HEARTBEAT_INDEX].name")
            .isEqualTo("heartbeat")
            .jsonPath("$.items[$HEARTBEAT_INDEX].displayName")
            .isEqualTo("Heartbeat")
            .jsonPath("$.items[$HEARTBEAT_INDEX].staleAfter")
            .isEqualTo("PT48H")
            .jsonPath("$.items[$HEARTBEAT_INDEX].stale")
            .isEqualTo(false)
            .jsonPath("$.items[$HEARTBEAT_INDEX].latestRun")
            .isEmpty()
            .jsonPath("$.items[$HEARTBEAT_INDEX].lastSuccessfulRun")
            .isEmpty()
            .jsonPath("$.page.number")
            .isEqualTo(0)
            .jsonPath("$.page.size")
            .isEqualTo(20)
            .jsonPath("$.page.totalElements")
            .isEqualTo(3)
            .jsonPath("$.page.totalPages")
            .isEqualTo(1)
    }

    @Test
    fun `the latest run is the newest and the last success is kept after a failure`() {
        val success = fixtures.insert("SUCCEEDED", now.minus(Duration.ofHours(25)))
        val failure = fixtures.insert("FAILED", now.minus(Duration.ofHours(1)), reason = "Stopped by the platform")

        getJson(alice, "/api/v1/jobs")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[$HEARTBEAT_INDEX].latestRun.id")
            .isEqualTo(failure.toString())
            .jsonPath("$.items[$HEARTBEAT_INDEX].latestRun.status")
            .isEqualTo("FAILED")
            .jsonPath("$.items[$HEARTBEAT_INDEX].latestRun.failureReason")
            .isEqualTo("Stopped by the platform")
            .jsonPath("$.items[$HEARTBEAT_INDEX].lastSuccessfulRun.id")
            .isEqualTo(success.toString())
            .jsonPath("$.items[$HEARTBEAT_INDEX].lastSuccessfulRun.durationMs")
            .isEqualTo(812)
            .jsonPath("$.items[$HEARTBEAT_INDEX].lastSuccessfulRun.counts.written")
            .isEqualTo(0)
            .jsonPath("$.items[$HEARTBEAT_INDEX].lastSuccessfulRun.workerVersion")
            .isEqualTo("12-a1b2c3d")
            .jsonPath("$.items[$HEARTBEAT_INDEX].stale")
            .isEqualTo(false)
    }

    @Test
    fun `the 002 data jobs are listed and a run shows its rule set version`() {
        fixtures.insert("SUCCEEDED", now.minus(Duration.ofHours(1)))
        val run =
            fixtures.insert(
                "SUCCEEDED",
                now.minus(Duration.ofHours(2)),
                job = "universe-refresh",
                ruleSetVersion = "universe-rules@1.0.0",
            )

        getJson(alice, "/api/v1/jobs")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[*].name")
            .isEqualTo(listOf("fundamentals-refresh", "heartbeat", "universe-refresh"))
            .jsonPath("$.items[0].displayName")
            .isEqualTo("Fundamentals refresh")
            .jsonPath("$.items[0].staleAfter")
            .isEqualTo("PT336H")
            .jsonPath("$.items[0].latestRun")
            .isEmpty()
            .jsonPath("$.items[$HEARTBEAT_INDEX].latestRun.ruleSetVersion")
            .isEmpty()
            .jsonPath("$.items[2].id")
            .isEqualTo(UNIVERSE_REFRESH_ID)
            .jsonPath("$.items[2].latestRun.id")
            .isEqualTo(run.toString())
            .jsonPath("$.items[2].latestRun.ruleSetVersion")
            .isEqualTo("universe-rules@1.0.0")
    }

    @Test
    fun `a stuck run is TIMED_OUT and an old success is stale`() {
        fixtures.insert("SUCCEEDED", now.minus(Duration.ofDays(3)))
        fixtures.insert("RUNNING", now.minus(Duration.ofHours(2)), took = null)
        // V2 registered the job moments ago; a job younger than staleAfter is never stale.
        val registeredAt =
            jdbcTemplate.queryForObject(
                "SELECT registered_at FROM jobs WHERE name = 'heartbeat'",
                java.sql.Timestamp::class.java,
            )
        jdbcTemplate.update("UPDATE jobs SET registered_at = now() - interval '30 days' WHERE name = 'heartbeat'")

        try {
            assertStuckAndStale()
        } finally {
            jdbcTemplate.update("UPDATE jobs SET registered_at = ? WHERE name = 'heartbeat'", registeredAt)
        }
    }

    private fun assertStuckAndStale() {
        getJson(alice, "/api/v1/jobs")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[$HEARTBEAT_INDEX].latestRun.status")
            .isEqualTo("TIMED_OUT")
            .jsonPath("$.items[$HEARTBEAT_INDEX].latestRun.failureReason")
            .isEqualTo("Timed out")
            .jsonPath("$.items[$HEARTBEAT_INDEX].latestRun.finishedAt")
            .isEmpty()
            .jsonPath("$.items[$HEARTBEAT_INDEX].latestRun.durationMs")
            .isEmpty()
            .jsonPath("$.items[$HEARTBEAT_INDEX].stale")
            .isEqualTo(true)
    }

    @Test
    fun `a page size above 50 is a 400 naming size`() {
        getJson(alice, "/api/v1/jobs?size=51")
            .expectStatus()
            .isBadRequest()
            .expectHeader()
            .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
            .expectBody()
            .jsonPath("$.type")
            .isEqualTo("urn:problem:hl-invest:bad-request")
            .jsonPath("$.errors[0].pointer")
            .isEqualTo("#/size")
    }

    @Test
    fun `runs are newest first, 20 per page by default`() {
        val start = now.minus(Duration.ofDays(30))
        repeat(25) { i -> fixtures.insert("SUCCEEDED", start.plus(Duration.ofHours(i.toLong()))) }

        var startedAts = emptyList<String>()
        getJson(alice, "/api/v1/jobs/$HEARTBEAT_ID/runs")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items.length()")
            .isEqualTo(20)
            .jsonPath("$.items[*].startedAt")
            .value<List<String>> { startedAts = it }
            .jsonPath("$.page.totalElements")
            .isEqualTo(25)
            .jsonPath("$.page.totalPages")
            .isEqualTo(2)

        assertThat(startedAts.map(Instant::parse)).isSortedAccordingTo(Comparator.reverseOrder())
        getJson(alice, "/api/v1/jobs/$HEARTBEAT_ID/runs?page=1")
            .expectBody()
            .jsonPath("$.items.length()")
            .isEqualTo(5)
    }

    @Test
    fun `a runs page size above 20 is a 400 naming size`() {
        getJson(alice, "/api/v1/jobs/$HEARTBEAT_ID/runs?size=21")
            .expectStatus()
            .isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].pointer")
            .isEqualTo("#/size")
    }

    @Test
    fun `an unknown job id is a 404 with the job id`() {
        val unknown = "0b9d4e2f-6a71-4c3e-8f50-2d1e9c7b4a36"
        getJson(alice, "/api/v1/jobs/$unknown/runs")
            .expectStatus()
            .isNotFound()
            .expectBody()
            .jsonPath("$.type")
            .isEqualTo("urn:problem:hl-invest:not-found")
            .jsonPath("$.details.resource")
            .isEqualTo("job")
            .jsonPath("$.details.jobId")
            .isEqualTo(unknown)
    }

    @Test
    fun `a job name instead of an id is a 400 naming jobId`() {
        getJson(alice, "/api/v1/jobs/heartbeat/runs")
            .expectStatus()
            .isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].pointer")
            .isEqualTo("#/jobId")
    }
}
