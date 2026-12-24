package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.model.CoverageListing
import com.valyalkin.hlinvest.model.ExchangeMic
import com.valyalkin.hlinvest.model.Listing
import com.valyalkin.hlinvest.model.PriceCoverageSummary
import com.valyalkin.hlinvest.model.PriceIssue
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.LocalDate
import java.util.UUID

/**
 * Read-only price coverage of the live listings of active companies (003 data-model
 * `price_coverage`). The worker writes the rows each `prices-daily` run; "stale" is decided here
 * against the trading calendar at read time (research R-208).
 */
@Repository
class PriceCoverageRepository(
    private val jdbc: JdbcClient,
) {
    fun summary(staleTradingDays: Int): PriceCoverageSummary =
        jdbc
            .sql(
                "SELECT count(*) AS listings, " +
                    "count(*) FILTER (WHERE p.history_status = 'LOADED' AND p.first_bar_date IS NOT NULL) " +
                    "AS with_prices, " +
                    "count(*) FILTER (WHERE p.years >= $TEN_YEARS OR p.first_bar_date > " +
                    "(SELECT min(trade_date) FROM trading_days WHERE market = 'US')) AS ten, " +
                    "count(*) FILTER (WHERE $STALE) AS stale, " +
                    "count(*) FILTER (WHERE p.gap_days > 0) AS gaps, " +
                    "count(*) FILTER (WHERE p.failed_bars > 0) AS failed, " +
                    "count(*) FILTER (WHERE p.corrections_30d > 0) AS corrections, " +
                    "count(*) FILTER (WHERE p.split_mismatch) AS mismatches, " +
                    "count(*) FILTER (WHERE p.history_status = 'LOADING') AS loading, " +
                    "(SELECT max(trade_date) FROM trading_days WHERE market = 'US') AS latest " +
                    "FROM $FROM WHERE $LIVE",
            ).param("stale", staleTradingDays)
            .query { rs, _ ->
                PriceCoverageSummary(
                    listings = rs.getInt("listings"),
                    withPrices = rs.getInt("with_prices"),
                    tenYearsOrSinceListing = rs.getInt("ten"),
                    stale = rs.getInt("stale"),
                    withGaps = rs.getInt("gaps"),
                    failedBars = rs.getInt("failed"),
                    corrections30d = rs.getInt("corrections"),
                    splitMismatches = rs.getInt("mismatches"),
                    historyLoading = rs.getInt("loading"),
                    latestTradingDay = rs.getObject("latest", LocalDate::class.java),
                )
            }.single()

    fun findPage(
        issue: PriceIssue,
        staleTradingDays: Int,
        offset: Long,
        limit: Int,
    ): List<CoverageListing> =
        jdbc
            .sql(
                "SELECT l.id, c.id AS company_id, c.name, l.exchange_mic, l.ticker, p.history_status, " +
                    "p.first_bar_date, p.last_valid_bar_date, p.years, p.gap_days, p.failed_bars, " +
                    "p.corrections_30d, p.split_mismatch FROM $FROM WHERE $LIVE AND ${where(issue)} " +
                    "ORDER BY lower(c.name), l.ticker, l.id LIMIT :limit OFFSET :offset",
            ).params(mapOf("stale" to staleTradingDays, "limit" to limit, "offset" to offset))
            .query { rs, _ ->
                CoverageListing(
                    listingId = rs.getObject("id", UUID::class.java),
                    companyId = rs.getObject("company_id", UUID::class.java),
                    companyName = rs.getString("name"),
                    security = Listing(ExchangeMic.valueOf(rs.getString("exchange_mic")), rs.getString("ticker")),
                    historyStatus = rs.getString("history_status"),
                    firstBarDate = rs.getObject("first_bar_date", LocalDate::class.java),
                    lastValidBarDate = rs.getObject("last_valid_bar_date", LocalDate::class.java),
                    years = rs.getBigDecimal("years").takeIf { rs.getObject("first_bar_date") != null },
                    gapDays = rs.getInt("gap_days"),
                    failedBars = rs.getInt("failed_bars"),
                    corrections30d = rs.getInt("corrections_30d"),
                    splitMismatch = rs.getBoolean("split_mismatch"),
                )
            }.list()

    fun count(
        issue: PriceIssue,
        staleTradingDays: Int,
    ): Long =
        jdbc
            .sql("SELECT count(*) FROM $FROM WHERE $LIVE AND ${where(issue)}")
            .param("stale", staleTradingDays)
            .query(Long::class.java)
            .single()

    /** Fixed SQL per issue; nothing from the request is interpolated. */
    private fun where(issue: PriceIssue): String =
        when (issue) {
            PriceIssue.STALE -> STALE
            PriceIssue.GAPS -> "p.gap_days > 0"
            PriceIssue.FAILED_BARS -> "p.failed_bars > 0"
            PriceIssue.CORRECTIONS -> "p.corrections_30d > 0"
            PriceIssue.SPLIT_MISMATCH -> "p.split_mismatch"
            PriceIssue.HISTORY_LOADING -> "p.history_status = 'LOADING'"
            PriceIssue.NOT_IN_PRICE_PROVIDER -> "p.history_status = 'NOT_IN_PRICE_PROVIDER'"
            PriceIssue.SYMBOL_PENDING -> "p.symbol_pending"
        }

    private companion object {
        const val TEN_YEARS = 10

        const val FROM =
            "price_coverage p JOIN listings l ON l.id = p.listing_id JOIN companies c ON c.id = l.company_id"

        const val LIVE = "c.status = 'ACTIVE' AND l.delisted_on IS NULL"

        /** A loaded listing whose last valid bar is more than :stale trading days old, or that has none. */
        const val STALE =
            "(p.history_status = 'LOADED' AND (p.last_valid_bar_date IS NULL OR (SELECT count(*) FROM trading_days t " +
                "WHERE t.market = 'US' AND t.trade_date > p.last_valid_bar_date) > :stale))"
    }
}
