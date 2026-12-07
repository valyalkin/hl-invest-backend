package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import com.valyalkin.hlinvest.support.JobRunFixtures
import com.valyalkin.hlinvest.support.JobRunFixtures.Companion.HEARTBEAT_ID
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
            .isEqualTo(1)
            .jsonPath("$.items[0].id")
            .isEqualTo(HEARTBEAT_ID)
            .jsonPath("$.items[0].name")
            .isEqualTo("heartbeat")
            .jsonPath("$.items[0].displayName")
            .isEqualTo("Heartbeat")
            .jsonPath("$.items[0].staleAfter")
            .isEqualTo("PT48H")
            .jsonPath("$.items[0].stale")
            .isEqualTo(false)
            .jsonPath("$.items[0].latestRun")
            .isEmpty()
            .jsonPath("$.items[0].lastSuccessfulRun")
            .isEmpty()
            .jsonPath("$.page.number")
            .isEqualTo(0)
            .jsonPath("$.page.size")
            .isEqualTo(20)
            .jsonPath("$.page.totalElements")
            .isEqualTo(1)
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
            .jsonPath("$.items[0].latestRun.id")
            .isEqualTo(failure.toString())
            .jsonPath("$.items[0].latestRun.status")
            .isEqualTo("FAILED")
            .jsonPath("$.items[0].latestRun.failureReason")
            .isEqualTo("Stopped by the platform")
            .jsonPath("$.items[0].lastSuccessfulRun.id")
            .isEqualTo(success.toString())
            .jsonPath("$.items[0].lastSuccessfulRun.durationMs")
            .isEqualTo(812)
            .jsonPath("$.items[0].lastSuccessfulRun.counts.written")
            .isEqualTo(0)
            .jsonPath("$.items[0].lastSuccessfulRun.workerVersion")
            .isEqualTo("12-a1b2c3d")
            .jsonPath("$.items[0].stale")
            .isEqualTo(false)
    }

    @Test
    fun `a stuck run is TIMED_OUT and an old success is stale`() {
        fixtures.insert("SUCCEEDED", now.minus(Duration.ofDays(3)))
        fixtures.insert("RUNNING", now.minus(Duration.ofHours(2)), took = null)
        // V2 registered the job moments ago; a job younger than staleAfter is never stale.
        val registeredAt = jdbcTemplate.queryForObject("SELECT registered_at FROM jobs", java.sql.Timestamp::class.java)
        jdbcTemplate.update("UPDATE jobs SET registered_at = now() - interval '30 days'")

        try {
            assertStuckAndStale()
        } finally {
            jdbcTemplate.update("UPDATE jobs SET registered_at = ?", registeredAt)
        }
    }

    private fun assertStuckAndStale() {
        getJson(alice, "/api/v1/jobs")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[0].latestRun.status")
            .isEqualTo("TIMED_OUT")
            .jsonPath("$.items[0].latestRun.failureReason")
            .isEqualTo("Timed out")
            .jsonPath("$.items[0].latestRun.finishedAt")
            .isEmpty()
            .jsonPath("$.items[0].latestRun.durationMs")
            .isEmpty()
            .jsonPath("$.items[0].stale")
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
