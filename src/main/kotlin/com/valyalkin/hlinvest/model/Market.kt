package com.valyalkin.hlinvest.model

import java.math.BigDecimal
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** How the 52-week high was found (data-model.md `high_window_kind`). */
enum class HighWindow { FULL, SINCE_LISTING }

enum class EvStatus { VALUE, UNAVAILABLE, NOT_MEANINGFUL }

enum class EvReason { NO_TOTAL_DEBT, NO_CASH, NO_MARKET_CAP, BANK, INSURANCE }

/** The chart ranges of `GET /api/v1/listings/{id}/prices`; `years` is null for all history. */
@Suppress("MagicNumber") // each range is defined by its number of years
enum class PriceRange(
    val value: String,
    val years: Long?,
) {
    ONE_YEAR("1Y", 1),
    FIVE_YEARS("5Y", 5),
    TEN_YEARS("10Y", 10),
    MAX("MAX", null),
    ;

    companion object {
        fun of(value: String): PriceRange = entries.first { it.value == value }
    }
}

enum class PriceBasis { ADJUSTED, AS_TRADED }

/** A split ratio or a product of them, kept exact and reduced (e.g. 4:1, 811:800, 1:10). */
data class SplitRatio(
    val numerator: BigInteger,
    val denominator: BigInteger,
) {
    init {
        require(numerator.signum() > 0 && denominator.signum() > 0) { "a split ratio needs positive parts" }
    }

    operator fun times(other: SplitRatio): SplitRatio = of(numerator * other.numerator, denominator * other.denominator)

    override fun toString(): String = "$numerator:$denominator"

    companion object {
        val ONE: SplitRatio = SplitRatio(BigInteger.ONE, BigInteger.ONE)

        fun of(
            numerator: BigInteger,
            denominator: BigInteger,
        ): SplitRatio {
            val gcd = numerator.gcd(denominator)
            return SplitRatio(numerator / gcd, denominator / gcd)
        }

        fun of(
            numerator: Long,
            denominator: Long,
        ): SplitRatio = of(BigInteger.valueOf(numerator), BigInteger.valueOf(denominator))
    }
}

/** A stored split: the effective date is the first trading day on the new basis. */
data class Split(
    val effectiveDate: LocalDate,
    val ratio: SplitRatio,
)

/** One listing's stored measures on its latest trading day on or before a date (worker-computed). */
data class ListingMeasure(
    val listingId: UUID,
    val listing: Listing,
    val primary: Boolean,
    val tradeDate: LocalDate,
    val close: BigDecimal,
    val currency: String,
    val high52w: BigDecimal,
    val high52wDate: LocalDate,
    val drawdown: BigDecimal,
    val highWindow: HighWindow,
    val adtvUsd: BigDecimal?,
    val rulesVersion: String,
    /** close and adtv in the caller's base currency (003 FR-019). */
    val converted: MarketConversions = MarketConversions.NONE,
)

/** Enterprise value as stored: a number only with [EvStatus.VALUE], else a status and its reason. */
data class EnterpriseValue(
    val status: EvStatus,
    val value: BigDecimal?,
    val reason: EvReason?,
    val totalDebt: BigDecimal? = null,
    val cash: BigDecimal? = null,
    val debtFiscalYear: Int? = null,
    val cashFiscalYear: Int? = null,
    /** Debt counted as zero for a company reviewed as debt-free (market-rules 1.6.0). */
    val debtReviewedNone: Boolean = false,
)

/** A company's stored market cap and EV on one trading day. */
data class CompanyMeasure(
    val companyId: UUID,
    val tradeDate: LocalDate,
    val marketCap: BigDecimal?,
    val currency: String,
    val partial: Boolean,
    val missingClasses: List<String>,
    /** Unlisted common classes counted one for one at the primary close (R-210, 1.3.0). */
    val assumedClasses: List<String> = emptyList(),
    val sharesAsOf: LocalDate?,
    val enterpriseValue: EnterpriseValue,
    val rulesVersion: String,
    /** marketCap and enterpriseValue in the caller's base currency (003 FR-019). */
    val converted: MarketConversions = MarketConversions.NONE,
)

/** What `GET /companies/{id}/market-measures` returns: the stored rows as known on [asOf]. */
data class CompanyMarketSnapshot(
    val companyId: UUID,
    val asOf: LocalDate,
    val tradeDate: LocalDate?,
    val listings: List<ListingMeasure>,
    val company: CompanyMeasure?,
    val stale: Boolean,
    /** True when [asOf] is a past date: prices are by trading date and may include later corrections. */
    val past: Boolean,
)

/** The Companies list's market columns (`company_market_latest`). */
data class MarketLatest(
    val tradeDate: LocalDate,
    val close: BigDecimal,
    val currency: String,
    val drawdown: BigDecimal,
    val high52w: BigDecimal,
    val high52wDate: LocalDate,
    val highWindow: HighWindow,
    val marketCap: BigDecimal?,
    val marketCapPartial: Boolean,
    val enterpriseValue: EnterpriseValue,
    val adtvUsd: BigDecimal?,
    val updatedAt: Instant,
    val rulesVersion: String?,
    val stale: Boolean,
    /** The market cap includes unlisted classes counted one for one at the primary close. */
    val marketCapAssumed: Boolean = false,
    /** close, marketCap, adtv and enterpriseValue in the caller's base currency (003 FR-019). */
    val converted: MarketConversions = MarketConversions.NONE,
)

data class PricePoint(
    val date: LocalDate,
    val close: BigDecimal,
)

/** A listing as the price chart names it. */
data class PriceListing(
    val id: UUID,
    val listing: Listing,
    val currency: String,
)

data class PriceSeries(
    val listing: PriceListing,
    val basis: PriceBasis,
    val basisDate: LocalDate,
    val range: PriceRange,
    val points: List<PricePoint>,
    val splits: List<Split>,
    val high52w: BigDecimal?,
    val high52wDate: LocalDate?,
    val excludedBars: Int,
    val retrievedAt: Instant?,
)
