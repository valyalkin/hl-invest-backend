package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import com.valyalkin.hlinvest.support.FundamentalsFixtures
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
}
