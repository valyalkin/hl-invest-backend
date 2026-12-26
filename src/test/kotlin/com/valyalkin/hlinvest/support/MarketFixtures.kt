package com.valyalkin.hlinvest.support

import org.springframework.jdbc.core.JdbcTemplate
import java.math.BigDecimal
import java.sql.Date
import java.time.LocalDate
import java.util.UUID

/**
 * Builders for 003 market rows, inserted the way the worker's prices-daily, fx-daily and
 * universe-refresh jobs write them (data-model.md of 003-prices-fx). Every backend IT that reads
 * prices, measures, FX or universe changes builds its data here. Bars go in one JDBC batch, so a
 * 20-year series is cheap. [AbstractIntegrationTest] truncates every table between tests.
 *
 * Builders take companies created elsewhere (usually [FundamentalsFixtures] or [company]).
 */
@Suppress("TooManyFunctions")
class MarketFixtures(
    private val jdbc: JdbcTemplate,
) {
    /** A minimal ACTIVE company with no facts; returns its id. */
    fun company(
        cik: Int,
        name: String,
        scorecard: String = "GENERAL",
        sizeMeasure: String = "MARKET_CAP",
        classFactsLoaded: Boolean = true,
    ): UUID {
        val id = UUID.randomUUID()
        jdbc.update(
            "INSERT INTO companies (id, cik, name, country, reporting_standard, scorecard_model, cyclical, " +
                "public_float, public_float_as_of, public_float_source, status, first_seen_at, last_evaluated_at, " +
                "universe_rules_version, size_measure, class_facts_loaded_at) VALUES (?, ?, ?, 'US', 'US_GAAP', ?, " +
                "false, 2500000000, '2024-06-28', 'EDGAR', 'ACTIVE', '2026-12-01T02:00:00Z', " +
                "'2026-12-20T02:00:00Z', 'universe-rules@2.0.0', ?, ?)",
            id,
            cik,
            name,
            scorecard,
            sizeMeasure,
            if (classFactsLoaded) java.sql.Timestamp.valueOf("2026-12-20 04:00:00") else null,
        )
        return id
    }

    /**
     * One share class as a listing. A company created by [FundamentalsFixtures] already has its
     * primary listing; pass `primary = false` for further classes.
     */
    @Suppress("LongParameterList")
    fun listing(
        company: UUID,
        ticker: String,
        exchange: String = "XNAS",
        primary: Boolean = true,
        primaryReason: String = if (primary) "MOST_TRADED" else "SEC_FIRST_LISTED",
        classMember: String? = null,
        classLabel: String? = null,
        historyLoaded: Boolean = true,
        secOrder: Int = 1,
    ): UUID {
        val id = UUID.randomUUID()
        jdbc.update(
            "INSERT INTO listings (id, company_id, exchange_mic, ticker, currency, is_primary, sec_order, " +
                "listed_from, security_type, share_class_member, share_class_label, provider_symbol, " +
                "history_loaded_at, " +
                "primary_reason) VALUES (?, ?, ?, ?, 'USD', ?, ?, '2007-01-03', 'COMMON_STOCK', ?, ?, ?, ?, ?)",
            id,
            company,
            exchange,
            ticker,
            primary,
            secOrder,
            classMember,
            classLabel,
            "$ticker.US",
            if (historyLoaded) java.sql.Timestamp.valueOf("2026-12-20 02:00:00") else null,
            primaryReason,
        )
        return id
    }

    /** The id of a company's current primary listing. */
    fun primaryListingOf(company: UUID): UUID =
        jdbc.queryForObject(
            "SELECT id FROM listings WHERE company_id = ? AND is_primary AND delisted_on IS NULL",
            UUID::class.java,
            company,
        ) ?: error("company $company has no primary listing")

    fun tradingDays(dates: Collection<LocalDate>) {
        jdbc.batchUpdate(
            "INSERT INTO trading_days (market, trade_date, source, retrieved_at) VALUES ('US', ?, 'EODHD', now()) " +
                "ON CONFLICT DO NOTHING",
            dates.map { arrayOf<Any>(Date.valueOf(it)) },
        )
    }

    /** One bar as traded, with open/high/low around [close]. */
    data class Bar(
        val date: LocalDate,
        val close: BigDecimal,
        val volume: Long = 1_000_000,
        val checkFailed: String? = null,
        val revision: Int = 0,
    )

    /** Inserts [bars] for [listing] in one batch, and their dates as trading days. */
    fun bars(
        listing: UUID,
        bars: List<Bar>,
    ) {
        tradingDays(bars.map { it.date })
        jdbc.batchUpdate(
            "INSERT INTO price_bars (listing_id, trade_date, open, high, low, close, volume, currency, source, " +
                "received_at, revision, check_failed) VALUES (?, ?, ?, ?, ?, ?, ?, 'USD', 'EODHD', now(), ?, ?)",
            bars.map {
                arrayOf<Any?>(
                    listing,
                    Date.valueOf(it.date),
                    it.close,
                    it.close.max(it.close * HIGH_FACTOR),
                    it.close * LOW_FACTOR,
                    it.close,
                    it.volume,
                    it.revision,
                    it.checkFailed,
                )
            },
        )
    }

    /** Weekday bars from [from] with the given closes, one per weekday. */
    fun dailyBars(
        listing: UUID,
        from: LocalDate,
        closes: List<String>,
        volume: Long = 1_000_000,
    ): List<Bar> {
        val bars = weekdaysFrom(from).take(closes.size).toList().zip(closes) { d, c -> Bar(d, BigDecimal(c), volume) }
        bars(listing, bars)
        return bars
    }

    /** The replaced version of a bar (a provider correction, FR-006). */
    fun revision(
        listing: UUID,
        date: LocalDate,
        oldClose: String,
        replacedAt: String = "2026-12-19T02:00:00Z",
    ) {
        jdbc.update(
            "INSERT INTO price_bar_revisions (listing_id, trade_date, revision, open, high, low, close, volume, " +
                "currency, source, received_at, replaced_at) VALUES (?, ?, 0, ?::numeric, ?::numeric, ?::numeric, " +
                "?::numeric, 1000000, 'USD', 'EODHD', '2026-12-18T02:00:00Z', ?::timestamptz)",
            listing,
            Date.valueOf(date),
            oldClose,
            oldClose,
            oldClose,
            oldClose,
            replacedAt,
        )
    }

    /** A split, e.g. 4:1 → `numerator = 4, denominator = 1`, effective on its first new-basis day. */
    fun split(
        listing: UUID,
        effective: LocalDate,
        numerator: Int,
        denominator: Int,
    ) {
        jdbc.update(
            "INSERT INTO corporate_actions (id, listing_id, kind, effective_date, ratio_numerator, " +
                "ratio_denominator, source, retrieved_at) VALUES (?, ?, 'SPLIT', ?, ?, ?, 'EODHD', now())",
            UUID.randomUUID(),
            listing,
            Date.valueOf(effective),
            numerator,
            denominator,
        )
    }

    fun dividend(
        listing: UUID,
        exDate: LocalDate,
        amount: String,
    ) {
        jdbc.update(
            "INSERT INTO corporate_actions (id, listing_id, kind, effective_date, amount, currency, source, " +
                "retrieved_at) VALUES (?, ?, 'CASH_DIVIDEND', ?, ?::numeric, 'USD', 'EODHD', now())",
            UUID.randomUUID(),
            listing,
            Date.valueOf(exDate),
            amount,
        )
    }

    @Suppress("LongParameterList")
    fun listingMeasure(
        listing: UUID,
        date: LocalDate,
        close: String,
        high52w: String,
        high52wDate: LocalDate,
        drawdown: String,
        adtvUsd: String? = "25000000.00",
        window: String = "FULL",
    ) {
        jdbc.update(
            "INSERT INTO listing_market_measures (listing_id, trade_date, close, high_52w, high_52w_date, drawdown, " +
                "high_window_kind, adtv_usd, computed_at, rules_version) VALUES (?, ?, ?::numeric, ?::numeric, ?, " +
                "?::numeric, ?, ?::numeric, now(), ?)",
            listing,
            Date.valueOf(date),
            close,
            high52w,
            Date.valueOf(high52wDate),
            drawdown,
            window,
            adtvUsd,
            RULES_VERSION,
        )
    }

    /** Enterprise value as stored: a number with `VALUE`, or a status with its reason. */
    data class Ev(
        val status: String,
        val value: String? = null,
        val reason: String? = null,
        val totalDebt: String? = null,
        val cash: String? = null,
        val fiscalYear: Int? = null,
    ) {
        companion object {
            fun value(
                value: String,
                totalDebt: String,
                cash: String,
                fiscalYear: Int,
            ) = Ev("VALUE", value, null, totalDebt, cash, fiscalYear)

            fun notMeaningful(reason: String) = Ev("NOT_MEANINGFUL", reason = reason)

            fun unavailable(reason: String) = Ev("UNAVAILABLE", reason = reason)
        }
    }

    @Suppress("LongParameterList")
    fun companyMeasure(
        company: UUID,
        date: LocalDate,
        primaryListing: UUID,
        marketCap: String?,
        ev: Ev,
        partial: Boolean = false,
        missingClasses: List<String> = emptyList(),
        sharesAsOf: LocalDate? = LocalDate.parse("2024-10-18"),
        accessions: List<String> = emptyList(),
        assumedClasses: List<String> = emptyList(),
    ) {
        jdbc.update(
            "INSERT INTO company_market_measures (company_id, trade_date, market_cap, market_cap_currency, " +
                "market_cap_partial, missing_classes, shares_as_of, shares_accessions, enterprise_value, ev_status, " +
                "ev_reason, total_debt, cash, debt_fiscal_year, cash_fiscal_year, primary_listing_id, computed_at, " +
                "rules_version, assumed_classes) VALUES (?, ?, ?::numeric, 'USD', ?, ?::text[], ?, ?::text[], " +
                "?::numeric, ?, ?, ?::numeric, ?::numeric, ?, ?, ?, now(), ?, ?::text[])",
            company,
            Date.valueOf(date),
            marketCap,
            partial,
            pgArray(missingClasses),
            sharesAsOf?.let { Date.valueOf(it) },
            pgArray(accessions),
            ev.value,
            ev.status,
            ev.reason,
            ev.totalDebt,
            ev.cash,
            ev.fiscalYear,
            ev.fiscalYear,
            primaryListing,
            RULES_VERSION,
            pgArray(assumedClasses),
        )
    }

    /** The Companies list row (`company_market_latest`). */
    @Suppress("LongParameterList")
    fun latest(
        company: UUID,
        primaryListing: UUID,
        date: LocalDate,
        close: String,
        drawdown: String,
        marketCap: String?,
        ev: Ev,
        adtvUsd: String? = "25000000.00",
        high52w: String = close,
        high52wDate: LocalDate = date,
        partial: Boolean = false,
        assumed: Boolean = false,
    ) {
        jdbc.update(
            "INSERT INTO company_market_latest (company_id, trade_date, primary_listing_id, close, currency, " +
                "drawdown, high_52w, high_52w_date, high_window_kind, market_cap, market_cap_partial, " +
                "enterprise_value, " +
                "ev_status, ev_reason, adtv_usd, updated_at, market_cap_assumed) VALUES (?, ?, ?, ?::numeric, " +
                "'USD', ?::numeric, ?::numeric, ?, 'FULL', ?::numeric, ?, ?::numeric, ?, ?, ?::numeric, now(), ?)",
            company,
            Date.valueOf(date),
            primaryListing,
            close,
            drawdown,
            high52w,
            Date.valueOf(high52wDate),
            marketCap,
            partial,
            ev.value,
            ev.status,
            ev.reason,
            adtvUsd,
            assumed,
        )
    }

    @Suppress("LongParameterList")
    fun coverage(
        listing: UUID,
        lastBar: LocalDate?,
        status: String = "LOADED",
        firstBar: LocalDate? = LocalDate.parse("2007-01-03"),
        years: String = "19.9",
        gapDays: Int = 0,
        failedBars: Int = 0,
        corrections: Int = 0,
        splitMismatch: Boolean = false,
        symbolPending: Boolean = false,
    ) {
        jdbc.update(
            "INSERT INTO price_coverage (listing_id, first_bar_date, last_bar_date, last_valid_bar_date, years, " +
                "gap_days, failed_bars, corrections_30d, history_status, split_mismatch, symbol_pending, " +
                "computed_at) " +
                "VALUES (?, ?, ?, ?, ?::numeric, ?, ?, ?, ?, ?, ?, now())",
            listing,
            firstBar?.let { Date.valueOf(it) },
            lastBar?.let { Date.valueOf(it) },
            lastBar?.let { Date.valueOf(it) },
            years,
            gapDays,
            failedBars,
            corrections,
            status,
            splitMismatch,
            symbolPending,
        )
    }

    /** One ECB rate: [quote] per EUR on [date]. */
    fun fx(
        quote: String,
        date: LocalDate,
        rate: String,
    ) {
        jdbc.update(
            "INSERT INTO fx_rates (base, quote, rate_date, rate, source, retrieved_at) " +
                "VALUES ('EUR', ?, ?, ?::numeric, 'ECB', now())",
            quote,
            Date.valueOf(date),
            rate,
        )
    }

    @Suppress("LongParameterList")
    fun classShareCount(
        company: UUID,
        accession: String,
        member: String,
        tradingSymbol: String?,
        shares: String,
        asOf: LocalDate,
        filedOn: LocalDate = asOf.plusDays(FILED_AFTER_DAYS),
    ) {
        jdbc.update(
            "INSERT INTO class_share_counts (id, company_id, accession_number, filed_on, class_member, " +
                "trading_symbol, shares, as_of, source, retrieved_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?::numeric, ?, 'EDGAR', now())",
            UUID.randomUUID(),
            company,
            accession,
            Date.valueOf(filedOn),
            member,
            tradingSymbol,
            shares,
            Date.valueOf(asOf),
        )
    }

    /** A primary-class change and its traded values (R-213). */
    fun primaryChange(
        company: UUID,
        changedOn: LocalDate,
        previous: UUID,
        new: UUID,
    ) {
        jdbc.update(
            "INSERT INTO listing_primary_changes (id, company_id, changed_on, previous_listing_id, new_listing_id, " +
                "previous_adtv_usd, new_adtv_usd, rules_version) VALUES (?, ?, ?, ?, ?, 20000000, 30000000, " +
                "'universe-rules@2.0.0')",
            UUID.randomUUID(),
            company,
            Date.valueOf(changedOn),
            previous,
            new,
        )
    }

    /** One row of a universe run's review list (FR-014); [company] is null for `NOT_ADMITTED`. */
    @Suppress("LongParameterList")
    fun universeChange(
        jobRun: UUID,
        cik: Int,
        name: String,
        kind: String,
        company: UUID?,
        rule: String? = null,
        measured: String? = null,
        threshold: String? = null,
        belowSince: LocalDate? = null,
    ) {
        jdbc.update(
            "INSERT INTO universe_run_changes (id, job_run_id, cik, company_id, name, kind, rule, measured_value, " +
                "threshold, below_since) VALUES (?, ?, ?, ?, ?, ?, ?, ?::numeric, ?::numeric, ?)",
            UUID.randomUUID(),
            jobRun,
            cik,
            company,
            name,
            kind,
            rule,
            measured,
            threshold,
            belowSince?.let { Date.valueOf(it) },
        )
    }

    private fun pgArray(values: List<String>): String =
        values.joinToString(prefix = "{", postfix = "}") { "\"" + it.replace("\"", "\\\"") + "\"" }

    companion object {
        const val RULES_VERSION: String = "market-rules@1.0.0"
        private const val FILED_AFTER_DAYS = 14L
        private val HIGH_FACTOR = BigDecimal("1.01")
        private val LOW_FACTOR = BigDecimal("0.99")

        /** Monday to Friday from [from] (inclusive); exchange holidays are not modelled. */
        fun weekdaysFrom(from: LocalDate): Sequence<LocalDate> =
            generateSequence(from) { it.plusDays(1) }.filter { it.dayOfWeek.value <= WEEKDAYS }

        private const val WEEKDAYS = 5
    }
}
