package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import com.valyalkin.hlinvest.support.FundamentalsFixtures
import com.valyalkin.hlinvest.support.FundamentalsFixtures.Companion.AAPL_FY2023
import com.valyalkin.hlinvest.support.FundamentalsFixtures.Companion.AAPL_FY2023_AMENDED
import com.valyalkin.hlinvest.support.FundamentalsFixtures.Companion.AAPL_FY2024
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import java.time.LocalDate
import java.time.ZoneOffset

/** 002 US2, `GET /api/v1/companies/{companyId}/facts` (FR-008..FR-013, SC-004, SC-005). */
class FactControllerIT : AbstractIntegrationTest() {
    private val fixtures by lazy { FundamentalsFixtures(jdbcTemplate) }

    @BeforeEach
    fun seed() {
        fixtures.seed()
    }

    private fun facts(
        query: String = "",
        company: Any = fixtures.apple,
    ): Map<String, Any?> {
        var body: Map<String, Any?> = emptyMap()
        getJson(alice, "/api/v1/companies/$company/facts$query")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$")
            .value<Map<String, Any?>> { body = it }
        return body
    }

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.list(key: String): List<Map<String, Any?>> = this[key] as List<Map<String, Any?>>

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.map(key: String): Map<String, Any?> = this[key] as Map<String, Any?>

    /** The cell of [key] in the column of fiscal year [year]. */
    private fun Map<String, Any?>.cell(
        key: String,
        year: Int,
    ): Map<String, Any?> {
        val index = list("periods").indexOfFirst { it["fiscalYear"] == year && it["kind"] == "ANNUAL" }
        val row = list("rows").first { it["factKey"] == key }
        return row.list("cells").first { it["periodIndex"] == index }
    }

    @Test
    fun `every value carries its source, concept, filing, filed date and change kind`() {
        val table = facts()

        assertThat(table["currentView"]).isEqualTo(true)
        assertThat(table["asOf"]).isEqualTo(LocalDate.now(ZoneOffset.UTC).toString())
        assertThat(table["factRulesVersion"]).isEqualTo("fact-rules@1.0.1")
        assertThat(table.list("periods").map { it["fiscalYear"] }).containsExactly(2024, 2023, 2022)
        val revenue = table.cell("revenue", 2024)
        assertThat(revenue["status"]).isEqualTo("VALUE")
        val current = revenue.map("current")
        assertThat(current["value"]).isEqualTo("391035000000")
        assertThat(current["unit"]).isEqualTo("USD")
        assertThat(current["currency"]).isEqualTo("USD")
        assertThat(current["concept"]).isEqualTo("us-gaap:Revenues")
        assertThat(current["fallback"]).isEqualTo(false)
        assertThat(current["source"]).isEqualTo("EDGAR")
        assertThat(current["changeKind"]).isEqualTo("ORIGINAL")
        assertThat(current.map("filing")).isEqualTo(
            mapOf(
                "accessionNumber" to AAPL_FY2024,
                "form" to "10-K",
                "filedOn" to "2024-11-01",
                "url" to "https://www.sec.gov/Archives/edgar/data/320193/000032019324000123/",
            ),
        )
        val everyValue =
            table.list("rows").flatMap { it.list("cells") }.flatMap { cell ->
                listOfNotNull(cell["current"] as Map<*, *>?) + (cell["history"] as List<*>).map { it as Map<*, *> }
            }
        assertThat(everyValue).isNotEmpty.allSatisfy { assertThat(it["source"]).isEqualTo("EDGAR") }
    }

    @Test
    fun `shares have no currency and a derived value names its inputs`() {
        val table = facts()

        val shares = table.cell("diluted_shares", 2024).map("current")
        assertThat(shares["unit"]).isEqualTo("shares")
        assertThat(shares["currency"]).isNull()
        val debt = table.cell("long_term_debt", 2024).map("current")
        assertThat(debt["concept"]).isEqualTo("derived:long_term_debt")
        assertThat(debt["derivedFrom"]).isEqualTo(listOf("us-gaap:LongTermDebt", "us-gaap:LongTermDebtCurrent"))
        assertThat(table.cell("revenue", 2024).map("current")["derivedFrom"]).isNull()
    }

