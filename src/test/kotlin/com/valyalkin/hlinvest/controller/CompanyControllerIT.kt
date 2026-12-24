package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import com.valyalkin.hlinvest.support.FundamentalsFixtures
import com.valyalkin.hlinvest.support.MarketFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.http.MediaType
import java.util.UUID

/** 002 US1, contracts/openapi.yaml `GET /api/v1/companies` (FR-001..FR-006, FR-028). */
class CompanyControllerIT : AbstractIntegrationTest() {
    private val fixtures by lazy { FundamentalsFixtures(jdbcTemplate) }
    private val market by lazy { MarketFixtures(jdbcTemplate) }

    @BeforeEach
    fun seed() {
        fixtures.seed()
    }

    private fun names(uri: String): List<String> {
        var names = emptyList<String>()
        getJson(alice, uri)
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[*].name")
            .value<List<String>> { names = it }
        return names
    }

    @Test
    fun `defaults to active companies by name, 50 per page`() {
        getJson(alice, "/api/v1/companies")
            .expectStatus()
            .isOk()
            .expectHeader()
            .contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
            .expectBody()
            .jsonPath("$.items[*].name")
            .isEqualTo(
                listOf("Apple Inc.", "Berkshire Hathaway Inc.", "JPMorgan Chase & Co.", "Meta Platforms, Inc."),
            ).jsonPath("$.page.number")
            .isEqualTo(0)
            .jsonPath("$.page.size")
            .isEqualTo(50)
            .jsonPath("$.page.totalElements")
            .isEqualTo(4)
            .jsonPath("$.page.totalPages")
            .isEqualTo(1)
    }

    @Test
    fun `a company carries its single primary listing, classification and float as a decimal string`() {
        getJson(alice, "/api/v1/companies?q=apple")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items.length()")
            .isEqualTo(1)
            .jsonPath("$.items[0].id")
            .isEqualTo(fixtures.apple.toString())
            .jsonPath("$.items[0].cik")
            .isEqualTo(320193)
            .jsonPath("$.items[0].listings")
            .isEqualTo(listOf(mapOf("exchange" to "XNAS", "ticker" to "AAPL")))
            .jsonPath("$.items[0].sector")
            .isEqualTo("Industry")
            .jsonPath("$.items[0].scorecardModel")
            .isEqualTo("GENERAL")
            .jsonPath("$.items[0].cyclical")
            .isEqualTo(false)
            .jsonPath("$.items[0].publicFloat.amount")
            .isEqualTo("2628553000000.00")
            .jsonPath("$.items[0].publicFloat.currency")
            .isEqualTo("USD")
            .jsonPath("$.items[0].publicFloatAsOf")
            .isEqualTo("2024-06-28")
            .jsonPath("$.items[0].publicFloatSource")
            .isEqualTo("EDGAR")
            .jsonPath("$.items[0].sizeUnknown")
            .isEqualTo(false)
            .jsonPath("$.items[0].sizeBuffer")
            .isEqualTo(false)
            .jsonPath("$.items[0].yearsAvailable")
            .isEqualTo(3)
            .jsonPath("$.items[0].status")
            .isEqualTo("ACTIVE")
            .jsonPath("$.items[0].inactiveReason")
            .isEmpty()
            .jsonPath("$.items[0].inactiveSince")
            .isEmpty()
    }

    @ParameterizedTest
    @CsvSource(
        "zzz,",
        "50%,", // LIKE wildcards are matched literally
        "apple,Apple Inc.",
        "HATHAWAY,Berkshire Hathaway Inc.",
        "jpm,JPMorgan Chase & Co.",
        "brk-b,Berkshire Hathaway Inc.",
        "fb,'Meta Platforms, Inc.'", // a former ticker
    )
    fun `q matches part of the name, a current ticker or a former ticker`(
        q: String,
        expected: String?,
    ) {
        assertThat(names("/api/v1/companies?q=$q")).isEqualTo(listOfNotNull(expected))
    }

