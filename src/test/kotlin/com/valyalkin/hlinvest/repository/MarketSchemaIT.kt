package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import com.valyalkin.hlinvest.support.MarketFixtures
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.dao.DataIntegrityViolationException
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

/**
 * Pins the 003 schema (V6-V8 and the MARKET entries of R__fact_definitions, data-model.md of
 * 003-prices-fx) to the database itself.
 */
@Suppress("LargeClass")
class MarketSchemaIT : AbstractIntegrationTest() {
    // ----------------------------------------------------------------------------------- tables

    @Test
    fun `the 003 tables exist with their columns`() {
        TABLE_COLUMNS.forEach { (table, columns) ->
            assertThat(columnsOf(table)).describedAs(table).containsExactlyInAnyOrderElementsOf(columns)
        }
    }

    @Test
    fun `prices and amounts are exact numerics`() {
        assertThat(
            column("price_bars", "close"),
        ).containsEntry("numeric_precision", 18).containsEntry("numeric_scale", 6)
        assertThat(column("listing_market_measures", "drawdown"))
            .containsEntry("numeric_precision", 9)
            .containsEntry("numeric_scale", 6)
        assertThat(column("company_market_measures", "market_cap")).containsEntry("numeric_precision", 22)
        assertThat(column("fx_rates", "rate")).containsEntry("numeric_precision", 18).containsEntry("numeric_scale", 8)
        assertThat(column("class_share_counts", "shares")).containsEntry("numeric_scale", 0)
        assertThat(column("price_bars", "volume")["data_type"]).isEqualTo("bigint")
    }

    @Test
    fun `the indexes from the data model exist`() {
        assertThat(indexesOf("price_bars")).contains("pk_price_bars", "ix_price_bars_trade_date")
        assertThat(indexesOf("company_market_latest")).contains(
            "ix_company_market_latest_drawdown",
            "ix_company_market_latest_market_cap",
            "ix_company_market_latest_enterprise_value",
        )
        assertThat(indexesOf("universe_run_changes")).contains("ix_universe_run_changes_run_kind")
        assertThat(indexesOf("corporate_actions")).contains("uq_corporate_actions_event")
        assertThat(indexesOf("class_share_counts")).contains("uq_class_share_counts_member")
    }

    // ------------------------------------------------------------------------- reference data

    @Test
    fun `the two market jobs are registered and fundamentals-refresh may run 2 hours`() {
        val rows =
            jdbcTemplate.queryForList(
                "SELECT name, display_name, stale_after::text AS stale_after, max_duration::text AS max_duration " +
                    "FROM jobs WHERE name IN ('prices-daily', 'fx-daily', 'fundamentals-refresh') ORDER BY name",
            )

        assertThat(rows.map { it["name"] }).containsExactly("fundamentals-refresh", "fx-daily", "prices-daily")
        assertThat(rows.map { it["display_name"] }).containsExactly("Fundamentals refresh", "FX daily", "Prices daily")
        assertThat(rows.map { it["stale_after"] }).containsExactly("14 days", "4 days", "4 days")
        assertThat(rows.map { it["max_duration"] }).containsExactly("02:00:00", "00:15:00", "02:00:00")
    }

    @Test
    fun `the Metrics guide holds the market measures`() {
        val rows =
            jdbcTemplate.queryForList(
                "SELECT key, unit_kind, short_meaning FROM fact_definitions WHERE statement_group = 'MARKET' " +
                    "ORDER BY sort_order",
            )

        assertThat(rows.map { it["key"] }).containsExactly(
            "latest_close",
            "high_52w",
            "drawdown",
            "market_cap",
            "enterprise_value",
            "adtv",
            "split_adjustment",
        )
        assertThat(rows.map { it["unit_kind"] })
            .containsExactly("PRICE", "PRICE", "RATIO", "MONEY", "MONEY", "MONEY", "RATIO")
        assertThat(rows.first { it["key"] == "drawdown" }["short_meaning"] as String)
            .contains("not whether the stock is cheap")
        assertThat(explanationOf("enterprise_value"))
            .contains("operating leases", "preferred equity", "minority interests", "banks and insurers")
        assertThat(explanationOf("drawdown")).contains("Spin-offs and special dividends")
        assertThat(explanationOf("adtv")).contains("median")
    }