    @Test
    fun `a fallback value is marked`() {
        val current = facts(company = fixtures.berkshire).cell("operating_income", 2024).map("current")

        assertThat(current["fallback"]).isEqualTo(true)
        assertThat(current["concept"]).isEqualTo("us-gaap:IncomeLossFromContinuingOperationsBeforeIncomeTaxes")
    }

    @Test
    fun `gaps carry their reason and never a zero value`() {
        val table = facts(company = fixtures.jpmorgan)

        val operating = table.cell("operating_income", 2024)
        assertThat(operating["status"]).isEqualTo("GAP")
        assertThat(operating["current"]).isNull()
        assertThat(operating.map("gap")["reason"]).isEqualTo("NO_MAPPED_LINE")
        assertThat(table.cell("net_interest_income", 2024).map("gap")["reason"]).isEqualTo("NOT_REPORTED")
        val failed = facts(company = fixtures.renamed).cell("cash", 2023).map("gap")
        assertThat(failed["reason"]).isEqualTo("FAILED_CHECK")
        assertThat(failed["checkName"]).isEqualTo("MAGNITUDE")
        assertThat(failed["rawValue"]).isEqualTo("-5.000000")
        assertThat(failed.map("filing")["form"]).isEqualTo("10-K")
    }

    @Test
    fun `a restatement keeps the original as history`() {
        val revenue = facts().cell("revenue", 2023)

        assertThat(revenue.map("current")["value"]).isEqualTo("383933000000")
        assertThat(revenue.map("current")["changeKind"]).isEqualTo("RESTATEMENT")
        assertThat(revenue["restated"]).isEqualTo(true)
        assertThat(revenue["splitAdjusted"]).isEqualTo(false)
        assertThat(revenue.list("history").map { it["value"] to it.map("filing")["accessionNumber"] })
            .containsExactly("383285000000" to AAPL_FY2023)
    }

    @Test
    fun `an excluded version is never a value, so the filing before it stands`() {
        jdbcTemplate.update(
            "INSERT INTO fact_exclusions (fact_id, reason, detail, rules_version, decided_at) " +
                "SELECT id, 'SCALE', 'x 1,000 the other years', 'fact-rules@1.5.0', now() " +
                "FROM financial_facts WHERE company_id = ? AND fact_key = 'revenue' AND accession_number = ?",
            fixtures.apple,
            AAPL_FY2023_AMENDED,
        )

        val revenue = facts().cell("revenue", 2023)

        assertThat(revenue.map("current")["value"]).isEqualTo("383285000000")
        assertThat(revenue.map("current").map("filing")["accessionNumber"]).isEqualTo(AAPL_FY2023)
        assertThat(revenue["restated"]).isEqualTo(false)
        assertThat(revenue.list("history")).isEmpty()
    }

    @Test
    fun `before the restating filing the original value is shown, without gaps`() {
        val past = facts("?asOf=2024-01-31")

        assertThat(past["currentView"]).isEqualTo(false)
        assertThat(past["asOf"]).isEqualTo("2024-01-31")
        assertThat(past.list("periods").map { it["fiscalYear"] }).containsExactly(2023, 2022)
        val revenue = past.cell("revenue", 2023)
        assertThat(revenue.map("current")["value"]).isEqualTo("383285000000")
        assertThat(revenue["restated"]).isEqualTo(false)
        assertThat(revenue.list("history")).isEmpty()
        assertThat(past.list("rows").flatMap { it.list("cells") }.map { it["status"] }).doesNotContain("GAP")

        val after = facts("?asOf=2024-02-01").cell("revenue", 2023)
        assertThat(after.map("current").map("filing")["accessionNumber"]).isEqualTo(AAPL_FY2023_AMENDED)
    }

    @Test
    fun `a split-adjusted share count is a split, not a restatement`() {
        val shares = facts().cell("diluted_shares", 2022)

        assertThat(shares["splitAdjusted"]).isEqualTo(true)
        assertThat(shares["restated"]).isEqualTo(false)
        assertThat(shares.map("current")["changeKind"]).isEqualTo("SPLIT")
        assertThat(shares.list("history").map { it["value"] }).containsExactly("15408095000")
    }

