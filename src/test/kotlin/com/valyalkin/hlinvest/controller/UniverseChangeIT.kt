package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import com.valyalkin.hlinvest.support.JobRunFixtures
import com.valyalkin.hlinvest.support.MarketFixtures
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.http.MediaType
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** 003 US2, `GET /api/v1/universe-changes`: the review list of a universe run (FR-014). */
class UniverseChangeIT : AbstractIntegrationTest() {
    private val market by lazy { MarketFixtures(jdbcTemplate) }
    private val runs by lazy { JobRunFixtures(jdbcTemplate) }

    private fun universeRun(
        startedAt: String,
        status: String = "SUCCEEDED",
    ): UUID =
        runs.insert(
            status = status,
            startedAt = Instant.parse(startedAt),
            job = "universe-refresh",
            ruleSetVersion = "universe-rules@2.0.0",
            reason = if (status == "FAILED") "SEC unreachable" else null,
        )

    /** Two succeeded runs and a later failed one; returns (older, latest succeeded). */
    private fun seedRuns(): Pair<UUID, UUID> {
        val older = universeRun("2026-12-07T02:00:00Z")
        val latest = universeRun("2026-12-14T02:00:00Z")
        val failed = universeRun("2026-12-21T02:00:00Z", status = "FAILED")
        val admitted = market.company(1000010, "Newly Admitted Inc")
        val kept = market.company(1000011, "Kept Small Corp")
        market.universeChange(older, 1000010, "Newly Admitted Inc", "ADMITTED", admitted, "SIZE_MARKET_CAP")
        market.universeChange(latest, 1000010, "Newly Admitted Inc", "ADMITTED", admitted, "SIZE_MARKET_CAP")
        market.universeChange(
            latest,
            1742924,
            "The Real Brokerage Inc.",
            "NOT_ADMITTED",
            null,
            rule = "LIQUIDITY",
            measured = "8412345.50",
            threshold = "10000000.00",
        )
        market.universeChange(
            latest,
            1000011,
            "Kept Small Corp",
            "KEPT_BELOW_SIZE",
            kept,
            rule = "SIZE_MARKET_CAP",
            measured = "900000000.00",
            threshold = "1000000000.00",
            belowSince = LocalDate.parse("2026-06-01"),
        )
        market.universeChange(failed, 1000010, "Newly Admitted Inc", "DROPPED", admitted, "SIZE_MARKET_CAP")
        return older to latest
    }

    @Test
    fun `defaults to the latest succeeded universe run, ordered by kind then name`() {
        val (_, latest) = seedRuns()
        getJson(alice, "/api/v1/universe-changes")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.jobRunId")
            .isEqualTo(latest.toString())
            .jsonPath("$.items[*].kind")
            .isEqualTo(listOf("ADMITTED", "KEPT_BELOW_SIZE", "NOT_ADMITTED"))
            .jsonPath("$.items[1].belowSince")
            .isEqualTo("2026-06-01")
            .jsonPath("$.items[1].measuredValue")
            .isEqualTo(mapOf("amount" to "900000000.00", "currency" to "USD"))
            .jsonPath("$.items[2].name")
            .isEqualTo("The Real Brokerage Inc.")
            .jsonPath("$.items[2].cik")
            .isEqualTo(1742924)
            .jsonPath("$.items[2].companyId")
            .isEmpty()
            .jsonPath("$.items[2].rule")
            .isEqualTo("LIQUIDITY")
            .jsonPath("$.items[2].threshold.amount")
            .isEqualTo("10000000.00")
            .jsonPath("$.page.totalElements")
            .isEqualTo(3)
    }

    @Test
    fun `filters by kind, pages, and lists an earlier run by id`() {
        val (older, _) = seedRuns()
        getJson(alice, "/api/v1/universe-changes?kind=NOT_ADMITTED")
            .expectBody()
            .jsonPath("$.items.length()")
            .isEqualTo(1)
            .jsonPath("$.items[0].kind")
            .isEqualTo("NOT_ADMITTED")
        getJson(alice, "/api/v1/universe-changes?size=1&page=1")
            .expectBody()
            .jsonPath("$.items[0].kind")
            .isEqualTo("KEPT_BELOW_SIZE")
            .jsonPath("$.page.totalPages")
            .isEqualTo(3)
        getJson(alice, "/api/v1/universe-changes?jobRunId=$older")
            .expectBody()
            .jsonPath("$.jobRunId")
            .isEqualTo(older.toString())
            .jsonPath("$.items[*].kind")
            .isEqualTo(listOf("ADMITTED"))
    }

    @Test
    fun `before any universe run, and for an unknown run, the page is empty`() {
        getJson(alice, "/api/v1/universe-changes")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.jobRunId")
            .isEmpty()
            .jsonPath("$.items")
            .isEmpty()
            .jsonPath("$.page.totalElements")
            .isEqualTo(0)
        val unknown = UUID.randomUUID()
        getJson(alice, "/api/v1/universe-changes?jobRunId=$unknown")
            .expectBody()
            .jsonPath("$.jobRunId")
            .isEqualTo(unknown.toString())
            .jsonPath("$.items")
            .isEmpty()
    }

    @ParameterizedTest
    @CsvSource(
        "size=101, #/size",
        "size=0, #/size",
        "page=-1, #/page",
        "kind=GONE, #/kind",
        "jobRunId=not-a-uuid, #/jobRunId",
    )
    fun `a bad parameter is a 400 naming it`(
        query: String,
        pointer: String,
    ) {
        getJson(alice, "/api/v1/universe-changes?$query")
            .expectStatus()
            .isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].pointer")
            .isEqualTo(pointer)
    }

    @Test
    fun `without a token it is a 401 problem`() {
        client
            .get()
            .uri("/api/v1/universe-changes")
            .exchange()
            .expectStatus()
            .isUnauthorized()
            .expectHeader()
            .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
    }
}