    // ------------------------------------------------------------------------------ valid rows

    @Test
    fun `a complete valid set of market rows is accepted`() {
        val company = insertCompany()
        val listing = insertListing(company)
        val run = insertRun("universe-refresh")
        insertFiling(company)
        insertTradingDay()
        insertBar(listing)
        jdbcTemplate.update(
            "INSERT INTO price_bar_revisions (listing_id, trade_date, revision, open, high, low, close, volume, " +
                "currency, source, received_at, replaced_at) " +
                "VALUES (?, '2026-12-18', 0, 100, 102, 99, 101, 1000, 'USD', 'EODHD', now(), now())",
            listing,
        )
        insertSplit(listing)
        jdbcTemplate.update(
            "INSERT INTO corporate_actions (id, listing_id, kind, effective_date, amount, currency, source, " +
                "retrieved_at) VALUES (?, ?, 'CASH_DIVIDEND', '2024-08-12', 0.25, 'USD', 'EODHD', now())",
            UUID.randomUUID(),
            listing,
        )
        insertListingMeasure(listing)
        insertCompanyMeasure(company, listing)
        jdbcTemplate.update(
            "INSERT INTO company_market_latest (company_id, trade_date, primary_listing_id, close, currency, " +
                "drawdown, high_52w, high_52w_date, high_window_kind, market_cap, market_cap_partial, " +
                "enterprise_value, ev_status, adtv_usd, updated_at) VALUES (?, '2026-12-18', ?, 101, 'USD', " +
                "-0.1, 112.2, '2026-06-01', 'FULL', 3000000000, false, 3500000000, 'VALUE', 25000000, now())",
            company,
            listing,
        )
        jdbcTemplate.update(
            "INSERT INTO price_coverage (listing_id, first_bar_date, last_bar_date, last_valid_bar_date, years, " +
                "gap_days, failed_bars, corrections_30d, history_status, split_mismatch, symbol_pending, " +
                "computed_at) VALUES (?, '2007-01-03', '2026-12-18', '2026-12-18', 20.0, 0, 0, 1, 'LOADED', " +
                "false, false, now())",
            listing,
        )
        insertFx()
        jdbcTemplate.update(
            "INSERT INTO class_share_counts (id, company_id, accession_number, filed_on, class_member, " +
                "trading_symbol, shares, as_of, source, retrieved_at) VALUES (?, ?, ?, '2024-11-01', " +
                "'us-gaap:CommonClassAMember', 'EXMP', 15000000000, '2024-10-18', 'EDGAR', now())",
            UUID.randomUUID(),
            company,
            ACCESSION,
        )
        insertChange(run, company, "KEPT_BELOW_SIZE")
        insertChange(run, null, "NOT_ADMITTED")

        assertThat(count("SELECT count(*) FROM price_bars")).isEqualTo(1)
        assertThat(count("SELECT count(*) FROM corporate_actions")).isEqualTo(2)
        assertThat(count("SELECT count(*) FROM universe_run_changes")).isEqualTo(2)
    }

    @Test
    fun `the shared market fixtures satisfy every constraint`() {
        val market = MarketFixtures(jdbcTemplate)
        val alphabet = market.company(1652044, "Alphabet Inc.")
        val googl = market.listing(alphabet, "GOOGL", classMember = "us-gaap:CommonClassAMember")
        val goog = market.listing(alphabet, "GOOG", primary = false, secOrder = 2)
        val day = LocalDate.parse("2026-12-18")
        market.dailyBars(googl, LocalDate.parse("2026-12-14"), listOf("190", "191", "189.5", "188", "187.25"))
        market.bars(goog, listOf(MarketFixtures.Bar(day, BigDecimal("188.10"), checkFailed = "max_daily_move")))
        market.revision(googl, day, "186.00")
        market.split(googl, LocalDate.parse("2022-07-18"), 20, 1)
        market.dividend(googl, LocalDate.parse("2024-06-10"), "0.20")
        market.listingMeasure(googl, day, "187.25", "207.05", LocalDate.parse("2026-02-04"), "-0.095629")
        market.companyMeasure(
            alphabet,
            day,
            googl,
            "2290000000000",
            MarketFixtures.Ev.value("2210000000000", "28000000000", "108000000000", 2025),
            accessions = listOf(ACCESSION),
        )
        market.latest(
            alphabet,
            googl,
            day,
            "187.25",
            "-0.095629",
            "2290000000000",
            MarketFixtures.Ev.unavailable("NO_CASH"),
        )
        market.coverage(googl, day)
        market.fx("USD", day, "1.0423")
        market.fx("CAD", day, "1.4912")
        market.primaryChange(alphabet, LocalDate.parse("2026-12-20"), goog, googl)
        market.universeChange(insertRun("universe-refresh"), 9999, "Thin Corp.", "NOT_ADMITTED", null, "LIQUIDITY")

        assertThat(market.primaryListingOf(alphabet)).isEqualTo(googl)
        assertThat(count("SELECT count(*) FROM price_bars")).isEqualTo(6)
        assertThat(count("SELECT count(*) FROM trading_days")).isEqualTo(5)
    }

