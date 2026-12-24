package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import com.valyalkin.hlinvest.support.FundamentalsFixtures
import com.valyalkin.hlinvest.support.MarketFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * 002 US3, `GET /api/v1/coverage` and `GET /api/v1/coverage/companies`. Active fixture companies:
 * Apple, JPMorgan (gaps, stale), Berkshire (size unknown) and Meta (a failed check); Gone Corp. is
 * inactive and never counted.
 */
class CoverageControllerIT : AbstractIntegrationTest() {
    private val fixtures by lazy { FundamentalsFixtures(jdbcTemplate) }

    @Test
    fun `before the first load nothing is reported as data`() {
        getJson(alice, "/api/v1/coverage")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.loaded")
            .isEqualTo(false)
            .jsonPath("$.gapsByFact.length()")
            .isEqualTo(0)
            .jsonPath("$.computedAt")
            .isEmpty()
    }

    @Test
    fun `summary counts over active companies`() {
        fixtures.seed()
        jdbcTemplate.update("UPDATE company_coverage SET min_core_years = 12 WHERE company_id = ?", fixtures.apple)

        getJson(alice, "/api/v1/coverage")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.loaded")
            .isEqualTo(true)
            .jsonPath("$.activeCompanies")
            .isEqualTo(4)
            .jsonPath("$.companiesWithTenYears")
            .isEqualTo(1)
            .jsonPath("$.shortHistoryCompanies")
            .isEqualTo(3)
            .jsonPath("$.staleCompanies")
            .isEqualTo(1)
            .jsonPath("$.sizeUnknownCompanies")
            .isEqualTo(1)
            .jsonPath("$.computedAt")
            .isEqualTo("2026-12-08T04:30:00Z")
    }

    @Test
    fun `gaps by fact skip inactive companies and facts that do not apply`() {
        fixtures.seed()
        // Capex does not apply to banks; Gone Corp. is inactive.
        gap(fixtures.jpmorgan, "capex")
        gap(fixtures.delisted, "cash")
        var gaps: List<Map<String, Any?>> = emptyList()
        getJson(alice, "/api/v1/coverage")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.gapsByFact")
            .value<List<Map<String, Any?>>> { gaps = it }

        assertThat(gaps.map { it["factKey"] })
            .containsExactlyInAnyOrder("cash", "net_interest_income", "operating_income")
        assertThat(gaps.first { it["factKey"] == "cash" })
            .containsEntry("failedCheck", 1)
            .containsEntry("notReported", 0)
            .containsEntry("noMappedLine", 0)
        assertThat(gaps.first { it["factKey"] == "net_interest_income" }).containsEntry("notReported", 1)
    }

    @Test
    fun `each issue lists the right active companies by name`() {
        fixtures.seed()

        assertThat(issue("SHORT_HISTORY"))
            .containsExactly("Apple Inc.", "Berkshire Hathaway Inc.", "JPMorgan Chase & Co.", "Meta Platforms, Inc.")
        assertThat(issue("GAPS")).containsExactly("JPMorgan Chase & Co.", "Meta Platforms, Inc.")
        assertThat(issue("STALE")).containsExactly("JPMorgan Chase & Co.")
        assertThat(issue("SIZE_UNKNOWN")).containsExactly("Berkshire Hathaway Inc.")
    }

    @Test
    fun `a listed company carries what the drill-down shows`() {
        fixtures.seed()
        getJson(alice, "/api/v1/coverage/companies?issue=STALE")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[0].companyId")
            .isEqualTo(fixtures.jpmorgan.toString())
            .jsonPath("$.items[0].primaryListing.ticker")
            .isEqualTo("JPM")
            .jsonPath("$.items[0].scorecardModel")
            .isEqualTo("BANK")
            .jsonPath("$.items[0].minCoreYears")
            .isEqualTo(1)
            .jsonPath("$.items[0].gapCount")
            .isEqualTo(2)
            .jsonPath("$.items[0].lastFiscalYearEnd")
            .isEqualTo("2024-12-31")
            .jsonPath("$.items[0].lastAnnualFiledOn")
            .isEqualTo("2025-02-14")
            .jsonPath("$.items[0].stale")
            .isEqualTo(true)
            .jsonPath("$.page.totalElements")
            .isEqualTo(1)
    }

    @Test
    fun `staleness is decided against today`() {
        fixtures.seed()
        val today = LocalDate.now(ZoneOffset.UTC)
        staleAfter(today)
        assertThat(issue("STALE")).isEmpty()
        staleAfter(today.minusDays(1))
        assertThat(issue("STALE")).containsExactly("JPMorgan Chase & Co.")
    }

