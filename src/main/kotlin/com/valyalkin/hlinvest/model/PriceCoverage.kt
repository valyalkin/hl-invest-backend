package com.valyalkin.hlinvest.model

import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

/** A price-data issue a listing can have (003 FR-021, data-model `price_coverage`). */
enum class PriceIssue {
    /** Last valid bar more than `stale_trading_days` trading days behind the latest trading day. */
    STALE,

    /** Trading days without a bar between the first and last bar. */
    GAPS,

    /** Bars stored but failing a bar check (research R-207). */
    FAILED_BARS,

    /** The provider corrected a stored bar in the last 30 days (R-206). */
    CORRECTIONS,

    /** A split with no matching SPLIT change in share facts, or the reverse. */
    SPLIT_MISMATCH,

    /** History not loaded yet (the daily call budget, FR-027). */
    HISTORY_LOADING,

    /** No provider symbol: the price provider does not cover this class. */
    NOT_IN_PRICE_PROVIDER,

    /** The provider symbol still follows a former ticker (R-205). */
    SYMBOL_PENDING,
}

/** Price coverage over the live listings of active companies (003 US5). */
data class PriceCoverageSummary(
    val listings: Int,
    val withPrices: Int,
    val tenYearsOrSinceListing: Int,
    val stale: Int,
    val withGaps: Int,
    val failedBars: Int,
    val corrections30d: Int,
    val splitMismatches: Int,
    val historyLoading: Int,
    val latestTradingDay: LocalDate?,
)

/** How current the ECB rates are (R-215). */
data class FxCoverage(
    val latestRateDate: LocalDate?,
    val stale: Boolean,
)

/** One row of the price-coverage drill-down list. */
data class CoverageListing(
    val listingId: UUID,
    val companyId: UUID,
    val companyName: String,
    val security: Listing,
    val historyStatus: String,
    val firstBarDate: LocalDate?,
    val lastValidBarDate: LocalDate?,
    val years: BigDecimal?,
    val gapDays: Int,
    val failedBars: Int,
    val corrections30d: Int,
    val splitMismatch: Boolean,
)