    @Test
    fun `filters by exchange, scorecard type, cyclical and status`() {
        assertThat(names("/api/v1/companies?exchange=XNAS"))
            .containsExactly("Apple Inc.", "Meta Platforms, Inc.")
        assertThat(names("/api/v1/companies?scorecardModel=BANK")).containsExactly("JPMorgan Chase & Co.")
        assertThat(names("/api/v1/companies?cyclical=true")).containsExactly("Meta Platforms, Inc.")
        getJson(alice, "/api/v1/companies?status=INACTIVE")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[*].name")
            .isEqualTo(listOf("Gone Corp."))
            .jsonPath("$.items[0].inactiveReason")
            .isEqualTo("NOT_LISTED")
            .jsonPath("$.items[0].inactiveSince")
            .isEqualTo("2026-12-08")
            .jsonPath("$.items[0].listings")
            .isEqualTo(listOf(mapOf("exchange" to "XNYS", "ticker" to "GONE")))
    }

    @Test
    fun `sorts by public float, unknown floats last`() {
        assertThat(names("/api/v1/companies?sort=publicFloat,desc")).containsExactly(
            "Apple Inc.",
            "JPMorgan Chase & Co.",
            "Meta Platforms, Inc.",
            "Berkshire Hathaway Inc.",
        )
        assertThat(names("/api/v1/companies?sort=publicFloat,asc")).containsExactly(
            "Meta Platforms, Inc.",
            "JPMorgan Chase & Co.",
            "Apple Inc.",
            "Berkshire Hathaway Inc.",
        )
        assertThat(names("/api/v1/companies?sort=name,desc")).first().isEqualTo("Meta Platforms, Inc.")
    }

    @Test
    fun `size buffer, size unknown and years available`() {
        getJson(alice, "/api/v1/companies?q=meta")
            .expectBody()
            .jsonPath("$.items[0].sizeBuffer")
            .isEqualTo(true)
            .jsonPath("$.items[0].listings")
            .isEqualTo(listOf(mapOf("exchange" to "XNAS", "ticker" to "META")))
            // FY2021 and FY2023: a count, not the 3-year span; the transition period is not a year.
            .jsonPath("$.items[0].yearsAvailable")
            .isEqualTo(2)
        getJson(alice, "/api/v1/companies?q=berkshire")
            .expectBody()
            .jsonPath("$.items[0].sizeUnknown")
            .isEqualTo(true)
            .jsonPath("$.items[0].sizeBuffer")
            .isEqualTo(false)
            .jsonPath("$.items[0].publicFloat")
            .isEmpty()
            .jsonPath("$.items[0].publicFloatSource")
            .isEmpty()
    }

    @Test
    fun `size measure, kept below the size or liquidity threshold, and since when (003)`() {
        val small = market.company(1000001, "Smallcap Corp")
        jdbcTemplate.update("UPDATE companies SET size_below_since = '2026-05-04' WHERE id = ?", small)
        val quiet = market.company(1000002, "Quietly Traded Inc")
        jdbcTemplate.update(
            "UPDATE companies SET liquidity_below_since = '2026-11-02', size_below_since = '2026-10-05' WHERE id = ?",
            quiet,
        )
        getJson(alice, "/api/v1/companies?q=smallcap")
            .expectBody()
            .jsonPath("$.items[0].sizeMeasure")
            .isEqualTo("MARKET_CAP")
            .jsonPath("$.items[0].sizeBuffer")
            .isEqualTo(true)
            .jsonPath("$.items[0].liquidityBuffer")
            .isEqualTo(false)
            .jsonPath("$.items[0].belowSince")
            .isEqualTo("2026-05-04")
        getJson(alice, "/api/v1/companies?q=quietly")
            .expectBody()
            .jsonPath("$.items[0].liquidityBuffer")
            .isEqualTo(true)
            .jsonPath("$.items[0].belowSince")
            .isEqualTo("2026-10-05")
        // A market-cap company above the retain threshold is not kept, whatever its old float.
        getJson(alice, "/api/v1/companies?q=apple")
            .expectBody()
            .jsonPath("$.items[0].sizeMeasure")
            .isEqualTo("PUBLIC_FLOAT")
            .jsonPath("$.items[0].liquidityBuffer")
            .isEqualTo(false)
            .jsonPath("$.items[0].belowSince")
            .isEmpty()
    }