    @Test
    fun `lists are paged`() {
        fixtures.seed()
        getJson(alice, "/api/v1/coverage/companies?issue=SHORT_HISTORY&size=2&page=1")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[0].name")
            .isEqualTo("JPMorgan Chase & Co.")
            .jsonPath("$.page.totalElements")
            .isEqualTo(4)
            .jsonPath("$.page.totalPages")
            .isEqualTo(2)
        getJson(alice, "/api/v1/coverage/companies?issue=GAPS&size=101")
            .expectStatus()
            .isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].pointer")
            .isEqualTo("#/size")
    }

    @Test
    fun `a missing or unknown issue is a 400 naming the parameter`() {
        getJson(alice, "/api/v1/coverage/companies")
            .expectStatus()
            .isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].pointer")
            .isEqualTo("#/issue")
        getJson(alice, "/api/v1/coverage/companies?issue=BROKEN")
            .expectStatus()
            .isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].pointer")
            .isEqualTo("#/issue")
    }

    @Test
    fun `without a token it is a 401 problem`() {
        client
            .get()
            .uri("/api/v1/coverage")
            .exchange()
            .expectStatus()
            .isUnauthorized()
    }

    // 003 US5: prices and FX.

    @Test
    fun `the summary counts price coverage over live listings and dates the latest trading day`() {
        seedPrices()

        getJson(alice, "/api/v1/coverage")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.prices.listings")
            .isEqualTo(6)
            .jsonPath("$.prices.withPrices")
            .isEqualTo(4)
            .jsonPath("$.prices.tenYearsOrSinceListing")
            .isEqualTo(4)
            .jsonPath("$.prices.stale")
            .isEqualTo(1)
            .jsonPath("$.prices.withGaps")
            .isEqualTo(1)
            .jsonPath("$.prices.failedBars")
            .isEqualTo(1)
            .jsonPath("$.prices.corrections30d")
            .isEqualTo(1)
            .jsonPath("$.prices.splitMismatches")
            .isEqualTo(1)
            .jsonPath("$.prices.historyLoading")
            .isEqualTo(1)
            .jsonPath("$.prices.latestTradingDay")
            .isEqualTo("2026-12-18")
    }

    @Test
    fun `before any price or rate load the blocks are empty and FX is stale`() {
        getJson(alice, "/api/v1/coverage")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.prices.listings")
            .isEqualTo(0)
            .jsonPath("$.prices.latestTradingDay")
            .isEmpty()
            .jsonPath("$.fx.latestRateDate")
            .isEmpty()
            .jsonPath("$.fx.stale")
            .isEqualTo(true)
    }

    @Test
    fun `FX is stale once the latest ECB rate is more than 5 days old`() {
        val today = LocalDate.now(ZoneOffset.UTC)
        market.fx("USD", today.minusDays(6), "1.18")
        fxStale(expected = true, latest = today.minusDays(6))

        market.fx("USD", today.minusDays(5), "1.18")
        fxStale(expected = false, latest = today.minusDays(5))
    }

    @Test
    fun `each price issue lists the right live listings, linked to their company`() {
        val ids = seedPrices()

        assertThat(listingIssue("STALE")).containsExactly("BETA")
        assertThat(listingIssue("GAPS")).containsExactly("BETA")
        assertThat(listingIssue("FAILED_BARS")).containsExactly("DELT")
        assertThat(listingIssue("CORRECTIONS")).containsExactly("DELT")
        assertThat(listingIssue("SPLIT_MISMATCH")).containsExactly("DELT")
        assertThat(listingIssue("HISTORY_LOADING")).containsExactly("GAMM")
        assertThat(listingIssue("NOT_IN_PRICE_PROVIDER")).containsExactly("EPSI")
        assertThat(listingIssue("SYMBOL_PENDING")).containsExactly("ZETA")

        getJson(alice, "/api/v1/coverage/listings?issue=FAILED_BARS")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[0].companyId")
            .isEqualTo(ids.getValue("DELT").toString())
            .jsonPath("$.items[0].companyName")
            .isEqualTo("Delta Corp")
            .jsonPath("$.items[0].security.exchange")
            .isEqualTo("XNYS")
            .jsonPath("$.items[0].historyStatus")
            .isEqualTo("LOADED")
            .jsonPath("$.items[0].firstBarDate")
            .isEqualTo("2020-03-02")
            .jsonPath("$.items[0].years")
            .isEqualTo("6.8")
            .jsonPath("$.items[0].failedBars")
            .isEqualTo(1)
            .jsonPath("$.items[0].splitMismatch")
            .isEqualTo(true)
        getJson(alice, "/api/v1/coverage/listings?issue=HISTORY_LOADING")
            .expectBody()
            .jsonPath("$.items[0].years")
            .isEmpty()
            .jsonPath("$.items[0].firstBarDate")
            .isEmpty()
    }

    @Test
    fun `listing pages are capped at 100 and a missing or unknown issue is a 400`() {
        seedPrices()
        getJson(alice, "/api/v1/coverage/listings?issue=GAPS&size=101")
            .expectStatus()
            .isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].pointer")
            .isEqualTo("#/size")
        getJson(alice, "/api/v1/coverage/listings")
            .expectStatus()
            .isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].pointer")
            .isEqualTo("#/issue")
        getJson(alice, "/api/v1/coverage/listings?issue=SHORT_HISTORY")
            .expectStatus()
            .isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].pointer")
            .isEqualTo("#/issue")
    }

    @Test
    fun `listing pages carry their metadata`() {
        val ids = seedPrices()
        listOf("ALPH", "ZETA").forEach {
            jdbcTemplate.update("UPDATE price_coverage SET gap_days = 1 WHERE listing_id = ?", listingIds.getValue(it))
        }

        getJson(alice, "/api/v1/coverage/listings?issue=GAPS&size=2&page=1")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[*].security.ticker")
            .isEqualTo(listOf("ZETA"))
            .jsonPath("$.page.totalElements")
            .isEqualTo(3)
            .jsonPath("$.page.totalPages")
            .isEqualTo(2)
        assertThat(ids).hasSize(6)
    }

    private val market by lazy { MarketFixtures(jdbcTemplate) }
    private val listingIds = mutableMapOf<String, java.util.UUID>()

    /**
     * Calendar 2007-01-03 and 7-18 Dec 2026 (latest 18 Dec). One listing per company: ALPH fresh;
     * BETA 5 trading days behind (stale) with gaps; GAMM loading; DELT listed in 2020 with a failed
     * bar, a correction and a split mismatch; EPSI not in the provider; ZETA symbol pending. A
     * delisted listing with every issue is never counted. Returns company ids by ticker.
     */
    private fun seedPrices(): Map<String, java.util.UUID> {
        market.tradingDays(listOf(LocalDate.parse("2007-01-03")) + MarketFixtures.weekdaysFrom(DEC_7).take(10).toList())
        val companies = mutableMapOf<String, java.util.UUID>()
        var cik = 900001

        fun add(
            ticker: String,
            name: String,
            exchange: String = "XNAS",
            loaded: Boolean = true,
        ): java.util.UUID {
            val company = market.company(cik++, name)
            companies[ticker] = company
            return market.listing(company, ticker, exchange, historyLoaded = loaded).also { listingIds[ticker] = it }
        }
        market.coverage(add("ALPH", "Alpha Inc"), DEC_18)
        market.coverage(add("BETA", "Beta Inc"), LocalDate.parse("2026-12-11"), gapDays = 2)
        market.coverage(add("GAMM", "Gamma Inc", loaded = false), null, "LOADING", firstBar = null, years = "0.0")
        market.coverage(
            add("DELT", "Delta Corp", "XNYS"),
            DEC_18,
            firstBar = LocalDate.parse("2020-03-02"),
            years = "6.8",
            failedBars = 1,
            corrections = 1,
            splitMismatch = true,
        )
        market.coverage(add("EPSI", "Epsilon Inc"), null, "NOT_IN_PRICE_PROVIDER", firstBar = null, years = "0.0")
        market.coverage(add("ZETA", "Zeta Inc"), LocalDate.parse("2026-12-17"), symbolPending = true)
        val gone = add("GONE", "Gone Listing Inc")
        market.coverage(gone, LocalDate.parse("2026-01-02"), gapDays = 9, failedBars = 3, splitMismatch = true)
        jdbcTemplate.update("UPDATE listings SET delisted_on = '2026-01-05' WHERE id = ?", gone)
        companies.remove("GONE")
        return companies
    }

    private fun listingIssue(name: String): List<String> {
        var tickers: List<String> = emptyList()
        getJson(alice, "/api/v1/coverage/listings?issue=$name")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[*].security.ticker")
            .value<List<String>> { tickers = it }
        return tickers
    }

    private fun fxStale(
        expected: Boolean,
        latest: LocalDate,
    ) {
        getJson(alice, "/api/v1/coverage")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.fx.latestRateDate")
            .isEqualTo(latest.toString())
            .jsonPath("$.fx.stale")
            .isEqualTo(expected)
    }

    private fun issue(name: String): List<String> {
        var names: List<String> = emptyList()
        getJson(alice, "/api/v1/coverage/companies?issue=$name")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[*].name")
            .value<List<String>> { names = it }
        return names
    }

    private fun staleAfter(day: LocalDate) {
        jdbcTemplate.update(
            "UPDATE company_coverage SET fundamentals_stale_after = ? WHERE company_id = ?",
            day,
            fixtures.jpmorgan,
        )
    }

    private fun gap(
        company: java.util.UUID,
        key: String,
    ) {
        jdbcTemplate.update(
            "INSERT INTO fact_gaps (company_id, fact_key, fiscal_year, reason, rules_version) " +
                "VALUES (?, ?, 2024, 'NOT_REPORTED', 'fact-rules@1.0.0')",
            company,
            key,
        )
    }

    private companion object {
        val DEC_7: LocalDate = LocalDate.parse("2026-12-07")
        val DEC_18: LocalDate = LocalDate.parse("2026-12-18")
    }
}
