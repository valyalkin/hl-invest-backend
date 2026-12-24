package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * 003 SC-010 adds the market data (second test): the list sorted by drawdown, a 5,000-bar MAX price
 * series and the market-measures asOf lookup, each under 300 ms (asOf under 100 ms).
 *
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

    @Test
    fun `drawdown sort, MAX prices and market-measures asOf stay fast with market data`() {
        seedCompaniesAndListings()
        seedMarket()
        val company = jdbcTemplate.queryForObject("SELECT md5('c42')::uuid", UUID::class.java)
        val listing = jdbcTemplate.queryForObject("SELECT md5('l42')::uuid", UUID::class.java)
        assertThat(count("SELECT count(*) FROM price_bars")).isEqualTo(BARS)
        assertThat(count("SELECT count(*) FROM company_market_measures")).isEqualTo(COMPANIES * MEASURE_DAYS)

        val timings =
            mapOf(
                "list by drawdown" to median("/api/v1/companies?size=50&sort=drawdown,asc"),
                "list by market cap" to median("/api/v1/companies?size=50&sort=marketCap,desc&page=10"),
                "MAX prices" to median("/api/v1/listings/$listing/prices?range=MAX"),
                "market measures" to median("/api/v1/companies/$company/market-measures"),
            )
        val asOf = median("/api/v1/companies/$company/market-measures?asOf=2012-06-29")

        println("SC-010 median response times (ms): $timings, asOf $asOf")
        assertThat(timings).allSatisfy { _, millis -> assertThat(millis).isLessThan(MARKET_BUDGET_MS) }
        assertThat(asOf).isLessThan(AS_OF_BUDGET_MS)

        // The seed is smaller than production's ~7 M measure rows (1.5 M here, to keep the test
        // short); the plan shows why that does not matter: the asOf lookup walks the primary key
        // backwards from the date and reads one row, whatever the table's size.
        val plan =
            jdbcTemplate
                .queryForList(
                    "EXPLAIN SELECT * FROM company_market_measures WHERE company_id = ? AND trade_date <= ? " +
                        "ORDER BY trade_date DESC LIMIT 1",
                    String::class.java,
                    company,
                    java.sql.Date.valueOf("2012-06-29"),
                ).joinToString("\n")
        assertThat(plan).contains("Index Scan Backward using pk_company_market_measures").doesNotContain("Seq Scan")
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
        seedCompaniesAndListings()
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

    private fun seedCompaniesAndListings() {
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
                "listed_from, provider_symbol, history_loaded_at) SELECT md5('l' || i)::uuid, md5('c' || i)::uuid, " +
                "'XNYS', 'T' || i, 'USD', true, 1, '2007-01-02', 'T' || i || '.US', now() " +
                "FROM generate_series(1, $COMPANIES) i",
        )
    }

    /**
     * 5,000 weekday trading days; one listing (c42's) with a bar and a listing measure on each; the
     * latest row per company; and [MEASURE_DAYS] company measures per company (the last days).
     */
    private fun seedMarket() {
        jdbcTemplate.execute(
            "INSERT INTO trading_days (market, trade_date, source, retrieved_at) " +
                "SELECT 'US', d::date, 'EODHD', now() FROM generate_series('2007-01-02'::date, '2026-12-31', " +
                "'1 day') d WHERE extract(isodow FROM d) < 6 ORDER BY d LIMIT $BARS",
        )
        jdbcTemplate.execute(
            "INSERT INTO price_bars (listing_id, trade_date, open, high, low, close, volume, currency, source, " +
                "received_at) SELECT md5('l42')::uuid, trade_date, 100 + n % 50, 101 + n % 50, 99 + n % 50, " +
                "100 + n % 50, 1000000 + n, 'USD', 'EODHD', now() FROM (SELECT trade_date, " +
                "row_number() OVER (ORDER BY trade_date) n FROM trading_days) t",
        )
        jdbcTemplate.execute(
            "INSERT INTO listing_market_measures (listing_id, trade_date, close, high_52w, high_52w_date, drawdown, " +
                "high_window_kind, adtv_usd, computed_at, rules_version) SELECT listing_id, trade_date, close, 149, " +
                "trade_date, close / 149 - 1, 'FULL', 120000000, now(), 'market-rules@perf' FROM price_bars",
        )
        for (first in 1..COMPANIES step BATCH) {
            val last = minOf(first + BATCH - 1, COMPANIES)
            jdbcTemplate.execute(
                "INSERT INTO company_market_measures (company_id, trade_date, market_cap, market_cap_currency, " +
                    "market_cap_partial, shares_as_of, enterprise_value, ev_status, primary_listing_id, " +
                    "computed_at, " +
                    "rules_version) SELECT md5('c' || i)::uuid, d.trade_date, (3000000000 + i::bigint * 1000000), " +
                    "'USD', false, '2024-12-31', (3500000000 + i::bigint * 1000000), 'VALUE', md5('l' || i)::uuid, " +
                    "now(), 'market-rules@perf' FROM generate_series($first, $last) i, " +
                    "(SELECT trade_date FROM trading_days ORDER BY trade_date DESC LIMIT $MEASURE_DAYS) d",
            )
        }
        jdbcTemplate.execute(
            "INSERT INTO company_market_latest (company_id, trade_date, primary_listing_id, close, currency, " +
                "drawdown, high_52w, high_52w_date, high_window_kind, market_cap, market_cap_partial, " +
                "enterprise_value, " +
                "ev_status, adtv_usd, updated_at) SELECT md5('c' || i)::uuid, (SELECT max(trade_date) FROM " +
                "trading_days), md5('l' || i)::uuid, 100, 'USD', -((i % 90)::numeric / 100), 150, '2026-06-01', " +
                "'FULL', (3000000000 + i::bigint * 1000000), false, (3500000000 + i::bigint * 1000000), 'VALUE', " +
                "50000000, now() FROM generate_series(1, $COMPANIES) i",
        )
        jdbcTemplate.execute(
            "ANALYZE companies, listings, trading_days, price_bars, listing_market_measures, " +
                "company_market_measures, company_market_latest",
        )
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
        const val BARS = 5_000
        const val MEASURE_DAYS = 1_000
        const val MARKET_BUDGET_MS = 300L
        const val AS_OF_BUDGET_MS = 100L
        const val NANOS_PER_MS = 1_000_000L
    }
}