    @Test
    fun `the 002 rows get the 003 defaults`() {
        val company = insertCompany()
        val listing = insertListing(company)

        assertThat(
            jdbcTemplate.queryForMap("SELECT size_measure FROM companies WHERE id = ?", company),
        ).containsEntry("size_measure", "PUBLIC_FLOAT")
        assertThat(
            jdbcTemplate.queryForMap(
                "SELECT security_type, primary_reason, provider_symbol, history_loaded_at FROM listings WHERE id = ?",
                listing,
            ),
        ).containsEntry("security_type", "COMMON_STOCK")
            .containsEntry("primary_reason", "SEC_FIRST_LISTED")
            .containsEntry("provider_symbol", null)
            .containsEntry("history_loaded_at", null)
    }

    @Test
    fun `a company can be inactive for low liquidity`() {
        insertCompany(status = "INACTIVE", inactiveReason = "BELOW_LIQUIDITY_THRESHOLD", inactiveSince = "2026-12-20")

        assertThat(count("SELECT count(*) FROM companies WHERE inactive_reason = 'BELOW_LIQUIDITY_THRESHOLD'"))
            .isEqualTo(1)
    }

    @Test
    fun `a budget-reached run succeeds with its detail and an old run keeps nulls`() {
        insertRun("prices-daily", outcome = "BUDGET_REACHED", calls = 9000)
        insertRun("heartbeat")

        assertThat(count("SELECT count(*) FROM job_runs WHERE outcome_detail = 'BUDGET_REACHED'")).isEqualTo(1)
        assertThat(count("SELECT count(*) FROM job_runs WHERE outcome_detail IS NULL AND provider_calls IS NULL"))
            .isEqualTo(1)
    }

    @Test
    fun `one primary per company still holds with the new columns`() {
        val company = insertCompany()
        insertListing(company, ticker = "GOOGL")

        assertThatThrownBy { insertListing(company, ticker = "GOOG") }
            .isInstanceOf(DataIntegrityViolationException::class.java)
        assertThat(insertListing(company, ticker = "GOOG", primary = false)).isNotNull()
    }

    // ---------------------------------------------------------------------------- bad rows

