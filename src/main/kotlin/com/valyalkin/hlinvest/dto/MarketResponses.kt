package com.valyalkin.hlinvest.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** The 003 market shapes (contracts/openapi.yaml of 003-prices-fx). Money and ratios are decimal strings. */
private const val RATIO_PATTERN = "^-?\\d+(\\.\\d+)?$"

const val EV_NOTE: String = "Excludes operating leases, preferred equity and minority interests"

const val PAST_PRICES_NOTE: String = "Prices by trading date; may include later provider corrections"

@Schema(name = "EnterpriseValue", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class EnterpriseValueResponse(
    @field:Schema(allowableValues = ["VALUE", "UNAVAILABLE", "NOT_MEANINGFUL"])
    val status: String,
    @field:Schema(oneOf = [MoneyResponse::class, Void::class])
    val value: MoneyResponse?,
    @field:Schema(
        types = ["string", "null"],
        allowableValues = ["NO_TOTAL_DEBT", "NO_CASH", "NO_MARKET_CAP", "BANK", "INSURANCE"],
    )
    val reason: String?,
    @field:Schema(oneOf = [MoneyResponse::class, Void::class])
    val totalDebt: MoneyResponse?,
    @field:Schema(oneOf = [MoneyResponse::class, Void::class])
    val cash: MoneyResponse?,
    @field:Schema(types = ["integer", "null"])
    val debtFiscalYear: Int?,
    @field:Schema(types = ["integer", "null"])
    val cashFiscalYear: Int?,
    @field:Schema(example = EV_NOTE)
    val note: String = EV_NOTE,
)

@Schema(
    name = "MarketSnapshot",
    description = "Latest market measures of a company (primary listing)",
    additionalProperties = Schema.AdditionalPropertiesValue.FALSE,
)
data class MarketSnapshotResponse(
    val tradeDate: LocalDate,
    val close: MoneyResponse,
    @field:Schema(description = "Decimal fraction, e.g. -0.321456 for -32.15%", pattern = RATIO_PATTERN)
    val drawdown: String,
    val high52w: MoneyResponse,
    val high52wDate: LocalDate,
    @field:Schema(allowableValues = ["FULL", "SINCE_LISTING"])
    val highWindow: String,
    @field:Schema(oneOf = [MoneyResponse::class, Void::class])
    val marketCap: MoneyResponse?,
    val marketCapPartial: Boolean,
    val enterpriseValue: EnterpriseValueResponse,
    @field:Schema(
        oneOf = [MoneyResponse::class, Void::class],
        description = "Typical daily traded value: median of close x volume, 63 trading days",
    )
    val adtv: MoneyResponse?,
    @field:Schema(description = "Last valid price more than 3 trading days old")
    val stale: Boolean,
    @field:Schema(allowableValues = ["EODHD"])
    val source: String,
    val retrievedAt: Instant,
    @field:Schema(types = ["string", "null"], example = "market-rules@1.0.0")
    val rulesVersion: String?,
)

@Schema(name = "ListingMeasures", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class ListingMeasuresResponse(
    val listingId: UUID,
    val security: SecurityResponse,
    val primary: Boolean,
    val tradeDate: LocalDate,
    val close: MoneyResponse,
    @field:Schema(pattern = RATIO_PATTERN)
    val drawdown: String,
    val high52w: MoneyResponse,
    val high52wDate: LocalDate,
    @field:Schema(allowableValues = ["FULL", "SINCE_LISTING"])
    val highWindow: String,
    @field:Schema(oneOf = [MoneyResponse::class, Void::class])
    val adtv: MoneyResponse?,
    @field:Schema(example = "market-rules@1.0.0")
    val rulesVersion: String,
)

@Schema(name = "CompanyMarketMeasures", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class CompanyMarketMeasuresResponse(
    val companyId: UUID,
    val asOf: LocalDate,
    @field:Schema(
        types = ["string", "null"],
        format = "date",
        description = "Null when no measures exist on or before asOf",
    )
    val tradeDate: LocalDate?,
    @field:Schema(description = "One entry per live listing, primary first")
    val listings: List<ListingMeasuresResponse>,
    @field:Schema(oneOf = [MoneyResponse::class, Void::class])
    val marketCap: MoneyResponse?,
    val marketCapPartial: Boolean,
    val missingClasses: List<String>,
    @field:Schema(types = ["string", "null"], format = "date")
    val sharesAsOf: LocalDate?,
    @field:Schema(oneOf = [EnterpriseValueResponse::class, Void::class])
    val enterpriseValue: EnterpriseValueResponse?,
    val stale: Boolean,
    @field:Schema(types = ["string", "null"])
    val rulesVersion: String?,
    @field:Schema(types = ["string", "null"], example = PAST_PRICES_NOTE)
    val note: String?,
)

@Schema(name = "SplitEvent", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class SplitEventResponse(
    val effectiveDate: LocalDate,
    @field:Schema(example = "4:1")
    val ratio: String,
)

@Schema(name = "PricePoint", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class PricePointResponse(
    val date: LocalDate,
    @field:Schema(pattern = "^\\d+(\\.\\d+)?$", example = "129.040000")
    val close: String,
)

@Schema(name = "PriceSeries", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class PriceSeriesResponse(
    val listingId: UUID,
    val security: SecurityResponse,
    @field:Schema(example = "USD")
    val currency: String,
    @field:Schema(allowableValues = ["ADJUSTED", "AS_TRADED"])
    val basis: String,
    val basisDate: LocalDate,
    @field:Schema(allowableValues = ["1Y", "5Y", "10Y", "MAX"])
    val range: String,
    @field:Schema(maxLength = 6000)
    val points: List<PricePointResponse>,
    val splits: List<SplitEventResponse>,
    @field:Schema(types = ["string", "null"])
    val high52w: String?,
    @field:Schema(types = ["string", "null"], format = "date")
    val high52wDate: LocalDate?,
    @field:Schema(minimum = "0")
    val excludedBars: Int,
    @field:Schema(allowableValues = ["EODHD"])
    val source: String,
    @field:Schema(types = ["string", "null"], format = "date-time")
    val retrievedAt: Instant?,
)