    @Test
    fun `an inactive company dropped for low trading carries BELOW_LIQUIDITY_THRESHOLD (003)`() {
        val dropped = market.company(1000003, "Thinly Traded Co")
        jdbcTemplate.update(
            "UPDATE companies SET status = 'INACTIVE', inactive_reason = 'BELOW_LIQUIDITY_THRESHOLD', " +
                "inactive_since = '2026-12-14', liquidity_below_since = '2026-09-07' WHERE id = ?",
            dropped,
        )
        getJson(alice, "/api/v1/companies?status=INACTIVE&q=thinly")
            .expectBody()
            .jsonPath("$.items[0].inactiveReason")
            .isEqualTo("BELOW_LIQUIDITY_THRESHOLD")
            .jsonPath("$.items[0].inactiveSince")
            .isEqualTo("2026-12-14")
            .jsonPath("$.items[0].liquidityBuffer")
            .isEqualTo(false)
            .jsonPath("$.items[0].belowSince")
            .isEmpty()
        assertThat(names("/api/v1/companies?q=thinly")).isEmpty()
    }

    @Test
    fun `a company without facts has null years available`() {
        val id = UUID.randomUUID()
        jdbcTemplate.update(
            "INSERT INTO companies (id, cik, name, country, reporting_standard, scorecard_model, cyclical, " +
                "status, first_seen_at, last_evaluated_at, universe_rules_version) VALUES " +
                "(?, 42, 'New Co', 'US', 'US_GAAP', 'GENERAL', false, 'ACTIVE', now(), now(), 'universe-rules@1.0.1')",
            id,
        )

        getJson(alice, "/api/v1/companies?q=new")
            .expectBody()
            .jsonPath("$.items[0].id")
            .isEqualTo(id.toString())
            .jsonPath("$.items[0].yearsAvailable")
            .isEmpty()
            .jsonPath("$.items[0].listings")
            .isEmpty()
    }

    @Test
    fun `paging splits the list`() {
        getJson(alice, "/api/v1/companies?size=3&page=1")
            .expectBody()
            .jsonPath("$.items[*].name")
            .isEqualTo(listOf("Meta Platforms, Inc."))
            .jsonPath("$.page.totalPages")
            .isEqualTo(2)
    }

    @ParameterizedTest
    @CsvSource(
        "size=101,#/size",
        "size=0,#/size",
        "page=-1,#/page",
        "sort=cik%2Casc,#/sort",
        "exchange=XLON,#/exchange",
        "scorecardModel=FINANCIAL,#/scorecardModel",
        "status=GONE,#/status",
    )
    fun `a bad parameter is a 400 naming it`(
        query: String,
        pointer: String,
    ) {
        getJson(alice, "/api/v1/companies?$query")
            .expectStatus()
            .isBadRequest()
            .expectHeader()
            .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
            .expectBody()
            .jsonPath("$.type")
            .isEqualTo("urn:problem:hl-invest:bad-request")
            .jsonPath("$.errors[0].pointer")
            .isEqualTo(pointer)
    }

    @Test
    fun `q longer than 64 characters is a 400 naming q`() {
        getJson(alice, "/api/v1/companies?q=${"a".repeat(65)}")
            .expectStatus()
            .isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].pointer")
            .isEqualTo("#/q")
    }

    @Test
    fun `without a token it is a 401 problem`() {
        client
            .get()
            .uri("/api/v1/companies")
            .exchange()
            .expectStatus()
            .isUnauthorized()
            .expectHeader()
            .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
    }
}