    @Test
    fun `a share count filed before a split gets its value on today's basis, as filed unchanged`() {
        fixtures.seedShareBasis()
        val table = facts(company = fixtures.nvidia)

        val fy2024 = table.cell("diluted_shares", 2024).map("current")
        assertThat(fy2024["value"]).isEqualTo("2494000000")
        assertThat(fy2024["adjustedValue"]).isEqualTo("24940000000")
        assertThat(fy2024.list("splitsApplied")).containsExactly(
            mapOf(
                "effectiveDate" to "2024-06-10",
                "ratio" to "10:1",
            ),
        )
        // Filed after the split: already on the new basis.
        val fy2025 = table.cell("diluted_shares", 2025).map("current")
        assertThat(fy2025["adjustedValue"]).isNull()
        assertThat(fy2025.list("splitsApplied")).isEmpty()
        // Money is never split-adjusted.
        val revenue = table.cell("revenue", 2023).map("current")
        assertThat(revenue["adjustedValue"]).isNull()
        assertThat(revenue.list("splitsApplied")).isEmpty()
    }

    @Test
    fun `as known on a date before the split the old basis returns`() {
        fixtures.seedShareBasis()
        val fy2024 = facts("?asOf=2024-01-01", company = fixtures.nvidia).cell("diluted_shares", 2023).map("current")

        assertThat(fy2024["value"]).isEqualTo("2507000000")
        assertThat(fy2024["adjustedValue"]).isNull()
        assertThat(fy2024.list("splitsApplied")).isEmpty()
    }

    @Test
    fun `a class A basis ignores the B class split, and the basis is named`() {
        fixtures.seedShareBasis()
        val shares = facts(company = fixtures.berkshire).cell("diluted_shares", 2009).map("current")

        assertThat(shares["value"]).isEqualTo("1552558")
        assertThat(shares["adjustedValue"]).isNull()
        assertThat(shares.list("splitsApplied")).isEmpty()
        assertThat(shares["shareClassBasis"]).isEqualTo("Class A equivalents")
    }

    @Test
    fun `a transition period is its own column`() {
        val periods = facts(company = fixtures.renamed).list("periods")

        assertThat(periods.map { it["kind"] to it["periodEnd"] }).containsExactly(
            "TRANSITION" to "2024-03-31",
            "ANNUAL" to "2023-12-31",
            "ANNUAL" to "2021-12-31",
        )
    }

    @Test
    fun `asOf in the future is a 422 problem`() {
        val tomorrow = LocalDate.now(ZoneOffset.UTC).plusDays(1)
        getJson(alice, "/api/v1/companies/${fixtures.apple}/facts?asOf=$tomorrow")
            .expectStatus()
            .isEqualTo(422)
            .expectHeader()
            .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
            .expectBody()
            .jsonPath("$.details.reason")
            .isEqualTo("as-of-in-future")
            .jsonPath("$.errors[0].pointer")
            .isEqualTo("#/asOf")
    }

    @Test
    fun `an unknown company is a 404 problem`() {
        getJson(alice, "/api/v1/companies/6b1f0c52-7d0e-4f4a-9c55-2f2a8a1d3e10/facts")
            .expectStatus()
            .isNotFound()
            .expectBody()
            .jsonPath("$.details.reason")
            .isEqualTo("company-not-found")
    }

    @Test
    fun `a malformed id or date is a 400 problem`() {
        getJson(alice, "/api/v1/companies/not-a-uuid/facts")
            .expectStatus()
            .isBadRequest()
            .expectHeader()
            .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
        getJson(alice, "/api/v1/companies/${fixtures.apple}/facts?asOf=yesterday")
            .expectStatus()
            .isBadRequest()
    }

    @Test
    fun `without a token it is a 401 problem`() {
        client
            .get()
            .uri("/api/v1/companies/${fixtures.apple}/facts")
            .exchange()
            .expectStatus()
            .isUnauthorized()
    }
}