    @ParameterizedTest
    @ValueSource(
        strings = [
            "bar source YAHOO",
            "duplicate bar",
            "negative revision",
            "action SPIN_OFF",
            "split without ratio",
            "split with zero denominator",
            "dividend without amount",
            "dividend without currency",
            "duplicate action",
            "window kind ROLLING",
            "positive drawdown",
            "ev value without number",
            "ev number without value status",
            "ev unavailable without reason",
            "ev value with reason",
            "ev status ESTIMATED",
            "partial flag false with missing classes",
            "fx rate zero",
            "fx base USD",
            "fx source FED",
            "duplicate fx",
            "coverage status STALE",
            "trading day market CA",
        ],
    )
    fun `a bad market row is refused`(case: String) {
        val company = insertCompany()
        val listing = insertListing(company)
        assertThatThrownBy { insertBadMarketRow(case, company, listing) }
            .describedAs(case)
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "size measure FREE_FLOAT",
            "inactive reason DELISTED_BY_PROVIDER",
            "security type PREFERRED",
            "primary reason ALPHABETICAL",
            "change kind REMOVED",
            "not admitted with company",
            "admitted without company",
            "class shares zero",
            "duplicate class count",
            "class count source EODHD",
            "primary change to itself",
            "group OTHER",
            "unit PERCENT",
            "outcome SKIPPED",
            "outcome on a failed run",
            "negative provider calls",
        ],
    )
    fun `a bad universe or job row is refused`(case: String) {
        val company = insertCompany()
        val listing = insertListing(company)
        insertFiling(company)
        assertThatThrownBy { insertBadUniverseRow(case, company, listing) }
            .describedAs(case)
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    @Suppress("CyclomaticComplexMethod", "LongMethod")
    private fun insertBadMarketRow(
        case: String,
        company: UUID,
        listing: UUID,
    ) {
        when (case) {
            "bar source YAHOO" -> {
                insertBar(listing, source = "YAHOO")
            }

            "duplicate bar" -> {
                insertBar(listing)
                insertBar(listing)
            }

            "negative revision" -> {
                insertBar(listing, revision = -1)
            }

            "action SPIN_OFF" -> {
                insertAction(listing, "SPIN_OFF", "1", "1", null, null)
            }

            "split without ratio" -> {
                insertAction(listing, "SPLIT", null, null, null, null)
            }

            "split with zero denominator" -> {
                insertAction(listing, "SPLIT", "4", "0", null, null)
            }

            "dividend without amount" -> {
                insertAction(listing, "CASH_DIVIDEND", null, null, null, "USD")
            }

            "dividend without currency" -> {
                insertAction(listing, "CASH_DIVIDEND", null, null, "0.25", null)
            }

            "duplicate action" -> {
                insertSplit(listing)
                insertSplit(listing)
            }

            "window kind ROLLING" -> {
                insertListingMeasure(listing, window = "ROLLING")
            }

            "positive drawdown" -> {
                insertListingMeasure(listing, drawdown = "0.05")
            }

            "ev value without number" -> {
                insertCompanyMeasure(company, listing, ev = null, status = "VALUE", reason = null)
            }

            "ev number without value status" -> {
                insertCompanyMeasure(company, listing, ev = "1", status = "UNAVAILABLE", reason = "NO_CASH")
            }

            "ev unavailable without reason" -> {
                insertCompanyMeasure(company, listing, ev = null, status = "UNAVAILABLE", reason = null)
            }

            "ev value with reason" -> {
                insertCompanyMeasure(company, listing, ev = "1", status = "VALUE", reason = "BANK")
            }

            "ev status ESTIMATED" -> {
                insertCompanyMeasure(company, listing, ev = null, status = "ESTIMATED", reason = "NO_CASH")
            }

            "partial flag false with missing classes" -> {
                insertCompanyMeasure(company, listing, missing = "{goog:CapitalClassBMember}", partial = false)
            }

            "fx rate zero" -> {
                insertFx(rate = "0")
            }

            "fx base USD" -> {
                insertFx(base = "USD")
            }

            "fx source FED" -> {
                insertFx(source = "FED")
            }

            "duplicate fx" -> {
                insertFx()
                insertFx()
            }

            "coverage status STALE" -> {
                jdbcTemplate.update(
                    "INSERT INTO price_coverage (listing_id, history_status, computed_at) VALUES (?, 'STALE', now())",
                    listing,
                )
            }

            else -> {
                insertTradingDay(market = "CA")
            }
        }
    }

    @Suppress("CyclomaticComplexMethod", "LongMethod")
    private fun insertBadUniverseRow(
        case: String,
        company: UUID,
        listing: UUID,
    ) {
        when (case) {
            "size measure FREE_FLOAT" -> {
                jdbcTemplate.update("UPDATE companies SET size_measure = 'FREE_FLOAT' WHERE id = ?", company)
            }

            "inactive reason DELISTED_BY_PROVIDER" -> {
                insertCompany(
                    status = "INACTIVE",
                    inactiveReason = "DELISTED_BY_PROVIDER",
                    inactiveSince = "2026-12-20",
                )
            }

            "security type PREFERRED" -> {
                jdbcTemplate.update("UPDATE listings SET security_type = 'PREFERRED' WHERE id = ?", listing)
            }

            "primary reason ALPHABETICAL" -> {
                jdbcTemplate.update("UPDATE listings SET primary_reason = 'ALPHABETICAL' WHERE id = ?", listing)
            }

            "change kind REMOVED" -> {
                insertChange(insertRun("universe-refresh"), company, "REMOVED")
            }

            "not admitted with company" -> {
                insertChange(insertRun("universe-refresh"), company, "NOT_ADMITTED")
            }

            "admitted without company" -> {
                insertChange(insertRun("universe-refresh"), null, "ADMITTED")
            }

            "class shares zero" -> {
                insertClassCount(company, shares = "0")
            }

            "duplicate class count" -> {
                insertClassCount(company)
                insertClassCount(company)
            }

            "class count source EODHD" -> {
                insertClassCount(company, source = "EODHD")
            }

            "primary change to itself" -> {
                jdbcTemplate.update(
                    "INSERT INTO listing_primary_changes (id, company_id, changed_on, previous_listing_id, " +
                        "new_listing_id, rules_version) VALUES (?, ?, '2026-12-20', ?, ?, 'universe-rules@2.0.0')",
                    UUID.randomUUID(),
                    company,
                    listing,
                    listing,
                )
            }

            "group OTHER" -> {
                jdbcTemplate.update("UPDATE fact_definitions SET statement_group = 'OTHER' WHERE key = 'drawdown'")
            }

            "unit PERCENT" -> {
                jdbcTemplate.update("UPDATE fact_definitions SET unit_kind = 'PERCENT' WHERE key = 'drawdown'")
            }

            "outcome SKIPPED" -> {
                insertRun("prices-daily", outcome = "SKIPPED")
            }

            "outcome on a failed run" -> {
                jdbcTemplate.update(
                    "INSERT INTO job_runs (id, job_name, status, started_at, finished_at, failure_reason, " +
                        "worker_version, outcome_detail) VALUES (?, 'prices-daily', 'FAILED', now(), now(), 'x', " +
                        "'dev', 'BUDGET_REACHED')",
                    UUID.randomUUID(),
                )
            }

            else -> {
                insertRun("prices-daily", calls = -1)
            }
        }
    }

    // --------------------------------------------------------------------------- inserts

    private fun insertCompany(
        status: String = "ACTIVE",
        inactiveReason: String? = null,
        inactiveSince: String? = null,
    ): UUID {
        val id = UUID.randomUUID()
        jdbcTemplate.update(
            "INSERT INTO companies (id, cik, name, country, reporting_standard, scorecard_model, cyclical, " +
                "public_float, public_float_as_of, public_float_source, status, inactive_reason, inactive_since, " +
                "first_seen_at, last_evaluated_at, universe_rules_version) " +
                "VALUES (?, ?, 'Example Inc.', 'US', 'US_GAAP', 'GENERAL', false, 2500000000, '2024-03-29', " +
                "'EDGAR', ?, ?, ?::date, now(), now(), 'universe-rules@2.0.0')",
            id,
            nextCik++,
            status,
            inactiveReason,
            inactiveSince,
        )
        return id
    }

    private fun insertListing(
        company: UUID,
        ticker: String = "EXMP",
        primary: Boolean = true,
    ): UUID {
        val id = UUID.randomUUID()
        jdbcTemplate.update(
            "INSERT INTO listings (id, company_id, exchange_mic, ticker, currency, is_primary, sec_order, " +
                "listed_from) VALUES (?, ?, 'XNAS', ?, 'USD', ?, 1, '2026-12-01')",
            id,
            company,
            ticker,
            primary,
        )
        return id
    }

    private fun insertFiling(company: UUID) {
        jdbcTemplate.update(
            "INSERT INTO filings (accession_number, company_id, form, filed_on, period_end, source) " +
                "VALUES (?, ?, '10-K', '2024-11-01', '2024-09-28', 'EDGAR')",
            ACCESSION,
            company,
        )
    }

    private fun insertRun(
        job: String,
        outcome: String? = null,
        calls: Int? = null,
    ): UUID {
        val id = UUID.randomUUID()
        jdbcTemplate.update(
            "INSERT INTO job_runs (id, job_name, status, started_at, finished_at, worker_version, outcome_detail, " +
                "provider_calls) VALUES (?, ?, 'SUCCEEDED', now(), now(), 'dev', ?, ?)",
            id,
            job,
            outcome,
            calls,
        )
        return id
    }

    private fun insertTradingDay(market: String = "US") {
        jdbcTemplate.update(
            "INSERT INTO trading_days (market, trade_date, source, retrieved_at) " +
                "VALUES (?, '2026-12-18', 'EODHD', now())",
            market,
        )
    }

    private fun insertBar(
        listing: UUID,
        source: String = "EODHD",
        revision: Int = 0,
    ) {
        jdbcTemplate.update(
            "INSERT INTO price_bars (listing_id, trade_date, open, high, low, close, volume, currency, source, " +
                "received_at, revision) VALUES (?, '2026-12-18', 100, 102, 99, 101.5, 1000, 'USD', ?, now(), ?)",
            listing,
            source,
            revision,
        )
    }

    private fun insertSplit(listing: UUID) = insertAction(listing, "SPLIT", "4", "1", null, null)

    @Suppress("LongParameterList")
    private fun insertAction(
        listing: UUID,
        kind: String,
        numerator: String?,
        denominator: String?,
        amount: String?,
        currency: String?,
    ) {
        jdbcTemplate.update(
            "INSERT INTO corporate_actions (id, listing_id, kind, effective_date, ratio_numerator, " +
                "ratio_denominator, amount, currency, source, retrieved_at) " +
                "VALUES (?, ?, ?, '2020-08-31', ?::numeric, ?::numeric, ?::numeric, ?, 'EODHD', now())",
            UUID.randomUUID(),
            listing,
            kind,
            numerator,
            denominator,
            amount,
            currency,
        )
    }

    private fun insertListingMeasure(
        listing: UUID,
        window: String = "FULL",
        drawdown: String = "-0.1",
    ) {
        jdbcTemplate.update(
            "INSERT INTO listing_market_measures (listing_id, trade_date, close, high_52w, high_52w_date, drawdown, " +
                "high_window_kind, adtv_usd, computed_at, rules_version) VALUES (?, '2026-12-18', 101, 112.2, " +
                "'2026-06-01', ?::numeric, ?, 25000000, now(), 'market-rules@1.0.0')",
            listing,
            drawdown,
            window,
        )
    }

    @Suppress("LongParameterList")
    private fun insertCompanyMeasure(
        company: UUID,
        listing: UUID,
        ev: String? = "3500000000",
        status: String = "VALUE",
        reason: String? = null,
        missing: String = "{}",
        partial: Boolean = false,
    ) {
        jdbcTemplate.update(
            "INSERT INTO company_market_measures (company_id, trade_date, market_cap, market_cap_currency, " +
                "market_cap_partial, missing_classes, shares_as_of, shares_accessions, enterprise_value, ev_status, " +
                "ev_reason, total_debt, cash, debt_fiscal_year, cash_fiscal_year, primary_listing_id, computed_at, " +
                "rules_version) VALUES (?, '2026-12-18', 3000000000, 'USD', ?, ?::text[], '2024-10-18', " +
                "'{0000320193-24-000123}', ?::numeric, ?, ?, 600000000, 100000000, 2024, 2024, ?, now(), " +
                "'market-rules@1.0.0')",
            company,
            partial,
            missing,
            ev,
            status,
            reason,
            listing,
        )
    }

    private fun insertFx(
        base: String = "EUR",
        rate: String = "1.0423",
        source: String = "ECB",
    ) {
        jdbcTemplate.update(
            "INSERT INTO fx_rates (base, quote, rate_date, rate, source, retrieved_at) " +
                "VALUES (?, 'USD', '2026-12-18', ?::numeric, ?, now())",
            base,
            rate,
            source,
        )
    }

    private fun insertClassCount(
        company: UUID,
        shares: String = "5800000000",
        source: String = "EDGAR",
    ) {
        jdbcTemplate.update(
            "INSERT INTO class_share_counts (id, company_id, accession_number, filed_on, class_member, " +
                "trading_symbol, shares, as_of, source, retrieved_at) VALUES (?, ?, ?, '2024-11-01', " +
                "'goog:CapitalClassBMember', NULL, ?::numeric, '2024-10-18', ?, now())",
            UUID.randomUUID(),
            company,
            ACCESSION,
            shares,
            source,
        )
    }

    private fun insertChange(
        run: UUID,
        company: UUID?,
        kind: String,
    ) {
        jdbcTemplate.update(
            "INSERT INTO universe_run_changes (id, job_run_id, cik, company_id, name, kind, rule, measured_value, " +
                "threshold, below_since) VALUES (?, ?, 4242, ?, 'Example Inc.', ?, 'SIZE_MARKET_CAP', 900000000, " +
                "1000000000, '2026-12-20')",
            UUID.randomUUID(),
            run,
            company,
            kind,
        )
    }

    // --------------------------------------------------------------------------- queries

    private fun count(sql: String): Long = jdbcTemplate.queryForObject(sql, Long::class.java) ?: 0

    private fun explanationOf(key: String): String =
        jdbcTemplate.queryForObject("SELECT explanation FROM fact_definitions WHERE key = ?", String::class.java, key)
            ?: ""

    private fun columnsOf(table: String): List<String> =
        jdbcTemplate
            .queryForList(
                "SELECT column_name FROM information_schema.columns WHERE table_name = ?",
                String::class.java,
                table,
            ).filterNotNull()

    private fun column(
        table: String,
        name: String,
    ): Map<String, Any?> =
        jdbcTemplate.queryForMap(
            "SELECT data_type, is_nullable, numeric_precision, numeric_scale " +
                "FROM information_schema.columns WHERE table_name = ? AND column_name = ?",
            table,
            name,
        )

    private fun indexesOf(table: String): List<String> =
        jdbcTemplate
            .queryForList("SELECT indexname FROM pg_indexes WHERE tablename = ?", String::class.java, table)
            .filterNotNull()

    private var nextCik = 5000

    private companion object {
        const val ACCESSION = "0000320193-24-000123"

        /** Columns per new table, as in 003 data-model.md. */
        val TABLE_COLUMNS: Map<String, List<String>> =
            mapOf(
                "trading_days" to words("market trade_date source retrieved_at"),
                "price_bars" to
                    words(
                        "listing_id trade_date open high low close volume currency source received_at revision " +
                            "check_failed",
                    ),
                "price_bar_revisions" to
                    words(
                        "listing_id trade_date revision open high low close volume currency source received_at " +
                            "check_failed replaced_at",
                    ),
                "corporate_actions" to
                    words(
                        "id listing_id kind effective_date ratio_numerator ratio_denominator amount currency source " +
                            "retrieved_at",
                    ),
                "listing_market_measures" to
                    words(
                        "listing_id trade_date close high_52w high_52w_date drawdown high_window_kind adtv_usd " +
                            "computed_at rules_version",
                    ),
                "company_market_measures" to
                    words(
                        "company_id trade_date market_cap market_cap_currency market_cap_partial missing_classes " +
                            "shares_as_of shares_accessions enterprise_value ev_status ev_reason total_debt cash " +
                            "debt_fiscal_year cash_fiscal_year primary_listing_id computed_at rules_version " +
                            "assumed_classes debt_reviewed_none",
                    ),
                "company_market_latest" to
                    words(
                        "company_id trade_date primary_listing_id close currency drawdown high_52w high_52w_date " +
                            "high_window_kind market_cap market_cap_partial enterprise_value ev_status ev_reason " +
                            "adtv_usd updated_at market_cap_assumed debt_reviewed_none",
                    ),
                "price_coverage" to
                    words(
                        "listing_id first_bar_date last_bar_date last_valid_bar_date years gap_days failed_bars " +
                            "corrections_30d history_status split_mismatch symbol_pending computed_at",
                    ),
                "fx_rates" to words("base quote rate_date rate source retrieved_at"),
                "listing_primary_changes" to
                    words(
                        "id company_id changed_on previous_listing_id new_listing_id previous_adtv_usd " +
                            "new_adtv_usd rules_version",
                    ),
                "class_share_counts" to
                    words(
                        "id company_id accession_number filed_on class_member trading_symbol shares as_of source " +
                            "retrieved_at",
                    ),
                "universe_run_changes" to
                    words(
                        "id job_run_id cik company_id name kind rule measured_value threshold below_since",
                    ),
            )

        private fun words(text: String): List<String> = text.split(" ")
    }
}
