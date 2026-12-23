package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.CompanyStatus
import com.valyalkin.hlinvest.model.HistoryStatus
import com.valyalkin.hlinvest.model.InactiveReason
import com.valyalkin.hlinvest.model.PrimaryReason
import com.valyalkin.hlinvest.model.ScorecardModel
import com.valyalkin.hlinvest.model.SizeMeasure
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@Schema(name = "FormerTicker", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class FormerTickerResponse(
    @field:Schema(example = "FB")
    val ticker: String,
    val validFrom: LocalDate,
    val validTo: LocalDate,
)

@Schema(name = "Listing", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class ListingResponse(
    val id: UUID,
    val security: SecurityResponse,
    @field:Schema(example = "USD")
    val currency: String,
    val primary: Boolean,
    val listedFrom: LocalDate,
    @field:Schema(types = ["string", "null"], format = "date")
    val delistedOn: LocalDate?,
    val formerTickers: List<FormerTickerResponse>,
    @field:Schema(allowableValues = ["COMMON_STOCK"])
    val securityType: String,
    @field:Schema(types = ["string", "null"], example = "Class C")
    val shareClass: String?,
    @field:Schema(oneOf = [MoneyResponse::class, Void::class], description = "Latest stored close, as traded")
    val latestClose: MoneyResponse?,
    @field:Schema(types = ["string", "null"], format = "date")
    val latestCloseDate: LocalDate?,
    @field:Schema(
        oneOf = [MoneyResponse::class, Void::class],
        description = "Typical daily traded value: median close x volume over 63 trading days, USD",
    )
    val adtv: MoneyResponse?,
    @field:Schema(types = ["string", "null"], format = "date")
    val adtvAsOf: LocalDate?,
    @field:Schema(types = ["string", "null"], example = "market-rules@1.0.0")
    val adtvRulesVersion: String?,
    val primaryReason: PrimaryReason,
    val historyStatus: HistoryStatus,
    @field:Schema(description = "Primary-class switches this listing took part in, oldest first")
    val primaryHistory: List<PrimaryChangeResponse>,
)

@Schema(name = "PrimaryChange", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class PrimaryChangeResponse(
    val changedOn: LocalDate,
    val previousSecurity: SecurityResponse,
    val newSecurity: SecurityResponse,
    @field:Schema(oneOf = [MoneyResponse::class, Void::class])
    val previousAdtv: MoneyResponse?,
    @field:Schema(oneOf = [MoneyResponse::class, Void::class])
    val newAdtv: MoneyResponse?,
)

/** The list summary's fields plus the page-only ones (002 contract: CompanySummary + extras). */
@Schema(name = "CompanyDetail", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class CompanyDetailResponse(
    val id: UUID,
    @field:Schema(description = "SEC Central Index Key", example = "320193")
    val cik: Int,
    val name: String,
    @field:Schema(description = "Primary listing first")
    val listings: List<SecurityResponse>,
    @field:Schema(description = "SEC industry description", types = ["string", "null"])
    val sector: String?,
    @field:Schema(ref = "#/components/schemas/ScorecardModel")
    val scorecardModel: ScorecardModel,
    val cyclical: Boolean,
    @field:Schema(oneOf = [MoneyResponse::class, Void::class])
    val publicFloat: MoneyResponse?,
    @field:Schema(types = ["string", "null"], format = "date")
    val publicFloatAsOf: LocalDate?,
    @field:Schema(types = ["string", "null"], allowableValues = ["EDGAR"])
    val publicFloatSource: String?,
    val sizeUnknown: Boolean,
    val sizeBuffer: Boolean,
    @field:Schema(types = ["integer", "null"])
    val yearsAvailable: Int?,
    @field:Schema(ref = "#/components/schemas/CompanyStatus")
    val status: CompanyStatus,
    @field:Schema(oneOf = [InactiveReason::class, Void::class], ref = "#/components/schemas/InactiveReason")
    val inactiveReason: InactiveReason?,
    @field:Schema(types = ["string", "null"], format = "date")
    val inactiveSince: LocalDate?,
    @field:Schema(oneOf = [MarketSnapshotResponse::class, Void::class])
    val market: MarketSnapshotResponse?,
    @field:Schema(description = "What the size rule measured on the latest universe run (003)")
    val sizeMeasure: SizeMeasure,
    @field:Schema(description = "Active, below the liquidity threshold, kept by the 3-month rule (003)")
    val liquidityBuffer: Boolean,
    @field:Schema(
        types = ["string", "null"],
        format = "date",
        description = "First run below the size or liquidity threshold (003); null when neither",
    )
    val belowSince: LocalDate?,
    val listingDetails: List<ListingResponse>,
    val formerNames: List<String>,
    @field:Schema(example = "US")
    val country: String,
    @field:Schema(allowableValues = ["US_GAAP", "IFRS"])
    val reportingStandard: String,
    @field:Schema(types = ["integer", "null"])
    val sicCode: Int?,
    @field:Schema(types = ["string", "null"], pattern = "^\\d{2}-\\d{2}$", example = "09-27", description = "Month-day")
    val fiscalYearEnd: String?,
    @field:Schema(example = "universe-rules@1.0.1")
    val universeRulesVersion: String,
    @field:Schema(types = ["string", "null"], example = "fact-rules@1.0.1")
    val factRulesVersion: String?,
    val firstSeenAt: Instant,
    @field:Schema(types = ["string", "null"], format = "date-time")
    val factsLoadedAt: Instant?,
    @field:Schema(format = "uri")
    val secFilingsUrl: String,
)
