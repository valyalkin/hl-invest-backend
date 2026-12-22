package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.CompanyStatus
import com.valyalkin.hlinvest.model.InactiveReason
import com.valyalkin.hlinvest.model.ScorecardModel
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
