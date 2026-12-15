package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * 002 SC-009 at production scale: 1,500 companies with 30 facts x 17 years each (765,000 fact rows),
 * bulk-inserted in SQL. The list (with its per-page `yearsAvailable` aggregate), a search and one
 * company's facts table each answer well under the 2 s page budget: median under 500 ms.
 */
class CompanyPerformanceIT : AbstractIntegrationTest() {
    @Test
    fun `list, search and facts stay fast with 1,500 companies and 765,000 facts`() {
        seed()
        assertThat(count("SELECT count(*) FROM financial_facts")).isEqualTo(COMPANIES * FACTS * YEARS)
        val company = jdbcTemplate.queryForObject("SELECT md5('c42')::uuid", UUID::class.java)

        val timings =
            mapOf(
                "list" to median("/api/v1/companies?size=50"),
                "list by float" to median("/api/v1/companies?size=50&sort=publicFloat,desc&page=10"),
                "search" to median("/api/v1/companies?q=company%2000042"),
                "facts" to median("/api/v1/companies/$company/facts"),
                "facts as of" to median("/api/v1/companies/$company/facts?asOf=2015-06-30"),
            )

        println("SC-009 median response times (ms): $timings")
        assertThat(timings).allSatisfy { _, millis -> assertThat(millis).isLessThan(BUDGET_MS) }
    }

    private fun median(path: String): Long {
        getJson(alice, path).expectStatus().isOk() // warm-up: plans, caches, JIT
        val samples =
            (1..SAMPLES).map {
                val start = System.nanoTime()
                getJson(alice, path).expectStatus().isOk()
                (System.nanoTime() - start) / NANOS_PER_MS
            }
        return samples.sorted()[SAMPLES / 2]
    }

    private fun seed() {
        jdbcTemplate.execute(
            "INSERT INTO companies (id, cik, name, country, reporting_standard, sic_code, sic_description, " +
                "scorecard_model, cyclical, fiscal_year_end, public_float, public_float_as_of, public_float_source, " +
                "status, below_retain_count, first_seen_at, last_evaluated_at, universe_rules_version) " +
                "SELECT md5('c' || i)::uuid, 100000 + i, 'Company ' || lpad(i::text, 5, '0'), 'US', 'US_GAAP', " +
                "3571, 'Industry', 'GENERAL', false, '1231', " +
                "(2000000000 + i::bigint * 1000000)::numeric, '2024-06-28', " +
                "'EDGAR', 'ACTIVE', 0, now(), now(), 'universe-rules@perf' FROM generate_series(1, $COMPANIES) i",
        )
        jdbcTemplate.execute(
            "INSERT INTO listings (id, company_id, exchange_mic, ticker, currency, is_primary, sec_order, " +
                "listed_from) SELECT gen_random_uuid(), md5('c' || i)::uuid, 'XNYS', 'T' || i, 'USD', true, 1, " +
                "'2026-12-01' FROM generate_series(1, $COMPANIES) i",
        )
        jdbcTemplate.execute(
            "INSERT INTO filings (accession_number, company_id, form, filed_on, period_end, source) " +
                "SELECT lpad(i::text, 10, '0') || '-' || lpad((y % 100)::text, 2, '0') || '-000001', " +
                "md5('c' || i)::uuid, '10-K', make_date(y + 1, 2, 15), make_date(y, 12, 31), 'EDGAR' " +
                "FROM generate_series(1, $COMPANIES) i, generate_series($FIRST_YEAR, $LAST_YEAR) y",
        )
        // In batches: one 765,000-row statement outlives the connection's socket timeout.
        for (first in 1..COMPANIES step BATCH) {
            insertFacts(first, minOf(first + BATCH - 1, COMPANIES))
        }
        jdbcTemplate.execute("ANALYZE companies, listings, filings, financial_facts")
    }

    private fun insertFacts(
        first: Int,
        last: Int,
    ) {
        jdbcTemplate.execute(
            "INSERT INTO financial_facts (id, company_id, fact_key, period_kind, fiscal_year, period_start, " +
                "period_end, value, unit, currency, concept, is_fallback, accession_number, filed_on, source, " +
                "retrieved_at, rules_version, change_kind) " +
                "SELECT gen_random_uuid(), md5('c' || i)::uuid, d.key, 'ANNUAL', y, " +
                "CASE WHEN d.statement_group = 'BALANCE_SHEET' THEN NULL ELSE make_date(y, 1, 1) END, " +
                "make_date(y, 12, 31), (i * 1000 + y)::numeric, CASE d.unit_kind WHEN 'SHARES' THEN 'shares' " +
                "WHEN 'PER_SHARE' THEN 'USD/shares' ELSE 'USD' END, CASE d.unit_kind WHEN 'SHARES' THEN NULL " +
                "ELSE 'USD' END, 'us-gaap:Perf', false, " +
                "lpad(i::text, 10, '0') || '-' || lpad((y % 100)::text, 2, '0') || '-000001', " +
                "make_date(y + 1, 2, 15), 'EDGAR', now(), 'fact-rules@perf', 'ORIGINAL' " +
                "FROM generate_series($first, $last) i, generate_series($FIRST_YEAR, $LAST_YEAR) y, " +
                "(SELECT key, statement_group, unit_kind FROM fact_definitions ORDER BY key LIMIT $FACTS) d",
        )
    }

    private companion object {
        const val COMPANIES = 1_500
        const val FACTS = 30
        const val FIRST_YEAR = 2008
        const val LAST_YEAR = 2024
        const val YEARS = LAST_YEAR - FIRST_YEAR + 1
        const val BATCH = 100
        const val SAMPLES = 5
        const val BUDGET_MS = 500L
        const val NANOS_PER_MS = 1_000_000L
    }
}
